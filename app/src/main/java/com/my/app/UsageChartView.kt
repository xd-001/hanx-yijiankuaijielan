package com.my.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.TypedValue
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo

/**
 * 极简打开次数曲线：浅紫面积 + 紫色折线 + 底部多个时间刻度。
 * 不引入任何第三方图表库，保持 APK 体积和隐私边界不变。
 */
class UsageChartView(context: Context) : View(context) {

    private var values: List<Int> = emptyList()
    private var axisLabels: List<String> = emptyList()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#EFECFE")
        style = Paint.Style.FILL
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6C5CE7")
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6C5CE7")
        style = Paint.Style.FILL
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#C7C7CC")
        // 字号用 sp：跟随系统字体缩放，别再把 dp 当字号用
        textSize = sp(LABEL_TEXT_SP)
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#C7C7CC")
        strokeWidth = dp(1f)
        strokeCap = Paint.Cap.ROUND
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    private fun sp(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    /** 跟随外观令牌：折线/圆点用强调色，面积用强调浅底，刻度与标签用三级文字 */
    fun setColors(accent: Int, soft: Int, label: Int) {
        linePaint.color = accent
        dotPaint.color = accent
        fillPaint.color = soft
        labelPaint.color = label
        tickPaint.color = label
        invalidate()
    }

    /**
     * labels 从早到晚，至少 2 个；只画首、尾和中间若干个刻度。
     * 两个列表各自做防御性拷贝并允许长度不一致，绘制和读屏摘要都不会越界。
     */
    fun setData(data: List<Int>, labels: List<String>) {
        values = data.toList()
        axisLabels = labels.toList()
        contentDescription = buildAccessibilitySummary()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val left = paddingLeft + dp(4f)
        val right = width - paddingRight - dp(4f)
        val top = paddingTop + dp(8f)
        if (right <= left) return

        // 标签字号以 sp 为基准（随系统字体缩放）。字体放大到槽位放不下时整体等比收一点，
        // 保证首尾对齐、相邻标签不互相截断。
        labelPaint.textSize = sp(LABEL_TEXT_SP)
        val hasAxis = axisLabels.size >= 2
        if (hasAxis) {
            val slot = (right - left) / (axisLabels.size - 1)
            var widest = 0f
            for (label in axisLabels) {
                widest = maxOf(widest, labelPaint.measureText(label))
            }
            val available = (slot - dp(6f)).coerceAtLeast(1f)
            if (widest > available) {
                labelPaint.textSize = (labelPaint.textSize * available / widest).coerceAtLeast(1f)
            }
        }
        // 底部给刻度文字留出完整行高（不再写死 dp(20f)），字体放大也不会被切掉下半截
        val axisHeight = if (hasAxis) {
            val fm = labelPaint.fontMetrics
            (fm.descent - fm.ascent) + dp(7f)
        } else {
            0f
        }
        val bottom = height - paddingBottom - axisHeight
        if (bottom <= top) return

        val maxValue = maxOf(1, values.maxOrNull() ?: 1)
        val step = if (values.size > 1) (right - left) / (values.size - 1) else 0f
        val path = Path()
        val area = Path()
        var lastX = left

        for (i in values.indices) {
            val v = values[i].coerceAtLeast(0)
            val x = left + step * i
            val y = bottom - (v.toFloat() / maxValue) * (bottom - top)
            if (i == 0) {
                path.moveTo(x, y)
                area.moveTo(x, bottom)
                area.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                area.lineTo(x, y)
            }
            lastX = x
        }
        area.lineTo(lastX, bottom)
        area.close()

        canvas.drawPath(area, fillPaint)
        canvas.drawPath(path, linePaint)

        // 点太多（比如 30 天）就不画圆点了，否则挤成一条实线
        if (values.size <= 20) {
            for (i in values.indices) {
                val v = values[i].coerceAtLeast(0)
                if (v <= 0) continue
                val x = left + step * i
                val y = bottom - (v.toFloat() / maxValue) * (bottom - top)
                canvas.drawCircle(x, y, dp(2.4f), dotPaint)
            }
        }

        drawAxis(canvas, left, right, bottom)
    }

    /** 底部刻度：短竖线 + 日期，首个左对齐、末个右对齐，中间居中 */
    private fun drawAxis(canvas: Canvas, left: Float, right: Float, bottom: Float) {
        val labels = axisLabels
        if (labels.size < 2) return

        val span = right - left
        if (span <= 0f) return
        val fm = labelPaint.fontMetrics
        // 文字顶部贴在刻度线下方 dp(5)，底部自然落在 paddingBottom 之上
        val textY = bottom + dp(5f) - fm.ascent
        for (i in labels.indices) {
            val x = left + span * i / (labels.size - 1)
            canvas.drawLine(x, bottom + dp(1f), x, bottom + dp(4f), tickPaint)

            labelPaint.textAlign = when (i) {
                0 -> Paint.Align.LEFT
                labels.lastIndex -> Paint.Align.RIGHT
                else -> Paint.Align.CENTER
            }
            canvas.drawText(labels[i], x, textY, labelPaint)
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = UsageChartView::class.java.name
        info.contentDescription = buildAccessibilitySummary()
    }

    /** 读屏摘要：时间刻度 + 各点数值 + 最高/合计，不依赖视觉位置。 */
    private fun buildAccessibilitySummary(): String? {
        if (values.isEmpty() && axisLabels.isEmpty()) return null
        val sb = StringBuilder("打开次数趋势图")
        if (axisLabels.isNotEmpty()) {
            sb.append("，时间刻度：").append(axisLabels.joinToString("、"))
        }
        if (values.isNotEmpty()) {
            sb.append("，数值：").append(values.joinToString("、"))
            sb.append("；最高 ").append((values.maxOrNull() ?: 0).coerceAtLeast(0)).append(" 次")
            sb.append("，合计 ").append(values.sumOf { it.coerceAtLeast(0).toLong() }).append(" 次")
        } else {
            sb.append("，暂无数据")
        }
        return sb.toString()
    }

    private companion object {
        const val LABEL_TEXT_SP = 11f
    }
}
