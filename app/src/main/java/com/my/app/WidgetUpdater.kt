package com.my.app

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import android.util.LruCache
import android.view.View
import android.widget.RemoteViews

/**
 * 桌面插件的渲染器。
 *
 * 插件不是普通界面：只能用 RemoteViews 那盒积木，曲线得先画成 Bitmap 再贴。
 * 图标一律 64px —— 传 Bitmap 走 Binder，总大小碰 1MB 就会整块失效。
 */
object WidgetUpdater {

    private const val MAX_COLS = 10
    /** 竖版骨架是 3 列 —— 行优先折行时步长不同，不能沿用 MAX_COLS */
    private const val TALL_COLS = 3
    private const val MAX_ROWS = 10
    /** 单个格子一格的理想尺寸（dp），用来把插件实际宽高换算成行列数 */
    private const val CELL_DP = 46

    /**
     * 每个插件实例上一次成功下发的视图。forceRebuild 中途失败时拿来兜底，
     * 避免透明占位（widget_stub）留在桌面上变成永久白板。
     */
    private val lastGoodViews = java.util.concurrent.ConcurrentHashMap<Int, RemoteViews>()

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
                    .onSuccess { lastGoodViews[id] = rv }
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
            val wide = cls == QuickWidgetWideProvider::class.java
            for (id in ids) {
                // 先构建：构建失败（例如 filled==0 抛异常）时直接放弃本次重建，
                // 桌面上的旧图标原封不动；绝不能先把透明占位推上去把内容抹掉。
                val fallback = lastGoodViews[id]
                val target = runCatching { build(context, id, wide) }
                    .onFailure {
                        CrashLog.log(context, "强制重建失败", "widgetId=$id", it)
                    }
                    .getOrNull() ?: continue
                runCatching {
                    mgr.updateAppWidget(id, RemoteViews(context.packageName, R.layout.widget_stub))
                    mgr.updateAppWidget(id, target)
                }.onSuccess {
                    lastGoodViews[id] = target
                }.onFailure { e ->
                    // 占位可能已经下发、正式视图却没跟上：先重试正式视图，
                    // 再不行就退回上一次成功的视图，别让桌面停在透明占位上。
                    val retried = runCatching { mgr.updateAppWidget(id, target) }.isSuccess
                    val fallbackApplied = !retried && fallback != null &&
                        runCatching { mgr.updateAppWidget(id, fallback) }.isSuccess
                    val restored = retried || fallbackApplied
                    if (!restored) {
                        CrashLog.log(context, "强制重建失败且无法恢复", "widgetId=$id", e)
                    } else if (fallbackApplied && fallback != null) {
                        // 退回到旧视图了，下一次兜底也应该用它，而不是那份没发出去的 target
                        lastGoodViews[id] = fallback
                    }
                }
            }
        }
    }

    fun build(
        context: Context,
        appWidgetId: Int,
        wide: Boolean
    ): RemoteViews {
        val layoutRes = if (wide) R.layout.widget_quick_wide else R.layout.widget_quick_tall
        val rv = RemoteViews(context.packageName, layoutRes)
        val prefix = "wc"
        // 骨架格子总量：横版 10×10、竖版 3×10，摆位前全部先藏
        val slotCount = if (wide) MAX_COLS * MAX_ROWS else TALL_COLS * MAX_ROWS

        // 按这个实例的拉伸结果算行数、列数（顺带带回实测尺寸，App 内竖版预览要照它还原比例）
        val grid = measureGrid(context, appWidgetId)
        val cols = grid[0]
        val rows = grid[1]
        val capacity = cols * rows
        val res = context.resources
        val pkgName = context.packageName
        val pm = context.packageManager

        // 槽位优先、通知栏兜底 —— 必须和桌面页预览用同一套取数规则，
        // 否则预览和实际上墙的内容会不一致（曾经就是两边各读一份）
        val slotPrefs = context.getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        // 拉伸后的行列写回设置，App 内预览和槽位编辑跟着实际走
        if (wide) {
            if (rows != slotPrefs.getInt("widget_rows", 3)) {
                slotPrefs.edit().putInt("widget_rows", rows).apply()
            }
            // 列数也要写回！之前只写行数，widget_cols 一直停在默认 7，
            // 插件实际 10 列 → App 预览按 7 列排出 4 行、桌面是 10 列 3 行
            if (cols != slotPrefs.getInt("widget_cols", 10)) {
                slotPrefs.edit().putInt("widget_cols", cols).apply()
            }
        } else {
            if (rows != slotPrefs.getInt("tall_rows", MAX_ROWS)) {
                slotPrefs.edit().putInt("tall_rows", rows).apply()
            }
            if (cols != slotPrefs.getInt("tall_cols", TALL_COLS)) {
                slotPrefs.edit().putInt("tall_cols", cols).apply()
            }
            // 桌面上的格子是把插件区域等分的（layout_weight），不是正方形。
            // 存下实测宽高，App 内竖版预览才能长成桌上那个样子。
            if (grid[2] > 0 && grid[3] > 0 &&
                (slotPrefs.getInt("tall_w_dp", 0) != grid[2] || slotPrefs.getInt("tall_h_dp", 0) != grid[3])
            ) {
                slotPrefs.edit()
                    .putInt("tall_w_dp", grid[2])
                    .putInt("tall_h_dp", grid[3])
                    .apply()
            }
        }
        val slotKeyPrefix = if (wide) "wide_slot" else "tall_slot"
        // 显式清空：标记为 true 且 30 格全空 → 空就是空，不许拿通知栏顺序兜底。
        // 标记 true 但槽位有内容（老版本复制/还原后没撤标记的脏状态）以内容为准，不按清空处理
        val explicitlyEmpty = NotifyCore.isSlotSetExplicitlyEmpty(slotPrefs, wide)
        val fallback = selectedApps(context)
        val rawSlots = ArrayList<String?>(capacity)
        for (i in 0 until capacity) {
            // 横竖各存一套：横版读 wide_slot_*，竖版读 tall_slot_*
            val configured = slotPrefs.getString("${slotKeyPrefix}_$i", null)
            rawSlots.add(if (explicitlyEmpty) configured else (configured ?: fallback.getOrNull(i)))
        }
        // 桌面自己的排序（与通知栏独立）：按频率排时只影响上墙顺序，不写回槽位
        val apps = NotifyCore.sortDesktopForDisplay(context, rawSlots)
        // 装不下就藏：拉小只显示放得下的那部分，拉回去自动补齐（槽位数据不动）
        val filled = apps.count { it != null }
        android.util.Log.d(
            "QuickWidget",
            "build id=$appWidgetId cols=$cols rows=$rows capacity=$capacity filled=$filled"
        )
        // 一个格子都没内容就不下发：宁可保留上一版图标，
        // 也不能把插件推成空白（服务刚被杀时最容易读成空）
        if (filled == 0 && !explicitlyEmpty) {
            throw IllegalStateException("no filled slots, keep last known good view")
        }

        // 摆位规则（和通知栏同款均分）：
        // 连续铺满 → 均分：8 个 2 行就是 4+4，5 个就是一整行 5 个
        // 中间留了空洞 → 用户手动摆过位置，照原位尊重
        val lastIdx = apps.indexOfLast { it != null }
        val hasHoles = lastIdx > 0 && apps.subList(0, lastIdx).any { it == null }
        val placed: List<Pair<String, Pair<Int, Int>>> = if (hasHoles) {
            apps.mapIndexedNotNull { i, p ->
                if (p == null) null else p to (i / cols to i % cols)
            }
        } else {
            val usedRows = minOf(rows, (filled + cols - 1) / cols).coerceAtLeast(1)
            val perRow = (filled + usedRows - 1) / usedRows
            apps.filterNotNull().mapIndexed { k, p -> p to (k / perRow to k % perRow) }
        }

        // 行容器：没有内容的行整行藏掉，内容少的插件不留空白
        val usedRows = (placed.maxOfOrNull { it.second.first } ?: -1) + 1
        for (r in 0 until MAX_ROWS) {
            val rowId = res.getIdentifier("${prefix}_row$r", "id", pkgName)
            if (rowId != 0) rv.setViewVisibility(rowId, if (r < usedRows) View.VISIBLE else View.GONE)
        }

        // 先把骨架格子全部藏掉，再按行列放可见的
        for (i in 0 until slotCount) {
            val id = res.getIdentifier("$prefix$i", "id", pkgName)
            if (id != 0) rv.setViewVisibility(id, View.GONE)
        }

        for ((pkg, pos) in placed) {
            val row = pos.first
            val col = pos.second
            // 槽位池是 10 列布局，按「每行实际列数」映射到对应格
            // 横版骨架 10 列一行，竖版骨架 3 列一行 —— 步长不同
            val stride = if (wide) MAX_COLS else TALL_COLS
            val slotIndex = row * stride + col
            val id = res.getIdentifier("$prefix$slotIndex", "id", pkgName)
            if (id == 0) continue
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

            // 点击先发给 receiver：它负责启动 App（不再做按压高亮——那套
            // 染色/恢复机制在进程被冻结时会留下永久白块）
            val pi = WidgetClickReceiver().clickIntent(context, pkg)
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
        // 不能再用 setBackgroundColor：它会把带圆角的 shape 背景整个换成纯色 ColorDrawable，
        // 圆角就没了。Android 12+ 的 RemoteViews 支持 setColorStateList，可直接给
        // 「背景 drawable」上 tint（SRC_IN），shape 和圆角原样保留。
        // 注意 SRC_IN 会把 tint 的 alpha 和底图自身的 alpha 相乘：底图默认
        // widget_bg_white_80 只有 80% 不透明，直接 tint 会让用户选的透明度被额外打八折。
        // 所以先换成同圆角、alpha 更高的 widget_bg_white_95（0xF2），并按底图 alpha
        // 反算 tint alpha，让 widget_bg_alpha 的 0~95 仍对应真实的 0~95%；
        // 100% 时最高只能到 95%（底图 alpha 上限，现有 drawable 里没有 100% 的圆角底板）。
        // Android 11 及以下没有 setColorStateList，保留原来的整块填色（这条老路会丢圆角）。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val baseAlpha = 0xF2
            val desiredAlpha = alpha * 255 / 100
            val tintAlpha = ((desiredAlpha * 255 + baseAlpha / 2) / baseAlpha).coerceIn(0, 255)
            rv.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.widget_bg_white_95)
            rv.setColorStateList(
                R.id.widget_root,
                "setBackgroundTintList",
                ColorStateList.valueOf(
                    Color.argb(
                        tintAlpha,
                        Color.red(widgetBgColorOf(prefs)),
                        Color.green(widgetBgColorOf(prefs)),
                        Color.blue(widgetBgColorOf(prefs))
                    )
                )
            )
        } else {
            rv.setInt(R.id.widget_root, "setBackgroundColor", argb)
        }

        // 记下最近一次构建成功的视图，供 forceRebuild 中途失败时回退
        lastGoodViews[appWidgetId] = rv
        return rv
    }

    /**
     * 行列数从实例的拉伸结果来：宽定列、高定行，一格 46dp 四舍五入。
     * 横版列数保持两档（≤350dp 7 列，更宽 10 列）—— 就是「往左拉」那套，不动；
     * 行数放开到 10 行，往上拉不再卡在 3 行。
     * 竖版同一套折算，只是骨架上限 3 列：拉窄到一列、拉扁到一行都行。
     * 拿不到尺寸时退回设置里存的值。
     * 返回 [列, 行, 实测宽 dp, 实测高 dp]，尺寸拿不到时后两位是 0。
     */
    private fun measureGrid(context: Context, appWidgetId: Int): IntArray {
        val prefs = context.getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        val isTallNow = appWidgetId in tallWidgetIds(context)
        val opts = runCatching {
            AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId)
        }.getOrNull()
        val wDp = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
        val hDp = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) ?: 0

        if (isTallNow) {
            val cols = if (wDp > 0) {
                ((wDp + CELL_DP / 2) / CELL_DP).coerceIn(1, TALL_COLS)
            } else {
                prefs.getInt("tall_cols", TALL_COLS).coerceIn(1, TALL_COLS)
            }
            val rows = if (hDp > 0) {
                ((hDp + CELL_DP / 2) / CELL_DP).coerceIn(1, MAX_ROWS)
            } else {
                prefs.getInt("tall_rows", MAX_ROWS).coerceIn(1, MAX_ROWS)
            }
            return intArrayOf(cols, rows, wDp, hDp)
        }

        // 行数按高度折算（一格 46dp，四舍五入）；拿不到高度时退回旧设置
        val rows = if (hDp > 0) {
            ((hDp + CELL_DP / 2) / CELL_DP).coerceIn(1, MAX_ROWS)
        } else {
            prefs.getInt("widget_rows", 3).coerceIn(1, MAX_ROWS)
        }

        // 列数两档：窄（≤4 格 ≈ 310dp）→ 7 列；宽（≥5 格）→ 10 列。
        // 只分两档，不搞数学硬算 —— 避免出现「设 7 列变 4 列」那种失控感
        val cols = when {
            wDp in 1..350 -> 7
            wDp > 350 -> 10
            else -> prefs.getInt("widget_cols", 10).coerceIn(2, MAX_COLS)
        }
        return intArrayOf(cols.coerceIn(2, MAX_COLS), rows, wDp, hDp)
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

    /** 图标覆盖/图标包变动后必须调用：这个缓存不清，插件会一直显示换之前的旧位图 */
    fun invalidateIconCache() {
        synchronized(iconCache) { iconCache.evictAll() }
    }

    /** 插件图标位图缓存：build 每次重画最多 30 个格子，不缓存的话点一下高亮就全量解码一遍 */
    private val iconCache = LruCache<String, Bitmap>(48)

    private fun iconBitmap(context: Context, pkg: String, size: Int): Bitmap? {
        val key = "$pkg@$size"
        synchronized(iconCache) { iconCache.get(key) }?.let { return it }
        val bmp = decodeIconBitmap(context, pkg, size) ?: return null
        synchronized(iconCache) { iconCache.put(key, bmp) }
        return bmp
    }

    private fun decodeIconBitmap(context: Context, pkg: String, size: Int): Bitmap? = try {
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
}
