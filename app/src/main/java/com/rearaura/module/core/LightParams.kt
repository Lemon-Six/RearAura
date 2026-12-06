package com.rearaura.module.core

/** 灯形。 */
enum class LightShape(val label: String) {
    DUAL_RING("双环"),
    CONTOUR("轮廓"),
    RING("单环"),
    LINE("线条"),
    EDGE("轮廓线"),
    RIPPLE("波纹扩散"),
    MATRIX("点阵跑马灯"),
    DEPTH("深渊镜"),
}

/** 颜色模式。 */
enum class ColorMode(val label: String) {
    SINGLE("单色"),
    RAINBOW("彩虹循环"),
    GRADIENT("流光渐变"),
}

/** 点亮节奏。 */
enum class BreathStyle(val label: String) {
    BREATHE("呼吸"),
    BLINK("闪烁"),
    STEADY("常亮"),
}

/**
 * 线条 / 轮廓线 / 波纹扩散 / 点阵跑马灯的几何参数。
 *
 * [LightShape.LINE] 以横线为基准，按 [rotation] 绕中心旋转；
 * [LightShape.EDGE] 用 [thickness] 与 [corner]（沿背屏边缘描一圈）；
 * [LightShape.RIPPLE] 以摄像头模组为圆心向外扩散 [rippleCount] 圈；
 * [LightShape.MATRIX] 在 [LINE] 的位置上排 [dotCount] 个点做跑马灯；
 * [LightShape.DEPTH] 把轮廓线外框向消失点复制 [depthLayers] 层做深渊镜。
 */
data class BarParams(
    /** 线条 / 点阵点的粗细（相对背屏短边）。 */
    val thickness: Float = 0.013f,
    /** 线条长度（相对背屏宽度）。 */
    val length: Float = 0.35f,
    /** 中心点位置（相对背屏宽高）。 */
    val x: Float = 0.5f,
    val y: Float = 0.05f,
    /** 旋转角度（度）：0 = 横线，90 = 竖线。 */
    val rotation: Float = 0f,
    /** 轮廓线圆角（相对背屏短边），0 = 直角。 */
    val corner: Float = 0.14f,
    /** 轮廓线 / 深渊镜外框缩放：1 = 贴边，0.6 = 缩到 60%，深渊镜最大 2×。 */
    val scale: Float = 1f,
    /** 波纹扩散同时存在的圈数。 */
    val rippleCount: Int = 3,
    /** 波纹扩散圆心偏移（相对背屏宽高），0 = 摄像头模组中心。 */
    val rippleX: Float = 0f,
    val rippleY: Float = 0f,
    /** 点阵跑马灯的点数。 */
    val dotCount: Int = 9,
    /** 动效速度倍率：波纹扩散速率 / 跑马灯追光速度 / 深渊镜后退速度；0 = 静止画面。 */
    val motion: Float = 1f,
    /** 深渊镜：向内复制的层数。 */
    val depthLayers: Int = 14,
    /** 深渊镜：相邻层的缩放比，越小隧道越陡。 */
    val depthStep: Float = 0.95f,
    /** 深渊镜：消失点位置（相对背屏宽高）。 */
    val depthX: Float = 0.5f,
    val depthY: Float = 0.5f,
) {
    companion object {
        /** 各灯形的默认粗细（相对短边）：点阵的点比线条粗一档，深渊镜再粗一点才看得出层次。 */
        fun defaultThickness(shape: LightShape): Float = when (shape) {
            LightShape.MATRIX -> 0.02f
            LightShape.DEPTH -> 0.015f
            else -> 0.013f
        }

        /** 圆角默认值（相对短边）：深渊镜默认 10%，轮廓线保持 14%。 */
        fun defaultCorner(shape: LightShape): Float = when (shape) {
            LightShape.DEPTH -> 0.10f
            else -> 0.14f
        }

        /** 动效默认速度：深渊镜默认 0（静止隧道），波纹 / 点阵仍是 1×。 */
        fun defaultMotion(shape: LightShape): Float = when (shape) {
            LightShape.DEPTH -> 0f
            else -> 1f
        }

        /** 缩放默认值：深渊镜默认 1.03×（略大于贴边），轮廓线贴边 1×。 */
        fun defaultScale(shape: LightShape): Float = when (shape) {
            LightShape.DEPTH -> 1.03f
            else -> 1f
        }
    }
}

/**
 * 灯效参数快照。
 *
 * 所有几何量都是比例值：x/y 相对背屏宽高，粗细相对背屏短边。
 * App 内预览与真机背屏共用这份参数和同一套渲染器，所见即所得。
 */
data class LightParams(
    val shape: LightShape = LightShape.CONTOUR,
    val colorMode: ColorMode = ColorMode.RAINBOW,
    val singleColor: Int = 0xFF38D9FF.toInt(),
    /** 点亮节奏：默认常亮（2026-12-01 由呼吸改为常亮）。 */
    val breathStyle: BreathStyle = BreathStyle.STEADY,
    /** 呼吸 / 闪烁节奏倍速。 */
    val speed: Float = 1f,
    /** 颜色流动倍速。 */
    val flowSpeed: Float = 1f,
    /** 环 / 轮廓整体缩放，1 = 正好套住摄像头模组。 */
    val ringScale: Float = 1f,
    /** 线条粗细（相对短边）。 */
    val ringThickness: Float = 0.015f,
    /** 环 / 轮廓整体平移（相对背屏宽高）。 */
    val ringOffsetX: Float = 0f,
    val ringOffsetY: Float = 0f,
    /** 辉光强度，0 = 干净细线。 */
    val glow: Float = 1f,
    // ---- 线条 / 轮廓线 ----
    val bar: BarParams = BarParams(),
)
