package com.my.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 桌面插件图标的点击中转站。
 *
 * 为什么不直接把 PendingIntent 指向 App：那样点下去毫无反馈就跳走了。
 * 历史上这里曾做过「先染白被点格子，150ms 后恢复」的按压反馈，
 * 但恢复那次更新跑在我们自己进程的延时任务里——ColorOS 会在这 150ms 内
 * 把后台进程冻结，恢复永远执行不到，格子就被永久染白（v3.16 白板、
 * v3.19 白块都是它）。RemoteViews 没有免恢复的瞬时态，所以这个
 * 高亮机制整个删掉，点击的直接反馈就是 App 启动本身。
 */
class WidgetClickReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION = "com.my.app.WIDGET_CLICK"
        const val EXTRA_PKG = "pkg"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        // 服务如果被系统杀了，点一下插件就顺手把它拉回来
        if (!NotifyCore.isNotificationAlive(context)) {
            runCatching { NotifyCore.startService(context) }
            android.widget.Toast.makeText(context, "服务已重新启动", android.widget.Toast.LENGTH_SHORT).show()
        }
        val pkg = intent.getStringExtra(EXTRA_PKG) ?: return
        val appContext = context.applicationContext

        // 动作（手电筒 / 扫码 / 付款码）：直接执行，失败给个提示。
        // 动作不是应用，不计入「打开次数」。
        if (QuickActions.isAction(pkg)) {
            val err = QuickActions.execute(appContext, pkg)
            if (err != null) {
                android.widget.Toast.makeText(appContext, err, android.widget.Toast.LENGTH_SHORT).show()
            }
            return
        }

        // 应用：真正启动成功后才记一笔（来源=桌面插件），启动失败不污染统计。
        // 实际包名用 realPkg：分身是「包名@999」，统计要按主包名合并，
        // 和 LaunchProxyActivity（通知栏路径）保持同一口径。
        val launched = runCatching { AppCloner.launch(appContext, pkg) }.getOrDefault(false)
        if (launched) {
            runCatching { NotifyCore.recordOpen(appContext, AppCloner.realPkg(pkg), NotifyCore.SRC_WIDGET) }
        } else {
            android.widget.Toast.makeText(appContext, "应用启动失败或已卸载", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    /** 给某个格子生成点击用的 PendingIntent（带包名信息） */
    fun clickIntent(context: Context, pkg: String): PendingIntent {
        val intent = Intent(context, WidgetClickReceiver::class.java).apply {
            action = ACTION
            putExtra(EXTRA_PKG, pkg)
        }
        // requestCode 按包名区分，否则不同格子会复用成同一个 PendingIntent
        return PendingIntent.getBroadcast(
            context,
            pkg.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
