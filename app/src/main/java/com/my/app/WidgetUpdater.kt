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
    /** 竖版骨架是 2 列 —— 行优先折行时步长不同，不能沿用 MAX_COLS */
    private const val TALL_COLS = 3
    private const val MAX_ROWS = 7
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
            // 横竖各存一套：横版读 wide_slot_*，竖版读 tall_slot_*
            val prefix = if (wide) "wide_slot" else "tall_slot"
            val configured = slotPrefs.getString("${prefix}_$i", null)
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
            // 横版骨架 10 列一行，竖版骨架 2 列一行 —— 步长不同
            val stride = if (wide) MAX_COLS else TALL_COLS
            val slotIndex = row * stride + col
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
            // 清晰度优先：30 个 × 72px × 4 字节 ≈ 620KB，离 1MB 还有余量。
            // 之前 56px 放大到 34dp（约 100px）会糊，现在基本 1:1。
            // 内存优先：实测 30 个 64px 会让传输量冲到 622KB（离 1MB 太近），
            // launcher 吃紧时可能被连坐。数量越多，单张越小。
            val iconSize = when {
                capacity <= 12 -> 88      // 竖版 2×6：371KB
                capacity <= 18 -> 76
                capacity <= 21 -> 72      // 横版 7×3：435KB
                capacity <= 24 -> 64
                else -> 56                // 横版 10×3：376KB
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

        // 底板：任意颜色 + 任意透明度。
        // 不再预置 12 个 drawable 档位 —— 直接给 argb 颜色，
        // 这样加新色只改一个数，不会每色都生一堆 XML。
        val prefs = context.getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        val alpha = prefs.getInt("widget_bg_alpha", 80).coerceIn(0, 100)
        val argb = Color.argb(
            (alpha * 255 / 100),
            Color.red(widgetBgColorOf(prefs)),
            Color.green(widgetBgColorOf(prefs)),
            Color.blue(widgetBgColorOf(prefs))
        )
        rv.setInt(R.id.widget_root, "setBackgroundColor", argb)

        return rv
    }

    /**
     * 行列数直接读用户在「桌面」页定的配置。
     *
     * 不走 getAppWidgetOptions 了 —— ColorOS 只给矩形框不给缩放手柄，
     * 按尺寸算出来的结果永远是最初摆放时的样子，改了也没用。
     */
    /**
     * 列数行数完全按用户设置来 —— 不做「按实际宽度自适应」。
     *
     * 之前试过自适应，结果是「我明明设了 7 列，拖一下就变 4 列」，
     * 用户失去控制感。空间不够就让格子挤一点，别偷偷改数字。
     */
    private fun measureGrid(context: Context, appWidgetId: Int): Pair<Int, Int> {
        val prefs = context.getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        val isTallNow = appWidgetId in tallWidgetIds(context)
        // 竖版骨架固定 7 行（3 列 × 7 = 21 个），图标和桌面原图标同尺寸
        val rows = if (isTallNow) 7 else prefs.getInt("widget_rows", 3).coerceIn(1, MAX_ROWS)

        // 两档自动：宽度决定列数。
        //   窄（≤4 格 ≈ 310dp）→ 7 列，每格 39dp，图标舒服
        //   宽（≥5 格）        → 10 列，每格 34dp，刚好塞 30 个
        // 只分两档，不搞数学硬算 —— 避免出现「设 7 列变 4 列」那种失控感
        val wDp = runCatching {
            AppWidgetManager.getInstance(context)
                .getAppWidgetOptions(appWidgetId)
                .getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        }.getOrDefault(0)

        // 竖版（窄高）走 2 列骨架；横版按宽度两档
        val isTall = isTallNow
        val cols = if (isTall) {
            TALL_COLS
        } else when {
            wDp in 1..350 -> 7
            wDp > 350 -> 10
            else -> prefs.getInt("widget_cols", 10).coerceIn(2, MAX_COLS)
        }
        return cols.coerceIn(2, MAX_COLS) to rows
    }

    /** 底板颜色；老数据只有 widget_bg_dark 布尔，这里做兼容 */
    fun widgetBgColorOf(prefs: android.content.SharedPreferences): Int {
        prefs.getInt("widget_bg_color", Int.MIN_VALUE).let { saved ->
            if (saved != Int.MIN_VALUE) return saved
        }
        return if (prefs.getBoolean("widget_bg_dark", false)) 0xFF000000.toInt()
        else 0xFFFFFFFF.toInt()
    }

    /** 可选色板（名称 + 颜色） */
    val BG_COLORS: List<Pair<String, Int>> = listOf(
        "白" to 0xFFFFFFFF.toInt(),
        "雾白" to 0xFFF2F4F7.toInt(),
        "石墨" to 0xFF2C3440.toInt(),
        "墨黑" to 0xFF000000.toInt(),
        "雾蓝" to 0xFF3A6EA5.toInt(),
        "藏青" to 0xFF1F3A5F.toInt(),
        "灰蓝" to 0xFF5A7A96.toInt(),
        "墨绿" to 0xFF3F6B52.toInt(),
        "橄榄" to 0xFF6B7043.toInt(),
        "暖橙" to 0xFFB5651D.toInt(),
        "暗红" to 0xFF8B3A3A.toInt(),
        "藕紫" to 0xFF7A5C8E.toInt(),
        "米黄" to 0xFFC4A566.toInt(),
        "深棕" to 0xFF4A3728.toInt()
    )

    /** 这个实例属于竖版 Provider 吗（决定用 2 列骨架还是 10 列骨架） */
    private fun tallWidgetIds(context: Context): Set<Int> = runCatching {
        AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, QuickWidgetTallProvider::class.java))
            .toSet()
    }.getOrDefault(emptySet())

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
