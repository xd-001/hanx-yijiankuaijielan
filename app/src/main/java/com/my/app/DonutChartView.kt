package com.my.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.View

/**
 * 环形占比图：中间放总次数，外面按各应用占比分色。
 * 不引第三方图表库，自己画，省得为一个图多背几 MB。
 */
class DonutChartView(context: Context) : View(context) {

    data class Slice(val value: Int, val color: Int)

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()

    private var slices: List<Slice> = emptyList()
    /** 每个扇区的 [起始角, 扫过角]，供点击命中判断 */
    private var arcs: List<Pair<Float, Float>> = emptyList()
    /** 点中某个扇区时回调，参数是它在 slices 里的下标 */
    var onSliceClick: ((Int) -> Unit)? = null
    /** 点中间那块（数字）时回调，用来「回到全部」 */
    var onCenterClick: (() -> Unit)? = null
    private var lastRadius = 0f
    private var lastStroke = 0f
    private var centerValue = ""
    private var centerLabel = ""
    private var trackColor = Color.parseColor("#2A2A2E")
    private var primaryColor = Color.WHITE
    private var secondaryColor = Color.GRAY

    fun setColors(track: Int, primary: Int, secondary: Int) {
        trackColor = track
        primaryColor = primary
        secondaryColor = secondary
        invalidate()
    }

    fun setData(list: List<Slice>, value: String, label: String) {
        slices = list.filter { it.value > 0 }
        centerValue = value
        centerLabel = label
        invalidate()
    }

    private fun dp(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        setMeasuredDimension(measuredWidth, dp(190f).toInt())
    }

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.action != android.view.MotionEvent.ACTION_DOWN) return true
        if (arcs.isEmpty()) return true
        val cx = width / 2f
        val cy = height / 2f
        val dx = event.x - cx
        val dy = event.y - cy
        val dist = kotlin.math.hypot(dx, dy)
        // 只在环带上响应，点中心数字不算
        val inner = lastRadius - lastStroke / 2f - dp(6f)
        val outer = lastRadius + lastStroke / 2f + dp(6f)
        // 中心区域：点数字 = 回到全部
        if (dist < inner) {
            onCenterClick?.invoke()
            return true
        }
        if (dist > outer) return true

        var deg = Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()).toFloat() + 90f
        if (deg < 0) deg += 360f
        for ((i, arc) in arcs.withIndex()) {
            val start = (arc.first + 90f + 360f) % 360f
            val sweep = arc.second
            val delta = (deg - start + 360f) % 360f
            if (delta <= sweep) {
                onSliceClick?.invoke(i)
                return true
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val total = slices.sumOf { it.value }
        val cx = width / 2f
        val cy = height / 2f
        val stroke = dp(20f)
        val radius = minOf(cx, cy) - stroke / 2f - dp(6f)

        // 底环：没数据时也能看出这是个图
        arcPaint.style = Paint.Style.STROKE
        arcPaint.strokeWidth = stroke
        arcPaint.color = trackColor
        canvas.drawCircle(cx, cy, radius, arcPaint)

        rect.set(cx - radius, cy - radius, cx + radius, cy + radius)

        lastRadius = radius
        lastStroke = stroke

        if (total > 0) {
            var start = -90f
            val built = ArrayList<Pair<Float, Float>>(slices.size)
            arcPaint.strokeCap = Paint.Cap.BUTT
            for (s in slices) {
                val sweep = s.value.toFloat() / total * 360f
                arcPaint.color = s.color
                // 2 度缝隙，几段颜色挨着时能看出分界
                val gap = if (sweep > 6f) 2f else 0f
                canvas.drawArc(rect, start + gap / 2f, sweep - gap, false, arcPaint)
                built.add(start to sweep)
                start += sweep
            }
            arcs = built
        } else {
            arcs = emptyList()
        }

        // 中心数字
        textPaint.color = primaryColor
        // 大字号配细字重：26sp 加粗是"笨重"的来源，扩到 34sp 用 light 才有呼吸感
        textPaint.textSize = dp(34f)
        textPaint.typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
        // 等宽数字：数值刷新时宽度不跳，位置纹丝不动
        textPaint.fontFeatureSettings = "tnum"
        textPaint.isFakeBoldText = true
        canvas.drawText(
            centerValue,
            cx,
            cy + textPaint.textSize * 0.36f,
            textPaint
        )

        // 中心小字
        subPaint.color = secondaryColor
        subPaint.textSize = dp(11f)
        subPaint.fontFeatureSettings = "tnum"
        canvas.drawText(
            centerLabel,
            cx,
            cy + textPaint.textSize * 0.36f + dp(16f),
            subPaint
        )
    }
}
