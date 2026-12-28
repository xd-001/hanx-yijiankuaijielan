package com.my.app

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import androidx.annotation.RequiresApi
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 被杀留档。
 *
 * 进程被杀时本进程已经死了，没法当场写日志；改为下次进程被拉起时，
 * 用 ActivityManager.getHistoricalProcessExitReasons() 回捞自己的退出原因，
 * 补写进 logs/kill-history.txt（新记录在最上面）。
 *
 * 只在本机记录，不联网、不上传；和 CrashLog 共用 logs 目录，
 * 会一起出现在「错误日志」列表里（按「被杀」分类）。
 * Java 崩溃由 CrashLog 记（带完整堆栈），这里不重复；Native 崩溃与 ANR 仍记在这里。
 */
object ExitLog {

    private const val DIR = "logs"
    private const val FILE = "kill-history.txt"
    private const val PREFS = "exit_log_seen"
    private const val KEY_SEEN = "seen"
    private const val MAX_SEEN = 128
    private const val MAX_BYTES = 256 * 1024

    /** 在进程启动早期调用（Activity / Service 均可），可重复调用。 */
    fun collect(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching { collectApi30(context.applicationContext) }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun collectApi30(app: Context) {
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val list = am.getHistoricalProcessExitReasons(app.packageName, 0, 32)
        if (list.isEmpty()) return

        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = (prefs.getStringSet(KEY_SEEN, null) ?: emptySet()).toMutableSet()

        // 新记录排在最前；首次启用时把系统还留着的历史退出记录一并补进来。
        // reason 4（Java 崩溃）交给 CrashLog：那边有完整堆栈，这里再记一遍只是重复。
        // 5（Native 崩溃）/ 6（ANR）CrashLog 抓不到，保留在本文件。
        val fresh = list
            .filter { it.reason != 4 && "${it.timestamp}-${it.pid}" !in seen }
            .sortedByDescending { it.timestamp }
        if (fresh.isEmpty()) return

        for (info in fresh) seen += "${info.timestamp}-${info.pid}"

        // 当前进程的拉起时刻（墙上时间）：用于估算"被杀到重启"间隔
        val procStartWall = System.currentTimeMillis() -
            (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime())
        val now = System.currentTimeMillis()

        val block = fresh.joinToString(separator = "\n") { info ->
            formatEntry(app, info, procStartWall, now)
        }
        prepend(app, block + "\n")

        val trimmed = seen
            .sortedByDescending { it.substringBefore('-').toLongOrNull() ?: 0L }
            .take(MAX_SEEN)
            .toSet()
        prefs.edit().putStringSet(KEY_SEEN, trimmed).apply()
    }

    private fun formatEntry(
        app: Context,
        info: ApplicationExitInfo,
        procStartWall: Long,
        now: Long
    ): String {
        val delay = procStartWall - info.timestamp
        val pullText = if (delay in 0..(30 * 60 * 1000L)) {
            "约 ${delay / 1000} 秒后拉起"
        } else {
            "历史记录（启用留档后补采）"
        }
        val version = runCatching {
            val i = app.packageManager.getPackageInfo(app.packageName, 0)
            "${i.versionName} (${i.longVersionCode})"
        }.getOrDefault("unknown")
        val desc = (info.description ?: "-").replace('\n', ' ').trim().ifEmpty { "-" }

        return buildString {
            appendLine("=== 进程退出 ===")
            appendLine("退出时间  ${fmt(info.timestamp)}")
            appendLine("原因      ${reasonName(info.reason)}")
            appendLine("描述      $desc")
            appendLine("进程      ${info.processName ?: app.packageName}  PID ${info.pid}  uid ${info.packageUid}")
            appendLine("状态      importance=${info.importance}  RSS=${kbToMb(info.rss)} MB  PSS=${kbToMb(info.pss)} MB")
            appendLine("拉起      $pullText（${fmt(procStartWall)} 启动，记录于 ${fmt(now)}）")
            appendLine("版本      $version")
        }
    }

    private fun prepend(app: Context, block: String) {
        val dir = File(app.filesDir, DIR).apply { mkdirs() }
        val file = File(dir, FILE)
        val old = runCatching { file.readText() }.getOrDefault("")
        var text = block + old
        if (text.length > MAX_BYTES) text = text.take(MAX_BYTES)
        file.writeText(text)
    }

    /** 系统给的 reason 是整数；这里用数字映射，避免依赖高版本常量。 */
    private fun reasonName(reason: Int): String = when (reason) {
        1 -> "1 EXIT_SELF（正常自行退出）"
        2 -> "2 SIGNALED（被信号终止）"
        3 -> "3 LOW_MEMORY（低内存被杀）"
        4 -> "4 CRASH（Java 崩溃）"
        5 -> "5 CRASH_NATIVE（Native 崩溃）"
        6 -> "6 ANR（无响应）"
        7 -> "7 INITIALIZATION_FAILURE（初始化失败）"
        8 -> "8 PERMISSION_CHANGE（权限变更）"
        9 -> "9 EXCESSIVE_RESOURCE_USAGE（资源占用过高）"
        10 -> "10 USER_REQUESTED（用户主动结束）"
        11 -> "11 USER_STOPPED（用户强行停止）"
        12 -> "12 DEPENDENCY_DIED（依赖进程死亡）"
        13 -> "13 OTHER（系统/厂商杀进程，非崩溃）"
        14 -> "14 FREEZER（被系统冻结）"
        15 -> "15 PACKAGE_STATE_CHANGE（包状态变化）"
        16 -> "16 PACKAGE_UPDATED（安装/更新）"
        else -> "$reason UNKNOWN"
    }

    private fun kbToMb(kb: Long): String =
        if (kb <= 0L) "0" else String.format(Locale.US, "%.1f", kb / 1024.0)

    private fun fmt(ts: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(ts))
}
