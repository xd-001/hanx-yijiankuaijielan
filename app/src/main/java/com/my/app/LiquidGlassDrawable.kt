package com.my.app

import android.annotation.TargetApi
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View

/**
 * 液态玻璃对比版（借鉴 photoo 的镜头玻璃做法，AGSL 自己实现，不引入第三方库）：
 * 把背景光场按 1/4 分辨率截下来，交给 RuntimeShader 做圆角 SDF 折射 + 边缘色散 + 模糊 + 提亮。
 * API 33 以下 / 着色器失败自动退回原来的 ProGlassDrawable / 旧导航底板。
 */
class LiquidBackdrop(val source: View) {

    private var cache: Bitmap? = null
    private var dirty = true
    private var listening = false

    fun ensureCaptured(): Bitmap? {
        val w = source.width
        val h = source.height
        if (w <= 0 || h <= 0) return null
        if (!listening) {
            listening = true
            runCatching {
                source.viewTreeObserver.addOnDrawListener { dirty = true }
            }
        }
        val nw = (w / CAPTURE_DIV).coerceAtLeast(1)
        val nh = (h / CAPTURE_DIV).coerceAtLeast(1)
        var bmp = cache
        if (bmp == null || bmp.isRecycled || bmp.width != nw || bmp.height != nh) {
            bmp?.recycle()
            bmp = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888)
            cache = bmp
            dirty = true
        }
        if (dirty) {
            dirty = false
            runCatching {
                val c = Canvas(bmp)
                c.scale(nw.toFloat() / w, nh.toFloat() / h)
                source.draw(c)
            }
        }
        return bmp
    }

    private companion object {
        const val CAPTURE_DIV = 4
    }
}

class LiquidGlassDrawable(
    private val radiusPx: Float,
    private val dark: Boolean,
    private val heroTint: Int? = null,
    private val strokePx: Float = 3.6f,
    private val backdrop: LiquidBackdrop,
    private val fallback: Drawable?,
    private val panel: Boolean = false,
    private val density: Float = 2.625f
) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private var engine: LiquidShaderEngine? = null
    private var engineFailed = false
    private var drawAlpha = 1f

    private fun getEngine(): LiquidShaderEngine? {
        if (Build.VERSION.SDK_INT < 33) return null
        engine?.let { return it }
        if (engineFailed) return null
        return try {
            LiquidShaderEngine().also { engine = it }
        } catch (t: Throwable) {
            engineFailed = true
            null
        }
    }

    private fun drawFallback(canvas: Canvas) {
        val f = fallback ?: return
        f.setBounds(bounds)
        f.draw(canvas)
    }

    private fun drawGlow(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, color: Int) {
        val gk = if (UiTweaks.cardGloss) UiTweaks.cardGlossPct else 0f
        if (gk <= 0.01f) return
        val a0 = ((if (dark) 0x42 else 0x4D) * gk).toInt().coerceIn(0, 255)
        val a1 = ((if (dark) 0x15 else 0x18) * gk).toInt().coerceIn(0, 255)
        canvas.save()
        canvas.scale(1f, ry / rx, cx, cy)
        rimPaint.shader = RadialGradient(
            cx, cy, rx,
            intArrayOf(
                Color.argb(a0, Color.red(color), Color.green(color), Color.blue(color)),
                Color.argb(a1, Color.red(color), Color.green(color), Color.blue(color)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.47f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, rx, rimPaint)
        canvas.restore()
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        val w = rect.width()
        val h = rect.height()
        val rad = radiusPx.coerceAtMost(minOf(w, h) / 2f)
        val view = callback as? View
        val content = backdrop.ensureCaptured()
        val eng = if (content != null && view != null) getEngine() else null
        if (eng == null || content == null || view == null) {
            drawFallback(canvas)
            return
        }
        val loc = IntArray(2)
        val bgLoc = IntArray(2)
        view.getLocationInWindow(loc)
        backdrop.source.getLocationInWindow(bgLoc)
        val ox = (loc[0] + b.left - bgLoc[0]).toFloat()
        val oy = (loc[1] + b.top - bgLoc[1]).toFloat()
        val sx = content.width.toFloat() / backdrop.source.width.coerceAtLeast(1)
        val sy = content.height.toFloat() / backdrop.source.height.coerceAtLeast(1)
        val bevel = (if (panel) 16f else 14f) * density
        val refract = (if (panel) 11f else 9f) * density
        val blurStep = 4f * density
        val vibrancy = 0.22f
        val highlight = (if (panel) 0.70f else if (heroTint != null) 0.65f else 0.50f) *
            (if (UiTweaks.card3d) 1f else 0.35f)
        val tint = if (dark) Color.argb(0x73, 16, 18, 24) else Color.argb(0x52, 250, 250, 252)
        val ok = eng.draw(
            canvas, paint, content, sx, sy,
            b.left.toFloat(), b.top.toFloat(), w, h, rad,
            ox, oy, bevel, refract, blurStep, tint, highlight, vibrancy, drawAlpha
        )
        if (!ok) {
            drawFallback(canvas)
            return
        }
        paint.shader = null
        paint.alpha = 255

        // 主角卡内部一团主题色柔光（沿用 Pro 卡的做法，保证 Pro 辨识度）
        if (heroTint != null && UiTweaks.cardGloss) {
            path.reset()
            path.addRoundRect(rect, rad, rad, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(path)
            rimPaint.style = Paint.Style.FILL
            drawGlow(canvas, rect.left + w * 0.20f, rect.top + h * 0.24f, w * 0.74f, h * 1.02f, heroTint)
            if (!dark) {
                canvas.save()
                canvas.scale(1f, (h * 0.9f) / (w * 0.50f), rect.left + w * 0.86f, rect.top + h * 0.18f)
                rimPaint.shader = RadialGradient(
                    rect.left + w * 0.86f, rect.top + h * 0.18f, w * 0.50f,
                    intArrayOf(Color.argb(0x2B, 255, 180, 116), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawCircle(rect.left + w * 0.86f, rect.top + h * 0.18f, w * 0.50f, rimPaint)
                canvas.restore()
            }
            rimPaint.shader = null
            if (UiTweaks.lensBeam) {
                val bw = w * 0.42f
                rimPaint.shader = LinearGradient(
                    rect.left + bw * 0.55f, rect.top, rect.left + bw * 1.95f, rect.bottom,
                    intArrayOf(Color.TRANSPARENT, Color.argb(if (dark) 0x34 else 0x5A, 255, 255, 255), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawRect(rect, rimPaint)
                rimPaint.shader = null
            }
            canvas.restore()
        }

        // 顶左镜面亮棱 + 顶部内缘细线（与 ProGlassDrawable 保持同一套亮棱语言）
        if (strokePx <= 0.01f || (!UiTweaks.card3d && !UiTweaks.cardGloss)) return
        val inset = strokePx / 2f
        val br = RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset)
        rimPaint.style = Paint.Style.STROKE
        rimPaint.strokeWidth = strokePx
        rimPaint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            if (dark) intArrayOf(
                Color.argb(0xB3, 255, 255, 255), Color.argb(0x66, 255, 255, 255),
                Color.argb(0x1A, 255, 255, 255), Color.argb(0x40, 255, 255, 255)
            ) else intArrayOf(
                Color.argb(0xF8, 255, 255, 255), Color.argb(0xD0, 255, 255, 255),
                Color.argb(0x52, 255, 255, 255), Color.argb(0xC4, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.30f, 0.68f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(br, (rad - inset).coerceAtLeast(0f), (rad - inset).coerceAtLeast(0f), rimPaint)
        rimPaint.shader = LinearGradient(
            br.left, br.top, br.right, br.top,
            intArrayOf(Color.TRANSPARENT, Color.argb(if (dark) 0x55 else 0xFA, 255, 255, 255),
                Color.argb(if (dark) 0x25 else 0x88, 255, 255, 255), Color.TRANSPARENT),
            floatArrayOf(0f, 0.16f, 0.84f, 1f), Shader.TileMode.CLAMP
        )
        rimPaint.strokeWidth = (strokePx * 0.72f).coerceAtLeast(1.5f)
        canvas.drawLine(br.left + rad * 0.62f, br.top + strokePx * 0.52f,
            br.right - rad * 0.62f, br.top + strokePx * 0.52f, rimPaint)
        rimPaint.style = Paint.Style.FILL
        rimPaint.shader = null
    }

    override fun setAlpha(alpha: Int) {
        drawAlpha = alpha / 255f
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

@TargetApi(33)
private class LiquidShaderEngine {

    private val shader = RuntimeShader(SHADER_SOURCE)
    private var lastBmp: Bitmap? = null

    fun draw(
        canvas: Canvas, paint: Paint, content: Bitmap, sx: Float, sy: Float,
        left: Float, top: Float, w: Float, h: Float, radius: Float,
        ox: Float, oy: Float, bevel: Float, refract: Float, blurStep: Float,
        tint: Int, highlight: Float, vibrancy: Float, alpha: Float
    ): Boolean {
        return try {
            if (lastBmp !== content) {
                val bs = BitmapShader(content, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                val m = Matrix()
                m.setScale(sx, sy)
                bs.setLocalMatrix(m)
                lastBmp = content
                shader.setInputShader("content", bs)
            }
            shader.setFloatUniform("glassSize", w, h)
            shader.setFloatUniform("shape", radius, bevel, refract, blurStep)
            shader.setFloatUniform("bgOffset", ox, oy)
            shader.setFloatUniform(
                "tint",
                Color.red(tint) / 255f, Color.green(tint) / 255f,
                Color.blue(tint) / 255f, Color.alpha(tint) / 255f
            )
            shader.setFloatUniform("highlight", highlight)
            shader.setFloatUniform("vibrancy", vibrancy)
            paint.style = Paint.Style.FILL
            paint.shader = shader
            paint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.translate(left, top)
            canvas.drawRect(0f, 0f, w, h, paint)
            canvas.restore()
            true
        } catch (t: Throwable) {
            false
        }
    }

    private companion object {
        const val SHADER_SOURCE = """
uniform shader content;
uniform float2 glassSize;
uniform float2 bgOffset;
uniform float4 shape;
uniform float4 tint;
uniform float highlight;
uniform float vibrancy;

float sdRound(float2 p, float2 hs, float r) {
    float2 q = abs(p) - hs + float2(r, r);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

half4 main(float2 coord) {
    float2 hs = glassSize * 0.5;
    float2 c = coord - hs;
    float r = shape.x;
    float bevel = shape.y;
    float refract = shape.z;
    float blurStep = shape.w;
    float sd = sdRound(c, hs, r);
    float alpha = 1.0 - smoothstep(-1.0, 1.0, sd);
    if (alpha <= 0.001) {
        return half4(0.0);
    }
    float gx = sdRound(c + float2(1.0, 0.0), hs, r) - sdRound(c - float2(1.0, 0.0), hs, r);
    float gy = sdRound(c + float2(0.0, 1.0), hs, r) - sdRound(c - float2(0.0, 1.0), hs, r);
    float2 n = normalize(float2(gx, gy) + float2(0.0001, 0.0001));
    float inside = max(-sd, 0.0);
    float rim = 1.0 - smoothstep(0.0, bevel, inside);
    float bend = refract * rim * rim;
    float2 uv = coord + bgOffset - n * bend;
    float bx = blurStep;
    float4 col = float4(content.eval(uv)) * 0.28;
    col += float4(content.eval(uv + float2(bx, 0.0))) * 0.18;
    col += float4(content.eval(uv - float2(bx, 0.0))) * 0.18;
    col += float4(content.eval(uv + float2(0.0, bx))) * 0.18;
    col += float4(content.eval(uv - float2(0.0, bx))) * 0.18;
    float fringe = bend * 0.5;
    if (fringe > 0.5) {
        float cr = float(content.eval(uv + n * fringe).r);
        float cb = float(content.eval(uv - n * fringe).b);
        col.r = mix(col.r, cr, 0.6);
        col.b = mix(col.b, cb, 0.6);
    }
    float lum = dot(col.rgb, float3(0.2126, 0.7152, 0.0722));
    col.rgb = mix(float3(lum, lum, lum), col.rgb, 1.0 + vibrancy);
    col.rgb = mix(col.rgb, tint.rgb, tint.a);
    float spec = pow(max(dot(n, float2(-0.55, -0.835)), 0.0), 8.0) * rim;
    col.rgb += float3(spec * highlight, spec * highlight, spec * highlight);
    return half4(half3(col.rgb * alpha), half(alpha));
}
"""
    }
}
