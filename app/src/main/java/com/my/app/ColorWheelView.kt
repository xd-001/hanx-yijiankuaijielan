package com.my.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.view.MotionEvent
import android.view.View
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

/** HSV 圆盘：外圈色相环 + 内方块饱和度/明度，选色滑杆可以继续在下面微调 */
class ColorWheelView(context: Context) : View(context) {
    var onChanged: ((Float, Float, Float) -> Unit)? = null

    private var hue = 0f
    private var sat = 1f
    private var value = 1f

    private val density = resources.displayMetrics.density
    private val ringWidth = 22f * density
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = ringWidth
    }
    private val squarePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        color = Color.WHITE
    }
    private val markShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = 0x66000000
    }
    private val squareRect = RectF()
    private var centerX = 0f
    private var centerY = 0f
    private var outerR = 0f
    private var innerR = 0f
    private var sqLeft = 0f
    private var sqTop = 0f
    private var sqSide = 0f
    private var dragMode = MODE_NONE

    private companion object {
        const val MODE_NONE = 0
        const val MODE_RING = 1
        const val MODE_SQUARE = 2
    }

    fun setHsv(h: Float, s: Float, v: Float) {
        hue = ((h % 360f) + 360f) % 360f
        sat = s.coerceIn(0f, 1f)
        value = v.coerceIn(0f, 1f)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        centerX = w / 2f
        centerY = h / 2f
        outerR = min(w, h) / 2f - 2f * density
        innerR = (outerR - ringWidth - 5f * density).coerceAtLeast(8f)
        sqSide = innerR * 1.32f
        sqLeft = centerX - sqSide / 2f
        sqTop = centerY - sqSide / 2f
        squareRect.set(sqLeft, sqTop, sqLeft + sqSide, sqTop + sqSide)
        val colors = IntArray(7) { i -> Color.HSVToColor(floatArrayOf((i * 60f) % 360f, 1f, 1f)) }
        ringPaint.shader = SweepGradient(centerX, centerY, colors, null)
        squarePaint.shader = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (outerR <= 0f) return
        // 色相环
        canvas.drawCircle(centerX, centerY, outerR - ringWidth / 2f, ringPaint)

        // 饱和度 / 明度方块：白→纯色（横），透明→黑（纵）
        val pure = Color.HSVToColor(floatArrayOf(hue, 1f, 1f))
        squarePaint.shader = LinearGradient(
            sqLeft, sqTop, sqLeft + sqSide, sqTop,
            Color.WHITE, pure, Shader.TileMode.CLAMP
        )
        canvas.drawRect(squareRect, squarePaint)
        squarePaint.shader = LinearGradient(
            sqLeft, sqTop, sqLeft, sqTop + sqSide,
            Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP
        )
        canvas.drawRect(squareRect, squarePaint)
        squarePaint.shader = null

        // 色相环指针
        val rad = Math.toRadians(hue.toDouble())
        val hx = centerX + ((outerR - ringWidth / 2f) * kotlin.math.cos(rad)).toFloat()
        val hy = centerY + ((outerR - ringWidth / 2f) * kotlin.math.sin(rad)).toFloat()
        val markR = ringWidth * 0.34f
        canvas.drawCircle(hx, hy, markR, markPaint)
        canvas.drawCircle(hx, hy, markR, markShadow)

        // 方块指针
        val sx = sqLeft + sat * sqSide
        val sy = sqTop + (1f - value) * sqSide
        val sqMarkR = 9f * density
        canvas.drawCircle(sx, sy, sqMarkR, markPaint)
        canvas.drawCircle(sx, sy, sqMarkR, markShadow)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragMode = pickMode(event.x, event.y)
                if (dragMode == MODE_NONE) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                updateFromTouch(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragMode == MODE_NONE) return false
                updateFromTouch(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragMode != MODE_NONE) parent?.requestDisallowInterceptTouchEvent(false)
                dragMode = MODE_NONE
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun pickMode(x: Float, y: Float): Int {
        val dx = x - centerX
        val dy = y - centerY
        val r = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (r >= innerR - ringWidth * 0.35f && r <= outerR + ringWidth * 0.35f) return MODE_RING
        if (squareRect.contains(x, y) || squareRect.left - 12f * density <= x &&
            x <= squareRect.right + 12f * density && sqTop - 12f * density <= y &&
            y <= squareRect.bottom + 12f * density
        ) return MODE_SQUARE
        return MODE_NONE
    }

    private fun updateFromTouch(x: Float, y: Float) {
        if (dragMode == MODE_RING) {
            var deg = Math.toDegrees(atan2((y - centerY).toDouble(), (x - centerX).toDouble())).toFloat()
            if (deg < 0f) deg += 360f
            hue = deg
        } else if (dragMode == MODE_SQUARE) {
            sat = ((x - sqLeft) / sqSide).coerceIn(0f, 1f)
            value = (1f - (y - sqTop) / sqSide).coerceIn(0f, 1f)
        }
        invalidate()
        onChanged?.invoke(hue, sat, value)
    }
}
