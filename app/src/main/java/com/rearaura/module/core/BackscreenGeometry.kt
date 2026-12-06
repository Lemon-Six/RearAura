package com.rearaura.module.core

import android.content.Context
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.view.Display

/**
 * 背屏几何。
 *
 * popsicle（小米 17 Pro / 17 Pro Max）按真机 976×596 校准：
 * 摄像头模组 rect = (7.5, 8, 288.5, 588)，上下各一颗镜头。
 *
 * 其它机型优先从背屏 DisplayCutout 的摄像头岛宽度推导；探测失败时回退到
 * popsicle 比例，保证预览和真机不会跑偏。
 */
object BackscreenGeometry {

    const val REF_W = 976f
    const val REF_H = 596f

    private const val MARGIN_X = 7.5f / REF_W
    private const val MARGIN_Y = 8f / REF_H
    private const val LENS_INSET_X = 4.5f / REF_W
    private const val LENS_INSET_Y = 4f / REF_H

    data class Geometry(
        val module: RectF,
        val lensTop: RectF,
        val lensBottom: RectF,
        val ringTop: RectF,
        val ringBottom: RectF,
        val panelRadius: Float,
    )

    /** 比例值 → 目标画布像素。 */
    private data class Fractions(
        val module: RectF,
        val lensTop: RectF,
        val lensBottom: RectF,
        val ringTop: RectF,
        val ringBottom: RectF,
        val panelRadius: Float,
    ) {
        fun at(w: Int, h: Int): Geometry {
            fun map(r: RectF) = RectF(r.left * w, r.top * h, r.right * w, r.bottom * h)
            return Geometry(
                map(module), map(lensTop), map(lensBottom),
                map(ringTop), map(ringBottom), panelRadius * h,
            )
        }
    }

    @Volatile
    private var cached: Fractions? = null

    @Volatile
    private var cachedW = 0

    @Volatile
    private var cachedH = 0

    @Volatile
    private var context: Context? = null

    /** App / Hook 拿到上下文时注入，之后懒探测背屏。 */
    fun init(ctx: Context?) {
        context = ctx?.applicationContext
        cached = null
    }

    fun current(w: Int = REF_W.toInt(), h: Int = REF_H.toInt()): Geometry {
        val c = cached
        if (c != null && cachedW == w && cachedH == h) return c.at(w, h)
        val f = detect(context) ?: popsicle()
        cached = f
        cachedW = w
        cachedH = h
        return f.at(w, h)
    }

    private fun popsicle(): Fractions = derive(REF_W, REF_H, 288.5f / REF_W)

    /** 用背屏 cutout 的摄像头岛右缘推导模组与双环。 */
    private fun detect(ctx: Context?): Fractions? {
        if (ctx == null) return null
        return runCatching {
            val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return null
            val rear = dm.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY } ?: return null
            val mode = rear.mode ?: return null
            val w = mode.physicalWidth.toFloat()
            val h = mode.physicalHeight.toFloat()
            if (w <= 0f || h <= 0f) return null
            val cutout = rear.cutout ?: return null
            val islandRight = cutout.safeInsetLeft / w
            if (islandRight < 0.1f || islandRight > 0.5f) return null
            derive(w, h, islandRight)
        }.getOrNull()
    }

    private fun derive(displayW: Float, displayH: Float, islandRight: Float): Fractions {
        val module = RectF(MARGIN_X, MARGIN_Y, islandRight - MARGIN_X, 1f - MARGIN_Y)
        val radiusH = (module.width() / 2f) * (displayW / displayH)
        val ringTop = RectF(module.left, module.top, module.right, module.top + 2f * radiusH)
        val ringBottom = RectF(module.left, 1f - MARGIN_Y - 2f * radiusH, module.right, 1f - MARGIN_Y)

        // 镜头是正方形：先算宽度（相对宽），再换算成相对高。
        val lensSize = (module.width() - 2f * LENS_INSET_X) * (displayW / displayH)
        val lensTop = RectF(
            module.left + LENS_INSET_X, module.top + LENS_INSET_Y,
            module.right - LENS_INSET_X, module.top + LENS_INSET_Y + lensSize,
        )
        val lensBottom = RectF(
            module.left + LENS_INSET_X, module.bottom - LENS_INSET_Y - lensSize,
            module.right - LENS_INSET_X, module.bottom - LENS_INSET_Y,
        )
        return Fractions(module, lensTop, lensBottom, ringTop, ringBottom, 101f / REF_H)
    }

    fun moduleCenter(g: Geometry): OffsetF = OffsetF(g.module.centerX(), g.module.centerY())

    /** 连体轮廓：竖向胶囊，绕整个摄像头模组一圈。 */
    fun contourPath(g: Geometry, offsetX: Float = 0f, offsetY: Float = 0f, scale: Float = 1f): Path {
        val module = RectF(g.module)
        module.offset(offsetX, offsetY)
        val radius = module.width() / 2f
        val cx = module.centerX()
        val topCy = module.top + radius
        val botCy = module.bottom - radius
        val path = Path().apply {
            moveTo(cx, module.bottom)
            arcTo(RectF(module.left, botCy - radius, module.right, botCy + radius), 90f, -90f)
            lineTo(module.right, topCy)
            arcTo(RectF(module.left, module.top, module.right, module.top + 2 * radius), 0f, -180f)
            lineTo(module.left, botCy)
            arcTo(RectF(module.left, botCy - radius, module.right, botCy + radius), 180f, -90f)
            close()
        }
        return scaleAboutCenter(path, OffsetF(module.centerX(), module.centerY()), scale)
    }

    fun ringRect(g: Geometry, top: Boolean, offsetX: Float = 0f, offsetY: Float = 0f, scale: Float = 1f): RectF {
        val src = if (top) g.ringTop else g.ringBottom
        val rect = RectF(src)
        rect.offset(offsetX, offsetY)
        val center = OffsetF(rect.centerX(), rect.centerY())
        return RectF(
            center.x + (rect.left - center.x) * scale,
            center.y + (rect.top - center.y) * scale,
            center.x + (rect.right - center.x) * scale,
            center.y + (rect.bottom - center.y) * scale,
        )
    }

    /** 以模组中心为不动点缩放（环与轮廓共用，保证切换灯形不跳位）。 */
    fun scaleAboutModule(g: Geometry, offsetX: Float, offsetY: Float, scale: Float): Matrix =
        Matrix().apply {
            setScale(scale, scale, g.module.centerX() + offsetX, g.module.centerY() + offsetY)
        }

    private fun scaleAboutCenter(path: Path, center: OffsetF, factor: Float): Path {
        if (factor == 1f) return path
        path.transform(Matrix().apply { setScale(factor, factor, center.x, center.y) })
        return path
    }

    /** 与 Compose Offset 无关的轻量二维点。 */
    data class OffsetF(val x: Float, val y: Float)
}
