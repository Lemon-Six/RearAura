package com.rearaura.module.core

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 呼吸灯渲染引擎。
 *
 * 真机背屏的 View 与 App 内预览共用这一份绘制逻辑和 [BackscreenGeometry]，
 * 预览所见即真机所得。所有效果只用 Canvas 基础图元 + 渐变，不依赖 BlurMaskFilter，
 * 因此在硬件加速画布上也能得到稳定的辉光。
 */
object LightRenderer {

    /** 首尾同色的彩虹带，保证 SweepGradient 无缝。 */
    private val rainbow = intArrayOf(
        Color.rgb(255, 64, 96),
        Color.rgb(255, 138, 48),
        Color.rgb(255, 214, 64),
        Color.rgb(96, 224, 130),
        Color.rgb(56, 217, 255),
        Color.rgb(96, 140, 255),
        Color.rgb(178, 110, 255),
        Color.rgb(255, 80, 200),
        Color.rgb(255, 64, 96),
    )

    fun draw(canvas: Canvas, width: Int, height: Int, params: LightParams, timeMs: Long) {
        if (width <= 0 || height <= 0) return

        val seconds = (timeMs % 3_600_000L) / 1000f
        val breathPhase = seconds * params.speed
        val flowPhase = seconds * params.flowSpeed

        val breathT = when (params.breathStyle) {
            BreathStyle.STEADY -> 1f
            BreathStyle.BREATHE -> ((Math.sin(breathPhase * Math.PI.toDouble()) + 1.0) / 2.0).toFloat()
            BreathStyle.BLINK -> if (breathPhase % 1f < 0.5f) 1f else 0f
        }
        val alpha = when (params.breathStyle) {
            BreathStyle.STEADY -> 1f
            BreathStyle.BREATHE -> 0.18f + 0.82f * breathT
            BreathStyle.BLINK -> if (breathPhase % 1f < 0.5f) 1f else 0f
        }
        if (alpha <= 0.02f) return

        val g = BackscreenGeometry.current(width, height)
        val minDim = minOf(width, height).toFloat()
        val thick = (params.ringThickness * minDim).coerceAtLeast(1.8f)
        val scale = params.ringScale.coerceIn(0.6f, 1.4f) * (0.972f + 0.038f * breathT)
        val ox = params.ringOffsetX * width
        val oy = params.ringOffsetY * height
        val glow = params.glow.coerceIn(0f, 1.6f)

        when (params.shape) {
            LightShape.DUAL_RING -> {
                for (top in listOf(true, false)) {
                    val rect = BackscreenGeometry.ringRect(g, top, ox, oy, scale)
                    drawRing(canvas, rect, params, flowPhase, alpha, thick, glow, depth = if (top) 0.85f else 1f)
                }
            }

            LightShape.CONTOUR -> {
                val path = BackscreenGeometry.contourPath(g, ox, oy, scale)
                drawPath(
                    canvas, path,
                    g.module.centerX() + ox, g.module.centerY() + oy,
                    params, flowPhase, alpha, thick, glow,
                )
            }

            LightShape.RING -> {
                val rect = BackscreenGeometry.ringRect(g, top = true, ox, oy, scale)
                drawRing(canvas, rect, params, flowPhase, alpha, thick, glow, depth = 1f)
            }

            LightShape.LINE ->
                drawBar(canvas, width, height, minDim, params, params.bar, flowPhase, alpha)
            LightShape.EDGE ->
                drawEdgeLine(canvas, width, height, minDim, params, params.bar, flowPhase, alpha)
            LightShape.RIPPLE ->
                drawRipple(canvas, width, height, minDim, g, params, params.bar, flowPhase, seconds, alpha)
            LightShape.MATRIX ->
                drawMatrix(canvas, width, height, minDim, params, params.bar, flowPhase, seconds, alpha)
            LightShape.DEPTH ->
                drawTunnel(canvas, width, height, minDim, params, params.bar, flowPhase, seconds, alpha)
        }
    }

    private fun drawRing(
        canvas: Canvas,
        rect: RectF,
        params: LightParams,
        flowPhase: Float,
        alpha: Float,
        thick: Float,
        glow: Float,
        depth: Float,
    ) {
        val cx = rect.centerX()
        val cy = rect.centerY()
        val radius = rect.width() / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        // 下环略亮，双环更有层次。
        val a = alpha * depth
        if (glow > 0.01f) {
            for (i in 0 until 2) {
                val factor = if (i == 0) 2.5f else 1.7f
                paint.strokeWidth = thick * factor
                applyColor(paint, params, flowPhase, a * (if (i == 0) 0.10f else 0.20f) * glow, cx, cy)
                canvas.drawCircle(cx, cy, radius, paint)
            }
        }
        paint.strokeWidth = thick
        applyColor(paint, params, flowPhase, a, cx, cy)
        canvas.drawCircle(cx, cy, radius, paint)
    }

    private fun drawPath(
        canvas: Canvas,
        path: android.graphics.Path,
        cx: Float,
        cy: Float,
        params: LightParams,
        flowPhase: Float,
        alpha: Float,
        thick: Float,
        glow: Float,
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        if (glow > 0.01f) {
            for (i in 0 until 2) {
                val factor = if (i == 0) 2.5f else 1.7f
                paint.strokeWidth = thick * factor
                applyColor(paint, params, flowPhase, alpha * (if (i == 0) 0.10f else 0.20f) * glow, cx, cy)
                canvas.drawPath(path, paint)
            }
        }
        paint.strokeWidth = thick
        applyColor(paint, params, flowPhase, alpha, cx, cy)
        canvas.drawPath(path, paint)
    }

    private fun drawBar(
        canvas: Canvas,
        width: Int,
        height: Int,
        minDim: Float,
        params: LightParams,
        bar: BarParams,
        flowPhase: Float,
        alpha: Float,
    ) {
        val thick = (bar.thickness * minDim).coerceAtLeast(2f)
        val cx = bar.x * width
        val cy = bar.y * height
        // 以横线为基准，绕中心点旋转；长度始终相对背屏宽度计算。
        val len = (bar.length * width).coerceAtLeast(thick)
        val rect = RectF(cx - len / 2f, cy - thick / 2f, cx + len / 2f, cy + thick / 2f)
        val corner = thick / 2f

        canvas.save()
        canvas.rotate(bar.rotation.coerceIn(0f, 180f), cx, cy)

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val glow = params.glow.coerceIn(0f, 1.6f)
        if (glow > 0.01f) {
            val pad = thick * 0.75f * glow
            val glowRect = RectF(rect).apply { inset(-pad, -pad) }
            val glowPaint = Paint(fill)
            applyBarColor(glowPaint, params, flowPhase, alpha * 0.22f * glow, rect)
            canvas.drawRoundRect(glowRect, corner + pad, corner + pad, glowPaint)
        }
        applyBarColor(fill, params, flowPhase, alpha, rect)
        canvas.drawRoundRect(rect, corner, corner, fill)

        canvas.restore()
    }

    /** 轮廓线：沿背屏边缘描一圈，粗细与圆角沿用线条参数。 */
    private fun drawEdgeLine(
        canvas: Canvas,
        width: Int,
        height: Int,
        minDim: Float,
        params: LightParams,
        bar: BarParams,
        flowPhase: Float,
        alpha: Float,
    ) {
        val thick = (bar.thickness * minDim).coerceAtLeast(2f)
        val inset = thick / 2f + minDim * 0.01f
        // 以屏幕中心缩放外框：1 = 贴边，0.6 = 缩到 60%；轮廓线不放大到屏幕外。
        val s = bar.scale.coerceIn(0.6f, 1f)
        val cx = width / 2f
        val cy = height / 2f
        val base = RectF(inset, inset, width - inset, height - inset)
        val rect = RectF(
            cx + (base.left - cx) * s,
            cy + (base.top - cy) * s,
            cx + (base.right - cx) * s,
            cy + (base.bottom - cy) * s,
        )
        if (rect.width() <= 0f || rect.height() <= 0f) return
        // 圆角以短边为基准，最大不超过半高 / 半宽。
        val corner = (bar.corner * minDim * s)
            .coerceIn(0f, minOf(rect.width(), rect.height()) / 2f)
        val glow = params.glow.coerceIn(0f, 1.6f)

        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        if (glow > 0.01f) {
            for (i in 0 until 2) {
                val factor = if (i == 0) 2.5f else 1.7f
                stroke.strokeWidth = thick * factor
                applyBarColor(stroke, params, flowPhase, alpha * (if (i == 0) 0.10f else 0.20f) * glow, rect)
                canvas.drawRoundRect(rect, corner, corner, stroke)
            }
        }
        stroke.strokeWidth = thick
        applyBarColor(stroke, params, flowPhase, alpha, rect)
        canvas.drawRoundRect(rect, corner, corner, stroke)
    }

    /**
     * 波纹扩散：以摄像头模组为圆心，多圈向外扩散并淡出。
     * 起点是模组外缘，终点到背屏最远角，圈数 / 速率可调。
     */
    private fun drawRipple(
        canvas: Canvas,
        width: Int,
        height: Int,
        minDim: Float,
        g: BackscreenGeometry.Geometry,
        params: LightParams,
        bar: BarParams,
        flowPhase: Float,
        seconds: Float,
        alpha: Float,
    ) {
        val thick = (bar.thickness * minDim).coerceAtLeast(2f)
        val glow = params.glow.coerceIn(0f, 1.6f)
        val cx = g.module.centerX() + bar.rippleX * width
        val cy = g.module.centerY() + bar.rippleY * height
        val start = BackscreenGeometry.ringRect(g, top = true).width() / 2f
        // 圆到能盖住最远的背屏角。
        val maxR = maxOf(
            hypot(cx, cy),
            hypot(width - cx, cy),
            hypot(cx, height - cy),
            hypot(width - cx, height - cy),
        )
        val count = bar.rippleCount.coerceIn(1, 8)
        // 动效 0 = 静止画面。
        val speed = bar.motion.coerceIn(0f, 3f)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val haze = silhouetteColor(params, flowPhase)
        for (i in 0 until count) {
            // 每圈错开 1/count 个周期，形成连续外扩的波。
            val phase = ((seconds * speed / 1.6f) + i.toFloat() / count) % 1f
            val eased = 1f - (1f - phase) * (1f - phase)
            val radius = start + (maxR - start) * eased
            val a = alpha * (1f - phase) * (1f - phase)
            if (a <= 0.02f) continue
            // 扩散越远越细。
            val w = (thick * (1f - 0.4f * phase)).coerceAtLeast(thick * 0.5f)
            if (glow > 0.01f) {
                glowPaint.strokeWidth = w * 2.5f
                glowPaint.color = withAlpha(haze, a * 0.12f * glow)
                canvas.drawCircle(cx, cy, radius, glowPaint)
                glowPaint.strokeWidth = w * 1.7f
                glowPaint.color = withAlpha(haze, a * 0.22f * glow)
                canvas.drawCircle(cx, cy, radius, glowPaint)
            }
            stroke.strokeWidth = w
            applyColor(stroke, params, flowPhase, a, cx, cy)
            canvas.drawCircle(cx, cy, radius, stroke)
        }
    }

    /**
     * 点阵跑马灯：在线条的位置上排一排圆点，一束追光沿点阵扫过。
     * 点数、线条长度 / 位置 / 旋转、追光速度都可调。
     */
    private fun drawMatrix(
        canvas: Canvas,
        width: Int,
        height: Int,
        minDim: Float,
        params: LightParams,
        bar: BarParams,
        flowPhase: Float,
        seconds: Float,
        alpha: Float,
    ) {
        val thick = (bar.thickness * minDim).coerceAtLeast(2f)
        val radius = thick / 2f
        val cx = bar.x * width
        val cy = bar.y * height
        val len = (bar.length * width).coerceAtLeast(thick)
        val n = bar.dotCount.coerceIn(3, 32)
        val gap = len / (n - 1)
        // 追光带一段拖尾：拖尾越亮，跑马灯越顺。
        val trail = (n * 0.45f).coerceAtLeast(2.5f)
        val cycle = n + trail
        val speed = bar.motion.coerceIn(0f, 3f)
        val head = (seconds * speed * cycle / 1.4f) % cycle
        val glow = params.glow.coerceIn(0f, 1.6f)
        val lineRect = RectF(cx - len / 2f, cy - thick / 2f, cx + len / 2f, cy + thick / 2f)
        val haze = silhouetteColor(params, flowPhase)

        canvas.save()
        canvas.rotate(bar.rotation.coerceIn(0f, 180f), cx, cy)

        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        // 渐变 shader 只建一次，循环里只改 alpha。
        applyBarColor(dot, params, flowPhase, 1f, lineRect)
        val shaderCapable = dot.shader != null

        for (i in 0 until n) {
            val k = (1f - abs(head - i) / trail).coerceIn(0f, 1f)
            val a = alpha * (0.16f + 0.84f * k)
            if (a <= 0.02f) continue
            val px = cx - len / 2f + i * gap
            val r = radius * (1f + 0.35f * k)
            if (glow > 0.01f && k > 0.02f) {
                glowPaint.color = withAlpha(haze, a * 0.16f * glow * k)
                canvas.drawCircle(px, cy, r * 2.2f, glowPaint)
            }
            if (shaderCapable) {
                dot.alpha = (a.coerceIn(0f, 1f) * 255f).toInt()
            } else {
                applyBarColor(dot, params, flowPhase, a, lineRect)
            }
            canvas.drawCircle(px, cy, r, dot)
        }

        canvas.restore()
    }

    /**
     * 深渊镜：把轮廓线外框向消失点逐层复制、缩小，层参数随时间推进，
     * 形成一面看不出底的镜面隧道。
     *
     * 层位置 u ∈ [0,1)：0 = 外框、1 = 消失点；缩放按 step^(u*layers) 走，
     * 所以在"深度"上是均匀分布的。新层从外沿淡入，避免整层突然弹出。
     */
    private fun drawTunnel(
        canvas: Canvas,
        width: Int,
        height: Int,
        minDim: Float,
        params: LightParams,
        bar: BarParams,
        flowPhase: Float,
        seconds: Float,
        alpha: Float,
    ) {
        val thick = (bar.thickness * minDim).coerceAtLeast(2f)
        val inset = thick / 2f + minDim * 0.01f
        // 整体缩放：外框、圈距、线宽一起按 s 放大缩小。
        val s = bar.scale.coerceIn(0.6f, 2f)
        val ccx = width / 2f
        val ccy = height / 2f
        val base = RectF(inset, inset, width - inset, height - inset)
        val outer = RectF(
            ccx + (base.left - ccx) * s,
            ccy + (base.top - ccy) * s,
            ccx + (base.right - ccx) * s,
            ccy + (base.bottom - ccy) * s,
        )
        if (outer.width() <= 0f || outer.height() <= 0f) return

        val corner = (bar.corner * minDim * s)
            .coerceIn(0f, minOf(outer.width(), outer.height()) / 2f)
        val vx = bar.depthX.coerceIn(0f, 1f) * width
        val vy = bar.depthY.coerceIn(0f, 1f) * height
        val layers = bar.depthLayers.coerceIn(6, 24)
        val step = bar.depthStep.coerceIn(0.70f, 0.95f)
        val glow = params.glow.coerceIn(0f, 1.6f)
        // 动效 0 = 静止的隧道。
        val speed = bar.motion.coerceIn(0f, 3f)
        // 一个周期约 1.8 秒完成"退一层"，多圈错开就是连续后退。
        val phase = (seconds * speed * 0.55f) % 1f
        val haze = silhouetteColor(params, flowPhase)

        // 注意：这里不能设 Paint.Join.ROUND —— 背屏的硬件画布上，带圆角连接的
        // 闭合路径会整块填成实心（轮廓线不设 join 就一直是正常的描边）。
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val glowPaint = Paint(stroke)

        // 放大到 1× 以上时按比例补层：外框出屏后隧道仍要能看见，
        // 内圈留在短边约 60% 的位置，缩放越大中间的洞越大。
        val baseHalf = minOf(width, height) / 2f - inset
        val innerTarget = minOf(width, height) * 0.30f
        val need = Math.ceil(
            Math.log((innerTarget / (baseHalf * s)).toDouble()) / Math.log(step.toDouble()),
        ).toInt() + 1
        val count = maxOf(layers, need).coerceIn(6, 64)
        // 外框超出屏幕时，从第一圈进入屏幕的位置开始计算"可见深度"。
        val uVis = if (s > 1f) {
            (Math.log((minOf(width, height) / 2f / (baseHalf * s)).toDouble()) /
                Math.log(step.toDouble()) / count).toFloat().coerceIn(0f, 0.85f)
        } else {
            0f
        }

        for (i in 0 until count) {
            val u = (i.toFloat() / count + phase) % 1f
            if (u < uVis) continue
            // outer 已按 s 缩放，层进只走 step 的幂，避免放大被叠两次。
            val sc = Math.pow(step.toDouble(), (u * count).toDouble()).toFloat()
            val v = ((u - uVis) / (1f - uVis)).coerceIn(0f, 1f)
            // 外沿 6% 的深度里淡入。
            val fadeIn = (u / 0.06f).coerceIn(0f, 1f)
            val a = alpha * (1f - v) * (1f - v) * fadeIn
            if (a <= 0.015f) continue

            val rect = RectF(
                vx + (outer.left - vx) * sc,
                vy + (outer.top - vy) * sc,
                vx + (outer.right - vx) * sc,
                vy + (outer.bottom - vy) * sc,
            )
            val c = corner * sc
            // 越往里越细，模拟透视。
            val w = (thick * (0.45f + 0.55f * sc)).coerceAtLeast(1.2f)

            if (glow > 0.01f) {
                // 辉光只在靠外的几层明显，否则十几次叠加会把整块屏幕糊成一片色雾。
                glowPaint.strokeWidth = w * 1.9f
                glowPaint.color = withAlpha(haze, a * 0.10f * glow * (1f - v))
                canvas.drawPath(roundRectPath(rect, c), glowPaint)
            }
            stroke.strokeWidth = w
            tunnelColor(stroke, params, flowPhase, a, u, vx, vy)
            canvas.drawPath(roundRectPath(rect, c), stroke)
        }
    }

    /**
     * 圆角矩形描边走 Path。
     *
     * ⚠️ 背屏的硬件画布上，闭合路径 + `Paint.Join.ROUND` 会被整块填成实心；
     * 这里除了不设 join，也统一走 Path，和轮廓灯的描边方式保持一致。
     */
    private fun roundRectPath(rect: RectF, radius: Float): android.graphics.Path =
        android.graphics.Path().apply { addRoundRect(rect, radius, radius, android.graphics.Path.Direction.CW) }

    /** 深渊镜逐层上色：彩虹模式按深度错色相，渐变模式绕消失点旋转。 */
    private fun tunnelColor(
        paint: Paint,
        params: LightParams,
        flowPhase: Float,
        alpha: Float,
        depth: Float,
        cx: Float,
        cy: Float,
    ) {
        when (params.colorMode) {
            ColorMode.SINGLE -> {
                paint.shader = null
                paint.color = withAlpha(params.singleColor, alpha)
            }

            ColorMode.RAINBOW -> {
                paint.shader = null
                paint.color = withAlpha(hsv(flowPhase * 60f + depth * 140f), alpha)
            }

            ColorMode.GRADIENT -> applyColor(paint, params, flowPhase, alpha, cx, cy)
        }
    }

    /** 辉光用的代表色：渐变模式取缓慢流动的色相，省掉每颗点都建 shader。 */
    private fun silhouetteColor(params: LightParams, flowPhase: Float): Int = when (params.colorMode) {
        ColorMode.SINGLE -> params.singleColor
        ColorMode.RAINBOW -> hsv(flowPhase * 90f)
        ColorMode.GRADIENT -> hsv(flowPhase * 120f)
    }

    private fun applyBarColor(
        paint: Paint,
        params: LightParams,
        flowPhase: Float,
        alpha: Float,
        rect: RectF,
    ) {
        when (params.colorMode) {
            ColorMode.SINGLE -> {
                paint.shader = null
                paint.color = withAlpha(params.singleColor, alpha)
            }

            ColorMode.RAINBOW -> {
                paint.shader = null
                paint.color = withAlpha(hsv(flowPhase * 90f), alpha)
            }

            ColorMode.GRADIENT -> {
                val shader = LinearGradient(
                    rect.left, rect.centerY(), rect.right, rect.centerY(),
                    rainbow, null, Shader.TileMode.MIRROR,
                )
                val span = rect.width()
                val shift = (flowPhase * span * 0.6f) % (span * 2f).coerceAtLeast(1f)
                shader.setLocalMatrix(Matrix().apply { postTranslate(shift, 0f) })
                paint.shader = shader
                paint.color = Color.WHITE
                paint.alpha = (alpha.coerceIn(0f, 1f) * 255f).toInt()
            }
        }
    }

    /** 按颜色模式给描边画笔上色；渐变以 (cx, cy) 为圆心旋转。 */
    private fun applyColor(
        paint: Paint,
        params: LightParams,
        flowPhase: Float,
        alpha: Float,
        cx: Float,
        cy: Float,
    ) {
        when (params.colorMode) {
            ColorMode.SINGLE -> {
                paint.shader = null
                paint.color = withAlpha(params.singleColor, alpha)
            }

            ColorMode.RAINBOW -> {
                paint.shader = null
                paint.color = withAlpha(hsv(flowPhase * 90f), alpha)
            }

            ColorMode.GRADIENT -> {
                val sweep = SweepGradient(cx, cy, rainbow, null)
                sweep.setLocalMatrix(Matrix().apply { postRotate((flowPhase * 72f) % 360f, cx, cy) })
                paint.shader = sweep
                paint.color = Color.WHITE
                paint.alpha = (alpha.coerceIn(0f, 1f) * 255f).toInt()
            }
        }
    }

    /** hue 单位为度。 */
    private fun hsv(hue: Float): Int =
        Color.HSVToColor(floatArrayOf(((hue % 360f) + 360f) % 360f, 0.92f, 1f))

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * Color.alpha(color)).toInt()
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }
}
