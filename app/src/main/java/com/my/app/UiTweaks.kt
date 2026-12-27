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
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * 外观微调：独立于「风格 / 背景 / 主题色」的连续参数层。
 *
 * 所有键都有默认值且默认值 = 改动前的现状（半径 16、阴影 100%、描边 1px、光晕 100%、装饰开…），
 * 没动过的旧用户打开就是原来的样子。全局一套，Clear / Pro 共用（本来滑杆就去改各自
 * 皮肤下的统一入口，不按皮肤分别存）。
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
    /** 离开外观微调时指定重建后落到哪一页 / 滚动位置（-1 = 不指定） */
    var forcePage = -1
    var forceScrollY = 0

    fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun reload(ctx: Context) {
        val p = prefs(ctx)
        val density = ctx.resources.displayMetrics.density.coerceAtLeast(0.5f)
        cardRadiusDp = p.getInt(K_CARD_RADIUS, DEF_CARD_RADIUS.toInt()).coerceIn(4, 34).toFloat()
        cardShadowScale = p.getInt(K_CARD_SHADOW, DEF_CARD_SHADOW).coerceIn(0, 180) / 100f
        cardStrokeDp = p.getInt(K_CARD_STROKE, DEF_CARD_STROKE).coerceIn(0, 30) / 10f
        cardStrokePx = cardStrokeDp * density
        bgGlowScale = p.getInt(K_BG_GLOW, DEF_BG_GLOW).coerceIn(0, 160) / 100f
        bgDecor = p.getBoolean(K_BG_DECOR, true)
        capsuleFrost = p.getInt(K_CAPSULE_BLUR, DEF_CAPSULE_BLUR).coerceIn(0, 100) / 100f
        capsuleRadiusDp = p.getInt(K_CAPSULE_RADIUS, DEF_CAPSULE_RADIUS.toInt()).coerceIn(6, 34).toFloat()
        capsuleDeltaDp = capsuleRadiusDp - DEF_CAPSULE_RADIUS
        capsuleAlpha = p.getInt(K_CAPSULE_ALPHA, DEF_CAPSULE_ALPHA).coerceIn(40, 100) / 100f
        digitsMono = p.getBoolean(K_DIGITS_MONO, false)
        reduceMotion = p.getBoolean(K_REDUCE_MOTION, false)
        motionLevel = p.getInt(K_MOTION_LEVEL, DEF_MOTION_LEVEL).coerceIn(0, 3)
        lensBeam = p.getInt(K_CARD_LENS, 0) == 1
        card3d = p.getBoolean(K_CARD_3D, true)
        cardGloss = p.getBoolean(K_CARD_GLOSS, true)
        bgLive = p.getBoolean(K_BG_LIVE, false)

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

    fun reset(ctx: Context) {
        prefs(ctx).edit()
            .remove(K_CARD_RADIUS).remove(K_CARD_SHADOW).remove(K_CARD_STROKE)
            .remove(K_BG_GLOW).remove(K_BG_DECOR)
            .remove(K_CAPSULE_BLUR).remove(K_CAPSULE_RADIUS).remove(K_CAPSULE_ALPHA)
            .remove(K_DIGITS_MONO).remove(K_REDUCE_MOTION).remove(K_MOTION_LEVEL)
            .remove(K_CARD_LENS).remove(K_CARD_3D).remove(K_CARD_GLOSS).remove(K_BG_LIVE)
            .apply()
        reload(ctx)
    }

    fun isDefault(ctx: Context): Boolean {
        val p = prefs(ctx)
        return !p.contains(K_CARD_RADIUS) && !p.contains(K_CARD_SHADOW) && !p.contains(K_CARD_STROKE) &&
            !p.contains(K_BG_GLOW) && !p.contains(K_BG_DECOR) &&
            !p.contains(K_CAPSULE_BLUR) && !p.contains(K_CAPSULE_RADIUS) && !p.contains(K_CAPSULE_ALPHA) &&
            !p.contains(K_DIGITS_MONO) && !p.contains(K_REDUCE_MOTION) && !p.contains(K_MOTION_LEVEL) &&
            !p.contains(K_CARD_LENS) && !p.contains(K_CARD_3D) && !p.contains(K_CARD_GLOSS) && !p.contains(K_BG_LIVE)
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
}

/**
 * 外观微调页顶部的实时预览卡：不依赖其他页面，直接按 UiTweaks 当前值绘制，
 * 滑杆一动就重绘，所见即所得。仿照参考面板：一张示例卡 + 底部四格胶囊栏。
 */
class TweakPreviewView(context: Context, private val theme: AppTheme) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private val density = resources.displayMetrics.density
    private val scaled = resources.displayMetrics.scaledDensity

    private fun dp(v: Float): Float = v * density
    private fun sp(v: Float): Float = v * scaled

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

        // ---- 背景：底色 + 光晕（强度/动态/装饰跟随当前值）----
        canvas.drawColor(if (dark) Color.parseColor("#0C1016") else theme.bg)
        val ph = UiTweaks.bgPhase * Math.PI.toFloat() * 2f
        val dx = sin(ph) * w * 0.05f
        val dy = cos(ph) * h * 0.04f
        fun sky(cx: Float, cy: Float, r: Float, color: Int, peak: Int) {
            val a = (peak * UiTweaks.bgGlowScale).toInt().coerceIn(0, 255)
            if (a <= 0) return
            paint.shader = RadialGradient(
                cx + dx, cy + dy, r,
                intArrayOf(Color.argb(a, Color.red(color), Color.green(color), Color.blue(color)),
                    Color.argb((a * 0.5f).toInt(), Color.red(color), Color.green(color), Color.blue(color)),
                    Color.TRANSPARENT),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx + dx, cy + dy, r, paint)
        }
        if (dark) {
            sky(w * 0.16f, h * 0.12f, w * 0.70f, 0x2E7AD0, 0x36)
            sky(w * 0.88f, h * 0.26f, w * 0.60f, 0xC08A5C, 0x1C)
            sky(w * 0.30f, h * 0.84f, w * 0.66f, 0x1C9270, 0x24)
        } else {
            sky(w * 0.14f, h * 0.08f, w * 0.66f, 0x66A8E6, 0x5C)
            sky(w * 0.90f, h * 0.20f, w * 0.62f, 0xF0CAA4, 0x4E)
            sky(w * 0.26f, h * 0.84f, w * 0.64f, 0x66C0A4, 0x3A)
        }
        if (UiTweaks.bgDecor) {
            // 细颗粒噪点：用稀疏点模拟，不确定随机（每帧一致）
            paint.shader = null
            paint.color = if (dark) Color.argb(9, 255, 255, 255) else Color.argb(10, 20, 40, 70)
            var x = dp(3f)
            var i = 0
            while (x < w) {
                val y = ((i * 37) % 100) / 100f * h
                canvas.drawCircle(x, y, dp(0.55f), paint)
                x += dp(7f)
                i++
            }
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
                paint.color = Color.argb((10 + 8 * (layers - k)) * shadow.toInt().coerceAtLeast(1) / 2, 0, 0, 0)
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

        // 卡面底色（Clear 半透明纸面感）
        val cardBase = if (dark) Color.argb(0xD0, 24, 30, 39) else Color.argb(0xE2, 255, 255, 255)
        paint.shader = null
        paint.color = cardBase
        canvas.drawRect(rect, paint)

        // 内部主题色内光（光泽开关控制）
        if (UiTweaks.cardGloss) {
            val a1 = if (dark) 0x34 else 0x2C
            val a2 = if (dark) 0x12 else 0x10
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

        val numType = if (UiTweaks.digitsMono) Typeface.MONOSPACE
        else Typeface.create("sans-serif-light", Typeface.NORMAL)
        paint.typeface = numType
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
        paint.textSize = sp(9.5f)
        val pw = paint.measureText(pill) + dp(16f)
        val phh = dp(20f)
        val pr = RectF(right - dp(14f) - pw, top + dp(13f), right - dp(14f), top + dp(13f) + phh)
        paint.color = UiTweaks.scaleAlpha(theme.accent, 0.16f)
        canvas.drawRoundRect(pr, phh / 2f, phh / 2f, paint)
        paint.color = theme.accent
        val oldAlign = paint.textAlign
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT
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
            paint.color = if (i == bars.size - 1) theme.accent
            else UiTweaks.scaleAlpha(theme.accent, if (dark) 0.34f else 0.24f)
            canvas.drawRoundRect(br, dp(4f), dp(4f), paint)
        }
        canvas.restore()

        // 卡片描边 / 立体棱
        val strokePx = UiTweaks.cardStrokePx
        if (strokePx > 0.01f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = if (UiTweaks.card3d) max(strokePx, dp(0.8f)) else strokePx
            paint.color = if (dark) Color.argb(0x22, 220, 234, 250) else Color.argb(0x1E, 16, 36, 58)
            rect.set(left + strokePx / 2f, top + strokePx / 2f, right - strokePx / 2f, bottom - strokePx / 2f)
            canvas.drawRoundRect(rect, max(0f, radius - strokePx / 2f), max(0f, radius - strokePx / 2f), paint)
            if (UiTweaks.card3d && UiTweaks.cardGloss) {
                // 顶/左高光棱
                paint.strokeWidth = max(strokePx, dp(1f))
                paint.color = if (dark) Color.argb(0x3A, 255, 255, 255) else Color.argb(0xCC, 255, 255, 255)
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
            paint.color = if (i == 0) theme.accent else theme.textSecondary
            paint.typeface = if (i == 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val cx = capL + dp(5f) + cellW * i + cellW / 2f
            canvas.drawText(labels[i], cx, ty, paint)
        }
        paint.textAlign = Paint.Align.LEFT

        canvas.restore()
    }
}
