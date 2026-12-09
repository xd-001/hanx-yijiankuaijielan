package com.my.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout

/**
 * 主题切换的圆形扩散换色：切主题前把旧界面截屏，重建出新主题界面后，
 * 把旧截图盖在最上层做「圆外裁剪」—— 圆从开关圆心长出来，边界是锐利圆弧，
 * 扫过哪里哪里露出新主题。快照要跨 recreate() 存活，所以挂在 object 上。
 */
object ThemeReveal {

    private const val TAG = "ThemeReveal"

    private var pending: Bitmap? = null
    private var originX = 0f
    private var originY = 0f

    fun schedule(bitmap: Bitmap, x: Float, y: Float) {
        pending = bitmap
        originX = x
        originY = y
        android.util.Log.d(
            TAG,
            "schedule bmp=${bitmap.width}x${bitmap.height} origin=$x,$y"
        )
    }

    /** onCreate 尾巴上调用：有排队的快照就播扩散，没有就空跑 */
    fun attach(activity: Activity) {
        val bmp = pending ?: run {
            android.util.Log.d(TAG, "attach: 没有排队快照（切主题时没截屏，或已消费）")
            return
        }
        pending = null
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        val parent = content?.parent as? ViewGroup ?: run {
            android.util.Log.w(TAG, "attach: 找不到 decor 父容器，放弃扩散")
            return
        }
        val overlay = MaskView(activity, bmp, originX, originY, content)
        parent.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        android.util.Log.d(TAG, "attach: 蒙层已挂到 ${parent.javaClass.simpleName}")
        // 等新界面第一帧画完再开扩散，底下不是空的
        overlay.post {
            android.util.Log.d(TAG, "post: 开画，尺寸 ${overlay.width}x${overlay.height}")
            overlay.play {
                android.util.Log.d(TAG, "play: 扩散结束，摘掉蒙层")
                parent.removeView(overlay)
            }
        }
    }

    private class MaskView(
        activity: Activity,
        private val bmp: Bitmap,
        private val ox: Float,
        private val oy: Float,
        private val content: View
    ) : View(activity) {

        private val outer = Path()
        private val circle = Path()
        private var radius = 0f
        private var logged = false

        fun play(onEnd: () -> Unit) {
            val far = Math.hypot(
                Math.max(ox.toDouble(), bmp.width - ox.toDouble()),
                Math.max(oy.toDouble(), bmp.height - oy.toDouble())
            ).toFloat()
            android.util.Log.d(TAG, "play: far=$far view=${width}x$height")
            val anim = ValueAnimator.ofFloat(0f, far)
            anim.duration = 360
            // 起手收尾慢、中段快，不弹跳
            anim.interpolator = AccelerateDecelerateInterpolator()
            anim.addUpdateListener { a ->
                radius = a.animatedValue as Float
                invalidate()
            }
            anim.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    onEnd()
                }
            })
            anim.start()
        }

        override fun onDraw(canvas: Canvas) {
            if (!logged) {
                logged = true
                android.util.Log.d(TAG, "onDraw: 蒙层真的在画，radius=$radius")
            }
            // content 在 decor 里可能带着状态栏的偏移，快照跟着它摆
            val dx = content.left.toFloat()
            val dy = content.top.toFloat()
            if (radius <= 0f) {
                canvas.drawBitmap(bmp, dx, dy, null)
                return
            }
            outer.reset()
            outer.addRect(dx, dy, dx + bmp.width.toFloat(), dy + bmp.height.toFloat(), Path.Direction.CW)
            circle.reset()
            circle.addCircle(ox + dx, oy + dy, radius, Path.Direction.CW)
            outer.op(circle, Path.Op.DIFFERENCE)
            val save = canvas.save()
            canvas.clipPath(outer)
            canvas.drawBitmap(bmp, dx, dy, null)
            canvas.restoreToCount(save)
        }
    }
}
