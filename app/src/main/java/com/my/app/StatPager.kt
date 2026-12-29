package com.my.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.core.widget.NestedScrollView
import kotlin.math.abs

/**
 * 统计页竖向两屏分页容器（4.2.19 替换「竖向 ViewPager2 + NestedScrollView」双层同向嵌套）。
 *
 * 老结构里外层 ViewPager2 的 RecyclerView 和内层 NestedScrollView 都是竖向滚动，慢拖时
 * 事件全被里层吃掉、外层接不到，只有快甩才翻得了页（慢速上划/下划经常整段没反应）。
 * 这里翻页完全自己管：
 *  - 平时触摸交给里层 NestedScrollView，正常滚列表；
 *  - 只有里层滚到边界（顶部再往下拖 / 底部再往上拖）时，本容器在 onInterceptTouchEvent 里接管，
 *    页面跟手位移 + 松手按距离/速度吸附到相邻屏，不再依赖两层嵌套滚动协商。
 *  - 翻页视觉沿用 4.2.18 的「淡出 + 18dp 视差（无 scaleY）」。
 */
class StatPager(context: Context) : FrameLayout(context) {

    private val scrolls = arrayOfNulls<NestedScrollView>(2)
    private val pageCount: Int get() = scrolls.size

    var currentPage: Int = 0
        private set

    /** 翻页落定（真正切到了另一屏）回调，参数为新页下标 */
    var onPageSettled: ((Int) -> Unit)? = null

    /** 内容滚动回调（两屏共用），给 Activity 做「下滑收导航 / 上滑露导航」 */
    var onScroll: ((y: Int, oldY: Int) -> Unit)? = null

    private var dragOffset = 0f
    private var dragDir = 0
    private var dragAnchorY = 0f
    private var dragging = false
    private var downX = 0f
    private var downY = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    /** 触发翻页的最小甩动速度（px/s） */
    private val minFlingPx = 520f * resources.displayMetrics.density
    /** 翻页视差：离屏页上下错开 18dp */
    private val parallaxPx = 18f * resources.displayMetrics.density
    private var velocity: VelocityTracker? = null
    private var animator: ValueAnimator? = null
    private var animating = false

    init {
        clipChildren = false
        clipToPadding = false
        for (i in 0 until 2) {
            val sv = NestedScrollView(context).apply {
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
                isFillViewport = true
                overScrollMode = View.OVER_SCROLL_NEVER
                isVerticalScrollBarEnabled = false
            }
            sv.setOnScrollChangeListener { _, _, y, _, oldY -> onScroll?.invoke(y, oldY) }
            scrolls[i] = sv
            addView(sv)
        }
    }

    /** 把统计页某一屏的内容挂到对应的滚动容器里（可重复调用，已在里面就跳过） */
    fun bindSlot(index: Int, slot: View) {
        val sv = scrolls.getOrNull(index) ?: return
        val oldParent = slot.parent as? ViewGroup
        if (oldParent !== sv) {
            oldParent?.removeView(slot)
            sv.removeAllViews()
            sv.addView(
                slot,
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            )
        }
    }

    fun setCurrentPage(target: Int, smooth: Boolean) {
        val t = target.coerceIn(0, pageCount - 1)
        if (animator != null) finishAnimNow()
        if (t == currentPage) {
            dragOffset = 0f
            dragDir = 0
            applyPages()
            return
        }
        if (!smooth || !isLaidOut || height == 0 || UiTweaks.motionScale <= 0.01f) {
            currentPage = t
            dragOffset = 0f
            dragDir = 0
            applyPages()
            onPageSettled?.invoke(currentPage)
            return
        }
        val dir = if (t > currentPage) 1 else -1
        startAnimate(-dir * height.toFloat(), t)
    }

    // 不让子 ScrollView 用 requestDisallowInterceptTouchEvent 锁死父容器：
    // 内容滚到边界时要无缝交给本容器翻页（本容器只在边界才拦截，平时不影响子视图滚动/点击）。
    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val vt = velocity ?: VelocityTracker.obtain().also { velocity = it }
                vt.clear()
                vt.addMovement(ev)
            }
            MotionEvent.ACTION_MOVE,
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> velocity?.addMovement(ev)
        }
        val handled = super.dispatchTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            velocity?.clear()
        }
        return handled
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (height == 0) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (animator != null) finishAnimNow()
                dragging = false
                dragDir = 0
                downX = ev.x
                downY = ev.y
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging) return true
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                    val sv = scrolls[currentPage] ?: return false
                    if (dy < 0 && currentPage < pageCount - 1 && !sv.canScrollVertically(1)) {
                        // 已经滚到底 / 这屏本来就不用滚，继续上拖 → 跟手去下一页
                        beginDrag(1, ev.y)
                        return true
                    } else if (dy > 0 && currentPage > 0 && !sv.canScrollVertically(-1)) {
                        // 已经在顶部，继续下拖 → 跟手回上一页
                        beginDrag(-1, ev.y)
                        return true
                    }
                }
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                dragDir = 0
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (dragging) {
                updateDrag(ev.y)
                return true
            }
            MotionEvent.ACTION_UP -> if (dragging) {
                release(ev)
                return true
            }
            MotionEvent.ACTION_CANCEL -> if (dragging) {
                release(null)
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    private fun beginDrag(dir: Int, y: Float) {
        dragging = true
        dragDir = dir
        dragAnchorY = y
        dragOffset = 0f
    }

    private fun updateDrag(y: Float) {
        val h = height.toFloat()
        if (h <= 0f) return
        val raw = y - dragAnchorY
        dragOffset = if (dragDir > 0) raw.coerceIn(-h, 0f) else raw.coerceIn(0f, h)
        applyPages()
    }

    private fun release(ev: MotionEvent?) {
        dragging = false
        val h = height.coerceAtLeast(1).toFloat()
        var fling = 0f
        if (ev != null) {
            velocity?.computeCurrentVelocity(1000)
            fling = velocity?.yVelocity ?: 0f
        }
        val dir = dragDir
        val off = dragOffset
        val target = if (dir > 0) currentPage + 1 else currentPage - 1
        val valid = target in 0 until pageCount
        val distEnough = abs(off) > h * 0.16f
        val flingEnough = abs(fling) > minFlingPx &&
            ((dir > 0 && fling < 0f) || (dir < 0 && fling > 0f))
        if (valid && (distEnough || flingEnough)) {
            startAnimate(-dir * h, target)
        } else {
            startAnimate(0f, null)
        }
    }

    private fun startAnimate(finalOffset: Float, newPage: Int?) {
        val from = dragOffset
        val h = height.coerceAtLeast(1).toFloat()
        val scale = UiTweaks.motionScale
        if (abs(finalOffset - from) < 0.5f || scale <= 0.01f || !isLaidOut) {
            commit(newPage)
            return
        }
        animator?.cancel()
        animating = true
        val dist = abs(finalOffset - from)
        val base = 150f + 170f * (dist / h)
        val dur = (base * scale).toLong().coerceIn(60L, 380L)
        val anim = ValueAnimator.ofFloat(from, finalOffset).apply {
            duration = dur
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { a ->
                dragOffset = a.animatedValue as Float
                applyPages()
            }
        }
        anim.addListener(object : AnimatorListenerAdapter() {
            private var cancelled = false
            override fun onAnimationCancel(animation: Animator) {
                cancelled = true
            }
            override fun onAnimationEnd(animation: Animator) {
                if (animator === animation) animator = null
                animating = false
                if (cancelled) return
                commit(newPage)
            }
        })
        animator = anim
        anim.start()
    }

    private fun finishAnimNow() {
        val a = animator ?: return
        animator = null
        animating = false
        a.end()
    }

    private fun commit(newPage: Int?) {
        val changed = newPage != null && newPage != currentPage
        if (changed) currentPage = newPage!!
        dragOffset = 0f
        dragDir = 0
        dragging = false
        applyPages()
        if (changed) onPageSettled?.invoke(currentPage)
    }

    private fun applyPages() {
        val h = height
        if (h <= 0) return
        val hf = h.toFloat()
        for (i in 0 until pageCount) {
            val v = scrolls[i] ?: continue
            val pos = ((i - currentPage) * hf + dragOffset) / hf
            v.translationY = pos * (hf + parallaxPx)
            v.alpha = 1f - abs(pos).coerceIn(0f, 1f) * 0.55f
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyPages()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        animating = false
        velocity?.recycle()
        velocity = null
        super.onDetachedFromWindow()
    }
}
