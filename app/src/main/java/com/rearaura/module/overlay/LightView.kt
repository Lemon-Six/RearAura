package com.rearaura.module.overlay

import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import com.rearaura.module.core.LightParams
import com.rearaura.module.core.LightRenderer

/**
 * 背屏上的全屏透明层：Choreographer 驱动的呼吸灯动画。
 * 真机和预览共用 [LightRenderer]。
 */
class LightView(context: Context, private val params: LightParams) : View(context) {

    private val choreographer = Choreographer.getInstance()
    private val startMs = SystemClock.uptimeMillis()

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isAttachedToWindow) return
            invalidate()
            choreographer.postFrameCallback(this)
        }
    }

    init {
        setWillNotDraw(false)
        isClickable = false
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        choreographer.postFrameCallback(frameCallback)
    }

    override fun onDetachedFromWindow() {
        choreographer.removeFrameCallback(frameCallback)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val elapsed = SystemClock.uptimeMillis() - startMs
        LightRenderer.draw(canvas, width, height, params, elapsed)
    }
}
