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
 * app-craft-clear V5C 的 Z1.5「主角光学透镜」底。
 *
 * 全屏只给今日概览这一张卡用：柔和白玻璃上，右上透一点海盐蓝、
 * 左下透一点海玻璃青、顶部透一点暖象牙；浓度压到 0.14~0.24，
 * 不抢 L1 大数字，也不做厚白反光塑料边。
 */
class ClearHeroDrawable(
    private val radiusPx: Float,
    private val dark: Boolean = false
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()

    private fun bloom(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, color: Int, a0: Int, a1: Int) {
        // 直接画径向渐变圆：不使用 canvas.scale，避免不同 ROM 对 shader 局部矩阵处理不一致
        paint.shader = RadialGradient(
            cx, cy, rx,
            intArrayOf(Color.argb(a0, Color.red(color), Color.green(color), Color.blue(color)),
                Color.argb(a1, Color.red(color), Color.green(color), Color.blue(color)),
                Color.TRANSPARENT),
            floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, rx, paint)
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
            bloom(canvas, rect.left + w * 0.14f, rect.top + h * 0.92f, w * 0.62f, h * 0.95f, 0x24A880, 0x38, 0x12)
            bloom(canvas, rect.left + w * 0.88f, rect.top + h * 0.12f, w * 0.62f, h * 0.95f, 0x3890EC, 0x42, 0x15)
        } else {
            paint.shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                // 卡片本体更透：上 60% → 中 35% → 下 58%，背景天光能穿进来
                intArrayOf(Color.argb(0x99, 255, 255, 255), Color.argb(0x59, 246, 251, 255), Color.argb(0x94, 255, 255, 255)),
                floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(rect, paint)
            // 参考图的三团独立内光：左下海玻璃青、右上透海蓝、顶部暖象牙
            bloom(canvas, rect.left + w * 0.16f, rect.top + h * 0.94f, w * 0.52f, h, 0x2CAC88, 0x66, 0x24)
            bloom(canvas, rect.left + w * 0.86f, rect.top + h * 0.10f, w * 0.52f, h, 0x3890E8, 0x70, 0x2A)
            bloom(canvas, rect.left + w * 0.52f, rect.top + h * 0.05f, w * 0.40f, h, 0xF4C698, 0x3D, 0x14)
        }
        canvas.restore()

        // 表镜薄边：只留 1px 低对比的冷色轮廓，不画厚白渐变
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = Math.max(1f, radiusPx / 20f)
        paint.color = if (dark) Color.argb(0x2E, 200, 226, 252) else Color.argb(0x1F, 24, 92, 164)
        paint.shader = null
        canvas.drawRoundRect(rect, radiusPx, radiusPx, paint)
        paint.style = Paint.Style.FILL
    }

    // 基类要求实现；不把系统设置的 alpha 写进共享 paint，否则 Hero 白底和光晕会永久变淡
    override fun setAlpha(alpha: Int) {}

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
