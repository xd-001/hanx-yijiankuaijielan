package com.my.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.hypot
import kotlin.math.min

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
    /** 过滤后的每个扇区在 setData 原始 list 里的下标：回调按原始下标给，value<=0 被过滤也不会让后面错位 */
    private var sliceOrigins: IntArray = IntArray(0)
    /** 每个扇区的 [起始角, 扫过角]，供点击命中判断 */
    private var arcs: List<Pair<Float, Float>> = emptyList()
    /** 点中某个扇区时回调，参数是它在传给 setData 的原始 list 里的下标 */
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

    // 触摸：DOWN 只记录起点；UP 才做命中并走 performClick()；MOVE 超过 touchSlop 取消本次点击。
    private var downX = 0f
    private var downY = 0f
    private var tapCandidate = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    /** performClick() 要分发到的目标：TARGET_NONE / TARGET_CENTER / 过滤后 slices 的下标 */
    private var pendingTarget = TARGET_NONE

    init {
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun setColors(track: Int, primary: Int, secondary: Int) {
        trackColor = track
        primaryColor = primary
        secondaryColor = secondary
        invalidate()
    }

    fun setData(list: List<Slice>, value: String, label: String) {
        val positive = ArrayList<Slice>(list.size)
        val origins = ArrayList<Int>(list.size)
        list.forEachIndexed { index, slice ->
            if (slice.value > 0) {
                positive.add(slice)
                origins.add(index)
            }
        }
        slices = positive
        sliceOrigins = origins.toIntArray()
        // 旧的角表属于旧数据，立刻丢掉；onDraw 会按新数据重建
        arcs = emptyList()
        centerValue = value
        centerLabel = label
        contentDescription = buildAccessibilitySummary()
        invalidate()
    }

    private fun dp(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    /** 字号一律走 sp，跟随系统字体缩放 */
    private fun sp(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        setMeasuredDimension(measuredWidth, dp(190f).toInt())
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                tapCandidate = true
                pendingTarget = TARGET_NONE
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (tapCandidate) {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (dx * dx + dy * dy > touchSlop * touchSlop) tapCandidate = false
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val wasTap = tapCandidate
                tapCandidate = false
                if (wasTap) {
                    // 命中以 UP 的位置为准：按下去不动、松手时才触发选择
                    val target = hitTargetAt(event.x, event.y)
                    if (target != TARGET_NONE) {
                        pendingTarget = target
                        performClick()
                        pendingTarget = TARGET_NONE
                    }
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                tapCandidate = false
                pendingTarget = TARGET_NONE
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        val clickHandled = super.performClick()
        val target = pendingTarget
        pendingTarget = TARGET_NONE
        if (target == TARGET_CENTER) {
            onCenterClick?.invoke()
            return true
        }
        if (target >= 0) {
            // 用原始下标回调，调用方按原始数据顺序维护的列表不会因为过滤 value<=0 而错位
            val origin = sliceOrigins.getOrElse(target) { target }
            onSliceClick?.invoke(origin)
            return true
        }
        // 无障碍 ACTION_CLICK 没有触摸坐标：把中心的「回到全部」当作默认动作
        if (onCenterClick != null) {
            onCenterClick?.invoke()
            return true
        }
        return clickHandled
    }

    /** 返回命中的目标：TARGET_CENTER / 过滤后 slices 的下标；没命中返回 TARGET_NONE */
    private fun hitTargetAt(x: Float, y: Float): Int {
        if (arcs.isEmpty()) return TARGET_NONE
        val cx = width / 2f
        val cy = height / 2f
        val dx = x - cx
        val dy = y - cy
        val dist = hypot(dx, dy)
        // 只在环带上响应；中心区域：点数字 = 回到全部
        val inner = lastRadius - lastStroke / 2f - dp(6f)
        val outer = lastRadius + lastStroke / 2f + dp(6f)
        if (dist < inner) return TARGET_CENTER
        if (dist > outer) return TARGET_NONE

        var deg = Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()).toFloat() + 90f
        if (deg < 0) deg += 360f
        for ((i, arc) in arcs.withIndex()) {
            val start = (arc.first + 90f + 360f) % 360f
            val sweep = arc.second
            val delta = (deg - start + 360f) % 360f
            if (delta <= sweep) return i
        }
        return TARGET_NONE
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

        // 中心数字：大字号配细字重，34sp 用 light 才有呼吸感；字号随系统字体缩放
        textPaint.color = primaryColor
        textPaint.textSize = sp(MAIN_TEXT_SP)
        textPaint.typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
        // 等宽数字：数值刷新时宽度不跳，位置纹丝不动
        textPaint.fontFeatureSettings = "tnum"
        textPaint.isFakeBoldText = true
        // 中心小字
        subPaint.color = secondaryColor
        subPaint.textSize = sp(SUB_TEXT_SP)
        subPaint.fontFeatureSettings = "tnum"

        // 字体放大后如果超出圆环内孔就整体等比收一点，保证文字完整落在中心而不是被环形盖住
        val innerDiameter = ((radius - stroke / 2f) * 2f).coerceAtLeast(1f)
        val maxWidth = (innerDiameter - dp(12f)).coerceAtLeast(1f)
        val maxHeight = (innerDiameter - dp(10f)).coerceAtLeast(1f)
        val mainBase = textPaint.textSize
        val subBase = subPaint.textSize
        val gapBase = dp(3f)
        var scale = 1f
        val widest = maxOf(textPaint.measureText(centerValue), subPaint.measureText(centerLabel))
        if (widest > maxWidth) scale = min(scale, maxWidth / widest)
        val mainHeight0 = textPaint.fontMetrics.descent - textPaint.fontMetrics.ascent
        val subHeight0 = subPaint.fontMetrics.descent - subPaint.fontMetrics.ascent
        val blockHeight0 = mainHeight0 + gapBase + subHeight0
        if (blockHeight0 > maxHeight) scale = min(scale, maxHeight / blockHeight0)
        if (scale < 1f) {
            textPaint.textSize = mainBase * scale
            subPaint.textSize = subBase * scale
        }

        // 主数字 + 副标题作为一整块垂直居中（不再用固定 dp 偏移，字体放大也不会重叠）
        val mainFm = textPaint.fontMetrics
        val subFm = subPaint.fontMetrics
        val gap = gapBase * scale
        val blockHeight = (mainFm.descent - mainFm.ascent) + gap + (subFm.descent - subFm.ascent)
        val mainBaseline = cy - blockHeight / 2f - mainFm.ascent
        val subBaseline = mainBaseline + mainFm.descent + gap - subFm.ascent
        canvas.drawText(centerValue, cx, mainBaseline, textPaint)
        canvas.drawText(centerLabel, cx, subBaseline, subPaint)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = DonutChartView::class.java.name
        info.isClickable = true
        info.contentDescription = buildAccessibilitySummary()
    }

    /** 读屏摘要：中心总计 + 各扇区数值与占比（扇区没有名字，只报数值） */
    private fun buildAccessibilitySummary(): String {
        val total = slices.sumOf { it.value }
        val sb = StringBuilder("环形占比图")
        val center = listOf(centerValue, centerLabel)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (center.isNotEmpty()) sb.append("，中心：").append(center)
        if (slices.isEmpty()) {
            sb.append("，暂无数据")
        } else {
            sb.append("，共 ").append(slices.size).append(" 个扇区：")
            sb.append(slices.joinToString("、") { s ->
                val pct = if (total > 0) Math.round(s.value * 100f / total) else 0
                "${s.value}（${pct}%）"
            })
            sb.append("；总计 ").append(total)
        }
        return sb.toString()
    }

    private companion object {
        const val TARGET_NONE = Int.MIN_VALUE
        const val TARGET_CENTER = -1
        const val MAIN_TEXT_SP = 34f
        const val SUB_TEXT_SP = 11f
    }
}
