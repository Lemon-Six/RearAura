package com.rearaura.module.hook

import android.app.Activity
import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.view.WindowManager
import com.rearaura.module.core.Logx
import com.rearaura.module.core.RemoteConfig
import com.rearaura.module.overlay.LightView

/**
 * 呼吸灯的落点（运行在 com.xiaomi.subscreencenter 进程内）。
 *
 * 主通道：向 display 1 叠一层 TYPE_APPLICATION_OVERLAY 窗口（layer 111000 > 桌面 21000），
 *        能盖在 MIUI 背屏提醒（画在 SubScreenLauncher 里）之上。
 * 注意：只画叠层、不画桌面层，两个都画会出现双环（用户明确反馈过）。
 *
 * 触发可能发生在背屏熄灭时：先设备级唤醒，再挂叠层窗口。
 */
object RearEffect {

    private const val REAR_DISPLAY_ID = 1

    private val main = Handler(Looper.getMainLooper())

    private var host: Activity? = null
    private var light: LightView? = null
    private var lightParent: ViewGroup? = null

    private var overlay: LightView? = null
    private var overlayWm: WindowManager? = null

    private var pending: RemoteConfig? = null
    private var pendingAt = 0L
    private var stopTask: Runnable? = null
    private var epoch = 0

    @Volatile
    var showing: Boolean = false
        private set

    /** 背屏桌面 onResume：记下宿主，若有待显示且叠层未在显示时挂载。 */
    fun onResume(activity: Activity) {
        main.post {
            host = activity
            // 唤醒会触发 SubScreenLauncher.onResume；叠层已显示时绝不能再走桌面层，
            // 否则 showIn() 会 removeOverlay()，环被壁纸/智能面板盖住（实测无环）。
            if (overlay != null) return@post
            val config = pending
            if (config != null && System.currentTimeMillis() - pendingAt < 20_000L) {
                showIn(activity, config, "launcher")
            }
        }
    }

    fun onPause(activity: Activity) {
        main.post {
            if (host === activity) host = null
            removeAll()
        }
    }

    fun onDestroy(activity: Activity) {
        main.post {
            if (host === activity) host = null
            removeAll()
        }
    }

    /** 收到触发：唤醒背屏并在桌面或兜底窗口上显示。 */
    fun trigger(context: Context, config: RemoteConfig, pkg: String) {
        main.post {
            epoch++
            val myEpoch = epoch
            pending = config
            pendingAt = System.currentTimeMillis()
            RearWake.wakeAndHold(context, config.duration)

            // 优先用高 z 序叠层窗口，能盖在 MIUI 自带提醒之上；成功则不再画桌面层，避免双环。
            if (addOverlay(context, config)) {
                scheduleStop(config.duration)
                Logx.i("light shown via top overlay for ${config.duration}s")
                return@post
            }
            val activity = host
            if (activity != null) {
                showIn(activity, config, "launcher:$pkg")
            } else {
                scheduleOverlayFallback(context, myEpoch, config)
            }
        }
    }

    fun stop() {
        main.post {
            epoch++
            pending = null
            removeAll()
            RearWake.release()
            Logx.i("effect stopped")
        }
    }

    private fun scheduleOverlayFallback(context: Context, myEpoch: Int, config: RemoteConfig) {
        main.postDelayed({
            if (myEpoch != epoch || light != null || overlay != null) return@postDelayed
            val activity = host
            if (activity != null) {
                showIn(activity, config, "launcher-after-wake")
            } else {
                addOverlay(context, config)
                scheduleStop(config.duration)
            }
        }, 1_300L)
    }

    private fun showIn(activity: Activity, config: RemoteConfig, source: String) {
        removeOverlay()
        removeLight()
        val parent = activity.window?.decorView as? ViewGroup ?: run {
            Logx.w("decorView unavailable, fallback to overlay")
            addOverlay(activity.applicationContext, config)
            scheduleStop(config.duration)
            return
        }
        val view = LightView(activity, config.params)
        view.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
        parent.addView(
            view,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        light = view
        lightParent = parent
        showing = true
        scheduleStop(config.duration)
        Logx.i("light shown via $source for ${config.duration}s")
    }

    private fun addOverlay(context: Context, config: RemoteConfig): Boolean {
        removeOverlay()
        // 上一次若画在桌面层，先摘掉，避免新旧两层同时显示成双环。
        removeLight()
        return runCatching {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            val display = dm.getDisplay(REAR_DISPLAY_ID) ?: run {
                Logx.w("rear display $REAR_DISPLAY_ID not found")
                return false
            }
            val displayContext = context.createDisplayContext(display)
            val wm = displayContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                    or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT,
            )
            // 背屏在 doze 下往往只有约 1 nit；用窗口亮度尽量把它拉亮。
            lp.screenBrightness = 1.0f
            lp.alpha = 1.0f
            // 背屏左侧有 296px 摄像头 cutout；必须像桌面层一样绘制到 cutout 区域，
            // 否则窗口会被往右内缩，环就偏离摄像头。
            lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            val view = LightView(displayContext, config.params)
            wm.addView(view, lp)
            overlay = view
            overlayWm = wm
            showing = true
            Logx.i("light shown via overlay on display ${display.displayId}")
            true
        }.onFailure {
            Logx.w("overlay fallback failed: ${it.javaClass.simpleName}: ${it.message}")
        }.getOrDefault(false)
    }

    private fun scheduleStop(seconds: Float) {
        stopTask?.let { main.removeCallbacks(it) }
        val task = Runnable {
            fadeOutAndRemove()
            Logx.i("light duration finished, fading out")
        }
        stopTask = task
        main.postDelayed(task, (seconds.coerceIn(1f, 120f) * 1000f).toLong())
    }

    /** 时间结束时平滑淡出（1500ms），动画结束后再移除视图。 */
    private fun fadeOutAndRemove() {
        val view = light ?: overlay
        if (view == null) {
            removeAll()
            return
        }
        val myEpoch = epoch
        view.animate()
            .alpha(0f)
            .setDuration(1500L)
            .withEndAction {
                // 淡出期间又来了消息：trigger 已 epoch++ 并挂上新灯，
                // 这里不能再 removeAll()，否则会把刚接上的灯和新计时器一起清掉。
                if (myEpoch == epoch) removeAll()
            }
            .start()
    }

    private fun removeLight() {
        val view = light ?: return
        // 切到别的显示路径时，旧淡出动画的收尾动作必须失效。
        runCatching { view.animate().withEndAction(Runnable {}) }
        runCatching {
            (view.parent as? ViewGroup)?.removeView(view)
                ?: lightParent?.removeView(view)
        }.onFailure { Logx.w("remove light failed: ${it.message}") }
        light = null
        lightParent = null
        showing = false
    }

    private fun removeOverlay() {
        val view = overlay ?: return
        runCatching { view.animate().withEndAction(Runnable {}) }
        runCatching { overlayWm?.removeView(view) }
            .onFailure { Logx.w("remove overlay failed: ${it.message}") }
        overlay = null
        overlayWm = null
        showing = false
    }

    private fun removeAll() {
        stopTask?.let { main.removeCallbacks(it) }
        stopTask = null
        pending = null
        removeLight()
        removeOverlay()
        showing = false
        // 灯/淡出结束后再释放唤醒锁，设备自动回到息屏。
        RearWake.release()
    }
}
