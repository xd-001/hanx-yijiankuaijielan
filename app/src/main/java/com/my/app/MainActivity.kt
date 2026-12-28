package com.my.app

import android.Manifest
import android.app.*
import android.content.ComponentName
import android.content.ClipData
import android.content.Context
import android.net.Uri
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.DragEvent
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private val selectedApps = mutableListOf<String>()
    private val hiddenApps = mutableSetOf<String>()
    // 【P2】防社死功能已删除：不再读取/展示 icon_type 选择项。
    // 旧备份里的 icon_type 字段会被忽略，不影响加载（NotifyCore 固定用默认图标）。
    private lateinit var allApps: List<ResolveInfo>
    private lateinit var appsPreviewContainer: LinearLayout
    private lateinit var selectedListContainer: LinearLayout
    /** 永远指向「当前页那条」滚动条，外围代码照旧用它 */
    private lateinit var rootScroll: ViewGroup
    /** 统计页分页容器：一屏一事，上下滑动一屏一停 */
    /** 第一屏主视觉：今日总次数（去卡片化后的唯一焦点） */
    private lateinit var tvHeroNumber: TextView
    private lateinit var tvHeroLabel: TextView
    private lateinit var tvHeroUnit: TextView
    private lateinit var tvHeroDelta: TextView
    private lateinit var tvHeroMeta: TextView
    private lateinit var tvChartScope: TextView
    private lateinit var tvTopTitle: TextView
    private lateinit var tvTopTotal: TextView
    private var clearStatusPill: TextView? = null
    private var statusFabDownX = 0f
    private var statusFabDownY = 0f
    private var statusFabStartX = 0f
    private var statusFabStartY = 0f
    private var statusFabDragging = false
    private var topAppsBox: LinearLayout? = null
    private var tvTopMore: TextView? = null
    private lateinit var homePager: androidx.viewpager2.widget.ViewPager2
    /** 四个页面容器（0 总览固定，1-3 可排序） */
    private val homeSlotViews = ArrayList<LinearLayout>(4)
    private lateinit var pageStack: FrameLayout
    /** 页面内容 → 它自己的滚动容器 */
    private val pageScrolls = LinkedHashMap<View, ViewGroup>()

    /** 第四页：桌面文件夹（插件布局与槽位配置） */
    private lateinit var desktopPage: LinearLayout
    private lateinit var homePage: LinearLayout
    private lateinit var appsPage: LinearLayout
    private lateinit var settingsPage: LinearLayout
    private lateinit var aboutPage: LinearLayout
    private lateinit var guidePage: LinearLayout
    private lateinit var tweaksPage: LinearLayout
    private var tweaksDirty = false
    private lateinit var tvStatus: TextView
    private lateinit var tvStatusSub: TextView
    private lateinit var btnPower: TextView
    private lateinit var chartView: UsageChartView
    private lateinit var tvChartNumber: TextView
    private lateinit var tvChartDelta: TextView
    /** 统计页的档位条与来源切换：果冻滑块分段控件（JellySegments） */
    private lateinit var segRanges: JellySegments
    private lateinit var segSource: JellySegments
    /** 第二屏顶部也放一份来源筛选（合计/通知栏/桌面），和首屏 segSource 双向同步 */
    private lateinit var segSource2: JellySegments
    /** 第二屏折线图上的时间档（和首屏档位条同款、双向同步） */
    private lateinit var segChartRange: JellySegments
    private lateinit var rankContainer: LinearLayout
    /** 占比环形图与它的图例 */
    private var donutView: DonutChartView? = null
    private var donutLegend: LinearLayout? = null
    /** 占比图的呈现方式：0 环形、1 柱形 */
    /** 频率排序反向：最常用的排到最右边（右手拇指好够） */
    private var freqReverse = false
    /** 桌面插件底板：深色底 / 白底 + 不透明度 0~95 */
    private var widgetBgDark = false
    private var widgetBgColor: Int = 0xFFFFFFFF.toInt()
    private var widgetAlpha = 80
    /** 设置页里的插件外观预览 */
    private var widgetPreview: LinearLayout? = null
    /** 环形图各扇区对应的包名，点击时用来定位 */
    private var donutPkgs: List<String?> = emptyList()
    /** 折线当前聚焦的应用，null = 全部 */
    private var selectedPkg: String? = null
    /** 桌面插件布局：每行几个、几行（拿不到拉伸尺寸时的兜底值，实际以拉伸为准） */
    private var widgetCols = 8
    private var widgetRows = 2
    /** 竖版实际拉伸出的行列（WidgetUpdater 每次上墙都会写回来） */
    private var tallCols = 3
    private var tallRows = 10
    /** 竖版插件在桌面上的实测尺寸（WidgetUpdater 拉伸时写回），预览照它还原比例 */
    private var tallWdp = 0
    private var tallHdp = 0
    /** 桌面槽位：下标是槽位号，值是包名（null 表示空位） */
    private val widgetSlots = arrayOfNulls<String>(30)
    /** 统计页四张卡的顺序：0 预览 / 1 占比 / 2 趋势 / 3 排名 */
    /** 相册选图时记住要改哪个应用的图标 */
    private var pendingIconPkg: String? = null
    private var tvChartTitle: TextView? = null
    /** 拖动中的槽位下标（桌面页预览用） */
    private var dragFromIndex = -1
    /** 图标页预览拖动起点 */
    private var pendingBorrowDialog: androidx.appcompat.app.AlertDialog? = null
    private var favoritesDialog: androidx.appcompat.app.AlertDialog? = null
    private var bgDialog: androidx.appcompat.app.AlertDialog? = null
    private var statusDialog: android.app.AlertDialog? = null
    /** 常驻主线程 handler：延时任务要能取消，不能每次 new 一个（页面销毁后还会跑） */
    private val uiHandler = android.os.Handler(android.os.Looper.getMainLooper())
    /** 「背景」那一行本身：切背景时圆形扩散要从它那块长出来 */
    private var bgRowView: View? = null
    private var gridPickDialog: android.app.AlertDialog? = null
    /** 导入收藏夹后要套给谁（null = 只存进收藏夹） */
    private var pendingFavTarget: String? = null
    private val REQ_FAV_IMPORT = 9107
    /** 当前在编辑哪一套桌面：0 = 横版，1 = 竖版 */
    private var deskSet = 0
    /** 列表里「N 次」的时间范围：0 今日 / 1 本周 / 2 本月（全局，点一处全列表跟着变） */
    private var listCountRange = 0
    /** 存储键前缀随套切换 */
    private fun slotKey(i: Int) = if (deskSet == 0) "wide_slot_$i" else "tall_slot_$i"

    /** 当前那套桌面（横/竖）实际能显示的格子数；槽位池上限 30。实时读 prefs，不用可能过期的内存缓存 */
    private fun widgetDisplayCapacity(): Int {
        val p = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        val cols = if (deskSet == 1) p.getInt("tall_cols", 3).coerceIn(1, 3) else p.getInt("widget_cols", 7).coerceIn(2, 10)
        val rows = if (deskSet == 1) p.getInt("tall_rows", 10).coerceIn(1, 10) else p.getInt("widget_rows", 3).coerceIn(1, 10)
        return minOf(cols * rows, 30)
    }

    /** 按当前 deskSet 重新读一遍槽位（切换横竖、保存后调用） */
    private fun loadWidgetSlots() {
        val prefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        for (i in widgetSlots.indices) {
            widgetSlots[i] = prefs.getString(slotKey(i), null)
        }
    }

    /** 统一选择器的目标：通知栏 / 桌面槽位 */
    private val TARGET_NOTIFY = 0
    private val TARGET_WIDGET = 1
    /** 图标选择列表排序：0 字母 / 1 安装时间新在前 / 2 使用频率高在前 */
    private var pickerSort = 0
    /** 统计来源筛选：0 合计 / 1 通知栏 / 2 桌面插件 */
    private var statSource = 0
    /** 桌面插件是否跟随通知栏（开着时槽位自动对齐已选列表） */
    private var followWide = false
    private var followTall = false
    @Suppress("unused") private var srcChips: List<Pair<TextView, Int>> = emptyList()
    /** 图标页里「常用靠右」行，切换后要就地改值文字 */
    private var barBox: LinearLayout? = null
    private var barCard: LinearLayout? = null
    /** 柱状默认显示条数，点「展开全部」后放开 */
    private var barsLimit = 8
    /** 饼图卡（原来的 rankCard 现在只装占比） */
    private var pieCard: LinearLayout? = null
    private lateinit var tvRankTitle: TextView
    private var chartRange = 0
    // 外观令牌：背景档位与强调色各自独立，用户爱怎么搭就怎么搭
    private lateinit var palette: AppTheme
    // 所有背景选项共用同一套 Clear 皮肤；背景只决定底色氛围，不再切走卡片/光晕系统
    private val isClearFamily: Boolean
        get() = true
    private val isProStyle: Boolean
        get() = palette.isPro

    // 细纸纹颗粒：模拟 feTurbulence 微噪点，去掉纯渐变/纯色的「塑料平滑感」。
    // 只在 onDraw 里用，alpha 按明暗动态压到 1.8% 量级（0x0A~0x14）。
    private val grainBitmap: android.graphics.Bitmap by lazy { makeGrainBitmap() }
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
    }

    /** 生成一张 128×128 的灰阶噪点图，平铺到背景上模拟纸张颗粒 */
    private fun makeGrainBitmap(): android.graphics.Bitmap {
        val size = 128
        val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val px = IntArray(size * size)
        val rnd = java.util.Random(42)  // 固定种子，避免每次重建闪变
        for (i in px.indices) {
            val v = rnd.nextInt(255)
            px[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        bmp.setPixels(px, 0, size, 0, 0, size, size)
        return bmp
    }

    private val RANK_COLLAPSED = 6

    private val REQ_EXPORT_USAGE = 3001
    private val REQ_IMPORT_USAGE = 3002

    private lateinit var bottomNav: View
    private lateinit var navTabs: JellySegments
    private lateinit var rootFrame: FrameLayout
    /** 「每行显示几个图标」滑块：拖它的时候不能被当成翻页手势 */
    private var columnSeekBar: SeekBar? = null
    private lateinit var statusFloat: FrameLayout
    private var navHidden = false

    // 状态卡：位置（顶部/底部）与形态（卡片/细条/仅按钮）是两个独立开关
    companion object {
        // 重建 Activity 时跨实例传递「回到哪一页、滚到哪」
        private var restorePageIndex = -1
        private var restoreScrollY = 0
        private var restoreHomeItem = -1
        /** 相册选图的请求码 */
        private const val REQ_PICK_ICON = 4201
        /** 自定义背景图（系统文件选择器） */
        private const val REQ_BG_IMAGE = 3003
    }

    private val STATUS_TOP = 0
    private val STATUS_BOTTOM = 1
    private val STYLE_CARD = 0
    private val STYLE_STRIP = 1
    private val STYLE_BUTTON = 2
    private var statusPosition = STATUS_TOP
    private var statusStyle = STYLE_STRIP

    /** 0 监测 / 1 应用 / 2 设置 / 3 关于 / 4 使用说明 */
    private var currentPageIndex = 0

    // 应用列表偏好：是否隐藏系统应用；已添加应用在多选里的位置（0 保持 / 1 置顶 / 2 置底）
    private var hideSystemApps = false
    /** 桌面页自己的一套选择器参数，和图标页互不影响（B 方案：两套独立系统） */
    private var deskHideSystem = false
    private var deskPickerSort = 0
    /** 统计页三张预览各自是否显示（默认全关，只看用户主动打开的） */
    private var showNotiPreview = false
    private var showWidePreview = false
    private var showTallPreview = false
    /** 折线图的来源过滤：null 合计 / "n" 通知栏 / "w" 桌面 */
    private var chartSource: String? = null
    private var addedPosition = 0
    private var deskAddedPosition = 0

    /** 本次启动新出现的应用（对比 known_apps），多选时标「新」并靠前 */
    private var newApps: Set<String> = emptySet()

    /** 预览里第一次点中的格子；再点另一个就交换 */
    private var swapIndex = -1

    /** 预览格里每个位置的 ImageView，交换动画要用它算位移 */
    private val previewCells = mutableMapOf<Int, ImageView>()

    /** 正在拖拽预览图标：期间不许翻页，否则手一动就滑走了 */
    private var previewDragLocked = false

    /** 启动页：0 统计 / 1 图标 */
    private var startPage = 0

    private var currentPageView: View? = null
    private var rankExpanded = false

    /** 2.0 全局字号：attachBaseContext 时在系统字体大小之上再乘 tw_font_scale（所有 sp 文字一起缩放） */
    override fun attachBaseContext(newBase: Context) {
        var ctx = newBase
        try {
            val p = newBase.getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
            val pct = p.getInt(UiTweaks.K_FONT_SCALE, 100)
            if (pct != 100) {
                val cfg = android.content.res.Configuration(newBase.resources.configuration)
                // 乘而不是覆盖：用户在系统里调大的字体不能被本 App 硬拉回去
                cfg.fontScale = newBase.resources.configuration.fontScale * pct / 100f
                ctx = newBase.createConfigurationContext(cfg)
            }
        } catch (e: Exception) { }
        super.attachBaseContext(ctx)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        CrashLog.install(this)
        ExitLog.collect(this)
        // 自动清理低频应用（开了才跑，内部每天最多一次）。放在读 selected_apps 之前，读到的就是清理后的列表
        val autoPruned = runCatching { AutoPrune.maybeRun(this) }.getOrDefault(emptyList())
        // 打开 App 也是一次唤醒机会：杀掉后用户点进来，顺手把服务拉起来
        runCatching { NotifyCore.ensureRunning(this) }
        if (autoPruned.isNotEmpty()) {
            runCatching { NotifyCore.refreshNotification(this) }
            runCatching { WidgetUpdater.refreshAll(this) }
        }
        super.onCreate(savedInstanceState)
        // 进程被系统回收后重建：恢复目标从 Bundle 读，不只依赖进程内静态字段
        if (savedInstanceState != null) {
            restorePageIndex = savedInstanceState.getInt("dsh_restore_page", -1)
            restoreScrollY = savedInstanceState.getInt("dsh_restore_scroll", 0)
            restoreHomeItem = savedInstanceState.getInt("dsh_restore_home_item", -1)
        }
        // 从外观微调离开触发的重建：强制落到目标页且不沿用微调页的滚动位置
        if (UiTweaks.forcePage >= 0) {
            restorePageIndex = UiTweaks.forcePage
            restoreScrollY = UiTweaks.forceScrollY
            UiTweaks.forcePage = -1
        }
        // glassify：卡片改半透明，透出底层的渐变底板和光斑（毛玻璃观感）
        UiTweaks.reload(this)
        palette = AppTheme.current(this).glassify()
        // recreate 的空窗期露出的是窗口底色 —— 默认白，切夜间时会"白→突然黑"。
        // 把底色染成当前主题的背景色，空窗就是平滑的。
        // decorView 底色置空：状态栏透明后要露出的是光场，不是一层纯色（纯色会和内容区断开）
        window?.decorView?.background = null
        // 底部小白条区域也染成主题色（观感上沉浸），手势条颜色跟随明暗：
        // 浅色背景给深色手势条，深色背景给浅色手势条
        // 全屏沉浸：两栏都透明，光场铺到最顶和最底，内容靠 insets 避让。
        // 之前只做了状态栏透明、导航栏染底色，结果上下一深一浅，像给屏幕套了个框。
        window?.let { w ->
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(w, false)
            // 主题里若带 fitsSystemWindows，上面的调用会被吃掉；这个 flag 强制让内容铺到最边
            @Suppress("DEPRECATION")
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
            w.statusBarColor = android.graphics.Color.TRANSPARENT
            w.navigationBarColor = android.graphics.Color.TRANSPARENT
            androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).apply {
                isAppearanceLightStatusBars = !palette.isDark
                isAppearanceLightNavigationBars = !palette.isDark
            }
        }
        // 主题切换 crossfade：旧截图盖在顶层慢慢淡出，露出底下已就绪的新界面
        ThemeCrossfade.attach(this)
        val uiPrefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        statusPosition = uiPrefs.getInt("status_position", STATUS_TOP)
        statusStyle = uiPrefs.getInt("status_style", STYLE_STRIP)
        hideSystemApps = uiPrefs.getBoolean("hide_system_apps", false)
        deskHideSystem = uiPrefs.getBoolean("desk_hide_system", false)
        deskPickerSort = uiPrefs.getInt("desk_picker_sort", pickerSort).coerceIn(0, 3)
        showNotiPreview = uiPrefs.getBoolean("show_noti_preview", false)
        showWidePreview = uiPrefs.getBoolean("show_wide_preview", false)
        showTallPreview = uiPrefs.getBoolean("show_tall_preview", false)
        addedPosition = uiPrefs.getInt("added_position", 0)
        deskAddedPosition = uiPrefs.getInt("desk_added_position", addedPosition)
        startPage = uiPrefs.getInt("start_page", 0)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        val pm = packageManager
        allApps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val prefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        
        freqReverse = prefs.getBoolean("freq_reverse", false)
        widgetBgDark = prefs.getBoolean("widget_bg_dark", false)
        widgetBgColor = prefs.getInt("widget_bg_color", Int.MIN_VALUE).let {
            if (it != Int.MIN_VALUE) it
            else if (widgetBgDark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        widgetAlpha = prefs.getInt("widget_bg_alpha", 80)
        widgetCols = prefs.getInt("widget_cols", 7).coerceIn(2, 10)
        pickerSort = prefs.getInt("picker_sort", 0).coerceIn(0, 3)
        followWide = prefs.getBoolean("widget_follow_wide", prefs.getBoolean("widget_follow_notify", false))
        followTall = prefs.getBoolean("widget_follow_tall", false)
        widgetRows = prefs.getInt("widget_rows", 3).coerceIn(1, 10)
        tallCols = prefs.getInt("tall_cols", 3).coerceIn(1, 3)
        tallRows = prefs.getInt("tall_rows", 10).coerceIn(1, 10)
        tallWdp = prefs.getInt("tall_w_dp", 0).coerceIn(0, 2000)
        tallHdp = prefs.getInt("tall_h_dp", 0).coerceIn(0, 4000)
        deskSet = prefs.getInt("desk_set", 0)

        // 一次性迁移：横竖分家之前只有 widget_slot_*，统一搬进 wide_slot_*
        if (prefs.getString("wide_slot_0", null) == null &&
            prefs.getString("widget_slot_0", null) != null
        ) {
            val ed = prefs.edit()
            for (i in 0 until 30) {
                prefs.getString("widget_slot_$i", null)?.let { ed.putString("wide_slot_$i", it) }
            }
            ed.apply()
        }
        loadWidgetSlots()
        // 自愈：老版本可能留下「标记说竖版/横版已清空、槽位却有内容」的脏状态，按真实内容纠回
        NotifyCore.healSlotEmptyFlags(prefs)
        val savedApps = prefs.getString("selected_apps", "") ?: ""
        if (savedApps.isNotEmpty()) {
            selectedApps.addAll(savedApps.split(","))
        }
        
        val savedHidden = prefs.getString("hidden_apps", "") ?: ""
        if (savedHidden.isNotEmpty()) {
            hiddenApps.addAll(savedHidden.split(","))
        }

        val homeBottomPad = if (statusPosition == STATUS_BOTTOM) 196 else 118
        homePage = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // 分页容器自己管左右边界，外层不再留 40dp 横向内边距
            setPadding(0, 0, 0, 0)
        }
        // 两屏结构：0 总览（只放结论）/ 1 详情（占比 + 趋势 + 排名，内部竖向滚动）
        // 四屏会把信息切得太碎，一屏又太挤 —— 两屏刚好是"结论 → 细节"的阅读路径
        for (i in 0 until 2) {
            homeSlotViews.add(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                // 详情屏内容长，底部要留够：状态悬浮条 + 导航 + 余量，否则最后一行被压住
                val bottom = 236f   // 两屏内容都长，底部统一留足悬浮条 + 导航
                setPadding(40, dpToPx(24f), 40, dpToPx(bottom))
            })
        }
        homePager = androidx.viewpager2.widget.ViewPager2(this).apply {
            orientation = androidx.viewpager2.widget.ViewPager2.ORIENTATION_VERTICAL
            // 只有四屏，全部常驻，切换零延迟
            offscreenPageLimit = 4
            isUserInputEnabled = true
            adapter = HomeSlotAdapter()
            // 翻页动画：离屏的页面淡出并轻微缩小，视觉上是"切片滑走"而不是"整块平移"
            setPageTransformer { page, position ->
                val absPos = kotlin.math.abs(position).coerceIn(0f, 1f)
                page.alpha = 1f - absPos * 0.55f
                page.scaleY = 1f - absPos * 0.05f
                page.translationY = position * dpToPx(18f).toFloat()
            }
        }
        homePage.addView(homePager, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT
        ))

        val pageBottomPad = dpToPx(if (statusPosition == STATUS_BOTTOM) 210f else 110f)
        appsPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 32, 40, pageBottomPad) }
        settingsPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 32, 40, pageBottomPad) }
        desktopPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 32, 40, pageBottomPad) }
        aboutPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 32, 40, 110) }
        guidePage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 32, 40, 110) }
        tweaksPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 32, 40, pageBottomPad) }

        // 【2.0】每页各自一条滚动，重叠摆放：
        // 拖动时相邻页能真正并排出现，而不是被纵向堆叠挤成一片黑
        pageStack = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
        }
        pageScrolls[homePage] = attachPage(homePage, visible = true)
        pageScrolls[appsPage] = attachPage(appsPage, visible = false)
        pageScrolls[desktopPage] = attachPage(desktopPage, visible = false)
        pageScrolls[settingsPage] = attachPage(settingsPage, visible = false)
        pageScrolls[aboutPage] = attachPage(aboutPage, visible = false)
        pageScrolls[guidePage] = attachPage(guidePage, visible = false)
        pageScrolls[tweaksPage] = attachPage(tweaksPage, visible = false)
        rootScroll = pageScrolls[homePage]!!

        rootFrame = FrameLayout(this)
        // 状态栏透明后内容会顶到栏下，这里把整棵视图往下让出状态栏高度（只让一次）
        rootFrame.setOnApplyWindowInsetsListener { v, insets ->
            // 全屏沉浸下，上下都要避让：上给状态栏/挖孔，下给手势条
            val top = if (android.os.Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(
                    android.view.WindowInsets.Type.statusBars() or
                        android.view.WindowInsets.Type.displayCutout()
                ).top
            } else {
                @Suppress("DEPRECATION") insets.systemWindowInsetTop
            }
            val bottom = if (android.os.Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom
            } else {
                @Suppress("DEPRECATION") insets.systemWindowInsetBottom
            }
            if (v.paddingTop != top || v.paddingBottom != bottom) {
                v.setPadding(v.paddingLeft, top, v.paddingRight, bottom)
            }
            insets
        }
        rootFrame.requestApplyInsets()
        // 毛玻璃底板铺在最底层：渐变 + 主题色光斑，卡片半透明地浮在上面
        // 光场挂在 decorView 最底层：铺满整屏（含状态栏区域），rootFrame 的 insets padding 影响不到它
        val decorHost = window?.decorView as? android.view.ViewGroup
        if (decorHost != null) {
            decorHost.addView(
                buildGlassBackground(),
                0,
                android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
        rootFrame.addView(
            pageStack,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        bottomNav = buildBottomNav()
        rootFrame.addView(
            bottomNav,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dpToPx(56f),
                Gravity.BOTTOM
            ).apply {
                leftMargin = dpToPx(28f)
                rightMargin = dpToPx(28f)
                bottomMargin = dpToPx(18f)
            }
        )
        statusFloat = FrameLayout(this).apply { visibility = View.GONE }
        rootFrame.addView(
            statusFloat,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply {
                leftMargin = dpToPx(28f)
                rightMargin = dpToPx(28f)
                bottomMargin = dpToPx(82f)
            }
        )
        // 可拖动悬浮状态按钮：小圆形玻璃，不放文字；所有页面、所有滚动位置都常驻
        val floatingStatus = buildFloatingStatusButton()
        clearStatusPill = floatingStatus
        rootFrame.addView(floatingStatus, FrameLayout.LayoutParams(
            dpToPx(54f), dpToPx(54f), Gravity.TOP or Gravity.START
        ))
        floatingStatus.post { placeFloatingStatus(floatingStatus) }

        setContentView(rootFrame)
        // 必须放在 setContentView 之后：之前 DecorView 还没建出来，
        // 调 window.insetsController 会 NPE（1.3.0 的崩溃就是这么来的）
        applySystemBars()
        importBonusIcons()

        buildHomeDashboard()
        buildSettingsPage()
        buildDesktopPage()
        maybeShowOnboarding()

        appsPage.addView(TextView(this).apply {
            text = "通知与排序"
            textSize = 18f
            setTextColor(palette.textPrimary)
            setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL), android.graphics.Typeface.NORMAL)
            setPadding(0, 10, 0, 8)
        })

        // 【P2】"防社死"图标伪装 UI 已移除（作者确认无效）。
        // 旧配置里的 icon_type 字段被忽略，不会导致崩溃或行为漂移。

        // 应用页也放一份预览：增删/排序时当场看到效果，不用切回监测页
        val appsPreviewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(14f), dpToPx(12f), dpToPx(14f), dpToPx(10f))
            background = roundedBg(palette.card, 16f)
        }
        appsPreviewCard.addView(TextView(this).apply {
            text = "通知栏预览（改完立刻可见）"
            textSize = 11f
            setTextColor(palette.textSecondary)
        })
        appsPreviewContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpToPx(8f), 0, dpToPx(2f))
            background = roundedBg(palette.cardSoft, 10f)
        }
        appsPreviewCard.addView(appsPreviewContainer)
        appsPage.addView(
            appsPreviewCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dpToPx(4f) }
        )

        val optParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dpToPx(8f) }
        appsPage.addView(
            buildSortModeRow("排序方式", NotifyCore.getSortMode(this)) { mode ->
                getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE).edit()
                    .putInt("sort_mode", mode).apply()
                NotifyCore.scheduleRefresh(this)
                recreateKeepingPage()
            }, optParams
        )
        // 图标包三选一：原生（纯系统）/ 猫猫（仅带图标资源的渠道包）/ 自定义（你逐个挑的图标）。
        // 「自定义」的挑法：已选队列里点行尾「图标」，收藏夹/相册/借用随便选。
        run {
            val packRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dpToPx(14f), dpToPx(12f), dpToPx(14f), dpToPx(12f))
                background = roundedBg(palette.card, 12f)
            }
            packRow.addView(TextView(this).apply {
                text = "图标包"
                textSize = 13f
                setTextColor(palette.textPrimary)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            // 分段控件的下标和模式值在 noIcons 渠道错一位（没有「猫猫」这一档）
            val mode = AppIcons.iconPackMode(this)
            val hasCat = BuildConfig.HAS_ICON_PACK
            val curIdx = if (hasCat) mode else if (mode == 2) 1 else 0
            packRow.addView(segmentControl(
                if (hasCat) listOf("原生", "猫猫", "自定义") else listOf("原生", "自定义"),
                curIdx
            ) { which ->
                val m = if (hasCat) which else if (which == 1) 2 else 0
                // 滑块滑完（约 230ms）再重建页面，不然动画刚起步就被拆了
                afterJelly { applyIconPack(m) }
            })
            appsPage.addView(packRow, optParams)
        }
        // 常用 APP 靠哪边：只在「按频率」排序下才有意义，其它模式直接不显示
        if (NotifyCore.getSortMode(this) == NotifyCore.SORT_FREQ_ALL) {
            appsPage.addView(buildFreqSideRow(freqReverse) { right ->
                freqReverse = right
                getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
                    .edit().putBoolean("freq_reverse", freqReverse).apply()
                NotifyCore.scheduleRefresh(this)
                refreshUI()
                Toast.makeText(this, if (freqReverse) "最常用的排到右边" else "最常用的回到左边", Toast.LENGTH_SHORT).show()
            }, optParams)
        }

        // 隐藏不用的应用：安静的白卡条目（原来是一大块灰底，像禁用的按钮）
        val hideAppsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(14f), dpToPx(12f), dpToPx(12f), dpToPx(12f))
            background = roundedBg(palette.card, 12f)
            setOnClickListener { showHideAppsDialog() }
            addView(TextView(this@MainActivity).apply {
                text = "隐藏不用的应用"
                textSize = 13f
                setTextColor(palette.textPrimary)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@MainActivity).apply {
                text = "›"
                textSize = 15f
                setTextColor(palette.textTertiary)
            })
        }
        appsPage.addView(hideAppsRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dpToPx(16f); bottomMargin = dpToPx(10f) })

        appsPage.addView(heroButton("打开网格极速多选") { showUnifiedPicker(TARGET_NOTIFY) }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dpToPx(12f) })

        // 一周没怎么用的应用：日均 < 1 次（一周总数 < 7）
        idleAppsCard()?.let { appsPage.addView(it) }

        appsPage.addView(TextView(this).apply { text = "已选队列"; textSize = 13f; setPadding(0, dpToPx(12f), 0, dpToPx(8f)); setTextColor(palette.textSecondary) })

        selectedListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        appsPage.addView(selectedListContainer)

        updateStatus()
        refreshUI()

        newApps = detectNewApps()

        // 重建恢复优先于启动页设置；恢复完必须消费掉目标，不能再被 startPage 覆盖
        val pendingRestore = restorePageIndex
        if (pendingRestore >= 0) {
            val target = when (pendingRestore) {
                1 -> appsPage
                2 -> settingsPage
                3 -> aboutPage
                4 -> guidePage
                5 -> desktopPage
                else -> homePage
            }
            val y = restoreScrollY
            restorePageIndex = -1
            restoreScrollY = 0
            showPage(target)
            if (y > 0) rootScroll.post { rootScroll.scrollTo(0, y) }
            if (UiTweaks.openTweaksOnce) { UiTweaks.openTweaksOnce = false; showPage(tweaksPage) }
        } else if (startPage == 1) {
            showPage(appsPage)
        } else if (startPage >= 2) {
            // 先定 deskSet 再读槽位；这里只切布局，不能 saveData，否则会把横版数据写进竖版键
            deskSet = if (startPage == 3) 1 else 0
            loadWidgetSlots()
            showPage(desktopPage)
        } else if (currentPageView == null) {
            // 默认停在统计页时不会走 showPage，这里补上，否则滑动找不到起点
            currentPageView = homePage
        }

        // 首次打开（或清数据后重装）先把使用说明摆到眼前，省得用户不知道要去放行自启
        val firstRunPrefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        if (!firstRunPrefs.getBoolean("guide_shown", false)) {
            firstRunPrefs.edit().putBoolean("guide_shown", true).apply()
            showPage(guidePage)
        }

    }

    /** 重建 Activity 后回到原来的页面与滚动位置；不这么做，改个主题就被弹回主页 */
    /** 主题切换专用：截旧屏盖住 → 重建（空窗被盖住）→ 新界面就绪后旧屏淡出 */
    private fun fadeRecreate() {
        if (UiTweaks.motionScale <= 0.01f) {
            recreateKeepingPage()
            return
        }
        ThemeCrossfade.capture(this)
        recreateKeepingPage()
    }

    private fun recreateKeepingPage() {
        restorePageIndex = currentPageIndex
        restoreScrollY = if (::rootScroll.isInitialized) rootScroll.scrollY else 0
        restoreHomeItem = if (::homePager.isInitialized) homePager.currentItem else -1
        recreate()
    }

    private fun pageIndexFor(page: View): Int = when (page) {
        appsPage -> 1
        settingsPage, tweaksPage -> 2
        aboutPage -> 3
        guidePage -> 4
        desktopPage -> 5
        else -> 0
    }

    private fun showPage(page: View) {
        // 从外观微调离开时如果动过滑杆：重建一次让全局（背景/卡片/导航）都按新参数重画，
        // 并把目标页带给重建后的 Activity，观感上就是直接切过去了。
        if (currentPageView === tweaksPage && page !== tweaksPage && tweaksDirty) {
            tweaksDirty = false
            UiTweaks.forcePage = pageIndexFor(page)
            UiTweaks.forceScrollY = 0
            fadeRecreate()
            return
        }
        currentPageIndex = when (page) {
            appsPage -> 1
            settingsPage, tweaksPage -> 2
            aboutPage -> 3
            guidePage -> 4
            desktopPage -> 5
            else -> 0
        }
        currentPageView = page
        dragging = false
        animateRunning = false
        dragFromScroll = null
        dragToScroll = null
        dragToContent = null
        for ((content, scroll) in pageScrolls) {
            // 点导航打断滑动动画时，把位移和透明度归零，避免页面歪着
            scroll.animate().cancel()
            scroll.translationX = 0f
            scroll.alpha = 1f
            scroll.visibility = if (content === page) View.VISIBLE else View.GONE
        }
        // rootScroll 始终指向当前页那条，外围代码不用改
        pageScrolls[page]?.let { rootScroll = it }
        if (page === settingsPage) buildSettingsPage()   // 每次进入重建，右侧数值保持最新
        if (page === desktopPage) buildDesktopPage()
        if (page === aboutPage) buildAboutPage()
        if (page === guidePage) buildGuidePage()
        if (page === tweaksPage) buildTweaksPage()
        if (::statusFloat.isInitialized) {
            val mainPages = page === homePage || page === appsPage ||
                page === desktopPage || page === settingsPage
            statusFloat.visibility =
                if (mainPages && !isClearFamily &&
                    statusPosition == STATUS_BOTTOM) View.VISIBLE else View.GONE
        }
        if (::bottomNav.isInitialized) {
            // 换页时把导航重新露出来，别让下一页一进来就看不到导航
            navHidden = false
            bottomNav.animate().cancel()
            bottomNav.translationY = 0f
            if (::statusFloat.isInitialized) {
                statusFloat.animate().cancel()
                statusFloat.translationY = 0f
            }
        }
        // 不重置滚动：每页有自己的滚动条，切回来应该停在原处
        updateNav(page)
        // 底部状态按钮全页常驻，每次切页都刷新，别把首页的旧状态带过去
        updateStatus()
        if (page === homePage) updateDashboard()
    }

    private fun updateStatus() {
        if (!::tvStatus.isInitialized) return
        val running = NotifyCore.isNotificationAlive(this)
        // 刚启动 FGS 时通知可能晚几百毫秒到一两秒，期间别闪一下红色「已停止」吓人
        val starting = !running && !NotifyCore.isStoppedByUser(this)
        val activeColor = if (!palette.isDark) {
            ensureReadable(palette.accent)
        } else palette.accent
        tvStatus.text = when {
            running -> "● 运行中"
            starting -> "● 启动中…"
            else -> "● 已停止"
        }
        tvStatus.setTextColor(
            when {
                running -> activeColor
                starting -> palette.textSecondary
                else -> palette.dangerText
            }
        )
        // 总数已经在首屏大数字里讲过了，这里只讲服务状态，别再重复一个口径可能不同的数字
        tvStatusSub.text = if (running) {
            "已选 ${selectedApps.size} 个应用 · 快捷入口已就绪"
        } else if (starting) {
            "已选 ${selectedApps.size} 个应用 · 正在启动快捷入口"
        } else {
            "已选 ${selectedApps.size} 个应用 · 点击右侧按钮启动"
        }
        btnPower.text = if (running) "Ⅱ" else "▶"
        btnPower.setTextColor(
            when {
                running -> activeColor
                starting -> palette.textSecondary
                else -> palette.dangerText
            }
        )
        val powerRadius = when (statusStyle) {
            STYLE_STRIP -> 18f
            STYLE_BUTTON -> 28f
            else -> 23f
        }
        btnPower.background = roundedGlass(
            when {
                running -> palette.accentSoft
                starting -> palette.accentSoft
                else -> palette.dangerBg
            },
            powerRadius
        )
        clearStatusPill?.let { pill ->
            pill.text = when {
                running -> "Ⅱ"
                starting -> "…"
                else -> "▶"
            }
            pill.setTextColor(
                when {
                    running -> activeColor
                    starting -> palette.textSecondary
                    else -> palette.dangerText
                }
            )
            pill.background = roundedGlass(
                statusTintFill(if (running || starting) palette.accent else palette.dangerText),
                27f
            )
            pill.contentDescription = when {
                running -> "通知服务运行中，点按暂停，按住可拖动"
                starting -> "通知服务启动中，按住可拖动"
                else -> "通知服务已停止，点按开启，按住可拖动"
            }
        }
    }

    override fun onDestroy() {
        // 延时任务全部作废：页面没了还在操作旧视图，轻则画废视图，重则 NPE
        uiHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        if (::selectedListContainer.isInitialized) {
            // 后台期间看门狗可能清过低频应用：先把内存对回 prefs 再刷界面。
            // 否则 refreshUI → copyFromNotificationTo → saveData 会把旧列表原样写回，
            // 被清的应用当场复活（跟随开关开着时回前台那一瞬间就发生）。
            val prefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
            fun splitPref(key: String) = (prefs.getString(key, "") ?: "")
                .split(",").filter { it.isNotEmpty() }
            selectedApps.clear(); selectedApps.addAll(splitPref("selected_apps"))
            hiddenApps.clear(); hiddenApps.addAll(splitPref("hidden_apps"))
            loadWidgetSlots()
            refreshUI()
            // startForegroundService 是异步的：通知真正挂出来后再刷新一次，别把刚启动误显示成「已停止」
            scheduleServiceStateRefresh()
        }
    }

    private var serviceStateRefreshTries = 0
    private val serviceStateRefreshTask = object : Runnable {
        override fun run() {
            if (!::tvStatus.isInitialized) return
            updateStatus()
            updateDashboard()
            val waiting = !NotifyCore.isNotificationAlive(this@MainActivity) &&
                !NotifyCore.isStoppedByUser(this@MainActivity)
            if (waiting && serviceStateRefreshTries < 40) {
                serviceStateRefreshTries++
                uiHandler.postDelayed(this, if (serviceStateRefreshTries < 8) 400L else 1000L)
            } else {
                serviceStateRefreshTries = 0
            }
        }
    }

    private fun scheduleServiceStateRefresh() {
        serviceStateRefreshTries = 0
        uiHandler.removeCallbacks(serviceStateRefreshTask)
        serviceStateRefreshTask.run()
    }

    @Deprecated("Deprecated in Java")
    /** 跟手拖拽：手指按住不放时页面跟着走，松手才决定切过去还是弹回 */
    private var dragFromScroll: ViewGroup? = null
    private var dragToScroll: ViewGroup? = null
    /** 目标页的「内容 View」——finishPageSwitch / updateNav 要的是它，不是 ScrollView */
    private var dragToContent: View? = null

    /** 点导航切页的动画进行中：防止连点叠影 */
    private var animateRunning = false
    private var dragDir = 1
    private var dragging = false

    // 横向滑动的起点与时间，用于判定是「翻页」还是「点了一下」
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchDownAt = 0L
    private var swipeConsumed = false
    /** 本次触摸起手在滑块上：拖动滑块不该被当成翻页 */
    private var swipeBlocked = false
    /** 所有需要「不参与翻页」的滑块（页面重建后会重新登记） */
    private val trackedSeekBars = ArrayList<SeekBar>()

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = ev.x
                touchDownY = ev.y
                touchDownAt = ev.eventTime
                swipeConsumed = false
                dragging = false
                // 滑块、通知栏预览区都不参与翻页：
                // 预览区要留给长按拖拽和点选交换，否则手指一歪就切成翻页
                swipeBlocked = isOnColumnSeekBar(ev.rawX, ev.rawY) ||
                    isOnPreviewArea(ev.rawX, ev.rawY)
            }

            MotionEvent.ACTION_MOVE -> {
                if (!swipeBlocked && !previewDragLocked) {
                    val dx = ev.x - touchDownX
                    val dy = ev.y - touchDownY

                    if (!dragging && abs(dx) > dpToPx(14f) && abs(dx) > abs(dy) * 1.2f) {
                        if (beginDrag(if (dx < 0) 1 else -1)) {
                            dragging = true
                            swipeConsumed = true
                        }
                    }
                    if (dragging) {
                        updateDrag(dx)
                        return true   // 跟手期间独吞事件，页面不跟着滚
                    }
                }
            }

            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    val dx = ev.x - touchDownX
                    val pass = abs(dx) > widthPx() * 0.26f
                    settleDrag(pass)
                    dragging = false
                    return true       // 吞掉抬手，避免穿透成点击
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                // 手势被取消时必须弹回，不能把被取消的滑动当成翻页
                if (dragging) {
                    settleDrag(false)
                    dragging = false
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun widthPx(): Float {
        val w = if (::rootFrame.isInitialized && rootFrame.width > 0) rootFrame.width
                else resources.displayMetrics.widthPixels
        return w.toFloat()
    }

    /** 准备跟手：把相邻页摆到屏幕外并显示出来 */
    private fun beginDrag(dir: Int): Boolean {
        // 桌面页必须在这个列表里，否则左右滑会直接跳过它
        val pages = listOf(homePage, appsPage, desktopPage, settingsPage)
        val idx = pages.indexOfFirst { it === currentPageView }
        if (idx < 0) return false
        val target = idx + dir
        if (target !in pages.indices) return false

        val from = pages[idx]
        val to = pages[target]

        // 目标页内容先备好，滑入时不会露旧内容
        if (to === settingsPage) buildSettingsPage()
        if (to === desktopPage) buildDesktopPage()
        if (to === aboutPage) buildAboutPage()

        val fromScroll = pageScrolls[from] ?: return false
        val toScroll = pageScrolls[to] ?: return false

        for ((content, scroll) in pageScrolls) {
            if (content !== from && content !== to) scroll.visibility = View.GONE
        }

        toScroll.visibility = View.VISIBLE
        toScroll.translationX = dir * widthPx()
        toScroll.alpha = 0.7f

        dragFromScroll = fromScroll
        dragToScroll = toScroll
        dragToContent = to
        dragDir = dir
        return true
    }

    /** 手指移动时实时位移：当前页跟着走，邻页从边上带进来 */
    private fun updateDrag(dx: Float) {
        val from = dragFromScroll ?: return
        val to = dragToScroll ?: return
        val w = widthPx()

        from.translationX = dx
        to.translationX = dragDir * w + dx

        val progress = (abs(dx) / w).coerceIn(0f, 1f)
        from.alpha = 1f - progress * 0.30f
        // Clear 的卡片本身已经足够通透：不整页压暗，否则动画结束会像换了张灰图
        to.alpha = if (isClearFamily) 1f else 0.7f + progress * 0.3f
    }

    /**
     * 点导航切页也走过渡：方向按两页在栈里的先后决定，
     * 复用跟手那套的视觉参数，保证点着切和滑着切观感一致。
     */
    private fun animateNavigate(target: View) {
        // 顺序必须和底部导航一致：统计 / 图标 / 桌面 / 设置
        // 之前漏了 desktopPage，点「桌面」时 indexOf 返回 -1，直接硬切没有动画
        val pages = listOf(homePage, appsPage, desktopPage, settingsPage)
        val from = currentPageView
        val fromIdx = if (from == null) -1 else pages.indexOf(from)
        val toIdx = pages.indexOf(target)

        // 二级页、同页、找不到索引：不折腾，直接切；关闭动画时也直接切
        if (from == null || fromIdx < 0 || toIdx < 0 || fromIdx == toIdx || UiTweaks.motionScale <= 0.01f) {
            showPage(target)
            return
        }
        if (animateRunning) return

        val dir = if (toIdx > fromIdx) 1 else -1
        val fromScroll = pageScrolls[from] ?: run { showPage(target); return }
        val toScroll = pageScrolls[target] ?: run { showPage(target); return }

        if (target === settingsPage) buildSettingsPage()
        if (target === aboutPage) buildAboutPage()
        if (target === desktopPage) buildDesktopPage()

        for ((content, scroll) in pageScrolls) {
            if (content !== from && content !== target) scroll.visibility = View.GONE
        }

        animateRunning = true
        val w = widthPx()
        toScroll.visibility = View.VISIBLE
        toScroll.translationX = dir * w
        toScroll.alpha = if (isClearFamily) 1f else 0.7f

        val dur = (220f * UiTweaks.motionScale).toLong().coerceAtLeast(60L)
        toScroll.animate().translationX(0f).alpha(1f).setDuration(dur).start()
        fromScroll.animate().translationX(-dir * w).alpha(0f).setDuration(dur)
            .withEndAction {
                fromScroll.visibility = View.GONE
                fromScroll.translationX = 0f
                fromScroll.alpha = 1f
                toScroll.translationX = 0f
                toScroll.alpha = 1f
                animateRunning = false
                finishPageSwitch(target)
            }
            .start()
    }

    /** 松手结算：过了 26% 就补完剩余位移，没过就弹回 */
    private fun settleDrag(pass: Boolean) {
        val from = dragFromScroll ?: return
        val to = dragToScroll ?: return
        val toContent = dragToContent
        val w = widthPx()
        val dir = dragDir

        if (pass) {
            to.animate().translationX(0f).alpha(1f).setDuration(160).start()
            from.animate().translationX(-dir * w).alpha(0f).setDuration(160)
                .withEndAction {
                    from.visibility = View.GONE
                    from.translationX = 0f
                    from.alpha = 1f
                    to.translationX = 0f
                    to.alpha = 1f
                    toContent?.let { finishPageSwitch(it) }
                }
                .start()
        } else {
            to.animate().translationX(dir * w).alpha(
                if (isClearFamily) 1f else 0.7f
            ).setDuration(160)
                .withEndAction {
                    to.visibility = View.GONE
                    to.translationX = 0f
                    to.alpha = 1f
                }
                .start()
            from.animate().translationX(0f).alpha(1f).setDuration(160).start()
        }

        dragFromScroll = null
        dragToScroll = null
        dragToContent = null
    }

    /** 触摸点是否落在通知栏预览区域内（图标页） */
    private fun isOnPreviewArea(rawX: Float, rawY: Float): Boolean {
        val views = ArrayList<View>(1)
        if (::appsPreviewContainer.isInitialized) views.add(appsPreviewContainer)

        for (view in views) {
            if (!view.isShown) continue
            val loc = IntArray(2)
            view.getLocationOnScreen(loc)
            if (rawX >= loc[0] && rawX <= loc[0] + view.width &&
                rawY >= loc[1] && rawY <= loc[1] + view.height
            ) return true
        }
        return false
    }

    /** 触摸点是否落在「每行显示几个图标」滑块上（含周围一点余量） */
    private fun isOnColumnSeekBar(rawX: Float, rawY: Float): Boolean {
        val pad = dpToPx(12f)
        val loc = IntArray(2)
        // 遍历所有登记过的滑块（桌面页的行数/透明度）
        for (bar in trackedSeekBars) {
            if (!bar.isAttachedToWindow || !bar.isShown) continue
            bar.getLocationOnScreen(loc)
            val hit = rawX >= loc[0] - pad && rawX <= loc[0] + bar.width + pad &&
                rawY >= loc[1] - pad && rawY <= loc[1] + bar.height + pad
            if (hit) return true
        }
        return false
    }

    /** 登记一个滑块，让它在被触摸时不触发翻页 */
    private fun trackSeekBar(bar: SeekBar) {
        trackedSeekBars.removeAll { !it.isAttachedToWindow }
        if (!trackedSeekBars.contains(bar)) trackedSeekBars.add(bar)
    }

    /** 滑动切页的收尾：只同步状态，不重建内容（内容已在动画前备好） */
    private fun finishPageSwitch(page: View) {
        pageScrolls[page]?.let { rootScroll = it }
        currentPageIndex = when (page) {
            appsPage -> 1
            settingsPage -> 2
            aboutPage -> 3
            guidePage -> 4
            desktopPage -> 5
            else -> 0
        }
        currentPageView = page
        if (::statusFloat.isInitialized) {
            val mainPages = page === homePage || page === appsPage ||
                page === desktopPage || page === settingsPage
            statusFloat.visibility =
                if (mainPages && !isClearFamily &&
                    statusPosition == STATUS_BOTTOM) View.VISIBLE else View.GONE
        }
        if (::bottomNav.isInitialized) {
            navHidden = false
            bottomNav.animate().cancel()
            bottomNav.translationY = 0f
            if (::statusFloat.isInitialized) {
                statusFloat.animate().cancel()
                statusFloat.translationY = 0f
            }
        }
        // 不重置滚动：每页有自己的滚动条，切回来应该停在原处
        updateNav(page)
        if (page === homePage) {
            updateStatus()
            updateDashboard()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // 系统深浅色切换会重建 Activity，这里把页面位置带上
        restorePageIndex = currentPageIndex
        restoreScrollY = if (::rootScroll.isInitialized) rootScroll.scrollY else 0
        restoreHomeItem = if (::homePager.isInitialized) homePager.currentItem else -1
        outState.putInt("dsh_restore_page", restorePageIndex)
        outState.putInt("dsh_restore_scroll", restoreScrollY)
        outState.putInt("dsh_restore_home_item", restoreHomeItem)
    }

    override fun onBackPressed() {
        // 注意：2.0 之后页面装在各自的 ScrollView 里，页面自身的 visibility 恒为 VISIBLE，
        // 只能用 currentPageView 判断，否则永远命中第一个分支，返回键就再也退不出去了
        val cur = currentPageView
        when (cur) {
            aboutPage, guidePage, appsPage, tweaksPage -> showPage(settingsPage)
            desktopPage -> showPage(homePage)
            settingsPage -> showPage(homePage)
            else -> super.onBackPressed()
        }
    }

    /** 状态栏 / 导航栏跟着底色走，深色底下把图标刷亮，否则看不见 */
    private fun applySystemBars() {
        try {
            window.statusBarColor = palette.bg
            window.navigationBarColor = palette.bg
            val lightIcons = !palette.isDark
            if (Build.VERSION.SDK_INT >= 29) {
                // 关掉系统自带的对比度蒙层，否则暗色主题下的手势导航区会被垫成浅色
                window.isNavigationBarContrastEnforced = false
            }
            if (Build.VERSION.SDK_INT >= 30) {
                val bothBars = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                window.insetsController?.setSystemBarsAppearance(
                    if (lightIcons) bothBars else 0,
                    bothBars
                )
            } else if (Build.VERSION.SDK_INT >= 23) {
                @Suppress("DEPRECATION")
                val flags = window.decorView.systemUiVisibility
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = if (lightIcons) {
                    flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                } else {
                    flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
                }
            }
        } catch (e: Exception) {
            // 状态栏只是外观装饰，任何机型差异都不该让应用打不开
        }
    }

    /** 给主题色套一个透明度（0~255），用于悬浮底栏这类需要半透的效果 */
    private fun alphaOf(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha and 0xFF) shl 24)

    /** 把色相偏转若干度（渐变按钮的第二端点），饱和度明度不动 */
    private fun shiftHue(color: Int, degrees: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[0] = (hsv[0] + degrees + 360f) % 360f
        return Color.HSVToColor(hsv)
    }

    /** 白字可读性兜底：明度封顶，太浅的强调色压暗一点 */
    /** 白字按钮 / 浅底文字用的主题色：先压明度，再按对比度继续压到白字读得清为止 */
    private fun ensureReadable(color: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        if (hsv[2] > 0.75f) hsv[2] = 0.75f
        var c = Color.HSVToColor(hsv)
        var guard = 0
        while (androidx.core.graphics.ColorUtils.calculateContrast(Color.WHITE, c) < 3.0 &&
            hsv[2] > 0.18f && guard++ < 20) {
            hsv[2] = (hsv[2] - 0.04f).coerceAtLeast(0.18f)
            c = Color.HSVToColor(hsv)
        }
        return c
    }

    /** 极速多选的四宫格小图标（纯代码画，不进资源文件） */
    private class GridIconDrawable(private val color: Int) : android.graphics.drawable.Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = this@GridIconDrawable.color }
        override fun draw(canvas: Canvas) {
            val gap = bounds.width() * 0.18f
            val cell = (bounds.width() - gap) / 2f
            val r = cell * 0.28f
            for (dx in 0..1) for (dy in 0..1) {
                val left = bounds.left + dx * (cell + gap)
                val top = bounds.top + dy * (cell + gap)
                canvas.drawRoundRect(left, top, left + cell, top + cell, r, r, paint)
            }
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(cf: android.graphics.ColorFilter?) { paint.colorFilter = cf }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
        override fun getIntrinsicWidth(): Int = 44
        override fun getIntrinsicHeight(): Int = 44
    }

    /**
     * 核心入口按钮：主题色渐变 + 白字 + 四宫格图标。
     * 比普通行大一圈、整块渐变填充，滚动时一眼锁定（用户定的方案 C）。
     * 两个端点都从当前主题色算，14 种强调色自动跟随，不写死颜色。
     */
    private fun heroButton(label: String, onClick: () -> Unit): LinearLayout {
        val start = ensureReadable(palette.accent)
        // 副色（渐变强调）设了就用它当另一端；以前这里写死偏移 36°，副色只改了预览卡
        val end = ensureReadable(
            if (UiTweaks.accent2.isNotBlank()) UiTweaks.accentForDark(
                UiTweaks.parseHex(UiTweaks.accent2, palette.accent), palette.isDark, palette.bg
            ) else shiftHue(palette.accent, 36f)
        )
        val bg = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(start, end)
        ).apply { cornerRadius = dpToPx(16f).toFloat() }
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dpToPx(18f), dpToPx(14f), dpToPx(18f), dpToPx(14f))
            background = bg
            elevation = dpToPx(3f).toFloat()
            setOnClickListener { onClick() }
            addView(ImageView(this@MainActivity).apply {
                setImageDrawable(GridIconDrawable(Color.WHITE))
                layoutParams = LinearLayout.LayoutParams(dpToPx(18f), dpToPx(18f)).apply { rightMargin = dpToPx(8f) }
            })
            addView(TextView(this@MainActivity).apply {
                text = label
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(Color.WHITE)
            })
        }
    }

    /** 自定义背景图存在私有目录，开关一个布尔；选回内置档位即恢复纯色 */
    private fun isCustomBackgroundOn(): Boolean =
        getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE).getBoolean("bg_custom", false)

    private fun clearCustomBackground() {
        getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE).edit().putBoolean("bg_custom", false).apply()
    }

    private fun customBgFile(): java.io.File = java.io.File(filesDir, "custom_bg.jpg")

    private var customBgBitmap: Bitmap? = null

    private fun loadCustomBgBitmap(): Bitmap? {
        customBgBitmap?.let { return it }
        val f = customBgFile()
        if (!f.exists()) return null
        val bmp = BitmapFactory.decodeFile(f.absolutePath) ?: return null
        customBgBitmap = bmp
        return bmp
    }

    /** 相册/文件管理器选中的图：缩到 1080 宽以内落盘，之后不再依赖原 URI */
    private fun saveCustomBackground(uri: Uri): Boolean {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 1080) sample *= 2
            val bmp = contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            }
            if (bmp == null) return false
            customBgBitmap = bmp
            customBgFile().outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
            getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE).edit().putBoolean("bg_custom", true).apply()
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * 毛玻璃底板：竖向渐变 + 两团主题色光斑。
     * Android 12+ 用 RenderEffect 真模糊；老系统光斑本身是径向渐变，
     * 自带晕开，观感八九成像。
     * 自定义图片模式：居中裁切铺满 + 按主题垫一层薄纱保对比度，不用 RenderEffect（照片糊了难看）。
     */
    /** 2.0 装饰纹理：噪点 / 网格 / 点阵 / 布纹 / 纸纹（强度 0..100） */
    private fun drawDecorOverlay(canvas: Canvas, w: Float, h: Float, paint: Paint) {
        if (!UiTweaks.bgDecor) return
        val ds = UiTweaks.decorStrength
        if (ds <= 0.01f) return
        val dark = palette.isDark
        when (UiTweaks.decorType) {
            1 -> {
                paint.shader = null
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = dpToPx(1f).toFloat()
                paint.color = if (dark) Color.argb((14 * ds).toInt().coerceIn(0, 255), 255, 255, 255)
                else Color.argb((12 * ds).toInt().coerceIn(0, 255), 20, 40, 70)
                var x = 0f
                while (x < w) { canvas.drawLine(x, 0f, x, h, paint); x += dpToPx(16f) }
                var y = 0f
                while (y < h) { canvas.drawLine(0f, y, w, y, paint); y += dpToPx(16f) }
                paint.style = Paint.Style.FILL
            }
            2 -> {
                paint.shader = null
                paint.color = if (dark) Color.argb((20 * ds).toInt().coerceIn(0, 255), 255, 255, 255)
                else Color.argb((16 * ds).toInt().coerceIn(0, 255), 20, 40, 70)
                var y = dpToPx(4f).toFloat()
                var row = 0
                while (y < h) {
                    var x = dpToPx(4f).toFloat() + (if (row % 2 == 0) 0f else dpToPx(5.5f).toFloat())
                    while (x < w) { canvas.drawCircle(x, y, dpToPx(1f).toFloat(), paint); x += dpToPx(11f) }
                    y += dpToPx(9f); row++
                }
            }
            3 -> {
                paint.shader = null
                paint.color = if (dark) Color.argb((10 * ds).toInt().coerceIn(0, 255), 255, 255, 255)
                else Color.argb((9 * ds).toInt().coerceIn(0, 255), 20, 40, 70)
                var y = 0f
                while (y < h) { canvas.drawRect(0f, y, w, y + dpToPx(1f), paint); y += dpToPx(3f) }
                var x = 0f
                while (x < w) { canvas.drawRect(x, 0f, x + dpToPx(1f), h, paint); x += dpToPx(3f) }
            }
            4 -> {
                paint.shader = android.graphics.BitmapShader(grainBitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                paint.alpha = ((if (dark) 4 else 7) * ds).toInt().coerceIn(0, 255)
                canvas.drawRect(0f, 0f, w, h, paint)
                paint.shader = null
                paint.alpha = 255
                canvas.drawColor(Color.argb((if (dark) 0 else (0x0A * ds).toInt()).coerceIn(0, 255), 150, 110, 60))
            }
            else -> {
                paint.shader = android.graphics.BitmapShader(grainBitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                paint.alpha = ((if (dark) 3 else 5) * ds).toInt().coerceIn(0, 255)
                canvas.drawRect(0f, 0f, w, h, paint)
                paint.shader = null
                paint.alpha = 255
            }
        }
    }

    private fun drawVignetteOverlay(canvas: Canvas, w: Float, h: Float, paint: Paint) {
        if (UiTweaks.vignette <= 0.01f) return
        val a = (UiTweaks.vignette * 0.55f * 255).toInt().coerceIn(0, 255)
        paint.shader = RadialGradient(
            w / 2f, h * 0.46f, maxOf(w, h) * 0.72f,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(a, 0, 0, 0)),
            floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
    }

    /** 自定义渐变背景：画了返回 true（否则交给原来的底色逻辑） */
    private fun drawGradientBgIfNeeded(canvas: Canvas, w: Float, h: Float, paint: Paint): Boolean {
        if (!UiTweaks.bgGradOn) return false
        val c1 = UiTweaks.bgForDark(UiTweaks.parseHex(UiTweaks.bgGrad1, palette.bg), palette.isDark)
        val c2 = UiTweaks.bgForDark(UiTweaks.parseHex(UiTweaks.bgGrad2, palette.bg), palette.isDark)
        val rad = Math.toRadians(UiTweaks.bgGradAngle.toDouble())
        val dx = kotlin.math.cos(rad).toFloat()
        val dy = kotlin.math.sin(rad).toFloat()
        val half = (Math.abs(w * dx) + Math.abs(h * dy)) / 2f
        val cx = w / 2f
        val cy = h / 2f
        paint.shader = LinearGradient(cx - dx * half, cy - dy * half, cx + dx * half, cy + dy * half, c1, c2, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        return true
    }

    private fun buildGlassBackground(): View {
        // 跟随系统夜间且天黑：背景图不生效（夜里锁温和/激进，白天档的东西夜里一概不掺和）
        val nightFollow = isNightNow()
        if (isCustomBackgroundOn() && !nightFollow) {
            val bmp = loadCustomBgBitmap()
            if (bmp != null) {
                val blurPx = dpToPx(UiTweaks.imgBlur).toFloat()
                val bright = UiTweaks.imgBright
                val sat = UiTweaks.imgSat
                val extra = UiTweaks.imgScaleK
                val darken = UiTweaks.imgDarken
                return object : View(this) {
                    init {
                        if (blurPx > 0.5f && android.os.Build.VERSION.SDK_INT >= 31) {
                            runCatching {
                                setRenderEffect(android.graphics.RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP))
                            }
                        }
                    }
                    override fun onDraw(canvas: Canvas) {
                        val vw = width.toFloat()
                        val vh = height.toFloat()
                        if (vw <= 0f || vh <= 0f) return
                        val scale = maxOf(vw / bmp.width, vh / bmp.height) * extra
                        val dw = bmp.width * scale
                        val dh = bmp.height * scale
                        val dx = (vw - dw) / 2f
                        val dy = (vh - dh) / 2f
                        val bp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
                        if (sat != 1f || bright != 1f) {
                            val m = android.graphics.ColorMatrix()
                            val sb = sat * bright
                            m.set(floatArrayOf(
                                sb, 0f, 0f, 0f, 0f,
                                0f, sb, 0f, 0f, 0f,
                                0f, 0f, sb, 0f, 0f,
                                0f, 0f, 0f, 1f, 0f
                            ))
                            bp.colorFilter = android.graphics.ColorMatrixColorFilter(m)
                        }
                        canvas.drawBitmap(bmp, null, android.graphics.RectF(dx, dy, dx + dw, dy + dh), bp)
                        // 原有的白/黑薄纱（保证卡片文字可读），再叠用户压暗与暗角
                        canvas.drawColor(if (palette.isDark) 0x66000000 else 0x66FFFFFF)
                        if (darken > 0.01f) canvas.drawColor(Color.argb((darken * 255).toInt().coerceIn(0, 255), 0, 0, 0))
                        drawVignetteOverlay(canvas, vw, vh, Paint(Paint.ANTI_ALIAS_FLAG))
                    }
                }
            }
        }
        val dark = palette.isDark
        val base = palette.bg
        // app-craft-pro V3：四极光学散景。先让玻璃背后有光可折，再谈通透。
        if (isProStyle) {
            return attachBgLive(object : View(this) {
                override fun onDraw(canvas: Canvas) {
                    val w = width.toFloat()
                    val h = height.toFloat()
                    if (w <= 0f || h <= 0f) return
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                    val proDark = palette.isDark
                    if (!drawGradientBgIfNeeded(canvas, w, h, paint)) {
                        canvas.drawColor(
                            if (UiTweaks.bgCustom.isNotBlank()) palette.bg
                            else Color.parseColor(if (proDark) "#0A0D12" else "#DCE7F5")
                        )
                    }
                    val ph = UiTweaks.bgPhase * Math.PI.toFloat() * 2f
                    val dx = kotlin.math.sin(ph) * w * 0.05f
                    val dy = kotlin.math.cos(ph) * h * 0.04f
                    fun field(cx0: Float, cy0: Float, rx0: Float, ry0: Float, color: Int, peak0: Int) {
                        val peak = (peak0 * UiTweaks.bgGlowScale).toInt().coerceIn(0, 255)
                        if (peak <= 0) return
                        val cx = cx0 + dx
                        val cy = cy0 + dy
                        val rx = rx0 * UiTweaks.glowSizeK
                        val ry = ry0 * UiTweaks.glowSizeK
                        canvas.save()
                        canvas.scale(1f, ry / rx, cx, cy)
                        paint.shader = RadialGradient(
                            cx, cy, rx,
                            intArrayOf(alphaOf(color, peak), alphaOf(color, (peak * 0.42f).toInt()), Color.TRANSPARENT),
                            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
                        )
                        canvas.drawCircle(cx, cy, rx, paint)
                        canvas.restore()
                    }
                    if (proDark) {
                        // Obsidian Mica：两团主光跟随主题色，只用邻近色做冷暖层次，不另起一套蓝绿
                        val proMain = palette.accent
                        val proAlt = shiftHue(palette.accent, -36f)
                        field(w * 0.20f, h * 0.22f, w * 0.56f, h * 0.62f, proMain, 0x30)
                        field(w * 0.82f, h * 0.76f, w * 0.52f, h * 0.58f, proAlt, 0x26)
                    } else {
                        // 日光四极：两团主光由主题色派生（主色 + 邻近色），暖杏/薰衣草保留作环境色
                        val proMain = mixColor(palette.accent, Color.WHITE, 0.20f)
                        val proAlt = mixColor(shiftHue(palette.accent, -36f), Color.WHITE, 0.24f)
                        field(w * 0.18f, h * 0.20f, w * 0.58f, h * 0.64f, proMain, 0x52)
                        field(w * 0.84f, h * 0.22f, w * 0.54f, h * 0.58f, 0xFFA66C, 0x38)
                        field(w * 0.52f, h * 0.86f, w * 0.58f, h * 0.60f, proAlt, 0x44)
                        field(w * 0.88f, h * 0.82f, w * 0.46f, h * 0.52f, 0x8A7AF8, 0x24)
                    }
                    drawDecorOverlay(canvas, w, h, paint)
                    drawVignetteOverlay(canvas, w, h, paint)
                }
            })
        }
        // app-craft-clear V5C 自然天光底：不跟强调色走，固定极淡蓝/暖象牙/海玻璃青。
        // 这是 Z0，只做空气感；内容卡保持中性安静，不再让彩色光团透过每张卡片。
        if (isClearFamily) {
            return attachBgLive(object : View(this) {
                override fun onDraw(canvas: Canvas) {
                    val w = width.toFloat()
                    val h = height.toFloat()
                    if (w <= 0f || h <= 0f) return
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                    val clearDark = palette.appearance == AppTheme.APPEARANCE_CLEAR_DARK
                    val clearDay = palette.appearance == AppTheme.APPEARANCE_CLEAR
                    // 底色：自定义渐变 > 自定义底色 > 预设底色
                    if (!drawGradientBgIfNeeded(canvas, w, h, paint)) {
                        if (UiTweaks.bgCustom.isNotBlank()) {
                            canvas.drawColor(palette.bg)
                        } else {
                            canvas.drawColor(
                                if (clearDark) Color.parseColor("#0C1016")
                                else if (clearDay) Color.parseColor("#EEF3F8") else palette.bg
                            )
                        }
                    }
                    val ph = UiTweaks.bgPhase * Math.PI.toFloat() * 2f
                    val dx = kotlin.math.sin(ph) * w * 0.05f
                    val dy = kotlin.math.cos(ph) * h * 0.04f
                    fun sky(cx0: Float, cy0: Float, rx: Float, ry: Float, color: Int, peak0: Int) {
                        val peak = (peak0 * UiTweaks.bgGlowScale).toInt().coerceIn(0, 255)
                        if (peak <= 0) return
                        val cx = cx0 + dx
                        val cy = cy0 + dy
                        canvas.save()
                        canvas.scale(1f, ry / rx, cx, cy)
                        paint.shader = RadialGradient(
                            cx, cy, rx,
                            intArrayOf(alphaOf(color, peak), alphaOf(color, (peak * 0.52f).toInt()), Color.TRANSPARENT),
                            floatArrayOf(0f, 0.42f, 1f),
                            Shader.TileMode.CLAMP
                        )
                        canvas.drawCircle(cx, cy, rx, paint)
                        canvas.restore()
                    }
                    // 2.0 光晕：数量 / 布局 / 大小 / 跟随主题色；其余背景仍把色雾减淡 0.72
                    val glowColors = UiTweaks.glowPalette(palette.accent, palette.isDark)
                    val glowPeaks = UiTweaks.glowPeaks(palette.isDark)
                    val pos = UiTweaks.glowPositions(UiTweaks.glowLayout)
                    val k = if (clearDay || clearDark) 1f else 0.72f
                    for (i in 0 until UiTweaks.glowCount) {
                        sky(
                            w * pos[i][0], h * pos[i][1],
                            w * UiTweaks.GLOW_RX[i] * UiTweaks.glowSizeK,
                            h * UiTweaks.GLOW_RY[i] * UiTweaks.glowSizeK,
                            glowColors[i], (glowPeaks[i] * k).toInt()
                        )
                    }
                    drawDecorOverlay(canvas, w, h, paint)
                    drawVignetteOverlay(canvas, w, h, paint)
                }
            })
        }
        // ── 主题色光团（「玻璃背后的光」，app-craft-pro 干货 1）──
        // 参考图那种「通透柔雾」的本质是 backdrop blur 把光团模糊了。
        // Android 没有 CSS 的 backdrop-filter，但可以用「多层 RadialGradient 叠加」
        // 模拟高斯柔光：每团光画 3 层，半径递减、alpha 递减，叠加出「中心亮、边缘极缓衰减」的柔雾，
        // 而不是单层 RadialGradient 那种线性衰减的「硬色块」。
        // 2.0 起光团色相/数量/布局统一走 UiTweaks.glowPalette / glowPositions（默认跟随主题色 accent）
        val bg = object : View(this) {
            // 三层叠加画一团柔光：cx,cy 中心；r 最大半径；color 光色；peak 中心峰值 alpha
            fun glow(canvas: Canvas, paint: Paint, cx: Float, cy: Float, r: Float, color: Int, peak0: Int) {
                val peak = (peak0 * UiTweaks.bgGlowScale).toInt().coerceIn(0, 255)
                if (peak <= 0) return
                val ph = UiTweaks.bgPhase * Math.PI.toFloat() * 2f
                val gx = cx + kotlin.math.sin(ph) * width * 0.05f
                val gy = cy + kotlin.math.cos(ph) * height * 0.04f
                // 内层：小半径、亮（中心）
                paint.shader = RadialGradient(gx, gy, r * 0.30f, alphaOf(color, peak), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                // 中层：中半径、半亮
                paint.shader = RadialGradient(gx, gy, r * 0.62f, alphaOf(color, (peak * 0.55f).toInt()), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                // 外层：大半径、极淡（柔雾的「尾巴」）
                paint.shader = RadialGradient(gx, gy, r, alphaOf(color, (peak * 0.22f).toInt()), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            }
            override fun onDraw(canvas: Canvas) {
                val w = width.toFloat()
                val h = height.toFloat()
                if (w <= 0f || h <= 0f) return
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                paint.shader = null
                if (!drawGradientBgIfNeeded(canvas, w, h, paint)) {
                    paint.color = base
                    canvas.drawRect(0f, 0f, w, h, paint)
                }
                val diag = maxOf(w, h)
                val gs = UiTweaks.glowSizeK
                // 2.0 光晕：数量 / 布局 / 大小 / 跟随主题色（与天光预览同一套参数）
                val colors = UiTweaks.glowPalette(palette.accent, dark)
                val peaks = UiTweaks.glowPeaks(dark)
                val pos = UiTweaks.glowPositions(UiTweaks.glowLayout)
                for (i in 0 until UiTweaks.glowCount) {
                    glow(canvas, paint, w * pos[i][0], h * pos[i][1], diag * 0.80f * gs, colors[i], peaks[i])
                }
                drawDecorOverlay(canvas, w, h, paint)
                drawVignetteOverlay(canvas, w, h, paint)
            }
        }
        return attachBgLive(bg)
    }

    /** 动态背景：低帧率（约 12fps）缓慢漂移光斑；不可见/离窗即停，省电 */
    private fun attachBgLive(v: View): View {
        if (!UiTweaks.glowAnimating()) return v
        val tick = object : Runnable {
            override fun run() {
                if (!v.isAttachedToWindow) return
                UiTweaks.bgPhase = (UiTweaks.bgPhase + UiTweaks.glowStep()) % 1f
                v.invalidate()
                v.postDelayed(this, 80)
            }
        }
        v.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                view.removeCallbacks(tick)
                view.postDelayed(tick, 80)
            }
            override fun onViewDetachedFromWindow(view: View) {
                view.removeCallbacks(tick)
            }
        })
        return v
    }

    /**
     * 主卡片投影：给 View 加"往上浮"的线索。
     * 用 elevation + 带色环境影（API 28+），低版本自动退化为普通灰影。
     * 浓度压在很低的水位 —— 彩色影调浓会显脏，这里只求"浮"不求"重"。
     */
    private fun applyCardShadow(v: View, elevationDp: Float = 6f, tint: Int? = null) {
        val s = UiTweaks.cardShadowScale
        if (s <= 0.001f) {
            v.elevation = 0f
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                v.outlineAmbientShadowColor = Color.TRANSPARENT
                v.outlineSpotShadowColor = Color.TRANSPARENT
            }
            return
        }
        v.elevation = dpToPx(elevationDp * s).toFloat()
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            // 彩色焦散底影（app-craft-pro 的 --glass-caustic-*）：
            // 阴影核里透出一抹与强调色同色系的淡彩光，替代死灰阴影，卡片像水晶一样浮起来。
            // 主阴影(ambient)染 accent 色，副阴影(spot)染 accentSoft 同色系，浓度压在很轻的水位。
            val c = tint ?: palette.accent
            v.outlineAmbientShadowColor = alphaOf(c, (0x2E * s).toInt().coerceIn(0, 255))   // 淡彩主影
            v.outlineSpotShadowColor = alphaOf(c, (0x20 * s).toInt().coerceIn(0, 255))      // 淡彩副影
        }
    }

    private fun roundedBg(color: Int, radiusDp: Float, strokeColor: Int? = null): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dpToPx(UiTweaks.radiusFor(radiusDp)).toFloat()
            setColor(color)
            // Z1 阅读卡要求「微暗边」而非均匀亮边：暗边在浅底上像纸片的投影缝，
            // 亮边只会让卡片像反光塑料。深色下微亮边保一点分隔。
            val strokePx = UiTweaks.cardStrokePx
            if (strokePx > 0.01f) {
                setStroke(
                    kotlin.math.max(1, kotlin.math.round(strokePx).toInt()),
                    strokeColor ?: if (UiTweaks.strokeAccent) alphaOf(palette.accent, 0x4D)
                    else alphaOf(
                        if (palette.isDark) Color.WHITE else Color.parseColor("#102844"),
                        if (palette.isDark) 0x14 else 0x12
                    )
                )
            }
        }

    /**
     * Z3 空间液态玻璃控件：纯色圆角底 + 「顶+左」镜面高光棱（模拟斜上方打光）。
     * 只用于顶层可交互控件（按钮/胶囊/导航/滑块）。
     */
    private fun roundedGlass(
        color: Int,
        radiusDp: Float,
        rimTop: Int = alphaOf(Color.WHITE, if (palette.isDark) 0x30 else 0xF0),
        rimLeft: Int = alphaOf(Color.WHITE, if (palette.isDark) 0x1E else 0xD0)
    ): android.graphics.drawable.Drawable {
        val rad = UiTweaks.capsuleRadiusFor(radiusDp)
        val fill = UiTweaks.scaleAlpha(
            UiTweaks.frostColor(color, palette.isDark, UiTweaks.capsuleFrost),
            UiTweaks.capsuleAlpha
        )
        val base = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dpToPx(rad).toFloat()
            setColor(fill)
        }
        if (!UiTweaks.card3d || !UiTweaks.cardGloss) return base
        val rim = LiquidRim(dpToPx(rad).toFloat(), dpToPx(1f).toFloat(), rimTop, rimLeft)
        return android.graphics.drawable.LayerDrawable(arrayOf(base, rim))
    }

    /**
     * Z1 空间液态玻璃卡片：清透渐变玻璃底 + 「顶+左」镜面高光棱。
     * 对应 app-craft-pro 的 --glass-neutral-bg + --glass-bevel。
     *
     * 关键：玻璃的「受光方向感」来自 154° 对角渐变——左上亮、右下略暗，
     * 再叠一条顶/左纯白高光棱，才有「斜上方打光」的立体玻璃感。
     * 之前卡片是纯白 #FFFFFF，白高光压白底 = 无对比 = 看不见。
     * 这里底色从「左上亮白」渐变到「右下略暗的蓝灰」，明暗差一拉开，玻璃感立刻出来。
     */
    private fun glassCard(
        radiusDp: Float,
        rimTop0: Int = alphaOf(Color.WHITE, if (palette.isDark) 0x30 else 0xFF),
        rimLeft0: Int = alphaOf(Color.WHITE, if (palette.isDark) 0x1E else 0xD8)
    ): android.graphics.drawable.Drawable {
        val rimTop = if (UiTweaks.strokeAccent) alphaOf(palette.accent, 0x99) else rimTop0
        val rimLeft = if (UiTweaks.strokeAccent) alphaOf(palette.accent, 0x66) else rimLeft0
        val tweakRadPx = dpToPx(UiTweaks.radiusFor(radiusDp)).toFloat()
        val strokePx = UiTweaks.cardStrokePx
        if (isProStyle) {
            // Pro：清透棱镜玻璃（浅色 68→32→56%，Obsidian Mica 深色），不是 Clear 的安静纸面
            return ProGlassDrawable(tweakRadPx, palette.isDark, strokePx = strokePx)
        }
        if (isClearFamily) {
            // Z1 安静阅读卡：半透明纸面 + 与 Hero 同源但更克制的主题色内光
            return ClearCardDrawable(tweakRadPx, palette.accent, palette.isDark, palette.card, strokePx)
        }
        // 玻璃底：半透明（浅色 ~86%），让背景的主题色光团透出来——这才是「通透」的关键。
        // 之前用不透明 0xFF，把背后的光团全挡死了，玻璃就死板、发白。
        // 中段/右下用「主题色混白」的玻璃色，光团颜色透进来后和玻璃色融合，不再发灰。
        val glassMid = mixColor(palette.accent, Color.WHITE, if (palette.isDark) 0.82f else 0.88f)
        val glassDark = mixColor(palette.accent, Color.WHITE, if (palette.isDark) 0.90f else 0.94f)
        val base = if (UiTweaks.card3d) {
            android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    // 左上：亮白（受光面，半透明）
                    alphaOf(Color.WHITE, if (palette.isDark) 0x16 else 0xE6),
                    // 中段：主题色混白的玻璃色（半透明）
                    alphaOf(glassMid, if (palette.isDark) 0xB0 else 0xD8),
                    // 右下：更浅的玻璃色（背光面，半透明）
                    alphaOf(glassDark, if (palette.isDark) 0xC8 else 0xE6)
                )
            ).apply { cornerRadius = tweakRadPx }
        } else {
            android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = tweakRadPx
                setColor(alphaOf(glassMid, if (palette.isDark) 0xB0 else 0xD8))
            }
        }
        if (!UiTweaks.card3d || !UiTweaks.cardGloss) return base
        val rim = LiquidRim(tweakRadPx, dpToPx(1f).toFloat(), rimTop, rimLeft)
        return android.graphics.drawable.LayerDrawable(arrayOf(base, rim))
    }

    /**
     * Z3 表镜液态玻璃：只给导航等顶层可操作控件用。
     * V5C 无色切割版近透明，不再把内容卡的彩色渐变拿来当导航底。
     */
    private fun liquidChrome(radiusDp: Float): android.graphics.drawable.Drawable {
        val rad = UiTweaks.capsuleRadiusFor(radiusDp)
        if (isProStyle) {
            return ProGlassDrawable(dpToPx(rad).toFloat(), palette.isDark,
                strokePx = UiTweaks.cardStrokePx)
        }
        if (!isClearFamily) return glassCard(radiusDp)
        // 表镜里只调一点主题色：浅色约 11%、深色约 16%，保留玻璃的通透
        val tinted = if (palette.isDark) mixColor(palette.bg, palette.accent, 0.11f)
            else mixColor(Color.WHITE, palette.accent, 0.075f)
        val fill = alphaOf(tinted, if (palette.isDark) 0xB8 else 0xBA)
        // roundedGlass 内统一处理胶囊圆角 / 磨砂 / 透明度
        return roundedGlass(
            fill,
            radiusDp,
            rimTop = alphaOf(Color.WHITE, if (palette.isDark) 0x6E else 0xD8),
            rimLeft = alphaOf(Color.WHITE, if (palette.isDark) 0x35 else 0xB8)
        )
    }

    /** 两个颜色按比例混，背景渐变的底色系提亮全靠它，别再引入主题强调色 */
    private fun mixColor(a: Int, b: Int, t: Float): Int = Color.argb(
        255,
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
    )

    /** 把一页内容包进独立 ScrollView，叠进 pageStack */
    /**
     * 统计页分页适配器。每页套一层 NestedScrollView：
     * 页高固定等于 ViewPager2 高度（吸附锚点永远落在页边界），
     * 内容超出一屏时由内层滚动接管，不会把 item 撑高导致位置漂移。
     */
    private inner class HomeSlotAdapter :
        androidx.recyclerview.widget.RecyclerView.Adapter<HomeSlotHolder>() {

        override fun getItemCount(): Int = homeSlotViews.size

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): HomeSlotHolder {
            val scroll = androidx.core.widget.NestedScrollView(this@MainActivity).apply {
                layoutParams = androidx.recyclerview.widget.RecyclerView.LayoutParams(
                    androidx.recyclerview.widget.RecyclerView.LayoutParams.MATCH_PARENT,
                    androidx.recyclerview.widget.RecyclerView.LayoutParams.MATCH_PARENT
                )
                isFillViewport = true
                overScrollMode = View.OVER_SCROLL_NEVER
                isVerticalScrollBarEnabled = false
            }
            return HomeSlotHolder(scroll)
        }

        override fun onBindViewHolder(holder: HomeSlotHolder, position: Int) {
            val scroll = holder.itemView as androidx.core.widget.NestedScrollView
            val slot = homeSlotViews.getOrNull(position) ?: return
            if (slot.parent !== scroll) {
                (slot.parent as? android.view.ViewGroup)?.removeView(slot)
                scroll.removeAllViews()
                scroll.addView(slot, android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                ))
            }
        }
    }

    private class HomeSlotHolder(view: View) : androidx.recyclerview.widget.RecyclerView.ViewHolder(view)

    private fun attachPage(page: View, visible: Boolean): ViewGroup {
        // 统计页内部是分页 RecyclerView（自己管竖向滑动），外面不能再套一层 ScrollView，
        // 否则两层竖向滚动打架，返工过一次的东西，这里直接分叉。
        if (page === homePage) {
            val frame = FrameLayout(this).apply {
                clipChildren = false
                clipToPadding = false
                addView(page, ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                ))
                this.visibility = if (visible) View.VISIBLE else View.GONE
            }
            pageStack.addView(frame, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            return frame
        }
        val scroll = ScrollView(this).apply {
            clipChildren = false
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            addView(
                page,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            this.visibility = if (visible) View.VISIBLE else View.GONE
        }
        pageStack.addView(
            scroll,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        attachNavAutoHide(scroll)
        return scroll
    }

    /** 往下滑收导航、往回滑露导航（每页各自监听） */
    private fun attachNavAutoHide(scroll: ScrollView) {
        scroll.setOnScrollChangeListener { _, _, y, _, oldY ->
            if (!::bottomNav.isInitialized) return@setOnScrollChangeListener
            val dy = y - oldY
            if (dy > 8 && y > dpToPx(120f) && !navHidden) {
                navHidden = true
                val drop = (bottomNav.height + dpToPx(40f)).toFloat()
                bottomNav.animate().translationY(drop).setDuration(180).start()
                if (statusFloat.visibility == View.VISIBLE) {
                    statusFloat.animate().translationY(drop).setDuration(180).start()
                }
            } else if (dy < -8 && navHidden) {
                navHidden = false
                bottomNav.animate().translationY(0f).setDuration(180).start()
                if (statusFloat.visibility == View.VISIBLE) {
                    statusFloat.animate().translationY(0f).setDuration(180).start()
                }
            }
        }
    }

    /**
     * 底部导航：用 JellySegments 画，选中格底下有块圆角滑块，点哪个字滑到哪儿。
     * 之前是四个纯 TextView，点下去除了翻页没有任何反馈。
     */
    private fun buildBottomNav(): View {
        val craftClear = isClearFamily
        val nav = JellySegments(this).apply {
            val capA = UiTweaks.capsuleAlpha
            val frost = UiTweaks.capsuleFrost
            labels = listOf("统计", "通知", "桌面", "设置")
            equalWeights = true
            outerPadDp = 5f
            hPadDp = 4f
            vPadDp = 12f
            textSizeSp = 12.5f
            boldOn = true
            trackColor = if (craftClear) Color.TRANSPARENT else UiTweaks.scaleAlpha(
                UiTweaks.frostColor(alphaOf(palette.card, 217), palette.isDark, frost), capA
            )
            trackRadiusDp = UiTweaks.capsuleRadiusFor(24f)
            thumbColor = UiTweaks.scaleAlpha(
                UiTweaks.frostColor(
                    if (craftClear) {
                        if (palette.isDark) Color.argb(0x1C, 255, 255, 255) else Color.argb(0xC7, 255, 255, 255)
                    } else palette.accentSoft,
                    palette.isDark, frost
                ),
                capA
            )
            thumbRadiusDp = UiTweaks.capsuleRadiusFor(20f)
            textColorOn = if (craftClear && !palette.isDark) ensureReadable(palette.accent) else palette.accent
            textColorOff = palette.textSecondary
            rimLightAlpha = if (palette.isDark || !UiTweaks.card3d || !UiTweaks.cardGloss) 0 else 1
            dotsForUnselected = UiTweaks.navDots
            setSelectionImmediate(0)
            onPickChanged = { i ->
                val page = listOf(homePage, appsPage, desktopPage, settingsPage)
                    .getOrNull(i) ?: homePage
                animateNavigate(page)
            }
        }
        navTabs = nav
        nav.background = liquidChrome(28f)
        nav.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(46f))
        return nav
    }

    private fun statusTintFill(baseColor: Int = palette.accent): Int {
        val blend = if (palette.isDark) mixColor(palette.bg, baseColor, 0.24f)
        else mixColor(Color.WHITE, baseColor, 0.15f)
        return alphaOf(blend, if (palette.isDark) 0xE8 else 0xE2)
    }

    /** 底部 Dock 旁边的运行态文字胶囊，改成可自由拖动的 54dp 小圆钮 */
    private fun buildFloatingStatusButton(): TextView = TextView(this).apply {
        text = "Ⅱ"
        textSize = 21f
        gravity = Gravity.CENTER
        setTypeface(null, android.graphics.Typeface.BOLD)
        includeFontPadding = false
        maxLines = 1
        setTextColor(palette.accent)
        background = roundedGlass(statusTintFill(), 27f)
        isClickable = true
        isFocusable = true
        contentDescription = "通知服务运行中，点按暂停；按住可拖动"
        setOnClickListener { toggleService() }
        setOnTouchListener { v, ev -> onStatusFabTouch(v, ev) }
    }

    private fun onStatusFabTouch(v: View, e: android.view.MotionEvent): Boolean {
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                statusFabDownX = e.rawX
                statusFabDownY = e.rawY
                statusFabStartX = v.x
                statusFabStartY = v.y
                statusFabDragging = false
                v.animate().cancel()
                v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(80).start()
                v.isPressed = true
                return true
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - statusFabDownX
                val dy = e.rawY - statusFabDownY
                if (!statusFabDragging && Math.hypot(dx.toDouble(), dy.toDouble()) >
                    android.view.ViewConfiguration.get(this).scaledTouchSlop
                ) statusFabDragging = true
                if (statusFabDragging) {
                    v.animate().cancel()
                    v.scaleX = 1f
                    v.scaleY = 1f
                    v.isPressed = false
                    v.x = statusFabStartX + dx
                    v.y = statusFabStartY + dy
                    clampFloatingStatus(v)
                }
                return true
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                v.animate().cancel()
                v.scaleX = 1f
                v.scaleY = 1f
                v.isPressed = false
                if (e.actionMasked == android.view.MotionEvent.ACTION_UP && !statusFabDragging) {
                    v.performClick()
                } else if (statusFabDragging) {
                    getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE).edit()
                        .putInt("status_fab_v2_x", v.x.toInt())
                        .putInt("status_fab_v2_y", v.y.toInt())
                        .apply()
                }
                return true
            }
        }
        return false
    }

    private fun clampFloatingStatus(v: View) {
        if (!::rootFrame.isInitialized || rootFrame.width <= 0) return
        val minX = rootFrame.paddingLeft.toFloat()
        val maxX = (rootFrame.width - rootFrame.paddingRight - v.width).coerceAtLeast(0).toFloat()
        val minY = rootFrame.paddingTop.toFloat()
        val maxY = (rootFrame.height - rootFrame.paddingBottom - v.height).coerceAtLeast(0).toFloat()
        v.x = v.x.coerceIn(minX, maxX)
        v.y = v.y.coerceIn(minY, maxY)
    }

    private fun placeFloatingStatus(v: View) {
        val prefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        // v2：丢掉测试拖动留下的旧坐标，首次升级回到右下默认位；此后的拖动位置照常保存
        val sx = prefs.getInt("status_fab_v2_x", Int.MIN_VALUE)
        val sy = prefs.getInt("status_fab_v2_y", Int.MIN_VALUE)
        if (sx != Int.MIN_VALUE && sy != Int.MIN_VALUE) {
            v.x = sx.toFloat()
            v.y = sy.toFloat()
        } else {
            // 默认在右下、底部导航上方 12dp，单手够得到，也不会挡主要操作
            v.x = (rootFrame.width - rootFrame.paddingRight - dpToPx(18f) - v.width).toFloat()
            v.y = (rootFrame.height - rootFrame.paddingBottom - dpToPx(140f)).toFloat()
        }
        clampFloatingStatus(v)
    }

    // ---------- 设置页：分组条目 + 点击弹窗（每次进入重建，数值永远是最新的） ----------

    private var settingsGroupBox: LinearLayout? = null

    /**
     * 桌面文件夹页。
     *
     * 为什么要有这页：ColorOS 对我们这种第三方插件不给缩放把手，
     * 拖不动尺寸。所以改成「应用里定布局，插件照着渲染」，
     * 不依赖系统 resize。
     */
    private fun buildDesktopPage() {
        desktopPage.removeAllViews()
        // 先让插件按真实尺寸重测一次，把 widget_cols/rows 校准成实际值，再画预览
        runCatching { WidgetUpdater.refreshAll(this) }

        desktopPage.addView(TextView(this).apply {
            text = "桌面文件夹"
            textSize = 18f
            setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL), android.graphics.Typeface.NORMAL)
            setTextColor(palette.textPrimary)
            setPadding(0, 8, 0, 2)
        })
        desktopPage.addView(TextView(this).apply {
            text = "系统不给拖动尺寸，这里定好布局，插件照着摆"
            textSize = 11f
            setTextColor(palette.textTertiary)
            setPadding(0, 0, 0, dpToPx(14f))
        })

        // 编辑哪一套：横版 / 竖版 —— 统一分段控件（原来是一绿一白两颗大胶囊，比主按钮还抢眼）
        desktopPage.addView(
            segmentControl(listOf("横版布局", "竖版布局"), deskSet) { which, _ ->
                if (which != deskSet) afterJelly {
                    if (which == deskSet) return@afterJelly
                    // 必须先按「旧 deskSet」落盘，再切 —— 否则会按新 slotKey 写盘，把这套槽位写进另一套
                    saveData()
                    deskSet = which
                    loadWidgetSlots()
                    getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE).edit()
                        .putInt("desk_set", deskSet).apply()
                    buildDesktopPage()
                }
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dpToPx(8f) }
        )

        val wideTab = deskSet == 0
        val followNow = if (wideTab) followWide else followTall
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpToPx(6f), 0, dpToPx(10f))
        }
        // 从通知栏复制：安静白卡条目 + ›（原来是淡绿胶囊，和主按钮抢色）
        // 已经跟随通知栏时复制是空操作，整条不画
        if (!followNow) actionRow.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(palette.card, 12f)
            setPadding(dpToPx(14f), dpToPx(10f), dpToPx(10f), dpToPx(10f))
            setOnClickListener { confirmCopyFromNotification() }
            addView(TextView(this@MainActivity).apply {
                text = "从通知栏复制"
                textSize = 13f
                setTextColor(palette.textPrimary)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@MainActivity).apply {
                text = "›"
                textSize = 15f
                setTextColor(palette.textTertiary)
            })
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dpToPx(10f) })
        actionRow.addView(LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = "跟随通知栏"
                textSize = 12f
                setTextColor(if (followNow) palette.accent else palette.textSecondary)
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            addView(JellySwitch(this@MainActivity).apply {
                setCheckedImmediate(followNow)
                onCheckedChange = { on ->
                    if (wideTab) followWide = on else followTall = on
                    postDelayed({
                        if (on) copyFromNotificationTo(wideTab, false) else saveData()
                        if ((deskSet == 0) == wideTab) buildDesktopPage()
                    }, 260)
                }
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dpToPx(8f) })
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { gravity = Gravity.CENTER_VERTICAL })
        desktopPage.addView(actionRow)

        // 桌面排序：与通知页共用分段行画法，横版与竖版各存各的排序方式/常用方向/星标
        val wideSortNow = deskSet == 0
        val deskSortMode = NotifyCore.getDesktopSortMode(this, wideSortNow)
        desktopPage.addView(buildSortModeRow("桌面排序", deskSortMode) { mode ->
            getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE).edit()
                .putInt(if (wideSortNow) "desk_sort_mode_wide" else "desk_sort_mode_tall", mode).apply()
            WidgetUpdater.refreshAll(this@MainActivity)
            buildDesktopPage()
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dpToPx(8f) })

        if (deskSortMode == NotifyCore.SORT_FREQ_ALL) {
            val right = NotifyCore.getDesktopFreqReverse(this, wideSortNow)
            desktopPage.addView(buildFreqSideRow(right) { toRight ->
                getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE).edit()
                    .putBoolean(if (wideSortNow) "desk_freq_reverse_wide" else "desk_freq_reverse_tall", toRight).apply()
                WidgetUpdater.refreshAll(this@MainActivity)
                buildDesktopPage()
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dpToPx(8f) })
        }

        // 极速多选：一次勾一批塞进槽位（隐藏系统/排序在多选里的工具条上）
        // 跟随时槽位由通知栏决定，勾完也会被覆盖 —— 入口不画，改去通知页
        if (followNow) {
            desktopPage.addView(TextView(this).apply {
                text = "这一套正在跟随通知栏：放哪些 App、什么顺序都由「通知」页决定，这里的摆放入口已隐藏。要自己摆，先关掉上面的「跟随通知栏」；排序方式 / 常用方向 / 星标仍各管各的。"
                textSize = 12f
                setTextColor(palette.textSecondary)
                setPadding(0, dpToPx(2f), 0, dpToPx(10f))
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        } else {
            desktopPage.addView(heroButton("极速多选 · ${if (deskSet == 0) "横版" else "竖版"}") { showUnifiedPicker(TARGET_WIDGET) }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dpToPx(10f) })
        }

        // 工具三行并进一张白卡（原来三排整宽大按钮各占一行，像横幅）
        val toolsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(palette.card, 12f)
            setPadding(dpToPx(14f), dpToPx(1f), dpToPx(12f), dpToPx(1f))
        }
        fun quietRow(label: String, hint: String?, onClick: () -> Unit): LinearLayout {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dpToPx(12f), 0, dpToPx(12f))
                setOnClickListener { onClick() }
            }
            row.addView(TextView(this).apply {
                text = label
                textSize = 13f
                setTextColor(palette.textPrimary)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (hint != null) row.addView(TextView(this).apply {
                text = hint
                textSize = 11f
                setTextColor(palette.textTertiary)
            })
            row.addView(TextView(this).apply {
                text = "›"
                textSize = 15f
                setTextColor(palette.textTertiary)
                setPadding(dpToPx(6f), 0, 0, 0)
            })
            return row
        }
        var toolFirst = true
        fun addToolRow(r: LinearLayout) {
            if (!toolFirst) toolsCard.addView(View(this).apply { setBackgroundColor(palette.divider) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(1f)))
            toolFirst = false
            toolsCard.addView(r, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        // 有快照才显示还原入口；跟随时还原也会被覆盖，不画
        if (!followNow && hasSlotsBackup()) {
            addToolRow(quietRow("还原上一次配置", null) {
                androidx.appcompat.app.AlertDialog.Builder(this@MainActivity)
                    .setTitle("还原上一次配置")
                    .setMessage("会把当前这一套（横版或竖版）换回它上一次覆盖之前的样子，另一套不受影响。")
                    .setPositiveButton("还原") { _, _ -> restoreSlotsBackup() }
                    .setNegativeButton("取消", null)
                    .show()
            })
        }
        // 白块自救：强制重新下发一次 RemoteViews
        addToolRow(quietRow("重新加载插件", "桌面变白时点这里") {
            WidgetUpdater.forceRebuild(this@MainActivity)
            Toast.makeText(this@MainActivity, "已重新下发，回桌面看看", Toast.LENGTH_SHORT).show()
        })
        if (!followNow) addToolRow(quietRow("配置存档", "存几套布局来回切") { showPresetsDialog() })
        desktopPage.addView(toolsCard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dpToPx(10f) })

        // 外观：底板只留 白 / 黑 两档（原多色色板删掉）+ 透明度，收进同一张白卡
        desktopPage.addView(TextView(this).apply {
            text = "外观"
            textSize = 12f
            setTextColor(palette.textSecondary)
            setPadding(0, dpToPx(4f), 0, dpToPx(6f))
        })
        val appearanceCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(palette.card, 12f)
            setPadding(dpToPx(14f), dpToPx(1f), dpToPx(12f), dpToPx(6f))
        }
        val bgIsBlack = (Color.red(widgetBgColor) * 299 + Color.green(widgetBgColor) * 587 + Color.blue(widgetBgColor) * 114) / 1000 < 128
        val bgPickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpToPx(9f), 0, dpToPx(9f))
            addView(TextView(this@MainActivity).apply {
                text = "底板"
                textSize = 13f
                setTextColor(palette.textPrimary)
            })
            // 白/黑 放左边：右边留给可拖动的悬浮圆钮（之前右对齐正好被它压住点不到）
            addView(segmentControl(listOf("白", "黑"), if (bgIsBlack) 1 else 0) { which, _ ->
                afterJelly {
                    widgetBgColor = if (which == 1) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
                    widgetBgDark = which == 1
                    saveData()
                    widgetPreview?.let { applyWidgetPreviewBg(it) }
                    WidgetUpdater.refreshAll(this@MainActivity)
                }
            }.apply {
                hPadDp = 16f
                vPadDp = 6f
                textSizeSp = 12f
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dpToPx(12f) })
            addView(View(this@MainActivity), LinearLayout.LayoutParams(0, 1, 1f))
        }
        appearanceCard.addView(bgPickRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        appearanceCard.addView(View(this).apply { setBackgroundColor(palette.divider) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(1f)))
        val alphaLabel = TextView(this).apply {
            text = "底板透明度 $widgetAlpha%"
            textSize = 13f
            setTextColor(palette.textPrimary)
            setPadding(0, dpToPx(10f), 0, dpToPx(2f))
        }
        appearanceCard.addView(alphaLabel)
        val alphaSeek = SeekBar(this).apply {
            max = 95
            progress = widgetAlpha
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    widgetAlpha = progress
                    alphaLabel.text = "底板透明度 $progress%"
                    // 预览对象在后面才创建，这里用字段（可能还是 null，忽略即可）
                    widgetPreview?.let { applyWidgetPreviewBg(it) }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    saveData()
                    WidgetUpdater.refreshAll(this@MainActivity)
                }
            })
        }
        disallowParentIntercept(alphaSeek)
        appearanceCard.addView(alphaSeek, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dpToPx(2f) })
        desktopPage.addView(appearanceCard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dpToPx(8f) })

        // 布局预览（挂到字段上，调透明度时能实时刷）
        val desktopPreview = buildWidgetPreview()
        widgetPreview = desktopPreview
        desktopPage.addView(desktopPreview)

        // 「每行几个」「显示几行」都已删：行列由拉伸插件决定
        // （横版列数两档 7/10、行数 1~10；竖版列数 1~3、行数 1~10，见 WidgetUpdater.measureGrid）

        // 槽位列表：与通知页共用 queueItemRow 画法；显示顺序→真实槽位下标用 desktopDisplayOrder 映射
        desktopPage.addView(TextView(this).apply {
            text = "桌面图标（点一下换应用或换图标，长按置顶）"
            textSize = 13f
            setTextColor(palette.textSecondary)
            setPadding(0, dpToPx(12f), 0, dpToPx(8f))
        })
        val capacity = widgetDisplayCapacity()
        val wideNow = deskSet == 0
        val rawSlots = NotifyCore.rawDesktopSlots(this, wideNow, capacity)
        val slotOrder = NotifyCore.desktopDisplayOrder(this, wideNow, rawSlots)
        val deskPinned = NotifyCore.getDesktopPinnedApps(this, wideNow)
        val slotBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var rowNum = 0
        for (slotIdx in slotOrder) {
            val pkg = rawSlots.getOrNull(slotIdx) ?: continue   // 空位不渲染空壳行
            rowNum++
            val shownNum = rowNum
            val openMenu = {
                showItemActionsDialog(
                    title = appLabelOf(pkg),
                    removeLabel = "从桌面移除",
                    onReplace = { showReplaceAppDialog(true) { np -> replaceDesktopSlot(slotIdx, np) } },
                    onIcon = { showIconSourceDialog(pkg) },
                    onRemove = { clearDesktopSlot(slotIdx) }
                )
            }
            slotBox.addView(
                queueItemRow(
                    rowNumber = shownNum, pkg = pkg, pinned = pkg in deskPinned,
                    onClick = { openMenu() },
                    onLongPress = { togglePinFor(pkg, wideNow) { buildDesktopPage() } },
                    onIcon = { showIconSourceDialog(pkg) },
                    onRemove = { clearDesktopSlot(slotIdx) },
                    onCountChanged = { buildDesktopPage() }
                ),
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dpToPx(6f) }
            )
        }
        desktopPage.addView(slotBox)
    }

    /** 桌面页里的一行槽位：序号 + 图标 + 名称 */
    /**
     * 桌面槽位行：图标 + 名字 + 行尾三颗按钮。
     *
     * 不再有序号、星标、上下箭头 —— 换位靠预览拖动就够了，
     * 留三个按钮把「换谁 / 长什么样 / 不要了」讲清楚。
     * 长按整行 = 置顶（把这一格的应用钉到通知栏最前）。
     */

    /**
     * 慢长按：比系统默认（500ms）更久，且手指一晃就取消。
     *
     * 系统长按时间不能改，所以自己计时。滑动超过 12dp 视为「在划列表」，
     * 直接放弃触发 —— 这才是误置顶的真正来源。
     */
    private var slowPressFired = false

    private fun attachSlowLongPress(
        view: View,
        holdMs: Long = 800,
        onClick: () -> Unit,
        onLongPress: () -> Unit
    ) {
        val slop = dpToPx(12f)
        var downX = 0f
        var downY = 0f
        val job = Runnable {
            if (!slowPressFired) {
                slowPressFired = true
                onLongPress()
            }
        }
        val touchListener = View.OnTouchListener { v, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    slowPressFired = false
                    downX = e.rawX
                    downY = e.rawY
                    v.postDelayed(job, holdMs)
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (Math.abs(e.rawX - downX) > slop || Math.abs(e.rawY - downY) > slop) {
                        v.removeCallbacks(job)
                    }
                }
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL -> v.removeCallbacks(job)
            }
            false   // 不消费事件，点击照常走
        }

        // 触摸事件先到最里层的子 View，只挂在外层收不到，得递归装上
        fun install(v: View) {
            v.setOnTouchListener(touchListener)
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) install(v.getChildAt(i))
            }
        }
        install(view)
        view.setOnClickListener {
            if (!slowPressFired) onClick()
            slowPressFired = false
        }
    }

    /** 按当前范围取某个 App 的打开次数 */
    private fun countInRange(pkg: String): Int {
        val now = System.currentTimeMillis()
        val start = when (listCountRange) {
            0 -> {
                val c = java.util.Calendar.getInstance()
                c.set(java.util.Calendar.HOUR_OF_DAY, 0)
                c.set(java.util.Calendar.MINUTE, 0)
                c.set(java.util.Calendar.SECOND, 0)
                c.set(java.util.Calendar.MILLISECOND, 0)
                c.timeInMillis
            }
            1 -> now - 6L * 86_400_000L
            else -> now - 29L * 86_400_000L
        }
        return NotifyCore.countSince(this, start, pkg)
    }

    /** 次数胶囊：点一下换范围（今日 → 本周 → 本月 → 今日），全列表一起变 */
    private fun countChip(pkg: String, onChanged: () -> Unit): TextView =
        TextView(this).apply {
            // 带上范围前缀：「今日 12 次」，不用点也知道在统计哪一段
            text = when (listCountRange) {
                0 -> "今日"
                1 -> "本周"
                else -> "本月"
            } + " ${countInRange(pkg)} 次"
            textSize = 11f
            gravity = Gravity.CENTER
            // 去胶囊：安静的弱化数字（点击仍可切 今日/本周/本月）
            setTextColor(palette.textTertiary)
            background = null
            setPadding(dpToPx(4f), dpToPx(8f), dpToPx(4f), dpToPx(8f))
            setOnClickListener {
                listCountRange = (listCountRange + 1) % 3
                Toast.makeText(
                    this@MainActivity,
                    when (listCountRange) { 0 -> "按今日统计" 1 -> "按本周统计" else -> "按本月统计" },
                    Toast.LENGTH_SHORT
                ).show()
                onChanged()
            }
        }

    /** 等果冻滑完（230ms）再干活：重建界面/截屏要是抢在动画中间，动画就被拆了。
     *  Activity 没有 View.postDelayed，这里统一走主线程 Handler。 */
    private fun afterJelly(block: () -> Unit) {
        val s = UiTweaks.motionScale
        if (s <= 0.01f) {
            // 减少动画 / 系统关闭动画：不等待过场，直接执行（保留点击反馈）
            uiHandler.post(block)
            return
        }
        uiHandler.postDelayed(block, (260f * s).toLong().coerceIn(80L, 600L))
    }

    /** 分段控件：两个选项就用它，别再做二级菜单（滑块带果冻滑动，见 JellySegments） */
    private fun segmentControl(
        labels: List<String>,
        current: Int,
        onPick: (Int) -> Unit
    ): JellySegments = segmentControl(labels, current) { which, _ -> onPick(which) }

    /** 同上，回调额外拿到控件本身：换主题要从被点的那块长出来，得知道它的圆心 */
    private fun segmentControl(
        labels: List<String>,
        current: Int,
        onPick: (Int, JellySegments) -> Unit
    ): JellySegments {
        // apply 块里的成员名会盖掉同名入参，先换成本地名再喂给控件
        val texts = labels
        val startIdx = current
        val picked = onPick
        return JellySegments(this).apply {
            // 全胶囊：外壳圆角 = 高度的一半，滑块跟着减掉内边距，
            // 曲率天然对齐 —— 之前外壳 10、内层 8，两端会露出两道细弧
            val capA = UiTweaks.capsuleAlpha
            val frost = UiTweaks.capsuleFrost
            trackColor = UiTweaks.scaleAlpha(
                UiTweaks.frostColor(palette.cardSoft, palette.isDark, frost), capA
            )
            trackRadiusDp = UiTweaks.capsuleRadiusFor(20f)
            thumbColor = UiTweaks.scaleAlpha(
                UiTweaks.frostColor(palette.card, palette.isDark, frost), capA
            )
            thumbRadiusDp = UiTweaks.capsuleRadiusFor(17f)
            thumbStrokeColor = if (UiTweaks.card3d) palette.divider else 0
            rimLightAlpha = if (UiTweaks.card3d && UiTweaks.cardGloss) 1 else 0
            textColorOn = palette.textPrimary
            textColorOff = palette.textSecondary
            this.labels = texts
            setSelectionImmediate(startIdx)
            // 选中态就地刷新：回调里不一定重建整页（比如「常用靠左/靠右」只刷数据），
            // 靠重建的话滑块得从零重画，看着像没点上
            onPickChanged = { which ->
                setSelection(which)
                picked(which, this)
            }
        }
    }

    /** 行尾的小文字按钮 */
    private fun smallTextButton(text: String, color: Int = 0, onClick: () -> Unit): TextView =
        TextView(this).apply {
            this.text = text
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(if (color == 0) palette.textSecondary else color)
            // 去胶囊：行尾纯文字按钮，热区靠内边距保 36dp
            background = null
            minHeight = dpToPx(36f)
            setPadding(dpToPx(8f), dpToPx(8f), dpToPx(8f), dpToPx(8f))
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dpToPx(6f) }
        }

    /**
     * 新手引导：第一次打开时把「这四条」讲清楚。
     * 不做分步轮播，一屏说完 —— 分步点四次反而劝退。
     */
    /** 错误日志：看列表 → 点一条看全文 → 可分享 / 清空 */
    private fun showCrashLogDialog() {
        val list = CrashLog.files(this)
        if (list.isEmpty()) {
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("错误日志")
                .setMessage("暂时没有日志。\n\n出问题时它会自动记下来，只存在本机，不会上传。")
                .setPositiveButton("好", null)
                .show()
            return
        }
        val fmt = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
        val names = list.map { f ->
            val kind = when {
                f.name.startsWith("crash") -> "崩溃"
                f.name.startsWith("kill") -> "被杀"
                else -> "异常"
            }
            "$kind · ${fmt.format(java.util.Date(f.lastModified()))}"
        }.toTypedArray()

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("错误日志（${list.size} 条）")
            .setItems(names) { _, which ->
                showSingleLog(list[which])
            }
            .setNeutralButton("全部分享") { _, _ ->
                val text = CrashLog.exportAll(this)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "快捷通知错误日志")
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                runCatching { startActivity(Intent.createChooser(intent, "分享日志")) }
                    .onFailure { Toast.makeText(this, "没有可分享的应用", Toast.LENGTH_SHORT).show() }
            }
            .setNegativeButton("清空") { _, _ ->
                CrashLog.clear(this)
                buildSettingsPage()
                Toast.makeText(this, "已清空", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showSingleLog(file: java.io.File) {
        val text = CrashLog.read(file)
        val box = ScrollView(this).apply {
            addView(TextView(this@MainActivity).apply {
                this.text = text
                textSize = 10.5f
                setTextIsSelectable(true)
                setTextColor(palette.textSecondary)
                setPadding(dpToPx(16f), dpToPx(10f), dpToPx(16f), dpToPx(10f))
            })
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(file.name)
            .setView(box)
            .setPositiveButton("分享这条") { _, _ ->
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "快捷通知错误日志")
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                runCatching { startActivity(Intent.createChooser(intent, "分享日志")) }
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun maybeShowOnboarding() {
        val prefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("onboarded_v1", false)) return
        prefs.edit().putBoolean("onboarded_v1", true).apply()

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(22f), dpToPx(10f), dpToPx(22f), 0)
        }
        val steps = listOf(
            "① 通知页 —— 先选应用" to "这里勾上你常用的 App，它们就会出现在通知栏里。下拉一下就能点，不用回桌面找。",
            "② 统计页 —— 看你都点了什么" to "最常用应用排行、趋势折线，可按时间档和来源筛选。点排行里的一行看详情，再点「看趋势」折线就只看这一个应用。",
            "③ 桌面页 —— 放到桌面" to "桌面小部件的行列靠拖边缘拉伸调整；这里可以排图标、换图标、调底板样式。",
            "④ 设置页 —— 外观与备份" to "主题、夜间模式、备份配置都在这里。掉线自检建议保持开启。"
        )
        for ((title, desc) in steps) {
            box.addView(TextView(this).apply {
                text = title
                textSize = 13f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(palette.textPrimary)
                setPadding(0, dpToPx(10f), 0, dpToPx(3f))
            })
            box.addView(TextView(this).apply {
                text = desc
                textSize = 11.5f
                setLineSpacing(dpToPx(4f).toFloat(), 1f)
                setTextColor(palette.textSecondary)
            })
        }
        box.addView(TextView(this).apply {
            text = "底部那排是导航，四个页各管一件事。"
            textSize = 11f
            setTextColor(palette.textTertiary)
            setPadding(0, dpToPx(14f), 0, 0)
        })

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("欢迎使用快捷通知")
            .setView(box)
            .setPositiveButton("从「图标」页开始") { _, _ -> showPage(appsPage) }
            .setNegativeButton("先随便看看", null)
            .show()
    }

    private fun appLabelOf(pkg: String): String = if (QuickActions.isAction(pkg)) {
        QuickActions.label(pkg)
    } else try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }

    /** 槽位点击：换应用 / 换图标 / 清空 */

    /** 换图标的三个来源 */
    private fun showIconSourceDialog(pkg: String?) {
        if (pkg == null) {
            Toast.makeText(this, "这一格还是空的，先选个应用", Toast.LENGTH_SHORT).show()
            return
        }
        val favCount = AppIcons.favorites(this).size
        val hasFav = favCount > 0

        // 用「动作码」而不是下标：下标会随收藏夹有无而错位
        val ACTION_FAV = 1
        val ACTION_PICK_FAV = 2
        val ACTION_BORROW = 3
        val ACTION_GALLERY = 4
        val ACTION_RESET = 5

        val actions = ArrayList<Int>()
        val labels = ArrayList<String>()
        labels.add("收藏当前图标（钉住现在的样子）"); actions.add(ACTION_FAV)
        if (hasFav) {
            labels.add("从收藏夹选（$favCount 个）"); actions.add(ACTION_PICK_FAV)
        }
        labels.add("借用其他 App 的图标"); actions.add(ACTION_BORROW)
        labels.add("从相册选一张"); actions.add(ACTION_GALLERY)
        labels.add("恢复系统图标"); actions.add(ACTION_RESET)

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("换图标：${appLabelOf(pkg)}")
            .setItems(labels.toTypedArray()) { _, which ->
                when (actions[which]) {
                    ACTION_FAV -> favoriteCurrentIcon(pkg)
                    ACTION_PICK_FAV -> showFavoritesDialog(pkg)
                    ACTION_BORROW -> showBorrowIconDialog(pkg)
                    ACTION_GALLERY -> pickIconFromGallery(pkg)
                    else -> {
                        AppIcons.clear(this, pkg)
                        NotifyCore.invalidateIconCache()
                        IconCache.clear()
                        WidgetUpdater.invalidateIconCache()
                        NotifyCore.refreshNow(this)
                        WidgetUpdater.refreshAll(this)
                        buildDesktopPage()
                        refreshPreviews()
                        Toast.makeText(this, "已恢复系统图标", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .show()
    }

    /** 把目标 App 当前显示的图标收藏成快照（换主题也不变） */
    private fun favoriteCurrentIcon(pkg: String) {
        val file = AppIcons.saveFavorite(this, pkg)
        if (file == null) {
            Toast.makeText(this, "这个图标读不到，收藏失败", Toast.LENGTH_SHORT).show()
            return
        }
        AppIcons.applyFile(this, pkg, file)
        NotifyCore.invalidateIconCache()
        IconCache.clear()
        WidgetUpdater.invalidateIconCache()
        NotifyCore.refreshNow(this)
        WidgetUpdater.refreshAll(this)
        buildDesktopPage()
        refreshPreviews()
        Toast.makeText(this, "已收藏并钉住这个图标", Toast.LENGTH_SHORT).show()
    }

    /**
     * 把内置补充猫图标放进收藏夹：不主动套用，想换哪个自己在收藏夹里挑。
     * 时间戳压到 2021 年，排序永远排在用户自己收藏的后面。
     */
    private fun importBonusIcons() {
        if (!BuildConfig.HAS_ICON_PACK) return
        runCatching {
            val dir = java.io.File(filesDir, "favicons").apply { mkdirs() }
            // 图标集升级后整批重灌：版本号变了就清掉旧 bonus 再复制，避免低清旧版残留
            val p = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
            val bonusVer = 2
            if (p.getInt("bonus_ver", 0) < bonusVer) {
                dir.listFiles()?.filter { it.name.startsWith("bonus_") }?.forEach { it.delete() }
                assets.list("bonus_icons")?.forEach { name ->
                    val f = java.io.File(dir, name)
                    assets.open("bonus_icons/$name").use { input ->
                        f.outputStream().use { input.copyTo(it) }
                    }
                    f.setLastModified(1609459200000L)
                }
                p.edit().putInt("bonus_ver", bonusVer).apply()
            }
        }
    }

    /** 从收藏夹里挑一张套上去（任何 App 都能用），也能从相册导入新图；长按删除 */
    private fun showFavoritesDialog(targetPkg: String?) {
        val list = AppIcons.favorites(this)
        val grid = GridView(this).apply {
            numColumns = 4
            verticalSpacing = dpToPx(6f)
            horizontalSpacing = dpToPx(2f)
            setPadding(dpToPx(8f), dpToPx(6f), dpToPx(8f), dpToPx(6f))
        }
        grid.adapter = object : BaseAdapter() {
            override fun getCount() = list.size
            override fun getItem(position: Int) = list[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val cell = convertView ?: layoutInflater.inflate(R.layout.item_grid_app, parent, false)
                val file = list[position]
                cell.findViewById<ImageView>(R.id.img_icon)
                    .setImageBitmap(android.graphics.BitmapFactory.decodeFile(file.absolutePath))
                val shownName =
                    if (file.name.startsWith("bonus_")) file.nameWithoutExtension.removePrefix("bonus_")
                    else java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
                        .format(java.util.Date(file.lastModified()))
                cell.findViewById<TextView>(R.id.tv_name).text = shownName
                cell.setOnClickListener {
                    if (targetPkg != null) {
                        AppIcons.applyFile(this@MainActivity, targetPkg, file)
                        NotifyCore.invalidateIconCache()
                        IconCache.clear()
                        WidgetUpdater.invalidateIconCache()
                        NotifyCore.refreshNow(this@MainActivity)
                        WidgetUpdater.refreshAll(this@MainActivity)
                        buildDesktopPage()
                        refreshPreviews()
                        Toast.makeText(this@MainActivity, "已套上收藏的图标", Toast.LENGTH_SHORT).show()
                    }
                    favoritesDialog?.dismiss()
                }
                cell.setOnLongClickListener {
                    val name = if (file.name.startsWith("bonus_"))
                        file.nameWithoutExtension.removePrefix("bonus_")
                    else java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
                        .format(java.util.Date(file.lastModified()))
                    newDialog()
                        .setTitle("删除收藏")
                        .setMessage("删掉「$name」？\n正在用它的应用会回到换之前的图标。")
                        .setPositiveButton("删除") { _, _ ->
                            file.delete()
                            // 换图标链路：三处缓存一起清，通知栏和插件立刻变回来
                            NotifyCore.invalidateIconCache()
                            IconCache.clear()
                            WidgetUpdater.invalidateIconCache()
                            NotifyCore.refreshNow(this@MainActivity)
                            WidgetUpdater.refreshAll(this@MainActivity)
                            refreshPreviews()
                            // 重建弹窗刷新列表（文件已删，重新读收藏夹）
                            favoritesDialog?.dismiss()
                            showFavoritesDialog(targetPkg)
                            Toast.makeText(this@MainActivity, "已删除", Toast.LENGTH_SHORT).show()
                        }
                        .setNegativeButton("取消", null)
                        .show()
                    true
                }
                return cell
            }
        }
        // GridView 自己能滚；之前套 ScrollView 会把它压成只显示一行，
        // 图标多了之后窗口直接改成屏高的 65%，一眼能看十来个
        grid.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            (resources.displayMetrics.heightPixels * 0.65f).toInt()
        )
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = "点一下套用 · 长按删除"
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(0, dpToPx(8f), 0, 0)
                setTextColor(palette.textSecondary)
            })
            addView(grid)
        }
        favoritesDialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(if (targetPkg == null) "收藏夹" else "收藏夹：选一张套给「${appLabelOf(targetPkg)}」")
            .setView(body)
            .setNeutralButton("从相册导入") { _, _ -> importIconToFavorites(targetPkg) }
            .setNegativeButton("关闭", null)
            .create()
        favoritesDialog?.show()
    }

    /** 从相册选一张图存进收藏夹（不一定要立刻替换谁） */
    private fun importIconToFavorites(targetPkg: String?) {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
        pendingFavTarget = targetPkg
        @Suppress("DEPRECATION")
        startActivityForResult(Intent.createChooser(intent, "选一张图作为图标"), REQ_FAV_IMPORT)
    }

    /** 借用：列出所有已装应用，挑一个图标给目标应用套上 */
    private fun showBorrowIconDialog(targetPkg: String) {
        val pm = packageManager
        val all = pm.getInstalledApplications(0)
            .filter { it.packageName != targetPkg && pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { it.packageName to pm.getApplicationLabel(it).toString() }
            .sortedBy { it.second }
        if (all.isEmpty()) {
            Toast.makeText(this, "没有可借用的应用", Toast.LENGTH_SHORT).show()
            return
        }
        // 用图标网格代替文字列表 —— 借图标本来就是看长相挑的
        val grid = GridView(this).apply {
            numColumns = 4
            verticalSpacing = dpToPx(4f)
            horizontalSpacing = dpToPx(2f)
            setPadding(dpToPx(8f), dpToPx(6f), dpToPx(8f), dpToPx(6f))
        }
        grid.adapter = object : BaseAdapter() {
            override fun getCount() = all.size
            override fun getItem(position: Int) = all[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val cell = convertView ?: layoutInflater.inflate(R.layout.item_grid_app, parent, false)
                val (pkg, name) = all[position]
                cell.findViewById<ImageView>(R.id.img_icon).setImageDrawable(IconCache.get(this@MainActivity, pkg))
                cell.findViewById<TextView>(R.id.tv_name).text = name
                cell.setOnClickListener {
                    AppIcons.saveBorrowed(this@MainActivity, targetPkg, pkg)
                    NotifyCore.invalidateIconCache()
                    IconCache.clear()
                    WidgetUpdater.invalidateIconCache()
                    NotifyCore.refreshNow(this@MainActivity)
                    WidgetUpdater.refreshAll(this@MainActivity)
                    buildDesktopPage()
                    refreshPreviews()
                    Toast.makeText(this@MainActivity, "图标已替换", Toast.LENGTH_SHORT).show()
                    pendingBorrowDialog?.dismiss()
                }
                return cell
            }
        }

        // 高度设到 GridView 自己身上：AlertDialog 会给外层 ScrollView 重设高度，
        // 之前挂在 ScrollView 上等于没设，所以只露出四个。
        grid.layoutParams = android.widget.AbsListView.LayoutParams(
            android.widget.AbsListView.LayoutParams.MATCH_PARENT, dpToPx(520f)
        )
        val wrap = ScrollView(this).apply {
            addView(grid)
            minimumHeight = dpToPx(520f)
        }
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("借哪个应用的图标")
            .setView(wrap)
            .setNegativeButton("取消", null)
            .create()
        pendingBorrowDialog = dialog
        dialog.show()
    }

    /** 相册选图：选完裁成方形存本地 */
    private fun pickIconFromGallery(targetPkg: String) {
        pendingIconPkg = targetPkg
        val intent = Intent(Intent.ACTION_PICK).apply {
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivityForResult(intent, REQ_PICK_ICON) }
            .onFailure { Toast.makeText(this, "没有可用的相册", Toast.LENGTH_SHORT).show() }
    }

    // ---------- 外观微调页：顶部实时预览卡 + 滑杆/开关/分段 ----------

    /** 高级微调容器：buildTweaksPage 期间临时接管 tweakGroupBox 的挂载点 */
    private var tweakGroupHost: LinearLayout? = null

    private fun tweakGroupBox(title: String): LinearLayout {
        val host = tweakGroupHost ?: tweaksPage
        host.addView(TextView(this).apply {
            text = title
            textSize = 11f
            setTextColor(palette.textSecondary)
            setPadding(dpToPx(4f), dpToPx(16f), 0, dpToPx(6f))
        })
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = if (isProStyle) glassCard(24f) else roundedBg(palette.card, 16f)
            setPadding(dpToPx(14f), dpToPx(4f), dpToPx(14f), dpToPx(4f))
        }
        applyCardShadow(box, if (isProStyle) 7f else 3f, palette.accent)
        host.addView(box, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        return box
    }

    /** 当前风格吃得下这个参数吗？Pro 材质固定的项整行不画，切回 Clear 自动回来 */
    private fun tweakApplies(key: String): Boolean =
        !(isProStyle && key in UiTweaks.PRO_INERT_KEYS)

    /** 这些开关决定下面一整段子项画不画（或改的是哪一套），切完要重建本页 */
    private val tweakRebuildKeys = setOf(
        UiTweaks.K_NIGHT, UiTweaks.K_BG_GRAD_ON, UiTweaks.K_BG_DECOR, UiTweaks.K_REDUCE_MOTION,
        UiTweaks.K_CARD_GLOSS
    )

    /** 自己的图片真在当背景吗？夜里不掺白天图，那时走的还是预设底 */
    private fun photoBgActive(): Boolean = isCustomBackgroundOn() && !isNightNow()

    private fun tweakDivider(box: LinearLayout) {
        if (box.childCount > 0) {
            box.addView(View(this).apply { setBackgroundColor(palette.divider) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1))
        }
    }

    private fun tweakSlider(
        box: LinearLayout,
        preview: TweakPreviewView,
        title: String,
        min: Int,
        max: Int,
        current: Int,
        fmt: (Int) -> String,
        onRelease: (() -> Unit)? = null,
        onValue: (Int) -> Unit
    ) {
        tweakDivider(box)
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpToPx(10f * UiTweaks.densityScale()), 0, dpToPx(2f))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(TextView(this).apply {
            text = title
            textSize = 13f
            setTextColor(palette.textPrimary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val valueTv = TextView(this).apply {
            text = fmt(current)
            textSize = 12f
            setTextColor(palette.textSecondary)
        }
        top.addView(valueTv)
        wrap.addView(top)
        val bar = SeekBar(this).apply {
            this.max = (max - min).coerceAtLeast(1)
            progress = (current - min).coerceIn(0, this.max)
            progressTintList = android.content.res.ColorStateList.valueOf(palette.accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(palette.accent)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(palette.track)
            splitTrack = false
            // 左右各留 10dp 给圆形滑块：原来横向 padding=0，拖到最左/最右时小圆点会被 View 边界裁掉一半
            setPadding(dpToPx(10f), dpToPx(2f), dpToPx(10f), 0)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val v = progress + min
                    valueTv.text = fmt(v)
                    if (fromUser) {
                        onValue(v)
                        UiTweaks.reload(this@MainActivity)
                        preview.invalidate()
                        tweaksDirty = true
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    tweaksDirty = true
                    onRelease?.invoke()
                }
            })
        }
        wrap.addView(bar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        box.addView(wrap)
    }

    private fun tweakSwitch(
        box: LinearLayout,
        preview: TweakPreviewView,
        title: String,
        key: String,
        default: Boolean
    ) {
        tweakDivider(box)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpToPx(10f * UiTweaks.densityScale()), 0, dpToPx(10f * UiTweaks.densityScale()))
        }
        row.addView(TextView(this).apply {
            text = title
            textSize = 13f
            setTextColor(palette.textPrimary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val sw = JellySwitch(this).apply {
            trackOffColor = alphaOf(palette.textPrimary, 0x33)
            trackOnColor = palette.accent
            setCheckedImmediate(UiTweaks.getBool(this@MainActivity, key, default))
            onCheckedChange = { on ->
                UiTweaks.putBool(this@MainActivity, key, on)
                UiTweaks.reload(this@MainActivity)
                tweaksDirty = true
                preview.invalidate()
                // 夜间单独微调开关会改变“当前编辑哪一套”及说明文字，重建本页刷新
                if (key in tweakRebuildKeys) tweaksPage.post { rebuildTweaksKeepScroll() }
            }
        }
        row.addView(sw)
        box.addView(row)
    }

    private fun tweakSegment(
        box: LinearLayout,
        preview: TweakPreviewView,
        title: String,
        labels: List<String>,
        current: Int,
        onPick: (Int) -> Unit
    ) {
        tweakDivider(box)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpToPx(8f * UiTweaks.densityScale()), 0, dpToPx(8f * UiTweaks.densityScale()))
        }
        row.addView(TextView(this).apply {
            text = title
            textSize = 13f
            setTextColor(palette.textPrimary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(segmentControl(labels, current) { which ->
            onPick(which)
            UiTweaks.reload(this@MainActivity)
            preview.invalidate()
            tweaksDirty = true
        })
        box.addView(row)
    }

    private fun applyTweaksRecreate() {
        UiTweaks.reload(this)
        UiTweaks.forcePage = 2
        UiTweaks.forceScrollY = if (::rootScroll.isInitialized) rootScroll.scrollY else 0
        UiTweaks.openTweaksOnce = true
        fadeRecreate()
    }

    private fun rebuildTweaksKeepScroll() {
        val y = if (::rootScroll.isInitialized) rootScroll.scrollY else 0
        buildTweaksPage()
        if (::rootScroll.isInitialized) rootScroll.post { rootScroll.scrollTo(0, y) }
    }

    private fun backgroundSummary(): String = when {
        // 摘要说的是「屏幕上真在用的底」：图片铺满时渐变/底色都不参与，别报渐变
        photoBgActive() -> "自定义图片"
        UiTweaks.bgGradOn -> "自定义渐变"
        UiTweaks.bgCustom.isNotBlank() -> "自定义底色 ${UiTweaks.bgCustom.uppercase()}"
        isCustomBackgroundOn() -> "自定义图片（夜里走预设底）"
        else -> AppTheme.appearanceLabels[if (AppTheme.readAppearance(this) == AppTheme.APPEARANCE_DIM) AppTheme.APPEARANCE_DARK else AppTheme.readAppearance(this)]
    }

    private fun accentSummary(): String =
        if (UiTweaks.customAccent.isNotBlank()) "自定义 ${UiTweaks.customAccent.uppercase()}"
        else AppTheme.accentLabels[palette.accentId]

    private fun recipeObj(vararg pairs: Pair<String, Any>): org.json.JSONObject {
        val o = org.json.JSONObject()
        for ((k, v) in pairs) o.put(k, v)
        return o
    }

    /** 内置 4 套配方（与 2.0 原型一致） */
    private fun builtinRecipes(): List<Triple<String, String, org.json.JSONObject>> = listOf(
        Triple("晴空", "天光 · 海盐蓝", recipeObj(
            UiTweaks.K_BG_CUSTOM to "#F3F5F8", UiTweaks.K_ACCENT_CUSTOM to "#007AFF",
            UiTweaks.K_GLOW_FOLLOW to true, UiTweaks.K_BG_GLOW to 100,
            UiTweaks.K_CARD_RADIUS to 16, UiTweaks.K_CARD_SHADOW to 100, UiTweaks.K_CARD_STROKE to 10,
            UiTweaks.K_CARD_TINT to 0, UiTweaks.K_CARD_GLOSS_PCT to 100,
            UiTweaks.K_CAPSULE_BLUR to 45, UiTweaks.K_CAPSULE_RADIUS to 20, UiTweaks.K_CAPSULE_ALPHA to 100,
            UiTweaks.K_DECOR_TYPE to 0, UiTweaks.K_DECOR_STRENGTH to 100, UiTweaks.K_VIGNETTE to 0
        )),
        Triple("奶油木", "奶咖 · 奶油杏", recipeObj(
            UiTweaks.K_BG_CUSTOM to "#EFE9E1", UiTweaks.K_ACCENT_CUSTOM to "#D9923B",
            UiTweaks.K_GLOW_FOLLOW to true, UiTweaks.K_BG_GLOW to 120,
            UiTweaks.K_CARD_RADIUS to 24, UiTweaks.K_CARD_SHADOW to 70, UiTweaks.K_CARD_STROKE to 6,
            UiTweaks.K_CARD_TINT to 1, UiTweaks.K_CARD_GLOSS_PCT to 100,
            UiTweaks.K_CAPSULE_BLUR to 70, UiTweaks.K_CAPSULE_RADIUS to 28, UiTweaks.K_CAPSULE_ALPHA to 92,
            UiTweaks.K_DECOR_TYPE to 3, UiTweaks.K_DECOR_STRENGTH to 80, UiTweaks.K_VIGNETTE to 20
        )),
        Triple("纸墨", "暖纸 · 纸墨", recipeObj(
            UiTweaks.K_BG_CUSTOM to "#F4EFE4", UiTweaks.K_ACCENT_CUSTOM to "#4A443C",
            UiTweaks.K_GLOW_FOLLOW to false, UiTweaks.K_BG_GLOW to 50,
            UiTweaks.K_CARD_RADIUS to 8, UiTweaks.K_CARD_SHADOW to 35, UiTweaks.K_CARD_STROKE to 0,
            UiTweaks.K_CARD_TINT to 0, UiTweaks.K_CARD_GLOSS_PCT to 40,
            UiTweaks.K_CAPSULE_BLUR to 25, UiTweaks.K_CAPSULE_RADIUS to 10, UiTweaks.K_CAPSULE_ALPHA to 100,
            UiTweaks.K_DECOR_TYPE to 4, UiTweaks.K_DECOR_STRENGTH to 90, UiTweaks.K_VIGNETTE to 15
        )),
        Triple("赛博薄荷", "淡紫 · 赛博青 · 光束", recipeObj(
            UiTweaks.K_BG_CUSTOM to "#F3F0F9", UiTweaks.K_ACCENT_CUSTOM to "#00A6C8",
            UiTweaks.K_ACCENT2 to "#6C5CE7", UiTweaks.K_GLOW_FOLLOW to true, UiTweaks.K_BG_GLOW to 150,
            UiTweaks.K_CARD_RADIUS to 22, UiTweaks.K_CARD_SHADOW to 120, UiTweaks.K_CARD_STROKE to 12,
            UiTweaks.K_CARD_TINT to 2, UiTweaks.K_CAPSULE_BLUR to 85, UiTweaks.K_CAPSULE_RADIUS to 26,
            UiTweaks.K_CAPSULE_ALPHA to 85, UiTweaks.K_DECOR_TYPE to 1, UiTweaks.K_DECOR_STRENGTH to 50,
            UiTweaks.K_VIGNETTE to 30, UiTweaks.K_CARD_LENS to 1
        ))
    )

    private fun applyRecipe(kv: org.json.JSONObject) {
        UiTweaks.applySnapshot(this, kv)
        UiTweaks.forcePage = 2
        UiTweaks.forceScrollY = 0
        UiTweaks.openTweaksOnce = true
        fadeRecreate()
    }

    private fun saveCurrentRecipe() {
        val arr = UiTweaks.readRecipes(this)
        if (arr.length() >= 4) {
            Toast.makeText(this, "最多存 4 套自己的配方，先长按删掉一套", Toast.LENGTH_SHORT).show()
            return
        }
        val o = org.json.JSONObject()
        o.put("name", "我的配方 ${arr.length() + 1}")
        // 记下是在哪一套下存的，卡片上标出来，免得日后忘了这套的来历
        o.put("night", UiTweaks.nightOn)
        o.put("kv", UiTweaks.snapshot(this))
        arr.put(o)
        UiTweaks.saveRecipes(this, arr)
        rebuildTweaksKeepScroll()
        Toast.makeText(
            this,
            "已存为「我的配方 ${arr.length()}」（${if (UiTweaks.nightOn) "夜间套" else "白天套"}），长按可删除",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun rollDice() {
        val rnd = java.util.Random()
        val hue = rnd.nextFloat() * 360f
        fun hsl(h: Float, s: Float, l: Float): String {
            val c = Color.HSVToColor(floatArrayOf(((h % 360f) + 360f) % 360f, s, l))
            return String.format("#%06X", 0xFFFFFF and c)
        }
        val bgHue = if (rnd.nextBoolean()) hue else hue + 180f
        val prefs = UiTweaks.prefs(this)
        val ed = prefs.edit()
        ed.putString(UiTweaks.K_ACCENT_CUSTOM, hsl(hue, 0.55f + rnd.nextFloat() * 0.15f, 0.44f + rnd.nextFloat() * 0.10f))
        if (rnd.nextFloat() < 0.45f) ed.putString(UiTweaks.K_ACCENT2, hsl(hue + 32f, 0.50f + rnd.nextFloat() * 0.15f, 0.52f + rnd.nextFloat() * 0.08f))
        else ed.remove(UiTweaks.K_ACCENT2)
        // 底色压成低饱和浅色（HSV s 0.10~0.18, v 0.94），上次 0.32 饱和度满屏偏浓
        ed.putString(UiTweaks.K_BG_CUSTOM, hsl(bgHue, 0.10f + rnd.nextFloat() * 0.08f, 0.94f))
        ed.remove(UiTweaks.K_BG_GRAD_ON)
        ed.putBoolean(UiTweaks.K_GLOW_FOLLOW, true)
        UiTweaks.putInt(this, UiTweaks.K_BG_GLOW, 80 + rnd.nextInt(71))
        UiTweaks.putInt(this, UiTweaks.K_CARD_RADIUS, listOf(10, 14, 18, 22, 26)[rnd.nextInt(5)])
        UiTweaks.putInt(this, UiTweaks.K_CARD_SHADOW, 60 + rnd.nextInt(81))
        UiTweaks.putInt(this, UiTweaks.K_CARD_STROKE, listOf(0, 6, 10, 14)[rnd.nextInt(4)])
        UiTweaks.putInt(this, UiTweaks.K_CARD_TINT, rnd.nextInt(3))
        UiTweaks.putInt(this, UiTweaks.K_CARD_GLOSS_PCT, listOf(60, 100, 130)[rnd.nextInt(3)])
        UiTweaks.putInt(this, UiTweaks.K_CAPSULE_BLUR, 20 + rnd.nextInt(66))
        UiTweaks.putInt(this, UiTweaks.K_CAPSULE_RADIUS, listOf(14, 20, 24, 28)[rnd.nextInt(4)])
        UiTweaks.putInt(this, UiTweaks.K_CAPSULE_ALPHA, 85 + rnd.nextInt(16))
        UiTweaks.putInt(this, UiTweaks.K_DECOR_TYPE, rnd.nextInt(5))
        UiTweaks.putInt(this, UiTweaks.K_DECOR_STRENGTH, 40 + rnd.nextInt(61))
        UiTweaks.putInt(this, UiTweaks.K_VIGNETTE, listOf(0, 12, 22, 34)[rnd.nextInt(4)])
        UiTweaks.putInt(this, UiTweaks.K_CARD_LENS, if (rnd.nextFloat() < 0.4f) 1 else 0)
        ed.apply()
        UiTweaks.reload(this)
        Toast.makeText(this, "换了一套配色，再点骰子继续", Toast.LENGTH_SHORT).show()
        UiTweaks.forcePage = 2
        UiTweaks.forceScrollY = 0
        UiTweaks.openTweaksOnce = true
        fadeRecreate()
    }

    /** 从背景图提一个主色（按饱和度加权平均 → 略提饱和、压一点亮度） */
    private fun dominantColor(bmp: Bitmap): Int {
        val size = 24
        val small = Bitmap.createScaledBitmap(bmp, size, size, true)
        val px = IntArray(size * size)
        small.getPixels(px, 0, size, 0, 0, size, size)
        var r = 0.0; var g = 0.0; var b = 0.0; var ws = 0.0
        for (c in px) {
            val cr = Color.red(c); val cg = Color.green(c); val cb = Color.blue(c)
            val mx = maxOf(cr, cg, cb); val mn = minOf(cr, cg, cb)
            val w = 0.2 + (mx - mn) / 255.0 * 0.8
            r += cr * w; g += cg * w; b += cb * w; ws += w
        }
        if (ws <= 0.0) return 0xFF007AFF.toInt()
        val hsv = FloatArray(3)
        Color.RGBToHSV((r / ws).toInt().coerceIn(0, 255), (g / ws).toInt().coerceIn(0, 255), (b / ws).toInt().coerceIn(0, 255), hsv)
        hsv[1] = (hsv[1] * 1.12f + 0.08f).coerceAtMost(0.88f)
        hsv[2] = (hsv[2] * 0.92f).coerceIn(0.35f, 0.78f)
        return Color.HSVToColor(hsv)
    }

    private fun recipeCard(name: String, desc: String, kv: org.json.JSONObject, onClick: () -> Unit): View {
        val bgHex = kv.optString(UiTweaks.K_BG_CUSTOM, "").ifBlank { "#F3F5F8" }
        val accentHex = kv.optString(UiTweaks.K_ACCENT_CUSTOM, "").ifBlank { "#007AFF" }
        val accent2Hex = kv.optString(UiTweaks.K_ACCENT2, "").ifBlank {
            String.format("#%06X", 0xFFFFFF and UiTweaks.shiftHue(UiTweaks.parseHex(accentHex, 0xFF007AFF.toInt()), 40f))
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(8f), dpToPx(8f), dpToPx(8f), dpToPx(8f))
            background = roundedBg(palette.cardSoft, 14f)
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(dpToPx(96f), LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = dpToPx(8f) }
        }
        val mini = FrameLayout(this).apply {
            background = roundedBg(UiTweaks.parseHex(bgHex, 0xFFF3F5F8.toInt()), 10f)
            setPadding(dpToPx(6f), dpToPx(6f), dpToPx(6f), dpToPx(6f))
        }
        mini.addView(View(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(UiTweaks.parseHex(accentHex, 0xFF007AFF.toInt()))
            }
            layoutParams = FrameLayout.LayoutParams(dpToPx(14f), dpToPx(14f)).apply { gravity = Gravity.BOTTOM or Gravity.START }
        })
        mini.addView(View(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(UiTweaks.parseHex(accent2Hex, 0xFF6C5CE7.toInt()))
            }
            layoutParams = FrameLayout.LayoutParams(dpToPx(14f), dpToPx(14f)).apply { gravity = Gravity.BOTTOM or Gravity.END }
        })
        card.addView(mini, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(42f)))
        card.addView(TextView(this).apply {
            text = name; textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(palette.textPrimary)
            setPadding(0, dpToPx(6f), 0, 0)
        })
        card.addView(TextView(this).apply {
            text = desc; textSize = 10f; setTextColor(palette.textSecondary)
            setPadding(0, dpToPx(2f), 0, 0)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        return card
    }

    private fun tweakHint(box: LinearLayout, msg: String) {
        box.addView(TextView(this).apply {
            text = msg
            textSize = 11f
            setTextColor(palette.textSecondary)
            setLineSpacing(dpToPx(3f).toFloat(), 1f)
            setPadding(0, dpToPx(2f), 0, dpToPx(8f))
        })
    }

    private fun tweakButton(box: LinearLayout, text: String, primary: Boolean = false, onClick: () -> Unit) {
        tweakDivider(box)
        val b = TextView(this).apply {
            this.text = text
            textSize = 12.5f
            gravity = Gravity.CENTER
            setTextColor(if (primary) Color.WHITE else palette.accent)
            background = if (primary) roundedBg(palette.accent, 12f) else roundedGlass(palette.accentSoft, 12f)
            setPadding(dpToPx(12f), dpToPx(9f), dpToPx(12f), dpToPx(9f))
            setOnClickListener { onClick() }
        }
        box.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dpToPx(8f); bottomMargin = dpToPx(4f)
        })
    }

    private fun tweakLinkRow(box: LinearLayout, title: String, value: String, onClick: () -> Unit): TextView {
        tweakDivider(box)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpToPx(12f * UiTweaks.densityScale()), 0, dpToPx(12f * UiTweaks.densityScale()))
            setOnClickListener { onClick() }
        }
        row.addView(TextView(this).apply {
            text = title; textSize = 13f; setTextColor(palette.textPrimary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val valueTv = TextView(this).apply {
            text = value; textSize = 12f; setTextColor(palette.textSecondary)
            setPadding(0, 0, dpToPx(6f), 0)
        }
        row.addView(valueTv)
        row.addView(TextView(this).apply { text = "›"; textSize = 15f; setTextColor(palette.textTertiary) })
        box.addView(row)
        return valueTv
    }

    private fun tweakSwitchDynamic(box: LinearLayout, preview: TweakPreviewView?, title: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
        tweakDivider(box)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpToPx(10f * UiTweaks.densityScale()), 0, dpToPx(10f * UiTweaks.densityScale()))
        }
        row.addView(TextView(this).apply { text = title; textSize = 13f; setTextColor(palette.textPrimary) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val sw = JellySwitch(this).apply {
            trackOffColor = alphaOf(palette.textPrimary, 0x33)
            trackOnColor = palette.accent
            setCheckedImmediate(checked)
            onCheckedChange = { on ->
                onToggle(on)
                UiTweaks.reload(this@MainActivity)
                preview?.invalidate()
                tweaksDirty = true
            }
        }
        row.addView(sw)
        box.addView(row)
    }

    private fun tweakColorRow(
        box: LinearLayout,
        title: String,
        key: String,
        defaultHex: String,
        recreate: Boolean,
        onChange: (() -> Unit)? = null
    ) {
        tweakDivider(box)
        val prefs = UiTweaks.prefs(this)
        val curHex = (prefs.getString(key, defaultHex) ?: defaultHex).ifBlank { defaultHex }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpToPx(10f * UiTweaks.densityScale()), 0, dpToPx(10f * UiTweaks.densityScale()))
        }
        row.addView(TextView(this).apply { text = title; textSize = 13f; setTextColor(palette.textPrimary) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val swatch = View(this).apply {
            background = roundedBg(UiTweaks.parseHex(curHex, 0xFF007AFF.toInt()), 6f)
            layoutParams = LinearLayout.LayoutParams(dpToPx(18f), dpToPx(18f)).apply { rightMargin = dpToPx(8f) }
        }
        row.addView(swatch)
        val hexTv = TextView(this).apply { text = curHex.uppercase(); textSize = 12f; setTextColor(palette.textSecondary) }
        row.addView(hexTv)
        row.setOnClickListener {
            val now = (UiTweaks.prefs(this).getString(key, defaultHex) ?: defaultHex).ifBlank { defaultHex }
            showColorPicker(title, now) { hex ->
                prefs.edit().putString(key, hex).apply()
                swatch.background = roundedBg(UiTweaks.parseHex(hex, 0xFF007AFF.toInt()), 6f)
                hexTv.text = hex.uppercase()
                UiTweaks.reload(this)
                if (recreate) applyTweaksRecreate() else onChange?.invoke()
            }
        }
        box.addView(row)
    }

    /** 全宽分段（标题单独一行、选项铺满），用于 5~6 个选项的布局/纹理/字号 */
    private fun tweakSegmentWide(
        box: LinearLayout,
        preview: TweakPreviewView,
        title: String,
        labels: List<String>,
        current: Int,
        onPick: (Int) -> Unit
    ) {
        tweakDivider(box)
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpToPx(9f * UiTweaks.densityScale()), 0, dpToPx(9f * UiTweaks.densityScale()))
        }
        wrap.addView(TextView(this).apply {
            text = title
            textSize = 13f
            setTextColor(palette.textPrimary)
        })
        val seg = segmentControl(labels, current) { which ->
            onPick(which)
            UiTweaks.reload(this@MainActivity)
            preview.invalidate()
            tweaksDirty = true
        }
        wrap.addView(seg, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dpToPx(8f) })
        box.addView(wrap)
    }

    /** 自定义取色：色相 / 饱和度 / 明度三条滑杆 + 实时色块（不依赖外部库） */
    private fun showColorPicker(title: String, initialHex: String, onPick: (String) -> Unit) {
        val start = UiTweaks.parseHex(initialHex, 0xFF007AFF.toInt())
        val hsv0 = FloatArray(3)
        Color.colorToHSV(start, hsv0)
        val hsv = floatArrayOf(hsv0[0], hsv0[1], hsv0[2])
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(20f), dpToPx(14f), dpToPx(20f), dpToPx(6f))
        }
        val swatch = View(this).apply {
            background = roundedBg(Color.HSVToColor(hsv), 12f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(40f))
        }
        box.addView(swatch)
        val hexTv = TextView(this).apply {
            textSize = 12f
            setTextColor(palette.textSecondary)
            setPadding(dpToPx(2f), dpToPx(8f), 0, 0)
        }
        box.addView(hexTv)
        fun toHex(): String = String.format("#%06X", 0xFFFFFF and Color.HSVToColor(hsv))
        fun sync() {
            swatch.background = roundedBg(Color.HSVToColor(hsv), 12f)
            hexTv.text = "当前：" + toHex()
        }
        fun bar(label: String, max: Int, value: Int, onChange: (Int) -> Unit) {
            box.addView(TextView(this).apply {
                text = label; textSize = 12f; setTextColor(palette.textPrimary)
                setPadding(0, dpToPx(8f), 0, 0)
            })
            val sb = SeekBar(this).apply {
                this.max = max
                progress = value
                progressTintList = android.content.res.ColorStateList.valueOf(palette.accent)
                thumbTintList = android.content.res.ColorStateList.valueOf(palette.accent)
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(palette.track)
                splitTrack = false
                setPadding(dpToPx(10f), dpToPx(2f), dpToPx(10f), 0)
            }
            sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) { onChange(p); sync() }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
            box.addView(sb)
        }
        bar("色相", 360, hsv[0].toInt()) { hsv[0] = it.toFloat() }
        bar("饱和度", 100, (hsv[1] * 100).toInt()) { hsv[1] = it / 100f }
        bar("明度", 100, (hsv[2] * 100).toInt()) { hsv[2] = it / 100f }
        sync()
        newDialog().setTitle(title).setView(box)
            .setPositiveButton("应用") { _, _ -> onPick(toHex()) }
            .setNegativeButton("取消", null).show()
    }

    private fun buildTweaksPage() {
        tweaksPage.removeAllViews()
        tweaksPage.addView(pageBack("设置") { showPage(settingsPage) })
        tweaksPage.addView(TextView(this).apply {
            text = "外观微调"
            textSize = 18f
            setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL), android.graphics.Typeface.NORMAL)
            setTextColor(palette.textPrimary)
        })
        tweaksPage.addView(TextView(this).apply {
            text = "拖一下就能在下面的卡片上看到效果；离开本页时全局生效。" +
                (if (UiTweaks.nightOn) "当前夜间：视觉项改的是夜间套。" else "日常用「常用」就够，全部参数在「高级微调」里。")
            textSize = 11f
            setTextColor(palette.textSecondary)
            setPadding(0, dpToPx(4f), 0, 0)
        })

        val prefs = UiTweaks.prefs(this)
        val preview = TweakPreviewView(this, palette).apply {
            contentDescription = "外观微调实时预览"
        }
        tweaksPage.addView(preview, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(218f)
        ).apply { topMargin = dpToPx(12f) })

        // ============ F · 外观配方 ============
        val recBox = tweakGroupBox("外观配方")
        val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val rcRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dpToPx(8f), dpToPx(8f), dpToPx(4f))
        }
        for ((name, desc, kv) in builtinRecipes()) {
            rcRow.addView(recipeCard(name, desc, kv) { applyRecipe(kv) })
        }
        val customRecipes = UiTweaks.readRecipes(this)
        for (i in 0 until customRecipes.length()) {
            val o = customRecipes.optJSONObject(i) ?: continue
            val kv = o.optJSONObject("kv") ?: continue
            val src = if (o.optBoolean("night", false)) "夜间存的" else "白天存的"
            val card = recipeCard(o.optString("name", "我的配方"), src, kv) { applyRecipe(kv) }
            card.setOnLongClickListener {
                customRecipes.remove(i)
                UiTweaks.saveRecipes(this, customRecipes)
                rebuildTweaksKeepScroll()
                Toast.makeText(this, "已删除这套配方", Toast.LENGTH_SHORT).show()
                true
            }
            rcRow.addView(card)
        }
        hs.addView(rcRow)
        recBox.addView(hs)
        tweakHint(recBox, "配方只改当前这一套：白天点改白天，夜间（开了「夜间单独微调」）点改夜间，另一套一个字都不动。")
        tweakButton(recBox, "🎲 配色骰子 · 随机一套和谐配色") { rollDice() }
        // 恢复默认：放在配色骰子正下方（原来沉在整页最底），点完立即重建回本页并保留滚动位置
        val resetBtn = TextView(this).apply {
            text = "恢复默认外观"
            textSize = 12.5f
            gravity = Gravity.CENTER
            setTextColor(palette.dangerText)
            background = roundedGlass(palette.dangerBg, 12f)
            setPadding(dpToPx(12f), dpToPx(9f), dpToPx(12f), dpToPx(9f))
            setOnClickListener {
                UiTweaks.reset(this@MainActivity)
                Toast.makeText(this@MainActivity, "已恢复默认外观", Toast.LENGTH_SHORT).show()
                applyTweaksRecreate()
            }
        }
        recBox.addView(resetBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dpToPx(8f); bottomMargin = dpToPx(4f) })
        tweakButton(recBox, "＋ 把当前外观存为我的配方（长按可删除）") { saveCurrentRecipe() }
        tweakHint(recBox, "配方 = 主题色 + 副色 + 背景 + 光晕 + 卡片 + 纹理 + 胶囊等全部微调参数打包；点一套整套换，之后还能继续微调。")

        // ============ 常用：默认只露这几项，其余收进「高级微调」 ============
        val advOpen = prefs.getBoolean("tw_adv_open", false)
        val quick = tweakGroupBox("常用")
        tweakLinkRow(quick, "主题色", accentSummary()) { showAccentDialog() }
        if (!isProStyle) tweakLinkRow(quick, "背景", backgroundSummary()) { showAppearanceDialog() }
        tweakSlider(quick, preview, "卡片圆角", 6, 32,
            UiTweaks.getInt(this@MainActivity, UiTweaks.K_CARD_RADIUS, UiTweaks.DEF_CARD_RADIUS.toInt()), { "$it dp" },
            onRelease = { rebuildTweaksKeepScroll() }) { v ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_CARD_RADIUS, v)
        }
        if (!photoBgActive()) tweakSlider(quick, preview, "光晕强度（渗色）", 0, 160,
            UiTweaks.getInt(this@MainActivity, UiTweaks.K_BG_GLOW, UiTweaks.DEF_BG_GLOW),
            { if (it == 0) "关闭" else "$it%" },
            onRelease = { rebuildTweaksKeepScroll() }) { v ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_BG_GLOW, v)
        }
        tweakSegmentWide(quick, preview, "全局字号", listOf("0.9×", "1.0×", "1.1×", "1.15×"),
            listOf(90, 100, 110, 115).indexOf(UiTweaks.getInt(this@MainActivity, UiTweaks.K_FONT_SCALE, 100)).coerceAtLeast(0)) { which ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_FONT_SCALE, listOf(90, 100, 110, 115)[which])
            tweaksPage.post { applyTweaksRecreate() }
        }
        tweakLinkRow(quick, "高级微调", if (advOpen) "已展开 · 点一下收起" else "已收起 · 点开全部参数") {
            prefs.edit().putBoolean("tw_adv_open", !advOpen).apply()
            rebuildTweaksKeepScroll()
        }
        tweakHint(quick, "日常够用就这几项。夜间单独微调、副色、胶囊、纹理、排版、形态、动效等全部参数在「高级微调」里；当前用不上的项一律不显示（换风格、换背景、关掉父开关都会），但值都留着，条件回来就自动回来。")

        // 高级区整体挂进一个容器，收起时只是 GONE，参数一个不丢
        val advHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (advOpen) View.VISIBLE else View.GONE
        }
        tweaksPage.addView(advHost, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        tweakGroupHost = advHost

        // ============ A · 颜色轴 ============
        val col = tweakGroupBox("颜色轴")
        tweakLinkRow(col, "主题色", accentSummary()) { showAccentDialog() }
        tweakHint(col, "预设 20 套（新增 莫兰迪 / 奶油杏 / 薄荷 / 赛博青 / 纸墨 / 玫瑰灰）；选单最后一项可自定义取色（色相 / 饱和度 / 明度）。深色下自定义色会自动抬到可读明度。")
        if (tweakApplies(UiTweaks.K_GLOW_FOLLOW) && UiTweaks.bgGlowScale > 0f && !photoBgActive()) {
            tweakSwitch(col, preview, "光晕跟随主题色", UiTweaks.K_GLOW_FOLLOW, true)
            tweakHint(col, "打开后背景光晕由主题色派生（同色 / +40° / -35° / 邻近）；关闭则是固定的蓝 / 橙 / 青。")
        }
        tweakSwitchDynamic(col, preview, "渐变强调（双色）", (prefs.getString(UiTweaks.K_ACCENT2, "") ?: "").isNotBlank()) { on ->
            val ed = prefs.edit()
            if (on) ed.putString(UiTweaks.K_ACCENT2, String.format("#%06X", 0xFFFFFF and UiTweaks.shiftHue(palette.accent, 40f)))
            else ed.remove(UiTweaks.K_ACCENT2)
            ed.apply()
            tweaksPage.post { rebuildTweaksKeepScroll() }
        }
        tweakHint(col, "副色用在核心入口按钮的渐变另一端；不开就是主题色偏移 36°。")
        if ((prefs.getString(UiTweaks.K_ACCENT2, "") ?: "").isNotBlank()) {
            tweakDivider(col)
            val a2Row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dpToPx(10f), 0, dpToPx(2f))
            }
            a2Row.addView(TextView(this).apply { text = "副色"; textSize = 13f; setTextColor(palette.textPrimary) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            col.addView(a2Row)
            val a2cur = prefs.getString(UiTweaks.K_ACCENT2, "") ?: ""
            val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dpToPx(4f), 0, dpToPx(4f)) }
            val candidates = listOf(
                "同色系" to UiTweaks.shiftHue(palette.accent, 40f),
                "邻近" to UiTweaks.shiftHue(palette.accent, -35f),
                "互补" to UiTweaks.shiftHue(palette.accent, 180f)
            )
            for ((label, c) in candidates) {
                val hex = String.format("#%06X", 0xFFFFFF and c)
                val selected = a2cur.equals(hex, ignoreCase = true)
                val chip = TextView(this).apply {
                    text = "  $label  "
                    textSize = 12f
                    setTextColor(if (selected) palette.accent else palette.textSecondary)
                    background = roundedGlass(if (selected) palette.accentSoft else palette.cardSoft, 14f)
                    setPadding(dpToPx(10f), dpToPx(6f), dpToPx(10f), dpToPx(6f))
                    setOnClickListener {
                        prefs.edit().putString(UiTweaks.K_ACCENT2, hex).apply()
                        UiTweaks.reload(this@MainActivity)
                        preview.invalidate()
                        tweaksDirty = true
                        rebuildTweaksKeepScroll()
                    }
                }
                chipRow.addView(chip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = dpToPx(6f) })
            }
            col.addView(chipRow)
            tweakColorRow(col, "副色（自定义）", UiTweaks.K_ACCENT2,
                String.format("#%06X", 0xFFFFFF and UiTweaks.shiftHue(palette.accent, 40f)), recreate = false) {
                preview.invalidate()
                tweaksDirty = true
            }
        }
        if (isCustomBackgroundOn()) tweakButton(col, "从背景图取主色设为主题色") {
            val bmp = loadCustomBgBitmap()
            if (bmp == null) {
                Toast.makeText(this, "背景图读不出来，重新选一张试试", Toast.LENGTH_SHORT).show()
            } else {
                val hex = String.format("#%06X", 0xFFFFFF and dominantColor(bmp))
                prefs.edit().putString(UiTweaks.K_ACCENT_CUSTOM, hex).apply()
                Toast.makeText(this, "已取主色 $hex 设为主题色", Toast.LENGTH_SHORT).show()
                applyTweaksRecreate()
            }
        }

        // ============ B · 背景轴 ============
        val bgBox = tweakGroupBox("背景轴")
        val photoBg = photoBgActive()
        val gradOn = UiTweaks.bgGradOn
        val glowOn = UiTweaks.bgGlowScale > 0f
        if (!isProStyle) tweakLinkRow(bgBox, "背景", backgroundSummary()) { showAppearanceDialog() }
        tweakHint(bgBox, if (isProStyle) "Pro 用自己的画布底色，背景档已隐藏；自定义底色 / 渐变 / 图片增强照常生效（当前用不上的会自动隐藏）。"
            else "预设 11 种 + 自定义图片；下面还能叠自定义底色 / 渐变 / 图片增强。建议新微调都开在「深色」背景之后再看。")
        if (photoBg) {
            // 图片铺满整屏，底色 / 渐变 / 光晕 / 装饰这一整套都不参与绘制 —— 不画，值留着
            tweakHint(bgBox, "现在背景是你自己的图片：底色 / 渐变 / 光晕 / 装饰都画不出来，已隐藏；在「背景」里选回任意预设档位就回来，参数一个不丢。")
            tweakHint(bgBox, "背景图片增强（松开滑杆即重建预览）")
            tweakSlider(bgBox, preview, "图片模糊", 0, 40, UiTweaks.getInt(this@MainActivity, UiTweaks.K_IMG_BLUR, 0), { if (it == 0) "关" else "$it px" },
                onValue = { v -> UiTweaks.putInt(this@MainActivity, UiTweaks.K_IMG_BLUR, v) }, onRelease = { applyTweaksRecreate() })
            tweakSlider(bgBox, preview, "图片亮度", 60, 140, UiTweaks.getInt(this@MainActivity, UiTweaks.K_IMG_BRIGHT, 100), { "$it%" },
                onValue = { v -> UiTweaks.putInt(this@MainActivity, UiTweaks.K_IMG_BRIGHT, v) }, onRelease = { applyTweaksRecreate() })
            tweakSlider(bgBox, preview, "图片压暗", 0, 70, UiTweaks.getInt(this@MainActivity, UiTweaks.K_IMG_DARKEN, 0), { "$it%" },
                onValue = { v -> UiTweaks.putInt(this@MainActivity, UiTweaks.K_IMG_DARKEN, v) }, onRelease = { applyTweaksRecreate() })
            tweakSlider(bgBox, preview, "图片饱和度", 0, 160, UiTweaks.getInt(this@MainActivity, UiTweaks.K_IMG_SAT, 100), { "$it%" },
                onValue = { v -> UiTweaks.putInt(this@MainActivity, UiTweaks.K_IMG_SAT, v) }, onRelease = { applyTweaksRecreate() })
            tweakSlider(bgBox, preview, "图片缩放", 100, 160, UiTweaks.getInt(this@MainActivity, UiTweaks.K_IMG_SCALE, 100), { "$it%" },
                onValue = { v -> UiTweaks.putInt(this@MainActivity, UiTweaks.K_IMG_SCALE, v) }, onRelease = { applyTweaksRecreate() })
        } else {
            if (isCustomBackgroundOn()) tweakHint(bgBox, "夜里不掺白天的背景图，图片增强那几项现在用不上，已隐藏；白天自动回来。")
            if (gradOn) {
                tweakHint(bgBox, "渐变背景开着，自定义底色让位（关掉渐变就回来，底色值还留着）。")
            } else {
                tweakSwitchDynamic(bgBox, preview, "自定义底色", (prefs.getString(UiTweaks.K_BG_CUSTOM, "") ?: "").isNotBlank()) { on ->
                    val ed = prefs.edit()
                    if (on) ed.putString(UiTweaks.K_BG_CUSTOM, "#F3F5F8") else ed.remove(UiTweaks.K_BG_CUSTOM)
                    ed.apply()
                    // 底色走 AppTheme.current 的 palette，必须重建一次才会真正换底（预览卡也才跟着变）
                    tweaksPage.post { applyTweaksRecreate() }
                }
                if ((prefs.getString(UiTweaks.K_BG_CUSTOM, "") ?: "").isNotBlank()) {
                    tweakColorRow(bgBox, "底色", UiTweaks.K_BG_CUSTOM, "#F3F5F8", recreate = true)
                }
            }
            tweakSwitch(bgBox, preview, "渐变背景", UiTweaks.K_BG_GRAD_ON, false)
            if (gradOn) {
                tweakColorRow(bgBox, "渐变起色", UiTweaks.K_BG_GRAD1, "#F3F5F8", recreate = true)
                tweakColorRow(bgBox, "渐变止色", UiTweaks.K_BG_GRAD2, "#E2EAF5", recreate = true)
                tweakSlider(bgBox, preview, "渐变角度", 0, 360, UiTweaks.getInt(this@MainActivity, UiTweaks.K_BG_GRAD_ANGLE, 135), { "$it°" }) { v ->
                    UiTweaks.putInt(this@MainActivity, UiTweaks.K_BG_GRAD_ANGLE, v)
                }
            }
            tweakSlider(bgBox, preview, "光晕强度（渗色）", 0, 160, UiTweaks.getInt(this@MainActivity, UiTweaks.K_BG_GLOW, UiTweaks.DEF_BG_GLOW), { if (it == 0) "关闭" else "$it%" },
                onValue = { v -> UiTweaks.putInt(this@MainActivity, UiTweaks.K_BG_GLOW, v) }, onRelease = { rebuildTweaksKeepScroll() })
            if (glowOn) {
                if (tweakApplies(UiTweaks.K_GLOW_COUNT)) {
                    tweakSlider(bgBox, preview, "光晕数量", 2, 6, UiTweaks.getInt(this@MainActivity, UiTweaks.K_GLOW_COUNT, 4), { "$it 团" }) { v ->
                        UiTweaks.putInt(this@MainActivity, UiTweaks.K_GLOW_COUNT, v)
                    }
                }
                if (tweakApplies(UiTweaks.K_GLOW_LAYOUT)) {
                    tweakSegmentWide(bgBox, preview, "光晕布局", listOf("默认", "四角", "顶部", "底部", "环绕"), UiTweaks.getInt(this@MainActivity, UiTweaks.K_GLOW_LAYOUT, 0)) { which ->
                        UiTweaks.putInt(this@MainActivity, UiTweaks.K_GLOW_LAYOUT, which)
                    }
                }
                tweakSlider(bgBox, preview, "光晕大小", 50, 150, UiTweaks.getInt(this@MainActivity, UiTweaks.K_GLOW_SIZE, 100), { "$it%" }) { v ->
                    UiTweaks.putInt(this@MainActivity, UiTweaks.K_GLOW_SIZE, v)
                }
                if (!UiTweaks.reduceMotion) {
                    tweakSlider(bgBox, preview, "流动速度", 0, 100, UiTweaks.getInt(this@MainActivity, UiTweaks.K_GLOW_SPEED, 0), { if (it == 0) "静止" else "$it%" }) { v ->
                        UiTweaks.putInt(this@MainActivity, UiTweaks.K_GLOW_SPEED, v)
                    }
                }
            }
            tweakSwitch(bgBox, preview, "背景装饰", UiTweaks.K_BG_DECOR, true)
            if (UiTweaks.bgDecor) {
                if (UiTweaks.decorStrength > 0f) {
                    tweakSegmentWide(bgBox, preview, "装饰纹理", listOf("噪点", "网格", "点阵", "布纹", "纸纹"), UiTweaks.getInt(this@MainActivity, UiTweaks.K_DECOR_TYPE, 0)) { which ->
                        UiTweaks.putInt(this@MainActivity, UiTweaks.K_DECOR_TYPE, which)
                    }
                }
                tweakSlider(bgBox, preview, "纹理强度", 0, 100, UiTweaks.getInt(this@MainActivity, UiTweaks.K_DECOR_STRENGTH, 100), { if (it == 0) "看不见" else "$it%" },
                    onValue = { v -> UiTweaks.putInt(this@MainActivity, UiTweaks.K_DECOR_STRENGTH, v) }, onRelease = { rebuildTweaksKeepScroll() })
            }
        }
        tweakSlider(bgBox, preview, "暗角", 0, 80, UiTweaks.getInt(this@MainActivity, UiTweaks.K_VIGNETTE, 0), { if (it == 0) "无" else "$it%" }) { v ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_VIGNETTE, v)
        }

        // ============ C · 卡片与胶囊 ============
        val cardBox = tweakGroupBox("卡片与胶囊")
        tweakSlider(cardBox, preview, "卡片圆角", 6, 32,
            UiTweaks.getInt(this@MainActivity, UiTweaks.K_CARD_RADIUS, UiTweaks.DEF_CARD_RADIUS.toInt()), { "$it dp" }) { v ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_CARD_RADIUS, v)
        }
        tweakSlider(cardBox, preview, "卡片阴影", 0, 180,
            UiTweaks.getInt(this@MainActivity, UiTweaks.K_CARD_SHADOW, UiTweaks.DEF_CARD_SHADOW), { if (it == 0) "无" else "$it%" }) { v ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_CARD_SHADOW, v)
        }
        tweakSlider(cardBox, preview, "卡片描边", 0, 30,
            UiTweaks.getInt(this@MainActivity, UiTweaks.K_CARD_STROKE, UiTweaks.DEF_CARD_STROKE),
            { if (it == 0) "无" else String.format(java.util.Locale.US, "%.1f px", it / 10f) },
            onValue = { v -> UiTweaks.putInt(this@MainActivity, UiTweaks.K_CARD_STROKE, v) },
            onRelease = { rebuildTweaksKeepScroll() })
        if (tweakApplies(UiTweaks.K_CARD_ALPHA)) {
            tweakSlider(cardBox, preview, "卡片透明度", 50, 100, UiTweaks.getInt(this@MainActivity, UiTweaks.K_CARD_ALPHA, 100), { "$it%" }) { v ->
                UiTweaks.putInt(this@MainActivity, UiTweaks.K_CARD_ALPHA, v)
            }
        }
        if (tweakApplies(UiTweaks.K_CARD_TINT)) {
            tweakSegmentWide(cardBox, preview, "卡片底色倾向", listOf("纯白", "跟背景", "沾主题"), UiTweaks.getInt(this@MainActivity, UiTweaks.K_CARD_TINT, 0)) { which ->
                UiTweaks.putInt(this@MainActivity, UiTweaks.K_CARD_TINT, which)
            }
        }
        // 内光强度是「卡面光泽」的子项，光泽关着时它乘 0，不画
        if (UiTweaks.cardGloss) {
            tweakSlider(cardBox, preview, "内光强度", 0, 150, UiTweaks.getInt(this@MainActivity, UiTweaks.K_CARD_GLOSS_PCT, 100), { if (it == 0) "无" else "$it%" }) { v ->
                UiTweaks.putInt(this@MainActivity, UiTweaks.K_CARD_GLOSS_PCT, v)
            }
        }
        // 描边为 0 时整条边都不画，色源自然也没得选
        if (tweakApplies(UiTweaks.K_STROKE_SRC) && UiTweaks.cardStrokePx > 0.01f) {
            tweakSegment(cardBox, preview, "描边颜色来源", listOf("中性", "主题色"), UiTweaks.getInt(this@MainActivity, UiTweaks.K_STROKE_SRC, 0).coerceIn(0, 1)) { which ->
                UiTweaks.putInt(this@MainActivity, UiTweaks.K_STROKE_SRC, which)
            }
        }
        tweakSlider(cardBox, preview, "轨道 / 淡底透明度", 20, 100, UiTweaks.getInt(this@MainActivity, UiTweaks.K_TRACK_ALPHA, 100), { "$it%" }) { v ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_TRACK_ALPHA, v)
        }
        tweakSlider(cardBox, preview, "胶囊模糊", 0, 100,
            UiTweaks.getInt(this@MainActivity, UiTweaks.K_CAPSULE_BLUR, UiTweaks.DEF_CAPSULE_BLUR), { if (it == 0) "通透" else "磨砂 $it%" }) { v ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_CAPSULE_BLUR, v)
        }
        tweakSlider(cardBox, preview, "胶囊圆角", 6, 34,
            UiTweaks.getInt(this@MainActivity, UiTweaks.K_CAPSULE_RADIUS, UiTweaks.DEF_CAPSULE_RADIUS.toInt()), { "$it dp" }) { v ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_CAPSULE_RADIUS, v)
        }
        tweakSlider(cardBox, preview, "胶囊透明度", 40, 100,
            UiTweaks.getInt(this@MainActivity, UiTweaks.K_CAPSULE_ALPHA, UiTweaks.DEF_CAPSULE_ALPHA), { "$it%" }) { v ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_CAPSULE_ALPHA, v)
        }
        if (isProStyle) tweakHint(cardBox, "Pro 棱镜玻璃材质固定：卡片透明度 / 底色倾向 / 描边色源已隐藏（切回 Clear 自动回来）；底部导航也走棱镜玻璃，「胶囊模糊 / 透明度」只作用于按钮和分段胶囊。")

        // ============ D · 排版与密度 ============
        val typeBox = tweakGroupBox("排版与密度")
        tweakSegmentWide(typeBox, preview, "全局字号", listOf("0.9×", "1.0×", "1.1×", "1.15×"),
            listOf(90, 100, 110, 115).indexOf(UiTweaks.getInt(this@MainActivity, UiTweaks.K_FONT_SCALE, 100)).coerceAtLeast(0)) { which ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_FONT_SCALE, listOf(90, 100, 110, 115)[which])
            // 字号通过 attachBaseContext 生效，必须重建 Activity；重建后停在微调页原滚动位置
            tweaksPage.post { applyTweaksRecreate() }
        }
        tweakSegment(typeBox, preview, "数字字重", listOf("细", "中", "粗"),
            when (UiTweaks.getInt(this@MainActivity, UiTweaks.K_DIGITS_WEIGHT, 300)) { 400 -> 1; 700 -> 2; else -> 0 }) { which ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_DIGITS_WEIGHT, listOf(300, 400, 700)[which])
        }
        tweakSwitch(typeBox, preview, "数字等宽", UiTweaks.K_DIGITS_MONO, false)
        tweakSegmentWide(typeBox, preview, "列表密度", listOf("紧凑", "标准", "舒适"), UiTweaks.getInt(this@MainActivity, UiTweaks.K_DENSITY, 1).coerceIn(0, 2)) { which ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_DENSITY, which)
        }
        tweakHint(typeBox, "字号选完立即重建生效并停在原位置；横向调整会在离开本页重建后对全 App 生效；数字字重/等宽对首页大数字与预览卡即时生效。")

        // ============ E · 形态 ============
        val formBox = tweakGroupBox("形态")
        // 「状态卡跟随胶囊」不再摆出来：统计页早已改用日期 + 状态胶囊，旧状态卡两种风格都不挂载，
        // 这个开关没有作用对象（tw_status_link 的值仍留在本机，不动）
        tweakSegmentWide(formBox, preview, "底部导航", listOf("完整文字", "仅选中项"), UiTweaks.getInt(this@MainActivity, UiTweaks.K_NAV_STYLE, 0).coerceIn(0, 1)) { which ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_NAV_STYLE, which)
        }
        tweakSlider(formBox, preview, "图标圆角", 0, 50, UiTweaks.getInt(this@MainActivity, UiTweaks.K_ICON_RADIUS, 0), { if (it == 0) "直角" else "$it%" }) { v ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_ICON_RADIUS, v)
        }
        tweakSlider(formBox, preview, "图标间距", 0, 12, UiTweaks.getInt(this@MainActivity, UiTweaks.K_ICON_GAP, 0), { "$it dp" }) { v ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_ICON_GAP, v)
        }
        tweakHint(formBox, "导航「仅选中项」未选中的只剩小圆点（看预览卡底栏）；图标圆角 / 间距作用于 App 内应用图标（退出本页后生效）。")

        // ============ 动效与触感 ============
        val motion = tweakGroupBox("动效与触感")
        tweakSegment(motion, preview, "卡面纹理", listOf("无", "光束"),
            UiTweaks.getInt(this@MainActivity, UiTweaks.K_CARD_LENS, 0).coerceIn(0, 1)) { which ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_CARD_LENS, which)
        }
        tweakSegment(motion, preview, "动效强度", listOf("跟随系统", "精简", "标准", "丰富"),
            UiTweaks.getInt(this@MainActivity, UiTweaks.K_MOTION_LEVEL, UiTweaks.DEF_MOTION_LEVEL).coerceIn(0, 3)) { which ->
            UiTweaks.putInt(this@MainActivity, UiTweaks.K_MOTION_LEVEL, which)
        }
        tweakSwitch(motion, preview, "卡面立体感", UiTweaks.K_CARD_3D, true)
        tweakSwitch(motion, preview, "卡面光泽", UiTweaks.K_CARD_GLOSS, true)
        tweakSwitch(motion, preview, "减少动画", UiTweaks.K_REDUCE_MOTION, false)
        if (UiTweaks.reduceMotion) {
            tweakHint(motion, "「减少动画」开着：动态背景 / 流动速度已隐藏（关掉就回来，值还留着）。")
        } else if (photoBgActive()) {
            tweakHint(motion, "背景是自己的图片时不做动态光晕，「动态背景」已隐藏；选回预设档位就回来。")
        } else {
            tweakSwitch(motion, preview, "动态背景", UiTweaks.K_BG_LIVE, false)
        }
        tweakDivider(motion)
        val vibRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpToPx(14f), 0, dpToPx(14f))
            setOnClickListener { showVibrateDialog() }
        }
        vibRow.addView(TextView(this).apply {
            text = "触感反馈"
            textSize = 13f
            setTextColor(palette.textPrimary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        vibRow.addView(TextView(this).apply {
            text = vibrateLabel()
            textSize = 12f
            setTextColor(palette.textSecondary)
            setPadding(0, 0, dpToPx(8f), 0)
        })
        vibRow.addView(TextView(this).apply {
            text = "›"
            textSize = 15f
            setTextColor(palette.textTertiary)
        })
        motion.addView(vibRow)

        // ============ F · 昼夜两套 ============
        val nightBox = tweakGroupBox("昼夜两套")
        tweakSwitch(nightBox, preview, "夜间单独微调", UiTweaks.K_NIGHT, false)
        tweakHint(
            nightBox,
            if (UiTweaks.nightOn) "当前是夜间主题：视觉类参数（卡片与胶囊 / 光晕与纹理 / 动效）改的是夜间套；主题色、自定义底色、排版、形态仍白天夜间共用。切回白天后编辑的是白天套。"
            else "打开后，夜间使用另一套视觉微调，没单独设过的项沿用白天。切到夜间主题后，在微调页改视觉类滑杆会写进夜间套；主题色、自定义底色、排版、形态仍共用。"
        )
        if (UiTweaks.getBool(this@MainActivity, UiTweaks.K_NIGHT, false)) {
            tweakButton(nightBox, "把白天这套微调复制为夜间套") {
                UiTweaks.saveNightCopy(this)
                rebuildTweaksKeepScroll()
                Toast.makeText(this, "已把白天套复制为夜间套", Toast.LENGTH_SHORT).show()
            }
        }

        tweakGroupHost = null
        tweaksPage.addView(TextView(this).apply {
            text = "外观微调只随本机配置保存，不影响打开记录；「触感反馈」即原来设置里的点击震动；配方存在本机（tw_recipes），导出配置时连同昼夜两套微调一起带走（桌面槽位与三家排序/星标不在导出范围内）。"
            textSize = 11f
            setLineSpacing(dpToPx(3f).toFloat(), 1f)
            setTextColor(palette.textSecondary)
            setPadding(dpToPx(4f), dpToPx(12f), dpToPx(4f), 0)
        })
    }

    private fun buildSettingsPage() {
        settingsPage.removeAllViews()
        settingsGroupBox = null
        settingsPage.addView(TextView(this).apply {
            text = "设置"
            textSize = 18f
            setTextColor(palette.textPrimary)
            setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL), android.graphics.Typeface.NORMAL)
            setPadding(0, 8, 0, 4)
        })

        settingsGroup("外观")
        // 风格独立于背景 / 主题色：Clear 与 Pro 是两套完整皮肤，随时一键互换
        val styleBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpToPx(12f), 0, dpToPx(8f))
        }
        styleBlock.addView(TextView(this).apply {
            text = "风格"
            textSize = 13f
            setTextColor(palette.textPrimary)
        })
        styleBlock.addView(segmentControl(
            listOf("天光 Clear", "空间光学 Pro"),
            AppTheme.readStyle(this)
        ) { which, _ ->
            if (which != AppTheme.readStyle(this@MainActivity)) {
                afterJelly {
                    AppTheme.saveStyle(this@MainActivity, which)
                    fadeRecreate()
                }
            }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dpToPx(9f) })
        settingsGroupBox?.addView(styleBlock, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        // 永远显示白天档（对话框编辑的也是白天档）；夜里跟随状态下实际观感是温和/激进，不受这里影响
        val dayShown = if (AppTheme.readAppearance(this) == AppTheme.APPEARANCE_DIM)
            AppTheme.APPEARANCE_DARK else AppTheme.readAppearance(this)
        // Pro 拥有自己的四极散景光场；背景选择只属于 Clear
        if (!palette.isPro) {
            settingsRow("背景", backgroundSummary()) { showAppearanceDialog() }
        }
        settingsRow("主题色", if (UiTweaks.customAccent.isNotBlank()) "自定义 ${UiTweaks.customAccent.uppercase()}" else AppTheme.accentLabels[palette.accentId]) { showAccentDialog() }
        settingsRow("外观微调", if (UiTweaks.isDefault(this)) "配方 · 颜色 · 背景 · 卡片 · 排版" else "已自定义 · 可恢复默认") {
            showPage(tweaksPage)
        }
        settingsRow("应用图标", AppIcon.labels[AppIcon.current(this)]) { showIconDialog() }
        settingsRow("图标收藏夹", "${AppIcons.favorites(this).size} 张 · 可导入相册图") { showFavoritesDialog(null) }
        // 跟随系统夜间：直接给开关，不再点进菜单（和上面几行共用一大块卡片）
        settingsGroupBox?.addView(View(this).apply { setBackgroundColor(palette.divider) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1))
        val followRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            // 右侧留一点呼吸位：JellySegments 贴到父容器右边界会被裁成直角
            setPadding(0, dpToPx(14f), dpToPx(7f), dpToPx(14f))
            clipChildren = false
        }
        followRow.addView(TextView(this).apply {
            text = "明暗模式"
            textSize = 13f
            setTextColor(palette.textPrimary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        // 明暗模式三选一：白天 / 黑夜 / 跟随系统。一个值决定明暗，不再有开关叠加。
        followRow.addView(segmentControl(
            listOf("白天", "黑夜", "跟随系统"),
            AppTheme.readMode(this)
        ) { which, seg ->
            if (which == AppTheme.readMode(this@MainActivity)) return@segmentControl
            afterJelly {
                AppTheme.saveMode(this, which)
                fadeRecreate()
            }
        }, LinearLayout.LayoutParams(dpToPx(190f), LinearLayout.LayoutParams.WRAP_CONTENT))
        settingsGroupBox?.addView(followRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        settingsGroup("运行")
        settingsRow("掉线自检", watchdogLabel()) { showWatchdogDialog() }
        settingsRow("自动清理低频应用", autoPruneLabel()) { showAutoPruneDialog() }
        settingsRow("自动清理记录", AutoPrune.logEntryCount(this).let { if (it == 0) "暂无" else "$it 条" }) { showAutoPruneLogDialog() }
        // 点击震动已归口到「外观微调 → 动效与触感 → 触感反馈」，不在这里重复摆一份

        settingsGroup("启动页")
        settingsRow("打开时进入", when (startPage) {
            1 -> "通知"
            2 -> "桌面 · 横版"
            3 -> "桌面 · 竖版"
            else -> "统计"
        }) { showStartPageDialog() }

        settingsGroup("数据")
        settingsRow("打开记录", recordLimitLabel()) { showOpenRecordsDialog() }
        settingsRow("生成使用海报", "周报 / 月报，可保存分享") { showReportDialog() }
        settingsRow("导出使用记录", usageSummary()) { showExportUsageDialog() }
        settingsRow("导入使用记录", "合并或覆盖") { startImportUsage() }
        settingsRow("导出配置", "文件 + 剪贴板") { exportConfig() }
        settingsRow("导入配置", "选文件或粘贴") { showImportDialog() }

        settingsGroup("其他")
        settingsRow("错误日志", "${CrashLog.files(this).size} 条") { showCrashLogDialog() }
        settingsRow("使用说明", "怎么用 / 自启 / 锁任务") { showPage(guidePage) }
        settingsRow("桌面插件", "横版 / 竖版，自由拉伸") { showWidgetTip() }
        settingsRow("关于", "v${appVersion()} · 更新记录") { showPage(aboutPage) }
    }

    private fun showReportDialog() {
        showChoiceDialog(
            "生成使用海报", arrayOf("最近 7 天（周报）", "最近 30 天（月报）"), 0,
            hint = "生成一张可以直接分享的图，含总量、占比和排名。"
        ) { which ->
            val days = if (which == 0) 7 else 30
            val bmp = try {
                buildReportBitmap(days)
            } catch (e: Exception) {
                Toast.makeText(this, "生成失败：" + e.message, Toast.LENGTH_LONG).show()
                return@showChoiceDialog
            }
            val iv = ImageView(this).apply {
                setImageBitmap(bmp)
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dpToPx(12f), dpToPx(8f), dpToPx(12f), dpToPx(8f))
            }
            newDialog()
                .setTitle(if (days == 7) "本周使用海报" else "本月使用海报")
                .setView(iv)
                .setPositiveButton("保存到相册") { _, _ -> saveReport(bmp, days) }
                .setNeutralButton("直接分享") { _, _ -> shareReport(bmp, days) }
                .setNegativeButton("关闭", null)
                .show()
        }
    }

    /** 纯本地画一张海报：底色跟随主题，不联网、不上传 */
    private fun buildReportBitmap(days: Int): android.graphics.Bitmap {
        val w = 720
        val h = 1000
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        c.drawColor(palette.bg)

        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val pm = packageManager
        val since = System.currentTimeMillis() - days * 86_400_000L
        val counts = NotifyCore.countsByPackageSince(this, since).toMap()
        val total = counts.values.sum()
        val top = counts.entries.sortedByDescending { it.value }.take(5)

        paint.color = palette.textPrimary
        paint.textSize = 46f
        paint.typeface = android.graphics.Typeface.create(
            android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD
        )
        c.drawText(if (days == 7) "这周我打开了" else "这月我打开了", 52f, 120f, paint)

        paint.color = palette.accent
        paint.textSize = 128f
        val numText = total.toString()
        c.drawText(numText, 52f, 268f, paint)
        val numWidth = paint.measureText(numText)

        paint.color = palette.textPrimary
        paint.textSize = 40f
        c.drawText(" 次", 52f + numWidth, 268f, paint)

        paint.textSize = 26f
        paint.typeface = android.graphics.Typeface.DEFAULT
        paint.color = palette.textSecondary
        val fmt = java.text.SimpleDateFormat("M月d日", java.util.Locale.getDefault())
        val from = fmt.format(java.util.Date(since))
        val to = fmt.format(java.util.Date())
        c.drawText("$from - $to · 共 ${counts.size} 个应用", 52f, 320f, paint)

        var y = 400f
        paint.color = palette.textPrimary
        paint.textSize = 30f
        paint.typeface = android.graphics.Typeface.create(
            android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD
        )
        c.drawText("打开最多的几个", 52f, y, paint)
        y += 46f

        val maxCount = top.firstOrNull()?.value?.coerceAtLeast(1) ?: 1
        paint.typeface = android.graphics.Typeface.DEFAULT
        for ((pkg, n) in top) {
            val label = try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (e: Exception) {
                pkg
            }
            paint.textSize = 26f
            paint.color = palette.textPrimary
            c.drawText(label, 52f, y, paint)
            paint.textAlign = android.graphics.Paint.Align.RIGHT
            paint.color = palette.accent
            c.drawText(n.toString(), w - 52f, y, paint)
            paint.textAlign = android.graphics.Paint.Align.LEFT

            val barY = y + 14f
            paint.color = palette.track
            c.drawRoundRect(52f, barY, w - 52f, barY + 10f, 5f, 5f, paint)
            paint.color = palette.accent
            val barW = 52f + (w - 104f) * (n.toFloat() / maxCount)
            c.drawRoundRect(52f, barY, barW, barY + 10f, 5f, 5f, paint)
            y += 64f
        }

        paint.textSize = 22f
        paint.color = palette.textTertiary
        paint.textAlign = android.graphics.Paint.Align.CENTER
        c.drawText("快捷通知 · 数据只存在这台手机里", w / 2f, h - 56f, paint)
        paint.textAlign = android.graphics.Paint.Align.LEFT

        return bmp
    }

    /** 存进系统相册（Pictures/快捷通知），不需要存储权限 */
    private fun saveReport(bmp: android.graphics.Bitmap, days: Int): android.net.Uri? {
        val kind = if (days == 7) "周报" else "月报"
        val name = "快捷通知-$kind-${System.currentTimeMillis()}.png"
        return try {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
                put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= 29) {
                    put(
                        android.provider.MediaStore.Images.Media.RELATIVE_PATH,
                        "Pictures/快捷通知"
                    )
                }
            }
            val uri = contentResolver.insert(
                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
            ) ?: return null
            contentResolver.openOutputStream(uri)?.use {
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
            Toast.makeText(this, "已存到相册：Pictures/快捷通知", Toast.LENGTH_LONG).show()
            uri
        } catch (e: Exception) {
            Toast.makeText(this, "保存失败：" + e.message, Toast.LENGTH_LONG).show()
            null
        }
    }

    private fun shareReport(bmp: android.graphics.Bitmap, days: Int) {
        val uri = saveReport(bmp, days) ?: return
        try {
            startActivity(
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            )
        } catch (e: Exception) {
            Toast.makeText(this, "没有可分享的应用，图片已保存到相册", Toast.LENGTH_LONG).show()
        }
    }

    private fun showStartPageDialog() {
        showChoiceDialog(
            "打开时进入",
            arrayOf("统计（数据面板）", "通知（应用列表）", "桌面 · 横版", "桌面 · 竖版"),
            startPage,
            hint = "每次点开 App 先落在哪一页。「桌面 · 横版」和「桌面 · 竖版」会顺手把桌面切到对应那套布局。"
        ) { which ->
            startPage = which
            getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE).edit()
                .putInt("start_page", which).apply()
            recreateKeepingPage()
        }
    }

    private fun showWidgetTip() {
        newDialog()
            .setTitle("添加桌面插件")
            .setMessage(
                "长按桌面空白处 → 小组件 / 插件 → 找到「快捷通知」→ 选横版或竖版拖到桌面。\n\n" +
                    "拖插件边缘自由拉伸：宽定每行个数、高定行数（横版最多 10 行 × 10 列，竖版最多 3 列 × 10 行），" +
                    "拉成一排或一列都行；装不下的先藏起来，拉回去自动出现。\n\n" +
                    "插件内容与通知栏同源：改了列表、换了应用，插件会自动跟着变。"
            )
            .setPositiveButton("知道了", null)
            .show()
    }

    private fun usageSummary(): String {
        val total = NotifyCore.countSince(this, 0L)
        val apps = NotifyCore.countsByPackageSince(this, 0L).size
        return "$total 次 · $apps 个应用"
    }

    private fun appVersion(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }

    private fun settingsGroup(title: String) {
        settingsPage.addView(TextView(this).apply {
            text = title
            textSize = 11f
            setTextColor(palette.textSecondary)
            setPadding(dpToPx(4f), dpToPx(16f), 0, dpToPx(6f))
        })
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = if (isProStyle) glassCard(24f) else roundedBg(palette.card, 16f)
            setPadding(dpToPx(14f), dpToPx(2f), dpToPx(14f), dpToPx(2f))
        }
        applyCardShadow(box, if (isProStyle) 7f else 3f, palette.accent)
        settingsPage.addView(
            box,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        settingsGroupBox = box
    }

    private fun settingsRow(title: String, value: String, onClick: () -> Unit): View? {
        val box = settingsGroupBox ?: return null
        if (box.childCount > 0) {
            box.addView(View(this).apply { setBackgroundColor(palette.divider) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1))
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpToPx(14f * UiTweaks.densityScale()), 0, dpToPx(14f * UiTweaks.densityScale()))
            setOnClickListener { onClick() }
        }
        row.addView(TextView(this).apply {
            text = title
            textSize = 13f
            setTextColor(palette.textPrimary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (value.isNotEmpty()) {
            row.addView(TextView(this).apply {
                text = value
                textSize = 12f
                setTextColor(palette.textSecondary)
                setPadding(0, 0, dpToPx(8f), 0)
            })
        }
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 15f
            setTextColor(palette.textTertiary)
        })
        box.addView(row)
        return row
    }



    /** 应用页里的配置行：和设置页同一套观感，但挂在应用页下 */
    /** 就地更新选项行右侧的值（不重建整页，避免闪一下） */
    private fun setOptionValue(row: View?, value: String) {
        ((row as? ViewGroup)?.getChildAt(1) as? TextView)?.text = value
    }

    private fun appsOption(title: String, value: String, onClick: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(14f), dpToPx(12f), dpToPx(14f), dpToPx(12f))
            background = roundedBg(palette.card, 12f)
            setOnClickListener { onClick() }
        }
        row.addView(TextView(this).apply {
            text = title
            textSize = 13f
            setTextColor(palette.textPrimary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = value
            textSize = 12f
            setTextColor(palette.textSecondary)
        })
        return row
    }

    /** 排序方式分段行：通知页与桌面页共用（两档选项少，直接分段切不弹二级弹窗） */
    private fun buildSortModeRow(title: String, mode: Int, onMode: (Int) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(14f), dpToPx(8f), dpToPx(14f), dpToPx(8f))
            background = roundedBg(palette.card, 12f)
        }
        row.addView(TextView(this).apply {
            text = title
            textSize = 13f
            setTextColor(palette.textPrimary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(segmentControl(listOf("自己排", "按频率排"), if (mode == NotifyCore.SORT_FREQ_ALL) 1 else 0) { which ->
            afterJelly { onMode(if (which == 1) NotifyCore.SORT_FREQ_ALL else NotifyCore.SORT_MANUAL) }
        })
        return row
    }

    /** 「常用 APP 靠左/靠右」分段行：通知页与桌面页共用同一套外观 */
    private fun buildFreqSideRow(rightNow: Boolean, onChange: (Boolean) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(14f), dpToPx(8f), dpToPx(14f), dpToPx(8f))
            background = roundedBg(palette.card, 12f)
        }
        row.addView(TextView(this).apply {
            text = "常用 APP"
            textSize = 13f
            setTextColor(palette.textPrimary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(segmentControl(listOf("靠左", "靠右"), if (rightNow) 1 else 0) { which ->
            afterJelly { onChange(which == 1) }
        })
        return row
    }

    private fun iconDrawableFor(pkg: String): android.graphics.drawable.Drawable? =
        if (QuickActions.isAction(pkg)) QuickActions.drawable(this, pkg)
        else runCatching { IconCache.getWithOverride(this, AppCloner.realPkg(pkg)) }.getOrNull()

    /** 两页共用的已选行：序号 + 图标 + 名称(星标) + 次数胶囊 + 图标/删除，点击菜单、长按置顶 */
    private fun queueItemRow(
        rowNumber: Int, pkg: String, pinned: Boolean,
        onClick: () -> Unit, onLongPress: () -> Unit,
        onIcon: () -> Unit, onRemove: () -> Unit, onCountChanged: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(10f), dpToPx(8f), dpToPx(8f), dpToPx(8f))
            background = roundedBg(palette.card, 12f)
        }
        row.addView(TextView(this).apply {
            text = "$rowNumber"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(palette.textTertiary)
            minWidth = dpToPx(18f)
        })
        row.addView(ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dpToPx(36f), dpToPx(36f))
            setImageDrawable(iconDrawableFor(pkg))
        })
        val label = appLabelOf(pkg)
        row.addView(TextView(this).apply {
            text = if (pinned) "★ $label" else label
            textSize = 13f
            maxLines = 1
            setTextColor(if (pinned) palette.accent else palette.textPrimary)
            setPadding(dpToPx(10f), 0, dpToPx(4f), 0)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(countChip(pkg) { onCountChanged() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dpToPx(6f) }
        })
        row.addView(smallTextButton("图标") { onIcon() })
        row.addView(smallTextButton("删除", palette.dangerText) { onRemove() })
        attachSlowLongPress(row, onClick = onClick, onLongPress = onLongPress)
        return row
    }

    /** 两页共用的整行菜单：换应用 / 换图标 / 移除 */
    private fun showItemActionsDialog(
        title: String, removeLabel: String,
        onReplace: () -> Unit, onIcon: () -> Unit, onRemove: () -> Unit
    ) {
        newDialog()
            .setTitle(title)
            .setItems(arrayOf("换成别的应用", "换图标", removeLabel)) { _, which ->
                when (which) {
                    0 -> onReplace()
                    1 -> onIcon()
                    else -> onRemove()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** 单格「换成别的应用」：只替换目标那一格，不再跳全量多选 */
    private fun showReplaceAppDialog(forWidget: Boolean, onPick: (String) -> Unit) {
        val items = visibleApps(forWidget)
            .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
            .distinctBy { it.second }
            .sortedBy { it.first.lowercase() }
        newDialog()
            .setTitle("换成哪个应用？")
            .setItems(items.map { it.first }.toTypedArray()) { _, which -> onPick(items[which].second) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun removeNotifyApp(pkg: String) {
        selectedApps.remove(pkg)
        val pinned = NotifyCore.getPinnedApps(this).toMutableSet()
        if (pinned.remove(pkg)) {
            getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE).edit()
                .putString("pinned_apps", pinned.joinToString(",")).apply()
        }
        saveData()
        refreshUI()
        NotifyCore.refreshNow(this@MainActivity)
    }

    private fun replaceNotifyApp(oldPkg: String, newPkg: String) {
        if (oldPkg == newPkg) return
        if (newPkg in selectedApps) {
            Toast.makeText(this, "它已经在通知栏队列里了", Toast.LENGTH_SHORT).show()
            return
        }
        val idx = selectedApps.indexOf(oldPkg)
        if (idx < 0) return
        selectedApps[idx] = newPkg
        val pinned = NotifyCore.getPinnedApps(this).toMutableSet()
        if (pinned.remove(oldPkg)) {
            getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE).edit()
                .putString("pinned_apps", pinned.joinToString(",")).apply()
        }
        saveData()
        refreshUI()
        NotifyCore.refreshNow(this@MainActivity)
    }

    /**
     * 桌面槽位统一写入口：先把当前屏幕看到的槽位（含通知栏兜底派生部分）固化为这套的独立槽位，
     * 再做本次修改，置「已独立配置」标记后落盘。这样删一格就是真空位、按频率排时删的也不会错位，
     * 同时保留池子里超出当前显示容量的已存槽位。
     */
    /**
     * 当前这套（横或竖）槽位统一写入口：先把当前显示内容（含未自定义时的通知栏兜底）固化进这套槽位，
     * 再做本次修改，置这套的「已独立配置」标记并落盘。绝不碰另一套，也不碰通知栏。
     */
    private fun editDesktopSlots(mutate: (Array<String?>) -> Unit) {
        val wideNow = deskSet == 0
        // 跟随时每次刷新都会按通知栏重填槽位，手动摆放留不住 —— 直说，别静默回滚
        if (if (wideNow) followWide else followTall) {
            Toast.makeText(this, "这一套正在跟随通知栏，先关掉「跟随通知栏」再自己摆", Toast.LENGTH_SHORT).show()
            return
        }
        val cap = widgetDisplayCapacity()
        loadWidgetSlots()
        val shown = NotifyCore.rawDesktopSlots(this, wideNow, cap)
        for (i in shown.indices) widgetSlots[i] = shown[i]
        mutate(widgetSlots)
        flushWidgetSlots()
        saveData()
    }

    private fun clearDesktopSlot(slotIndex: Int) {
        editDesktopSlots { it[slotIndex] = null }
        buildDesktopPage()
    }

    private fun replaceDesktopSlot(slotIndex: Int, newPkg: String) {
        val cap = widgetDisplayCapacity()
        loadWidgetSlots()
        val shown = NotifyCore.rawDesktopSlots(this, deskSet == 0, cap)
        val duplicate = (0 until cap).any { it != slotIndex && shown.getOrNull(it) == newPkg }
        if (duplicate) {
            Toast.makeText(this, "它已经在桌面槽位里了", Toast.LENGTH_SHORT).show()
            return
        }
        editDesktopSlots { arr -> arr[slotIndex] = newPkg }
        buildDesktopPage()
    }

    /** 两个图标先飞到对方位置再落数据（通知页/桌面预览点选交换共用） */
    private fun animateSwapViews(va: View, vb: View, onEnd: () -> Unit) {
        val locA = IntArray(2)
        val locB = IntArray(2)
        va.getLocationOnScreen(locA)
        vb.getLocationOnScreen(locB)
        val dx = (locB[0] - locA[0]).toFloat()
        val dy = (locB[1] - locA[1]).toFloat()
        va.animate().translationX(dx).translationY(dy).setDuration(180).start()
        vb.animate().translationX(-dx).translationY(-dy).setDuration(180)
            .withEndAction {
                va.translationX = 0f
                va.translationY = 0f
                vb.translationX = 0f
                vb.translationY = 0f
                onEnd()
            }
            .start()
    }

    private fun vibrateLabel(): String = when (NotifyCore.getVibrateMode(this)) {
        NotifyCore.VIBRATE_OFF -> "关闭"
        NotifyCore.VIBRATE_STRONG -> "强"
        else -> "弱"
    }

    private fun watchdogLabel(): String {
        val m = NotifyCore.getWatchdogIntervalMin(this)
        return if (m == NotifyCore.WATCHDOG_OFF) "关闭自愈" else "$m 分钟"
    }

    private fun recordLimitLabel(): String = when (val l = NotifyCore.getRecordLimit(this)) {
        NotifyCore.RECORD_OFF -> "关闭"
        NotifyCore.RECORD_UNLIMITED -> "无限制"
        else -> "$l 条"
    }

    /**
     * 单选弹窗。hint 不为空时，在选项上方加一条浅灰说明 ——
     * 这样每个设置项自己就能解释清楚，不用另开一个"使用说明"页面。
     */
    private fun showChoiceDialog(
        title: String,
        options: Array<String>,
        current: Int,
        hint: String? = null,
        onPick: (Int) -> Unit
    ) {
        val builder = newDialog()
        if (hint.isNullOrBlank()) {
            builder.setTitle(title)
        } else {
            // 说明挂在自定义标题区：这样不会和 setSingleChoiceItems 抢位置
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dpToPx(20f), dpToPx(16f), dpToPx(20f), dpToPx(2f))
            }
            head.addView(TextView(this).apply {
                text = title
                textSize = 17f
                setTextColor(palette.textPrimary)
            })
            head.addView(TextView(this).apply {
                text = hint
                textSize = 11.5f
                setTextColor(palette.textSecondary)
                setPadding(0, dpToPx(6f), 0, 0)
                setLineSpacing(dpToPx(3f).toFloat(), 1f)
            })
            builder.setCustomTitle(head)
        }
        builder.setSingleChoiceItems(options, current) { dialog, which ->
            dialog.dismiss()
            onPick(which)
        }
        builder.setNegativeButton("取消", null)
        builder.show()
    }





    private fun showVibrateDialog() {
        showChoiceDialog("点击震动", arrayOf("关闭", "弱（推荐）", "强"), NotifyCore.getVibrateMode(this)) { which ->
            getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE).edit()
                .putInt("vibrate_mode", which).apply()
            recreateKeepingPage()
        }
    }

    private fun showWatchdogDialog() {
        val values = intArrayOf(1, 3, 5, 10, 30, NotifyCore.WATCHDOG_OFF)
        val labels = arrayOf("1 分钟（默认）", "3 分钟", "5 分钟", "10 分钟", "30 分钟", "关闭自愈（只保留开机自启）")
        val cur = values.indexOf(NotifyCore.getWatchdogIntervalMin(this)).coerceAtLeast(0)
        showChoiceDialog(
            "掉线自检间隔", labels, cur,
            hint = "后台逻辑：常驻通知由前台服务维护，看门狗用系统闹钟按这个间隔自检，通知掉了就自动拉起（进程被杀也能唤醒，开机自启另算）。你在应用里点过「停止」它就不会自作主张拉起。深度休眠下系统限制最小唤醒约 9 分钟，设 1 分钟在休眠时会被合并。"
        ) { which ->
            NotifyCore.setWatchdogIntervalMin(this, values[which])
            Toast.makeText(
                this,
                if (values[which] == NotifyCore.WATCHDOG_OFF) "自愈已关闭（重启后仍会自启）"
                else "自检间隔：${values[which]} 分钟",
                Toast.LENGTH_SHORT
            ).show()
            buildSettingsPage()
        }
    }

    private fun autoPruneLabel(): String {
        val t = AutoPrune.getThreshold(this)
        return if (t == 0) "关闭" else "7 天少于 $t 次就清"
    }

    /** 自动清理低频应用：最近 7 天打开少于 1 / 3 / 5 / 7 / 14 次就清（关闭=0） */
    private fun showAutoPruneDialog() {
        val cur = AutoPrune.THRESHOLDS.indexOf(AutoPrune.getThreshold(this)).coerceAtLeast(0)
        showChoiceDialog(
            "自动清理低频应用", AutoPrune.THRESHOLD_LABELS, cur,
            hint = "按最近 7 天「经本 App（通知栏 / 桌面插件）打开」的次数判断，从系统桌面直接打开的不计入。低于所选阈值就从已选队列和桌面槽位移除，不会卸载 App。三家星标的、刚加入不满 7 天的、系统动作都不动；只摆在桌面上、没有加入时间的应用，第一次看到先记下时间，满 7 天再评判。每天最多自动检查一次，清理结果记在「自动清理记录」。"
        ) { which ->
            val min7 = AutoPrune.THRESHOLDS[which]
            AutoPrune.setThreshold(this, min7)
            if (min7 == 0) {
                Toast.makeText(this, "已关闭自动清理", Toast.LENGTH_SHORT).show()
            } else {
                val removed = AutoPrune.runNow(this)
                if (removed.isNotEmpty()) syncAfterAutoPrune()
                Toast.makeText(
                    this,
                    if (removed.isEmpty()) "已开启（7 天少于 $min7 次）· 目前没有需要清理的应用"
                    else "已清理 ${removed.size} 个低频应用 · 见「自动清理记录」",
                    Toast.LENGTH_SHORT
                ).show()
            }
            buildSettingsPage()
        }
    }

    /** AutoPrune 删完后：把内存里的已选/槽位重新读一遍，刷新界面 + 通知栏 + 插件 */
    private fun syncAfterAutoPrune() {
        val prefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        fun splitPref(key: String) = (prefs.getString(key, "") ?: "").split(",").filter { it.isNotEmpty() }
        selectedApps.clear(); selectedApps.addAll(splitPref("selected_apps"))
        hiddenApps.clear(); hiddenApps.addAll(splitPref("hidden_apps"))
        loadWidgetSlots()
        refreshUI()
        NotifyCore.scheduleRefresh(this)
        WidgetUpdater.refreshAll(this)
    }

    private fun showAutoPruneLogDialog() {
        val text = AutoPrune.logText(this)
        if (text.isBlank()) {
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("自动清理记录")
                .setMessage("还没有清理记录。\n\n在「自动清理低频应用」里开启后，每次移除了什么都会记在这里（只存本机）。")
                .setPositiveButton("好", null)
                .show()
            return
        }
        val box = ScrollView(this).apply {
            addView(TextView(this@MainActivity).apply {
                this.text = text
                textSize = 11.5f
                setTextIsSelectable(true)
                setTextColor(palette.textSecondary)
                setPadding(dpToPx(16f), dpToPx(10f), dpToPx(16f), dpToPx(10f))
            })
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("自动清理记录（${AutoPrune.logEntryCount(this)} 批）")
            .setView(box)
            .setNegativeButton("清空") { _, _ ->
                AutoPrune.clearLog(this)
                buildSettingsPage()
                Toast.makeText(this, "已清空清理记录", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("关闭", null)
            .show()
    }

    /**
     * 背景档位与强调色各自独立。这里永远编辑白天档（想白天用夜间也随便选）；
     * 「跟随系统夜间」开着时夜里锁定温和/激进，这里选的白天生效、夜里不生效。
     */
    private fun showAppearanceDialog() {
        val order = AppTheme.appearanceOrder
        val active = AppTheme.readAppearance(this)
        // DIM（温和灰）不在列表里，当前是它时把「夜间」高亮
        val activeShown = if (active == AppTheme.APPEARANCE_DIM) AppTheme.APPEARANCE_DARK else active
        val options = (order.map { AppTheme.appearanceLabels[it] } + "自定义图片…").toTypedArray()
        val current = order.indexOf(activeShown).coerceAtLeast(0)
        showChoiceDialog(
            "背景", options, current,
            hint = "自定义图片…：用自己的图当背景；选回任意档位即恢复纯色。"
        ) { which ->
            if (which == order.size) {
                runCatching {
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "image/*"
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }, REQ_BG_IMAGE)
                }.onFailure { Toast.makeText(this, "没有可用的文件管理器", Toast.LENGTH_SHORT).show() }
                return@showChoiceDialog
            }
            val id = order[which]
            val hadCustomBg = isCustomBackgroundOn()
            // 判断"画面会不会真的变"只能靠内存值比：
            // AppTheme.save 用的是 apply()，异步写盘，紧接着回读拿到的还是旧值，
            // 拿回读结果比较的话两边永远相等，动画永远不播。
            val visibleChange = id != active
            clearCustomBackground()
            val pri = UiTweaks.prefs(this)
            val hadTweakBg = (pri.getString(UiTweaks.K_BG_CUSTOM, "") ?: "").isNotBlank() || pri.getBoolean(UiTweaks.K_BG_GRAD_ON, false)
            if (hadTweakBg) pri.edit().remove(UiTweaks.K_BG_CUSTOM).putBoolean(UiTweaks.K_BG_GRAD_ON, false).apply()
            if (id != active) {
                AppTheme.save(this, id, palette.accentId)
            }
            if (visibleChange || hadCustomBg || hadTweakBg) {
                UiTweaks.reload(this)
                fadeRecreate()
            }
        }
    }

    private fun showAccentDialog() {
        val labels = AppTheme.accentLabels + "自定义取色…"
        val cur = if (UiTweaks.customAccent.isNotBlank()) AppTheme.accentLabels.size else palette.accentId
        showChoiceDialog("主题色", labels, cur,
            hint = "20 套预设；最后一项「自定义取色」可以自己调色相 / 饱和度 / 明度。") { which ->
            if (which == AppTheme.accentLabels.size) {
                val start = if (UiTweaks.customAccent.isNotBlank()) UiTweaks.customAccent else "#007AFF"
                showColorPicker("自定义主题色", start) { hex ->
                    UiTweaks.prefs(this).edit().putString(UiTweaks.K_ACCENT_CUSTOM, hex).apply()
                    UiTweaks.reload(this)
                    fadeRecreate()
                }
                return@showChoiceDialog
            }
            val hadCustom = UiTweaks.customAccent.isNotBlank()
            if (hadCustom) UiTweaks.prefs(this).edit().remove(UiTweaks.K_ACCENT_CUSTOM).apply()
            if (which != palette.accentId || hadCustom) {
                // 只写强调色：别顺带把当前夜间档写进白天档
                AppTheme.saveAccent(this, which)
                UiTweaks.reload(this)
                fadeRecreate()
            }
        }
    }

    // ---------- 使用记录导出 / 导入（系统文件选择器，零权限零 root） ----------

    private var pendingExportText: String? = null

    private fun showExportUsageDialog() {
        val labels = arrayOf("最近 7 天", "最近 30 天（推荐）", "全部记录")
        val days = intArrayOf(7, 30, 0)
        showChoiceDialog("导出使用记录", labels, 1) { which ->
            pendingExportText = NotifyCore.exportUsageText(this, days[which])
            val name = "快捷通知-使用记录-${NotifyCore.dayKey(System.currentTimeMillis())}.txt"
            try {
                startActivityForResult(
                    Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TITLE, name)
                    },
                    REQ_EXPORT_USAGE
                )
            } catch (e: Exception) {
                pendingExportText = null
                Toast.makeText(this, "没找到可用的文件管理器", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun startImportUsage() {
        try {
            startActivityForResult(
                Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "text/plain"
                },
                REQ_IMPORT_USAGE
            )
        } catch (e: Exception) {
            Toast.makeText(this, "没找到可用的文件管理器", Toast.LENGTH_LONG).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return

        when (requestCode) {
            REQ_BG_IMAGE -> {
                if (saveCustomBackground(uri)) {
                    Toast.makeText(this, "背景已换成你选的图", Toast.LENGTH_SHORT).show()
                    fadeRecreate()
                } else {
                    Toast.makeText(this, "这张图读不出来，换一张试试", Toast.LENGTH_SHORT).show()
                }
            }
            REQ_PICK_ICON -> {
                val pkg = pendingIconPkg
                pendingIconPkg = null
                if (pkg == null) return
                val ok = AppIcons.saveFromFile(this, pkg, uri)
                if (ok) {
                    NotifyCore.invalidateIconCache()
                    IconCache.clear()
                    WidgetUpdater.invalidateIconCache()
                    NotifyCore.refreshNow(this)
                    WidgetUpdater.refreshAll(this)
                    buildDesktopPage()
                    refreshPreviews()
                    Toast.makeText(this, "图标已换成你选的图", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "这张图读不出来，换一张试试", Toast.LENGTH_SHORT).show()
                }
            }
            REQ_FAV_IMPORT -> {
                val target = pendingFavTarget
                pendingFavTarget = null
                val file = AppIcons.importToFavorites(this, uri)
                if (file == null) {
                    Toast.makeText(this, "这张图读不出来", Toast.LENGTH_SHORT).show()
                } else {
                    if (target != null) {
                        AppIcons.applyFile(this, target, file)
                        NotifyCore.invalidateIconCache()
                        IconCache.clear()
                        WidgetUpdater.invalidateIconCache()
                        NotifyCore.refreshNow(this)
                        WidgetUpdater.refreshAll(this)
                        buildDesktopPage()
                        refreshPreviews()
                        Toast.makeText(this, "已导入并套上", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "已存进收藏夹", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            REQ_EXPORT_USAGE -> {
                val text = pendingExportText
                pendingExportText = null
                if (text == null) return
                try {
                    contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    Toast.makeText(this, "已导出，可在这里改名或转发", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "写入失败：${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            REQ_IMPORT_USAGE -> {
                val text = try {
                    contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                } catch (e: Exception) {
                    null
                }
                if (text.isNullOrEmpty()) {
                    Toast.makeText(this, "读取失败，或文件是空的", Toast.LENGTH_LONG).show()
                    return
                }
                newDialog()
                    .setTitle("导入使用记录")
                    .setMessage("合并：同一天取较大值，明细按时间戳去重，导两次不会翻倍。\n覆盖：先清空现有记录再写入。")
                    .setPositiveButton("合并") { _, _ -> doImportUsage(text, true) }
                    .setNegativeButton("覆盖") { _, _ -> doImportUsage(text, false) }
                    .setNeutralButton("取消", null)
                    .show()
            }
        }
    }

    private fun doImportUsage(text: String, merge: Boolean) {
        val result = NotifyCore.importUsageText(this, text, merge)
        Toast.makeText(this, result.message, Toast.LENGTH_LONG).show()
        if (result.ok) {
            NotifyCore.scheduleRefresh(this)   // 排序若为「按频率」，记录一变顺序就该跟着变
            buildSettingsPage()
            updateDashboard()
        }
    }

    // ---------- 关于页 ----------

    private fun pageBack(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = "‹ $label"
        textSize = 13f
        setTextColor(palette.accent)
        setPadding(0, dpToPx(4f), 0, dpToPx(14f))
        setOnClickListener { onClick() }
    }

    private fun buildAboutPage() {
        aboutPage.removeAllViews()
        aboutPage.addView(pageBack("设置") { showPage(settingsPage) })

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dpToPx(14f))
        }
        head.addView(ImageView(this).apply {
            try {
                setImageDrawable(
                    AppIcons.drawable(this@MainActivity, packageName)
                        ?: AppIcons.rounded(
                            this@MainActivity,
                            packageManager.getApplicationIcon(packageName),
                            packageName
                        )
                )
            } catch (e: Exception) {
                // 图标读不到就不显示，不影响其它内容
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(dpToPx(44f), dpToPx(44f)))

        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        info.addView(TextView(this).apply {
            text = AppInfo.APP_NAME
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(palette.textPrimary)
        })
        info.addView(TextView(this).apply {
            text = "v${appVersion()} · 本地运行，无网络权限"
            textSize = 11f
            setTextColor(palette.textSecondary)
            setPadding(0, dpToPx(3f), 0, 0)
        })
        head.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dpToPx(12f)
        })
        aboutPage.addView(head)

        aboutPage.addView(TextView(this).apply {
            text = "不申请 INTERNET 权限，不读取通知内容；打开记录只存包名和时间，可随时清空。"
            textSize = 11f
            setLineSpacing(dpToPx(3f).toFloat(), 1f)
            setTextColor(palette.textSecondary)
            setPadding(dpToPx(12f), dpToPx(10f), dpToPx(12f), dpToPx(10f))
            background = roundedBg(palette.cardSoft, 12f)
        })

        aboutPage.addView(TextView(this).apply {
            text = "更新记录"
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(palette.textPrimary)
            setPadding(0, dpToPx(20f), 0, dpToPx(8f))
        })

        for (entry in AppInfo.changelog) {
            val block = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dpToPx(12f), dpToPx(8f), 0, dpToPx(8f))
            }
            val titleRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            titleRow.addView(TextView(this).apply {
                text = entry.version
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(palette.textPrimary)
            })
            // 不显示发布日 —— 更新频繁时一排日期看着太扎眼
            block.addView(titleRow)

            for (item in entry.items) {
                block.addView(TextView(this).apply {
                    text = item
                    textSize = 11f
                    setLineSpacing(dpToPx(3f).toFloat(), 1f)
                    setTextColor(palette.textSecondary)
                    setPadding(0, dpToPx(3f), 0, 0)
                })
            }
            aboutPage.addView(block)
        }

        aboutPage.addView(TextView(this).apply {
            text = "所有数据只在这台手机里"
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(palette.textTertiary)
            setPadding(0, dpToPx(18f), 0, 0)
        })
    }

    // ---------- 使用说明页 ----------

    private fun buildGuidePage() {
        guidePage.removeAllViews()
        guidePage.addView(pageBack("设置") { showPage(settingsPage) })

        guidePage.addView(TextView(this).apply {
            text = "使用说明"
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(palette.textPrimary)
        })
        guidePage.addView(TextView(this).apply {
            text = "怎么用"
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(palette.textPrimary)
            setPadding(0, dpToPx(12f), 0, dpToPx(4f))
        })
        guidePage.addView(TextView(this).apply {
            text = "1. 通知页勾上常用应用 —— 通知栏里就出现对应的图标\n" +
                   "2. 下拉通知栏，点图标直接打开，不用回桌面找\n" +
                   "3. 想放到桌面：长按桌面空白处添加「快捷通知」小部件，拖边缘拉伸到想要的行列，再到桌面页排好图标\n" +
                   "4. 想换图标：在通知页「已选队列」点行尾「图标」按钮，可借别的 App 的、从相册选一张，或把现在的样子存进收藏夹\n" +
                   "5. 想看统计：统计页首屏是最常用 Top 5，上滑看趋势与完整排行；点某一行看它的打开详情，再点「看趋势」让折线只看这一个应用"
            textSize = 11.5f
            setLineSpacing(dpToPx(5f).toFloat(), 1f)
            setTextColor(palette.textSecondary)
            setPadding(dpToPx(12f), dpToPx(10f), dpToPx(12f), dpToPx(10f))
            background = roundedBg(palette.card, 12f, palette.divider)
        })

        guidePage.addView(TextView(this).apply {
            text = "让通知栏不掉（需要放行这几处）"
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(palette.textPrimary)
            setPadding(0, dpToPx(16f), 0, dpToPx(2f))
        })
        guidePage.addView(TextView(this).apply {
            text = "做完一次，以后升级不用重做。"
            textSize = 11f
            setLineSpacing(dpToPx(3f).toFloat(), 1f)
            setTextColor(palette.textSecondary)
            setPadding(0, dpToPx(5f), 0, dpToPx(14f))
        })

        guideStep(1, "允许自启动", "设置 → 应用 → 自启动管理，把「快捷通知」打开。不开的话重启手机后通知不会自己回来。") {
            openStartupSettings()
        }
        guideStep(2, "不受电池限制", "把本应用设为「不限制」或加进电池优化白名单。省电策略会在息屏后掐掉后台。") {
            openBatterySettings()
        }
        guideStep(3, "锁定最近任务", "从底部上滑打开最近任务，长按「快捷通知」卡片下拉锁定。之后一键清理也带不走它。", null)
        guideStep(4, "允许通知", "别把通知设成「静默」或折叠，否则图标会被收进次要通知里。") {
            openNotificationSettings()
        }

        guidePage.addView(TextView(this).apply {
            text = "两个容易混淆的概念"
            textSize = 11f
            setTextColor(palette.textTertiary)
            setPadding(0, dpToPx(16f), 0, dpToPx(6f))
        })
        guidePage.addView(TextView(this).apply {
            text = "已选队列：要显示在通知栏的那 20 个应用。\n黑名单：挑应用时不想看见的，只影响选择列表，不影响通知栏。"
            textSize = 11f
            setLineSpacing(dpToPx(4f).toFloat(), 1f)
            setTextColor(palette.textSecondary)
            setPadding(dpToPx(12f), dpToPx(10f), dpToPx(12f), dpToPx(10f))
            background = roundedBg(palette.card, 12f, palette.divider)
        })

        guidePage.addView(TextView(this).apply {
            text = "掉线了怎么办：点一下屏幕上常驻的圆形小按钮（Ⅱ / ▶）就能暂停或重新启动服务，按住可拖动位置。经常掉线就到「设置 → 掉线自检」把自检间隔调短一点。"
            textSize = 11f
            setLineSpacing(dpToPx(3f).toFloat(), 1f)
            setTextColor(palette.successText)
            setPadding(dpToPx(12f), dpToPx(9f), dpToPx(12f), dpToPx(9f))
            background = roundedBg(palette.successBg, 10f)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dpToPx(12f)
        })
    }

    private fun guideStep(index: Int, title: String, desc: String, action: (() -> Unit)?) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(12f), dpToPx(11f), dpToPx(12f), dpToPx(11f))
            background = roundedBg(palette.cardSoft, 12f)
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(TextView(this).apply {
            text = index.toString()
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(palette.card)
            background = roundedBg(palette.accent, 9f)
        }, LinearLayout.LayoutParams(dpToPx(18f), dpToPx(18f)))

        head.addView(TextView(this).apply {
            text = title
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(palette.textPrimary)
            setPadding(dpToPx(8f), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        if (action != null) {
            head.addView(TextView(this).apply {
                text = "去设置"
                textSize = 10f
                setTextColor(palette.accent)
                setPadding(dpToPx(12f), dpToPx(4f), dpToPx(12f), dpToPx(4f))
                background = roundedBg(palette.accentSoft, 8f)
                setOnClickListener { action() }
            })
        }
        card.addView(head)
        card.addView(TextView(this).apply {
            text = desc
            textSize = 11f
            setLineSpacing(dpToPx(3f).toFloat(), 1f)
            setTextColor(palette.textSecondary)
            setPadding(dpToPx(26f), dpToPx(6f), 0, 0)
        })
        guidePage.addView(card, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dpToPx(8f) })
    }

    private fun openStartupSettings() {
        try {
            startActivity(Intent().setComponent(ComponentName(
                "com.oplus.battery", "com.oplus.startupapp.view.StartupAppListActivity"
            )))
        } catch (e: Exception) {
            Toast.makeText(this, "没找到自启动页，请到 设置 → 应用 → 自启动管理 手动打开", Toast.LENGTH_LONG).show()
        }
    }

    private fun openBatterySettings() {
        try {
            startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (e: Exception) {
            Toast.makeText(this, "请到 设置 → 电池 → 应用耗电管理 里设为「不限制」", Toast.LENGTH_LONG).show()
        }
    }

    private fun openNotificationSettings() {
        try {
            startActivity(
                Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
            )
        } catch (e: Exception) {
            Toast.makeText(this, "请到 设置 → 通知 里允许本应用通知", Toast.LENGTH_LONG).show()
        }
    }

    /** 切图标包后：三处缓存全清 + 通知栏和插件当场重刷，不然还挂着旧位图 */
    private fun applyIconPack(mode: Int) {
        when (mode) {
            1 -> AppIcons.setIconPackCat(this)
            2 -> AppIcons.setIconPackCustom(this)
            else -> AppIcons.setIconPackNative(this)
        }
        NotifyCore.invalidateIconCache()
        IconCache.clear()
        WidgetUpdater.invalidateIconCache()
        NotifyCore.refreshNow(this)
        WidgetUpdater.refreshAll(this)
        refreshUI()
        refreshPreviews()
        Toast.makeText(
            this,
            when (mode) {
                1 -> "猫猫图标包已开启，没适配的 App 保持原图"
                2 -> "自定义图标：到「已选队列」点行尾「图标」，用收藏夹里的图，没挑过的保持原图"
                else -> "已恢复系统原图标"
            },
            Toast.LENGTH_SHORT
        ).show()
    }

    /**
     * 切「跟随系统夜间」。[origin] 是触发开关的圆心（content 根坐标系），
     * 传了就先截旧屏，重建后由 ThemeReveal 从这个圆心做圆形扩散换色。
     */
    /** content 的中心，弹窗类切换没有具体控件可当圆心时用 */

    /**
     * 明暗模式口径：黑夜恒真、跟随看系统。只用于「夜里不掺白天背景图」这类策略。
     * 判「界面实际是不是深色」要用 UiTweaks.isNightTheme（白天模式 + 石墨背景也算深色）。
     */
    private fun isNightNow(): Boolean = when (AppTheme.readMode(this)) {
        AppTheme.MODE_NIGHT -> true
        AppTheme.MODE_FOLLOW -> AppTheme.isSystemDark(this)
        else -> false
    }

    private fun centerOfContent(): FloatArray? {
        val content = findViewById<ViewGroup>(android.R.id.content) ?: return null
        if (content.width <= 0 || content.height <= 0) return null
        return floatArrayOf(content.width / 2f, content.height / 2f)
    }

    /** 控件中心换算到 content 根坐标系（沿父链累加，减掉滚动量） */    private fun centerInContent(v: View): FloatArray {
        val content = findViewById<ViewGroup>(android.R.id.content)
            ?: return floatArrayOf(-1f, -1f)
        var x = v.width / 2f
        var y = v.height / 2f
        var cur: View = v
        while (cur !== content && cur.parent is View) {
            x += cur.left - cur.scrollX
            y += cur.top - cur.scrollY
            cur = cur.parent as View
        }
        return floatArrayOf(x, y)
    }

    /** 把当前界面拍成一张图，交给 ThemeReveal 在重建后播放 */

    /** 夜间模式下弹窗走深色主题，否则白底在暗环境里太刺眼 */
    private fun newDialog(): android.app.AlertDialog.Builder =
        if (palette.isDark) {
            android.app.AlertDialog.Builder(this, R.style.AppDialogDark)
        } else {
            android.app.AlertDialog.Builder(this, R.style.AppDialogLight)
        }

    /**
     * 设置页里的插件外观预览：按当前底色 + 透明度画一个迷你版。
     * 摆位规则和上墙一致：连续铺满均分行、手动留过空洞照原位。
     */
    /** @param forTall 0 = 横版预览，1 = 竖版预览 */
private fun buildWidgetPreview(forTall: Int = -1): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(5f), dpToPx(5f), dpToPx(5f), dpToPx(5f))
            applyWidgetPreviewBg(this)
        }
        // 预览只读「这一套」（横或竖）的真实槽位与排序，另一套互不影响
        val tallMode = if (forTall >= 0) forTall == 1 else deskSet == 1
        val wideNow = !tallMode
        val slotPrefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        val pvCols = if (tallMode) slotPrefs.getInt("tall_cols", 3).coerceIn(1, 3)
            else slotPrefs.getInt("widget_cols", 7).coerceIn(2, 10)
        val pvRows = if (tallMode) slotPrefs.getInt("tall_rows", 10).coerceIn(1, 10)
            else slotPrefs.getInt("widget_rows", 3).coerceIn(1, 10)
        val capacity = minOf(pvCols * pvRows, NotifyCore.SLOT_POOL_SIZE)
        val rawSlots = NotifyCore.rawDesktopSlots(this, wideNow, capacity)
        val slotOrder = NotifyCore.desktopDisplayOrder(this, wideNow, rawSlots)
        val merged = slotOrder.map { rawSlots[it] }
        val cellDrawable = merged.map { pkg -> if (pkg == null) null else iconDrawableFor(pkg) }
        val effective = merged.indices.map { if (cellDrawable[it] != null) merged[it] else null }
        val lastIdx = effective.indexOfLast { it != null }
        val hasHoles = lastIdx > 0 && effective.subList(0, lastIdx).any { it == null }
        val rowsData: List<List<Int>> = if (hasHoles) {
            (0 until pvRows).map { r -> (0 until pvCols).map { c -> r * pvCols + c } }
        } else {
            val filled = effective.count { it != null }
            val used = minOf(pvRows, (filled + pvCols - 1) / pvCols).coerceAtLeast(1)
            val perRow = (filled + used - 1) / used
            (0 until used).map { r ->
                val from = r * perRow
                val to = minOf(from + perRow, filled)
                (from until to).toList()
            }
        }
        val gapDp = 1f
        var boxWDp = pvCols * 46f
        var rowHDp = if (pvCols >= 8) 30f else 36f
        if (tallMode) {
            val ratio = if (tallWdp > 0 && tallHdp > 0) tallHdp.toFloat() / tallWdp.toFloat()
                else pvRows.toFloat() / pvCols.toFloat()
            var boxHDp = boxWDp * ratio
            val shrink = minOf(1f, 420f / (boxHDp + 10f))
            boxWDp *= shrink
            boxHDp *= shrink
            val n = rowsData.size.coerceAtLeast(1)
            rowHDp = ((boxHDp - gapDp * (n - 1)) / n).coerceAtLeast(18f)
        }
        // 桌面页可交互预览：显示位置 idx 对应的真实槽位下标、选中格与格子引用表
        val realSlotAt: (Int) -> Int = { pos -> slotOrder.getOrNull(pos) ?: pos }
        var selectedRealSlot = -1
        val cellBySlot = HashMap<Int, ImageView>()
        for (rowCells in rowsData) {
            val rowBox = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            for (idx in rowCells) {
                val cell = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dpToPx(2f), dpToPx(2f), dpToPx(2f), dpToPx(2f))
                }
                val pkg = effective.getOrNull(idx)
                val d = cellDrawable.getOrNull(idx)
                val emptyCell = pkg == null || d == null || idx >= capacity
                if (!emptyCell) cell.setImageDrawable(d) else cell.visibility = View.INVISIBLE
                if (forTall < 0) {
                    val realSlot = realSlotAt(idx)
                    if (!emptyCell) cellBySlot[realSlot] = cell
                    cell.setOnClickListener {
                        if (selectedRealSlot < 0) {
                            selectedRealSlot = realSlot
                            cell.alpha = 0.45f
                            Toast.makeText(this, "再点另一个图标，两者交换位置", Toast.LENGTH_SHORT).show()
                        } else if (selectedRealSlot == realSlot) {
                            selectedRealSlot = -1
                            cell.alpha = 1f
                        } else {
                            val prevSlot = selectedRealSlot
                            selectedRealSlot = -1
                            val va = cellBySlot[prevSlot]
                            if (va != null && prevSlot != realSlot) {
                                animateSwapViews(va, cell) { swapWidgetSlots(prevSlot, realSlot) }
                            } else {
                                swapWidgetSlots(prevSlot, realSlot)
                            }
                        }
                    }
                    cell.setOnLongClickListener {
                        if (emptyCell) return@setOnLongClickListener false
                        selectedRealSlot = -1
                        dragFromIndex = realSlot
                        it.parent?.requestDisallowInterceptTouchEvent(true)
                        android.view.View.DragShadowBuilder(it).let { shadow ->
                            it.startDragAndDrop(null, shadow, null, 0)
                        }
                        true
                    }
                    cell.setOnDragListener { _, event ->
                        when (event.action) {
                            android.view.DragEvent.ACTION_DROP -> {
                                if (dragFromIndex >= 0) swapWidgetSlots(dragFromIndex, realSlot)
                                true
                            }
                            android.view.DragEvent.ACTION_DRAG_ENDED -> {
                                cell.parent?.requestDisallowInterceptTouchEvent(false)
                                dragFromIndex = -1
                                false
                            }
                            else -> false
                        }
                    }
                }
                rowBox.addView(cell, LinearLayout.LayoutParams(0, dpToPx(rowHDp), if (emptyCell) 0f else 1f))
            }
            box.addView(
                rowBox,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(rowHDp))
                    .apply { if (rowCells !== rowsData.last()) bottomMargin = dpToPx(gapDp) }
            )
        }
        if (effective.all { it == null }) {
            box.addView(TextView(this).apply {
                text = "还没选应用"
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(palette.textTertiary)
                setPadding(0, dpToPx(16f), 0, dpToPx(16f))
            })
        }
        if (tallMode) {
            val warp = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            warp.addView(box, LinearLayout.LayoutParams(
                dpToPx(boxWDp + 10f), LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            return warp
        }
        return box
    }

    /** 把当前槽位存进「上一版」快照（只留一份，覆盖前调用） */
    /** 把当前这套（横或竖）正在显示的槽位存进它自己的「上一版」快照，与另一套分开存 */
    private fun backupSlots(wide: Boolean = deskSet == 0) {
        val wideNow = wide
        val arr = org.json.JSONArray()
        val snap = NotifyCore.rawDesktopSlots(this, wideNow, NotifyCore.SLOT_POOL_SIZE)
        for (v in snap) arr.put(v ?: org.json.JSONObject.NULL)
        val p = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        val cols = p.getInt(if (wideNow) "widget_cols" else "tall_cols", if (wideNow) 7 else 3)
        val rows = p.getInt(if (wideNow) "widget_rows" else "tall_rows", if (wideNow) 3 else 10)
        p.edit()
            .putString(if (wideNow) "slot_backup_wide" else "slot_backup_tall", arr.toString())
            .putInt(if (wideNow) "slot_backup_cols_wide" else "slot_backup_cols_tall", cols)
            .putInt(if (wideNow) "slot_backup_rows_wide" else "slot_backup_rows_tall", rows)
            .apply()
    }

    /** 有没有可还原的快照 */
    /** 当前这套（横或竖）有没有可还原的快照 */
    private fun hasSlotsBackup(): Boolean {
        val raw = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
            .getString(if (deskSet == 0) "slot_backup_wide" else "slot_backup_tall", null) ?: return false
        return runCatching { org.json.JSONArray(raw).length() > 0 }.getOrDefault(false)
    }

    /** 还原到上一次覆盖前 */
    /** 还原当前这一套到它自己的上一次覆盖前，绝不动另一套 */
    private fun restoreSlotsBackup() {
        val wideNow = deskSet == 0
        val prefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        val raw = prefs.getString(if (wideNow) "slot_backup_wide" else "slot_backup_tall", null) ?: return
        val arr = runCatching { org.json.JSONArray(raw) }.getOrNull() ?: return
        var count = 0
        for (i in widgetSlots.indices) {
            val v = arr.optString(i, "")
            widgetSlots[i] = if (v.isEmpty() || v == "null") null else { count++; v }
        }
        val ed = prefs.edit()
        if (wideNow) {
            widgetCols = prefs.getInt("slot_backup_cols_wide", widgetCols).coerceIn(2, 10)
            widgetRows = prefs.getInt("slot_backup_rows_wide", widgetRows).coerceIn(1, 10)
            ed.putInt("widget_cols", widgetCols).putInt("widget_rows", widgetRows)
        } else {
            tallCols = prefs.getInt("slot_backup_cols_tall", tallCols).coerceIn(1, 3)
            tallRows = prefs.getInt("slot_backup_rows_tall", tallRows).coerceIn(1, 10)
            ed.putInt("tall_cols", tallCols).putInt("tall_rows", tallRows)
        }
        ed.apply()
        flushWidgetSlots()
        saveData()
        buildDesktopPage()
        Toast.makeText(this, "已还原（$count 个格子）", Toast.LENGTH_SHORT).show()
    }

    // ---------- 桌面配置存档：每套 = 行列 + 一组应用标识 ----------

    private fun readPresets(): org.json.JSONArray {
        val raw = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
            .getString("widget_presets", "[]") ?: "[]"
        return runCatching { org.json.JSONArray(raw) }.getOrDefault(org.json.JSONArray())
    }

    private fun writePresets(arr: org.json.JSONArray) {
        getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE).edit()
            .putString("widget_presets", arr.toString()).apply()
    }

    /** 把当前布局存成一套；同名则覆盖 */
    /** 把当前这一套（横或竖）存成一套存档；同名则覆盖，记录它属于横版还是竖版 */
    private fun savePreset(name: String) {
        val wideNow = deskSet == 0
        val p = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        val arr = readPresets()
        val slots = org.json.JSONArray()
        val snap = NotifyCore.rawDesktopSlots(this, wideNow, NotifyCore.SLOT_POOL_SIZE)
        for (v in snap) slots.put(v ?: org.json.JSONObject.NULL)
        val cols = p.getInt(if (wideNow) "widget_cols" else "tall_cols", if (wideNow) 7 else 3)
        val rows = p.getInt(if (wideNow) "widget_rows" else "tall_rows", if (wideNow) 3 else 10)
        val obj = org.json.JSONObject().apply {
            put("name", name)
            put("wide", wideNow)
            put("cols", cols)
            put("rows", rows)
            put("slots", slots)
        }
        var replaced = false
        for (i in 0 until arr.length()) {
            if (arr.optJSONObject(i)?.optString("name") == name) {
                arr.put(i, obj); replaced = true; break
            }
        }
        if (!replaced) arr.put(obj)
        writePresets(arr)
        Toast.makeText(this, "已保存「$name」（${if (wideNow) "横版" else "竖版"}）", Toast.LENGTH_SHORT).show()
    }

    /** 载入第 index 套 */
    /** 载入第 index 套：只写进它所属的那一套（横/竖），当前不在那一套时先自动切过去 */
    private fun loadPreset(index: Int) {
        val obj = readPresets().optJSONObject(index) ?: return
        val targetWide = obj.optBoolean("wide", true)
        val targetDeskSet = if (targetWide) 0 else 1
        val switched = targetDeskSet != deskSet
        deskSet = targetDeskSet
        val p = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        val ed = p.edit().putInt("desk_set", deskSet)
        if (targetWide) {
            widgetCols = obj.optInt("cols", 8).coerceIn(2, 10)
            widgetRows = obj.optInt("rows", 2).coerceIn(1, 10)
            ed.putInt("widget_cols", widgetCols).putInt("widget_rows", widgetRows)
        } else {
            tallCols = obj.optInt("cols", 3).coerceIn(1, 3)
            tallRows = obj.optInt("rows", 10).coerceIn(1, 10)
            ed.putInt("tall_cols", tallCols).putInt("tall_rows", tallRows)
        }
        ed.apply()
        val slots = obj.optJSONArray("slots")
        for (i in widgetSlots.indices) {
            val v = slots?.optString(i, "") ?: ""
            widgetSlots[i] = if (v.isEmpty() || v == "null") null else v
        }
        flushWidgetSlots()
        saveData()
        buildDesktopPage()
        val suffix = if (switched) "（已切到${if (targetWide) "横版" else "竖版"}）" else ""
        Toast.makeText(this, "已切到「${obj.optString("name")}」$suffix", Toast.LENGTH_SHORT).show()
    }

    /** 存档管理：保存 / 载入 / 删除 */
    private fun showPresetsDialog() {
        val arr = readPresets()
        val names = ArrayList<String>()
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.optString("name")?.takeIf { it.isNotEmpty() }?.let { names.add(it) }
        }
        val items = ArrayList<String>()
        items.add("保存当前为新的一套")
        items.addAll(names)
        if (names.isNotEmpty()) items.add("删除某一套")

        val archiveHead = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(20f), dpToPx(16f), dpToPx(20f), dpToPx(2f))
        }
        archiveHead.addView(TextView(this).apply {
            text = "配置存档（现在 ${names.size} 套）"
            textSize = 17f
            setTextColor(palette.textPrimary)
        })
        archiveHead.addView(TextView(this).apply {
            text = "一套 = 横版或竖版其中一套的槽位 + 行列数。载入时只替换并切到它所属的那一套，另一套不受影响。"
            textSize = 11.5f
            setTextColor(palette.textSecondary)
            setPadding(0, dpToPx(6f), 0, 0)
        })

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setCustomTitle(archiveHead)
            .setItems(items.toTypedArray()) { _, which ->
                when {
                    which == 0 -> askPresetName()
                    which == items.size - 1 && names.isNotEmpty() -> askDeletePreset(names)
                    else -> loadPreset(which - 1)
                }
            }
            .show()
    }

    private fun askPresetName() {
        val input = android.widget.EditText(this).apply {
            hint = "比如：工作 / 娱乐 / 游戏"
            setSingleLine()
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("这套叫什么")
            .setView(input)
            .setPositiveButton("保存") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) {
                    Toast.makeText(this, "名字不能空", Toast.LENGTH_SHORT).show()
                } else {
                    savePreset(name)
                    buildDesktopPage()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun askDeletePreset(names: List<String>) {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("删哪一套")
            .setItems(names.toTypedArray()) { _, which ->
                val arr = readPresets()
                val keep = org.json.JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    if (o.optString("name") != names[which]) keep.put(o)
                }
                writePresets(keep)
                buildDesktopPage()
                Toast.makeText(this, "已删除「${names[which]}」", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    /** 把动作放进第一个空格子；满了就提示 */
    /** 把动作放进当前这套的第一个空格子；满了或已存在就提示 */
    private fun addActionToFirstEmptySlot(actionId: String) {
        val capacity = widgetDisplayCapacity()
        val shown = NotifyCore.rawDesktopSlots(this, deskSet == 0, capacity)
        if (shown.contains(actionId)) {
            Toast.makeText(this, "「${QuickActions.label(actionId)}」已经在桌面上了", Toast.LENGTH_SHORT).show()
            return
        }
        val empty = shown.indexOfFirst { it == null }
        if (empty < 0) {
            Toast.makeText(this, "格子满了，先腾一个位置", Toast.LENGTH_SHORT).show()
            return
        }
        editDesktopSlots { arr -> arr[empty] = actionId }
        buildDesktopPage()
        Toast.makeText(
            this,
            "已放到第 ${empty + 1} 格：${QuickActions.label(actionId)}",
            Toast.LENGTH_SHORT
        ).show()
    }

    /** 覆盖前先问一句 —— 这个操作不可撤销，误触代价太大 */
    /** 覆盖前先问一句 —— 这个操作只覆盖当前这一套（横或竖），另一套不动 */
    private fun confirmCopyFromNotification() {
        val capacity = widgetDisplayCapacity()
        val wideNow = deskSet == 0
        val filled = NotifyCore.rawDesktopSlots(this, wideNow, capacity).count { it != null }
        val setName = if (wideNow) "横版" else "竖版"
        val msg = if (filled == 0) {
            "按通知栏顺序填满$setName 的 $capacity 个格子，另一套不受影响。"
        } else {
            "会用通知栏的顺序覆盖$setName 当前 $capacity 个格子里的 $filled 个（另一套不受影响）。\n\n覆盖之后可点「还原」退回。"
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("从通知栏复制到$setName")
            .setMessage(msg)
            .setPositiveButton("覆盖") { _, _ -> copyFromNotification(manual = true) }
            .setNegativeButton("取消", null)
            .show()
    }

    /** 把通知栏的顺序一键灌进桌面槽位 */
    /** 把通知栏的顺序灌进当前这一套桌面槽位；manual=false（自动跟随）时静默执行、不覆盖快照、不弹提示 */
    /** 手动「从通知栏复制」：只覆盖当前正在看的这一套 */
    private fun copyFromNotification(manual: Boolean = true) {
        copyFromNotificationTo(deskSet == 0, manual)
    }

    /** 把通知栏顺序灌进指定的一套（横或竖）：直接写那一套的槽位键，不碰另一套；自动跟随时静默执行 */
    private fun copyFromNotificationTo(wide: Boolean, manual: Boolean) {
        if (manual) backupSlots(wide)
        val prefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        val cols = prefs.getInt(if (wide) "widget_cols" else "tall_cols", if (wide) 7 else 3)
        val rows = prefs.getInt(if (wide) "widget_rows" else "tall_rows", if (wide) 3 else 10)
        val capacity = minOf(cols * rows, NotifyCore.SLOT_POOL_SIZE)
        val ordered = NotifyCore.orderedForDisplay(this)
        val prefix = if (wide) "wide_slot_" else "tall_slot_"
        val ed = prefs.edit()
        for (i in 0 until NotifyCore.SLOT_POOL_SIZE) {
            val v = if (i < capacity) ordered.getOrNull(i) else null
            if (v == null) ed.remove(prefix + i) else ed.putString(prefix + i, v)
        }
        ed.putBoolean(if (wide) "slot_custom_wide" else "slot_custom_tall", true).apply()
        NotifyCore.syncSlotEmptyFlag(prefs, wide)
        if ((deskSet == 0) == wide) loadWidgetSlots()
        saveData()
        if (manual) {
            buildDesktopPage()
            Toast.makeText(this, "已按通知栏顺序填好（${if (wide) "横版" else "竖版"}）", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * 统一极速多选：图标页（通知栏）、桌面横版、桌面竖版共用这一套。
     *
     * 差别只在「改谁」和「上限」：
     *   通知栏  → 改 selectedApps（有序），上限 20
     *   横版    → 填 widgetSlots（wide_slot_*），上限 30
     *   竖版    → 填 widgetSlots（tall_slot_*），上限 30（3 列 × 10 行）
     * 数据靠 slotKey 按 deskSet 分家，三处互不窜。
     *
     * 工具条（隐藏系统 / 列表排序 / 已添加位置）就在多选里，
     * 通知栏用图标页那套参数、桌面用桌面页那套参数，改完当场重排。
     *
     * 交叉提示：另一处已经用上的应用，这里用浅绿字标出来，
     * 避免两边各选一套完全不搭的组合。
     */
    private fun showUnifiedPicker(target: Int) {
        val pm = packageManager
        val toWidget = target == TARGET_WIDGET
        val isTall = toWidget && deskSet == 1
        // 竖版骨架固定 3 列 × 10 行；横版按用户行列（槽位池上限 30）
        // 显示容量按当前拉伸结果（横版两档列 × 行数 / 竖版列数 × 行数），槽位池上限 30
        val capacity = if (toWidget) widgetDisplayCapacity() else NotifyCore.MAX_EXPAND
        val poolCap = NotifyCore.SLOT_POOL_SIZE
        var curPosMode = if (toWidget) deskAddedPosition else addedPosition

        // 另一处的已选集合，用于交叉提示（桌面 → 通知栏；通知栏 → 横竖两套槽位都算）
        val prefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        val otherSide: Set<String> = if (toWidget) {
            selectedApps.toSet()
        } else {
            (0 until 30).flatMap { i ->
                listOf(prefs.getString("wide_slot_$i", null), prefs.getString("tall_slot_$i", null))
            }.filterNotNull().toSet()
        }

        // 这一处的已选（保持顺序）
        val picked = LinkedHashSet<String>()
        if (toWidget) {
            NotifyCore.rawDesktopSlots(this, !isTall, poolCap).forEach { if (it != null) picked.add(it) }
        } else {
            picked.addAll(selectedApps)
        }

        // 候选行：动作（仅桌面）+ 可见应用
        data class Row(val id: String, val label: String, val drawable: android.graphics.drawable.Drawable?, val isAction: Boolean)
        val rows = ArrayList<Row>()

        // 本处的排序维度 / 隐藏系统开关：通知栏跟图标页，桌面跟桌面页，各管各的
        fun dimSort() = if (toWidget) deskPickerSort else pickerSort
        fun sortLabels() = arrayOf("字母顺序", "新装在前", "用得多的在前", "最近用过的在前")

        fun sortAppRows(list: List<Row>): List<Row> {
            val byDim = when (dimSort()) {
                1 -> list.sortedByDescending {
                    runCatching { pm.getPackageInfo(it.id, 0).firstInstallTime }.getOrDefault(0L)
                }
                2 -> {
                    val counts = NotifyCore.getOpenCounts(this)
                    list.sortedByDescending { counts[it.id] ?: 0 }
                }
                3 -> {
                    val lastUsed = HashMap<String, Long>()
                    for (r in NotifyCore.getOpenRecordsWithSource(this)) {
                        if ((lastUsed[r.first] ?: 0L) < r.second) lastUsed[r.first] = r.second
                    }
                    list.sortedByDescending { lastUsed[it.id] ?: 0L }
                }
                else -> list.sortedBy { it.label.lowercase() }
            }
            return when (curPosMode) {
                // 「已添加应用的位置」= 把【另一处已选】的应用排到最前/最后（只影响列表顺序）。
                // 不是把别处应用搬进本处已选（用户 2026-12-14 明确纠正）
                1 -> byDim.sortedByDescending { otherSide.contains(it.id) }
                2 -> byDim.sortedBy { otherSide.contains(it.id) }
                else -> byDim
            }
        }

        fun rebuildRows() {
            rows.clear()
            if (toWidget) {
                for (a in QuickActions.ALL) {
                    rows.add(Row(a.id, a.label, QuickActions.drawable(this, a.id), true))
                }
            }
            rows.addAll(sortAppRows(
                visibleApps(toWidget).map { r ->
                    val pkg = r.activityInfo.packageName
                    Row(pkg, r.loadLabel(pm).toString(), IconCache.getWithOverride(this, pkg), false)
                }
            ))
        }
        rebuildRows()

        val counter = TextView(this).apply {
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, dpToPx(8f), 0, dpToPx(6f))
            setTextColor(palette.textPrimary)
        }

        fun refreshCounter() {
            counter.text = if (toWidget) {
                "已选 ${picked.size} / $poolCap　·　${if (isTall) "竖版" else "横版"}显示 $capacity 个　·　绿=通知栏有 红=两边都有"
            } else {
                "已选 ${picked.size} 个　·　绿色=桌面有　红色=两处都有"
            }
        }
        refreshCounter()

        // 工具条：隐藏系统 / 排序 / 已添加位置，改完当场重排不用退出
        fun toolbarChip(text: String, active: Boolean, onClick: () -> Unit): TextView =
            TextView(this).apply {
                this.text = text
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(if (active) palette.bg else palette.textSecondary)
                background = if (active) roundedBg(palette.accent, 12f) else roundedBg(palette.cardSoft, 12f)
                setPadding(dpToPx(10f), dpToPx(5f), dpToPx(10f), dpToPx(5f))
                setOnClickListener { onClick() }
            }

        val grid = GridView(this).apply {
            numColumns = 4
            verticalSpacing = dpToPx(6f)
            horizontalSpacing = dpToPx(2f)
            setPadding(dpToPx(8f), 0, dpToPx(8f), dpToPx(8f))
        }
        val adapter = object : BaseAdapter() {
            override fun getCount() = rows.size
            override fun getItem(position: Int) = rows[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val view = convertView ?: layoutInflater.inflate(R.layout.item_grid_app, parent, false)
                val row = rows[position]
                val imgIcon = view.findViewById<ImageView>(R.id.img_icon)
                val tvName = view.findViewById<TextView>(R.id.tv_name)
                val mask = view.findViewById<FrameLayout>(R.id.mask_checked)

                imgIcon.setImageDrawable(row.drawable)
                tvName.text = row.label

                val on = picked.contains(row.id)
                val other = otherSide.contains(row.id)
                when {
                    // 两边都放了：红色，提醒重复
                    on && other -> {
                        mask.visibility = View.VISIBLE
                        mask.setBackgroundColor(Color.parseColor("#88E53935"))
                        tvName.setTextColor(Color.parseColor("#E53935"))
                    }
                    // 只有一处有：绿色（名字绿 + 本处再叠一层轻绿蒙版）
                    on -> {
                        mask.visibility = View.VISIBLE
                        mask.setBackgroundColor(Color.parseColor("#884CAF50"))
                        tvName.setTextColor(Color.parseColor("#4CAF50"))
                    }
                    // 只有另一处有：绿色文字（说明那边已经用上了）
                    other -> {
                        mask.visibility = View.GONE
                        tvName.setTextColor(Color.parseColor("#4CAF50"))
                    }
                    else -> {
                        mask.visibility = View.GONE
                        tvName.setTextColor(if (row.isAction) palette.textPrimary else palette.textSecondary)
                    }
                }
                return view
            }
        }
        grid.adapter = adapter

        grid.setOnItemClickListener { _, _, position, _ ->
            val row = rows[position]
            if (picked.contains(row.id)) {
                picked.remove(row.id)
            } else {
                // 上限按槽位池算，不按当前行列 —— 先选够再调行列，比被布局卡住顺手
                // 桌面横竖版都最多 30（槽位池），通知栏 20（收起态两排）
                if (toWidget && picked.size >= poolCap) {
                    Toast.makeText(this, "${if (isTall) "竖版" else "桌面"}最多 $poolCap 个", Toast.LENGTH_SHORT).show()
                    return@setOnItemClickListener
                }
                if (!toWidget && picked.size >= NotifyCore.MAX_EXPAND) {
                    Toast.makeText(this, "通知栏最多 ${NotifyCore.MAX_EXPAND} 个（两排）", Toast.LENGTH_SHORT).show()
                    return@setOnItemClickListener
                }
                picked.add(row.id)
            }
            refreshCounter()
            adapter.notifyDataSetChanged()
        }

        grid.setOnItemLongClickListener { _, _, position, _ ->
            val row = rows[position]
            val options = if (row.isAction) {
                arrayOf("清空这一格")
            } else {
                arrayOf("换图标", "卸载应用")
            }
            newDialog()
                .setTitle(row.label)
                .setItems(options) { _, which ->
                    when (options[which]) {
                        "换图标" -> showIconSourceDialog(row.id)
                        "卸载应用" -> {
                            runCatching {
                                startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${row.id}")))
                            }.onFailure {
                                Toast.makeText(this, "系统不允许从这里卸载", Toast.LENGTH_SHORT).show()
                            }
                        }
                        "清空这一格" -> {
                            picked.remove(row.id)
                            refreshCounter()
                            adapter.notifyDataSetChanged()
                        }
                    }
                }
                .show()
            true
        }

        // 工具条装进这里：隐藏系统 / 排序 / 已添加位置，点了当场生效
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(8f), dpToPx(6f), dpToPx(8f), dpToPx(2f))
        }
        fun rebuildToolbar() {
            toolbar.removeAllViews()
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dpToPx(6f) }
            val hideOn = if (toWidget) deskHideSystem else hideSystemApps
            toolbar.addView(toolbarChip(if (hideOn) "已隐藏系统" else "隐藏系统", hideOn) {
                if (toWidget) deskHideSystem = !deskHideSystem else hideSystemApps = !hideSystemApps
                saveData()
                rebuildRows()
                adapter.notifyDataSetChanged()
                rebuildToolbar()
                refreshCounter()
            }, lp)
            toolbar.addView(toolbarChip("排序·${sortLabels()[dimSort()]}", false) {
                showChoiceDialog("选择列表排序", sortLabels(), dimSort()) { which ->
                    if (toWidget) deskPickerSort = which else pickerSort = which
                    saveData()
                    rebuildRows()
                    adapter.notifyDataSetChanged()
                    rebuildToolbar()
                }
            }, lp)
            toolbar.addView(toolbarChip("位置·${arrayOf("保持", "置顶", "置底")[curPosMode]}", curPosMode != 0) {
                showChoiceDialog("已添加应用的位置", arrayOf("保持现状", "置顶", "置底"), curPosMode) { which ->
                    curPosMode = which
                    if (toWidget) deskAddedPosition = which else addedPosition = which
                    saveData()
                    rebuildRows()
                    adapter.notifyDataSetChanged()
                    rebuildToolbar()
                }
            }, lp)
        }
        rebuildToolbar()

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(counter)
            addView(grid, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(380f)
            ))
            addView(toolbar)
        }

        val title = if (toWidget) "极速多选 · ${if (isTall) "竖版（最多 30 个）" else "横版（最多 30 个）"}" else "选择通知栏应用"
        newDialog()
            .setTitle(title)
            .setView(body)
            .setNeutralButton("清空") { _, _ ->
                androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("清空已选")
                    .setMessage(if (toWidget) "会清掉桌面全部 $capacity 个格子。\n\n清空后没法撤销。" else "会清掉通知栏全部应用。")
                    .setPositiveButton("清空") { _, _ ->
                        picked.clear()
                        if (toWidget) {
                            // 显式清空：写 slot_empty_* 标记 + 清掉这套槽位 + 落盘 + 让插件下发空视图。
                            // 没有标记的话预览/上墙会拿通知栏顺序兜底，看着「清不掉」
                            getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE).edit()
                                .putBoolean(if (isTall) "slot_empty_tall" else "slot_empty_wide", true).apply()
                            for (i in widgetSlots.indices) widgetSlots[i] = null
                            flushWidgetSlots()
                            saveData()
                            WidgetUpdater.refreshAll(this)
                            buildDesktopPage()
                        } else {
                            selectedApps.clear()
                            saveData()
                            refreshUI()
                            NotifyCore.refreshNow(this)
                        }
                        // 弹窗还开着：立刻把勾和颜色刷掉，不用关掉重开
                        rebuildRows()
                        refreshCounter()
                        adapter.notifyDataSetChanged()
                        Toast.makeText(this, "已清空", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("取消", null)
                    .show()
            }
            .setPositiveButton("保存") { _, _ ->
                if (toWidget) {
                    val list = picked.toList()
                    // 全存进 30 格：当前显示不下也先留着，调大行列就出来了
                    for (i in widgetSlots.indices) {
                        widgetSlots[i] = list.getOrNull(i)
                    }
                    // 保存成空 = 显式清空；保存了内容就撤掉清空标记
                    flushWidgetSlots()
                    saveData()
                    WidgetUpdater.refreshAll(this)
                    buildDesktopPage()
                    val hidden = (list.size - capacity).coerceAtLeast(0)
                    if (hidden > 0) {
                        Toast.makeText(
                            this,
                            "已保存。当前布局只能显示 $capacity 个，还有 $hidden 个调大行列后出现",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } else {
                    selectedApps.clear()
                    selectedApps.addAll(picked)
                    saveData()
                    refreshUI()
                    NotifyCore.refreshNow(this)
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** 交换两个插件槽位（只影响桌面插件，不动通知栏的 selected_apps） */
    /** 交换当前这套里两个真实槽位（只影响这一套插件，不动通知栏与另一套） */
    private fun swapWidgetSlots(from: Int, to: Int) {
        if (from < 0 || to < 0 || from == to) return
        if (from >= NotifyCore.SLOT_POOL_SIZE || to >= NotifyCore.SLOT_POOL_SIZE) return
        val wideNow = deskSet == 0
        if (NotifyCore.getDesktopSortMode(this, wideNow) == NotifyCore.SORT_FREQ_ALL) {
            Toast.makeText(this, "当前这套桌面按频率排序，请先切回「自己排」再交换位置", Toast.LENGTH_SHORT).show()
            return
        }
        editDesktopSlots { arr ->
            val tmp = arr[from]
            arr[from] = arr[to]
            arr[to] = tmp
        }
        buildDesktopPage()
    }

    /** 按当前的底色/透明度给预览套底板 */
    private fun applyWidgetPreviewBg(target: LinearLayout) {
        // 和插件一致：动态 argb，预览所见即所得
        val base = widgetBgColor
        val argb = Color.argb(
            widgetAlpha * 255 / 100,
            Color.red(base), Color.green(base), Color.blue(base)
        )
        target.background = android.graphics.drawable.GradientDrawable().apply {
            setColor(argb)
            cornerRadius = dpToPx(14f).toFloat()
        }
    }

    /** 底板色板：点哪个用哪个，预览和插件同时生效 */
    private fun showWidgetBgDialog() {
        val colors = WidgetUpdater.BG_COLORS
        val grid = GridView(this).apply {
            numColumns = 5
            verticalSpacing = dpToPx(8f)
            horizontalSpacing = dpToPx(6f)
            setPadding(dpToPx(12f), dpToPx(10f), dpToPx(12f), dpToPx(10f))
        }
        grid.adapter = object : BaseAdapter() {
            override fun getCount() = colors.size
            override fun getItem(position: Int) = colors[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val cell = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dpToPx(8f), dpToPx(8f), dpToPx(8f), dpToPx(8f))
                }
                val (name, color) = colors[position]
                cell.addView(View(this@MainActivity).apply {
                    background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(color)
                        cornerRadius = dpToPx(10f).toFloat()
                        setStroke(dpToPx(1f), 0x33000000)
                    }
                }, LinearLayout.LayoutParams(dpToPx(44f), dpToPx(44f)))
                cell.addView(TextView(this@MainActivity).apply {
                    text = name
                    textSize = 11f
                    gravity = Gravity.CENTER
                    setPadding(0, dpToPx(4f), 0, 0)
                    setTextColor(palette.textSecondary)
                })
                cell.setOnClickListener {
                    widgetBgColor = color
                    widgetBgDark = color == 0xFF000000.toInt() || color == 0xFF2C3440.toInt()
                    saveData()
                    WidgetUpdater.refreshAll(this@MainActivity)
                    buildDesktopPage()
                    bgDialog?.dismiss()
                    Toast.makeText(this@MainActivity, "底板改成「$name」", Toast.LENGTH_SHORT).show()
                }
                return cell
            }
        }
        bgDialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("底板颜色")
            .setView(grid)
            .setNegativeButton("取消", null)
            .create()
        bgDialog?.show()
    }

    /** 调整底板参数后刷新预览 */
    private fun refreshWidgetPreview() {
        widgetPreview?.let { applyWidgetPreviewBg(it) }
    }

    /** 插件底板黑白切换 */

    private fun showIconDialog() {
        val current = AppIcon.current(this)
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(10f), dpToPx(6f), dpToPx(10f), dpToPx(6f))
        }
        val dialog = newDialog()
            .setTitle("应用图标")
            .setView(list)
            .setNegativeButton("取消", null)
            .create()

        for (i in AppIcon.labels.indices) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dpToPx(10f), dpToPx(9f), dpToPx(10f), dpToPx(9f))
                background = if (i == current) roundedBg(palette.accentSoft, 12f, palette.accent) else null
                setOnClickListener {
                    dialog.dismiss()
                    if (i != current) {
                        AppIcon.apply(this@MainActivity, i)
                        Toast.makeText(
                            this@MainActivity,
                            "已切换。桌面图标可能延迟两三秒才变；若原图标变成空白，从应用列表重新拖一次即可。",
                            Toast.LENGTH_LONG
                        ).show()
                        buildSettingsPage()
                    }
                }
            }
            row.addView(ImageView(this).apply {
                setImageResource(AppIcon.previewRes(i))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(dpToPx(38f), dpToPx(38f)))

            row.addView(TextView(this).apply {
                text = AppIcon.labels[i]
                textSize = 13f
                setTextColor(if (i == current) palette.accent else palette.textPrimary)
                setPadding(dpToPx(12f), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            if (i == current) {
                row.addView(TextView(this).apply {
                    text = "使用中"
                    textSize = 10f
                    setTextColor(palette.textPrimary)
                    setTypeface(null, android.graphics.Typeface.BOLD)
                })
            }
            list.addView(row)
        }
        dialog.show()
    }

    private fun showStatusPositionDialog() {
        val labels = arrayOf("顶部", "底部（导航上方）")
        val ids = intArrayOf(STATUS_TOP, STATUS_BOTTOM)
        val current = if (statusPosition == STATUS_BOTTOM) 1 else 0
        showChoiceDialog("状态卡位置", labels, current) { which ->
            if (ids[which] != statusPosition) {
                getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE).edit()
                    .putInt("status_position", ids[which]).apply()
                recreateKeepingPage()
            }
        }
    }

    /** 预览卡右上角挂一个「关闭」，点了就把这张预览关掉（记忆在开关里） */
    private fun addPreviewCardWithClose(card: View, idx: Int) {
        val wrap = FrameLayout(this)
        wrap.addView(card, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
        ))
        wrap.addView(TextView(this).apply {
            text = "×"
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(palette.textSecondary)
            background = roundedBg(palette.cardSoft, 11f)
            setPadding(dpToPx(7f), dpToPx(1f), dpToPx(7f), dpToPx(3f))
            setOnClickListener {
                when (idx) {
                    0 -> showNotiPreview = false
                    1 -> showWidePreview = false
                    else -> showTallPreview = false
                }
                saveData()
                buildHomeDashboard()
            }
        }, FrameLayout.LayoutParams(dpToPx(26f), dpToPx(26f)).apply {
            gravity = Gravity.TOP or Gravity.END
            topMargin = dpToPx(8f)
            rightMargin = dpToPx(10f)
        })
        // 挂进第一屏（夹在「预览」开关行之后）。之前把主视觉从函数里挪走时，
        // 顺手把这句挂载一起删了 —— 预览卡建出来却没有容器，点开关自然没反应。
        homeSlotViews[0].addView(wrap, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dpToPx(10f) })

    }

    /**
     * 状态卡迷你预览：按当前配色真实搭一个缩小版，
     * 比画死图省事，换主题色也不用重做。
     */
    private fun statusThumb(style: Int): View {
        val box = FrameLayout(this)
        val card = when (style) {
            STYLE_STRIP -> LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dpToPx(8f), dpToPx(6f), dpToPx(8f), dpToPx(6f))
                background = roundedBg(palette.card, 10f)
                addView(View(this@MainActivity).apply {
                    background = roundedBg(palette.accent, 20f)
                }, LinearLayout.LayoutParams(dpToPx(7f), dpToPx(7f)))
                addView(TextView(this@MainActivity).apply {
                    text = "运行中"
                    textSize = 9f
                    setTextColor(palette.textPrimary)
                    setPadding(dpToPx(5f), 0, 0, 0)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(TextView(this@MainActivity).apply {
                    text = "23 次"
                    textSize = 10f
                    setTextColor(palette.textPrimary)
                })
            }
            STYLE_BUTTON -> FrameLayout(this).apply {
                addView(View(this@MainActivity).apply {
                    background = roundedBg(palette.accent, 30f)
                }, FrameLayout.LayoutParams(dpToPx(38f), dpToPx(38f)))
            }
            else -> LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dpToPx(9f), dpToPx(8f), dpToPx(9f), dpToPx(8f))
                background = roundedBg(palette.card, 10f)
                addView(TextView(this@MainActivity).apply {
                    text = "● 运行中"
                    textSize = 9f
                    setTextColor(palette.accent)
                })
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dpToPx(5f), 0, 0)
                    listOf("#07C160", "#1677FF", "#E24B4A", "#FAC775").forEach { c ->
                        addView(View(this@MainActivity).apply {
                            background = roundedBg(Color.parseColor(c), 4f)
                        }, LinearLayout.LayoutParams(dpToPx(14f), dpToPx(14f)).apply {
                            rightMargin = dpToPx(3f)
                        })
                    }
                })
                addView(TextView(this@MainActivity).apply {
                    text = "今日 23 次"
                    textSize = 8f
                    setTextColor(palette.textTertiary)
                    setPadding(0, dpToPx(4f), 0, 0)
                })
            }
        }
        // 统一外框：三张缩略图高度不一致会把下面的文字顶得参差不齐
        box.layoutParams = LinearLayout.LayoutParams(dpToPx(112f), dpToPx(62f))
        box.addView(card, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.CENTER })
        return box
    }

    /** 形态 + 位置合并成一个菜单：上面选形态（带缩略图），下面选位置 */
    private fun showStatusStyleDialog() {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(16f), dpToPx(12f), dpToPx(16f), dpToPx(8f))
        }

        wrap.addView(TextView(this).apply {
            text = "形态"
            textSize = 12f
            setTextColor(palette.textSecondary)
            setPadding(0, 0, 0, dpToPx(6f))
        })

        // 三排竖着放：横向三列太挤，缩略图看不清，一行一个反而铺得开
        val picks = arrayOf("完整卡片", "细条", "仅按钮")
        for (i in picks.indices) {
            val on = i == statusStyle
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dpToPx(10f), dpToPx(10f), dpToPx(10f), dpToPx(10f))
                background = if (on) roundedBg(palette.accentSoft, 12f) else null
                addView(statusThumb(i), LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dpToPx(62f)
                ))
                val labelBox = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dpToPx(14f), 0, 0, 0)
                }
                labelBox.addView(TextView(this@MainActivity).apply {
                    text = picks[i]
                    textSize = 13f
                    setTextColor(if (on) palette.accent else palette.textPrimary)
                    setTypeface(null, if (on) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                })
                labelBox.addView(TextView(this@MainActivity).apply {
                    text = when (i) {
                        0 -> "显示状态点 + 一排应用图标 + 今日次数"
                        1 -> "只有一条横条：状态 + 次数"
                        else -> "只有一个圆形按钮，点开进 App"
                    }
                    textSize = 11f
                    setTextColor(palette.textSecondary)
                    setPadding(0, dpToPx(3f), 0, 0)
                })
                addView(labelBox, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                if (on) {
                    addView(TextView(this@MainActivity).apply {
                        text = "✓"
                        textSize = 14f
                        setTextColor(palette.accent)
                    })
                }
                setOnClickListener {
                    if (i != statusStyle) {
                        getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
                            .edit().putInt("status_style", i).apply()
                    }
                    statusDialog?.dismiss()
                    recreateKeepingPage()
                }
            }
            wrap.addView(cell, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dpToPx(6f) })
        }

        wrap.addView(TextView(this).apply {
            text = "位置"
            textSize = 12f
            setTextColor(palette.textSecondary)
            setPadding(0, dpToPx(14f), 0, dpToPx(6f))
        })
        wrap.addView(
            segmentControl(
                listOf("顶部", "底部"),
                if (statusPosition == STATUS_BOTTOM) 1 else 0
            ) { which ->
                statusPosition = if (which == 1) STATUS_BOTTOM else STATUS_TOP
                saveData()
                // 滑块滑完再收弹窗重建，不然这点动画直接被拆掉
                afterJelly {
                    statusDialog?.dismiss()
                    recreateKeepingPage()
                }
            }
        )

        statusDialog = newDialog()
            .setTitle("状态卡")
            .setView(wrap)
            .setNegativeButton("取消", null)
            .create()
        statusDialog?.show()
    }

    // ---------- 曲线时间刻度 ----------

    /** 最近 days 天的刻度：首尾 + 三个等分点 */
    private fun axisLabelsForDays(days: Int): List<String> {
        val n = days.coerceAtLeast(2)
        val last = n - 1
        val today = java.time.LocalDate.now()
        val fmt = java.time.format.DateTimeFormatter.ofPattern("MM/dd")
        // seriesDaily 是「最早 → 今天」，刻度也必须从左到右同向
        return listOf(last, last * 3 / 4, last / 2, last / 4, 0).map { ago ->
            if (ago == 0) "今天" else today.minusDays(ago.toLong()).format(fmt)
        }
    }

    /** 状态卡三种形态：完整卡片 / 细条 / 仅圆形按钮；位置由调用方决定 */
    private fun buildStatusView(): View {
        tvStatus = TextView(this).apply {
            text = "● 已停止"
            textSize = if (statusStyle == STYLE_STRIP) 12f else 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        tvStatusSub = TextView(this).apply {
            text = "0 个应用 · 今日打开 0 次"
            textSize = 11f
            setTextColor(palette.textSecondary)
            setPadding(0, if (statusStyle == STYLE_STRIP) dpToPx(2f) else dpToPx(5f), 0, 0)
        }
        btnPower = TextView(this).apply {
            text = "▶"
            gravity = Gravity.CENTER
            setTextColor(palette.accent)
            setOnClickListener { toggleService() }
        }

        when (statusStyle) {
            STYLE_STRIP -> {
                val strip = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dpToPx(14f), dpToPx(8f), dpToPx(8f), dpToPx(8f))
                    // 悬浮条要压得住底下的滚动内容，透明度跟底部导航一样提到接近不透明
                    // （glassify 把 card 降到半透明，裸用会透出底下文字）
                    // 去框：只保留状态文字与操作按钮，不再有白底+描边（它是全屏唯一还剩卡片框的东西）
                    background = null
                }
                val text = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                text.addView(tvStatus)
                text.addView(tvStatusSub)
                strip.addView(text, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                btnPower.textSize = 14f
                btnPower.background = roundedBg(palette.accentSoft, 18f)
                strip.addView(btnPower, LinearLayout.LayoutParams(dpToPx(36f), dpToPx(36f)))
                return strip
            }
            STYLE_BUTTON -> {
                val host = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.END or Gravity.CENTER_VERTICAL
                }
                // 状态文字保留但不显示，否则 updateStatus() 里的空判会直接返回
                tvStatus.visibility = View.GONE
                tvStatusSub.visibility = View.GONE
                host.addView(tvStatus)
                host.addView(tvStatusSub)
                btnPower.textSize = 18f
                btnPower.background = roundedBg(palette.accent, 28f)
                btnPower.elevation = dpToPx(4f).toFloat()
                host.addView(btnPower, LinearLayout.LayoutParams(dpToPx(52f), dpToPx(52f)))
                return host
            }
            else -> {
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dpToPx(18f), dpToPx(16f), dpToPx(14f), dpToPx(16f))
                    // 底部悬浮时和细条同款补偿：接近不透明+描边，压得住底下滚动内容；
                    // 置顶随页滚动时保持毛玻璃透底，属原设计
                    // 去描边：描边是"卡片框"的最后一点残影。
                    // 悬浮时留一层很淡的底色压住底下文字（否则字会透），但不再画边线。
                    background = if (UiTweaks.statusLink) {
                        roundedGlass(alphaOf(palette.card, if (statusPosition == STATUS_BOTTOM) 0xE6 else 0xC0),
                            UiTweaks.capsuleRadiusFor(22f))
                    } else if (statusPosition == STATUS_BOTTOM)
                        glassCard(22f)
                    else null
                }
                val text = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                text.addView(tvStatus)
                text.addView(tvStatusSub)
                card.addView(text, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                btnPower.textSize = 20f
                btnPower.background = roundedGlass(palette.accentSoft, 23f)
                card.addView(btnPower, LinearLayout.LayoutParams(dpToPx(46f), dpToPx(46f)))
                return card
            }
        }
    }

    /**
     * 可折叠卡片：标题行点一下收起/展开，状态记在 prefs 里。
     * 内容区做高度动画，展开收起不会「啪」地跳。
     */
    private fun collapsibleCard(
        title: String,
        key: String,
        defaultCollapsed: Boolean,
        onTitleTap: (() -> Unit)? = null,
        content: View
    ): LinearLayout {
        val prefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        var collapsed = prefs.getBoolean("fold_$key", defaultCollapsed)

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // 恢复玻璃卡片面：上下风格统一（下半导航/状态卡已是玻璃，上半内容区也要有「面」）
            // 否则上下割裂——上面扁平、下面玻璃，两种视觉语言打架。
            setPadding(dpToPx(16f), dpToPx(14f), dpToPx(16f), dpToPx(16f))
            background = glassCard(20f)
            // 玻璃卡片自带「顶/左高光棱」，不再需要顶部细线分隔
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dpToPx(48f)
        }
        val titleView = TextView(this).apply {
            text = title
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(palette.textPrimary)
        }
        head.addView(titleView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val arrow = TextView(this).apply {
            text = if (collapsed) "⌄" else "⌃"
            textSize = 15f
            setTextColor(palette.textSecondary)
            setPadding(dpToPx(6f), 0, 0, 0)
        }
        head.addView(arrow)
        fun syncFoldA11y() {
            head.contentDescription = "$title，" + if (collapsed) "已收起，点按展开" else "已展开，点按收起"
        }
        syncFoldA11y()

        head.setOnClickListener {
            collapsed = !collapsed
            prefs.edit().putBoolean("fold_$key", collapsed).apply()
            arrow.text = if (collapsed) "⌄" else "⌃"
            syncFoldA11y()
            toggleFold(content, collapsed)
            if (!collapsed) onTitleTap?.invoke()
        }
        card.addView(head)
        card.addView(content)

        if (collapsed) content.visibility = View.GONE
        return card
    }

    /** 折叠动画：先量出自然高度再过渡，避免直接 GONE 造成跳动 */
    private fun toggleFold(target: View, toCollapsed: Boolean) {
        if (toCollapsed) {
            val h = target.height.takeIf { it > 0 } ?: run {
                target.visibility = View.GONE
                return
            }
            val lp = target.layoutParams
            val params = (lp as? LinearLayout.LayoutParams) ?: LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, h
            )
            val anim = android.animation.ValueAnimator.ofInt(h, 0).apply {
                duration = 180
                addUpdateListener { a ->
                    params.height = a.animatedValue as Int
                    target.layoutParams = params
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        params.height = LinearLayout.LayoutParams.WRAP_CONTENT
                        target.layoutParams = params
                        target.visibility = View.GONE
                    }
                })
            }
            target.visibility = View.VISIBLE
            anim.start()
        } else {
            target.visibility = View.VISIBLE
            // 用父容器实际内容宽度量：之前拿整屏宽（没扣卡片左右 padding）会量矮、展开末帧跳一下
            val parent = target.parent as? View
            val boxWidth = if (parent != null && parent.width > 0) {
                (parent.width - parent.paddingLeft - parent.paddingRight).coerceAtLeast(1)
            } else if (::rootFrame.isInitialized && rootFrame.width > 0) {
                rootFrame.width - dpToPx(32f)
            } else resources.displayMetrics.widthPixels
            target.animate().cancel()
            target.measure(
                View.MeasureSpec.makeMeasureSpec(boxWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            val targetH = target.measuredHeight
            // 展开方向改成「从上方滑下来」：
            // 高度一次到位，靠 translationY 从 -h 回到 0 制造下滑感。
            // 预览卡贴在页面顶部，内容从下面往外长的话手指要往下够。
            val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, targetH)
            target.layoutParams = params
            target.translationY = -targetH.toFloat()
            target.alpha = 0f
            target.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(190)
                .withEndAction {
                    params.height = LinearLayout.LayoutParams.WRAP_CONTENT
                    target.layoutParams = params
                    target.translationY = 0f
                }
                .start()
        }
    }

    private fun buildHomeDashboard() {
        // 只清两页容器；homePage 本身装着 homePager，不能整体 removeAllViews
        homeSlotViews.forEach { it.removeAllViews() }

        val statusView = buildStatusView()
        val useAccentControls = isClearFamily
        val controlTrack = if (useAccentControls) {
            alphaOf(
                mixColor(if (palette.isDark) palette.bg else Color.WHITE, palette.accent,
                    if (palette.isDark) 0.13f else 0.055f),
                if (palette.isDark) 0xE6 else 0xAA
            )
        } else palette.track
        val controlThumb = if (useAccentControls) {
            alphaOf(
                mixColor(if (palette.isDark) palette.card else Color.WHITE, palette.accent,
                    if (palette.isDark) 0.10f else 0.02f),
                if (palette.isDark) 0xE6 else 0xF5
            )
        } else palette.card

        segRanges = JellySegments(this).apply {
            labels = listOf("今日", "8 小时", "7 天", "一个月", "全部")
            equalWeights = true
            outerPadDp = 4f
            trackColor = controlTrack
            trackRadiusDp = 18f
            thumbColor = controlThumb
            thumbRadiusDp = 14f
            textColorOn = palette.textPrimary
            textColorOff = palette.textSecondary
            boldOn = true
            setSelectionImmediate(rangeToSegIndex(chartRange))
            onPickChanged = { which ->
                chartRange = segIndexToRange(which)
                barsLimit = 8
                rankExpanded = false
                setSelection(which)
                if (::segChartRange.isInitialized) segChartRange.setSelection(which)
                updateDashboard()
            }
        }
        // 全局唯一的一份「来源」：首屏总览、趋势、排行都跟着它走
        segSource = JellySegments(this).apply {
            labels = listOf("合计", "通知栏", "桌面")
            equalWeights = true
            outerPadDp = 4f
            textSizeSp = 12.5f
            trackColor = controlTrack
            trackRadiusDp = 17f
            thumbColor = controlThumb
            thumbRadiusDp = 13f
            textColorOn = palette.textPrimary
            textColorOff = palette.textSecondary
            boldOn = true
            setSelectionImmediate(statSource)
            onPickChanged = { which ->
                statSource = which
                barsLimit = 8
                setSelection(which)
                if (::segSource2.isInitialized) segSource2.setSelection(which)
                updateDashboard()
            }
        }
        // 第二屏顶部同一份来源筛选：滑到趋势/排行时不用再划回首屏去换「合计/通知栏/桌面」
        segSource2 = JellySegments(this).apply {
            labels = listOf("合计", "通知栏", "桌面")
            equalWeights = true
            outerPadDp = 4f
            textSizeSp = 12.5f
            trackColor = controlTrack
            trackRadiusDp = 17f
            thumbColor = controlThumb
            thumbRadiusDp = 13f
            textColorOn = palette.textPrimary
            textColorOff = palette.textSecondary
            boldOn = true
            setSelectionImmediate(statSource)
            onPickChanged = { which ->
                statSource = which
                barsLimit = 8
                setSelection(which)
                if (::segSource.isInitialized) segSource.setSelection(which)
                updateDashboard()
            }
        }

        // ---------- 首屏：今日概览 ----------
        val hero = homeSlotViews[0]
        hero.setPadding(40, dpToPx(20f), 40, 0)

        // app-craft-clear：顶部日期胶囊 + 右侧运行态胶囊、问候与「今天」大标题
        if (isClearFamily) {
            val nowCal = java.util.Calendar.getInstance()
            val week = arrayOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")
            val dateText = "${nowCal.get(java.util.Calendar.MONTH) + 1}月" +
                "${nowCal.get(java.util.Calendar.DAY_OF_MONTH)}日 ${week[nowCal.get(java.util.Calendar.DAY_OF_WEEK) - 1]}"
            val hour = nowCal.get(java.util.Calendar.HOUR_OF_DAY)
            val greeting = when { hour < 12 -> "上午好"; hour < 18 -> "下午好"; else -> "晚上好" }
            val pillTint = if (palette.isDark) mixColor(palette.bg, palette.accent, 0.09f)
                else mixColor(Color.WHITE, palette.accent, 0.035f)
            val pillBg = alphaOf(pillTint, if (palette.isDark) 0xC7 else 0xBD)

            val headerRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val datePill = TextView(this).apply {
                text = dateText
                textSize = 12.5f
                setTextColor(palette.textPrimary)
                setTypeface(null, android.graphics.Typeface.BOLD)
                background = roundedBg(pillBg, 18f)
                setPadding(dpToPx(14f), dpToPx(7f), dpToPx(14f), dpToPx(8f))
            }
            headerRow.addView(datePill, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            headerRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            hero.addView(headerRow, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))

            hero.addView(TextView(this).apply {
                text = greeting
                textSize = 12.5f
                setTextColor(palette.textSecondary)
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpToPx(18f) })
            hero.addView(TextView(this).apply {
                text = "今天"
                textSize = 28f
                setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD))
                letterSpacing = -0.02f
                setTextColor(palette.textPrimary)
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dpToPx(14f) })
        }
        val heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(20f), dpToPx(18f), dpToPx(20f), dpToPx(18f))
            background = when {
                isProStyle -> ProGlassDrawable(
                    dpToPx(UiTweaks.radiusFor(26f)).toFloat(), palette.isDark,
                    heroTint = palette.accent, strokePx = UiTweaks.cardStrokePx
                )
                isClearFamily -> ClearHeroDrawable(
                    dpToPx(UiTweaks.radiusFor(24f)).toFloat(), palette.isDark, palette.accent, UiTweaks.cardStrokePx
                )
                else -> glassCard(24f)
            }
        }
        if (isProStyle) applyCardShadow(heroCard, 14f, palette.accent)
        else if (isClearFamily) applyCardShadow(heroCard, 4f, palette.accent)

        tvHeroLabel = TextView(this).apply {
            text = UsageStats.heroLabelOf(chartRange)
            textSize = 13f
            setTextColor(palette.textSecondary)
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        heroCard.addView(tvHeroLabel)

        val heroNumberRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
        }
        tvHeroNumber = TextView(this).apply {
            text = "0"
            textSize = 62f
            setTypeface(UiTweaks.numberTypeface())
            fontFeatureSettings = "tnum"
            letterSpacing = -0.04f
            translationX = -dpToPx(2f).toFloat() // V5C：大数字左拉 2px 抵消字形侧边留白
            setTextColor(palette.textPrimary)
        }
        tvHeroUnit = TextView(this).apply {
            text = "次"
            textSize = 16f
            setTextColor(palette.textSecondary)
            setPadding(dpToPx(6f), 0, 0, dpToPx(14f))
        }
        tvHeroDelta = TextView(this).apply {
            text = ""
            textSize = 13f
            setTextColor(palette.textSecondary)
            setPadding(dpToPx(14f), 0, 0, dpToPx(14f))
        }
        heroNumberRow.addView(tvHeroNumber)
        heroNumberRow.addView(tvHeroUnit)
        heroNumberRow.addView(tvHeroDelta)
        heroCard.addView(heroNumberRow)

        heroCard.addView(View(this).apply {
            setBackgroundColor(alphaOf(palette.textPrimary, 0x1A))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(1f))
            .apply { topMargin = dpToPx(4f); bottomMargin = dpToPx(12f) })

        tvHeroMeta = TextView(this).apply {
            text = ""
            textSize = 13f
            setTextColor(palette.textSecondary)
        }
        heroCard.addView(tvHeroMeta)
        hero.addView(
            heroCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )

        // 筛选移到首屏可见处，不再藏到第二屏
        hero.addView(
            segRanges,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(46f))
                .apply { topMargin = dpToPx(16f) }
        )
        hero.addView(
            segSource,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(42f))
                .apply { topMargin = dpToPx(8f) }
        )

        // 首屏核心：最常用的 App（带图标、次数、占比条，比读环形图更快）
        val topCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(16f), dpToPx(14f), dpToPx(16f), dpToPx(10f))
            background = glassCard(20f)
        }
        val topHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dpToPx(4f))
        }
        tvTopTitle = TextView(this).apply {
            text = "最常用的 App · 今日"
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(palette.textSecondary)
        }
        topHead.addView(tvTopTitle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        tvTopTotal = TextView(this).apply {
            text = ""
            textSize = 12f
            setTextColor(palette.textSecondary)
            if (UiTweaks.digitsMono) {
                setTypeface(android.graphics.Typeface.MONOSPACE)
                fontFeatureSettings = "tnum"
            }
        }
        topHead.addView(tvTopTotal)
        topCard.addView(topHead)
        topAppsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        topCard.addView(topAppsBox)
        tvTopMore = TextView(this).apply {
            text = "上滑看趋势与完整排行 ↓"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(palette.textSecondary)
            setPadding(0, dpToPx(10f), 0, dpToPx(2f))
            setOnClickListener { homePager.setCurrentItem(1, true) }
        }
        topCard.addView(tvTopMore)
        applyCardShadow(topCard, if (isProStyle) 9f else 4f, palette.accent)
        hero.addView(
            topCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dpToPx(16f) }
        )

        // ---------- 第二屏：趋势 + 完整排行 ----------
        val chartCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(18f), dpToPx(16f), dpToPx(18f), dpToPx(12f))
            background = glassCard(20f)
        }
        applyCardShadow(chartCard, if (isProStyle) 8f else 4f, palette.accent)
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tvChartTitle = TextView(this).apply {
            text = "打开次数"
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(palette.textPrimary)
            setOnClickListener {
                if (selectedPkg != null) selectAppForChart(null)
            }
        }
        titleRow.addView(tvChartTitle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        tvChartScope = TextView(this).apply {
            textSize = 12f
            setTextColor(palette.textSecondary)
        }
        titleRow.addView(tvChartScope)
        chartCard.addView(titleRow)

        // 时间档切换：和首屏那条同款（今日/8 小时/7 天/一个月/全部），两条双向同步；
        // 放第二屏最下面（按应用排名之后），不塞进折线图卡片里
        segChartRange = JellySegments(this).apply {
            labels = listOf("今日", "8 小时", "7 天", "一个月", "全部")
            equalWeights = true
            outerPadDp = 4f
            vPadDp = 8f
            textSizeSp = 12f
            trackColor = controlTrack
            trackRadiusDp = 18f
            thumbColor = controlThumb
            thumbRadiusDp = 14f
            thumbStrokeColor = palette.divider
            textColorOn = palette.textPrimary
            textColorOff = palette.textSecondary
            boldOn = true
            setSelectionImmediate(rangeToSegIndex(chartRange))
            onPickChanged = { which ->
                chartRange = segIndexToRange(which)
                barsLimit = 8
                rankExpanded = false
                setSelection(which)
                if (::segRanges.isInitialized) segRanges.setSelection(which)
                updateDashboard()
            }
        }
        chartView = UsageChartView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(124f))
            setColors(palette.accent, palette.accentSoft, palette.textSecondary)
        }
        chartCard.addView(chartView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(124f)
        ).apply { topMargin = dpToPx(6f) })

        barBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpToPx(4f), 0, dpToPx(2f))
        }
        val barCardInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(barBox)
        }
        val barCardLocal = collapsibleCard(
            title = "按应用排名",
            key = "bars",
            defaultCollapsed = false,
            content = barCardInner
        )
        barCard = barCardLocal

        // 第二屏顶部：来源筛选（合计 / 通知栏 / 桌面），与首屏双向同步
        homeSlotViews[1].addView(
            segSource2,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(42f))
                .apply { bottomMargin = dpToPx(12f) }
        )
        homeSlotViews[1].addView(
            chartCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dpToPx(12f) }
        )
        homeSlotViews[1].addView(
            barCardLocal,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        // 时间档切换放到第二屏最下面（按应用排名之后），和图表卡片分开
        homeSlotViews[1].addView(
            segChartRange,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(42f))
                .apply { topMargin = dpToPx(18f) }
        )

        // 状态卡：Clear 用顶部左侧日期/右侧状态胶囊承载；其它主题沿用原状态卡设置
        val statusParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dpToPx(4f) }
        if (isClearFamily) {
            statusFloat.removeAllViews()
            statusFloat.visibility = View.GONE
        } else if (statusPosition == STATUS_TOP) {
            homeSlotViews[0].addView(statusView, 0, statusParams)
        } else {
            statusFloat.removeAllViews()
            statusFloat.addView(
                statusView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
            statusFloat.visibility = View.VISIBLE
        }

        homePager.adapter?.notifyDataSetChanged()
        val targetItem = (if (restoreHomeItem >= 0) restoreHomeItem else homePager.currentItem)
            .coerceIn(0, homeSlotViews.lastIndex)
        homePager.post {
            homePager.setCurrentItem(targetItem, false)
            restoreHomeItem = -1
        }
        updateSegments()
        updateStatus()
        updateDashboard()
        updateNav(homePage)
    }

    /**
     * 进度条被页面横滑手势抢事件的老毛病的解药：
     * 按下就通知所有父容器别拦截，松手再放开。
     */
    private fun disallowParentIntercept(seek: SeekBar) {
        trackSeekBar(seek)
        seek.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN,
                android.view.MotionEvent.ACTION_MOVE ->
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL ->
                    v.parent?.requestDisallowInterceptTouchEvent(false)
            }
            false   // 不消费事件，交给 SeekBar 自己处理
        }
    }

    /** 档位条的下标 ↔ chartRange（顺序：今日 / 8 小时 / 7 天 / 一个月 / 全部） */
    private fun segIndexToRange(i: Int): Int = when (i) {
        0 -> 0
        1 -> 5
        2 -> 1
        3 -> 2
        else -> 3
    }

    private fun rangeToSegIndex(r: Int): Int = when (r) {
        0 -> 0
        5 -> 1
        1 -> 2
        2 -> 3
        else -> 4
    }

    /** 来源切换的下标 ↔ 数据层来源标记（合计 / 通知栏 / 桌面） */
    private fun segIndexToSource(i: Int): String? = when (i) {
        1 -> "n"
        2 -> "w"
        else -> null
    }

    private fun sourceLabel(i: Int): String = when (i) {
        1 -> "通知栏"
        2 -> "桌面"
        else -> "合计"
    }

    private fun sourceToSegIndex(src: String?): Int = when (src) {
        "n" -> 1
        "w" -> 2
        else -> 0
    }

    private fun updateSegments() {
        if (::segRanges.isInitialized) segRanges.setSelection(rangeToSegIndex(chartRange))
        if (::segChartRange.isInitialized) segChartRange.setSelection(rangeToSegIndex(chartRange))
        if (::segSource.isInitialized) segSource.setSelection(statSource.coerceIn(0, 2))
        if (::segSource2.isInitialized) segSource2.setSelection(statSource.coerceIn(0, 2))
    }

    private fun updateNav(page: View) {
        if (!::navTabs.isInitialized) return
        val active = when (page) {
            homePage -> 0
            appsPage -> 1
            desktopPage -> 2
            settingsPage, aboutPage, guidePage, tweaksPage -> 3
            else -> 0
        }
        // 用带滑块动画的 setSelection：页面在横滑，导航上的滑块也要滑过去才有呼应。
        // 之前用的是 setSelectionImmediate（瞬时跳），页面动、滑块瞬移，看着是两件事。
        navTabs.setSelection(active)
    }

    private fun toggleService() {
        if (NotifyCore.isNotificationAlive(this)) {
            NotifyCore.setStoppedByUser(this, true)
            NotifyCore.cancelWatchdog(this)
            stopService(Intent(this, QuickService::class.java))
            getSystemService(NotificationManager::class.java).cancel(NotifyCore.NOTIFICATION_ID)
            Toast.makeText(this, "通知服务已停止", Toast.LENGTH_SHORT).show()
        } else {
            NotifyCore.setStoppedByUser(this, false)
            NotifyCore.startService(this)
            NotifyCore.scheduleWatchdog(this)
            Toast.makeText(this, "已开启通知服务", Toast.LENGTH_SHORT).show()
            scheduleServiceStateRefresh()
        }
        updateStatus()
        updateDashboard()
    }

    private fun todayOpenCount(): Int =
        NotifyCore.countSince(this, NotifyCore.dayStart(System.currentTimeMillis()))

    private fun yesterdayOpenCount(): Int {
        val start = NotifyCore.dayStart(System.currentTimeMillis())
        return NotifyCore.countSince(this, start - 86_400_000L) - NotifyCore.countSince(this, start)
    }

    private fun updateDashboard() {
        if (!::chartView.isInitialized) return
        val src = segIndexToSource(statSource)
        val daily = NotifyCore.dailySnapshot(this)
        val hourly = NotifyCore.hourlySnapshot(this)
        // 总览永远看全量应用；只有折线可以聚焦到单个应用
        val overall = UsageStats.query(daily, hourly, chartRange, src)
        val focused = selectedPkg?.let {
            UsageStats.query(daily, hourly, chartRange, src, focusPkg = it)
        }
        val trend = focused ?: overall
        val rangeName = UsageStats.labelOf(chartRange)

        tvHeroLabel.text = UsageStats.heroLabelOf(chartRange)
        tvHeroNumber.text = overall.total.toString()
        tvHeroDelta.text = if (chartRange == UsageStats.RANGE_TODAY) {
            UsageStats.comparisonText(overall.total, overall.previousTotal ?: 0)
        } else ""
        tvHeroDelta.visibility = if (tvHeroDelta.text.isNullOrEmpty()) View.GONE else View.VISIBLE
        tvHeroMeta.text = when (chartRange) {
            UsageStats.RANGE_TODAY -> "今天共打开 ${overall.activeApps} 个应用"
            UsageStats.RANGE_8H -> "近 8 小时用到 ${overall.activeApps} 个应用"
            else -> "${rangeName}用到 ${overall.activeApps} 个应用"
        }

        tvTopTitle.text = "最常用的 App · $rangeName"
        tvTopTotal.text = "${sourceLabel(statSource)} · 共 ${overall.total} 次"

        val focusName = selectedPkg?.let { appLabelOf(it) }
        tvChartTitle?.text = if (focusName == null) "打开次数" else "打开次数 · $focusName"
        tvChartTitle?.contentDescription =
            if (focusName == null) "打开次数" else "正在查看 $focusName 的打开次数，点标题回到全部应用"
        tvChartScope.text = "$rangeName · ${sourceLabel(statSource)}"
        chartView.setData(trend.series, trend.labels)
        renderTopApps(overall.perApp)
        updateRank(overall.perApp)
    }

    /**
     * 点柱状某一行 → 二级菜单：这个应用最近一天 / 一周 / 一月的打开情况。
     *
     * 弹窗里能切档位，列表跟着变；底部还能跳到折线看趋势。
     */
    private fun showAppRecordsDialog(pkg: String) {
        val ctx = this
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(20f), dpToPx(6f), dpToPx(20f), 0)
        }

        val title = TextView(ctx).apply {
            text = appLabelOf(pkg)
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(palette.textPrimary)
            setPadding(0, 0, 0, dpToPx(10f))
        }
        box.addView(title)

        // 档位：一天 / 一周 / 一月
        val chipRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dpToPx(8f))
        }
        val chipLabels = arrayOf("今日", "近 7 天", "近 30 天")
        val chipRanges = intArrayOf(
            UsageStats.RANGE_TODAY, UsageStats.RANGE_7D, UsageStats.RANGE_30D
        )
        val chips = ArrayList<TextView>(3)
        var current = 0

        val summary = TextView(ctx).apply {
            textSize = 12f
            setTextColor(palette.textSecondary)
            setPadding(0, 0, 0, dpToPx(6f))
        }
        val listBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        fun render() {
            for ((i, chip) in chips.withIndex()) {
                val on = i == current
                chip.setTextColor(if (on) palette.accent else palette.textTertiary)
                chip.background = if (on) roundedBg(palette.accentSoft, 12f) else null
                chip.setTypeface(null, if (on) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            }
            val snapshot = UsageStats.query(
                NotifyCore.dailySnapshot(ctx), NotifyCore.hourlySnapshot(ctx),
                chipRanges[current], src = null, focusPkg = pkg
            )
            val rows = NotifyCore.getOpenRecordsWithSource(ctx)
                .filter { it.first == pkg }
                .filter { rec ->
                    val recDay = NotifyCore.dayKey(rec.second)
                    val today = java.time.LocalDate.now()
                    val keepDays = when (chipRanges[current]) {
                        UsageStats.RANGE_7D -> 6
                        UsageStats.RANGE_30D -> 29
                        else -> 0
                    }
                    recDay >= today.minusDays(keepDays.toLong()).toString().replace("-", "")
                }
                .sortedByDescending { it.second }
            summary.text = if (rows.size < snapshot.total) {
                "这段时间打开 ${snapshot.total} 次 · 下面列出最近保留的 ${rows.size} 条明细"
            } else {
                "这段时间打开 ${snapshot.total} 次"
            }
            listBox.removeAllViews()
            if (rows.isEmpty()) {
                listBox.addView(TextView(ctx).apply {
                    text = "这段时间没有打开过"
                    textSize = 12f
                    setTextColor(palette.textTertiary)
                    setPadding(0, dpToPx(8f), 0, dpToPx(8f))
                })
                return
            }
            val fmt = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.getDefault())
            // 不截断，交给外层 ScrollView 滚
            for (r in rows) {
                val row = TextView(ctx).apply {
                    val src = when (r.third) {
                        NotifyCore.SRC_NOTIFY -> "通知栏"
                        NotifyCore.SRC_WIDGET -> "桌面"
                        else -> "未知"
                    }
                    text = fmt.format(java.util.Date(r.second)) + "    · " + src
                    textSize = 12f
                    setTextColor(palette.textSecondary)
                    setPadding(0, dpToPx(5f), 0, dpToPx(5f))
                }
                listBox.addView(row)
            }

        }

        for (i in chipLabels.indices) {
            val chip = TextView(ctx).apply {
                text = chipLabels[i]
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(dpToPx(10f), dpToPx(5f), dpToPx(10f), dpToPx(5f))
                setOnClickListener {
                    current = i
                    render()
                }
            }
            chips.add(chip)
            chipRow.addView(chip, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dpToPx(8f) })
        }
        box.addView(chipRow)
        box.addView(summary)
        // 记录可能几十上百条，给个固定高度的滚动区，手指一划就能看完
        box.addView(ScrollView(ctx).apply {
            addView(listBox)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(280f)
            )
        })
        render()

        androidx.appcompat.app.AlertDialog.Builder(ctx)
            .setTitle("打开情况")
            .setView(box)
            .setPositiveButton("看趋势") { _, _ -> selectAppForChart(pkg) }
            .setNegativeButton("关闭", null)
            .show()
    }

    /**
     * 让折线图聚焦到某个应用（传 null 回到全部）。
     * 排行详情弹窗的「看趋势」等入口调用；传 null 恢复全量趋势。
     */
    private fun selectAppForChart(pkg: String?) {
        selectedPkg = pkg
        tvChartTitle?.text = if (pkg == null) {
            "打开次数"
        } else {
            val name = try {
                packageManager.getApplicationLabel(
                    packageManager.getApplicationInfo(pkg, 0)
                ).toString()
            } catch (e: Exception) {
                pkg
            }
            "打开次数 · $name"
        }
        updateDashboard()
        Toast.makeText(
            this,
            if (pkg == null) "已回到全部应用" else "已聚焦该应用的趋势；点折线卡标题回到全部",
            Toast.LENGTH_SHORT
        ).show()
    }

    /**
     * 环形图取色：同色系明度渐变，不再打散色相。
     * 六种高饱和色同场竞技会让每一块都在抢注意力（"吵"的来源）；
     * 改成主题色的深浅阶梯后，最大扇区天然最重、其余逐级退后，主角自己就浮出来了。
     * 明度每档差 ≥15%，浅档仍能靠图例色点区分。
     */
    private fun donutColors(count: Int): List<Int> {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(palette.accent, hsv)
        val out = ArrayList<Int>(count)
        for (i in 0 until count) {
            val step = if (count <= 1) 0f else i / (count - 1).toFloat()
            // 饱和度降 45%、明度降 38%，色相锁死
            // 每档明度差拉到 28%，最浅档不低于 0.42 —— 否则图例色点彼此分不清
            val sat = (hsv[1] * (1f - step * 0.50f)).coerceAtLeast(0.18f)
            val v = (hsv[2] * (1f - step * 0.28f)).coerceAtLeast(0.42f)
            out.add(android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], sat, v)))
        }
        return out
    }

    /** 把排行数据喂给环形图 + 图例（前 5 个单独分色，其余合并成「其他」） */
    private fun updateDonut(list: List<Pair<String, Int>>) {
        val view = donutView ?: return
        val legend = donutLegend ?: return
        legend.removeAllViews()

        updateBars(list)
        renderChartMode()

        val total = list.sumOf { it.second }
        val head = list.take(5)
        val restSum = list.drop(5).sumOf { it.second }

        val pm = packageManager
        fun nameOf(pkg: String): String = try {
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }

        // 先按占比降序排好再分色 —— 颜色按位置给（index 0 最深）时，
        // 必须让位置本身代表大小。之前直接把 head 顺序喂进去，
        // "其他 8 个"共 29% 排在末位拿了最浅色，结果是最大的块最淡、最小的块最深。
        data class Piece(val pkg: String?, val label: String, val value: Int)
        val pieces = ArrayList<Piece>(head.size + 1)
        head.forEach { pieces.add(Piece(it.first, nameOf(it.first), it.second)) }
        if (restSum > 0) pieces.add(Piece(null, "其他 ${list.size - head.size} 个", restSum))
        val ordered = pieces.sortedByDescending { it.value }

        // 扇区配色改成"每个应用用自己图标的主色"：
        // 桌面图标是绿的、扇区就是绿的，眼睛不用再回头对图例。
        // 「其他」给中性灰，不跟真实应用抢注意力。
        val colors = ArrayList<Int>(ordered.size)
        val hueSeen = HashMap<Int, Int>(8)
        ordered.forEach { piece ->
            if (piece.pkg == null) {
                colors.add(alphaOf(palette.textTertiary, 0xCC))
                return@forEach
            }
            val drawable = runCatching {
                packageManager.getApplicationIcon(piece.pkg)
            }.getOrNull()
            val base = IconColor.dominant(drawable, palette.accent)
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(base, hsv)
            val bucket = (hsv[0] / 20f).toInt()
            val times = hueSeen[bucket] ?: 0
            hueSeen[bucket] = times + 1
            colors.add(if (times == 0) base else {
                // 同色相撞车：每多一个压一档明度，保证能分开
                hsv[2] = (hsv[2] * (1f - times * 0.14f)).coerceAtLeast(0.42f)
                android.graphics.Color.HSVToColor(hsv)
            })
        }
        val slices = ArrayList<DonutChartView.Slice>(ordered.size)
        val pkgs = ArrayList<String?>(ordered.size)
        ordered.forEachIndexed { i, piece ->
            slices.add(DonutChartView.Slice(piece.value, colors[i]))
            pkgs.add(piece.pkg)
        }
        donutPkgs = pkgs

        view.setData(slices, "$total", "次")

        // 图例顺序与扇区保持一致（大的在上），色点一一对应
        ordered.forEachIndexed { i, piece ->
            val pct = if (total > 0) piece.value * 100f / total else 0f
            legend.addView(legendRow(colors[i], piece.label, piece.value, pct))
        }
    }

    /** 环形 / 柱形互斥显示 */
    /** 环形和柱形共存：两张卡都留着，各自可折叠，不再互斥 */
    private fun renderChartMode() {
        pieCard?.visibility = View.VISIBLE
        barCard?.visibility = View.VISIBLE
    }

    /** 旧占比图图例（保留组件兼容；新主页用 buildAppBarRow 排行） */
    private fun legendRow(color: Int, name: String, count: Int, pct: Float): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpToPx(3f), 0, dpToPx(3f))
        }
        row.addView(View(this).apply {
            background = roundedBg(color, 4f, alphaOf(palette.textPrimary, 0x2A))
        }, LinearLayout.LayoutParams(dpToPx(8f), dpToPx(8f)).apply { rightMargin = dpToPx(6f) })
        row.addView(TextView(this).apply {
            text = name
            textSize = 11f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(palette.textSecondary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = "$count · ${String.format(java.util.Locale.getDefault(), "%.0f", pct)}%"
            textSize = 11f
            setTextColor(palette.textSecondary)
            setPadding(dpToPx(8f), 0, 0, 0)
        })
        return row
    }

    /** 首屏「最常用的 App」前 5 条摘要：图标 + 次数 + 占比条 */
    private fun renderTopApps(list: List<Pair<String, Int>>) {
        val box = topAppsBox ?: return
        box.removeAllViews()
        if (list.isEmpty()) {
            box.addView(TextView(this).apply {
                text = "这个范围和来源下还没有打开记录"
                textSize = 13f
                setTextColor(palette.textSecondary)
                setPadding(0, dpToPx(12f), 0, dpToPx(8f))
            })
            tvTopMore?.text = "上滑看趋势 ↓"
            return
        }
        val total = list.sumOf { it.second }.coerceAtLeast(1)
        val top = list.take(5)
        val max = top.first().second.coerceAtLeast(1)
        top.forEach { item ->
            box.addView(buildAppBarRow(item, total, max))
        }
        tvTopMore?.text = if (list.size > 5) {
            "还有 ${list.size - 5} 个应用 · 上滑看完整排行与趋势 ↓"
        } else {
            "上滑看趋势与完整排行 ↓"
        }
        tvTopMore?.visibility = View.VISIBLE
    }

    /** 一行应用排行：图标、名称、次数/占比、长度按最大值的横条 */
    private fun buildAppBarRow(item: Pair<String, Int>, total: Int, max: Int): LinearLayout {
        val pm = packageManager
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpToPx(5f), 0, dpToPx(5f))
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val appIcon = try {
            AppIcons.drawable(this@MainActivity, item.first)
                ?: AppIcons.rounded(this@MainActivity, pm.getApplicationIcon(item.first), item.first)
        } catch (e: Exception) {
            null
        }
        if (appIcon != null) {
            head.addView(ImageView(this).apply {
                setImageDrawable(appIcon)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(dpToPx(22f), dpToPx(22f)).apply { rightMargin = dpToPx(8f) })
        }
        val name = appLabelOf(item.first)
        val pct = String.format(java.util.Locale.getDefault(), "%.0f", item.second * 100f / total)
        head.addView(TextView(this).apply {
            text = name
            textSize = 13f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(palette.textPrimary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(TextView(this).apply {
            text = "${item.second} 次 · $pct%"
            textSize = 12f
            setTextColor(palette.textSecondary)
            setPadding(dpToPx(8f), 0, 0, 0)
        })
        row.addView(head)
        row.contentDescription = "$name，${item.second} 次，占 $pct%"
        row.setOnClickListener { showAppRecordsDialog(item.first) }

        val barHeight = dpToPx(6f)
        val track = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = max.toFloat()
            background = roundedBg(palette.track, 4f)
        }
        track.addView(
            View(this).apply { background = roundedBg(palette.accent, 4f) },
            LinearLayout.LayoutParams(0, barHeight, item.second.toFloat())
        )
        track.addView(
            View(this),
            LinearLayout.LayoutParams(0, barHeight, (max - item.second).coerceAtLeast(0).toFloat())
        )
        row.addView(track, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, barHeight
        ).apply { topMargin = dpToPx(5f) })
        return row
    }

    /** 第二屏完整排行：默认 8 条，可展开也可收起 */
    private fun updateBars(list: List<Pair<String, Int>>) {
        val box = barBox ?: return
        box.removeAllViews()
        if (list.isEmpty()) {
            box.addView(TextView(this).apply {
                text = "这个范围和来源下还没有打开记录"
                textSize = 13f
                setTextColor(palette.textSecondary)
                setPadding(0, dpToPx(12f), 0, dpToPx(8f))
            })
            return
        }
        val total = list.sumOf { it.second }.coerceAtLeast(1)
        val max = list.first().second.coerceAtLeast(1)
        val expanded = barsLimit > 8
        val shown = if (expanded) list else list.take(minOf(barsLimit, list.size))
        shown.forEach { item ->
            box.addView(buildAppBarRow(item, total, max))
        }
        if (list.size > 8) {
            box.addView(TextView(this).apply {
                text = if (expanded) "收起" else "展开全部 ${list.size} 个"
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(palette.textSecondary)
                setPadding(0, dpToPx(10f), 0, dpToPx(4f))
                setOnClickListener {
                    barsLimit = if (expanded) 8 else Int.MAX_VALUE
                    updateBars(list)
                }
            })
        }
    }

    /** 排行卡片只负责把同一份统一查询结果画出来 */
    private fun updateRank(list: List<Pair<String, Int>>) {
        updateBars(list)
    }

    private fun showAppUsageDialog(pkg: String, label: String) {
        val base = NotifyCore.dayStart(System.currentTimeMillis())
        val today = NotifyCore.countSince(this, base, pkg)
        val week = NotifyCore.countSince(this, base - 6 * 86_400_000L, pkg)
        val month = NotifyCore.countSince(this, base - 29 * 86_400_000L, pkg)
        val all = NotifyCore.countSince(this, 0L, pkg)

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(20f), dpToPx(6f), dpToPx(20f), 0)
        }
        box.addView(TextView(this).apply {
            text = "今日 $today 次 · 7 天 $week 次"
            textSize = 13f
            setTextColor(palette.textPrimary)
        })
        box.addView(TextView(this).apply {
            text = "一个月 $month 次 · 累计 $all 次"
            textSize = 13f
            setTextColor(palette.textSecondary)
            setPadding(0, dpToPx(4f), 0, dpToPx(10f))
        })
        box.addView(UsageChartView(this).apply {
            setColors(palette.accent, palette.accentSoft, palette.textTertiary)
            setData(NotifyCore.seriesDaily(this@MainActivity, 14, pkg), axisLabelsForDays(14))
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(100f)
        ))

        newDialog()
            .setTitle(label)
            .setView(box)
            .setPositiveButton("知道了", null)
            .show()
    }

    /**
     * 找出新安装的应用：拿当前可启动列表跟 known_apps 做差集。
     * 第一次运行（known_apps 为空）时只登记、不标记，避免把现有几十个应用全标成新的。
     */
    private fun detectNewApps(): Set<String> {
        val prefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        val stored = (prefs.getString("known_apps", "") ?: "")
            .split(",").filter { it.isNotEmpty() }.toSet()
        val current = allApps.map { it.activityInfo.packageName }.toSet()

        if (stored.isEmpty()) {
            prefs.edit().putString("known_apps", current.joinToString(",")).apply()
            return emptySet()
        }
        val fresh = current - stored
        if (fresh.isNotEmpty()) {
            prefs.edit().putString("known_apps", (stored + fresh).joinToString(",")).apply()
        }
        return fresh
    }

    /** 按设置过滤：黑名单 + 可选的系统应用 */
    private fun visibleApps(forDesk: Boolean = false): List<ResolveInfo> {
        val hideSystem = if (forDesk) deskHideSystem else hideSystemApps
        return allApps.filter { app ->
            val pkg = app.activityInfo.packageName
            if (hiddenApps.contains(pkg)) return@filter false
            if (hideSystem) {
                val flags = app.activityInfo.applicationInfo.flags
                val system = flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0
                val updated = flags and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
                // 被用户更新过的系统应用（如升级过的浏览器）算普通应用，保留
                if (system && !updated) return@filter false
            }
            true
        }
    }

    /** 多选列表排序：已添加的可选择置顶 / 置底 / 保持字母序 */
    private fun sortForPicker(apps: List<ResolveInfo>, selected: Set<String>): List<ResolveInfo> {
        val pm = packageManager
        fun label(r: ResolveInfo) = r.loadLabel(pm).toString()
        // 先按用户选的排序维度排，再按「已添加的位置」做二次分组
        val byDim = when (pickerSort) {
            1 -> apps.sortedByDescending { r ->
                runCatching {
                    packageManager.getPackageInfo(r.activityInfo.packageName, 0).firstInstallTime
                }.getOrDefault(0L)
            }
            2 -> {
                val counts = NotifyCore.getOpenCounts(this)
                apps.sortedByDescending { counts[it.activityInfo.packageName] ?: 0 }
            }
            3 -> {
                // 最近用过的在前：按最后一次打开时间倒序
                val lastUsed = HashMap<String, Long>()
                for (r in NotifyCore.getOpenRecordsWithSource(this)) {
                    if ((lastUsed[r.first] ?: 0L) < r.second) lastUsed[r.first] = r.second
                }
                apps.sortedByDescending { lastUsed[it.activityInfo.packageName] ?: 0L }
            }
            else -> apps.sortedBy { label(it) }
        }
        return when (addedPosition) {
            1 -> byDim.sortedByDescending { selected.contains(it.activityInfo.packageName) }
            2 -> byDim.sortedBy { selected.contains(it.activityInfo.packageName) }
            else -> byDim.sortedByDescending { newApps.contains(it.activityInfo.packageName) }
        }
    }

    /**
     * 选择器顶部工具条：隐藏系统应用 + 列表排序。
     * 这两项原本挂在外层设置页，选应用时想改还得退出去，现在搬进来。
     */
    private fun buildPickerToolbar(forDesk: Boolean, onChanged: () -> Unit): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpToPx(4f), 0, dpToPx(8f))
        }

        val hideOn = if (forDesk) deskHideSystem else hideSystemApps
        bar.addView(TextView(this).apply {
            text = if (hideOn) "已隐藏系统" else "隐藏系统"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(if (hideOn) palette.bg else palette.textSecondary)
            background = if (hideOn) roundedBg(palette.accent, 14f) else roundedBg(palette.cardSoft, 14f)
            setPadding(dpToPx(12f), dpToPx(5f), dpToPx(12f), dpToPx(5f))
            setOnClickListener {
                if (forDesk) {
                    deskHideSystem = !deskHideSystem
                } else {
                    hideSystemApps = !hideSystemApps
                }
                saveData()
                onChanged()
            }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = dpToPx(8f) })

        val sortIdx = if (forDesk) deskPickerSort else pickerSort
        val sortLabels = arrayOf("字母顺序", "新装在前", "用得多的在前", "最近用过的在前")
        bar.addView(TextView(this).apply {
            text = "排序 · " + sortLabels.getOrElse(sortIdx) { "字母顺序" } + "  ▾"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(palette.textSecondary)
            background = roundedBg(palette.cardSoft, 14f)
            setPadding(dpToPx(12f), dpToPx(5f), dpToPx(12f), dpToPx(5f))
            setOnClickListener {
                showChoiceDialog(
                    "选择列表排序", sortLabels, sortIdx,
                    hint = "只影响这个选择网格里应用怎么排，不动通知栏的实际顺序。"
                ) { which ->
                    if (forDesk) deskPickerSort = which else pickerSort = which
                    saveData()
                    onChanged()
                }
            }
        }, LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
        ))
        return bar
    }

    private fun showGridAddDialog() {
        val pm = packageManager
        val tempSelectedPkgs = mutableSetOf<String>().apply { addAll(selectedApps) }
        val displayApps = sortForPicker(visibleApps(), tempSelectedPkgs)

        val tvCounter = TextView(this).apply {
            text = buildString {
                append("连点选择 · 长按可卸载：已选 ${tempSelectedPkgs.size} / ${displayApps.size} 个")
                append("\n点图标打勾／再点取消；长按可以卸载这个应用（慎用）")
                val freshCount = displayApps.count { newApps.contains(it.activityInfo.packageName) }
                if (freshCount > 0) append(" · 🆕 $freshCount 个新安装")
            }
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 30, 0, 20)
            setTextColor(palette.successText)
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        val gridView = GridView(this).apply {
            numColumns = 4 
            verticalSpacing = 20
            horizontalSpacing = 10
            setPadding(20, 0, 20, 20)
        }

        val adapter = object : BaseAdapter() {
            override fun getCount() = displayApps.size
            override fun getItem(pos: Int) = displayApps[pos]
            override fun getItemId(pos: Int) = pos.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val view = convertView ?: layoutInflater.inflate(R.layout.item_grid_app, parent, false)
                val app = displayApps[position]
                val pkg = app.activityInfo.packageName

                val imgIcon = view.findViewById<ImageView>(R.id.img_icon)
                val tvName = view.findViewById<TextView>(R.id.tv_name)
                val mask = view.findViewById<FrameLayout>(R.id.mask_checked)

                imgIcon.setImageDrawable(IconCache.getWithOverride(this@MainActivity, app.activityInfo.packageName))
                tvName.text = app.loadLabel(pm)
                
                if (tempSelectedPkgs.contains(pkg)) {
                    mask.visibility = View.VISIBLE
                    mask.setBackgroundColor(Color.parseColor("#884CAF50")) 
                } else {
                    mask.visibility = View.GONE
                }
                return view
            }
        }
        gridView.adapter = adapter

        gridView.setOnItemClickListener { _, view, position, _ ->
            val pkg = displayApps[position].activityInfo.packageName
            val mask = view.findViewById<FrameLayout>(R.id.mask_checked)
            if (tempSelectedPkgs.contains(pkg)) {
                tempSelectedPkgs.remove(pkg)
                mask.visibility = View.GONE
            } else {
                // 通知栏收起态只露两排，最多 20 个
                if (tempSelectedPkgs.size >= 20) {
                    Toast.makeText(this, "通知栏最多 20 个（两排）", Toast.LENGTH_SHORT).show()
                    return@setOnItemClickListener
                }
                tempSelectedPkgs.add(pkg)
                mask.visibility = View.VISIBLE
                mask.setBackgroundColor(Color.parseColor("#884CAF50"))
            }
            tvCounter.text = "连点选择 · 长按可卸载：已选 ${tempSelectedPkgs.size} / ${displayApps.size} 个"
        }

        gridView.setOnItemLongClickListener { _, _, position, _ ->
            val app = displayApps[position]
            val pkg = app.activityInfo.packageName
            val name = app.loadLabel(pm).toString()
            newDialog()
                .setTitle("卸载「$name」？")
                .setMessage("会打开系统的卸载确认界面，确认后才会真正删除。\n\n$pkg")
                .setPositiveButton("去卸载") { _, _ ->
                    try {
                        startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
                    } catch (e: Exception) {
                        Toast.makeText(this, "系统不允许从这里卸载，请到设置里操作", Toast.LENGTH_LONG).show()
                    }
                }
                .setNegativeButton("取消", null)
                .show()
            true
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // 顶部工具条：筛选 + 排序，塞进选择器里，省得回设置页改
            // 改完筛选/排序要重建网格，所以先记住对话框引用，回调里关掉再开
            addView(buildPickerToolbar(forDesk = false) {
                gridPickDialog?.dismiss()
                showGridAddDialog()
            })
            addView(tvCounter)
            addView(gridView)
        }

        gridPickDialog = newDialog()
            .setView(layout)
            .setPositiveButton("确认保存") { _, _ ->
                selectedApps.clear()
                selectedApps.addAll(tempSelectedPkgs)
                saveData()
                refreshUI()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** 一周内总打开次数 < 7（≈ 日均 < 1）的已选应用 */
    private fun idleAppsCard(): View? {
        if (selectedApps.isEmpty()) return null
        val weekAgo = System.currentTimeMillis() - 7L * 86_400_000L
        val counts = NotifyCore.countsByPackageSince(this, weekAgo).toMap()
        val idle = selectedApps.filter { (counts[it] ?: 0) < 7 }
        if (idle.isEmpty()) return null

        val pm = packageManager
        val names = idle.take(4).mapNotNull { pkg ->
            try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (e: Exception) {
                null
            }
        }
        if (names.isEmpty()) return null

        val msg = buildString {
            append("一周经本 App 打开不到 7 次（从系统桌面直接打开的不算）：")
            append(names.joinToString("、"))
            if (idle.size > names.size) append(" 等 ${idle.size} 个")
            append("\n想让通知栏清爽点，可以在多选里取消勾选。")
        }
        return TextView(this).apply {
            text = msg
            textSize = 11f
            setLineSpacing(dpToPx(3f).toFloat(), 1f)
            setTextColor(palette.textSecondary)
            setPadding(dpToPx(12f), dpToPx(10f), dpToPx(12f), dpToPx(10f))
            background = roundedBg(palette.accentSoft, 12f)
        }
    }

    private fun showHideAppsDialog() {
        val pm = packageManager
        val displayApps = allApps
        val tempHiddenPkgs = mutableSetOf<String>().apply { addAll(hiddenApps) }

        val tvCounter = TextView(this).apply {
            text = "点击加入黑名单：已屏蔽 ${tempHiddenPkgs.size} 个\n屏蔽后不出现在通知栏和网格里，随时能放回来"
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 30, 0, 20)
            setTextColor(palette.dangerText) 
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        val gridView = GridView(this).apply {
            numColumns = 4 
            verticalSpacing = 20
            horizontalSpacing = 10
            setPadding(20, 0, 20, 20)
        }

        val adapter = object : BaseAdapter() {
            override fun getCount() = displayApps.size
            override fun getItem(pos: Int) = displayApps[pos]
            override fun getItemId(pos: Int) = pos.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val view = convertView ?: layoutInflater.inflate(R.layout.item_grid_app, parent, false)
                val app = displayApps[position]
                val pkg = app.activityInfo.packageName

                val imgIcon = view.findViewById<ImageView>(R.id.img_icon)
                val tvName = view.findViewById<TextView>(R.id.tv_name)
                val mask = view.findViewById<FrameLayout>(R.id.mask_checked)

                imgIcon.setImageDrawable(IconCache.getWithOverride(this@MainActivity, app.activityInfo.packageName))
                tvName.text = app.loadLabel(pm)
                
                if (tempHiddenPkgs.contains(pkg)) {
                    mask.visibility = View.VISIBLE
                    mask.setBackgroundColor(Color.parseColor("#88FF0000")) 
                } else {
                    mask.visibility = View.GONE
                }
                return view
            }
        }
        gridView.adapter = adapter

        gridView.setOnItemClickListener { _, view, position, _ ->
            val pkg = displayApps[position].activityInfo.packageName
            val mask = view.findViewById<FrameLayout>(R.id.mask_checked)
            if (tempHiddenPkgs.contains(pkg)) {
                tempHiddenPkgs.remove(pkg)
                mask.visibility = View.GONE
            } else {
                tempHiddenPkgs.add(pkg)
                mask.visibility = View.VISIBLE
                mask.setBackgroundColor(Color.parseColor("#88FF0000"))
            }
            tvCounter.text = "点击加黑 · 长按卸载：已屏蔽 ${tempHiddenPkgs.size} 个"
        }

        gridView.setOnItemLongClickListener { _, _, position, _ ->
            val app = displayApps[position]
            val pkg = app.activityInfo.packageName
            val name = app.loadLabel(pm).toString()
            newDialog()
                .setTitle("卸载「$name」？")
                .setMessage("会打开系统的卸载确认界面，确认后才会真正删除。\n\n$pkg")
                .setPositiveButton("去卸载") { _, _ ->
                    try {
                        startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
                    } catch (e: Exception) {
                        Toast.makeText(this, "系统不允许从这里卸载，请到设置里操作", Toast.LENGTH_LONG).show()
                    }
                }
                .setNegativeButton("取消", null)
                .show()
            true
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // 顶部工具条：筛选 + 排序，塞进选择器里，省得回设置页改
            // 改完筛选/排序要重建网格，所以先记住对话框引用，回调里关掉再开
            addView(buildPickerToolbar(forDesk = false) {
                gridPickDialog?.dismiss()
                showGridAddDialog()
            })
            addView(tvCounter)
            addView(gridView)
        }

        newDialog()
            .setView(layout)
            .setPositiveButton("确认保存黑名单") { _, _ ->
                hiddenApps.clear()
                hiddenApps.addAll(tempHiddenPkgs)
                selectedApps.removeAll(hiddenApps)
                // 同步清掉被拉黑 App 的置顶标记
                val pinned = NotifyCore.getPinnedApps(this@MainActivity)
                getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE).edit()
                    .putString("pinned_apps", pinned.filter { it !in hiddenApps }.joinToString(","))
                    .apply()
                saveData()
                refreshUI()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun dpToPx(dp: Float): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, resources.displayMetrics).toInt()

    /** 把已选队列画成预览（统计页和图标页共用）。按行构建，行高固定，避免第二行被压塌 */
/** 把已选队列画成预览：显示的是排序后的顺序，交换时按包名换算回 selectedApps 真实下标，避免换错人 */
    private fun fillPreview(container: LinearLayout) {
        previewDragLocked = false
        previewCells.clear()
        container.removeAllViews()
        val manualSort = NotifyCore.getSortMode(this) != NotifyCore.SORT_FREQ_ALL
        val ordered = NotifyCore.orderedForDisplay(this)
        val previewApps = ordered.take(NotifyCore.MAX_EXPAND)
        if (previewApps.isEmpty()) return

        val rows = when {
            previewApps.size <= 10 -> 1
            previewApps.size <= 20 -> 2
            else -> 3
        }
        val perRow = maxOf(1, (previewApps.size + rows - 1) / rows)
        val rowHeight = dpToPx(if (rows >= 3) 32f else 40f)
        val gap = dpToPx(3f)

        for (r in 0 until rows) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                weightSum = perRow.toFloat()
            }
            for (c in 0 until perRow) {
                val idx = r * perRow + c
                val cell = FrameLayout(this)
                row.addView(cell, LinearLayout.LayoutParams(0, rowHeight, 1f))
                if (idx >= previewApps.size) continue

                val iv = ImageView(this).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    ).apply { setMargins(gap, gap, gap, gap) }
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    background = android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = dpToPx(8f).toFloat()
                        setColor(palette.cardSoft)
                        if (idx == swapIndex) setStroke(dpToPx(2f), palette.accent)
                    }
                    clipToOutline = true
                    setImageDrawable(iconDrawableFor(previewApps[idx]))
                    setOnClickListener { onPreviewTap(idx) }
                    setOnLongClickListener { v ->
                        if (!manualSort) {
                            Toast.makeText(this@MainActivity, "当前按频率排序，请先切回「自己排」再交换位置", Toast.LENGTH_SHORT).show()
                            return@setOnLongClickListener false
                        }
                        if (selectedApps.indexOf(previewApps[idx]) < 0) return@setOnLongClickListener false
                        previewDragLocked = true
                        swapIndex = -1
                        val data = ClipData.newPlainText("preview_index", idx.toString())
                        v.startDragAndDrop(data, View.DragShadowBuilder(v), idx, 0)
                        v.alpha = 0.35f
                        true
                    }
                    setOnDragListener { v, event ->
                        when (event.action) {
                            DragEvent.ACTION_DRAG_STARTED -> true
                            DragEvent.ACTION_DRAG_ENTERED -> {
                                v.scaleX = 1.15f
                                v.scaleY = 1.15f
                                true
                            }
                            DragEvent.ACTION_DRAG_EXITED -> {
                                v.scaleX = 1f
                                v.scaleY = 1f
                                true
                            }
                            DragEvent.ACTION_DROP -> {
                                v.scaleX = 1f
                                v.scaleY = 1f
                                val fromDisp = event.localState as? Int
                                val pkgA = fromDisp?.let { previewApps.getOrNull(it) }
                                val pkgB = previewApps.getOrNull(idx)
                                val realA = if (pkgA != null) selectedApps.indexOf(pkgA) else -1
                                val realB = if (pkgB != null) selectedApps.indexOf(pkgB) else -1
                                if (realA >= 0 && realB >= 0 && realA != realB) commitSwap(realA, realB)
                                true
                            }
                            DragEvent.ACTION_DRAG_ENDED -> {
                                previewCells.values.forEach {
                                    it.alpha = 1f
                                    it.scaleX = 1f
                                    it.scaleY = 1f
                                }
                                previewDragLocked = false
                                true
                            }
                            else -> true
                        }
                    }
                }

                cell.addView(iv)
                previewCells[idx] = iv
            }
            container.addView(
                row,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, rowHeight)
            )
        }
    }

    /** 图标页预览拖动换位：改的是通知栏顺序（selectedApps） */


    /** 刷新图标页预览：换图标、改排序后都得叫一次 */
    private fun refreshPreviews() {
        if (::appsPreviewContainer.isInitialized) fillPreview(appsPreviewContainer)
    }

    /** 点第一下选中，点第二下和它换位置 */
/** 点第一下选中，点第二下交换（按显示顺序里的包名换算回 selectedApps 真实下标） */
    private fun onPreviewTap(index: Int) {
        if (NotifyCore.getSortMode(this) == NotifyCore.SORT_FREQ_ALL) {
            Toast.makeText(this, "当前按频率排序，请先切回「自己排」再交换位置", Toast.LENGTH_SHORT).show()
            return
        }
        if (swapIndex < 0) {
            swapIndex = index
            if (::appsPreviewContainer.isInitialized) fillPreview(appsPreviewContainer)
            Toast.makeText(this, "再点另一个图标，两者交换位置", Toast.LENGTH_SHORT).show()
            return
        }
        if (swapIndex == index) {
            swapIndex = -1
            if (::appsPreviewContainer.isInitialized) fillPreview(appsPreviewContainer)
            return
        }
        val dispA = swapIndex
        val dispB = index
        val ordered = NotifyCore.orderedForDisplay(this)
        val pkgA = ordered.getOrNull(dispA)
        val pkgB = ordered.getOrNull(dispB)
        val a = if (pkgA != null) selectedApps.indexOf(pkgA) else -1
        val b = if (pkgB != null) selectedApps.indexOf(pkgB) else -1
        swapIndex = -1
        if (a < 0 || b < 0 || a == b) {
            if (::appsPreviewContainer.isInitialized) fillPreview(appsPreviewContainer)
            return
        }

        val va = previewCells[dispA]
        val vb = previewCells[dispB]
        if (va != null && vb != null) {
            animateSwapViews(va, vb) { commitSwap(a, b) }
        } else {
            commitSwap(a, b)
        }
    }

    /** 桌面式拖动排序：把第 from 个抽出来，插到第 to 个的位置，其余依次后移 */


    /** 真正交换数据并刷新（动画落定后调用） */
/** 真正交换 selectedApps 中两个真实下标的数据并刷新 */
    private fun commitSwap(a: Int, b: Int) {
        if (a !in selectedApps.indices || b !in selectedApps.indices) return
        val tmp = selectedApps[a]
        selectedApps[a] = selectedApps[b]
        selectedApps[b] = tmp
        saveData()
        refreshUI()
        NotifyCore.scheduleRefresh(this)
        Toast.makeText(this, "已交换位置", Toast.LENGTH_SHORT).show()
    }

    private fun refreshUI() {
        // 跟随通知栏时，每次刷新顺带把槽位对齐一次
        if (followWide) runCatching { copyFromNotificationTo(wide = true, manual = false) }
        if (followTall) runCatching { copyFromNotificationTo(wide = false, manual = false) }
        val pm = packageManager
        if (::appsPreviewContainer.isInitialized) fillPreview(appsPreviewContainer)

        selectedListContainer.removeAllViews()
        val pinnedSet = NotifyCore.getPinnedApps(this)
        val shownPkgs = NotifyCore.orderedForDisplay(this)
        for ((pos, pkg) in shownPkgs.withIndex()) {
            val openMenu = {
                showItemActionsDialog(
                    title = appLabelOf(pkg),
                    removeLabel = "从队列移除",
                    onReplace = { showReplaceAppDialog(false) { np -> replaceNotifyApp(pkg, np) } },
                    onIcon = { showIconSourceDialog(pkg) },
                    onRemove = { removeNotifyApp(pkg) }
                )
            }
            selectedListContainer.addView(
                queueItemRow(
                    rowNumber = pos + 1, pkg = pkg, pinned = pkg in pinnedSet,
                    onClick = { openMenu() },
                    onLongPress = { togglePinFor(pkg, null) { refreshUI() } },
                    onIcon = { showIconSourceDialog(pkg) },
                    onRemove = { removeNotifyApp(pkg) },
                    onCountChanged = { refreshUI() }
                ),
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dpToPx(6f) }
            )
        }
        updateStatus()
        updateDashboard()
    }



    /** 按包名置顶（桌面槽位列表长按用，格子里的应用不一定在 selectedApps 里） */
    /** 置顶开关（通知页与桌面共用同一批 pinned_apps）：只动星标集合，与排序方式叠加，绝不改队列/槽位 */
    /** 切换置顶星标：通知栏与桌面各存各的集合（互不影响），UI 交互与提示一致 */
    /** 切换星标：deskWide 为 null 表示通知栏星标；true/false 分别表示横版/竖版桌面自己的星标，三家集合互不相通 */
    private fun togglePinFor(pkg: String, deskWide: Boolean?, refreshView: () -> Unit) {
        val nowPinned = if (deskWide == null) NotifyCore.togglePinned(this, pkg)
            else NotifyCore.toggleDesktopPinned(this, pkg, deskWide)
        Toast.makeText(this, if (nowPinned) "已置顶（排到最前）" else "已取消置顶", Toast.LENGTH_SHORT).show()
        if (deskWide != null) {
            WidgetUpdater.refreshAll(this)
        } else {
            NotifyCore.scheduleRefresh(this)
        }
        refreshView()
    }

    /** 置顶开关：只动 pinned_apps，绝不动 selectedApps；与排序方式解耦 */


    /** 只把当前这套（横或竖）的槽位写回它自己的键，并置这套独立配置标记；saveData 不再碰槽位 */
    private fun flushWidgetSlots() {
        val wideNow = deskSet == 0
        val prefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        prefs.edit().apply {
            for (i in widgetSlots.indices) {
                val v = widgetSlots[i]
                if (v == null) remove(slotKey(i)) else putString(slotKey(i), v)
            }
            putBoolean(if (wideNow) "slot_custom_wide" else "slot_custom_tall", true)
        }.apply()
        NotifyCore.syncSlotEmptyFlag(prefs, wideNow)
    }

    private fun saveData() {
        val prefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        // 新加入队列的 App 记下加入时间：自动清理低频应用时，新加入不满 N 天的先不动
        AutoPrune.recordAddedTimes(prefs, selectedApps)
        prefs.edit()
            // 【P2】icon_type 不再写入新值；旧值原样保留，兼容老备份
            .putString("selected_apps", selectedApps.joinToString(","))
            .putString("hidden_apps", hiddenApps.joinToString(","))
            .putInt("desk_set", deskSet)
            .putBoolean("freq_reverse", freqReverse)
            .putBoolean("widget_bg_dark", widgetBgDark)
            .putInt("widget_bg_color", widgetBgColor)
            .putInt("widget_bg_alpha", widgetAlpha)
            .putInt("picker_sort", pickerSort)
            .putInt("added_position", addedPosition)
            .putInt("desk_added_position", deskAddedPosition)
            .putBoolean("hide_system_apps", hideSystemApps)
            .putBoolean("desk_hide_system", deskHideSystem)
            .putInt("desk_picker_sort", deskPickerSort)
            .putBoolean("widget_follow_wide", followWide)
            .putBoolean("widget_follow_tall", followTall)
            .apply()
        // 【P1】保存后自动刷新通知（带 400ms 去抖，SeekBar 拖动不会刷爆）
        NotifyCore.scheduleRefresh(this)
        // 插件内容与通知栏同源，列表一变就跟着换
        WidgetUpdater.refreshAll(this)
    }

    // 【P1】打开记录：上限可调（关闭 / 100 / 1000 / 无限制）+ 查看 + 清空
    private fun showOpenRecordsDialog() {
        val limitLabels = arrayOf("关闭（不记录）", "100 条", "1000 条", "无限制")
        val limitValues = intArrayOf(
            NotifyCore.RECORD_OFF, 100, 1000, NotifyCore.RECORD_UNLIMITED
        )
        var selectedIndex = limitValues.indexOf(NotifyCore.getRecordLimit(this))
            .let { if (it < 0) 1 else it }   // 非法值兜底到 100 条

        val pm = packageManager
        val sdf = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.getDefault())
        // 这里必须显式给颜色：控件的 context 是 Activity（浅色主题），
        // 但会被塞进深色弹窗，不设颜色就是黑字压黑底
        val tv = TextView(this).apply {
            textSize = 13f
            setPadding(30, 16, 30, 16)
            setTextColor(palette.textPrimary)
        }

        fun renderRecords() {
            val limit = limitValues[selectedIndex]
            val records = NotifyCore.getOpenRecords(this)
            fun labelOf(pkg: String): String = try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (e: Exception) {
                pkg
            }
            tv.text = when {
                limit == NotifyCore.RECORD_OFF ->
                    "记录功能已关闭，历史记录也已清空。"
                records.isEmpty() ->
                    "暂无记录。点击通知栏里的图标后会自动记一笔。"
                else -> {
                    // 无限制时最多渲染 500 行，防止超长文本把对话框卡死（数据本身不裁剪）
                    val shown = records.take(500)
                    val counts = NotifyCore.getOpenCounts(this)
                    val summary = counts.entries.sortedByDescending { it.value }.take(30)
                        .joinToString("\n") { (pkg, n) -> "${labelOf(pkg)}  ·  $n 次" }
                    val header = buildString {
                        if (counts.isNotEmpty()) {
                            append("累计打开次数（按应用）：\n")
                            append(summary)
                            append("\n\n")
                        }
                        if (records.size > 500) {
                            append("共 ${records.size} 条，仅显示最近 500 条：\n")
                        } else {
                            append("共 ${records.size} 条：\n")
                        }
                    }
                    header + shown.joinToString("\n") { (pkg, ts) ->
                        "${labelOf(pkg)}  ·  ${sdf.format(java.util.Date(ts))}"
                    }
                }
            }
        }
        renderRecords()

        val scroll = ScrollView(this).apply { addView(tv) }
        val spinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity, android.R.layout.simple_spinner_dropdown_item, limitLabels
            )
            setSelection(selectedIndex, false)   // false = 初始化不触发回调
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 0)
            addView(TextView(this@MainActivity).apply {
                text = "记录上限（选「关闭」时不保存任何打开信息）"
                textSize = 14f
                setTextColor(palette.textSecondary)
            })
            addView(spinner)
            addView(scroll)
        }

        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position == selectedIndex) return
                selectedIndex = position
                val value = limitValues[position]
                NotifyCore.setRecordLimit(this@MainActivity, value)
                renderRecords()
                val msg = when (value) {
                    NotifyCore.RECORD_OFF -> "已关闭记录，历史保留"
                    NotifyCore.RECORD_UNLIMITED -> "上限：无限制（数据会持续增长）"
                    else -> "记录上限：$value 条"
                }
                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val builder = newDialog()
            .setTitle("应用打开记录（仅本地）")
            .setView(container)
            .setPositiveButton("关闭", null)

        if (NotifyCore.getRecordLimit(this) != NotifyCore.RECORD_OFF) {
            builder.setNeutralButton("清空记录") { _, _ ->
                // 二次确认：这一步不可撤销，不能一点就没
                newDialog()
                    .setTitle("清空全部打开记录？")
                    .setMessage("会清掉所有明细、按天统计和累计次数，清完无法恢复。\n\n只是想停止记录的话，把上面的上限改成「关闭」即可，历史会留着。")
                    .setPositiveButton("确认清空") { _, _ ->
                        NotifyCore.clearOpenRecords(this@MainActivity)
                        renderRecords()
                        Toast.makeText(this@MainActivity, "记录已清空", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("取消", null)
                    .show()
            }
        }
        builder.show()
    }

    // ===== 【新增】配置备份：专属目录 + 剪贴板，零权限、零联网 =====

    private fun exportConfig() {
        val text = NotifyCore.exportConfigText(this)
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.getDefault())
            .format(java.util.Date())
        val file = java.io.File(NotifyCore.backupDir(this), "QuickPrefs-$stamp.txt")
        try {
            file.writeText(text, Charsets.UTF_8)
            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cb.setPrimaryClip(android.content.ClipData.newPlainText("快捷通知配置", text))
            Toast.makeText(
                this,
                "已导出到：${file.absolutePath}\n并已复制到剪贴板",
                Toast.LENGTH_LONG
            ).show()
        } catch (e: Exception) {
            Toast.makeText(this, "导出失败：${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun showImportDialog() {
        val items: Array<CharSequence> = arrayOf("从备份文件导入", "从剪贴板粘贴")
        newDialog()
            .setTitle("导入配置")
            .setItems(items) { _, which ->
                if (which == 0) showFileImportDialog() else showPasteImportDialog()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showFileImportDialog() {
        val dir = NotifyCore.backupDir(this)
        val files = (dir.listFiles { f -> f.isFile && f.name.endsWith(".txt") } ?: emptyArray())
            .sortedByDescending { it.lastModified() }
        if (files.isEmpty()) {
            Toast.makeText(this, "备份目录里还没有文件，先导出一次", Toast.LENGTH_LONG).show()
            return
        }
        val names: Array<CharSequence> = files.map { it.name as CharSequence }.toTypedArray()
        newDialog()
            .setTitle("选择备份文件（最新在前）")
            .setItems(names) { _, idx ->
                try {
                    applyImportedConfig(files[idx].readText(Charsets.UTF_8))
                } catch (e: Exception) {
                    Toast.makeText(this, "读取失败：${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun getClipboardText(): String = try {
        val cb = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        (cb.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() ?: "").take(100_000)
    } catch (e: Exception) { "" }

    private fun showPasteImportDialog() {
        val et = EditText(this).apply {
            hint = "粘贴 # QuickNotify-Config-v1 开头的配置文本"
            setText(getClipboardText())
            minLines = 6
            maxLines = 12
            textSize = 13f
        }
        val scroll = ScrollView(this).apply {
            addView(et, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        newDialog()
            .setTitle("粘贴配置文本")
            .setView(scroll)
            .setPositiveButton("导入") { _, _ -> applyImportedConfig(et.text.toString()) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun applyImportedConfig(text: String) {
        val result = NotifyCore.importConfigText(this, text)
        Toast.makeText(this, result.message, Toast.LENGTH_LONG).show()
        if (!result.ok) return

        // 同步内存状态，否则界面还显示旧列表
        val prefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        freqReverse = prefs.getBoolean("freq_reverse", false)
        widgetBgDark = prefs.getBoolean("widget_bg_dark", false)
        widgetBgColor = prefs.getInt("widget_bg_color", Int.MIN_VALUE).let {
            if (it != Int.MIN_VALUE) it
            else if (widgetBgDark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        widgetAlpha = prefs.getInt("widget_bg_alpha", 80)
        widgetCols = prefs.getInt("widget_cols", 7).coerceIn(2, 10)
        pickerSort = prefs.getInt("picker_sort", 0).coerceIn(0, 3)
        followWide = prefs.getBoolean("widget_follow_wide", prefs.getBoolean("widget_follow_notify", false))
        followTall = prefs.getBoolean("widget_follow_tall", false)
        widgetRows = prefs.getInt("widget_rows", 3).coerceIn(1, 10)
        tallCols = prefs.getInt("tall_cols", 3).coerceIn(1, 3)
        tallRows = prefs.getInt("tall_rows", 10).coerceIn(1, 10)
        tallWdp = prefs.getInt("tall_w_dp", 0).coerceIn(0, 2000)
        tallHdp = prefs.getInt("tall_h_dp", 0).coerceIn(0, 4000)
        deskSet = prefs.getInt("desk_set", 0)

        // 一次性迁移：横竖分家之前只有 widget_slot_*，统一搬进 wide_slot_*
        if (prefs.getString("wide_slot_0", null) == null &&
            prefs.getString("widget_slot_0", null) != null
        ) {
            val ed = prefs.edit()
            for (i in 0 until 30) {
                prefs.getString("widget_slot_$i", null)?.let { ed.putString("wide_slot_$i", it) }
            }
            ed.apply()
        }
        loadWidgetSlots()
        // 自愈：同 onCreate 首段，按槽位真实内容纠正滞留的清空标记
        NotifyCore.healSlotEmptyFlags(prefs)
        fun splitPref(key: String) = (prefs.getString(key, "") ?: "")
            .split(",").filter { it.isNotEmpty() }
        selectedApps.clear(); selectedApps.addAll(splitPref("selected_apps"))
        hiddenApps.clear(); hiddenApps.addAll(splitPref("hidden_apps"))
        refreshUI()

        // 按新间隔重排看门狗，并按新配置重建通知
        NotifyCore.cancelWatchdog(this)
        if (!NotifyCore.isStoppedByUser(this)) {
            if (NotifyCore.getWatchdogIntervalMin(this) != NotifyCore.WATCHDOG_OFF) {
                NotifyCore.scheduleWatchdog(this)
            }
            NotifyCore.refreshNotification(this)
        }
        // 外观微调键也在这份配置里：字号要经 attachBaseContext 才生效，重建一次并停在原页
        UiTweaks.reload(this)
        fadeRecreate()
    }

    private fun pruneNow() {
        val removed = NotifyCore.pruneUninstalledApps(this, force = true)
        val prefs = getSharedPreferences("QuickPrefs", Context.MODE_PRIVATE)
        fun splitPref(key: String) = (prefs.getString(key, "") ?: "")
            .split(",").filter { it.isNotEmpty() }
        selectedApps.clear(); selectedApps.addAll(splitPref("selected_apps"))
        hiddenApps.clear(); hiddenApps.addAll(splitPref("hidden_apps"))
        refreshUI()
        if (removed > 0) NotifyCore.scheduleRefresh(this)
        Toast.makeText(
            this,
            if (removed > 0) "已清理 $removed 个已卸载的应用" else "没有需要清理的应用",
            Toast.LENGTH_SHORT
        ).show()
    }
}

// ================= 服务端核心代码 =================
class QuickService : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onDestroy() {
        super.onDestroy()
        // 注意：系统直接杀进程时 onDestroy 未必调用；真正的兜底是看门狗 alarm。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        getSystemService(NotificationManager::class.java).cancel(NotifyCore.NOTIFICATION_ID)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 只被服务拉起的进程也要装崩溃钩子，否则 Java 崩溃两边都没记
        CrashLog.install(this)
        // 进程刚被 STICKY / 看门狗 / 开机拉起：先补记上一条被杀记录
        ExitLog.collect(this)
        // 【P0】用户显式关过就不再重建（防止看门狗/STICKY 把它拉回来）
        if (NotifyCore.isStoppedByUser(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        // 一次性把完整通知（含图标网格）构建好再 startForeground，
        // 去掉原来的"空通知 → 子线程 notify 覆盖"两段式时序隐患
        startForeground(NotifyCore.NOTIFICATION_ID, NotifyCore.buildNotification(this))

        // 【P0】排上看门狗：进程被杀后按设置间隔自动重建通知（默认 60 秒）
        NotifyCore.scheduleWatchdog(this)

        return START_STICKY
    }
}
