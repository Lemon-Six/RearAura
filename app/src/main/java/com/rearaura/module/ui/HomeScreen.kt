package com.rearaura.module.ui

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.rearaura.module.XposedState
import com.rearaura.module.core.DeviceInfo
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val Green = Color(0xFF34C759)
private val Amber = Color(0xFFFF9F0A)

@Composable
fun HomeScreen(modifier: Modifier = Modifier, bottomInset: Dp = 0.dp) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2_000)
            tick++
        }
    }

    val dm = remember { context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager }
    val rear = remember(tick) {
        dm?.let { d ->
            runCatching {
                d.displays.filter { it.displayId != Display.DEFAULT_DISPLAY }
                    .maxByOrNull { it.mode.physicalWidth }
            }.getOrNull()
        }
    }
    val rearOn = rear?.state == Display.STATE_ON
    val listenerOk = remember(tick) {
        runCatching {
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        }.getOrDefault(false)
    }
    val service = XposedState.service
    val scoped = XposedState.scope.containsAll(XposedState.REQUIRED_SCOPES)
    val lsposedReady = service != null && scoped

    var serviceWaitDone by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1_200)
        serviceWaitDone = true
    }
    val checking = service == null && !serviceWaitDone

    val summary = when {
        checking -> "正在连接 LSPosed 服务…"
        service == null -> "LSPosed 服务未连接。请在管理器中启用模块，并勾选「副屏中心」与「系统界面」作用域。"
        !scoped -> "框架已连接，但作用域还缺「副屏中心」或「系统界面」。"
        !listenerOk -> "渲染通道已就绪，还差通知使用权。授权后来消息就会点亮。"
        rear == null -> "LSPosed 与通知使用权均已就绪，未检测到背屏。"
        else -> "LSPosed、通知使用权与背屏均已就绪"
    }
    val actionLabel = when {
        checking -> null
        service != null && !scoped -> "申请作用域"
        !listenerOk -> "去授权"
        else -> null
    }
    val onAction: (() -> Unit)? = when {
        checking -> null
        service != null && !scoped -> {
            {
                XposedState.requestScope(XposedState.REQUIRED_SCOPES) { message ->
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                }
            }
        }
        !listenerOk -> {
            {
                context.startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
        else -> null
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp)
            .padding(bottom = 24.dp + bottomInset),
    ) {
        ScreenHeader(
            title = "背屏灵光",
            actions = {
                Text(
                    "v${BuildConfigHolder.VERSION}",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            },
        )
        HomeStatusCard(
            active = lsposedReady,
            checking = checking,
            lsposedReady = lsposedReady,
            listenerReady = listenerOk,
            rearReady = rear != null,
            summary = summary,
            actionLabel = actionLabel,
            onAction = onAction,
            modifier = Modifier.padding(bottom = CardGap),
        )

        SectionHeader("通道")
        CardBlock {
            ChannelRow(
                title = "LSPosed 框架",
                summary = if (scoped) "副屏中心 + 系统界面 · 作用域已勾选" else "缺少「副屏中心」或「系统界面」作用域",
                status = if (lsposedReady) "已连接" else if (service != null) "缺少作用域" else "未连接",
                statusColor = if (lsposedReady) Green else Amber,
                actionLabel = if (service != null && !scoped) "申请" else null,
                onAction = {
                    XposedState.requestScope(XposedState.REQUIRED_SCOPES) { message ->
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    }
                },
            )
            ChannelRow(
                title = "重启作用域",
                summary = "授予 Root，重启副屏中心与系统界面",
                status = "",
                statusColor = Amber,
                actionLabel = "重启",
                onAction = {
                    Toast.makeText(context, "正在重启…", Toast.LENGTH_SHORT).show()
                    XposedState.restartScope { message ->
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    }
                },
            )
            ChannelRow(
                title = "通知使用权",
                summary = "监听任意应用来消息",
                status = if (listenerOk) "已授权" else "未授权",
                statusColor = if (listenerOk) Green else Amber,
                actionLabel = if (!listenerOk) "去授权" else null,
                onAction = {
                    context.startActivity(
                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                },
            )
            ChannelRow(
                title = "背屏",
                summary = rear?.let { "display ${it.displayId} · ${it.mode.physicalWidth} × ${it.mode.physicalHeight}" }
                    ?: "未检测到副屏",
                status = when {
                    rear == null -> "未找到"
                    rearOn -> "点亮中"
                    else -> "已熄屏"
                },
                statusColor = if (rearOn) Green else Amber,
            )
        }

        SectionHeader("设备")
        CardBlock {
            InfoRow("机型", DeviceInfo.displayName())
            InfoRow("系统", "Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}")
            InfoRow(
                "背屏",
                rear?.let { "${it.mode.physicalWidth} × ${it.mode.physicalHeight}" } ?: "—",
            )
            InfoRow("模块版本", BuildConfigHolder.VERSION)
        }

        Spacer(Modifier.height(14.dp))
        Text(
            "通知使用权只用于触发，不上传任何数据。",
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
    }
}

/** 一条通道状态行：标题 + 说明在左，右侧是状态色文字或可点的操作。 */
@Composable
private fun ChannelRow(
    title: String,
    summary: String,
    status: String,
    statusColor: Color,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    BasicComponent(
        title = title,
        summary = summary,
        endActions = {
            if (actionLabel != null && onAction != null) {
                Text(
                    actionLabel,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier
                        .clickable(onClick = onAction)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            } else {
                Text(status, fontSize = 13.sp, color = statusColor)
            }
        },
    )
}
