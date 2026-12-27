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

/**
 * app-craft-pro V3「prism glass」：
 *  - 中性清透玻璃底：浅色 68% → 32% → 56%，暗夜 Obsidian Mica；
 *  - 顶/左 1.4px 镜面亮棱，右下沉入底色；
 *  - 主角卡内部只透一团 24% 同色柔光，绝不整张铺厚牛奶白。
 */
class ProGlassDrawable(
    private val radiusPx: Float,
    private val dark: Boolean,
    private val heroTint: Int? = null,
    private val strokePx: Float = 3.6f
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()

    private fun ellipticalGlow(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, color: Int) {
        val gk = if (UiTweaks.cardGloss) UiTweaks.cardGlossPct else 0f
        if (gk <= 0.01f) return
        val a0 = ((if (dark) 0x42 else 0x4D) * gk).toInt().coerceIn(0, 255)
        val a1 = ((if (dark) 0x15 else 0x18) * gk).toInt().coerceIn(0, 255)
        canvas.save()
        canvas.scale(1f, ry / rx, cx, cy)
        paint.shader = RadialGradient(
            cx, cy, rx,
            intArrayOf(
                Color.argb(a0, Color.red(color), Color.green(color), Color.blue(color)),
                Color.argb(a1, Color.red(color), Color.green(color), Color.blue(color)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.47f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, rx, paint)
        canvas.restore()
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        val w = rect.width()
        val h = rect.height()
        path.reset()
        path.addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW)
        paint.alpha = 255
        paint.style = Paint.Style.FILL
        paint.colorFilter = null
        canvas.save()
        canvas.clipPath(path)

        if (dark) {
            // Obsidian Mica：顶左微亮、中间深色通透、底端一点反光
            paint.shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(
                    Color.argb(if (UiTweaks.card3d) 0x1C else 0x0A, 255, 255, 255),
                    Color.argb(0x9C, 20, 26, 38),
                    Color.argb(if (UiTweaks.card3d) 0x1A else 0x0A, 255, 255, 255)
                ),
                floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP
            )
        } else {
            paint.shader = if (UiTweaks.card3d) LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(
                    Color.argb(0xAD, 255, 255, 255),
                    Color.argb(0x52, 240, 248, 255),
                    Color.argb(0x8F, 255, 255, 255)
                ),
                floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP
            ) else LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(Color.argb(0x6A, 255, 255, 255), Color.argb(0x6A, 240, 248, 255)),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(rect, paint)

        // 只有 1–2 张核心卡：内部从左上透一团翡翠/暖橙光；仅占约 20% 的视觉面积
        if (UiTweaks.cardGloss) heroTint?.let { tint ->
            ellipticalGlow(
                canvas,
                rect.left + w * 0.20f, rect.top + h * 0.24f,
                w * 0.74f, h * 1.02f, tint
            )
            // 右上角一点暖象牙光，和背后的暖杏散景呼应
            if (!dark) {
                canvas.save()
                canvas.scale(1f, (h * 0.9f) / (w * 0.50f), rect.left + w * 0.86f, rect.top + h * 0.18f)
                paint.shader = RadialGradient(
                    rect.left + w * 0.86f, rect.top + h * 0.18f, w * 0.50f,
                    intArrayOf(Color.argb(0x2B, 255, 180, 116), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawCircle(rect.left + w * 0.86f, rect.top + h * 0.18f, w * 0.50f, paint)
                canvas.restore()
            }
        }
        if (UiTweaks.lensBeam) {
            val bw = w * 0.42f
            paint.shader = LinearGradient(
                rect.left + bw * 0.55f, rect.top, rect.left + bw * 1.95f, rect.bottom,
                intArrayOf(Color.TRANSPARENT, Color.argb(if (dark) 0x34 else 0x5A, 255, 255, 255), Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(rect, paint)
        }
        canvas.restore()

        // 顶左镜面亮棱：1.4dp 的细边，左上接近纯白，右下自然退下（描边关闭/无立体感时不画）
        if (strokePx <= 0.01f || (!UiTweaks.card3d && !UiTweaks.cardGloss)) return
        val inset = strokePx / 2f
        val br = RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = strokePx
        paint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            if (dark) intArrayOf(
                Color.argb(0xB3, 255, 255, 255), Color.argb(0x66, 255, 255, 255),
                Color.argb(0x1A, 255, 255, 255), Color.argb(0x40, 255, 255, 255)
            ) else intArrayOf(
                Color.argb(0xF8, 255, 255, 255), Color.argb(0xD0, 255, 255, 255),
                Color.argb(0x52, 255, 255, 255), Color.argb(0xC4, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.30f, 0.68f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(br, (radiusPx - inset).coerceAtLeast(0f), (radiusPx - inset).coerceAtLeast(0f), paint)

        // 顶部内缘：再补一道极细的实白，让玻璃有真正 1.6px 的受光上沿
        paint.shader = LinearGradient(
            br.left, br.top, br.right, br.top,
            intArrayOf(Color.TRANSPARENT, Color.argb(if (dark) 0x55 else 0xFA, 255, 255, 255),
                Color.argb(if (dark) 0x25 else 0x88, 255, 255, 255), Color.TRANSPARENT),
            floatArrayOf(0f, 0.16f, 0.84f, 1f), Shader.TileMode.CLAMP
        )
        paint.strokeWidth = (strokePx * 0.72f).coerceAtLeast(1.5f)
        canvas.drawLine(br.left + radiusPx * 0.62f, br.top + strokePx * 0.52f,
            br.right - radiusPx * 0.62f, br.top + strokePx * 0.52f, paint)
        paint.style = Paint.Style.FILL
        paint.shader = null
    }

    override fun setAlpha(alpha: Int) {
        // Pro 玻璃使用局部渐变 alpha；不要用外部 alpha 污染共享画笔
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
