package com.my.app

import android.content.Context
import android.content.Intent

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

}
