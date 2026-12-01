package com.nox.feature.settings.presentation.component

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.nox.core.ui.AdaptiveModalBottomSheet
import androidx.compose.material3.Surface
import com.nox.core.ui.AppSwitch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nox.R
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import com.nox.core.theme.Radius
import com.nox.core.theme.Spacing
import com.nox.core.theme.semanticColors
import com.nox.core.ui.AppTextField
import com.nox.core.ui.dialogTextFieldColors
import com.nox.feature.settings.data.repository.ALT_DOWNLOAD_MIRROR
import com.nox.feature.settings.data.repository.AppIconManager
import com.nox.feature.settings.data.repository.DEFAULT_DOWNLOAD_MIRROR
import com.nox.feature.settings.data.repository.UpdateChannel
import com.nox.feature.settings.data.repository.isValidDownloadMirror
import compose.icons.FeatherIcons
import compose.icons.feathericons.AlertCircle
import compose.icons.feathericons.ChevronUp
import compose.icons.feathericons.ChevronDown
import compose.icons.feathericons.Book
import compose.icons.feathericons.Check
import compose.icons.feathericons.Download
import compose.icons.feathericons.GitBranch
import compose.icons.feathericons.Github
import compose.icons.feathericons.Globe
import compose.icons.feathericons.MessageCircle
import compose.icons.feathericons.RefreshCw
import compose.icons.feathericons.Tag

/**
 * 关于页：顶部应用信息、版本号（点击手动检查更新）、自动检查更新开关、更新通道、
 * 下载镜像源、GitHub 仓库、开源许可证、用户协议与隐私政策。检查更新逻辑与弹窗由全局 [SettingsViewModel]
 * 承载，本页只负责触发与展示设置项。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AboutSection(
    updateCheckEnabled: Boolean,
    updateCheckChannel: UpdateChannel,
    updateCheckMirror: String,
    onToggleUpdateCheck: (Boolean) -> Unit,
    onSelectChannel: (UpdateChannel) -> Unit,
    onSelectMirror: (String) -> Unit,
    onCheckUpdate: () -> Unit,
    releaseNotes: List<com.nox.feature.settings.data.remote.VersionUpdate> = emptyList(),
    releaseNotesLoading: Boolean = false
) {
    val context = LocalContext.current
    var showMirrorDialog by remember { mutableStateOf(false) }
    var showChannelSheet by remember { mutableStateOf(false) }
    val termsUrl = stringResource(R.string.agreement_terms_url)
    val privacyUrl = stringResource(R.string.agreement_privacy_url)

    // 通过 PackageManager 读取 versionName/versionCode（项目未开启 BuildConfig）
    val appInfo = remember {
        runCatching {
            val pm = context.packageManager
            val info = pm.getPackageInfo(context.packageName, 0)
            val code = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            AppVersion(name = info.versionName ?: "unknown", code = code)
        }.getOrDefault(AppVersion("unknown", 0L))
    }

    // 应用图标：用 PackageManager.loadIcon 加载自适应图标，避免 mipmap-anydpi 的 XML
    // 在 Compose painterResource 中不被支持的问题（Only VectorDrawables and rasterized types）。
    // 切换图标后要重新读一次，否则关于页头部仍显示旧图。
    var iconRevision by remember { mutableStateOf(0) }
    val appIcon = remember(iconRevision) { loadAppIconBitmap(context) }
    var showIconSheet by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg)
            .padding(bottom = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        AboutHeaderCard(
            appName = stringResource(R.string.app_name),
            appIcon = appIcon,
            onIconClick = { showIconSheet = true }
        )

        // 更新内容卡片：对齐截图里的形态——大字版本摘要 + 虚线框滚动的历史日志 + 更多入口。
        // 没有 Release 时也渲染卡片并给出空态说明，否则用户会以为功能缺失。
        ReleaseNotesCard(
            currentVersion = appInfo.name,
            releases = releaseNotes,
            loading = releaseNotesLoading
        )

        SettingsGroup {
            // 版本：点击手动检查更新
            SettingsRow(
                icon = FeatherIcons.Tag,
                title = stringResource(R.string.about_version),
                onClick = onCheckUpdate,
                trailing = {
                    Text(
                        text = "v${appInfo.name}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.semanticColors.subtleText
                    )
                }
            )
            SettingsDivider()
            // 联系方式：点击复制邮箱（本项目用邮箱而不是 QQ 群）
            SettingsRow(
                icon = FeatherIcons.MessageCircle,
                title = stringResource(R.string.about_community),
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("AiMax 联系邮箱", "steveneng@163.com"))
                    Toast.makeText(context, R.string.about_community_copied, Toast.LENGTH_SHORT).show()
                },
                trailing = {
                    Text(
                        text = "steveneng@163.com",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.semanticColors.subtleText
                    )
                }
            )
            SettingsDivider()
            // 自动检查更新：开关
            SettingsRow(
                icon = FeatherIcons.RefreshCw,
                title = stringResource(R.string.about_auto_check_update),
                subtitle = stringResource(R.string.about_auto_check_update_desc),
                trailing = {
                    AppSwitch(
                        checked = updateCheckEnabled,
                        onCheckedChange = onToggleUpdateCheck
                    )
                }
            )
            SettingsDivider()
            // 更新通道：稳定版只看正式版，最新版含预发布。
            // 之前 UpdateChannelSheet 与 updateCheckChannel 参数都存在但无人调用，
            // 文档却写着「可切换到最新版」，用户找不到入口。
            SettingsRow(
                icon = FeatherIcons.GitBranch,
                title = stringResource(R.string.about_update_channel),
                onClick = { showChannelSheet = true },
                trailing = {
                    Text(
                        text = stringResource(
                            when (updateCheckChannel) {
                                UpdateChannel.STABLE -> R.string.update_channel_stable
                                UpdateChannel.LATEST -> R.string.update_channel_latest
                            }
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.semanticColors.subtleText
                    )
                }
            )
            SettingsDivider()
            // 下载镜像源：更新包下载走它加速，留空表示直连 GitHub
            SettingsRow(
                icon = FeatherIcons.Download,
                title = stringResource(R.string.about_update_mirror),
                onClick = { showMirrorDialog = true },
                trailing = {
                    Text(
                        text = updateCheckMirror.ifBlank {
                            stringResource(R.string.about_update_mirror_preset_direct)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.semanticColors.subtleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 170.dp)
                    )
                }
            )
            SettingsDivider()
            // GitHub 仓库：原上游项目
            SettingsRow(
                icon = FeatherIcons.Github,
                title = stringResource(R.string.about_github_repo),
                onClick = { openUrl(context, UPSTREAM_REPO_URL) }
            )
            SettingsDivider()
            // GitHub 仓库：本二改仓库
            SettingsRow(
                icon = FeatherIcons.Github,
                title = stringResource(R.string.about_github_project_repo),
                onClick = { openUrl(context, PROJECT_REPO_URL) }
            )
            SettingsDivider()
            // 许可证
            SettingsRow(
                icon = FeatherIcons.Book,
                title = stringResource(R.string.about_license),
                onClick = { openUrl(context, LICENSE_URL) }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Book,
                title = stringResource(R.string.agreement_terms),
                onClick = { openUrl(context, termsUrl) }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.AlertCircle,
                title = stringResource(R.string.agreement_privacy),
                onClick = { openUrl(context, privacyUrl) }
            )
        }
    }

    if (showMirrorDialog) {
        MirrorSourceDialog(
            current = updateCheckMirror,
            onConfirm = {
                onSelectMirror(it)
                showMirrorDialog = false
            },
            onDismiss = { showMirrorDialog = false }
        )
    }

    if (showChannelSheet) {
        UpdateChannelSheet(
            current = updateCheckChannel,
            onSelect = {
                onSelectChannel(it)
                showChannelSheet = false
            },
            onDismiss = { showChannelSheet = false }
        )
    }

    // 点关于页左上角图标直接换图标，不必再绕去设置页。
    if (showIconSheet) {
        AppIconSheet(
            current = AppIconManager.current(context),
            onDismiss = { showIconSheet = false },
            onSelect = { option ->
                AppIconManager.apply(context, option)
                showIconSheet = false
                // 重读图标位图，否则头部仍显示旧图
                iconRevision++
                scope.launch {
                    kotlinx.coroutines.delay(400)
                    AppIconManager.goHome(context)
                }
            }
        )
    }
}

/** 顶部信息卡：图标单独占一行居中，下方居中显示应用名与简介。 */
@Composable
private fun AboutHeaderCard(
    appName: String,
    appIcon: androidx.compose.ui.graphics.ImageBitmap?,
    onIconClick: (() -> Unit)? = null
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.semanticColors.cardSurface,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            if (appIcon != null) {
                Image(
                    bitmap = appIcon,
                    contentDescription = if (onIconClick != null) {
                        stringResource(R.string.app_icon_change_hint)
                    } else {
                        null
                    },
                    modifier = Modifier
                        .size(96.dp)
                        .then(
                            if (onIconClick != null) {
                                Modifier.clickable(onClick = onIconClick)
                            } else {
                                Modifier
                            }
                        )
                )
            } else {
                // 极端情况下图标加载失败的占位，保持布局占位
                Spacer(Modifier.size(96.dp))
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = appName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.about_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
}

/** 更新通道底部弹窗：稳定版 / 最新版 单选，样式对齐语言切换。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpdateChannelSheet(
    current: UpdateChannel,
    onSelect: (UpdateChannel) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState()
    AdaptiveModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Spacing.xl)
        ) {
            Text(
                text = stringResource(R.string.about_update_channel),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = Spacing.lg)
                    .padding(bottom = Spacing.md)
            )

            listOf(
                UpdateChannel.STABLE to stringResource(R.string.update_channel_stable),
                UpdateChannel.LATEST to stringResource(R.string.update_channel_latest)
            ).forEach { (channel, label) ->
                val selected = channel == current
                Surface(
                    onClick = {
                        onDismiss()
                        onSelect(channel)
                    },
                    color = Color.Transparent
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                            Text(
                                text = stringResource(
                                    if (channel == UpdateChannel.STABLE) {
                                        R.string.update_channel_stable_desc
                                    } else {
                                        R.string.update_channel_latest_desc
                                    }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (selected) {
                            Icon(
                                imageVector = FeatherIcons.Check,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 镜像源快捷项：预置常用节点 + 直连，省得用户手打前缀。 */
private data class MirrorPreset(val labelRes: Int, val value: String)

private val MIRROR_PRESETS = listOf(
    MirrorPreset(R.string.about_update_mirror_preset_cdn, DEFAULT_DOWNLOAD_MIRROR),
    MirrorPreset(R.string.about_update_mirror_preset_v6, ALT_DOWNLOAD_MIRROR),
    MirrorPreset(R.string.about_update_mirror_preset_direct, "")
)

/**
 * 下载镜像源编辑弹窗：预置快捷项 + 自定义前缀 + 恢复默认。
 *
 * 约定是「前缀拼接」（`https://镜像/https://github.com/...`），含 `{url}` 占位符时按占位符
 * 替换，所以第三方 gh-proxy 实例与自建节点都能直接填；留空 = 直连 GitHub。
 * 「恢复默认」只把输入框填回默认值，仍需点「保存」才落盘。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MirrorSourceDialog(
    current: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(current) { mutableStateOf(current) }
    val valid = isValidDownloadMirror(text)
    val trimmed = text.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.about_update_mirror)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    text = stringResource(R.string.about_update_mirror_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                MIRROR_PRESETS.forEach { preset ->
                    val selected = trimmed == preset.value
                    Surface(onClick = { text = preset.value }, color = Color.Transparent) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = Spacing.xs),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(preset.labelRes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                            if (selected) {
                                Icon(
                                    imageVector = FeatherIcons.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
                AppTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = DEFAULT_DOWNLOAD_MIRROR,
                    isError = !valid,
                    supportingText = if (valid) {
                        null
                    } else {
                        { Text(stringResource(R.string.about_update_mirror_invalid)) }
                    },
                    colors = dialogTextFieldColors()
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                TextButton(onClick = { text = DEFAULT_DOWNLOAD_MIRROR }) {
                    Text(stringResource(R.string.about_update_mirror_default))
                }
                TextButton(onClick = { onConfirm(trimmed) }, enabled = valid) {
                    Text(stringResource(R.string.common_save))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

/** GitHub tag 形如 v1.7.0 / 1.7.0 / v1.7.0-rc1，提取出纯版本号。 */
internal fun parseVersionTag(tag: String): String? {
    // Release 列表里可能混有保护 tag、CI 临时 tag（如 pre-merge-upstream-b240c97）。
    // 旧实现只去掉 v 前缀并截空格，导致这些非版本 tag 也被当作历史版本，
    // 甚至把临时 Release 的构建日志渲染进「更新内容」。只接受 SemVer tag。
    val raw = tag.trim().removePrefix("v")
    val semVer = Regex(
        """^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(?:-([0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*))?(?:\+([0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*))?$"""
    )
    return raw.takeIf { semVer.matches(it) }
}

/**
 * 语义化版本比较：判断最新版本 [latest] 是否严格大于当前版本 [current]。
 * 若 latest 不大于 current（即最新版本已安装或当前属于开发/测试版），返回 true 表示已是最新。
 */
internal fun isUpToDate(latest: String, current: String): Boolean {
    val cmp = compareVersions(latest, current)
    return cmp <= 0
}

/**
 * 语义化版本号比较器（SemVer 兼容）：
 * 返回 >0 表示 v1 > v2，<0 表示 v1 < v2，0 表示相等。
 * 规则：
 * 1. 优先比较主.次.修（如 1.7.0 > 1.6.9）
 * 2. 主次修相同时，正式版 > 预发布版（1.7.0 > 1.7.0-rc1 > 1.7.0-dev）
 * 3. 均为预发布版时，同标识比序号（rc2 > rc1、dev.10 > dev.9），不同标识按字典序
 */
internal fun compareVersions(v1: String, v2: String): Int {
    if (v1 == v2) return 0

    val (base1, pre1) = splitVersion(v1)
    val (base2, pre2) = splitVersion(v2)

    val parts1 = base1.split('.').mapNotNull { it.toIntOrNull() }
    val parts2 = base2.split('.').mapNotNull { it.toIntOrNull() }

    val maxLen = maxOf(parts1.size, parts2.size)
    for (i in 0 until maxLen) {
        val p1 = parts1.getOrElse(i) { 0 }
        val p2 = parts2.getOrElse(i) { 0 }
        if (p1 != p2) return p1.compareTo(p2)
    }

    // 主版本号相同的情况下：
    // 正式版 (pre为空) > 预发布版 (pre不为空)
    if (pre1.isEmpty() && pre2.isNotEmpty()) return 1
    if (pre1.isNotEmpty() && pre2.isEmpty()) return -1

    return comparePreRelease(pre1, pre2)
}

private val PRE_RELEASE_TOKEN = Regex("^(\\D*?)(\\d+)$")

/**
 * 预发布段比较：「同标识 + 序号」按数字比（rc10 > rc9），避免字典序把 rc10 排在 rc9 前；
 * 标识不同或不含尾随数字时退回字典序。
 */
private fun comparePreRelease(a: String, b: String): Int {
    val ma = PRE_RELEASE_TOKEN.matchEntire(a)
    val mb = PRE_RELEASE_TOKEN.matchEntire(b)
    if (ma != null && mb != null && ma.groupValues[1] == mb.groupValues[1]) {
        return ma.groupValues[2].toInt().compareTo(mb.groupValues[2].toInt())
    }
    return a.compareTo(b)
}

internal fun splitVersion(v: String): Pair<String, String> {
    val clean = v.substringBefore('+') // 去掉构建哈希如 +g04bc2fa
    val base = clean.substringBefore('-')
    val pre = if (clean.contains('-')) clean.substringAfter('-') else ""
    return base to pre
}

private data class AppVersion(val name: String, val code: Long)

/**
 * 通过 PackageManager.loadIcon 加载应用图标并转为 ImageBitmap，兼容自适应图标
 * (adaptive icon XML)。解决 painterResource(R.mipmap.ic_launcher) 在 v26+ 设备上
 * 因解析到 mipmap-anydpi-v26/ic_launcher.xml 而抛 IllegalArgumentException 的问题。
 * 失败返回 null（调用方预留占位）。
 */
private fun loadAppIconBitmap(context: Context): ImageBitmap? {
    return runCatching {
        val pm = context.packageManager
        // 读「当前启用的 activity-alias」的图标，而不是 application 级图标：
        // 桌面入口是 alias，用户换了图标后 alias 的 icon 会变，但 application 级
        // android:icon 是静态的，两者不一致就会出现「桌面是鲲、关于页还是黑猫」。
        val drawable: Drawable = currentLauncherDrawable(context, pm)
            ?: pm.getApplicationInfo(context.packageName, 0).loadIcon(pm)
        val sizePx = android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_DIP,
            ICON_PX_DP.toFloat(),
            context.resources.displayMetrics
        ).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, sizePx, sizePx)
        Canvas(bitmap).also { drawable.draw(it) }
        bitmap.asImageBitmap()
    }.getOrNull()
}

/**
 * 取当前启用的 launcher alias 的图标。
 *
 * 遍历所有 enabled 的 alias，找到第一个带 MAIN/LAUNCHER 意图的，取其 icon。
 * 找不到（例如刚装完还没启用任何 alias）时返回 null，调用方退回 application 图标。
 */
private fun currentLauncherDrawable(
    context: Context,
    pm: android.content.pm.PackageManager
): Drawable? = runCatching {
    val intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
        .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        .setPackage(context.packageName)
    val infos = pm.queryIntentActivities(intent, 0)
    val best = infos.firstOrNull { info ->
        info.activityInfo.enabled &&
            pm.getComponentEnabledSetting(
                android.content.ComponentName(info.activityInfo.packageName, info.activityInfo.name)
            ) != android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    } ?: infos.firstOrNull()
    best?.loadIcon(pm)
}.getOrNull()

// 「GitHub 仓库（上游）」指直接 fork 源 Nox，不是更上游的 AiCode：
// 用户从这里能对照 AiMax 与原版 Nox 的差异，AiCode 与本项目已隔了一层。
private const val UPSTREAM_REPO_URL = "https://github.com/xzyy03/Nox"
private const val PROJECT_REPO_URL = "https://github.com/steveneng2020/AiMax"
private const val LICENSE_URL = "https://github.com/steveneng2020/AiMax/blob/main/LICENSE"
private const val ICON_PX_DP = 48

/**
 * 「更新内容」卡片：概要展示最近若干版本的更新日志，可展开查看全部历史。
 *
 * 默认只显示 [PREVIEW_COUNT] 条并用固定高度遮罩，避免历史很长时把关于页撑成无限滚动；
 * 展开后在原卡内继续向下渲染全部版本，不跳转新页面。
 */
@Composable
private fun ReleaseNotesCard(
    currentVersion: String,
    releases: List<com.nox.feature.settings.data.remote.VersionUpdate>,
    loading: Boolean = false
) {
    var expanded by remember { mutableStateOf(false) }
    val shown = if (expanded) releases else releases.take(PREVIEW_COUNT)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.mdLarge))
            .background(MaterialTheme.colorScheme.surface)
            .padding(Spacing.lg)
    ) {
        Text(
            text = stringResource(R.string.about_app_name_slogan_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(Spacing.md))

        // 虚线框：既是视觉分隔，也表明这是一段可滚动的日志文本。
        // DrawScope 不是 @Composable 上下文，颜色必须在组合期取好后捕获进 lambda
        val dashColor = MaterialTheme.colorScheme.outlineVariant
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val stroke = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
                    )
                    drawRoundRect(
                        color = dashColor,
                        style = stroke,
                        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                    )
                }
                .padding(Spacing.md)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // 不要内层 verticalScroll：外层 AboutSection 已经是可滚动容器，
                    // 嵌套滚动会拿到无限高度约束，直接抛
                    // "Vertically scrollable component was measured with an infinity maximum height"。
                    // 默认展示的最新几条完整展开，历史很长时靠底部「更多更新日记」控制。
            ) {
                if (shown.isEmpty()) {
                    Text(
                        text = stringResource(
                            if (loading) R.string.about_release_notes_loading
                            else R.string.about_release_notes_empty
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.semanticColors.subtleText
                    )
                } else {
                    shown.forEach { release ->
                        ReleaseNoteItem(release)
                    }
                }
            }
        }

        // 规格：默认展示最新 PREVIEW_COUNT 个版本且全部全文展开（不折叠）；
        // 只有总数超过它时才出现「更多」入口，点开后展示全部版本。
        // 因此判据必须是 > PREVIEW_COUNT，而不是 > 1：
        // 总数不足 3 个时已经全展示完了，再给入口只会点了没变化。
        if (releases.size > PREVIEW_COUNT) {
            Spacer(Modifier.height(Spacing.sm))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radius.sm))
                    .clickable { expanded = !expanded }
                    .padding(vertical = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (expanded) {
                        stringResource(R.string.about_release_notes_collapse)
                    } else {
                        stringResource(R.string.about_release_notes_more, releases.size)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(Spacing.xs))
                Icon(
                    imageVector = if (expanded) FeatherIcons.ChevronUp else FeatherIcons.ChevronDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * 单条版本日志。
 *
 * 版式参考上游 Nox：版本号 + 一句话概括 + 紧凑列表，每条一行写完。
 * 每条用「粗体短语：说明」的格式，靠 AnnotatedString 把短语加粗，
 * 比拆成「标题一行 + 说明一段」省一半纵向空间，也更接近用户读更新日志的习惯。
 *
 * 来自 GitHub Release 的数据没有 items（那边是整段 Markdown 文本），退回纯文本渲染。
 */
@Composable
private fun ReleaseNoteItem(release: com.nox.feature.settings.data.remote.VersionUpdate) {
    val title = release.tag.removePrefix("v")
    val date = formatReleaseDate(release.publishedAt)
    // 标题统一带品牌前缀：历史上 App 内与 GitHub Release 的写法不一致（1.0.0 / v1.0.0），
    // 统一成「AiMax vX.Y.Z  日期」一眼能看出是哪个应用的哪个版本。
    val titleText = buildString {
        append("AiMax v")
        append(title)
        if (date.isNotEmpty()) {
            append("  ")
            append(date)
        }
    }
    Column(modifier = Modifier.padding(bottom = Spacing.lg)) {
        Text(
            text = titleText,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )

        if (release.summary.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = release.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.semanticColors.subtleText
            )
        }

        if (release.items.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.sm))
            // 按分类分组：连续同 kind 的条目归在一组，组前加一个灰色小标签。
            // kind 为空串（v1.0.5 及更早）时不加标签、直接平铺，与旧版呈现一致。
            var lastKind = ""
            release.items.forEach { item ->
                if (item.kind != lastKind) {
                    lastKind = item.kind
                    val label = kindLabel(item.kind)
                    if (label.isNotEmpty()) {
                        Text(
                            // 末尾加冒号：这个标签是下面若干条目的组头，不是一条内容。
                            // 光靠字号小 + 灰色区分时，它跟正文缩进一致，看起来像
                            // 又一条被截断的条目；加冒号后读起来是「优化：」引出下文。
                            text = "$label：",
                            // 字号用 titleSmall 而不是 labelMedium：labelMedium 与正文
                            // bodySmall 只有 2sp 之差，加粗后在浅灰上仍不够醒目；
                            // titleSmall 再大一号，组头与条目正文一眼能分开。
                            style = MaterialTheme.typography.titleSmall,
                            // Bold 而不是 SemiBold：标签只占一行、字又小，
                            // SemiBold 在这个字号下跟正文几乎同重，加了冒号也不跳。
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
                        )
                    }
                }
                val bold = MaterialTheme.colorScheme.onSurface
                val normal = MaterialTheme.semanticColors.subtleText
                val text = buildAnnotatedString {
                    append("· ")
                    // 用 SemiBold 而不是 Medium：bodySmall 字号下 Medium 与常规字重
                    // 几乎看不出差别，条目短语就与后面的说明糊成一片。
                    // 与版本标题同级也更统一。
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = bold)) {
                        append(item.title)
                    }
                    if (item.detail.isNotBlank()) {
                        withStyle(SpanStyle(color = normal)) {
                            append("：${item.detail}")
                        }
                    }
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = normal,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
        } else if (release.changelog.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = release.changelog,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.semanticColors.subtleText
            )
        }
    }
}

/** 分类键 → 显示标签。空串（旧版本未分类）返回空，调用方据此不画标签。 */
private fun kindLabel(kind: String): String = when (kind) {
    "added" -> "新增"
    "polished" -> "改进"
    "improved" -> "优化"
    "fixed" -> "修复"
    "synced" -> "上游同步"
    else -> ""
}

/** ISO-8601 → `2026.11.17`；解析失败时原样返回，缺失时返回空串（不显示日期）。 */
internal fun formatReleaseDate(iso: String): String {
    if (iso.isBlank()) return ""
    val date = runCatching {
        // 内置 CHANGELOG 的 yyyy-MM-dd 是用户本地日历日，原样保留；
        // GitHub published_at / Atom updated 是时间戳，统一换算为发布地时区。
        runCatching { java.time.LocalDate.parse(iso) }.getOrElse {
            java.time.Instant.parse(iso)
                .atZone(java.time.ZoneId.of("Asia/Shanghai"))
                .toLocalDate()
        }
    }.getOrNull() ?: return ""
    return date.toString().replace('-', '.')
}

private const val PREVIEW_COUNT = 3
