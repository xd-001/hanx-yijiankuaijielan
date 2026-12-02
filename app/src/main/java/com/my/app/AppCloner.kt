package com.my.app

import android.content.Context
import android.content.Intent
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * 应用分身（ColorOS 的「双开」）。
 *
 * 原理：分身不是另装一个包，而是同一包名跑在另一个 Android 用户空间里
 * （ColorOS 用 user 999）。所以 getLaunchIntentForPackage 只会打开主应用，
 * 想启动分身必须走 `am start --user 999`。
 *
 * 这需要 root —— 没有 root 就只能放弃分身支持。
 */
object AppCloner {

    /** ColorOS 用来放分身/双开的应用用户号，实测是 999 */
    private const val CLONE_USER = 999

    /** 分身应用在内部用「包名@用户号」表示，避免和主应用混淆 */
    const val SEPARATOR = "@"

    private var cachedClones: Set<String> = emptySet()
    private var lastCheck = 0L
    private const val CACHE_MS = 60_000L

    fun isRootAvailable(): Boolean {
        return runCatching {
            val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
            val out = BufferedReader(InputStreamReader(p.inputStream)).readLine() ?: ""
            p.waitFor()
            out.contains("uid=0")
        }.getOrDefault(false)
    }

    /** 读 user 999 里有哪些包（就是开了分身的应用） */
    fun detectClones(context: Context, force: Boolean = false): Set<String> {
        val now = System.currentTimeMillis()
        if (!force && now - lastCheck < CACHE_MS) return cachedClones
        val result = runCatching {
            val p = Runtime.getRuntime().exec(
                arrayOf("su", "-c", "pm list packages --user $CLONE_USER")
            )
            val lines: List<String> = BufferedReader(InputStreamReader(p.inputStream)).readLines()
            p.waitFor()
            val out = HashSet<String>()
            for (raw in lines) {
                val name = raw.removePrefix("package:").trim()
                if (name.isNotEmpty()) out.add(name)
            }
            out
        }.getOrDefault(emptySet())
        // 只留下「主应用也装了」的那些，纯系统包没意义
        val installed = runCatching {
            context.packageManager.getInstalledApplications(0).map { it.packageName }.toSet()
        }.getOrDefault(emptySet())
        cachedClones = result.intersect(installed)
        lastCheck = now
        return cachedClones
    }

    fun hasClone(context: Context, pkg: String): Boolean = detectClones(context).contains(pkg)

    /** 给分身生成内部标识 */
    fun cloneId(pkg: String): String = "$pkg$SEPARATOR$CLONE_USER"

    fun isCloneId(id: String): Boolean = id.contains(SEPARATOR) && id.endsWith(SEPARATOR + CLONE_USER)

    fun realPkg(id: String): String = if (isCloneId(id)) id.substringBefore(SEPARATOR) else id

    /**
     * 启动应用（或它的分身）。
     * 分身走 su 的 am start，会有一次授权弹窗（可在 SukiSU 里设成始终允许）。
     */
    fun launch(context: Context, id: String): Boolean {
        val clone = isCloneId(id)
        val pkg = realPkg(id)
        if (!clone) {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return true
        }
        return runCatching {
            // 先问系统要主入口的 activity 名，再带上 --user 启动分身
            val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            val comp = intent?.component ?: return false
            val cmd = "am start --user $CLONE_USER -n ${comp.packageName}/${comp.className}"
            val p = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
            p.waitFor()
            true
        }.getOrDefault(false)
    }

    /** 给列表用的显示名（分身后面带个「分身」标记） */
    fun displayName(context: Context, id: String): String {
        val pkg = realPkg(id)
        val base = runCatching {
            context.packageManager.getApplicationLabel(
                context.packageManager.getApplicationInfo(pkg, 0)
            ).toString()
        }.getOrDefault(pkg)
        return if (isCloneId(id)) "$base（分身）" else base
    }
}
