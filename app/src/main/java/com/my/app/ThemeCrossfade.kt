package com.my.app

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView

/**
 * 主题切换的交叉淡入淡出：切之前把旧界面整屏截一张盖在最上层，
 * 销毁重建的空窗完全被它盖住；新界面在底下就绪后，这张截图整体淡出。
 * 没有圆形、没有扩散，就是最朴素的 crossfade —— 适合这个应用的气质。
 *
 * 快照挂在 object 上，跨 recreate() 存活。
 */
object ThemeCrossfade {

    private const val TAG = "ThemeCrossfade"

    private var pending: Bitmap? = null

    /** 切换前调用：把当前界面拍下来存着 */
    fun capture(activity: Activity) {
        runCatching {
            val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
            if (content.width <= 0 || content.height <= 0) return
            val bmp = Bitmap.createBitmap(content.width, content.height, Bitmap.Config.ARGB_8888)
            content.draw(Canvas(bmp))
            pending?.recycle()   // 上一张没用上就回收，防泄漏
            pending = bmp
        }
    }

    /** 新 Activity onCreate 尾部调用：有快照就盖上去淡出，没有就空跑 */
    fun attach(activity: Activity) {
        val bmp = pending ?: return
        pending = null
        // 截图和覆盖层必须同坐标系：都挂 content。
        // 之前挂 decorView 加状态栏偏移补偿，两个坐标系差了状态栏高度，
        // 淡出时界面看起来在轻微移动 —— 用户会感觉"顿挫/切换后动了"。
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val iv = ImageView(activity).apply { setImageBitmap(bmp) }
        content.addView(iv, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        // 新界面先画好一帧，再开始淡出，底下不会露空
        iv.post {
            iv.animate().alpha(0f).setDuration(380)
                .setInterpolator(DecelerateInterpolator(2.0f))
                .withEndAction {
                    (iv.parent as? ViewGroup)?.removeView(iv)
                    bmp.recycle()
                }.start()
        }
    }
}
