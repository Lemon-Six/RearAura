package com.rearaura.module.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import com.rearaura.module.R
import com.rearaura.module.core.BackscreenGeometry
import com.rearaura.module.core.LightParams
import com.rearaura.module.core.LightRenderer
import kotlin.math.roundToInt

/**
 * 背屏实时预览：黑色面板 + 官方镜头开孔 + 与真机共用的渲染引擎。
 * 预览画布固定 976:596，和 popsicle 背屏一致。
 */
@Composable
fun LightPreview(
    params: LightParams,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lens: ImageBitmap? = remember(context) {
        runCatching {
            android.graphics.BitmapFactory
                .decodeResource(context.resources, R.drawable.lens_main)
                ?.asImageBitmap()
        }.getOrNull()
    }

    var timeMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { now -> timeMs = (now - start) / 1_000_000L }
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(976f / 596f)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF05060A)),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width.toInt()
            val h = size.height.toInt()
            if (w <= 0 || h <= 0) return@Canvas
            val g = BackscreenGeometry.current(w, h)

            drawRoundRect(
                color = Color(0xFF05060A),
                cornerRadius = CornerRadius(g.panelRadius),
            )
            // 模组玻璃区域，略亮于面板
            drawRoundRect(
                color = Color(0xFF0C0F16),
                topLeft = Offset(g.module.left, g.module.top),
                size = Size(g.module.width(), g.module.height()),
                cornerRadius = CornerRadius(g.module.width() / 2f),
            )
            lens?.let { bmp ->
                for (rect in listOf(g.lensTop, g.lensBottom)) {
                    drawImage(
                        image = bmp,
                        dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
                        dstSize = IntSize(rect.width().roundToInt(), rect.height().roundToInt()),
                        filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium,
                    )
                }
            }
            drawIntoCanvas { canvas ->
                LightRenderer.draw(canvas.nativeCanvas, w, h, params, timeMs)
            }
        }
    }
}
