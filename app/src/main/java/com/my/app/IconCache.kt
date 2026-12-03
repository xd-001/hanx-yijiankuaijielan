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
        cache.get(pkg)?.let { return it }
        val d = runCatching { context.packageManager.getApplicationIcon(pkg) }.getOrNull() ?: return null
        cache.put(pkg, d)
        return d
    }

    /** 自定义图标（借用/相册）优先，没有就回落到系统图标 */
    fun getWithOverride(context: Context, pkg: String): Drawable? {
        AppIcons.drawable(context, pkg)?.let { return it }
        return get(context, pkg)
    }

    fun clear() {
        cache.evictAll()
    }
}
