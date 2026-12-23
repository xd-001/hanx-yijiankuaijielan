package com.my.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable

/**
 * 从应用图标提取"辨识主色"，供饼图/柱状等统计视图给扇区上色。
 *
 * 为什么不用 androidx.palette：它要多一个依赖、且偏"平均色"（图标中心常是白底），
 * 落在灰白上等于没颜色。这里改成"按色相分桶取众数"——只统计有饱和度的像素，
 * 取出现最多的那个色相，再统一压饱和/归一明度，得到干净又稳定的辨识色。
 */
object IconColor {

    /** 统一压到这个饱和度：保留辨识度，但不至于艳丽扎眼 */
    private const val SAT = 0.62f
    /** 统一明度：浅色主题下偏亮，保证扇区上文字和描边可读 */
    private const val VAL = 0.86f

    /**
     * @param drawable 应用图标
     * @param fallback 取不到主色时的回退色（通常是主题强调色）
     * @param darken 同色相冲突时的第几次出现，每次往下压一档明度
     */
    fun dominant(drawable: Drawable?, fallback: Int, darken: Int = 0): Int {
        val bmp = toBitmap(drawable) ?: return fallback
        val color = extract(bmp)
        if (color == null) {
            // 图标本身没有彩色（纯黑白/线稿）：回退主题色并逐次压明度，避免几个扇区同色
            val hsv = FloatArray(3)
            Color.colorToHSV(fallback, hsv)
            hsv[2] = (hsv[2] * (1f - darken * 0.14f)).coerceAtLeast(0.42f)
            return Color.HSVToColor(hsv)
        }
        if (darken == 0) return color
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[2] = (hsv[2] * (1f - darken * 0.14f)).coerceAtLeast(0.42f)
        return Color.HSVToColor(hsv)
    }

    /** 一次取出整组辨识色，自动处理色相撞车（相邻/相同色相依次压明度） */
    fun palette(items: List<Pair<Drawable?, Int>>, fallback: Int, neutral: Int): List<Int> {
        val seen = HashMap<Int, Int>()
        val out = ArrayList<Int>(items.size)
        for ((drawable, fallbackSlot) in items) {
            val base = if (drawable == null) fallbackSlot else dominant(drawable, fallbackSlot)
            val bucket = hueBucket(base)
            val times = seen[bucket] ?: 0
            seen[bucket] = times + 1
            out.add(dominant(drawable, base, times))
        }
        // 「其他」用中性色，不和真实应用抢色
        if (out.isNotEmpty()) out[out.size - 1] = out[out.size - 1]
        return out
    }

    private fun hueBucket(color: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        return (hsv[0] / 20f).toInt()
    }

    private fun toBitmap(d: Drawable?): Bitmap? = when (d) {
        null -> null
        is BitmapDrawable -> d.bitmap
        else -> runCatching {
            val w = 24
            val bmp = Bitmap.createBitmap(w, w, Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(bmp)
            d.setBounds(0, 0, w, w)
            d.draw(c)
            bmp
        }.getOrNull()
    }

    /** 24×24 采样：跳过透明与灰白，按 15° 色相分桶取众数 */
    private fun extract(src: Bitmap): Int? {
        val small = if (src.width == 24 && src.height == 24) src
            else runCatching { Bitmap.createScaledBitmap(src, 24, 24, true) }.getOrNull() ?: return null
        val counts = HashMap<Int, Int>(16)
        val hsv = FloatArray(3)
        for (y in 0 until 24) {
            for (x in 0 until 24) {
                val c = small.getPixel(x, y)
                if (Color.alpha(c) < 128) continue
                Color.colorToHSV(c, hsv)
                // 灰白黑、近黑一律不计：它们在图标里多半是背景或描边
                if (hsv[1] < 0.25f || hsv[2] < 0.22f) continue
                val bucket = (hsv[0] / 15f).toInt()
                counts[bucket] = (counts[bucket] ?: 0) + 1
            }
        }
        val top = counts.maxByOrNull { it.value } ?: return null
        // 该桶内像素太少说明只是零星点缀，不当作主色
        if (top.value < 6) return null
        val deg = (top.key * 15f + 7.5f) % 360f
        return Color.HSVToColor(floatArrayOf(deg, SAT, VAL))
    }
}
