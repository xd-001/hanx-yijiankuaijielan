package com.my.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator

/**
 * 果冻开关：点击后圆点滑向另一端，途中横向拉长成胶囊，到达终点撞壁压扁
 * 再弹回圆形；底色随拇指位置灰→绿渐变。全程 230ms，位置用过冲弹簧插值。
 *
 * 只负责画和动：状态变化通过 onCheckedChange 回调给调用方，
 * 语义和 android.widget.Switch 的 setOnCheckedChangeListener 对齐。
 */
class JellySwitch(context: Context) : View(context) {

    /** 关态底色（想跟主题走的可以改这个） */
    var trackOffColor = 0xFFB7BCC6.toInt()
    /** 开态底色 */
    var trackOnColor = 0xFF34C759.toInt()

    var onCheckedChange: ((Boolean) -> Unit)? = null

    var checked: Boolean = false
        private set

    /** 拇指位置 0..1（弹簧过冲时会短暂越界） */
    private var pos = 0f
    /** 拉长程度 0..1：1 = 胶囊最长 */
    private var stretch = 0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    /** 初始化摆位，不放动画 */
    fun setCheckedImmediate(v: Boolean) {
        checked = v
        pos = if (v) 1f else 0f
        stretch = 0f
        invalidate()
    }

    override fun performClick(): Boolean {
        checked = !checked
        animateTo(if (checked) 1f else 0f)
        onCheckedChange?.invoke(checked)
        return super.performClick()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(dp(52), dp(30))
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    /** 正在跑的动画。连点时不取消上一个，两个动画会同时推 pos，圆点看着在抽搐 */
    private var running: ValueAnimator? = null

    private fun animateTo(target: Float) {
        // 先把 running 断开再 cancel：被取消的旧动画 end 时不能再把 pos 写回旧目标
        val old = running
        running = null
        old?.cancel()
        val start = pos
        val ms = UiTweaks.motionScale
        if (ms <= 0.01f) {
            // 关闭动画：直接跳到位
            pos = target
            stretch = 0f
            invalidate()
            return
        }
        val overshoot = OvershootInterpolator(1.2f)
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = (230f * ms).toLong().coerceIn(60L, 480L)
        // 底层必须匀速：默认插值是加减速，再套一层过冲就成了「先顿一下再冲」
        anim.interpolator = LinearInterpolator()
        anim.addUpdateListener { a ->
            if (running !== anim) return@addUpdateListener
            val t = a.animatedValue as Float
            // 位置：过冲弹簧 —— 会滑过终点一点，撞上轨道壁再被顶回来
            pos = start + (target - start) * overshoot.getInterpolation(t)
            // 拉长量：行程中途到顶、两头归零 —— 出发时被拖长成胶囊，到站弹回圆
            stretch = Math.sin(Math.PI * t).toFloat() * (1f - 0.3f * t)
            invalidate()
        }
        anim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (running === anim) {
                    running = null
                    pos = target
                    stretch = 0f
                    invalidate()
                }
            }
        })
        running = anim
        anim.start()
    }

    override fun onDetachedFromWindow() {
        running?.cancel()
        running = null
        super.onDetachedFromWindow()
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.Switch"
        info.isCheckable = true
        info.isChecked = checked
        info.isClickable = true
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()

        // 底色：灰→绿，跟拇指位置走；过冲那一点夹在 0..1
        paint.color = lerpColor(trackOffColor, trackOnColor, pos.coerceIn(0f, 1f))
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, h / 2f, h / 2f, paint)

        // 拇指直径 = 轨高 - 2×边距；行程中途拉长成胶囊
        val pad = dp(2).toFloat()
        val d = h - 2 * pad
        val thumbW0 = d + stretch * dp(16)
        var thumbW = thumbW0
        var left = pad + pos * (w - 2 * pad - thumbW0)
        // 撞壁：过冲的位移转化成横向压扁 —— 果冻感的来源，而不是硬夹回去
        if (left < pad) {
            thumbW -= (pad - left)
            left = pad
        }
        if (left + thumbW > w - pad) {
            thumbW -= (left + thumbW - (w - pad))
            left = w - pad - thumbW
        }
        if (thumbW < d * 0.6f) {
            thumbW = d * 0.6f
            left = w - pad - thumbW
        }
        paint.color = Color.WHITE
        rect.set(left, pad.toFloat(), left + thumbW, pad + d)
        canvas.drawRoundRect(rect, d / 2f, d / 2f, paint)
    }

    private fun lerpColor(a: Int, b: Int, t: Float): Int {
        val cl = t.coerceIn(0f, 1f)
        val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * cl).toInt()
        val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * cl).toInt()
        val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * cl).toInt()
        return Color.argb(255, r, g, bl)
    }
}
