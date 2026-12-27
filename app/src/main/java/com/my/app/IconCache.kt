package com.my.app

import android.content.Context
import android.graphics.drawable.Drawable
import android.util.LruCache

/**
 * 应用图标缓存。
 *
 * 网格选择页滑动卡顿的原因：每滚一格就调一次 getApplicationIcon，
 * 那是磁盘 IO + 资源解析，几十个格子来回滚就会明显掉帧。
 * 这里拿内存换速度 —— 一张图标约几十 KB，200 张也就几 MB。
 *
 * 注意：换主题 / 换图标包后系统图标会变，那时要调 clear()。
 */
object IconCache {

    private val cache = object : LruCache<String, Drawable>(200) {
        override fun sizeOf(key: String, value: Drawable): Int = 1
    }

    fun get(context: Context, pkg: String): Drawable? {
        cache.get(pkg)?.let { return wrap(it) }
        val d = runCatching { context.packageManager.getApplicationIcon(pkg) }.getOrNull() ?: return null
        cache.put(pkg, d)
        return wrap(d)
    }

    /** 自定义图标（借用/相册）优先，没有就回落到系统图标 */
    fun getWithOverride(context: Context, pkg: String): Drawable? {
        AppIcons.drawable(context, pkg)?.let { return wrap(it) }
        return get(context, pkg)
    }

    /** 2.0 图标圆角 / 间距：外包一层裁剪 drawable（原始图标仍按包名缓存） */
    private fun wrap(d: Drawable): Drawable {
        val r = UiTweaks.iconRadiusPct
        val gap = UiTweaks.iconGapDp
        if (r <= 0.001f && gap <= 0.001f) return d
        return RoundIconDrawable(d, r, gap)
    }

    fun clear() {
        cache.evictAll()
    }
}


/**
 * 2.0 图标装饰：按 iconRadiusPct 裁圆角、按 iconGapDp 内缩（视觉间距）。
 * 只包在内存缓存外面，不改变原始图标对象，主题切换/清缓存照旧。
 */
class RoundIconDrawable(
    private val inner: Drawable,
    private val radiusPct: Float,
    private val gapDp: Float
) : Drawable() {
    private val path = android.graphics.Path()
    private val rect = android.graphics.RectF()
    private val density = android.content.res.Resources.getSystem().displayMetrics.density

    override fun draw(canvas: android.graphics.Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val gap = gapDp * density / 2f
        val l = b.left + gap
        val t = b.top + gap
        val r = b.right - gap
        val bt = b.bottom - gap
        if (r <= l || bt <= t) return
        rect.set(l, t, r, bt)
        val rad = radiusPct.coerceIn(0f, 0.5f) * minOf(r - l, bt - t)
        path.reset()
        path.addRoundRect(rect, rad, rad, android.graphics.Path.Direction.CW)
        val save = canvas.save()
        canvas.clipPath(path)
        inner.setBounds(l.toInt(), t.toInt(), r.toInt(), bt.toInt())
        inner.draw(canvas)
        canvas.restoreToCount(save)
    }

    override fun setAlpha(alpha: Int) { inner.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { inner.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = inner.opacity
    override fun getIntrinsicWidth(): Int = inner.intrinsicWidth
    override fun getIntrinsicHeight(): Int = inner.intrinsicHeight
}
