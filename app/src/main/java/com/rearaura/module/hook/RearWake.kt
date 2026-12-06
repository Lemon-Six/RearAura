package com.rearaura.module.hook

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Display
import android.view.InputEvent
import android.view.KeyEvent
import com.rearaura.module.core.Logx

/**
 * 背屏点亮与常亮。
 *
 * 运行在 com.xiaomi.subscreencenter 进程内：
 * 1. 向 display 1 定向注入 KEYCODE_WAKEUP；
 * 2. 用 MIUI 隐藏的 newWakeLock(flags, tag, displayId) 只给背屏上亮屏锁；
 * 3. 轮询背屏状态，未亮则重试（主屏亮着时系统偶尔压住第一次唤醒）。
 *
 * 所有调用都吞掉异常：唤醒失败只影响“背屏未点亮”，不影响宿主。
 */
object RearWake {

    private const val REAR_DISPLAY_ID = 1
    private const val INJECT_MODE_ASYNC = 0

    private val main = Handler(Looper.getMainLooper())
    private var rearLock: PowerManager.WakeLock? = null
    private var deviceLock: PowerManager.WakeLock? = null
    private var retryEpoch = 0

    /** 点亮并保持背屏亮起 [seconds] 秒。 */
    fun wakeAndHold(ctx: Context, seconds: Float) {
        val durationMs = (seconds.coerceIn(1f, 120f) * 1000f).toLong()
        acquireRearLock(ctx, durationMs)
        wakeDevice(ctx)
        retryEpoch++
        val epoch = retryEpoch
        injectWake(ctx)
        retry(ctx, epoch, 0)
    }

    /** 真正把设备从深度休眠唤醒（背屏亮度才会恢复）；灯灭后靠释放唤醒锁自动回息屏。 */
    private fun wakeDevice(ctx: Context) {
        runCatching {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            if (pm.isInteractive) return
            val now = SystemClock.uptimeMillis()
            val methods = pm.javaClass.methods.filter { it.name == "wakeUp" }
            val m3 = methods.firstOrNull {
                it.parameterTypes.size == 3 && it.parameterTypes[0] == Long::class.javaPrimitiveType
            }
            val m1 = methods.firstOrNull {
                it.parameterTypes.size == 1 && it.parameterTypes[0] == Long::class.javaPrimitiveType
            }
            when {
                m3 != null -> {
                    m3.invoke(pm, now, 1, "RearAura")
                    Logx.i("device woken via wakeUp(long,int,String)")
                }
                m1 != null -> {
                    m1.invoke(pm, now)
                    Logx.i("device woken via wakeUp(long)")
                }
                else -> Logx.w("no PowerManager.wakeUp method found")
            }
        }.onFailure {
            Logx.w("wakeUp failed: ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    fun release() {
        retryEpoch++
        rearLock?.let { lock ->
            runCatching { if (lock.isHeld) lock.release() }
        }
        rearLock = null
        deviceLock?.let { lock ->
            runCatching { if (lock.isHeld) lock.release() }
        }
        deviceLock = null
    }

    private fun acquireRearLock(ctx: Context, durationMs: Long) {
        // 设备级满亮唤醒锁：把整机从休眠拉起并保持亮屏 duration（灯灭后释放即回息屏）。
        runCatching {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            if (deviceLock?.isHeld == true) deviceLock?.release()
            val dl = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "RearAura::device",
            )
            dl.acquire()
            deviceLock = dl
            Logx.i("device bright wake lock acquired for ${durationMs}ms")
        }.onFailure {
            Logx.w("device wake lock failed: ${it.javaClass.simpleName}: ${it.message}")
        }
        runCatching {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            val factory = pm.javaClass.getMethod(
                "newWakeLock",
                Int::class.javaPrimitiveType,
                String::class.java,
                Int::class.javaPrimitiveType,
            )
            val lock = factory.invoke(
                pm,
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "RearAura::rear",
                REAR_DISPLAY_ID,
            ) as? PowerManager.WakeLock ?: run {
                Logx.w("rear wake lock API unavailable")
                return
            }
            if (rearLock?.isHeld == true) rearLock?.release()
            lock.acquire(durationMs)
            rearLock = lock
            Logx.i("rear wake lock acquired for ${durationMs}ms")
        }.onFailure {
            Logx.w("acquire rear wake lock failed: ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    private fun retry(ctx: Context, epoch: Int, attempt: Int) {
        main.postDelayed({
            if (epoch != retryEpoch) return@postDelayed
            if (isRearOn(ctx)) {
                Logx.i("rear display ON")
                return@postDelayed
            }
            if (attempt >= 5) {
                Logx.w("rear display still off after retries")
                return@postDelayed
            }
            injectWake(ctx)
            retry(ctx, epoch, attempt + 1)
        }, if (attempt == 0) 450L else 600L)
    }

    private fun isRearOn(ctx: Context): Boolean = runCatching {
        val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        dm.getDisplay(REAR_DISPLAY_ID)?.state == Display.STATE_ON
    }.getOrDefault(false)

    private fun injectWake(ctx: Context) {
        runCatching {
            val input = ctx.getSystemService(Context.INPUT_SERVICE)
                ?: Class.forName("android.hardware.input.InputManager")
                    .getMethod("getInstance").invoke(null)
            val inject = input.javaClass.getMethod(
                "injectInputEvent",
                InputEvent::class.java,
                Int::class.javaPrimitiveType,
            )
            val setDisplayId = InputEvent::class.java
                .getMethod("setDisplayId", Int::class.javaPrimitiveType)
            val now = SystemClock.uptimeMillis()
            val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_WAKEUP, 0)
            val up = KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_WAKEUP, 0)
            setDisplayId.invoke(down, REAR_DISPLAY_ID)
            setDisplayId.invoke(up, REAR_DISPLAY_ID)
            val downOk = inject.invoke(input, down, INJECT_MODE_ASYNC) as? Boolean ?: false
            val upOk = inject.invoke(input, up, INJECT_MODE_ASYNC) as? Boolean ?: false
            Logx.i("wake key injected to display $REAR_DISPLAY_ID (down=$downOk up=$upOk)")
        }.onFailure {
            Logx.w("wake inject failed: ${it.javaClass.simpleName}: ${it.message}")
        }
    }
}
