package com.my.app

import android.content.Context
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.view.View
import kotlin.math.min

/**
 * 液态玻璃按压触点高光（4.2.11）：
 *  - 一束跟着手指走的径向白光（半径约 1.5×短边，中心最亮、向外柔和衰减）
 *  - 整块极淡的加色提亮，让玻璃在按下去的一瞬间"亮起来"
 * 画在玻璃内容之上但不拦截触摸；圆角裁剪跟随外层胶囊圆角。
 * 纯自研 View 绘制，不依赖任何专有实现。
 */
class PressGlowView(context: Context) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clipPath = Path()
    private var progress = 0f
    private var fx = 0f
    private var fy = 0f

    /** 外轮廓圆角（px）；<=0 不裁剪（整个画面就是玻璃外形时） */
    var cornerRadius = 0f
    /** 径向光晕半径（px）；<=0 时按短边 ×1.5 自动取 */
    var glowRadius = 0f

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** 触点位置（相对本 View 左上角） */
    fun setTouch(x: Float, y: Float) {
        fx = x
        fy = y
        if (progress > 0f) invalidate()
    }

    fun setProgress(p: Float) {
        val v = p.coerceIn(0f, 1f)
        if (v == progress) return
        progress = v
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val p = progress
        if (p <= 0.002f) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.save()
        if (cornerRadius > 0f) {
            clipPath.reset()
            clipPath.addRoundRect(0f, 0f, w, h, cornerRadius, cornerRadius, Path.Direction.CW)
            canvas.clipPath(clipPath)
        }

        val rad = if (glowRadius > 0f) glowRadius else min(w, h) * 1.5f
        // 先整块极淡提亮：按下瞬间玻璃"活"一下
        paint.shader = null
        paint.color = Color.WHITE
        paint.alpha = (255f * 0.06f * p).toInt().coerceIn(0, 255)
        if (Build.VERSION.SDK_INT >= 29) paint.blendMode = BlendMode.PLUS
        canvas.drawRect(0f, 0f, w, h, paint)

        // 再叠一束跟着手指走的径向白光；用 Matrix 缩放单位圆 shader 避免每帧重建
        val sh = shader ?: RadialGradient(
            0f, 0f, 1f,
            intArrayOf(Color.WHITE, 0x99FFFFFF.toInt(), 0x00FFFFFF),
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP
        ).also { shader = it }
        val m = Matrix()
        m.setScale(rad, rad)
        sh.setLocalMatrix(m)
        paint.shader = sh
        paint.alpha = (255f * 0.16f * p).toInt().coerceIn(0, 255)
        if (Build.VERSION.SDK_INT >= 29) paint.blendMode = BlendMode.PLUS
        canvas.save()
        canvas.translate(fx.coerceIn(0f, w), fy.coerceIn(0f, h))
        canvas.drawCircle(0f, 0f, rad, paint)
        canvas.restore()

        paint.shader = null
        paint.alpha = 255
        if (Build.VERSION.SDK_INT >= 29) paint.blendMode = BlendMode.SRC_OVER
        canvas.restore()
    }

    private var shader: RadialGradient? = null
}
