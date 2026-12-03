package com.my.app

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 本地错误日志。
 *
 * 不联网、不上传，只写在本机 filesDir/logs 里，用户可以自己看、自己分享。
 * 记三类东西：
 *   1  未捕获异常（崩溃）—— 带机型、版本、完整堆栈
 *   2  前台服务 / 通知构建失败
 *   3  插件 RemoteViews 构建失败（这类系统会静默吞掉，不留痕根本查不到）
 *
 * 单个文件上限 200KB，最多留 20 个，超出按时间删最旧的。
 */
object CrashLog {

    private const val DIR = "logs"
    private const val MAX_FILES = 20
    private const val MAX_BYTES = 200 * 1024

    private var installed = false

    /** 在 Application/Activity 启动时调用一次 */
    fun install(context: Context) {
        if (installed) return
        installed = true
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { writeCrash(app, thread, throwable) }
            // 交回系统默认处理，该崩还是要崩，只是先把证据留下来
            previous?.uncaughtException(thread, throwable)
        }
    }

    /** 主动记一条：插件构建失败、服务异常之类 */
    fun log(context: Context, tag: String, message: String, error: Throwable? = null) {
        runCatching {
            val body = buildString {
                appendLine("[${now()}] $tag")
                appendLine(message)
                if (error != null) {
                    appendLine(error.stackTraceToString())
                }
            }
            appendTo(context, "warn", body)
        }
    }

    private fun writeCrash(context: Context, thread: Thread, throwable: Throwable) {
        val body = buildString {
            appendLine("=== 崩溃 ===")
            appendLine("时间   ${now()}")
            appendLine("版本   ${versionName(context)}")
            appendLine("机型   ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("系统   Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("线程   ${thread.name}")
            appendLine()
            appendLine(throwable.stackTraceToString())
        }
        appendTo(context, "crash", body)
    }

    private fun appendTo(context: Context, prefix: String, body: String) {
        val dir = File(context.filesDir, DIR).apply { mkdirs() }
        val file = File(dir, "$prefix-${System.currentTimeMillis()}.txt")
        val trimmed = if (body.length > MAX_BYTES) body.take(MAX_BYTES) + "\n…（已截断）" else body
        file.writeText(trimmed)

        // 超量就删最旧的
        val all = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
        if (all.size > MAX_FILES) {
            all.take(all.size - MAX_FILES).forEach { runCatching { it.delete() } }
        }
    }

    fun files(context: Context): List<File> =
        File(context.filesDir, DIR)
            .listFiles()
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    fun read(file: File): String = runCatching { file.readText() }.getOrDefault("（读不出来）")

    fun clear(context: Context) {
        files(context).forEach { runCatching { it.delete() } }
    }

    /** 把所有日志拼成一份，用于分享 */
    fun exportAll(context: Context): String {
        val list = files(context)
        if (list.isEmpty()) return "还没有日志。"
        return buildString {
            appendLine("快捷通知 ${versionName(context)} 错误日志")
            appendLine("${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE}")
            appendLine("共 ${list.size} 条")
            appendLine("=".repeat(40))
            for (f in list) {
                appendLine()
                appendLine(read(f))
                appendLine("-".repeat(40))
            }
        }
    }

    /** 运行时读版本号，避免依赖 BuildConfig（AGP 8 默认不生成） */
    private fun versionName(context: Context): String = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        "${info.versionName} (${info.longVersionCode})"
    }.getOrDefault("unknown")

    private fun now(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
}
