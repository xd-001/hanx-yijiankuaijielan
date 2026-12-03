package com.my.app

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle

/**
 * 桌面插件 Provider。
 *
 * 两个 Provider 的区别只是「初始摆放尺寸」，渲染逻辑完全一致：
 * 都按该实例的实际宽高算出列数行数，能放几个就放几个。
 * 所以 onUpdate 和 onAppWidgetOptionsChanged 都要重新渲染。
 */
class QuickWidgetWideProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            val views = runCatching { WidgetUpdater.build(context, id, wide = true) }
                .onFailure {
                    CrashLog.log(context, "插件构建失败", "widgetId=$id wide=true", it)
                }
                .getOrNull() ?: continue
            runCatching { appWidgetManager.updateAppWidget(id, views) }
        }
    }

    /** 拖动边缘改尺寸时系统回调这里，必须重新算行列，否则内容只是被拉伸 */
    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        val views = runCatching { WidgetUpdater.build(context, appWidgetId, wide = true) }
            .onFailure {
                CrashLog.log(context, "插件重建失败", "widgetId=$appWidgetId wide=true", it)
            }
            .getOrNull() ?: return
        runCatching { appWidgetManager.updateAppWidget(appWidgetId, views) }
    }
}

class QuickWidgetTallProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            val views = runCatching { WidgetUpdater.build(context, id, wide = false) }.getOrNull() ?: continue
            runCatching { appWidgetManager.updateAppWidget(id, views) }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        val views = runCatching { WidgetUpdater.build(context, appWidgetId, wide = false) }.getOrNull() ?: return
        runCatching { appWidgetManager.updateAppWidget(appWidgetId, views) }
    }
}
