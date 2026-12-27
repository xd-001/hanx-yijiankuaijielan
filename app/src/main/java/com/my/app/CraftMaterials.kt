package com.my.app

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/** 同一主题色派生出的邻近色：主光用强调色，侧光沿色相环偏 32°。 */
private fun analogAccent(color: Int, delta: Float): Int {
    val hsv = FloatArray(3)
    Color.colorToHSV(color, hsv)
    hsv[0] = (hsv[0] + delta + 360f) % 360f
    // 大面积光晕的邻近色只轻轻偏一点，避免一冷一暖出现第二块强色
    hsv[1] = (hsv[1] * 0.66f).coerceIn(0f, 1f)
    return Color.HSVToColor(hsv)
}

/**
 * 小面积强调色 → 大面积光晕用的柔化色：
 * 提亮同时降饱和。原来的鲜绿/玫红/橙直接铺满整张卡会显得很重。
 */
private fun glowAccent(color: Int, amount: Float): Int {
    val hsv = FloatArray(3)
    Color.colorToHSV(color, hsv)
    hsv[1] = (hsv[1] * 0.68f).coerceIn(0f, 1f)
    hsv[2] = (hsv[2] + (1f - hsv[2]) * amount).coerceAtMost(1f)
    return Color.HSVToColor(hsv)
}

/** 内光强度倍率（tw_card_gloss_pct），并受总开关 cardGloss 控制 */
private fun glossK(): Float = if (UiTweaks.cardGloss) UiTweaks.cardGlossPct else 0f
private fun gA(base: Int, k: Float): Int = (base * k).toInt().coerceIn(0, 255)

/** 卡面纹理 · 光束：一道斜向柔光带，clip 到卡片圆角之后调用 */
private fun drawBeam(canvas: Canvas, rect: RectF, paint: Paint) {
    if (!UiTweaks.lensBeam) return
    val w = rect.width()
    val h = rect.height()
    val bw = w * 0.42f
    paint.shader = LinearGradient(
        rect.left + bw * 0.55f, rect.top,
        rect.left + bw * 1.95f, rect.bottom,
        intArrayOf(Color.TRANSPARENT, Color.argb(0x55, 255, 255, 255), Color.TRANSPARENT),
        floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
    )
    canvas.drawRect(rect.left, rect.top, rect.right, rect.bottom, paint)
    paint.shader = null
}

/**
 * app-craft-clear V5C 的 Z1.5「主角光学透镜」底。
 *
 * 光晕不再写死蓝/绿：主光来自主题色，左下侧光来自同色相偏移的邻近色。
 * 轻色底上保留 60%→35%→58% 的通透渐变；深色底用炭蓝玻璃 + 两团冷光。
 */
class ClearHeroDrawable(
    private val radiusPx: Float,
    private val dark: Boolean = false,
    private val accent: Int = 0xFF1565C0.toInt(),
    private val strokePx: Float = -1f
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private val mainGlow = glowAccent(accent, if (dark) 0.06f else 0.16f)
    private val sideGlow = analogAccent(mainGlow, -26f)

    private fun bloom(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int, a0: Int, a1: Int) {
        paint.shader = RadialGradient(
            cx, cy, radius,
            intArrayOf(Color.argb(a0, Color.red(color), Color.green(color), Color.blue(color)),
                Color.argb(a1, Color.red(color), Color.green(color), Color.blue(color)),
                Color.TRANSPARENT),
            floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius, paint)
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        paint.alpha = 255
        rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        path.reset()
        path.addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW)
        val w = rect.width()
        val h = rect.height()
        canvas.save()
        canvas.clipPath(path)
        paint.style = Paint.Style.FILL
        if (dark) {
            paint.shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(Color.argb(0xC7, 32, 42, 56), Color.argb(0xA8, 20, 27, 37), Color.argb(0xC2, 28, 38, 50)),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(rect, paint)
            val gk = glossK()
            if (gk > 0.01f) {
                bloom(canvas, rect.left + w * 0.16f, rect.top + h * 0.94f, w * 0.52f, sideGlow, gA(0x52, gk), gA(0x1C, gk))
                bloom(canvas, rect.left + w * 0.86f, rect.top + h * 0.10f, w * 0.52f, mainGlow, gA(0x5A, gk), gA(0x20, gk))
            }
            drawBeam(canvas, rect, paint)
        } else {
            paint.shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                // 卡片本体更透：上 60% → 中 35% → 下 58%
                intArrayOf(Color.argb(0x99, 255, 255, 255), Color.argb(0x59, 246, 251, 255), Color.argb(0x94, 255, 255, 255)),
                floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(rect, paint)
            // 左下邻近色、右上主题色、顶部一点同色柔光
            val gk = glossK()
            if (gk > 0.01f) {
                bloom(canvas, rect.left + w * 0.16f, rect.top + h * 0.94f, w * 0.52f, sideGlow, gA(0x66, gk), gA(0x24, gk))
                bloom(canvas, rect.left + w * 0.86f, rect.top + h * 0.10f, w * 0.52f, mainGlow, gA(0x70, gk), gA(0x2A, gk))
                bloom(canvas, rect.left + w * 0.52f, rect.top + h * 0.05f, w * 0.40f, mainGlow, gA(0x30, gk), gA(0x10, gk))
            }
            drawBeam(canvas, rect, paint)
        }
        canvas.restore()

        // 表镜薄边：只留 1px 低对比的冷色轮廓，不画厚白渐变（描边滑杆为 0 时整条省掉）
        val sw = if (strokePx >= 0f) strokePx else Math.max(1f, radiusPx / 20f)
        if (sw > 0.01f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = sw
            paint.color = if (UiTweaks.strokeAccent) Color.argb(0x66, Color.red(accent), Color.green(accent), Color.blue(accent))
            else if (dark) Color.argb(0x2E, 200, 226, 252) else Color.argb(0x1F, 24, 92, 164)
            paint.shader = null
            canvas.drawRoundRect(rect, radiusPx, radiusPx, paint)
            paint.style = Paint.Style.FILL
        }
    }

    // 基类要求实现；不把系统设置的 alpha 写进共享 paint，否则 Hero 白底和光晕会永久变淡
    override fun setAlpha(alpha: Int) {}

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Clear 的阅读卡：稳定的半透明纸面 + 比 Hero 更淡的同一主题色内光。
 * 用于排行大卡以及设置等所有 glassCard 框体；Hero 仍是唯一的高浓度主角。
 */
class ClearCardDrawable(
    private val radiusPx: Float,
    private val accent: Int,
    private val dark: Boolean,
    private val baseColor: Int,
    private val strokePx: Float = -1f
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private val mainGlow = glowAccent(accent, if (dark) 0.06f else 0.16f)
    private val sideGlow = analogAccent(mainGlow, -26f)

    private fun bloom(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int, a0: Int, a1: Int) {
        paint.shader = RadialGradient(
            cx, cy, radius,
            intArrayOf(Color.argb(a0, Color.red(color), Color.green(color), Color.blue(color)),
                Color.argb(a1, Color.red(color), Color.green(color), Color.blue(color)),
                Color.TRANSPARENT),
            floatArrayOf(0f, 0.50f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius, paint)
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        paint.alpha = 255
        rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        path.reset()
        path.addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW)
        val w = rect.width()
        val h = rect.height()
        canvas.save()
        canvas.clipPath(path)
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = baseColor
        canvas.drawRect(rect, paint)
        // 克制内光：只在框的对角各透一团，浓度约 Hero 的四成
        val gk = glossK()
        if (gk > 0.01f) {
            bloom(canvas, rect.left + w * 0.86f, rect.top + h * 0.12f, w * 0.58f, mainGlow,
                gA(if (dark) 0x30 else 0x28, gk), gA(if (dark) 0x0F else 0x0C, gk))
            bloom(canvas, rect.left + w * 0.14f, rect.top + h * 0.92f, w * 0.58f, sideGlow,
                gA(if (dark) 0x26 else 0x22, gk), gA(if (dark) 0x0B else 0x0A, gk))
        }
        drawBeam(canvas, rect, paint)
        canvas.restore()

        val sw = if (strokePx >= 0f) strokePx else Math.max(1f, radiusPx / 20f)
        if (sw > 0.01f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = sw
            paint.color = if (UiTweaks.strokeAccent) Color.argb(0x59, Color.red(accent), Color.green(accent), Color.blue(accent))
            else if (dark) Color.argb(0x17, 220, 234, 250) else Color.argb(0x11, 16, 36, 58)
            paint.shader = null
            canvas.drawRoundRect(rect, radiusPx, radiusPx, paint)
            paint.style = Paint.Style.FILL
        }
    }

    override fun setAlpha(alpha: Int) {}

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
