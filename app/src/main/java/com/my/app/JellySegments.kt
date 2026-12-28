package com.my.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import android.view.MotionEvent
import android.view.SoundEffectConstants
import android.view.VelocityTracker
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 果冻分段控件：选中那格底下有块圆角滑块，点别的格滑块滑过去，
 * 途中横向拉长、撞边压扁（和 JellySwitch 一套手感，230ms）。
 *
 * equalWeights = true 等宽铺满（统计页档位条），false 按文字宽度自然排布（设置页小控件）。
 * 用法：labels / 颜色先设好，再 addView；点选回调 onPickChanged，
 * 控件自己会滑，调用方只管改数据。
 */
class JellySegments(context: Context) : View(context) {

    var labels: List<String> = emptyList()
        set(value) {
            // 换选项集时旧动画的目标/位置都失效了，先停掉再落位
            cancelRunning()
            cancelPress()
            field = value
            sel = if (value.isEmpty()) 0 else sel.coerceIn(0, value.size - 1)
            pos = sel.toFloat()
            stretch = 0f
            // 自绘控件默认对无障碍是"空视图"，读屏软件念不出来，自动化也定位不到。
            // 至少把选项和当前选中项报出来。
            updateContentDescription()
            requestLayout()
            invalidate()
        }
    /** true = 等宽铺满整行 */
    var equalWeights = false
    var onPickChanged: ((Int) -> Unit)? = null

    var sel = 0
        private set

    /** 外壳内边距 / 格子左右留白 / 文字上下留白（dp） */
    var outerPadDp = 3f
    var hPadDp = 16f
    var vPadDp = 6f
    var textSizeSp = 12f
    /** 传 0 就不画底板 */
    var trackColor = 0
    var trackRadiusDp = 20f
    var thumbColor = Color.WHITE
    var thumbRadiusDp = 17f
    /** 滑块发丝描边（0=不画）：白滑块压在浅色弱底上需要一圈 1px 边才不糊 */
    var thumbStrokeColor = 0
    var textColorOn = 0xFF111111.toInt()
    var textColorOff = 0xFF8A8A8A.toInt()
    /** 选中那格加粗（统计页原来就是加粗的） */
    var boldOn = false
    /** 2.0：未选中的格子只画一个小圆点（底部导航「仅选中项」） */
    var dotsForUnselected = false

    /** 高光棱亮边强度：>0 用亮边（浅色主题），<=0 用极弱边（深色主题） */
    var rimLightAlpha = 1

    /** 液态玻璃按压反馈（4.2.11）：仅底部导航 / 统计托盘开启（styleCapsuleBar 里置 true） */
    var liquidPress = false
    /** 按压进度 0..1：MainActivity 用它驱动玻璃的折射 / 色散 / 染色 / 缩放 */
    var onPressChanged: ((Float) -> Unit)? = null

    /** 滑块当前位置，动画途中会短暂越界 */
    private var pos = 0f
    /** 拉长程度 0..1 */
    private var stretch = 0f
    private var running: ValueAnimator? = null
    /** 本次 ACTION_UP 命中的格子，交给 performClick() 统一完成选择与点击反馈 */
    private var pendingPickIndex = -1
    /** 按压进度 / 拖动速度（px/ms，按压时驱动滑块挤压）/ 触点位置 */
    private var pressP = 0f
    private var pressVx = 0f
    private var pressAnim: ValueAnimator? = null
    private var pressVt: VelocityTracker? = null
    private var touchX = 0f
    private var touchY = 0f
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowClip = Path()
    private var glowShader: RadialGradient? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var cellLefts = FloatArray(0)
    private var cellRights = FloatArray(0)
    private var fm = Paint.FontMetrics()

    init {
        isClickable = true
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    private fun sp(): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, textSizeSp, resources.displayMetrics)

    /** 不滑动，直接落到第 index 格 */
    fun setSelectionImmediate(index: Int) {
        if (labels.isEmpty()) return
        // 即使目标是"直接落位"，也要先取消旧动画，否则旧 animator 还会继续写 pos
        cancelRunning()
        sel = index.coerceIn(0, labels.size - 1)
        pos = sel.toFloat()
        stretch = 0f
        updateContentDescription()
        invalidate()
    }

    /** 滑到第 index 格 */
    fun setSelection(index: Int) {
        if (labels.isEmpty()) return
        val target = index.coerceIn(0, labels.size - 1)
        // 任何新目标（包括 start==target）都先取消旧动画：旧动画的 onAnimationEnd
        // 晚一步执行时会把 pos 拉回它自己的旧目标，表现就是"点了又弹回去"。
        cancelRunning()
        sel = target
        updateContentDescription()
        val start = pos
        if (start == target.toFloat()) {
            pos = target.toFloat()
            stretch = 0f
            invalidate()
            return
        }
        val ms = UiTweaks.motionScale
        if (ms <= 0.01f) {
            // 关闭动画：直接落位，不滑不弹
            pos = target.toFloat()
            stretch = 0f
            invalidate()
            return
        }
        val overshoot = OvershootInterpolator(1.1f)
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = (230f * ms).toLong().coerceIn(60L, 480L)
        // 底层必须是匀速：再叠一层加减速，中段就变成「顿一下再冲」
        anim.interpolator = LinearInterpolator()
        anim.addUpdateListener { a ->
            if (running !== anim) return@addUpdateListener
            val t = a.animatedValue as Float
            pos = start + (target - start) * overshoot.getInterpolation(t)
            stretch = Math.sin(Math.PI * t).toFloat()
            invalidate()
        }
        anim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                // 已经被取消/替换的旧动画不能覆盖新目标；只有仍是当前动画才落位
                if (running === anim) {
                    running = null
                    pos = target.toFloat()
                    stretch = 0f
                    invalidate()
                }
            }
        })
        running = anim
        anim.start()
    }

    /** 停掉当前动画。先把 running 置空，旧动画 end 回调里的守卫就不会再落位旧目标。 */
    private fun cancelRunning() {
        val anim = running
        running = null
        anim?.cancel()
    }

    /** 选项文案 / 动画位置变化时同步读屏描述，保证读到的"当前"永远是最新选中项 */
    private fun updateContentDescription() {
        contentDescription = if (labels.isEmpty()) null
            else "选项：" + labels.joinToString("、") + "；当前：" + labels.getOrNull(sel).orEmpty()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val n = labels.size
        val padPx = dp(outerPadDp)
        paint.textSize = sp()
        fm = paint.fontMetrics
        val textH = fm.descent - fm.ascent
        // 加粗比常规宽一点，量宽时留点余量，免得末位被切
        val natural = FloatArray(n) { paint.measureText(labels[it]) + dp(hPadDp * 2f + 2f) }
        var sum = 0f
        for (v in natural) sum += v

        val wMode = MeasureSpec.getMode(widthMeasureSpec)
        val wSize = MeasureSpec.getSize(widthMeasureSpec).toFloat()
        var w = when {
            wMode == MeasureSpec.EXACTLY -> wSize
            equalWeights && wMode == MeasureSpec.AT_MOST -> wSize
            else -> sum + padPx * 2f
        }
        w = w.coerceAtLeast(padPx * 2f + 1f)

        cellLefts = FloatArray(n)
        cellRights = FloatArray(n)
        if (n > 0) {
            if (equalWeights) {
                val cw = ((w - padPx * 2f) / n).coerceAtLeast(1f)
                for (i in 0 until n) {
                    cellLefts[i] = padPx + cw * i
                    cellRights[i] = padPx + cw * (i + 1)
                }
            } else {
                var x = padPx
                for (i in 0 until n) {
                    cellLefts[i] = x
                    x += natural[i]
                    cellRights[i] = x
                }
                w = x + padPx
            }
        }

        val hMode = MeasureSpec.getMode(heightMeasureSpec)
        val hSize = MeasureSpec.getSize(heightMeasureSpec).toFloat()
        val h = if (hMode == MeasureSpec.EXACTLY) hSize else textH + dp(vPadDp * 2f) + padPx * 2f
        setMeasuredDimension(w.roundToInt(), h.coerceAtLeast(1f).roundToInt())
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (labels.isEmpty()) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isPressed = true
                pendingPickIndex = -1
                if (liquidPress) {
                    touchX = event.x
                    touchY = event.y
                    pressVx = 0f
                    pressVt?.recycle()
                    pressVt = VelocityTracker.obtain().also { it.addMovement(event) }
                    animatePress(1f)
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (liquidPress && pressP > 0f) {
                    touchX = event.x
                    touchY = event.y
                    pressVt?.addMovement(event)
                    pressVt?.let {
                        it.computeCurrentVelocity(1000)
                        pressVx = (it.xVelocity / 1000f).coerceIn(-1.4f, 1.4f)
                    }
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                isPressed = false
                pendingPickIndex = -1
                endPress()
                return true
            }
            MotionEvent.ACTION_UP -> {
                isPressed = false
                endPress()
                val i = indexAt(event.x, event.y)
                if (i >= 0) {
                    // 选择与 onPickChanged 都放到 performClick() 里走统一入口：
                    // 系统点击音、无障碍 CLICKED 事件、读屏 ACTION_CLICK 一个都不少
                    pendingPickIndex = i
                    val handled = performClick()
                    pendingPickIndex = -1
                    return handled
                }
                return false
            }
        }
        return super.onTouchEvent(event)
    }

    // ---------- 液态玻璃按压进度（4.2.11，纯自研 View 动画） ----------

    private fun animatePress(target: Float) {
        pressAnim?.cancel()
        pressAnim = null
        val ms = UiTweaks.motionScale
        val from = pressP
        if (ms <= 0.01f || abs(from - target) < 0.001f) {
            setPress(target)
            return
        }
        val anim = ValueAnimator.ofFloat(from, target)
        anim.duration = ((if (target > from) 170f else 340f) * ms).toLong().coerceIn(60L, 520L)
        anim.interpolator = DecelerateInterpolator(if (target > from) 1.8f else 2.2f)
        anim.addUpdateListener { a ->
            setPress((a.animatedValue as Float).coerceIn(0f, 1f))
        }
        pressAnim = anim
        anim.start()
    }

    private fun setPress(v: Float) {
        if (v == pressP) return
        pressP = v
        onPressChanged?.invoke(v)
        invalidate()
    }

    /** 松手：停掉速度跟踪并回弹归零 */
    private fun endPress() {
        pressVt?.recycle()
        pressVt = null
        pressVx = 0f
        if (liquidPress) animatePress(0f)
    }

    /** 立刻结束按压态（换选项集 / 离窗），不播回弹 */
    private fun cancelPress() {
        pressAnim?.cancel()
        pressAnim = null
        pressVt?.recycle()
        pressVt = null
        pressVx = 0f
        if (pressP != 0f) {
            pressP = 0f
            onPressChanged?.invoke(0f)
        }
    }

    override fun performClick(): Boolean {
        val superHandled = super.performClick()
        val pending = pendingPickIndex
        pendingPickIndex = -1
        val picked = when {
            pending in labels.indices -> pending
            // 无障碍 ACTION_CLICK 没有触摸坐标：切到下一个选项，读屏用户也能操作
            labels.size > 1 -> (sel + 1) % labels.size
            else -> -1
        }
        if (picked < 0) return superHandled
        // super 只在挂了 OnClickListener 时才播点击音；这里补上无监听器时的系统点击反馈
        if (!superHandled) playSoundEffect(SoundEffectConstants.CLICK)
        if (picked != sel) {
            // 已经是这一格就只重绘，别再通知一遍——调用方会白存一次配置
            setSelection(picked)
            onPickChanged?.invoke(picked)
        } else {
            invalidate()
        }
        return true
    }

    private fun indexAt(x: Float, y: Float): Int {
        if (y < 0f || y > height.toFloat()) return -1
        for (i in cellLefts.indices) {
            if (x >= cellLefts[i] && x < cellRights[i]) return i
        }
        // 末格右边缘是闭合点，补上免得点在最右侧没反应
        if (cellRights.isNotEmpty() && x >= cellRights.last() && x <= width.toFloat()) {
            return cellRights.size - 1
        }
        return -1
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val padPx = dp(outerPadDp)
        if (trackColor != 0) {
            paint.color = trackColor
            rect.set(0f, 0f, w, h)
            val tr = min(dp(trackRadiusDp), h / 2f)
            canvas.drawRoundRect(rect, tr, tr, paint)
            // 表镜高光棱：track 画完后，用 135° 渐变描一圈 1px 边，
            // 左上亮白、右下微暗，切出玻璃的薄脆厚度（Z3 液态玻璃）。
            rimPaint.style = Paint.Style.STROKE
            rimPaint.strokeWidth = dp(1f)
            val strong = if (rimLightAlpha > 0) 210 else 70
            val weak = if (rimLightAlpha > 0) 55 else 18
            rimPaint.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    android.graphics.Color.argb(strong, 255, 255, 255),
                    android.graphics.Color.argb(weak, 255, 255, 255),
                    android.graphics.Color.argb(weak, 255, 255, 255),
                    android.graphics.Color.argb(strong, 255, 255, 255)
                ),
                floatArrayOf(0f, 0.44f, 0.60f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(rect, tr, tr, rimPaint)
            rimPaint.shader = null
        }
        val n = labels.size
        if (n == 0 || cellLefts.size != n) return
        paint.textSize = sp()

        // 滑块：跨格位置线性插值，途中横向鼓出去
        val lo = pos.coerceIn(0f, (n - 1).toFloat())
        val a = lo.toInt().coerceIn(0, n - 1)
        val b = (a + 1).coerceAtMost(n - 1)
        val fr = lo - a
        val bulge = stretch * dp(6f)
        var left = cellLefts[a] + (cellLefts[b] - cellLefts[a]) * fr - bulge
        var right = cellRights[a] + (cellRights[b] - cellRights[a]) * fr + bulge
        var over = 0f
        if (left < padPx) {
            over += padPx - left
            left = padPx
        }
        val maxRight = w - padPx
        if (right > maxRight) {
            over += right - maxRight
            right = maxRight
        }
        val span = (right - left).coerceAtLeast(dp(10f))
        // 鼓出去的量换成长度，压扁靠撞壁的量给 —— 果冻是被挤的，不是被裁的
        val squash = (stretch * 0.10f + (over / span).coerceAtMost(0.18f)).coerceAtMost(0.24f)
        val full = (h - padPx * 2f).coerceAtLeast(1f)
        val th = full * (1f - squash)
        // 液态玻璃按压（4.2.11）：按下整体微胀；拖动速度带来横向拉伸 / 纵向挤压
        val pp = if (liquidPress) pressP else 0f
        val dragK = if (liquidPress) abs(pressVx).coerceAtMost(1.2f) else 0f
        val sx = 1f + 0.06f * pp + 0.22f * dragK * pp
        val sy = 1f + 0.06f * pp - 0.14f * dragK * pp
        val cxThumb = (left + right) / 2f
        val hw = span * sx / 2f
        val fLeft = (cxThumb - hw).coerceAtLeast(padPx)
        val fRight = (cxThumb + hw).coerceAtMost(w - padPx)
        val fTh = (th * sy).coerceIn(dp(6f), full)
        val fTop = padPx + (full - fTh) / 2f
        paint.color = thumbColor
        rect.set(fLeft, fTop, fRight, fTop + fTh)
        val rr = min(dp(thumbRadiusDp), fTh / 2f)
        canvas.drawRoundRect(rect, rr, rr, paint)
        if (pp > 0.002f) {
            // 按压时滑块外沿起一圈主题色细亮边（textColorOn 即当前强调色）
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1.4f)
            paint.color = Color.argb((200 * pp).toInt().coerceIn(0, 255),
                Color.red(textColorOn), Color.green(textColorOn), Color.blue(textColorOn))
            val inset = paint.strokeWidth / 2f
            rect.set(fLeft + inset, fTop + inset, fRight - inset, fTop + fTh - inset)
            val rrRing = (rr - inset).coerceAtLeast(0f)
            canvas.drawRoundRect(rect, rrRing, rrRing, paint)
            paint.style = Paint.Style.FILL
        } else if (thumbStrokeColor != 0) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1f)
            paint.color = thumbStrokeColor
            val inset = paint.strokeWidth / 2f
            rect.set(fLeft + inset, fTop + inset, fRight - inset, fTop + fTh - inset)
            val rr2 = (rr - inset).coerceAtLeast(0f)
            canvas.drawRoundRect(rect, rr2, rr2, paint)
            paint.style = Paint.Style.FILL
        }

        val base = h / 2f - (fm.ascent + fm.descent) / 2f
        paint.textAlign = Paint.Align.CENTER
        for (i in 0 until n) {
            val d = abs(pos - i.toFloat()).coerceIn(0f, 1f)
            paint.color = lerpColor(textColorOn, textColorOff, d)
            paint.typeface = if (boldOn && d < 0.35f) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val cxText = (cellLefts[i] + cellRights[i]) / 2f
            if (dotsForUnselected && i != sel) {
                val oldSize = paint.textSize
                paint.textSize = oldSize * 1.5f
                canvas.drawText("·", cxText, base, paint)
                paint.textSize = oldSize
            } else {
                canvas.drawText(labels[i], cxText, base, paint)
            }
        }
        paint.textAlign = Paint.Align.LEFT

        if (pp > 0.002f) {
            // 触点径向白光 + 整块提亮：裁剪在胶囊圆角内，不溢出玻璃外形
            canvas.save()
            glowClip.reset()
            glowClip.addRoundRect(0f, 0f, w, h, h / 2f, h / 2f, Path.Direction.CW)
            canvas.clipPath(glowClip)
            if (Build.VERSION.SDK_INT >= 29) glowPaint.blendMode = BlendMode.PLUS
            glowPaint.shader = null
            glowPaint.color = Color.WHITE
            glowPaint.alpha = (255f * 0.06f * pp).toInt().coerceIn(0, 255)
            canvas.drawRect(0f, 0f, w, h, glowPaint)

            val rad = (h * 1.5f).coerceAtLeast(dp(60f))
            val sh = glowShader ?: RadialGradient(
                0f, 0f, 1f,
                intArrayOf(Color.WHITE, 0x99FFFFFF.toInt(), 0x00FFFFFF),
                floatArrayOf(0f, 0.42f, 1f),
                Shader.TileMode.CLAMP
            ).also { glowShader = it }
            val m = android.graphics.Matrix()
            m.setScale(rad, rad)
            sh.setLocalMatrix(m)
            glowPaint.shader = sh
            glowPaint.alpha = (255f * 0.16f * pp).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.translate(touchX.coerceIn(0f, w), touchY.coerceIn(0f, h))
            canvas.drawCircle(0f, 0f, rad, glowPaint)
            canvas.restore()
            glowPaint.shader = null
            glowPaint.alpha = 255
            if (Build.VERSION.SDK_INT >= 29) glowPaint.blendMode = BlendMode.SRC_OVER
            canvas.restore()
        }
    }

    override fun onDetachedFromWindow() {
        cancelRunning()
        cancelPress()
        // 动画被打断时滑块直接落到当前选中格，别停在半路
        pos = sel.toFloat()
        stretch = 0f
        super.onDetachedFromWindow()
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = JellySegments::class.java.name
        info.isClickable = true
        val current = labels.getOrNull(sel)
        info.text = current
        info.contentDescription = if (labels.isEmpty()) null
            else "选项：" + labels.joinToString("、") + "；当前：" + current.orEmpty()
    }

    private fun lerpColor(a: Int, b: Int, t: Float): Int {
        val cl = t.coerceIn(0f, 1f)
        val ar = Color.red(a) + ((Color.red(b) - Color.red(a)) * cl).toInt()
        val ag = Color.green(a) + ((Color.green(b) - Color.green(a)) * cl).toInt()
        val ab = Color.blue(a) + ((Color.blue(b) - Color.blue(a)) * cl).toInt()
        val aa = Color.alpha(a) + ((Color.alpha(b) - Color.alpha(a)) * cl).toInt()
        return Color.argb(aa, ar, ag, ab)
    }
}
