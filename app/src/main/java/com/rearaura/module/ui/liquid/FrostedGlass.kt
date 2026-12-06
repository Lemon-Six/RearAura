// GPU frosted glass: sample the recorded backdrop layer, blur it with the shared
// RenderEffect/RuntimeShader pipeline, then draw the tint on top.
package com.rearaura.module.ui.liquid

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop

/**
 * 毛玻璃背景：直接让 Miuix 的 backdrop 管线在 RenderThread 上模糊 [backdrop] 采样层，
 * 再叠一层半透明 tint。
 *
 * 之前用 CPU `toImageBitmap()` + StackBlur 每 160ms 抓一次全屏像素，会周期性阻塞主线程，
 * 也让背屏 App 在静止时持续掉帧；改成 GPU backdrop 后，只有内容真正变化时才会重绘。
 *
 * @param blurRadius 模糊半径（dp）。
 * @param tint 玻璃 tint（半透明）；同时作为 RenderEffect 不可用时的兜底背景。
 */
@Composable
fun Modifier.frostedGlass(
    backdrop: LayerBackdrop,
    blurRadius: Int,
    tint: Color,
    shape: Shape,
): Modifier {
    val blurPx = with(LocalDensity.current) { blurRadius.dp.toPx() }
    // 兜底底色：GPU 玻璃可用时会被不透明的采样层完全盖住；不可用时至少保留 tint。
    return this
        .background(tint, shape)
        .drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = { blur(blurPx, blurPx) },
            onDrawSurface = { drawRect(tint) },
        )
}
