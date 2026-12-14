package com.my.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 槽位可以放「动作」而不只是应用。
 *
 * 存的时候用 action: 前缀，跟包名区分开（包名里不会有冒号）。
 * 手电筒走系统免权限接口；支付宝/微信走官方 URL scheme，
 * 后者在不同版本可能失效，所以执行失败要能明确告诉用户。
 */
object QuickActions {

    const val PREFIX = "action:"

    /** 每个动作的元信息 */
    data class Action(
        val id: String,
        val label: String,
        val desc: String,
        val color: Int
    )

    val ALL: List<Action> = listOf(
        Action(PREFIX + "torch", "手电筒", "开关手电筒，不用解锁", 0xFFF2B21B.toInt()),
        Action(PREFIX + "ali_scan", "支付宝扫一扫", "直接跳到扫一扫", 0xFF1677FF.toInt()),
        Action(PREFIX + "ali_pay", "支付宝付款码", "直接调出付款码", 0xFF1677FF.toInt()),
        Action(PREFIX + "wx_scan", "微信扫一扫", "直接跳扫一扫", 0xFF07C160.toInt())
    )

    fun isAction(id: String): Boolean = id.startsWith(PREFIX)

    fun find(id: String): Action? = ALL.find { it.id == id }

    /** 显示名（列表、预览、日志都用这个） */
    fun label(id: String): String = find(id)?.label ?: id.removePrefix(PREFIX)

    /**
     * 执行动作。返回 null 表示成功，返回字符串表示失败原因（可以直接弹给用户）。
     */
    fun execute(context: Context, id: String): String? {
        return when (id) {
            PREFIX + "torch" -> toggleTorch(context)
            // 支付宝：10000007 扫一扫、20000056 付款码（向商家付款）
            // 注意 10000003 是手机充值，别再用了
            PREFIX + "ali_scan" -> openScheme(context, "alipays://platformapi/startapp?appId=10000007", "支付宝")
            PREFIX + "ali_pay" -> openScheme(context, "alipays://platformapi/startapp?appId=20000056", "支付宝")
            // 微信：scanqrcode 是新接口，dl/scan 那套早失效了
            PREFIX + "wx_scan" -> openScheme(context, "weixin://scanqrcode", "微信")
            else -> "未知动作"
        }
    }

    /**
     * 手电筒开关不能靠进程内布尔：进程被回收重建后它又变回 false，而手电筒其实还亮着，
     * 再点一下就会「反向」。这里每次切换都向 CameraManager 注册一次 TorchCallback 回读
     * 系统真实状态（首次注册会立刻回调所有带闪光灯相机的当前状态），取反后下发，用完即注销；
     * 不保留进程内状态，所以系统快捷开关 / 其他应用改过状态、进程重建后都不会翻错。
     */
    private fun toggleTorch(context: Context): String? {
        val thread = HandlerThread("QuickTorchState")
        thread.start()
        var callback: CameraManager.TorchCallback? = null
        var manager: CameraManager? = null
        return try {
            val mgr = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            manager = mgr
            val id = mgr.cameraIdList.firstOrNull { camId ->
                val ch = mgr.getCameraCharacteristics(camId)
                ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: return "这台机器没有闪光灯"

            val known = AtomicBoolean(false)
            val currentOn = AtomicBoolean(false)
            val ready = CountDownLatch(1)
            val cb = object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    if (cameraId == id) {
                        currentOn.set(enabled)
                        known.set(true)
                        ready.countDown()
                    }
                }

                override fun onTorchModeUnavailable(cameraId: String) {
                    if (cameraId == id) {
                        known.set(false)
                        ready.countDown()
                    }
                }
            }
            callback = cb
            // 回调放独立 HandlerThread：下面要等首次回调把当前状态送过来，
            // 若回调排在主线程 looper，主线程一 await 就互相等死了。
            mgr.registerTorchCallback(cb, Handler(thread.looper))
            // 首次回调是异步的，通常几毫秒到；最多等 800ms，超时按失败提示，绝不瞎翻状态
            if (!ready.await(800, TimeUnit.MILLISECONDS)) return "读取手电筒状态超时，请重试"
            if (!known.get()) return "手电筒暂时不可用（可能被相机占用）"
            mgr.setTorchMode(id, !currentOn.get())
            null
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            "手电筒开不了（${e.javaClass.simpleName}）"
        } catch (e: Exception) {
            "手电筒开不了（${e.javaClass.simpleName}）"
        } finally {
            // 用完就注销，不长期持有相机服务回调
            callback?.let { cb -> manager?.let { m -> runCatching { m.unregisterTorchCallback(cb) } } }
            thread.quitSafely()
        }
    }

    private fun openScheme(context: Context, url: String, appName: String): String? {
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            null
        }.getOrElse {
            "打不开 $appName，可能没装或该功能被限制"
        }
    }

    /**
     * 动作图标：手绘矢量。
     * 不依赖任何 App 的图标，也不占位图传输量（在插件里是按需生成的位图）。
     */
    fun drawable(context: Context, id: String): Drawable? {
        val act = find(id) ?: return null
        val size = 96
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val s = size.toFloat()

        // 底色圆角方块
        p.color = act.color
        c.drawRoundRect(RectF(0f, 0f, s, s), s * 0.24f, s * 0.24f, p)

        // 白色前景
        p.color = Color.WHITE
        p.style = Paint.Style.STROKE
        p.strokeWidth = s * 0.075f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND

        when (id) {
            PREFIX + "torch" -> {
                // 手电筒：灯头 + 光束
                p.style = Paint.Style.FILL
                c.drawRoundRect(RectF(s * 0.36f, s * 0.18f, s * 0.64f, s * 0.40f), s * 0.04f, s * 0.04f, p)
                c.drawRoundRect(RectF(s * 0.42f, s * 0.40f, s * 0.58f, s * 0.80f), s * 0.03f, s * 0.03f, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = s * 0.05f
                c.drawLine(s * 0.28f, s * 0.22f, s * 0.20f, s * 0.14f, p)
                c.drawLine(s * 0.72f, s * 0.22f, s * 0.80f, s * 0.14f, p)
            }
            PREFIX + "wx_scan", PREFIX + "ali_scan" -> {
                // 扫码：四个角 + 中间横线
                val m = s * 0.26f
                val l = s * 0.14f
                c.drawLine(m, m, m + l, m, p)
                c.drawLine(m, m, m, m + l, p)
                c.drawLine(s - m, m, s - m - l, m, p)
                c.drawLine(s - m, m, s - m, m + l, p)
                c.drawLine(m, s - m, m + l, s - m, p)
                c.drawLine(m, s - m, m, s - m - l, p)
                c.drawLine(s - m, s - m, s - m - l, s - m, p)
                c.drawLine(s - m, s - m, s - m, s - m - l, p)
                c.drawLine(s * 0.32f, s * 0.5f, s * 0.68f, s * 0.5f, p)
            }
            else -> {
                // 付款码：几条竖线 + 一个方框
                p.style = Paint.Style.FILL
                c.drawRect(RectF(s * 0.28f, s * 0.30f, s * 0.34f, s * 0.70f), p)
                c.drawRect(RectF(s * 0.38f, s * 0.30f, s * 0.42f, s * 0.70f), p)
                c.drawRect(RectF(s * 0.46f, s * 0.30f, s * 0.54f, s * 0.70f), p)
                c.drawRect(RectF(s * 0.58f, s * 0.30f, s * 0.62f, s * 0.70f), p)
                c.drawRect(RectF(s * 0.66f, s * 0.30f, s * 0.72f, s * 0.70f), p)
            }
        }
        return BitmapDrawable(context.resources, bmp)
    }

    /** 给插件用的位图（尺寸可调，控制 Binder 传输量） */
    fun bitmap(context: Context, id: String, size: Int): Bitmap? {
        val d = drawable(context, id) ?: return null
        return runCatching {
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            d.setBounds(0, 0, size, size)
            d.draw(c)
            bmp
        }.getOrNull()
    }
}
