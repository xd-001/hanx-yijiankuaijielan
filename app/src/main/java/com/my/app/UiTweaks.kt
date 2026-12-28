package com.my.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.provider.Settings
import android.view.View
import androidx.core.graphics.ColorUtils
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * 外观微调 2.0：独立于「风格 / 背景 / 主题色」的连续参数层。
 *
 * 所有键都有默认值且默认值 = 现状（形状、胶囊、动效、触感…），
 * 没动过的旧用户打开就是原来的样子。Clear / Pro 共用一套键，
 * 但 Pro 棱镜玻璃吃不下的参数见 PRO_INERT_REASON：界面置灰并说明，不静默失效。
 *
 * 2.0 新增（2026-12-28）：
 *  - 颜色轴：自定义主题色、副色（渐变强调）、光晕跟随主题色
 *  - 背景轴：自定义纯色/渐变、背景图增强、光晕布局/数量/大小/流速、装饰纹理、暗角
 *  - 卡片层：透明度、底色倾向、内光强度、描边色源、轨道透明度
 *  - 排版：全局字号、数字字重、列表密度
 *  - 形态：底部导航仅选中项、图标圆角/间距、状态卡跟随胶囊
 *  - 组合：昼夜两套微调（夜间键前缀 tn_）、配方（JSON 存 tw_recipes）
 */
object UiTweaks {
    private const val PREFS = "QuickPrefs"

    const val DEF_CARD_RADIUS = 16f
    const val DEF_CAPSULE_RADIUS = 20f
    const val DEF_CARD_SHADOW = 100
    const val DEF_CARD_STROKE = 10      // 0.1px 为单位，10 = 1.0px
    const val DEF_BG_GLOW = 100
    const val DEF_CAPSULE_BLUR = 45
    const val DEF_CAPSULE_ALPHA = 100
    const val DEF_MOTION_LEVEL = 0

    const val K_CARD_RADIUS = "tw_card_radius"
    const val K_CARD_SHADOW = "tw_card_shadow"
    const val K_CARD_STROKE = "tw_card_stroke"
    const val K_BG_GLOW = "tw_bg_glow"
    const val K_BG_DECOR = "tw_bg_decor"
    const val K_CAPSULE_BLUR = "tw_capsule_blur"
    const val K_CAPSULE_RADIUS = "tw_capsule_radius"
    const val K_CAPSULE_ALPHA = "tw_capsule_alpha"
    const val K_DIGITS_MONO = "tw_digits_mono"
    const val K_REDUCE_MOTION = "tw_reduce_motion"
    const val K_MOTION_LEVEL = "tw_motion_level"
    const val K_CARD_LENS = "tw_card_lens"
    const val K_CARD_3D = "tw_card_3d"
    const val K_CARD_GLOSS = "tw_card_gloss"
    const val K_BG_LIVE = "tw_bg_live"

    // ---- 2.0 新增键 ----
    const val K_ACCENT_CUSTOM = "tw_accent"        // "#RRGGBB"，空 = 用 accent_id
    const val K_ACCENT2 = "tw_accent2"             // 副色 "#RRGGBB"，空 = 关
    const val K_GLOW_FOLLOW = "tw_glow_follow"     // 光晕跟随主题色（默认 true）
    const val K_GLOW_COUNT = "tw_glow_count"       // 2..6
    const val K_GLOW_LAYOUT = "tw_glow_layout"     // 0 默认 / 1 四角 / 2 顶部 / 3 底部 / 4 环绕
    const val K_GLOW_SIZE = "tw_glow_size"         // 50..150 (%)
    const val K_GLOW_SPEED = "tw_glow_speed"       // 0..100
    const val K_DECOR_TYPE = "tw_decor_type"       // 0 噪点 / 1 网格 / 2 点阵 / 3 布纹 / 4 纸纹
    const val K_DECOR_STRENGTH = "tw_decor_strength" // 0..100
    const val K_VIGNETTE = "tw_vignette"           // 0..80
    const val K_BG_CUSTOM = "tw_bg_custom"         // "#RRGGBB"，空 = 用 appearance_id
    const val K_BG_GRAD_ON = "tw_bg_grad_on"
    const val K_BG_GRAD1 = "tw_bg_grad1"
    const val K_BG_GRAD2 = "tw_bg_grad2"
    const val K_BG_GRAD_ANGLE = "tw_bg_grad_angle"
    const val K_IMG_BLUR = "tw_img_blur"
    const val K_IMG_BRIGHT = "tw_img_bright"
    const val K_IMG_DARKEN = "tw_img_darken"
    const val K_IMG_SAT = "tw_img_sat"
    const val K_IMG_SCALE = "tw_img_scale"
    const val K_CARD_ALPHA = "tw_card_alpha"
    const val K_CARD_TINT = "tw_card_tint"         // 0 纯白 / 1 跟背景 / 2 沾主题
    const val K_CARD_GLOSS_PCT = "tw_card_gloss_pct"
    const val K_STROKE_SRC = "tw_stroke_src"       // 0 中性 / 1 主题色
    const val K_TRACK_ALPHA = "tw_track_alpha"
    const val K_FONT_SCALE = "tw_font_scale"       // 90/100/110/115
    const val K_DIGITS_WEIGHT = "tw_digits_weight" // 300/400/700
    const val K_DENSITY = "tw_density"             // 0 紧凑 / 1 标准 / 2 舒适
    const val K_NAV_STYLE = "tw_nav_style"         // 0 完整文字 / 1 仅选中项
    const val K_ICON_RADIUS = "tw_icon_radius"     // 0..50 (%)
    const val K_ICON_GAP = "tw_icon_gap"           // 0..12 (dp)
    const val K_STATUS_LINK = "tw_status_link"
    const val K_NIGHT = "tw_night"
    const val K_RECIPES = "tw_recipes"

    // ---- 运行时快照（由 MainActivity.onCreate 调用 reload 写入，供绘制层直接读）----
    var cardRadiusDp = DEF_CARD_RADIUS
        private set
    var cardShadowScale = 1f
        private set
    var cardStrokeDp = 1f
        private set
    var cardStrokePx = 1f
        private set
    var bgGlowScale = 1f
        private set
    var bgDecor = true
        private set
    var capsuleFrost = DEF_CAPSULE_BLUR / 100f
        private set
    var capsuleRadiusDp = DEF_CAPSULE_RADIUS
        private set
    var capsuleDeltaDp = 0f
        private set
    var capsuleAlpha = 1f
        private set
    var digitsMono = false
        private set
    var reduceMotion = false
        private set
    var motionLevel = DEF_MOTION_LEVEL
        private set
    /** 0 = 无过渡（只保留点击反馈）；1 = 原速；>1 = 更丰富 */
    var motionScale = 1f
        private set
    var lensBeam = false
        private set
    var card3d = true
        private set
    var cardGloss = true
        private set
    var bgLive = false
        private set
    var bgPhase = 0f

    // 2.0 快照
    var customAccent = ""
        private set
    var accent2 = ""
        private set
    var glowFollow = true
        private set
    var glowCount = 4
        private set
    var glowLayout = 0
        private set
    var glowSizeK = 1f
        private set
    var glowSpeed = 0
        private set
    var decorType = 0
        private set
    var decorStrength = 1f
        private set
    var vignette = 0f
        private set
    var bgCustom = ""
        private set
    var bgGradOn = false
        private set
    var bgGrad1 = "#F3F5F8"
        private set
    var bgGrad2 = "#E2EAF5"
        private set
    var bgGradAngle = 135
        private set
    var imgBlur = 0f
        private set
    var imgBright = 1f
        private set
    var imgDarken = 0f
        private set
    var imgSat = 1f
        private set
    var imgScaleK = 1f
        private set
    var cardAlphaPct = 1f
        private set
    var cardTint = 0
        private set
    var cardGlossPct = 1f
        private set
    var strokeAccent = false
        private set
    var trackAlphaPct = 1f
        private set
    var fontScale = 1f
        private set
    var digitsWeight = 300
        private set
    var density = 1
        private set
    var navDots = false
        private set
    var iconRadiusPct = 0f
        private set
    var iconGapDp = 0f
        private set
    var statusLink = false
        private set
    var nightOn = false
        private set
    /** 离开外观微调时指定重建后落到哪一页 / 滚动位置（-1 = 不指定） */
    var forcePage = -1
    var forceScrollY = 0
    /** 配方应用后重建：重建完直接回到外观微调页 */
    var openTweaksOnce = false

    fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun nightKey(k: String) = "tn_$k"

    /** 视觉类参数：夜间套可单独覆盖（与 saveNightCopy 的写入范围保持一致） */
    val NIGHT_VISUAL_KEYS = listOf(
        K_CARD_RADIUS, K_CARD_SHADOW, K_CARD_STROKE, K_BG_GLOW, K_BG_DECOR,
        K_CAPSULE_BLUR, K_CAPSULE_RADIUS, K_CAPSULE_ALPHA, K_CARD_LENS, K_CARD_3D,
        K_CARD_GLOSS, K_BG_LIVE, K_GLOW_COUNT, K_GLOW_LAYOUT, K_GLOW_SIZE, K_GLOW_SPEED,
        K_DECOR_TYPE, K_DECOR_STRENGTH, K_VIGNETTE, K_CARD_ALPHA, K_CARD_TINT,
        K_CARD_GLOSS_PCT, K_STROKE_SRC, K_TRACK_ALPHA
    )

    /** 夜间模式下视觉类键读写都落到 tn_*，避免在夜间改了滑杆却写进白天套不生效 */
    fun effKey(k: String): String = if (nightOn && k in NIGHT_VISUAL_KEYS) nightKey(k) else k

    fun getInt(ctx: Context, k: String, d: Int): Int {
        val p = prefs(ctx)
        val ek = effKey(k)
        return if (ek != k) p.getInt(ek, p.getInt(k, d)) else p.getInt(k, d)
    }

    fun getBool(ctx: Context, k: String, d: Boolean): Boolean {
        val p = prefs(ctx)
        val ek = effKey(k)
        return if (ek != k) p.getBoolean(ek, p.getBoolean(k, d)) else p.getBoolean(k, d)
    }

    fun putInt(ctx: Context, k: String, v: Int) {
        prefs(ctx).edit().putInt(effKey(k), v).apply()
    }

    fun putBool(ctx: Context, k: String, v: Boolean) {
        prefs(ctx).edit().putBoolean(effKey(k), v).apply()
    }

    /** 当前是否深色：与 AppTheme.current 同一口径（风格 × 明暗模式 × 背景档合成后的真实档位） */
    fun isNightTheme(ctx: Context): Boolean =
        AppTheme.isDarkAppearance(AppTheme.resolveAppearance(ctx))

    fun reload(ctx: Context) {
        val p = prefs(ctx)
        val density2 = ctx.resources.displayMetrics.density.coerceAtLeast(0.5f)
        val separate = p.getBoolean(K_NIGHT, false)
        val nightTheme = isNightTheme(ctx)
        nightOn = separate && nightTheme
        val night = nightOn

        // 视觉类参数夜间可单独覆盖；排版 / 形态 / 开关类全局共用
        fun ni(k: String, d: Int): Int = if (night) p.getInt(nightKey(k), p.getInt(k, d)) else p.getInt(k, d)
        fun nb(k: String, d: Boolean): Boolean = if (night) p.getBoolean(nightKey(k), p.getBoolean(k, d)) else p.getBoolean(k, d)

        cardRadiusDp = ni(K_CARD_RADIUS, DEF_CARD_RADIUS.toInt()).coerceIn(4, 34).toFloat()
        cardShadowScale = ni(K_CARD_SHADOW, DEF_CARD_SHADOW).coerceIn(0, 180) / 100f
        cardStrokeDp = ni(K_CARD_STROKE, DEF_CARD_STROKE).coerceIn(0, 30) / 10f
        cardStrokePx = cardStrokeDp * density2
        bgGlowScale = ni(K_BG_GLOW, DEF_BG_GLOW).coerceIn(0, 160) / 100f
        bgDecor = nb(K_BG_DECOR, true)
        capsuleFrost = ni(K_CAPSULE_BLUR, DEF_CAPSULE_BLUR).coerceIn(0, 100) / 100f
        capsuleRadiusDp = ni(K_CAPSULE_RADIUS, DEF_CAPSULE_RADIUS.toInt()).coerceIn(6, 34).toFloat()
        capsuleDeltaDp = capsuleRadiusDp - DEF_CAPSULE_RADIUS
        capsuleAlpha = ni(K_CAPSULE_ALPHA, DEF_CAPSULE_ALPHA).coerceIn(40, 100) / 100f
        digitsMono = p.getBoolean(K_DIGITS_MONO, false)
        reduceMotion = p.getBoolean(K_REDUCE_MOTION, false)
        motionLevel = p.getInt(K_MOTION_LEVEL, DEF_MOTION_LEVEL).coerceIn(0, 3)
        lensBeam = ni(K_CARD_LENS, 0) == 1
        card3d = nb(K_CARD_3D, true)
        cardGloss = nb(K_CARD_GLOSS, true)
        bgLive = nb(K_BG_LIVE, false)

        customAccent = p.getString(K_ACCENT_CUSTOM, "") ?: ""
        accent2 = p.getString(K_ACCENT2, "") ?: ""
        glowFollow = p.getBoolean(K_GLOW_FOLLOW, true)
        glowCount = ni(K_GLOW_COUNT, 4).coerceIn(2, 6)
        glowLayout = ni(K_GLOW_LAYOUT, 0).coerceIn(0, 4)
        glowSizeK = ni(K_GLOW_SIZE, 100).coerceIn(50, 150) / 100f
        glowSpeed = ni(K_GLOW_SPEED, 0).coerceIn(0, 100)
        decorType = ni(K_DECOR_TYPE, 0).coerceIn(0, 4)
        decorStrength = ni(K_DECOR_STRENGTH, 100).coerceIn(0, 100) / 100f
        vignette = ni(K_VIGNETTE, 0).coerceIn(0, 80) / 100f
        bgCustom = p.getString(K_BG_CUSTOM, "") ?: ""
        bgGradOn = p.getBoolean(K_BG_GRAD_ON, false)
        bgGrad1 = p.getString(K_BG_GRAD1, "#F3F5F8") ?: "#F3F5F8"
        bgGrad2 = p.getString(K_BG_GRAD2, "#E2EAF5") ?: "#E2EAF5"
        bgGradAngle = p.getInt(K_BG_GRAD_ANGLE, 135).coerceIn(0, 360)
        imgBlur = p.getInt(K_IMG_BLUR, 0).coerceIn(0, 40).toFloat()
        imgBright = p.getInt(K_IMG_BRIGHT, 100).coerceIn(60, 140) / 100f
        imgDarken = p.getInt(K_IMG_DARKEN, 0).coerceIn(0, 70) / 100f
        imgSat = p.getInt(K_IMG_SAT, 100).coerceIn(0, 160) / 100f
        imgScaleK = p.getInt(K_IMG_SCALE, 100).coerceIn(100, 160) / 100f
        cardAlphaPct = ni(K_CARD_ALPHA, 100).coerceIn(50, 100) / 100f
        cardTint = ni(K_CARD_TINT, 0).coerceIn(0, 2)
        cardGlossPct = ni(K_CARD_GLOSS_PCT, 100).coerceIn(0, 150) / 100f
        strokeAccent = ni(K_STROKE_SRC, 0) == 1
        trackAlphaPct = ni(K_TRACK_ALPHA, 100).coerceIn(20, 100) / 100f
        fontScale = p.getInt(K_FONT_SCALE, 100).coerceIn(80, 130) / 100f
        digitsWeight = p.getInt(K_DIGITS_WEIGHT, 300).let { if (it == 400 || it == 700) it else 300 }
        density = p.getInt(K_DENSITY, 1).coerceIn(0, 2)
        navDots = p.getInt(K_NAV_STYLE, 0) == 1
        iconRadiusPct = p.getInt(K_ICON_RADIUS, 0).coerceIn(0, 50) / 100f
        iconGapDp = p.getInt(K_ICON_GAP, 0).coerceIn(0, 12).toFloat()
        statusLink = p.getBoolean(K_STATUS_LINK, false)

        val sys = try {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        } catch (e: Exception) {
            1f
        }
        motionScale = when {
            reduceMotion -> 0f
            sys <= 0.01f -> 0f
            motionLevel == 1 -> 0.45f
            motionLevel == 2 -> 1f
            motionLevel == 3 -> 1.35f
            else -> sys.coerceIn(0.2f, 2f)
        }
    }

    /** 恢复默认：清掉全部微调键（保留配方、保留用户的 accent_id / appearance_id） */
    fun reset(ctx: Context) {
        val ed = prefs(ctx).edit()
        val keys = listOf(
            K_CARD_RADIUS, K_CARD_SHADOW, K_CARD_STROKE, K_BG_GLOW, K_BG_DECOR,
            K_CAPSULE_BLUR, K_CAPSULE_RADIUS, K_CAPSULE_ALPHA, K_DIGITS_MONO, K_REDUCE_MOTION,
            K_MOTION_LEVEL, K_CARD_LENS, K_CARD_3D, K_CARD_GLOSS, K_BG_LIVE,
            K_ACCENT_CUSTOM, K_ACCENT2, K_GLOW_FOLLOW, K_GLOW_COUNT, K_GLOW_LAYOUT, K_GLOW_SIZE,
            K_GLOW_SPEED, K_DECOR_TYPE, K_DECOR_STRENGTH, K_VIGNETTE, K_BG_CUSTOM, K_BG_GRAD_ON,
            K_BG_GRAD1, K_BG_GRAD2, K_BG_GRAD_ANGLE, K_IMG_BLUR, K_IMG_BRIGHT, K_IMG_DARKEN,
            K_IMG_SAT, K_IMG_SCALE, K_CARD_ALPHA, K_CARD_TINT, K_CARD_GLOSS_PCT, K_STROKE_SRC,
            K_TRACK_ALPHA, K_FONT_SCALE, K_DIGITS_WEIGHT, K_DENSITY, K_NAV_STYLE, K_ICON_RADIUS,
            K_ICON_GAP, K_STATUS_LINK, K_NIGHT
        )
        for (k in keys) {
            ed.remove(k)
            ed.remove(nightKey(k))
        }
        ed.apply()
        reload(ctx)
    }

    fun isDefault(ctx: Context): Boolean {
        val p = prefs(ctx)
        val keys = listOf(
            K_CARD_RADIUS, K_CARD_SHADOW, K_CARD_STROKE, K_BG_GLOW, K_BG_DECOR,
            K_CAPSULE_BLUR, K_CAPSULE_RADIUS, K_CAPSULE_ALPHA, K_DIGITS_MONO, K_REDUCE_MOTION,
            K_MOTION_LEVEL, K_CARD_LENS, K_CARD_3D, K_CARD_GLOSS, K_BG_LIVE,
            K_ACCENT_CUSTOM, K_ACCENT2, K_GLOW_FOLLOW, K_GLOW_COUNT, K_GLOW_LAYOUT, K_GLOW_SIZE,
            K_GLOW_SPEED, K_DECOR_TYPE, K_DECOR_STRENGTH, K_VIGNETTE, K_BG_CUSTOM, K_BG_GRAD_ON,
            K_BG_GRAD1, K_BG_GRAD2, K_BG_GRAD_ANGLE,
            K_IMG_BLUR, K_IMG_BRIGHT, K_IMG_DARKEN, K_IMG_SAT, K_IMG_SCALE, K_CARD_ALPHA,
            K_CARD_TINT, K_CARD_GLOSS_PCT, K_STROKE_SRC, K_TRACK_ALPHA, K_FONT_SCALE,
            K_DIGITS_WEIGHT, K_DENSITY, K_NAV_STYLE, K_ICON_RADIUS, K_ICON_GAP, K_STATUS_LINK,
            K_NIGHT
        )
        return keys.none { p.contains(it) || (it in NIGHT_VISUAL_KEYS && p.contains(nightKey(it))) }
    }

    /** 卡片圆角：对原本 >=8dp 的卡片按同一增量平移，小圆角（进度条等）不动 */
    fun radiusFor(baseDp: Float): Float =
        if (baseDp < 8f) baseDp else (baseDp + cardRadiusDp - DEF_CARD_RADIUS).coerceAtLeast(4f)

    /** 胶囊圆角：底部导航、分段、顶部胶囊共用同一增量 */
    fun capsuleRadiusFor(baseDp: Float): Float =
        (baseDp + capsuleDeltaDp).coerceAtLeast(6f)

    /** 把颜色 alpha 按比例缩放（胶囊透明度 / 光晕强度等） */
    fun scaleAlpha(color: Int, scale: Float): Int {
        val s = scale.coerceIn(0f, 1.5f)
        val a = (Color.alpha(color) * s).toInt().coerceIn(0, 255)
        return (color and 0x00FFFFFF) or (a shl 24)
    }

    /** 磨砂胶囊：往「奶白/深灰」方向混一点，强度越高越不透明、越像磨砂 */
    fun frostColor(color: Int, dark: Boolean, frost: Float): Int {
        val target = if (dark) 0xFF2A323E.toInt() else 0xFFFFFFFF.toInt()
        val t = (frost * 0.42f).coerceIn(0f, 0.42f)
        val r = (Color.red(color) + (Color.red(target) - Color.red(color)) * t).toInt()
        val g = (Color.green(color) + (Color.green(target) - Color.green(color)) * t).toInt()
        val b = (Color.blue(color) + (Color.blue(target) - Color.blue(color)) * t).toInt()
        val a = (Color.alpha(color) * (1f + frost * 0.25f)).toInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }

    // ---------- 2.0 颜色派生 ----------

    fun mixColor(c1: Int, c2: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        // 保留 c1 的透明度：卡片底色倾向与预览卡不能把半透明卡片混成不透明
        return Color.argb(
            Color.alpha(c1),
            (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k).toInt(),
            (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k).toInt(),
            (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k).toInt()
        )
    }

    /** 从主题色派生 accentSoft（浅色底 = 主题色混白 86%；深色底 = 主题色混深灰 78%） */
    fun softFromAccent(accent: Int, dark: Boolean): Int =
        if (dark) mixColor(accent, Color.parseColor("#10161F"), 0.78f)
        else mixColor(accent, Color.WHITE, 0.86f)

    /** 色相偏移 + 降饱和提亮 */
    fun shiftHue(color: Int, deltaDeg: Float, satMul: Float = 0.80f, lighten: Float = 0.10f): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[0] = (hsv[0] + deltaDeg + 360f) % 360f
        hsv[1] = (hsv[1] * satMul).coerceIn(0f, 1f)
        hsv[2] = (hsv[2] + (1f - hsv[2]) * lighten).coerceAtMost(1f)
        return Color.HSVToColor(hsv)
    }

    /**
     * 自定义底色在深色主题下的处理：保留色相、压饱和、把明度压到暗色区间（约 0.05~0.155）。
     * 同一套浅色配方（奶油木 / 纸墨）在夜间也能直接用，不会出现亮底白字看不清。
     */
    fun bgForDark(color: Int, dark: Boolean): Int {
        if (!dark) return color
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[1] = (hsv[1] * 0.72f).coerceAtMost(0.42f)
        hsv[2] = (0.055f + hsv[2] * 0.07f).coerceIn(0.05f, 0.155f)
        return Color.HSVToColor(hsv)
    }

    /**
     * 自定义强调色在暗色下的兜底（抄 M3 tonal 的思路：亮色取低 tone、暗色取高 tone）。
     * 预设色本来就有亮/暗双值，自定义色以前直接用原始 hex，深色底上会糊成一团。
     * 这里保色相、略降饱和、把明度抬到 0.72 起，再按 WCAG 对比度逐级抬到够读为止。
     */
    fun accentForDark(accent: Int, dark: Boolean, bg: Int): Int {
        if (!dark) return accent
        val hsv = FloatArray(3)
        Color.colorToHSV(accent, hsv)
        hsv[1] = (hsv[1] * 0.92f).coerceIn(0f, 1f)
        hsv[2] = hsv[2].coerceAtLeast(0.72f)
        val opaqueBg = bg or 0xFF000000.toInt()
        var c = Color.HSVToColor(hsv)
        var guard = 0
        while (ColorUtils.calculateContrast(c, opaqueBg) < 3.0 && hsv[2] < 0.95f && guard++ < 12) {
            hsv[2] = (hsv[2] + 0.04f).coerceAtMost(0.95f)
            c = Color.HSVToColor(hsv)
        }
        return c
    }

    /**
     * Pro 棱镜玻璃吃不下的参数：材质是固定的，拖了也不会有变化。
     * 界面据此置灰 + 写明原因，而不是让用户对着没反应的滑杆猜。
     */
    val PRO_INERT_REASON = mapOf(
        K_CARD_ALPHA to "Pro 棱镜玻璃的通透度是固定的，这一项只作用于 Clear 纸面。",
        K_CARD_TINT to "Pro 卡面不吃底色倾向，要换底色用「背景轴 → 自定义底色 / 渐变背景」。",
        K_STROKE_SRC to "Pro 的亮棱固定是镜面白，不跟主题色。",
        K_GLOW_COUNT to "Pro 是固定四极散景，光团数量不可调。",
        K_GLOW_LAYOUT to "Pro 的光团位置固定，布局不可调。",
        K_GLOW_FOLLOW to "Pro 的光永远由主题色派生，关不掉。"
    )

    fun parseHex(s: String, fallback: Int): Int = try {
        if (s.isBlank()) fallback else Color.parseColor(s)
    } catch (e: Exception) {
        fallback
    }

    /** 光晕跟随主题色：由主题色派生的 6 团光颜色；否则是写死的蓝/橙/青 */
    fun glowPalette(accent: Int, dark: Boolean): IntArray {
        if (!glowFollow) {
            return if (dark) intArrayOf(0x2E7AD0, 0xC08A5C, 0x1C9270, 0x2E7AD0, 0xC08A5C, 0x1C9270)
            else intArrayOf(0x66A8E6, 0xF0CAA4, 0x66C0A4, 0x70AEEA, 0x66A8E6, 0xF0CAA4)
        }
        val deltas = floatArrayOf(0f, 40f, -35f, 110f, 180f, -80f)
        return IntArray(6) { idx ->
            shiftHue(accent, deltas[idx], satMul = 0.82f, lighten = if (dark) 0.04f else 0.16f)
        }
    }

    fun glowPeaks(dark: Boolean): IntArray =
        if (dark) intArrayOf(0x33, 0x1A, 0x21, 0x1E, 0x18, 0x16)
        else intArrayOf(0x57, 0x4A, 0x38, 0x45, 0x2E, 0x2A)

    /** 光晕布局：6 个中心点（0..1 比例） */
    fun glowPositions(layout: Int): Array<FloatArray> = when (layout) {
        1 -> arrayOf(
            floatArrayOf(0.10f, 0.08f), floatArrayOf(0.90f, 0.08f), floatArrayOf(0.10f, 0.92f),
            floatArrayOf(0.90f, 0.92f), floatArrayOf(0.50f, 0.50f), floatArrayOf(0.50f, 0.02f)
        )
        2 -> arrayOf(
            floatArrayOf(0.18f, 0.06f), floatArrayOf(0.50f, 0.02f), floatArrayOf(0.82f, 0.08f),
            floatArrayOf(0.06f, 0.30f), floatArrayOf(0.94f, 0.30f), floatArrayOf(0.50f, 0.20f)
        )
        3 -> arrayOf(
            floatArrayOf(0.18f, 0.94f), floatArrayOf(0.50f, 0.98f), floatArrayOf(0.82f, 0.92f),
            floatArrayOf(0.06f, 0.70f), floatArrayOf(0.94f, 0.70f), floatArrayOf(0.46f, 0.76f)
        )
        4 -> arrayOf(
            floatArrayOf(0.50f, 0.50f), floatArrayOf(0.18f, 0.18f), floatArrayOf(0.82f, 0.18f),
            floatArrayOf(0.18f, 0.82f), floatArrayOf(0.82f, 0.82f), floatArrayOf(0.50f, 0.04f)
        )
        else -> arrayOf(
            floatArrayOf(0.12f, 0.06f), floatArrayOf(0.92f, 0.14f), floatArrayOf(0.22f, 0.68f),
            floatArrayOf(0.84f, 0.92f), floatArrayOf(0.50f, 0.42f), floatArrayOf(0.50f, 0.96f)
        )
    }

    /** 光晕半径系数（相对屏幕宽度 / 高度的比例） */
    val GLOW_RX = floatArrayOf(0.80f, 0.74f, 0.76f, 0.68f, 0.62f, 0.64f)
    val GLOW_RY = floatArrayOf(0.46f, 0.42f, 0.46f, 0.40f, 0.40f, 0.42f)

    /** 光晕是否流动：动态背景开 或 流速 > 0 */
    fun glowAnimating(): Boolean = (bgLive || glowSpeed > 0) && !reduceMotion
    /** 流动速度倍率（12fps 基准下每帧推进的相位） */
    fun glowStep(): Float {
        val base = if (glowSpeed == 0) 0.012f else 0.006f + glowSpeed / 100f * 0.030f
        return base * (if (reduceMotion) 0f else 1f)
    }

    /** 数字字体：细/中/粗 或等宽 */
    fun numberTypeface(mono: Boolean = digitsMono, weight: Int = digitsWeight): Typeface = when {
        mono -> Typeface.MONOSPACE
        weight >= 700 -> Typeface.create("sans-serif", Typeface.BOLD)
        weight >= 400 -> Typeface.create("sans-serif", Typeface.NORMAL)
        else -> Typeface.create("sans-serif-light", Typeface.NORMAL)
    }

    /** 列表密度：设置行 / 微调行上下留白倍率 */
    fun densityScale(): Float = when (density) { 0 -> 0.72f; 2 -> 1.28f; else -> 1f }

    // ---------- 配方（JSON 存 tw_recipes） ----------

    val RECIPE_KEYS = listOf(
        K_CARD_RADIUS, K_CARD_SHADOW, K_CARD_STROKE, K_BG_GLOW, K_BG_DECOR,
        K_CAPSULE_BLUR, K_CAPSULE_RADIUS, K_CAPSULE_ALPHA,
        K_CARD_LENS, K_CARD_3D, K_CARD_GLOSS, K_BG_LIVE,
        K_ACCENT_CUSTOM, K_ACCENT2, K_GLOW_FOLLOW, K_GLOW_COUNT, K_GLOW_LAYOUT, K_GLOW_SIZE,
        K_GLOW_SPEED, K_DECOR_TYPE, K_DECOR_STRENGTH, K_VIGNETTE, K_BG_CUSTOM, K_BG_GRAD_ON,
        K_BG_GRAD1, K_BG_GRAD2, K_BG_GRAD_ANGLE, K_CARD_ALPHA, K_CARD_TINT, K_CARD_GLOSS_PCT,
        K_STROKE_SRC, K_TRACK_ALPHA, K_ICON_RADIUS, K_ICON_GAP
    )

    // ---------- 配置导出/导入要带走的外观键（按存储类型分三类） ----------
    // 视觉类键同时派生 tn_*，这样夜间单独调的那套也能一起带走。
    private val CONFIG_INT_BASE = listOf(
        K_CARD_RADIUS, K_CARD_SHADOW, K_CARD_STROKE, K_BG_GLOW, K_CAPSULE_BLUR, K_CAPSULE_RADIUS,
        K_CAPSULE_ALPHA, K_MOTION_LEVEL, K_CARD_LENS, K_GLOW_COUNT, K_GLOW_LAYOUT, K_GLOW_SIZE,
        K_GLOW_SPEED, K_DECOR_TYPE, K_DECOR_STRENGTH, K_VIGNETTE, K_BG_GRAD_ANGLE,
        K_IMG_BLUR, K_IMG_BRIGHT, K_IMG_DARKEN, K_IMG_SAT, K_IMG_SCALE,
        K_CARD_ALPHA, K_CARD_TINT, K_CARD_GLOSS_PCT, K_STROKE_SRC, K_TRACK_ALPHA,
        K_FONT_SCALE, K_DIGITS_WEIGHT, K_DENSITY, K_NAV_STYLE, K_ICON_RADIUS, K_ICON_GAP
    )
    private val CONFIG_BOOL_BASE = listOf(
        K_BG_DECOR, K_DIGITS_MONO, K_REDUCE_MOTION, K_CARD_3D, K_CARD_GLOSS, K_BG_LIVE,
        K_GLOW_FOLLOW, K_BG_GRAD_ON, K_STATUS_LINK, K_NIGHT
    )
    private val CONFIG_COLOR_BASE = listOf(K_ACCENT_CUSTOM, K_ACCENT2, K_BG_CUSTOM, K_BG_GRAD1, K_BG_GRAD2)

    private fun withNight(keys: List<String>): Set<String> =
        (keys + keys.filter { it in NIGHT_VISUAL_KEYS }.map { nightKey(it) }).toSet()

    val CONFIG_INT_KEYS = withNight(CONFIG_INT_BASE)
    val CONFIG_BOOL_KEYS = withNight(CONFIG_BOOL_BASE)
    val CONFIG_COLOR_KEYS = withNight(CONFIG_COLOR_BASE)

    fun readRecipes(ctx: Context): org.json.JSONArray {
        val raw = prefs(ctx).getString(K_RECIPES, "") ?: ""
        if (raw.isBlank()) return org.json.JSONArray()
        return runCatching { org.json.JSONArray(raw) }.getOrElse { org.json.JSONArray() }
    }

    fun saveRecipes(ctx: Context, arr: org.json.JSONArray) {
        prefs(ctx).edit().putString(K_RECIPES, arr.toString()).apply()
    }

    /** 把当前这套微调快照成一个 JSON（给配方用） */
    fun snapshot(ctx: Context): org.json.JSONObject {
        val p = prefs(ctx)
        val all = p.all
        val o = org.json.JSONObject()
        for (k in RECIPE_KEYS) {
            // 夜间模式下保存配方，取当前“看到的那一套”（夜间值优先，缺省回落白天）
            val ek = effKey(k)
            val v = all[ek] ?: all[k]
            when (v) {
                is Boolean -> o.put(k, v)
                is Int -> o.put(k, v)
                is String -> o.put(k, v)
            }
        }
        return o
    }

    /**
     * 应用一份配方快照：只改「当前正在编辑的那一套」，先清该套的键再写入（未包含的键回到默认）。
     * 白天点改白天套，夜间（开了夜间单独微调）点改夜间套，另一套一个字都不动。
     */
    fun applySnapshot(ctx: Context, o: org.json.JSONObject) {
        val ed = prefs(ctx).edit()
        val base = listOf(
            K_CARD_RADIUS, K_CARD_SHADOW, K_CARD_STROKE, K_BG_GLOW, K_BG_DECOR,
            K_CAPSULE_BLUR, K_CAPSULE_RADIUS, K_CAPSULE_ALPHA,
            K_CARD_LENS, K_CARD_3D, K_CARD_GLOSS, K_BG_LIVE,
            K_ACCENT_CUSTOM, K_ACCENT2, K_GLOW_FOLLOW, K_GLOW_COUNT, K_GLOW_LAYOUT, K_GLOW_SIZE,
            K_GLOW_SPEED, K_DECOR_TYPE, K_DECOR_STRENGTH, K_VIGNETTE, K_BG_CUSTOM, K_BG_GRAD_ON,
            K_BG_GRAD1, K_BG_GRAD2, K_BG_GRAD_ANGLE, K_CARD_ALPHA, K_CARD_TINT, K_CARD_GLOSS_PCT,
            K_STROKE_SRC, K_TRACK_ALPHA, K_ICON_RADIUS, K_ICON_GAP
        )
        for (k in base) {
            // effKey：夜间编辑时落到 tn_*，白天套保持原样
            ed.remove(effKey(k))
        }
        for (k in o.keys()) {
            val v = o.opt(k) ?: continue
            val ek = effKey(k)
            when (v) {
                is Boolean -> ed.putBoolean(ek, v)
                is Int -> ed.putInt(ek, v)
                is Long -> ed.putInt(ek, v.toInt())
                is Double -> ed.putInt(ek, v.toInt())
                is String -> ed.putString(ek, v)
            }
        }
        ed.apply()
        reload(ctx)
    }

    /** 存为夜间套：把当前生效的视觉类键复制到 tn_* */
    fun saveNightCopy(ctx: Context) {
        val p = prefs(ctx)
        val ed = p.edit()
        for (k in NIGHT_VISUAL_KEYS) {
            val nk = nightKey(k)
            when (val v = p.all[k]) {
                is Boolean -> ed.putBoolean(nk, v)
                is Int -> ed.putInt(nk, v)
                null -> ed.remove(nk)
                else -> {}
            }
        }
        ed.putBoolean(K_NIGHT, true).apply()
        reload(ctx)
    }
}

/**
 * 外观微调页顶部的实时预览卡：不依赖其他页面，直接按 UiTweaks 当前值绘制，
 * 滑杆一动就重绘，所见即所得。2.0：背景/光晕/纹理/卡片/导航都按真实参数画。
 */
class TweakPreviewView(context: Context, private val theme: AppTheme) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private val density = resources.displayMetrics.density
    private val scaled = resources.displayMetrics.scaledDensity

    private fun dp(v: Float): Float = v * density
    // scaledDensity 已包含 attachBaseContext 设置的全局字号，不能再乘一次 fontScale（否则双重缩放）
    private fun sp(v: Float): Float = v * scaled

    /** 线性渐变角度（0° = 从左到右，顺时针）→ 起止点 */
    private fun gradPoints(l: Float, t: Float, r: Float, b: Float, deg: Int): FloatArray {
        val rad = Math.toRadians(deg.toDouble())
        val cx = (l + r) / 2f
        val cy = (t + b) / 2f
        val dx = cos(rad).toFloat()
        val dy = sin(rad).toFloat()
        val half = (kotlin.math.abs(r - l) * kotlin.math.abs(dx) + kotlin.math.abs(b - t) * kotlin.math.abs(dy)) / 2f
        return floatArrayOf(cx - dx * half, cy - dy * half, cx + dx * half, cy + dy * half)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val dark = theme.isDark
        val corner = dp(22f)
        rect.set(0f, 0f, w, h)
        path.reset()
        path.addRoundRect(rect, corner, corner, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(path)

        // ---- 背景：底色 / 渐变 / 自定义 ----
        // theme.bg 已由 AppTheme.applyTweaks 叠好自定义底色 / 渐变中间色，深色也做过 bgForDark
        val baseColor = theme.bg
        if (UiTweaks.bgGradOn) {
            val c1 = UiTweaks.parseHex(UiTweaks.bgGrad1, baseColor)
            val c2 = UiTweaks.parseHex(UiTweaks.bgGrad2, baseColor)
            val p = gradPoints(0f, 0f, w, h, UiTweaks.bgGradAngle)
            paint.shader = LinearGradient(p[0], p[1], p[2], p[3], c1, c2, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
        } else {
            canvas.drawColor(baseColor)
        }

        // ---- 光晕：数量 / 布局 / 大小 / 跟随主题色 ----
        val ph = UiTweaks.bgPhase * Math.PI.toFloat() * 2f
        val dx = sin(ph) * w * 0.05f
        val dy = cos(ph) * h * 0.04f
        val palette = UiTweaks.glowPalette(theme.accent, dark)
        val peaks = UiTweaks.glowPeaks(dark)
        val pos = UiTweaks.glowPositions(UiTweaks.glowLayout)
        for (i in 0 until UiTweaks.glowCount) {
            val a = (peaks[i] * UiTweaks.bgGlowScale).toInt().coerceIn(0, 255)
            if (a <= 0) continue
            val color = palette[i]
            val cx = w * pos[i][0] + dx
            val cy = h * pos[i][1] + dy
            val rx = w * UiTweaks.GLOW_RX[i] * UiTweaks.glowSizeK
            val ry = h * UiTweaks.GLOW_RY[i] * UiTweaks.glowSizeK
            canvas.save()
            canvas.scale(1f, ry / rx, cx, cy)
            paint.shader = RadialGradient(
                cx, cy, rx,
                intArrayOf(Color.argb(a, Color.red(color), Color.green(color), Color.blue(color)),
                    Color.argb((a * 0.5f).toInt(), Color.red(color), Color.green(color), Color.blue(color)),
                    Color.TRANSPARENT),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, rx, paint)
            canvas.restore()
        }
        paint.shader = null

        // ---- 装饰纹理 ----
        val ds = (if (UiTweaks.bgDecor) 1f else 0f) * UiTweaks.decorStrength
        if (ds > 0.01f) {
            val ink = if (dark) Color.argb(1, 255, 255, 255) else Color.argb(1, 20, 40, 70)
            when (UiTweaks.decorType) {
                1 -> { // 网格
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = dp(1f)
                    paint.color = UiTweaks.scaleAlpha(ink, 0.085f * ds)
                    var x = 0f
                    while (x < w) { canvas.drawLine(x, 0f, x, h, paint); x += dp(16f) }
                    var y = 0f
                    while (y < h) { canvas.drawLine(0f, y, w, y, paint); y += dp(16f) }
                    paint.style = Paint.Style.FILL
                }
                2 -> { // 点阵
                    paint.color = UiTweaks.scaleAlpha(ink, 0.10f * ds)
                    var y = dp(4f)
                    var row = 0
                    while (y < h) {
                        var x = dp(4f) + (if (row % 2 == 0) 0f else dp(5.5f))
                        while (x < w) { canvas.drawCircle(x, y, dp(1.0f), paint); x += dp(11f) }
                        y += dp(9f); row++
                    }
                }
                3 -> { // 布纹
                    paint.color = UiTweaks.scaleAlpha(ink, 0.07f * ds)
                    var y = 0f
                    while (y < h) { canvas.drawRect(0f, y, w, y + dp(1f), paint); y += dp(3f) }
                    var x = 0f
                    while (x < w) { canvas.drawRect(x, 0f, x + dp(1f), h, paint); x += dp(3f) }
                }
                4 -> { // 纸纹（稀疏细点 + 暖调）
                    paint.color = UiTweaks.scaleAlpha(ink, 0.11f * ds)
                    var i = 0
                    var x = dp(3f)
                    while (x < w) {
                        val yy = ((i * 37) % 100) / 100f * h
                        canvas.drawCircle(x, yy, dp(0.8f), paint)
                        x += dp(5f); i++
                    }
                    paint.color = Color.argb((9 * ds).toInt().coerceIn(0, 255), 150, 110, 60)
                    canvas.drawRect(0f, 0f, w, h, paint)
                }
                else -> { // 噪点
                    paint.color = if (dark) Color.argb(9, 255, 255, 255) else Color.argb(10, 20, 40, 70)
                    paint.color = UiTweaks.scaleAlpha(paint.color, ds)
                    var x = dp(3f)
                    var i = 0
                    while (x < w) {
                        val y = ((i * 37) % 100) / 100f * h
                        canvas.drawCircle(x, y, dp(0.55f), paint)
                        x += dp(7f); i++
                    }
                }
            }
        }

        // ---- 暗角 ----
        if (UiTweaks.vignette > 0.01f) {
            paint.shader = RadialGradient(
                w / 2f, h * 0.46f, max(w, h) * 0.72f,
                intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT,
                    Color.argb((UiTweaks.vignette * 0.55f * 255).toInt().coerceIn(0, 255), 0, 0, 0)),
                floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
        }

        // ---- 示例卡片 ----
        val left = dp(16f)
        val top = dp(14f)
        val right = w - dp(16f)
        val bottom = h - dp(58f)
        val radius = dp(UiTweaks.cardRadiusDp)
        val shadow = UiTweaks.cardShadowScale
        if (shadow > 0f) {
            val layers = 4
            for (k in layers downTo 1) {
                val spread = dp(1.6f) * k * (0.6f + shadow * 0.5f)
                paint.color = Color.argb(((10 + 8 * (layers - k)) * shadow / 2f).toInt().coerceIn(0, 60), 0, 0, 0)
                if (dark) paint.color = Color.argb((18 * shadow).toInt().coerceIn(0, 60), 0, 0, 0)
                rect.set(left - spread * 0.3f, top + dp(3f) - spread * 0.2f + dp(2f) * k * 0.4f,
                    right + spread * 0.3f, bottom + dp(3f) + spread * 0.6f)
                canvas.drawRoundRect(rect, radius + spread * 0.4f, radius + spread * 0.4f, paint)
            }
        }
        rect.set(left, top, right, bottom)
        path.reset()
        path.addRoundRect(rect, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(path)

        // 卡面底色：透明度 / 底色倾向（Pro 棱镜玻璃不吃这两项，预览必须和真机一样不响应）
        val baseCard = if (dark) Color.argb(0xD0, 24, 30, 39) else Color.argb(0xE2, 255, 255, 255)
        val tinted = if (theme.isPro) baseCard else when (UiTweaks.cardTint) {
            1 -> UiTweaks.mixColor(baseCard, baseColor, 0.35f)
            2 -> UiTweaks.mixColor(baseCard, theme.accent, 0.10f)
            else -> baseCard
        }
        paint.shader = null
        paint.color = if (theme.isPro) tinted else UiTweaks.scaleAlpha(tinted, UiTweaks.cardAlphaPct)
        canvas.drawRect(rect, paint)

        // 内部主题色内光（光泽开关 × 强度）
        val gp = if (UiTweaks.cardGloss) UiTweaks.cardGlossPct else 0f
        if (gp > 0.01f) {
            val a1 = ((if (dark) 0x34 else 0x2C) * gp).toInt().coerceIn(0, 255)
            val a2 = ((if (dark) 0x12 else 0x10) * gp).toInt().coerceIn(0, 255)
            val c = theme.accent
            paint.shader = RadialGradient(
                right, top, (right - left) * 0.72f,
                intArrayOf(Color.argb(a1, Color.red(c), Color.green(c), Color.blue(c)),
                    Color.argb(a2, Color.red(c), Color.green(c), Color.blue(c)), Color.TRANSPARENT),
                floatArrayOf(0f, 0.48f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(rect, paint)
            paint.shader = null
        }

        // 卡面纹理 · 光束：一道斜向柔光带
        if (UiTweaks.lensBeam) {
            val bw = (right - left) * 0.42f
            paint.shader = LinearGradient(
                left + bw * 0.6f, top, left + bw * 1.9f, bottom,
                intArrayOf(Color.TRANSPARENT, Color.argb(if (dark) 0x30 else 0x55, 255, 255, 255),
                    Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(rect, paint)
            paint.shader = null
        }

        // 卡面文字
        val padL = left + dp(16f)
        paint.textAlign = Paint.Align.LEFT
        paint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        paint.textSize = sp(10.5f)
        paint.color = if (dark) Color.parseColor("#A6B2C0") else Color.parseColor("#4E5B6B")
        canvas.drawText("今日打开", padL, top + dp(24f), paint)

        paint.typeface = UiTweaks.numberTypeface()
        paint.textSize = sp(30f)
        paint.color = theme.textPrimary
        val num = "26"
        canvas.drawText(num, padL, top + dp(56f), paint)
        val numW = paint.measureText(num)
        paint.textSize = sp(11f)
        paint.color = if (dark) Color.parseColor("#A6B2C0") else Color.parseColor("#4E5B6B")
        canvas.drawText("次", padL + numW + dp(4f), top + dp(56f), paint)

        // 小胶囊（强调色）
        val pill = "12 个应用"
        paint.typeface = Typeface.DEFAULT
        paint.textSize = sp(9.5f)
        val pw = paint.measureText(pill) + dp(16f)
        val phh = dp(20f)
        val pr = RectF(right - dp(14f) - pw, top + dp(13f), right - dp(14f), top + dp(13f) + phh)
        paint.color = UiTweaks.scaleAlpha(theme.accent, 0.16f * UiTweaks.trackAlphaPct)
        canvas.drawRoundRect(pr, phh / 2f, phh / 2f, paint)
        paint.color = theme.accent
        val oldAlign = paint.textAlign
        paint.textAlign = Paint.Align.CENTER
        val fm = paint.fontMetrics
        canvas.drawText(pill, pr.centerX(), pr.centerY() - (fm.ascent + fm.descent) / 2f, paint)
        paint.textAlign = oldAlign

        // 迷你柱状图
        val bars = floatArrayOf(0.42f, 0.68f, 0.52f, 0.86f, 0.60f, 0.96f)
        val chartTop = top + dp(72f)
        val chartBottom = bottom - dp(14f)
        val barArea = (right - left) - dp(32f)
        val gap = dp(8f)
        val barW = (barArea - gap * (bars.size - 1)) / bars.size
        for (i in bars.indices) {
            val bh = (chartBottom - chartTop) * bars[i]
            val bx = padL + i * (barW + gap)
            val br = RectF(bx, chartBottom - bh, bx + barW, chartBottom)
            if (i == bars.size - 1 && UiTweaks.accent2.isNotBlank()) {
                val c2 = UiTweaks.accentForDark(UiTweaks.parseHex(UiTweaks.accent2, theme.accent), dark, baseColor)
                paint.shader = LinearGradient(br.centerX(), br.top, br.centerX(), br.bottom, theme.accent, c2, Shader.TileMode.CLAMP)
                canvas.drawRoundRect(br, dp(4f), dp(4f), paint)
                paint.shader = null
            } else {
                paint.color = if (i == bars.size - 1) theme.accent
                else UiTweaks.scaleAlpha(theme.accent, (if (dark) 0.34f else 0.24f) * UiTweaks.trackAlphaPct)
                canvas.drawRoundRect(br, dp(4f), dp(4f), paint)
            }
        }
        canvas.restore()

        // 卡片描边 / 立体棱
        val strokePx = UiTweaks.cardStrokePx
        if (strokePx > 0.01f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = if (UiTweaks.card3d) max(strokePx, dp(0.7f)) else strokePx
            paint.color = if (UiTweaks.strokeAccent && !theme.isPro) UiTweaks.scaleAlpha(theme.accent, 0.38f)
            else if (dark) Color.argb(0x22, 220, 234, 250) else Color.argb(0x1E, 16, 36, 58)
            rect.set(left + strokePx / 2f, top + strokePx / 2f, right - strokePx / 2f, bottom - strokePx / 2f)
            canvas.drawRoundRect(rect, max(0f, radius - strokePx / 2f), max(0f, radius - strokePx / 2f), paint)
            if (UiTweaks.card3d && UiTweaks.cardGloss) {
                paint.strokeWidth = max(strokePx, dp(1f))
                paint.color = if (UiTweaks.strokeAccent && !theme.isPro) UiTweaks.scaleAlpha(theme.accent, 0.55f)
                else if (dark) Color.argb(0x3A, 255, 255, 255) else Color.argb(0xCC, 255, 255, 255)
                val r2 = max(0f, radius - strokePx / 2f)
                canvas.drawLine(left + r2, top + strokePx / 2f, right - r2, top + strokePx / 2f, paint)
                canvas.drawLine(left + strokePx / 2f, top + r2, left + strokePx / 2f, bottom - r2, paint)
            }
            paint.style = Paint.Style.FILL
        }

        // ---- 底部胶囊导航示例 ----
        val capL = dp(20f)
        val capR = w - dp(20f)
        val capT = h - dp(44f)
        val capB = h - dp(14f)
        val capRad = dp(UiTweaks.capsuleRadiusDp)
        val capColor = if (dark) Color.argb(0xB8, 40, 48, 60) else Color.argb(0xBA, 255, 255, 255)
        val capFill = UiTweaks.scaleAlpha(
            UiTweaks.frostColor(capColor, dark, UiTweaks.capsuleFrost),
            UiTweaks.capsuleAlpha
        )
        paint.color = capFill
        rect.set(capL, capT, capR, capB)
        canvas.drawRoundRect(rect, capRad, capRad, paint)
        if (UiTweaks.card3d && UiTweaks.cardGloss) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1f)
            paint.color = if (dark) Color.argb(0x30, 255, 255, 255) else Color.argb(0x99, 255, 255, 255)
            canvas.drawRoundRect(rect, capRad, capRad, paint)
            paint.style = Paint.Style.FILL
        }
        // 选中滑块
        val labels = listOf("统计", "通知", "桌面", "设置")
        val cellW = (capR - capL - dp(10f)) / labels.size
        val thumb = RectF(capL + dp(5f), capT + dp(5f), capL + dp(5f) + cellW, capB - dp(5f))
        paint.color = UiTweaks.scaleAlpha(if (dark) Color.argb(0x30, 255, 255, 255) else Color.argb(0xD8, 255, 255, 255), UiTweaks.capsuleAlpha)
        canvas.drawRoundRect(thumb, max(0f, capRad - dp(5f)), max(0f, capRad - dp(5f)), paint)
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = sp(10.5f)
        val fm2 = paint.fontMetrics
        val ty = (capT + capB) / 2f - (fm2.ascent + fm2.descent) / 2f
        for (i in labels.indices) {
            val on = i == 0
            val hidden = UiTweaks.navDots && !on
            paint.color = if (on) theme.accent else theme.textSecondary
            paint.typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val cx = capL + dp(5f) + cellW * i + cellW / 2f
            if (hidden) {
                paint.textSize = sp(14f)
                canvas.drawText("·", cx, ty, paint)
                paint.textSize = sp(10.5f)
            } else {
                canvas.drawText(labels[i], cx, ty, paint)
            }
        }
        paint.textAlign = Paint.Align.LEFT

        canvas.restore()
    }
}
