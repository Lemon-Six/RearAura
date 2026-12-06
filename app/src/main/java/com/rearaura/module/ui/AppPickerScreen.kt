package com.rearaura.module.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.rearaura.module.core.LightConfig
import com.rearaura.module.core.TriggerProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.Collator
import java.util.Locale

private data class AppEntry(
    val pkg: String,
    val label: String,
    val icon: ImageBitmap?,
)

/**
 * 应用白名单选择页：已选应用固定在顶部，其余应用按名称排序。
 * 勾选为空 = 所有应用都会触发（与 [LightConfig.whitelist] 的既有语义一致）。
 */
@Composable
fun AppPickerScreen(
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val config = remember { LightConfig.get(context) }
    var query by rememberSaveable { mutableStateOf("") }

    BackHandler { onBack() }

    Column(modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 12.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    tint = MiuixTheme.colorScheme.onBackground,
                )
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 2.dp),
            ) {
                Text(
                    "应用白名单",
                    style = MiuixTheme.textStyles.title3,
                    color = MiuixTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    if (config.whitelist.isEmpty()) "未选择时，所有应用都会触发"
                    else "只有勾选的应用会触发",
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            if (config.whitelist.isNotEmpty()) {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(MiuixTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        "${config.whitelist.size} 个",
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }

        TextField(
            value = query,
            onValueChange = { query = it },
            label = "搜索应用或包名",
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )

        val apps by produceState<List<AppEntry>?>(initialValue = null) {
            value = withContext(Dispatchers.IO) { loadLaunchableApps(context) }
        }

        val loaded = apps
        if (loaded == null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "正在读取应用…",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            return@Column
        }

        val filtered = remember(loaded, query) {
            val q = query.trim()
            if (q.isEmpty()) loaded
            else loaded.filter { it.label.contains(q, true) || it.pkg.contains(q, true) }
        }
        val selected = remember(filtered, config.whitelist) {
            filtered.filter { it.pkg in config.whitelist }
        }
        val others = remember(filtered, config.whitelist) {
            filtered.filter { it.pkg !in config.whitelist }
        }

        LazyColumn(
            Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(top = 2.dp, bottom = 16.dp + bottomInset),
        ) {
            if (selected.isEmpty()) {
                if (query.isBlank()) {
                    item(key = "empty-hint") {
                        EmptyHint()
                    }
                }
            } else {
                item(key = "header-selected") {
                    SmallTitle(
                        "已选应用",
                        insideMargin = PaddingValues(16.dp, 8.dp),
                    )
                }
                itemsIndexed(selected, key = { _, app -> app.pkg }) { index, app ->
                    AppRow(
                        app = app,
                        selected = true,
                        first = index == 0,
                        last = index == selected.lastIndex,
                        modifier = Modifier.animateItem(),
                        onToggle = { toggle(context, config, app.pkg, true) },
                    )
                }
            }

            item(key = "header-others") {
                SmallTitle(
                    if (selected.isEmpty()) "全部应用" else "其他应用",
                    insideMargin = PaddingValues(16.dp, 8.dp),
                )
            }
            itemsIndexed(others, key = { _, app -> app.pkg }) { index, app ->
                AppRow(
                    app = app,
                    selected = false,
                    first = index == 0,
                    last = index == others.lastIndex,
                    modifier = Modifier.animateItem(),
                    onToggle = { toggle(context, config, app.pkg, false) },
                )
            }

            if (filtered.isEmpty()) {
                item(key = "no-match") {
                    Text(
                        "没有匹配的应用",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                    )
                }
            }
        }
    }
}

private fun toggle(context: Context, config: LightConfig, pkg: String, selected: Boolean) {
    if (selected) config.removeWhitelist(pkg) else config.addWhitelist(pkg)
    // 让背屏进程立即用上新白名单，不必等下次回到前台。
    TriggerProtocol.syncConfig(context)
}

@Composable
private fun EmptyHint() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MiuixTheme.colorScheme.surface)
            .padding(16.dp),
    ) {
        Column {
            Text(
                "还没有选择应用",
                style = MiuixTheme.textStyles.main,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "此时所有应用的消息都会点亮背屏。勾选后，只有选中的应用会触发。",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun AppRow(
    app: AppEntry,
    selected: Boolean,
    first: Boolean,
    last: Boolean,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
) {
    val shape = RoundedCornerShape(
        topStart = if (first) 16.dp else 0.dp,
        topEnd = if (first) 16.dp else 0.dp,
        bottomStart = if (last) 16.dp else 0.dp,
        bottomEnd = if (last) 16.dp else 0.dp,
    )
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(shape)
            .background(MiuixTheme.colorScheme.surface),
    ) {
        BasicComponent(
            title = app.label,
            summary = app.pkg,
            startAction = { AppIcon(app) },
            endActions = {
                Checkbox(
                    state = ToggleableState(selected),
                    onClick = null,
                )
            },
            onClick = onToggle,
        )
    }
}

@Composable
private fun AppIcon(app: AppEntry) {
    if (app.icon != null) {
        Image(
            bitmap = app.icon,
            contentDescription = null,
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(8.dp)),
        )
    } else {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MiuixTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                app.label.take(1).ifEmpty { "?" },
                style = MiuixTheme.textStyles.main,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

/** 读取本机有桌面入口的应用。包可见性由 Manifest 的 launcher intent query 保证。 */
private fun loadLaunchableApps(context: Context): List<AppEntry> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val infos = runCatching {
        pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
    }.getOrElse { emptyList() }
    val collator = Collator.getInstance(Locale.CHINA)
    val self = context.packageName
    return infos.asSequence()
        .mapNotNull { ri ->
            val info = ri.activityInfo?.applicationInfo ?: return@mapNotNull null
            if (info.packageName == self) return@mapNotNull null
            val label = runCatching { ri.loadLabel(pm).toString() }
                .getOrDefault(info.packageName)
                .ifBlank { info.packageName }
            val icon = runCatching {
                ri.loadIcon(pm).toBitmap(72, 72).asImageBitmap()
            }.getOrNull()
            AppEntry(info.packageName, label, icon)
        }
        .distinctBy { it.pkg }
        .sortedWith { a, b -> collator.compare(a.label, b.label) }
        .toList()
}
