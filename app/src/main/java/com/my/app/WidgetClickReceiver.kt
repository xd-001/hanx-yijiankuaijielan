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

        // 记一笔来源为桌面插件，统计里才能分开算。
        // 动作（手电筒/扫码）不是应用，别混进「打开次数」里
        if (!QuickActions.isAction(pkg)) {
            runCatching { NotifyCore.recordOpen(appContext, AppCloner.realPkg(pkg), NotifyCore.SRC_WIDGET) }
        }

        launchApp(appContext, pkg)
    }

    private fun launchApp(context: Context, pkg: String) {
        // 动作（手电筒 / 扫码 / 付款码）：直接执行，失败给个提示
        if (QuickActions.isAction(pkg)) {
            val err = QuickActions.execute(context, pkg)
            if (err != null) {
                android.widget.Toast.makeText(context, err, android.widget.Toast.LENGTH_SHORT).show()
            }
            return
        }
        // pkg 可能是「包名@999」形式的分身，统一交给 AppCloner
        runCatching { AppCloner.launch(context, pkg) }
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
