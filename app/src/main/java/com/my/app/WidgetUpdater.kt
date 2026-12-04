package com.my.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.widget.RemoteViews

/**
 * 桌面插件的渲染器。
 *
 * 插件不是普通界面：只能用 RemoteViews 那盒积木，曲线得先画成 Bitmap 再贴。
 * 图标一律 64px —— 传 Bitmap 走 Binder，总大小碰 1MB 就会整块失效。
 */
object WidgetUpdater {

    private const val SLOT_POOL = 30        // 3 行 × 10 格
    private const val MAX_COLS = 10
    private const val MAX_ROWS = 3
    /** 单个格子一格的理想尺寸（dp），用来把插件实际宽高换算成行列数 */
    private const val CELL_DP = 46

    /** 主应用里改了列表 / 颜色后调用，刷新所有已放置的插件 */
    fun refreshAll(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        val pairs = listOf(
            QuickWidgetWideProvider::class.java to true,
            QuickWidgetTallProvider::class.java to false
        )
        for ((cls, wide) in pairs) {
            val ids = mgr.getAppWidgetIds(ComponentName(context, cls))
            for (id in ids) {
                // 每个实例尺寸可能不同，必须按 id 分别构建
                val rv = runCatching { build(context, id, wide) }.getOrNull() ?: continue
                runCatching { mgr.updateAppWidget(id, rv) }
            }
        }
    }

    /**
     * 强制重建：桌面变白块时的自救。
     *
     * ColorOS 的 launcher 有时会丢掉 RemoteViews 又不重新请求，
     * 表现就是一整块白。先塞一个最小视图打断它的缓存，
     * 再下发真正的视图，逼它走一次完整的重新绑定。
     */
    fun forceRebuild(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        for (cls in listOf(
            QuickWidgetWideProvider::class.java,
            QuickWidgetTallProvider::class.java
        )) {
            val ids = runCatching {
                mgr.getAppWidgetIds(ComponentName(context, cls))
            }.getOrDefault(IntArray(0))
            for (id in ids) {
                runCatching {
                    mgr.updateAppWidget(id, RemoteViews(context.packageName, R.layout.widget_stub))
                    val wide = cls == QuickWidgetWideProvider::class.java
                    mgr.updateAppWidget(id, build(context, id, wide))
                }.onFailure {
                    CrashLog.log(context, "强制重建失败", "widgetId=$id", it)
                }
            }
        }
    }

    fun build(context: Context, appWidgetId: Int, wide: Boolean): RemoteViews {
        val layoutRes = if (wide) R.layout.widget_quick_wide else R.layout.widget_quick_tall
        val rv = RemoteViews(context.packageName, layoutRes)
        val slots = SLOT_POOL
        val prefix = "wc"

        // 按这个实例的实际尺寸换算能放几列几行
        val (cols, rows) = measureGrid(context, appWidgetId)
        val capacity = cols * rows
        val res = context.resources
        val pkgName = context.packageName
        val pm = context.packageManager

        // 槽位优先、通知栏兜底 —— 必须和桌面页预览用同一套取数规则，
        // 否则预览和实际上墙的内容会不一致（曾经就是两边各读一份）
        val slotPrefs = context.getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        val fallback = selectedApps(context)
        val apps = ArrayList<String?>(capacity)
        for (i in 0 until capacity) {
            val configured = slotPrefs.getString("widget_slot_$i", null)
            apps.add(configured ?: fallback.getOrNull(i))
        }
        val filled = apps.count { it != null }
        android.util.Log.d(
            "QuickWidget",
            "build id=$appWidgetId cols=$cols rows=$rows capacity=$capacity filled=$filled"
        )
        // 一个格子都没内容就不下发：宁可保留上一版图标，
        // 也不能把插件推成空白（服务刚被杀时最容易读成空）
        if (filled == 0) {
            throw IllegalStateException("no filled slots, keep last known good view")
        }

        // 行容器：超出 rows 的行整行藏掉
        for (r in 0 until MAX_ROWS) {
            val rowId = res.getIdentifier("${prefix}_row$r", "id", pkgName)
            if (rowId != 0) rv.setViewVisibility(rowId, if (r < rows) View.VISIBLE else View.GONE)
        }

        // 先把 30 个格子全部藏掉，再按行列放可见的
        for (i in 0 until slots) {
            val id = res.getIdentifier("$prefix$i", "id", pkgName)
            if (id != 0) rv.setViewVisibility(id, View.GONE)
        }

        for (i in apps.indices) {
            val row = i / cols
            val col = i % cols
            if (row >= rows) break
            // 槽位池是 10 列布局，按「每行实际列数」映射到对应格
            val slotIndex = row * MAX_COLS + col
            val id = res.getIdentifier("$prefix$slotIndex", "id", pkgName)
            if (id == 0) continue
            // 这一格没配东西就留白（槽位映射里的空位是合法的）
            val pkg = apps[i] ?: continue
            // RemoteViews 走 Binder，总量上限 1MB。按槽位数反推单张尺寸，
            // 超了会整个更新静默失败、插件只剩白底
            // 清晰度与 1MB 上限的平衡点：
            // 一加 13 上 10 列 ≈ 118px/格，20 列 ≈ 59px/格。
            // 图标像素尽量贴近格子像素；总量控制在 700KB 以内留余量。
            // 保守一档：ColorOS 的 launcher 会在切页/重启时反复 forceUpdate，
            // 传输量必须留足余量，否则偶发丢包就退化成白块
            val iconSize = when {
                capacity <= 8 -> 96
                capacity <= 12 -> 88
                capacity <= 18 -> 72
                capacity <= 24 -> 64
                else -> 56
            }
            // 槽位里可能是「动作」而不是应用
            val bmp = if (QuickActions.isAction(pkg)) {
                QuickActions.bitmap(context, pkg, iconSize)
            } else {
                iconBitmap(context, pkg, iconSize)
            } ?: continue
            rv.setImageViewBitmap(id, bmp)
            rv.setViewVisibility(id, View.VISIBLE)

            // 点击先发给 receiver：它负责闪一下高亮，再启动 App
            val pi = WidgetClickReceiver().clickIntent(
                context, pkg, slotIndex, appWidgetId, wide
            )
            rv.setOnClickPendingIntent(id, pi)
        }

        // 底板：按用户设置选白/黑 + 透明度档（RemoteViews 不能动态改 shape，只能预置档位切换）
        val prefs = context.getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        val darkBg = prefs.getBoolean("widget_bg_dark", false)
        val level = prefs.getInt("widget_bg_alpha", 80).coerceIn(0, 100)
        val bucket = when {
            level < 10 -> 0
            level < 30 -> 20
            level < 50 -> 40
            level < 70 -> 60
            level < 88 -> 80
            else -> 95
        }
        val bgName = "widget_bg_" + (if (darkBg) "black_" else "white_") + bucket
        val bgId = context.resources.getIdentifier(bgName, "drawable", context.packageName)
        if (bgId != 0) rv.setInt(R.id.widget_root, "setBackgroundResource", bgId)

        return rv
    }

    /**
     * 行列数直接读用户在「桌面」页定的配置。
     *
     * 不走 getAppWidgetOptions 了 —— ColorOS 只给矩形框不给缩放手柄，
     * 按尺寸算出来的结果永远是最初摆放时的样子，改了也没用。
     */
    /**
     * 算出这个实例实际能放几列几行。
     *
     * 关键点：不再完全听用户设置。小部件被拖大拖小时，
     * 系统会把真实尺寸记在 AppWidgetOptions 里，这里按「每格至少 46dp」
     * 反推能放下几个 —— 拖窄了自动变少列，不会把图标挤成一条。
     *
     * 用户的手动设置作为上限：设 7 列就最多 7 列，但空间不够时会自动让位。
     */
    private fun measureGrid(context: Context, appWidgetId: Int): Pair<Int, Int> {
        val prefs = context.getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        val wantCols = prefs.getInt("widget_cols", 7).coerceIn(2, MAX_COLS)
        val wantRows = prefs.getInt("widget_rows", 2).coerceIn(1, MAX_ROWS)

        val opts = runCatching {
            AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId)
        }.getOrNull()

        if (opts != null) {
            // MIN_ 是竖屏下的可用尺寸，拖拽后系统会更新
            val wDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
            val hDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            if (wDp >= 100 && hDp >= 100) {
                val CELL_MIN = 46          // 每格至少这么宽才不挤
                val fitCols = (wDp / CELL_MIN).coerceIn(2, MAX_COLS)
                val fitRows = (hDp / CELL_MIN).coerceIn(1, MAX_ROWS)
                return minOf(wantCols, fitCols) to minOf(wantRows, fitRows)
            }
        }
        return wantCols to wantRows
    }

    private fun selectedApps(context: Context): List<String> =
        (context.getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
            .getString("selected_apps", "") ?: "")
            .split(",").filter { it.isNotEmpty() }

    private fun iconBitmap(context: Context, pkg: String, size: Int): Bitmap? = try {
        // 自定义图标优先（借用 / 相册）
        val drawable = AppIcons.drawable(context, pkg) ?: context.packageManager.getApplicationIcon(pkg)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        bmp
    } catch (e: Exception) {
        null
    }


    private fun curveBitmap(context: Context, w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val data = runCatching { NotifyCore.seriesDaily(context, 7) }.getOrDefault(emptyList())
        if (data.isEmpty()) return bmp

        val accent = Color.parseColor("#6C5CE7")
        val soft = Color.parseColor("#33FFFFFF")
        val guide = Color.parseColor("#1F000000")

        val padTop = h * 0.12f
        val padBottom = h * 0.10f
        val usable = h - padTop - padBottom
        val maxValue = maxOf(1, data.maxOrNull() ?: 1)
        val step = w.toFloat() / (data.size - 1).coerceAtLeast(1)

        // 基线
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = guide
            strokeWidth = 1f
        }
        canvas.drawLine(0f, h - padBottom, w.toFloat(), h - padBottom, basePaint)

        val path = Path()
        val area = Path()
        for (i in data.indices) {
            val x = step * i
            val y = padTop + usable * (1f - data[i].toFloat() / maxValue)
            if (i == 0) {
                path.moveTo(x, y)
                area.moveTo(x, h - padBottom)
                area.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                area.lineTo(x, y)
            }
        }
        area.lineTo(step * (data.size - 1), h - padBottom)
        area.close()

        canvas.drawPath(area, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = soft
            style = Paint.Style.FILL
        })
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.STROKE
            strokeWidth = 3f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        })

        return bmp
    }
}
