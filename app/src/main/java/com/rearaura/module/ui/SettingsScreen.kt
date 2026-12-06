package com.rearaura.module.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.rearaura.module.XposedState
import com.rearaura.module.core.AppSettings
import com.rearaura.module.core.Backup
import com.rearaura.module.core.BottomBarStyle
import com.rearaura.module.core.LightConfig
import com.rearaura.module.core.Logx
import com.rearaura.module.core.ThemeMode
import com.rearaura.module.core.TriggerProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

private val Green = Color(0xFF34C759)
private val Amber = Color(0xFFFF9F0A)

/** 项目主页；设置页「关于」里的入口和上传用的仓库地址保持一致。 */
private const val GITHUB_URL = "https://github.com/Lemon-Six/RearAura"

@Composable
fun SettingsScreen(modifier: Modifier = Modifier, bottomInset: Dp = 0.dp) {
    val context = LocalContext.current
    val config = remember { LightConfig.get(context) }
    var showPicker by remember { mutableStateOf(false) }

    if (showPicker) {
        AppPickerScreen(
            modifier = modifier,
            bottomInset = bottomInset,
            onBack = { showPicker = false },
        )
        return
    }

    val scope = rememberCoroutineScope()
    var pendingRestore by remember { mutableStateOf<Backup.Payload?>(null) }

    // 导出：系统「另存为」面板，默认文件名带时间戳，避免覆盖旧备份。
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = Backup.encode(context)
                        context.contentResolver.openOutputStream(uri)?.use {
                            it.write(text.toByteArray(Charsets.UTF_8))
                        } != null
                    }.getOrDefault(false)
                }
                Toast.makeText(
                    context,
                    if (ok) "备份已保存" else "写入失败，换个位置再试",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    // 恢复：先读取解析，弹窗确认后再覆盖，避免误点直接清掉当前配置。
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = context.contentResolver.openInputStream(uri)
                            ?.bufferedReader()?.use { it.readText() }
                            ?: error("无法读取文件")
                        Backup.decode(text)
                    }
                }
                result.onSuccess { pendingRestore = it }
                result.onFailure {
                    Toast.makeText(
                        context,
                        "备份无效：${it.message ?: "解析失败"}",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    val listenerOk = remember {
        runCatching {
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        }.getOrDefault(false)
    }
    val overlayOk = remember { runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false) }
    val service = XposedState.service
    val scoped = XposedState.scope.containsAll(XposedState.REQUIRED_SCOPES)

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp)
            .padding(bottom = 32.dp + bottomInset),
    ) {
        ScreenHeader(
            title = "设置",
            subtitle = "外观 · 环境 · 诊断",
        )
        // 主题模式独立分段条，不进卡片（与 MiBackscreen 主题页一致）。
        Segmented(
            options = ThemeMode.entries.map { it.label },
            selectedIndex = AppSettings.themeMode.ordinal,
            onSelect = { AppSettings.updateThemeMode(ThemeMode.entries[it]) },
            modifier = Modifier.padding(bottom = CardGap),
        )

        SectionHeader("颜色")
        CardBlock {
            SwitchPreference(
                checked = AppSettings.monetEnabled,
                onCheckedChange = { AppSettings.updateMonet(it) },
                title = "动态取色",
                summary = "使用系统壁纸或指定强调色生成配色",
            )
            AnimatedVisibility(visible = AppSettings.monetEnabled) {
                WindowDropdownPreference(
                    items = AppSettings.keyColorOptions.map { keyColorLabel(it) },
                    selectedIndex = AppSettings.keyColorOptions.indexOf(AppSettings.keyColor),
                    title = "强调色",
                    startAction = { KeyColorSwatch(AppSettings.keyColor) },
                    onSelectedIndexChange = { AppSettings.updateKeyColor(AppSettings.keyColorOptions[it]) },
                )
            }
        }

        SectionHeader("底栏")
        CardBlock {
            WindowDropdownPreference(
                items = BottomBarStyle.entries.map { it.label },
                selectedIndex = AppSettings.bottomBarStyle.ordinal,
                title = "底部导航",
                summary = "悬浮底栏为紧凑胶囊样式",
                onSelectedIndexChange = { AppSettings.updateBottomBarStyle(BottomBarStyle.entries[it]) },
            )
        }

        SectionHeader("运行环境")
        CardBlock {
            PrefStatusRow(
                title = "LSPosed 框架",
                summary = "背屏渲染主通道",
                status = when {
                    service == null -> "未连接"
                    !scoped -> "缺少作用域"
                    else -> "已激活"
                },
                statusColor = if (service != null && scoped) Green else Amber,
                actionLabel = if (service != null && !scoped) "申请" else null,
                onAction = {
                    XposedState.requestScope(XposedState.REQUIRED_SCOPES) { message ->
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    }
                },
            )
            PrefStatusRow(
                title = "通知使用权",
                summary = "监听来消息事件",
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
            PrefStatusRow(
                title = "悬浮窗",
                summary = "背屏兜底窗口",
                status = if (overlayOk) "已授权" else "未授权",
                statusColor = if (overlayOk) Green else Amber,
                actionLabel = if (!overlayOk) "去授权" else null,
                onAction = {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}"),
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                },
            )
            // Shizuku 后端尚未实现，先不展示入口。
        }

        SectionHeader("触发")
        CardBlock {
            SwitchPreference(
                checked = config.enabled,
                onCheckedChange = { config.updateEnabled(it) },
                title = "来消息点亮",
                summary = "关闭后不响应任何通知",
            )
            ArrowPreference(
                title = "应用白名单",
                summary = if (config.whitelist.isEmpty()) {
                    "未选择：所有应用都会触发，点此勾选"
                } else {
                    "已选 ${config.whitelist.size} 个应用，点此调整"
                },
                onClick = { showPicker = true },
            )
        }

        SectionHeader("诊断")
        CardBlock {
            SwitchPreference(
                checked = AppSettings.debugLog,
                onCheckedChange = {
                    AppSettings.updateDebugLog(it)
                    // 立即同步给背屏进程，Hook 侧不必等到下次触发才切换明细级别。
                    TriggerProtocol.syncConfig(context)
                },
                title = "调试日志",
                summary = "记录 Hook 安装、触发全过程与逐条通知明细",
            )
            ArrowPreference(
                title = "复制诊断信息",
                summary = "机型、权限与日志一并复制到剪贴板",
                onClick = { exportDiagnostics(context) },
            )
            ArrowPreference(
                title = "清空日志",
                onClick = {
                    Logx.clear()
                    Toast.makeText(context, "日志已清空", Toast.LENGTH_SHORT).show()
                },
            )
        }

        SectionHeader("数据")
        CardBlock {
            ArrowPreference(
                title = "导出备份",
                summary = "灯效、白名单与界面设置保存为 JSON 文件",
                onClick = { exportLauncher.launch(Backup.fileName()) },
            )
            ArrowPreference(
                title = "从备份恢复",
                summary = "选择备份文件，覆盖当前设置",
                onClick = { importLauncher.launch(arrayOf("*/*")) },
            )
            ArrowPreference(
                title = "恢复默认灯效",
                summary = "所有灯效参数回到出厂值",
                onClick = {
                    config.resetToDefaults()
                    Toast.makeText(context, "已恢复默认灯效", Toast.LENGTH_SHORT).show()
                },
            )
            ArrowPreference(
                title = "停止当前灯效",
                summary = "立即熄灭背屏灯",
                onClick = {
                    TriggerProtocol.sendStop(context)
                    Toast.makeText(context, "已发送停止信号", Toast.LENGTH_SHORT).show()
                },
            )
        }

        SectionHeader("关于")
        CardBlock {
            SettingsInfoRow("应用", "背屏灵光")
            SettingsInfoRow("版本", BuildConfigHolder.VERSION)
            ArrowPreference(
                title = "GitHub",
                summary = GITHUB_URL.removePrefix("https://"),
                onClick = {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_URL))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                },
            )
        }
    }

    val restore = pendingRestore
    WindowDialog(
        show = restore != null,
        title = "恢复备份",
        summary = restore?.let { "将覆盖当前设置：${Backup.describe(it)}" } ?: "",
        onDismissRequest = { pendingRestore = null },
    ) {
        Column {
            if (restore != null) {
                Text(
                    "恢复后灯效、白名单与界面偏好都会换成备份里的值。",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = "取消",
                        onClick = { pendingRestore = null },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "恢复",
                        onClick = {
                            val payload = pendingRestore
                            pendingRestore = null
                            if (payload != null) {
                                val msg = runCatching { Backup.restore(context, payload) }
                                    .getOrElse { "恢复失败：${it.message ?: "未知错误"}" }
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }
}

private fun keyColorLabel(color: Int): String = when (color) {
    0 -> "跟随壁纸"
    0xFF3482FF.toInt() -> "蓝"
    0xFF22D3EE.toInt() -> "青"
    0xFF9B7BFF.toInt() -> "紫"
    0xFF3CE07A.toInt() -> "绿"
    0xFFFFA43D.toInt() -> "橙"
    0xFFFF6BD6.toInt() -> "粉"
    else -> "自定义"
}

@Composable
private fun KeyColorSwatch(color: Int) {
    val scheme = MiuixTheme.colorScheme
    Box(
        Modifier
            .padding(end = 12.dp)
            .size(26.dp)
            .clip(CircleShape)
            .background(
                if (color == 0) {
                    Brush.sweepGradient(
                        listOf(
                            Color(0xFF3482FF),
                            Color(0xFF22D3EE),
                            Color(0xFF3CE07A),
                            Color(0xFFFFA43D),
                            Color(0xFFFF4D5E),
                            Color(0xFF3482FF),
                        ),
                    )
                } else {
                    SolidColor(Color(color))
                },
            ),
    )
}

@Composable
private fun PrefStatusRow(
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

private fun exportDiagnostics(context: Context) {
    val text = buildString {
        appendLine("背屏灵光 v${BuildConfigHolder.VERSION}")
        appendLine("机型: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
        appendLine("系统: Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT}")
        appendLine("LSPosed: service=${XposedState.service != null}, scope=${XposedState.scope.joinToString()}")
        appendLine("通知使用权: ${NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)}")
        appendLine("悬浮窗: ${Settings.canDrawOverlays(context)}")
        appendLine("最近触发: ${AppSettings.lastTriggerPkg} @ ${AppSettings.lastTriggerAt}")
        appendLine("--- log ---")
        append(Logx.dump())
    }
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("RearAura diagnostics", text))
    Toast.makeText(context, "诊断信息已复制到剪贴板", Toast.LENGTH_SHORT).show()
}
