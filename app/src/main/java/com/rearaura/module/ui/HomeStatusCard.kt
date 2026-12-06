package com.rearaura.module.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 首页激活横幅：渐变状态卡。
 *
 * 正常时用主色做底、白色内容，左上角高光 + 右侧同心圆做层次；
 * 未激活时换成错误色，检测中则是中性灰。玻璃质感的圆形标记里放对勾 / 叉 / 转圈。
 * 三项通道全部就绪时才显示「全部就绪」胶囊，避免状态文案自相矛盾。
 */
@Composable
fun HomeStatusCard(
    active: Boolean,
    checking: Boolean,
    lsposedReady: Boolean,
    listenerReady: Boolean,
    rearReady: Boolean,
    summary: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val allReady = active && listenerReady && rearReady
    val targetContent = if (checking) scheme.onSurfaceContainer else Color.White
    val content by animateColorAsState(targetContent, tween(260), label = "statusContent")
    val titleText = when {
        checking -> "检测中"
        active -> "已激活"
        else -> "未激活"
    }
    val background = when {
        checking -> Brush.linearGradient(
            listOf(scheme.surfaceVariant.copy(alpha = 0.55f), scheme.surfaceContainer),
        )
        active -> Brush.linearGradient(
            listOf(lerp(scheme.primary, Color.White, 0.24f), lerp(scheme.primary, Color.Black, 0.08f)),
        )
        else -> Brush.linearGradient(
            listOf(lerp(scheme.error, Color.White, 0.18f), scheme.error),
        )
    }
    val shape = RoundedCornerShape(26.dp)

    Card(
        modifier = modifier.fillMaxWidth(),
        insideMargin = PaddingValues(0.dp),
        cornerRadius = 26.dp,
        colors = CardDefaults.defaultColors(color = Color.Transparent, contentColor = content),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(background),
        ) {
            // 背景装饰：左上高光 + 右侧两道同心底纹，给纯色卡片一点纵深。
            Canvas(Modifier.matchParentSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.20f), Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.12f),
                        radius = size.width * 0.55f,
                    ),
                    radius = size.width * 0.55f,
                    center = Offset(size.width * 0.88f, size.height * 0.12f),
                )
                val ringColor = content.copy(alpha = 0.10f)
                val ringCenter = Offset(size.width * 0.94f, size.height * 0.5f)
                drawCircle(
                    color = ringColor,
                    radius = size.height * 0.55f,
                    center = ringCenter,
                    style = Stroke(width = 1.dp.toPx()),
                )
                drawCircle(
                    color = ringColor,
                    radius = size.height * 0.92f,
                    center = ringCenter,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 108.dp)
                    .padding(start = 18.dp, top = 16.dp, end = 14.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActivationGlyph(
                    active = active,
                    checking = checking,
                    color = content,
                    modifier = Modifier.size(60.dp),
                )
                Spacer(Modifier.width(15.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            titleText,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = content,
                        )
                        if (allReady) {
                            Spacer(Modifier.width(8.dp))
                            ReadyPill(content)
                        }
                    }
                    if (summary.isNotEmpty()) {
                        Spacer(Modifier.size(5.dp))
                        Text(
                            summary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = content.copy(alpha = 0.82f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (actionLabel != null && onAction != null) {
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        text = actionLabel,
                        onClick = onAction,
                        colors = ButtonDefaults.textButtonColors(
                            color = Color.White,
                            textColor = if (active) scheme.primary else scheme.error,
                        ),
                        cornerRadius = 16.dp,
                        minWidth = 0.dp,
                        minHeight = 32.dp,
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

/** 标题旁的「全部就绪」小胶囊：半透明白底 + 状态点。 */
@Composable
private fun ReadyPill(color: Color) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.18f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(Color(0xFF8CF5C0)),
        )
        Spacer(Modifier.width(4.dp))
        Text("全部就绪", fontSize = 10.sp, color = color.copy(alpha = 0.95f))
    }
}

/**
 * 玻璃圆标：半透明底 + 细描边，中间是白色对勾 / 叉。
 * 检测中改成一个转圈的弧，等待时也有反馈。
 */
@Composable
private fun ActivationGlyph(
    active: Boolean,
    checking: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "glyphSpin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
        label = "glyphAngle",
    )

    Canvas(modifier) {
        val radius = size.minDimension / 2f
        drawCircle(color = color.copy(alpha = 0.16f), radius = radius)
        drawCircle(
            color = color.copy(alpha = 0.32f),
            radius = radius - 1.5.dp.toPx(),
            style = Stroke(width = 1.2.dp.toPx()),
        )
        val stroke = 5.dp.toPx()
        if (checking) {
            drawCircle(
                color = color.copy(alpha = 0.18f),
                radius = radius - stroke,
                style = Stroke(width = stroke),
            )
            rotate(angle) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 78f,
                    useCenter = false,
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        } else {
            val w = size.width
            val h = size.height
            val mark = Path()
            if (active) {
                mark.moveTo(w * 0.33f, h * 0.51f)
                mark.lineTo(w * 0.45f, h * 0.63f)
                mark.lineTo(w * 0.68f, h * 0.37f)
            } else {
                mark.moveTo(w * 0.39f, h * 0.39f)
                mark.lineTo(w * 0.61f, h * 0.61f)
                mark.moveTo(w * 0.61f, h * 0.39f)
                mark.lineTo(w * 0.39f, h * 0.61f)
            }
            drawPath(
                path = mark,
                color = color,
                style = Stroke(
                    width = 6.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
    }
}
