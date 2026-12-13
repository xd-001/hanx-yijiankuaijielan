package com.my.app

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.min

/**
 * 顶+左镜面高光棱（空间液态玻璃「正面清透 + 斜上方打光」的命门）。
 *
 * 对应 app-craft-pro 的 --glass-bevel：
 *   inset 0 1.6px 0 rgba(255,255,255,0.98)   ← 顶边 1.6px 近纯白
 *   inset 1.4px 0 0 rgba(255,255,255,0.85)   ← 左边 1.4px 白
 *
 * 关键：不是整圈描边，而是「只在顶边和左边」拉两条细白高光，模拟一束光从左上斜照下来。
 * 右下保持干净，玻璃就有「上亮下暗」的立体厚度，而不是一圈塑料描边。
 */
class LiquidRim(
    private val radius: Float,
    private val strokePx: Float,
    rimLightTop: Int,   // 顶边高光
    rimLightLeft: Int   // 左边高光
) : Drawable() {

    private val topPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        color = rimLightTop
    }
    private val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        color = rimLightLeft
    }
    private val rect = RectF()

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        super.onBoundsChange(bounds)
        rect.set(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
    }

    override fun draw(canvas: Canvas) {
        val r = min(radius, rect.width() / 2f)
        val inset = strokePx / 2f

        // 顶边：水平白线，两端略收进（避开圆角，让圆角处自然过渡）
        val topPath = Path().apply {
            moveTo(rect.left + r, rect.top + inset)
            lineTo(rect.right - r, rect.top + inset)
        }
        canvas.drawPath(topPath, topPaint)

        // 左边：垂直白线
        val leftPath = Path().apply {
            moveTo(rect.left + inset, rect.top + r)
            lineTo(rect.left + inset, rect.bottom - r)
        }
        canvas.drawPath(leftPath, leftPaint)
    }

    override fun setAlpha(alpha: Int) {
        topPaint.alpha = alpha
        leftPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        topPaint.colorFilter = colorFilter
        leftPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
