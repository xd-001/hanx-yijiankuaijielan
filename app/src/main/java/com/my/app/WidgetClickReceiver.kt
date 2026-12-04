package com.my.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.RemoteViews

/**
 * 桌面插件图标的点击中转站。
 *
 * 为什么不直接把 PendingIntent 指向 App：那样点下去毫无反馈就跳走了，
 * 用户不知道点中的是哪个格子。这里先给被点的格子加一圈高亮，
 * 停 150ms 再启动，手上有「确实点到了」的确定感。
 */
class WidgetClickReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION = "com.my.app.WIDGET_CLICK"
        const val EXTRA_PKG = "pkg"
        const val EXTRA_SLOT = "slot"
        const val EXTRA_WIDGET = "widget_id"
        const val EXTRA_WIDE = "wide"

        /** 高亮停留时长：短了看不见，长了显得卡 */
        private const val HIGHLIGHT_MS = 150L
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        // 服务如果被系统杀了，点一下插件就顺手把它拉回来
        if (!NotifyCore.isNotificationAlive(context)) {
            runCatching { NotifyCore.startService(context) }
            android.widget.Toast.makeText(context, "服务已重新启动", android.widget.Toast.LENGTH_SHORT).show()
        }
        val pkg = intent.getStringExtra(EXTRA_PKG) ?: return
        val slot = intent.getIntExtra(EXTRA_SLOT, -1)
        val widgetId = intent.getIntExtra(EXTRA_WIDGET, -1)
        val wide = intent.getBooleanExtra(EXTRA_WIDE, true)
        if (slot < 0 || widgetId < 0) return

        val appContext = context.applicationContext
        setHighlight(appContext, widgetId, wide, slot, on = true)

        // 记一笔来源为桌面插件，统计里才能分开算。
        // 动作（手电筒/扫码）不是应用，别混进「打开次数」里
        if (!QuickActions.isAction(pkg)) {
            runCatching { NotifyCore.recordOpen(appContext, AppCloner.realPkg(pkg), NotifyCore.SRC_WIDGET) }
        }

        Handler(Looper.getMainLooper()).postDelayed({
            runCatching { launchApp(appContext, pkg) }
            setHighlight(appContext, widgetId, wide, slot, on = false)
        }, HIGHLIGHT_MS)
    }

    /** 把某一格临时染个底色，模拟按下的反馈 */
    private fun setHighlight(context: Context, widgetId: Int, wide: Boolean, slot: Int, on: Boolean) {
        runCatching {
            val rv = RemoteViews(context.packageName, if (wide) R.layout.widget_quick_wide else R.layout.widget_quick_tall)
            val id = context.resources.getIdentifier("wc$slot", "id", context.packageName)
            if (id == 0) return
            if (on) {
                rv.setInt(id, "setBackgroundColor", 0x33FFFFFF)
            } else {
                rv.setInt(id, "setBackgroundColor", 0x00000000)
            }
            AppWidgetManager.getInstance(context).updateAppWidget(widgetId, rv)
        }
    }

    private fun launchApp(context: Context, pkg: String) {
        // 动作（手电筒 / 扫码 / 付款码）：直接执行，失败给个提示
        if (QuickActions.isAction(pkg)) {
            val err = QuickActions.execute(context, pkg)
            if (err != null) {
                Handler(Looper.getMainLooper()).post {
                    android.widget.Toast.makeText(context, err, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            return
        }
        // pkg 可能是「包名@999」形式的分身，统一交给 AppCloner
        runCatching { AppCloner.launch(context, pkg) }
    }

    /** 给某个格子生成点击用的 PendingIntent（带包名和槽位信息） */
    fun clickIntent(
        context: Context,
        pkg: String,
        slot: Int,
        widgetId: Int,
        wide: Boolean
    ): PendingIntent {
        val intent = Intent(context, WidgetClickReceiver::class.java).apply {
            action = ACTION
            putExtra(EXTRA_PKG, pkg)
            putExtra(EXTRA_SLOT, slot)
            putExtra(EXTRA_WIDGET, widgetId)
            putExtra(EXTRA_WIDE, wide)
        }
        // requestCode 必须区分槽位和实例，否则会被复用成同一个 PendingIntent
        val code = widgetId * 100 + slot
        return PendingIntent.getBroadcast(
            context,
            code,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
