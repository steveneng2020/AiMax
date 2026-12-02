package com.nox.feature.settings.presentation.component

import com.nox.feature.settings.presentation.AccessibilityGuardViewModel
import com.nox.feature.settings.presentation.LegacyMigrationViewModel
import com.nox.feature.settings.presentation.RolesViewModel
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nox.core.theme.AppThemePreset
import com.nox.core.theme.Spacing
import com.nox.core.theme.isDynamicColorSupported
import com.nox.core.theme.semanticColors
import com.nox.core.ui.ListSelectionState
import com.nox.core.ui.MiuixLargeTopBar
import com.nox.core.ui.SelectionToggleAction
import com.nox.core.ui.pageEnter
import com.nox.core.ui.pageExit
import com.nox.core.util.LogLevel
import com.nox.R
import com.nox.feature.agent.domain.mcp.McpScope
import com.nox.feature.agent.domain.mcp.McpServerEntry
import com.nox.feature.agent.domain.mcp.McpServerConfig
import com.nox.feature.agent.domain.prompt.PromptFragment
import com.nox.feature.agent.domain.prompt.PromptFragmentSource
import com.nox.feature.agent.domain.mcp.McpServerStatus
import com.nox.feature.agent.presentation.component.MarkdownContent
import com.nox.feature.agent.presentation.component.MarkdownRenderCache
import com.nox.feature.backup.presentation.BackupScreen
import com.nox.feature.settings.data.repository.AppIconManager
import com.nox.feature.settings.data.repository.AppThemeMode
import com.nox.feature.pet.presentation.PetOverlayService
import com.nox.feature.settings.data.repository.BackgroundSettingsRepository
import com.nox.feature.settings.data.repository.ChatBubbleStyle
import com.nox.feature.settings.domain.model.AIProviderConfig
import com.nox.feature.settings.domain.model.ModelMetadata
import com.nox.feature.settings.presentation.SettingsViewModel
import com.nox.feature.settings.presentation.ShizukuViewModel
import com.nox.feature.settings.presentation.MemoryViewModel
import com.nox.feature.settings.presentation.SkillImportState
import com.nox.feature.settings.presentation.SkillUiEntry
import com.nox.feature.agent.domain.skill.SkillImportError
import com.nox.feature.agent.domain.skill.SkillScope
import com.nox.feature.settings.presentation.SubAgentUiEntry
import com.nox.feature.plugin.presentation.displayName
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import compose.icons.FeatherIcons
import compose.icons.feathericons.Activity
import compose.icons.feathericons.ArrowLeft
import compose.icons.feathericons.BarChart2
import compose.icons.feathericons.Book
import compose.icons.feathericons.Package
import compose.icons.feathericons.BookOpen
import compose.icons.feathericons.Box
import compose.icons.feathericons.Cloud
import compose.icons.feathericons.Clock
import compose.icons.feathericons.Cpu
import compose.icons.feathericons.Download
import compose.icons.feathericons.FileText
import compose.icons.feathericons.Globe
import compose.icons.feathericons.HardDrive
import compose.icons.feathericons.Heart
import compose.icons.feathericons.Image
import compose.icons.feathericons.Info
import compose.icons.feathericons.Lock
import compose.icons.feathericons.Moon
import compose.icons.feathericons.MessageSquare
import compose.icons.feathericons.Edit2
import compose.icons.feathericons.PieChart
import compose.icons.feathericons.Plus
import compose.icons.feathericons.RefreshCw
import compose.icons.feathericons.RotateCcw
import compose.icons.feathericons.Save
import compose.icons.feathericons.Server
import compose.icons.feathericons.Shield
import compose.icons.feathericons.Sliders
import compose.icons.feathericons.Square
import compose.icons.feathericons.Smartphone
import compose.icons.feathericons.Terminal
import compose.icons.feathericons.Settings
import compose.icons.feathericons.Upload
import compose.icons.feathericons.Trash2
import compose.icons.feathericons.Users
import compose.icons.feathericons.Zap
import com.nox.feature.onboarding.domain.OnboardingStep
import com.nox.feature.onboarding.presentation.onboardingTarget
import com.nox.feature.settings.data.local.ProviderPreset
import com.nox.feature.terminal.data.repository.TerminalSettings
import com.nox.feature.terminal.presentation.component.TerminalSettingsSheet

/** 使用手册在线文档站地址。 */
private const val USER_GUIDE_DOCS_URL = "https://github.com/steveneng2020/AiMax/tree/main/docs-site/docs"

/** 导出插件时用户还没选过保存目录的信号值（不是真的错误信息）。 */
private const val PENDING_DIR_PICK = "\u0000pending-dir-pick"

/** 大屏设置页左侧常驻菜单宽度。 */
private val SettingsMenuWidth = 320.dp

/**
 * 设置页走双栏所需的**自身**最小宽度。
 *
 * 不能直接拿窗口宽度判定：大屏下设置页左边还有常驻会话侧栏，按窗口算的话
 * 小平板（约 840dp）上扇出三栏，详情区只剩 200dp 不到，根本没法用。
 */
private val SettingsTwoPaneMinWidth = 840.dp

/** 设置页内部二级菜单分区。Menu 为首页菜单，其余为各自的二级页。 */
internal enum class SettingsSection(@param:StringRes val titleRes: Int) {
    Menu(R.string.settings_title),
    General(R.string.settings_general),
    Providers(R.string.settings_providers),
    ProviderEditor(R.string.settings_provider_editor),
    DefaultModels(R.string.settings_default_models),
    Mcp(R.string.settings_mcp),
    Skills(R.string.settings_skills),
    Memory(R.string.settings_memory),
    Prompts(R.string.prompts_title),
    Roles(R.string.settings_roles),
    PromptDetail(R.string.prompts_title),
    PromptEditor(R.string.prompts_title),
    SkillDetail(R.string.settings_skills),
    SkillEditor(R.string.settings_skills),
    Plugins(R.string.settings_plugins),
    PluginDetail(R.string.settings_plugins),
    PluginStoreDetail(R.string.settings_plugins),
    PluginDevDetail(R.string.settings_plugins),
    SubAgents(R.string.settings_subagents),
    SubAgentDetail(R.string.settings_subagents),
    SubAgentEditor(R.string.settings_subagents),
    Container(R.string.settings_container),
    ContainerDownloads(R.string.container_download_image),
    Proxy(R.string.proxy_title),
    Log(R.string.settings_log),
    Permissions(R.string.settings_permissions),
    AppPermissions(R.string.settings_app_permissions),
    PermissionHealth(R.string.settings_permission_health),
    BackgroundRun(R.string.settings_category_background),
    RemoteServers(R.string.settings_remote_servers),
    Storage(R.string.settings_storage),
    LegacyMigration(R.string.legacy_migration_title),
    SessionManagement(R.string.settings_session_management),
    SessionDetail(R.string.settings_session_detail),
    TokenStats(R.string.settings_token_stats_title),
    Backup(R.string.settings_backup),
    About(R.string.settings_about)
}

/**
 * 分区层级：0 首页菜单，1 一级分区，2 分区里再翻一层的详情 / 编辑页，3 详情页之上的编辑页。
 *
 * 只用于判定切换方向（变浅算返回）。[SettingsSection.Log] 的上一层是动态的（见 logReturnSection），
 * 统一当二级算：从菜单直接进它仍是 0 → 2 的「前进」，方向不会反。
 */
private fun SettingsSection.depth(): Int = when (this) {
    SettingsSection.Menu -> 0
    // 技能/子代理编辑页既可从列表(1) 进也可从详情页(2) 进，必须比详情页更深：
    // 同深度会让「编辑 → 详情」也被当成前进，返回时页面从右侧滑入，方向是反的。
    SettingsSection.SkillEditor,
    SettingsSection.SubAgentEditor,
    SettingsSection.PromptEditor -> 3
    SettingsSection.ProviderEditor,
    SettingsSection.PromptDetail,
    SettingsSection.SkillDetail,
    SettingsSection.SubAgentDetail,
    SettingsSection.ContainerDownloads,
    SettingsSection.Log -> 2
    else -> 1
}

@OptIn(ExperimentalMaterial3Api::class)


@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
    onStopAllAndCloseTerminal: () -> Unit = {},
    onRerunOnboarding: () -> Unit = {},
    onboardingStep: OnboardingStep? = null,
    onOnboardingModelAdded: (() -> Unit)? = null,
    onOnboardingDismissFetchDialog: (() -> Unit)? = null,
    /** 从外部（如聊天输入区长按模型）直接跳到某个二级页；null 回菜单首页。 */
    initialSectionKey: String? = null,
    onOpenSessionInWorkspace: (com.nox.feature.workspace.domain.model.Workspace, String) -> Unit = { _, _ -> },
    onFollowMovedSession: (com.nox.feature.workspace.domain.model.Workspace, String) -> Unit = { _, _ -> },
    onSessionsMutated: () -> Unit = {}
) {
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val logLevel by viewModel.logLevel.collectAsStateWithLifecycle()
    val logViewerState by viewModel.logViewerState.collectAsStateWithLifecycle()
    val mcpAuthState by viewModel.mcpAuthState.collectAsStateWithLifecycle()
    val mcpImportState by viewModel.mcpImportState.collectAsStateWithLifecycle()
    val mcpEntries by viewModel.mcpEntries.collectAsStateWithLifecycle()
    val mcpStatuses by viewModel.mcpStatuses.collectAsStateWithLifecycle()
    val mcpReloading by viewModel.mcpReloading.collectAsStateWithLifecycle()
    val skills by viewModel.skills.collectAsStateWithLifecycle()
    val skillSaveState by viewModel.skillSaveState.collectAsStateWithLifecycle()
    val skillImportState by viewModel.skillImportState.collectAsStateWithLifecycle()
    val skillDeleting by viewModel.skillDeleting.collectAsStateWithLifecycle()
    val subAgents by viewModel.subAgents.collectAsStateWithLifecycle()
    val subAgentSaveState by viewModel.subAgentSaveState.collectAsStateWithLifecycle()
    val subAgentDeleting by viewModel.subAgentDeleting.collectAsStateWithLifecycle()
    val globalRules by viewModel.globalRules.collectAsStateWithLifecycle()
    val projectRules by viewModel.projectRules.collectAsStateWithLifecycle()
    val currentProjectName by viewModel.currentProjectName.collectAsStateWithLifecycle()
    val disableSafetyInterception by viewModel.disableSafetyInterception.collectAsStateWithLifecycle()
    val keepaliveEnabled by viewModel.keepaliveEnabled.collectAsStateWithLifecycle()
    val screenOnEnabled by viewModel.screenOnEnabled.collectAsStateWithLifecycle()
    val agentSoundEnabled by viewModel.agentSoundEnabled.collectAsStateWithLifecycle()
    val liveNotificationEnabled by viewModel.liveNotificationEnabled.collectAsStateWithLifecycle()
    val approvalNotificationEnabled by viewModel.approvalNotificationEnabled.collectAsStateWithLifecycle()
    val autoRemoveStaleModels by viewModel.autoRemoveStaleModels.collectAsStateWithLifecycle()
    val startupSessionMode by viewModel.startupSessionMode.collectAsStateWithLifecycle()
    val firstByteTimeoutSec by viewModel.firstByteTimeoutSec.collectAsStateWithLifecycle()
    val streamIdleTimeoutSec by viewModel.streamIdleTimeoutSec.collectAsStateWithLifecycle()
    val maxNetworkRetries by viewModel.maxNetworkRetries.collectAsStateWithLifecycle()
    val enterToSend by viewModel.enterToSend.collectAsStateWithLifecycle()
    val autoExpandReasoning by viewModel.autoExpandReasoning.collectAsStateWithLifecycle()
    val compactionThresholdPercent by viewModel.compactionThresholdPercent.collectAsStateWithLifecycle()
    val sendFileMaxSizeMb by viewModel.sendFileMaxSizeMb.collectAsStateWithLifecycle()
    val goalMaxTurns by viewModel.goalMaxTurns.collectAsStateWithLifecycle()
    val goalMaxTokens by viewModel.goalMaxTokens.collectAsStateWithLifecycle()
    val deleteExternalWorkspaceSessions by viewModel.deleteExternalWorkspaceSessions.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val themePresetId by viewModel.themePresetId.collectAsStateWithLifecycle()
    val dynamicColorEnabled by viewModel.dynamicColorEnabled.collectAsStateWithLifecycle()
    val backgroundImagePath by viewModel.backgroundImagePath.collectAsStateWithLifecycle()
    val backgroundAlpha by viewModel.backgroundAlpha.collectAsStateWithLifecycle()
    val chatBubbleStyle by viewModel.chatBubbleStyle.collectAsStateWithLifecycle()
    val petOverlayEnabled by viewModel.petOverlayEnabled.collectAsStateWithLifecycle()
    val petOverlaySizeDp by viewModel.petOverlaySizeDp.collectAsStateWithLifecycle()
    val languageTag by viewModel.languageTag.collectAsStateWithLifecycle()
    val visionProviderId by viewModel.visionProviderId.collectAsStateWithLifecycle()
    val visionModel by viewModel.visionModel.collectAsStateWithLifecycle()
    val compactionProviderId by viewModel.compactionProviderId.collectAsStateWithLifecycle()
    val compactionModel by viewModel.compactionModel.collectAsStateWithLifecycle()
    val titleProviderId by viewModel.titleProviderId.collectAsStateWithLifecycle()
    val titleModel by viewModel.titleModel.collectAsStateWithLifecycle()
    val subagentTierSelections by viewModel.subagentTierSelections.collectAsStateWithLifecycle()
    val imageGenProviderId by viewModel.imageGenProviderId.collectAsStateWithLifecycle()
    val imageGenModel by viewModel.imageGenModel.collectAsStateWithLifecycle()
    val modelMetadata by viewModel.modelMetadata.collectAsStateWithLifecycle()
    val containerProfiles by viewModel.profiles.collectAsStateWithLifecycle()
    val activeProfileId by viewModel.activeProfileId.collectAsStateWithLifecycle()
    val defaultContainerId by viewModel.defaultContainerId.collectAsStateWithLifecycle()
    val containerOsMap by viewModel.containerOsMap.collectAsStateWithLifecycle()
    val remoteConnections by viewModel.remoteConnections.collectAsStateWithLifecycle()
    val tokenStats by viewModel.tokenStats.collectAsStateWithLifecycle()
    val updateCheckEnabled by viewModel.updateCheckEnabled.collectAsStateWithLifecycle()
    val updateCheckChannel by viewModel.updateCheckChannel.collectAsStateWithLifecycle()
    val updateCheckMirror by viewModel.updateCheckMirror.collectAsStateWithLifecycle()
    val releaseNotes by viewModel.releaseNotes.collectAsStateWithLifecycle()
    val releaseNotesLoading by viewModel.releaseNotesLoading.collectAsStateWithLifecycle()
    val containerAnnouncementText by viewModel.containerAnnouncementText.collectAsStateWithLifecycle()
    val containerAnnouncementOutdated by viewModel.containerAnnouncementOutdated.collectAsStateWithLifecycle()
    val promptsAnnouncementText by viewModel.promptsAnnouncementText.collectAsStateWithLifecycle()
    val promptsAnnouncementOutdated by viewModel.promptsAnnouncementOutdated.collectAsStateWithLifecycle()
    val imageCatalog by viewModel.imageCatalog.collectAsStateWithLifecycle()
    val imageVersions by viewModel.imageVersions.collectAsStateWithLifecycle()
    val imageDownload by viewModel.containerImageDownload.collectAsStateWithLifecycle()
    val containerReset by viewModel.containerReset.collectAsStateWithLifecycle()
    val imageSourceOptions by viewModel.imageSourceOptions.collectAsStateWithLifecycle()
    val selectedImageSource by viewModel.selectedImageSource.collectAsStateWithLifecycle()
    val downloadedImages by viewModel.downloadedImages.collectAsStateWithLifecycle()
    val sourceUnavailableIds by viewModel.sourceUnavailableIds.collectAsStateWithLifecycle()
    val terminalSettings by viewModel.terminalSettings.collectAsStateWithLifecycle()
    val proxyConfig by viewModel.proxyConfig.collectAsStateWithLifecycle()
    val proxyTestState by viewModel.proxyTestState.collectAsStateWithLifecycle()
    var showTerminalSettingsSheet by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val currentLanguageDisplayName = if (languageTag.isNullOrBlank()) {
        stringResource(R.string.language_follow_system)
    } else {
        com.nox.core.util.LanguageRegistry.languages.firstOrNull { it.tag == languageTag }?.displayName
            ?: stringResource(R.string.language_follow_system)
    }


    // 从聊天页快捷入口直达的二级页：返回直接退回聊天，不先回设置菜单。
    val shortcutEntrySection = remember(initialSectionKey) {
        when (initialSectionKey) {
            "providers" -> SettingsSection.Providers
            "mcp" -> SettingsSection.Mcp
            "roles" -> SettingsSection.Roles
            "plugins" -> SettingsSection.Plugins
            else -> null
        }
    }
    var section by remember(initialSectionKey) {
        mutableStateOf(shortcutEntrySection ?: SettingsSection.Menu)
    }
    var logReturnSection by remember { mutableStateOf(SettingsSection.Menu) }
    var showLogLevelSheet by remember { mutableStateOf(false) }
    // 各列表页的多选状态：顶栏「多选」开关在本页 Scaffold 里，所以状态必须提到这里统一持有。
    // 用普通 map（非 snapshot）新建容器，避免在组合期写快照状态；Compose 状态在 ListSelectionState 内部。
    val listSelections = remember { mutableMapOf<SettingsSection, ListSelectionState>() }
    fun selectionFor(target: SettingsSection): ListSelectionState =
        listSelections.getOrPut(target) { ListSelectionState() }
    val sessionManagementViewModel: com.nox.feature.settings.presentation.SessionManagementViewModel? =
        if (section == SettingsSection.SessionManagement || section == SettingsSection.SessionDetail) {
            androidx.hilt.navigation.compose.hiltViewModel()
        } else null
    var editingProvider by remember { mutableStateOf<AIProviderConfig?>(null) }
    var showAddProviderSheet by remember { mutableStateOf(false) }
    var providerPresetPrefill by remember { mutableStateOf<ProviderPreset?>(null) }
    var showMcpDialog by remember { mutableStateOf(false) }
    var editingMcp by remember { mutableStateOf<McpServerEntry?>(null) }
    var showMcpAddSheet by remember { mutableStateOf(false) }
    var showMcpJsonImport by remember { mutableStateOf(false) }
    var mcpAddScope by remember { mutableStateOf(McpScope.PROJECT) }

    LaunchedEffect(onboardingStep) {
        when (onboardingStep) {
            OnboardingStep.CONFIG_PROVIDER -> {
                section = SettingsSection.Menu
            }
            OnboardingStep.PROVIDER_ADD -> {
                section = SettingsSection.Providers
            }
            OnboardingStep.PROVIDER_CONFIG_INFO -> {
                if (section != SettingsSection.ProviderEditor) {
                    val deepseek = providers.firstOrNull { it.name.contains("deepseek", ignoreCase = true) }
                        ?: providers.firstOrNull()
                    editingProvider = deepseek
                    if (deepseek == null && providerPresetPrefill == null) {
                        providerPresetPrefill = ProviderPreset(
                            id = "deepseek",
                            name = "DeepSeek",
                            type = "DEEPSEEK",
                            baseUrl = "https://api.deepseek.com",
                            models = emptyList<String>()
                        )
                    }
                    section = SettingsSection.ProviderEditor
                }
            }
            OnboardingStep.PROVIDER_FETCH_MODELS,
            OnboardingStep.SIMULATE_FETCH_DIALOG -> {
                if (section != SettingsSection.ProviderEditor) {
                    val deepseek = providers.firstOrNull { it.name.contains("deepseek", ignoreCase = true) }
                        ?: providers.firstOrNull()
                    editingProvider = deepseek
                    if (deepseek == null && providerPresetPrefill == null) {
                        providerPresetPrefill = ProviderPreset(
                            id = "deepseek",
                            name = "DeepSeek",
                            type = "DEEPSEEK",
                            baseUrl = "https://api.deepseek.com",
                            models = emptyList<String>()
                        )
                    }
                    section = SettingsSection.ProviderEditor
                }
            }
            else -> {}
        }
    }
    var selectedSkill by remember { mutableStateOf<SkillUiEntry?>(null) }
    var skillToDelete by remember { mutableStateOf<SkillUiEntry?>(null) }

    // 自定义提示词：编辑目标（新建/编辑/固定片段）+ 「重置」确认弹窗可见性
    var showResetPrompts by remember { mutableStateOf(false) }
    var promptEditTarget by remember { mutableStateOf<PromptEditTarget?>(null) }
    var selectedPrompt by remember { mutableStateOf<PromptFragment?>(null) }
    var showPromptsAnnouncement by remember { mutableStateOf(false) }
    // 编辑页返回目标：从详情进就回详情，从列表「+」进就回列表。
    var promptEditorReturn by remember { mutableStateOf(SettingsSection.Prompts) }
    // 技能编辑目标：null 表示新建一个；编辑现有技能时指向被编辑的条目。
    var editingSkill by remember { mutableStateOf<SkillUiEntry?>(null) }
    // 编辑页的返回目标：从详情页进就回详情页，从列表顶栏「＋」进就回列表。
    var skillEditorReturn by remember { mutableStateOf(SettingsSection.Skills) }
    // 保存后要在详情页展示的技能名：列表刷新是异步的，先记名字等刷新完再换快照。
    var pendingSkillName by remember { mutableStateOf<String?>(null) }
    // 「添加技能」底部弹层：选择作用域后走手动新建 / 文件导入 / 压缩包导入。
    var showSkillAddSheet by remember { mutableStateOf(false) }
    var skillImportScope by remember { mutableStateOf(SkillScope.GLOBAL) }
    // 技能文件 / 压缩包选择器：结果交给 ViewModel 读取并落盘到所选作用域。
    val skillFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importSkillFromMarkdown(uri, skillImportScope)
    }
    val skillZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importSkillsFromZip(uri, skillImportScope)
    }
    // 插件状态集中在 PluginsViewModel；这里只记录当前打开详情的对象。
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val pluginsViewModel: com.nox.feature.plugin.presentation.PluginsViewModel =
        androidx.hilt.navigation.compose.hiltViewModel()
    val plugins by pluginsViewModel.plugins.collectAsStateWithLifecycle()
    val pluginsLoaded by pluginsViewModel.loaded.collectAsStateWithLifecycle()
    // 被屏蔽的插件 id：只影响列表展示，不影响插件本身的加载状态。
    val pluginBlockedIds by pluginsViewModel.blockedPluginIds.collectAsStateWithLifecycle()
    val pluginsRefreshing by pluginsViewModel.refreshing.collectAsStateWithLifecycle()
    val pluginDependencyStates by pluginsViewModel.dependencyStates.collectAsStateWithLifecycle()
    val shizukuGrantedPluginIds by pluginsViewModel.shizukuGrantedPluginIds.collectAsStateWithLifecycle()
    val overlayGrantedPluginIds by pluginsViewModel.overlayGrantedPluginIds.collectAsStateWithLifecycle()
    val backupGrantedPluginIds by pluginsViewModel.backupGrantedPluginIds.collectAsStateWithLifecycle()
    val pluginShizukuState by pluginsViewModel.shizukuState.collectAsStateWithLifecycle()
    val pluginDevMode by pluginsViewModel.devMode.collectAsStateWithLifecycle()
    val pluginDevProjects by pluginsViewModel.devProjects.collectAsStateWithLifecycle()
    val pluginDevRefreshing by pluginsViewModel.devRefreshing.collectAsStateWithLifecycle()
    var selectedPluginId by remember { mutableStateOf<String?>(null) }
    var selectedStoreItem by remember {
        mutableStateOf<com.nox.feature.plugin.presentation.PluginStoreItem?>(null)
    }
    var selectedDevProject by remember {
        mutableStateOf<com.nox.feature.plugin.presentation.PluginDevProject?>(null)
    }
    var devProjectToDelete by remember {
        mutableStateOf<com.nox.feature.plugin.presentation.PluginDevProject?>(null)
    }
    val currentDevProject = pluginDevProjects.firstOrNull { it.dirName == selectedDevProject?.dirName }
        ?: selectedDevProject
    val selectedPlugin = plugins.firstOrNull { it.id == selectedPluginId }
    var showPluginSettingsSheet by remember { mutableStateOf(false) }
    var showPluginUninstallConfirm by remember { mutableStateOf(false) }
    val pluginIndexSourceText by pluginsViewModel.indexSourceText.collectAsStateWithLifecycle()
    val pluginDownloadMirror by pluginsViewModel.downloadMirror.collectAsStateWithLifecycle()
    // 抽屉「插件」区的可见性：用 EntryPoint 取单例，免得上层调用链逐层传参。
    val pluginDrawerAppContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val pluginDrawerVisibility = remember(pluginDrawerAppContext) {
        dagger.hilt.android.EntryPointAccessors
            .fromApplication(pluginDrawerAppContext, PluginDrawerVisibilityEntryPoint::class.java)
            .pluginDrawerVisibilityRepository()
    }
    // 导出/分享插件包需要 exporter 与 PluginManager（拿 installDirFor）
    val pluginDrawerExportDeps = remember(pluginDrawerAppContext) {
        dagger.hilt.android.EntryPointAccessors
            .fromApplication(
                pluginDrawerAppContext,
                com.nox.PluginDrawerEntryPoint::class.java
            )
    }

    // 导出待落盘的文件（用户还没选目录时暂存），以及目录选择器。
    var pendingExportStaging by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf<java.io.File?>(null)
    }
    val exportDirPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        val staging = pendingExportStaging
        pendingExportStaging = null
        if (uri == null || staging == null) {
            staging?.delete()
            return@rememberLauncherForActivityResult
        }
        // 持久化授权：重启后不用重选
        runCatching {
            pluginDrawerAppContext.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        pluginDrawerExportDeps.pluginPackageExporter().rememberDir(uri)
        scope.launch {
            val msg = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    pluginDrawerExportDeps.pluginPackageExporter().writeToChosenDir(staging, uri)
                }
            }.fold(
                onSuccess = { pluginDrawerAppContext.getString(R.string.plugins_export_done, it) },
                onFailure = {
                    pluginDrawerExportDeps.pluginPackageExporter().clearChosenDir()
                    pluginDrawerAppContext.getString(
                        R.string.plugins_export_failed_reason,
                        it.message ?: "unknown"
                    )
                }
            )
            android.widget.Toast.makeText(pluginDrawerAppContext, msg, android.widget.Toast.LENGTH_LONG).show()
        }
    }
    val hiddenPluginEntryKeys by pluginDrawerVisibility.hiddenKeysFlow
        .collectAsState(initial = emptySet())
    val pluginDrawerLanguageTag = com.nox.feature.plugin.presentation.currentLanguageTag()

    /**
     * 导出/分享已安装插件的安装包。
     *
     * 只打 `installed/<id>`，不含 `data/<id>` 里的用户数据。
     * 返回非 null 表示需要 Toast 给用户的提示（成功路径或错误原因）。
     */
    suspend fun exportInstalledPlugin(
        plugin: com.nox.feature.plugin.domain.InstalledPlugin,
        share: Boolean
    ): String? {
        val deps = pluginDrawerExportDeps
        val result = withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val version = plugin.manifest?.version?.toString() ?: plugin.record.version
                deps.pluginPackageExporter().export(
                    plugin.id,
                    version,
                    deps.pluginManager().installDirFor(plugin.id)
                )
            }
        }
        val staging = result.getOrNull()
            ?: return pluginDrawerAppContext.getString(
                R.string.plugins_export_failed_reason,
                result.exceptionOrNull()?.message ?: "unknown"
            )

        if (share) {
            // 不再走系统分享（ACTION_SEND）。
            //
            // 实测：同一个 zip 用系统「文件管理」分享给微信，微信同样报
            // 「获取资源失败」；而微信自己的「聊天 → + → 文件」可以正常发送。
            // 微信的 ShareImgUI 是给图片/视频/链接用的界面，application/*
            // 只是顺带注册，实际不处理 zip。QQ 同理。这是微信侧的行为，
            // 改我方 Intent 的参数无法绕过。
            //
            // 所以这里只负责把包放到公共下载目录，由用户自己从微信的文件
            // 选择器里挑——那条路是通的。
            val saved = runCatching { deps.pluginPackageExporter().publishToDefault(staging) }
                .getOrNull()
                ?: return pluginDrawerAppContext.getString(R.string.plugins_export_failed)
            return pluginDrawerAppContext.getString(
                R.string.plugins_exported_for_wechat,
                saved.absolutePath
            )
        }

        // 导出到本地：用户选过目录就直接写，没选过就交给调用方弹目录选择器。
        val chosen = deps.pluginPackageExporter().chosenDirUri()
        // 记忆里的目录可能已失去授权（用户在系统设置里撤销、换 SD 卡、重装应用，
        // 或历史版本曾用错误形式授权过）。直接写会抛 Permission Denial，
        // 与其让用户看到报错，不如当作「没选过」重新弹一次选择器。
        if (chosen == null || !deps.pluginPackageExporter().hasPersistedPermission(chosen)) {
            chosen?.let { deps.pluginPackageExporter().clearChosenDir() }
            pendingExportStaging = staging
            return PENDING_DIR_PICK
        }
        val written = withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { deps.pluginPackageExporter().writeToChosenDir(staging, chosen) }
        }
        return written.fold(
            onSuccess = { pluginDrawerAppContext.getString(R.string.plugins_export_done, it) },
            onFailure = {
                // 选的目录失效（卸载 SD 卡/撤销授权）：清掉记住的目录，提示重选
                staging.delete()
                deps.pluginPackageExporter().clearChosenDir()
                pluginDrawerAppContext.getString(
                    R.string.plugins_export_failed_reason,
                    it.message ?: "unknown"
                )
            }
        )
    }
    val pluginDrawerEntries = remember(plugins, pluginDrawerLanguageTag) {
        plugins.filter { it.isActive }
            .sortedBy { it.displayName(pluginDrawerLanguageTag) }
            .flatMap { plugin ->
                plugin.content.uiEntries.filter {
                    it.slot == com.nox.feature.plugin.domain.PluginUiSlots.DRAWER_FOOTER
                }
            }
    }

    /**
     * 导出已安装插件的安装包。只打 `installed/<id>`，不含 `data/<id>` 的用户数据。
     * 返回非 null 表示需要提示用户（错误信息）。
     */
    val exportInstalledPlugin: suspend (String, Boolean) -> String? = { pluginId, share ->
        val zip = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val plugin = plugins.firstOrNull { it.id == pluginId } ?: return@runCatching null
                val version = plugin.manifest?.version?.toString() ?: plugin.record.version
                pluginDrawerExportDeps.pluginPackageExporter().export(
                    pluginId,
                    version,
                    pluginDrawerExportDeps.pluginManager().installDirFor(pluginId)
                )
            }.getOrNull()
        }
        if (zip == null) {
            pluginDrawerAppContext.getString(R.string.plugins_export_failed)
        } else if (!share) {
            null
        } else {
            val saved = runCatching {
                pluginDrawerExportDeps.pluginPackageExporter().publishToDefault(zip)
            }.getOrNull()
            if (saved == null) pluginDrawerAppContext.getString(R.string.plugins_export_failed)
            else pluginDrawerAppContext.getString(
                R.string.plugins_exported_for_wechat,
                saved.absolutePath
            )
        }
    }
    val pluginZipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) pluginsViewModel.import(uri)
    }
    // 发布到插件商店：地址内置，用户只需选包；这里只留进度与结果状态。
    val publishUploader = remember {
        dagger.hilt.android.EntryPointAccessors.fromApplication(
            context.applicationContext,
            com.nox.feature.settings.presentation.component.PluginUploadEntryPoint::class.java
        ).pluginStoreUploader()
    }
    val publishPrep = remember {
        dagger.hilt.android.EntryPointAccessors.fromApplication(
            context.applicationContext,
            com.nox.feature.settings.presentation.component.PluginUploadEntryPoint::class.java
        ).publishPrep()
    }
    var showPluginPublishDialog by remember { mutableStateOf(false) }
    var publishing by remember { mutableStateOf(false) }
    var publishResult by remember { mutableStateOf("") }

    val publishLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            showPluginPublishDialog = true
            publishing = true
            publishResult = "正在读取插件包…"
            scope.launch {
                // 先解析包内清单并回显：让用户确认「包确实选上了、要发的是哪个插件」，
                // 再决定是否真的上传。
                val prepared = runCatching {
                    val cache = java.io.File(context.cacheDir, "publish").apply { mkdirs() }
                    val target = java.io.File(cache, "plugin-${System.currentTimeMillis()}.zip")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    } ?: error("读取插件包失败")
                    target to publishPrep.readMeta(target).getOrThrow()
                }

                val (file, meta) = prepared.getOrElse {
                    publishing = false
                    publishResult = "无法读取插件包：${it.message}"
                    return@launch
                }
                publishResult = "正在上传：${meta.name} v${meta.version}（${meta.id}）"

                if (!publishUploader.isConfigured()) {
                    publishing = false
                    publishResult = "这个版本还没有接入提交服务，暂时无法上传。"
                    return@launch
                }

                val outcome = runCatching { publishUploader.upload(file, meta) }.getOrNull()
                publishing = false
                publishResult = when {
                    outcome == null -> "上传失败"
                    outcome.ok -> buildString {
                        append(outcome.message)
                        outcome.detailUrl?.let { append("\n审核 PR：").append(it) }
                    }
                    else -> outcome.message
                }
            }
        }
    }
    val pluginLanguageTag = com.nox.feature.plugin.presentation.currentLanguageTag()
    var activePluginPage by remember {
        mutableStateOf<com.nox.feature.plugin.domain.PluginPage?>(null)
    }
    // 插件往设置分区插入的入口：只取启用且清单可读的插件，按名称排序保证顺序稳定。
    // 备份页「选择导出数据」组里的插件数据选项：这一槽位只接受动作入口。
    val backupDataPluginEntries = remember(plugins, pluginLanguageTag) {
        plugins.filter { it.isActive }
            .sortedBy { it.displayName(pluginLanguageTag) }
            .flatMap { plugin ->
                plugin.content.uiEntries
                    .filter { it.slot == com.nox.feature.plugin.domain.PluginUiSlots.BACKUP_DATA }
            }
    }
    val pluginPages = remember(plugins, pluginLanguageTag) {
        plugins.filter { it.isActive }
            .sortedBy { it.displayName(pluginLanguageTag) }
            .flatMap { plugin ->
                plugin.content.uiEntries.mapNotNull { entry ->
                    entry.page?.copy(pluginVersion = plugin.record.version)
                }
            }
    }
    var selectedSubAgent by remember { mutableStateOf<SubAgentUiEntry?>(null) }
    var subAgentToDelete by remember { mutableStateOf<SubAgentUiEntry?>(null) }
    // 子代理编辑目标：null 表示新建一个；编辑现有定义时指向被编辑的条目。
    var editingSubAgent by remember { mutableStateOf<SubAgentUiEntry?>(null) }
    // 编辑页的返回目标：从详情页进就回详情页，从列表顶栏「＋」进就回列表。
    var subAgentEditorReturn by remember { mutableStateOf(SettingsSection.SubAgents) }
    // 保存后要在详情页展示的子代理名：列表刷新是异步的，先记名字等刷新完再换快照。
    var pendingSubAgentName by remember { mutableStateOf<String?>(null) }
    // 子代理提示词 Markdown 解析缓存：与技能详情同理，避免重复解析卡顿
    val subAgentMarkdownCache = remember { MarkdownRenderCache() }
    // 技能正文 Markdown 解析缓存：详情页多次进入复用，避免重复解析卡顿
    val skillMarkdownCache = remember { MarkdownRenderCache() }
    var showContainerAddSheet by remember { mutableStateOf(false) }
    var showContainerAnnouncement by remember { mutableStateOf(false) }
    var showImageSourceSheet by remember { mutableStateOf(false) }
    var showThemeSheet by remember { mutableStateOf(false) }
    var showBackgroundSheet by remember { mutableStateOf(false) }
    var showChatBubbleSheet by remember { mutableStateOf(false) }
    var showPetOverlaySheet by remember { mutableStateOf(false) }
    var showLanguageSheet by remember { mutableStateOf(false) }
    var showResetTokenStats by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val expanded = maxWidth >= SettingsTwoPaneMinWidth

    // 返回目标：null 表示没有上一层，返回动作交还上层导航（退出设置页）。
    // 大屏左菜单常驻，一级分区页没有「上一层」——回菜单只会得到一个空占位。
    // 返回键与顶栏返回箭头共用这一份判定，不再各写一套（之前两处不一致，镜像下载页返回会直接跳回菜单）。
    val parentSection: SettingsSection? = when (section) {
        SettingsSection.Menu -> null
        SettingsSection.ProviderEditor -> SettingsSection.Providers
        SettingsSection.Log -> logReturnSection.takeUnless { expanded && it == SettingsSection.Menu }
        SettingsSection.SkillDetail -> SettingsSection.Skills
        SettingsSection.PromptEditor -> promptEditorReturn
        SettingsSection.PromptDetail -> SettingsSection.Prompts
        SettingsSection.SkillEditor -> skillEditorReturn
        SettingsSection.SubAgentDetail -> SettingsSection.SubAgents
        SettingsSection.SubAgentEditor -> subAgentEditorReturn
        SettingsSection.ContainerDownloads -> SettingsSection.Container
        // 插件子页回到插件列表，而不是一路退回设置首页。
        SettingsSection.PluginDetail -> SettingsSection.Plugins
        SettingsSection.PluginStoreDetail -> SettingsSection.Plugins
        SettingsSection.PluginDevDetail -> SettingsSection.Plugins
        else -> if (expanded || section == shortcutEntrySection) null else SettingsSection.Menu
    }

    // 有上一层时系统返回键先回上一层；没有则交还给上层导航。
    BackHandler(enabled = parentSection != null) {
        parentSection?.let { section = it }
    }

    // settingsViewModel 为 Activity 级共享实例，每次进入设置页重新扫描技能，反映磁盘增删改。
    LaunchedEffect(Unit) {
        viewModel.refreshSkills()
        viewModel.refreshSubAgents()
    }

    // 编辑保存后回详情页：等列表刷新出新快照再换，避免详情页停在保存前的旧值（改名时按新名找）。
    LaunchedEffect(skills, pendingSkillName) {
        val target = pendingSkillName ?: return@LaunchedEffect
        skills.firstOrNull { it.name.equals(target, ignoreCase = true) }?.let { fresh ->
            selectedSkill = fresh
            pendingSkillName = null
        }
    }

    // 编辑保存后回详情页：等列表刷新出新快照再换，避免详情页停在保存前的旧值（改名时按新名找）。
    LaunchedEffect(subAgents, pendingSubAgentName) {
        val target = pendingSubAgentName ?: return@LaunchedEffect
        subAgents.firstOrNull { it.name.equals(target, ignoreCase = true) }?.let { fresh ->
            selectedSubAgent = fresh
            pendingSubAgentName = null
        }
    }

    // 首次（或公告内容更新后）进入「容器与镜像」页自动弹出使用说明；哈希比对在 ViewModel 完成。
    LaunchedEffect(section, containerAnnouncementOutdated) {
        if (section == SettingsSection.Container && containerAnnouncementOutdated && containerAnnouncementText.isNotBlank()) {
            showContainerAnnouncement = true
        }
    }

    // 首次（或公告内容更新后）进入「提示词」页自动弹出使用说明公告；哈希比对在 ViewModel 完成。
    LaunchedEffect(section, promptsAnnouncementOutdated) {
        if (section == SettingsSection.Prompts && promptsAnnouncementOutdated && promptsAnnouncementText.isNotBlank()) {
            showPromptsAnnouncement = true
        }
    }

    // 菜单内容：窄窗当首页用，大屏当常驻左栏用，共用同一份。
    // 滚动位置必须提到 AnimatedContent 之外持有：菜单页作为分区分支被切走时会被 dispose，
    // 内部 rememberScrollState 一并丢弃，从二级页返回就跳回顶部。
    val menuScrollState = rememberScrollState()
    // 同理：一级 / 详情页整块内容切走后会被 AnimatedContent dispose，内部 rememberScrollState、
    // rememberLazyListState 一并丢失，从下一级页面返回就跳回顶部（供应商、技能、MCP 等所有列表都中招）。
    // 用 SaveableStateHolder 按分区名接住这些 rememberSaveable 状态；编辑类页面不走这一步
    // （它们在 AnimatedContent 里是独立分支），否则每次进编辑器会把上次的输入恢复出来。
    val sectionStateHolder = rememberSaveableStateHolder()
    val menuBody: @Composable () -> Unit = {
        SettingsMenu(
            scrollState = menuScrollState,
            themeMode = themeMode,
            themePresetId = themePresetId,
            dynamicColorEnabled = dynamicColorEnabled,
            terminalSettings = terminalSettings,
            currentLanguageDisplayName = currentLanguageDisplayName,
            backgroundImagePath = backgroundImagePath,
            backgroundAlpha = backgroundAlpha,
            chatBubbleStyle = chatBubbleStyle,
            onOpenThemeSheet = { showThemeSheet = true },
            onOpenTerminalSettingsSheet = { showTerminalSettingsSheet = true },
            onOpenBackgroundSheet = { showBackgroundSheet = true },
            onOpenChatBubbleSheet = { showChatBubbleSheet = true },
            onOpenLanguageSheet = { showLanguageSheet = true },
            onOpenManual = {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(USER_GUIDE_DOCS_URL))
                )
            },
            onRerunOnboarding = onRerunOnboarding,
            onOpen = {
                if (it == SettingsSection.Log) {
                    logReturnSection = SettingsSection.Menu
                    viewModel.refreshLogs(filterServerName = null)
                }
                section = it
            },
            pluginPages = pluginPages,
            pluginLanguageTag = pluginLanguageTag,
            onOpenPluginPage = { activePluginPage = it },
            pluginDataEntries = backupDataPluginEntries,
            onRunPluginDataEntry = { entry ->
                pluginsViewModel.runUiAction(
                    entry,
                    com.nox.feature.plugin.presentation.PluginEntryContext()
                ) { }
            }
        )
    }

    Row(modifier = Modifier.fillMaxSize()) {
        // 大屏：菜单常驻左栏，右栏只换详情，不再整页来回切。
        if (expanded) {
            Column(
                modifier = Modifier
                    .width(SettingsMenuWidth)
                    .fillMaxHeight()
                    .background(settingsPageBackground())
            ) {
                MiuixLargeTopBar(
                    title = stringResource(R.string.settings_title),
                    containerColor = settingsPageBackground(),
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                FeatherIcons.ArrowLeft,
                                contentDescription = stringResource(R.string.common_back),
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                )
                menuBody()
            }
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        // 过渡期间退场页会向左移出自身区域（sizeTransform 为 null 时 AnimatedContent 不裁剪），
        // 不夹住就会画到大屏左侧常驻菜单上。
        Box(modifier = Modifier.weight(1f).clipToBounds()) {
        // 分区切换走整页过渡（顶栏一起滑），而不是瞬切；方向按层级深度定：进更深一层从右来，返回从左来。
        AnimatedContent(
            targetState = section,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                val forward = targetState.depth() >= initialState.depth()
                // sizeTransform 必须给 null：新旧内容尺寸本就一样，默认的尺寸补间只会让容器裁剪拖影。
                ContentTransform(pageEnter(forward), pageExit(forward), sizeTransform = null)
            },
            label = "settings-section"
        ) { current ->
        when {
            // 这两页自带顶栏，不能嵌进下面的 Scaffold（会双层顶栏）：窄窗占整屏，大屏占右栏。
            current == SettingsSection.ProviderEditor -> ProviderEditorScreen(
                viewModel = viewModel,
                initialProvider = editingProvider,
                presetPrefill = providerPresetPrefill,
                initialTab = if (onboardingStep == OnboardingStep.PROVIDER_FETCH_MODELS || onboardingStep == OnboardingStep.SIMULATE_FETCH_DIALOG) 1 else 0,
                onboardingStep = onboardingStep,
                onOnboardingModelAdded = onOnboardingModelAdded,
                onOnboardingDismissFetchDialog = onOnboardingDismissFetchDialog,
                onNavigateBack = {
                    section = SettingsSection.Providers
                    providerPresetPrefill = null
                },
                onSave = { provider ->
                    viewModel.saveProvider(provider)
                }
            )

            current == SettingsSection.SkillEditor -> SkillEditorScreen(
                initial = editingSkill,
                saveState = skillSaveState,
                defaultScope = skillImportScope,
                onSave = { form, scope -> viewModel.saveSkill(form, scope, editingSkill?.name) },
                onSaved = { savedName ->
                    viewModel.clearSkillSaveState()
                    // 从详情页进来的改完回详情页，但得等新快照到位再展示
                    if (skillEditorReturn == SettingsSection.SkillDetail) {
                        pendingSkillName = savedName
                    }
                    section = skillEditorReturn
                },
                onNavigateBack = {
                    viewModel.clearSkillSaveState()
                    section = skillEditorReturn
                }
            )

            current == SettingsSection.SubAgentEditor -> SubAgentEditorScreen(
                initial = editingSubAgent,
                providers = providers,
                modelMetadata = modelMetadata,
                availableTools = remember { viewModel.availableToolNames() },
                saveState = subAgentSaveState,
                onLoadMetadata = { viewModel.loadAllModelMetadata() },
                onSave = { form, scope -> viewModel.saveSubAgent(form, scope, editingSubAgent?.name) },
                onSaved = { savedName ->
                    viewModel.clearSubAgentSaveState()
                    // 从详情页进来的改完回详情页，但得等新快照到位再展示
                    if (subAgentEditorReturn == SettingsSection.SubAgentDetail) {
                        pendingSubAgentName = savedName
                    }
                    section = subAgentEditorReturn
                },
                onNavigateBack = {
                    viewModel.clearSubAgentSaveState()
                    section = subAgentEditorReturn
                }
            )

            current == SettingsSection.PromptEditor -> {
                val promptsViewModel: com.nox.feature.settings.presentation.PromptsViewModel =
                    androidx.hilt.navigation.compose.hiltViewModel()
                val promptsState by promptsViewModel.state.collectAsStateWithLifecycle()
                val number = promptEditTarget?.number
                val fragment = number?.let { value -> promptsState.fragments.firstOrNull { it.number == value } }
                PromptEditorScreen(
                    isNew = number == null,
                    initialNumber = number ?: 0,
                    initialTitle = fragment?.title.orEmpty(),
                    initialDescription = fragment?.description.orEmpty(),
                    initialContent = fragment?.body.orEmpty(),
                    initialScope = fragment?.source ?: PromptFragmentSource.GLOBAL,
                    hasWorkspace = promptsState.hasWorkspace,
                    onSave = { savedNumber, title, scope, content ->
                        promptsViewModel.saveFragment(savedNumber, title, scope, content, previousNumber = number)
                        section = promptEditorReturn
                    },
                    onNavigateBack = { section = promptEditorReturn }
                )
            }

            current == SettingsSection.RemoteServers ->
                com.nox.feature.workspace.presentation.remote.RemoteServerScreen(
                    onNavigateBack = { section = SettingsSection.Menu }
                )

            current == SettingsSection.Backup ->
                BackupScreen(
                    viewModel = androidx.hilt.navigation.compose.hiltViewModel(),
                    onNavigateBack = { section = SettingsSection.Menu }
                )

            else -> {
            // 用分区名接住本页内部的滚动位置等 rememberSaveable 状态，返回时原样恢复（详见 sectionStateHolder）。
            // 详情页要带上条目身份：换成另一个技能 / 子代理 / 提示词进来，不能继承上一条的滚动位置。
            val stateKey: String = when (current) {
                SettingsSection.SkillDetail -> "SkillDetail:${selectedSkill?.name.orEmpty()}"
                SettingsSection.SubAgentDetail -> "SubAgentDetail:${selectedSubAgent?.name.orEmpty()}"
                SettingsSection.PromptDetail -> "PromptDetail:${selectedPrompt?.number ?: 0}"
                else -> current.name
            }
            sectionStateHolder.SaveableStateProvider(stateKey) {
            // 存储页的顶栏刷新按钮与页面内容要共用同一个 ViewModel，故在此分支创建；
            // 它的构造即触发一次全盘统计，不能提到 SettingsScreen 顶层（那样每次进设置页都会扫盘）。
            val storageViewModel: com.nox.feature.settings.presentation.StorageViewModel? =
                if (current == SettingsSection.Storage) androidx.hilt.navigation.compose.hiltViewModel() else null
            Scaffold(
        containerColor = settingsPageBackground(),
        topBar = {
            MiuixLargeTopBar(
                title = when {
                    current == SettingsSection.SkillDetail ->
                        selectedSkill?.name ?: stringResource(current.titleRes)
                    current == SettingsSection.SubAgentDetail ->
                        selectedSubAgent?.name ?: stringResource(current.titleRes)
                    // 大屏左栏顶部已经写着「设置」，右栏空态不再重复
                    expanded && current == SettingsSection.Menu -> ""
                    else -> stringResource(current.titleRes)
                },
                containerColor = settingsPageBackground(),
                navigationIcon = {
                    // 大屏一级分区页不给返回箭头：左栏菜单随时可切，退出设置的入口在左栏顶部。
                    if (!expanded || parentSection != null) {
                        IconButton(onClick = {
                            val parent = parentSection
                            if (parent != null) section = parent else onNavigateBack()
                        }) {
                            Icon(FeatherIcons.ArrowLeft, contentDescription = stringResource(R.string.common_back))
                        }
                    }
                },
                actions = {
                    when (current) {
                        SettingsSection.Providers -> {
                            if (providers.isNotEmpty()) {
                                SelectionToggleAction(selectionFor(SettingsSection.Providers))
                            }
                            IconButton(
                                onClick = {
                                    providerPresetPrefill = null
                                    showAddProviderSheet = true
                                },
                                modifier = Modifier.onboardingTarget(OnboardingStep.PROVIDER_ADD)
                            ) {
                                Icon(FeatherIcons.Plus, contentDescription = stringResource(R.string.settings_add_provider))
                            }
                        }
                        SettingsSection.Mcp -> {
                            if (mcpEntries.isNotEmpty()) {
                                SelectionToggleAction(selectionFor(SettingsSection.Mcp))
                            }
                            IconButton(onClick = { viewModel.reloadMcp() }) {
                                if (mcpReloading) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(
                                        FeatherIcons.RefreshCw,
                                        contentDescription = stringResource(R.string.settings_reconnect),
                                        tint = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            IconButton(onClick = { showMcpAddSheet = true }) {
                                Icon(
                                    FeatherIcons.Plus,
                                    contentDescription = stringResource(R.string.settings_add_mcp_server),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        SettingsSection.Container -> {
                            IconButton(onClick = { showContainerAnnouncement = true }) {
                                Icon(
                                    FeatherIcons.Info,
                                    contentDescription = stringResource(R.string.container_announcement_title),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            IconButton(onClick = { section = SettingsSection.ContainerDownloads }) {
                                Icon(
                                    FeatherIcons.Download,
                                    contentDescription = stringResource(R.string.container_download_image),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            IconButton(onClick = { showContainerAddSheet = true }) {
                                Icon(FeatherIcons.Plus, contentDescription = stringResource(R.string.container_add_image))
                            }
                        }
                        SettingsSection.ContainerDownloads -> {
                            if (downloadedImages.isNotEmpty()) {
                                SelectionToggleAction(selectionFor(SettingsSection.ContainerDownloads))
                            }
                            IconButton(onClick = { showImageSourceSheet = true }) {
                                Icon(
                                    FeatherIcons.Globe,
                                    contentDescription = stringResource(R.string.container_download_current_source_title),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        SettingsSection.Plugins -> {
                            IconButton(onClick = { showPluginSettingsSheet = true }) {
                                Icon(
                                    FeatherIcons.Settings,
                                    contentDescription = stringResource(R.string.plugins_settings_title),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            IconButton(onClick = {
                                publishResult = "选择要上传的插件包（.zip）"
                                showPluginPublishDialog = true
                            }) {
                                Icon(
                                    FeatherIcons.Upload,
                                    contentDescription = "上传到插件商店",
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            IconButton(onClick = {
                                pluginZipLauncher.launch(
                                    arrayOf(
                                        "application/zip",
                                        "application/octet-stream"
                                    )
                                )
                            }) {
                                Icon(
                                    FeatherIcons.Plus,
                                    contentDescription = stringResource(R.string.plugins_import),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        SettingsSection.PluginDetail -> selectedPlugin?.let {
                            IconButton(onClick = { showPluginUninstallConfirm = true }) {
                                Icon(
                                    FeatherIcons.Trash2,
                                    contentDescription = stringResource(R.string.plugins_uninstall),
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        SettingsSection.Skills -> {
                            if (skills.isNotEmpty()) {
                                SelectionToggleAction(selectionFor(SettingsSection.Skills))
                            }
                            IconButton(onClick = {
                                showSkillAddSheet = true
                            }) {
                                Icon(
                                    FeatherIcons.Plus,
                                    contentDescription = stringResource(R.string.skills_add),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        SettingsSection.SkillDetail -> selectedSkill?.let { entry ->
                            IconButton(onClick = {
                                editingSkill = entry
                                skillEditorReturn = SettingsSection.SkillDetail
                                section = SettingsSection.SkillEditor
                            }) {
                                Icon(
                                    FeatherIcons.Edit2,
                                    contentDescription = stringResource(R.string.skills_edit),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        SettingsSection.SubAgents -> {
                            if (subAgents.isNotEmpty()) {
                                SelectionToggleAction(selectionFor(SettingsSection.SubAgents))
                            }
                            IconButton(onClick = {
                                editingSubAgent = null
                                subAgentEditorReturn = SettingsSection.SubAgents
                                section = SettingsSection.SubAgentEditor
                            }) {
                                Icon(
                                    FeatherIcons.Plus,
                                    contentDescription = stringResource(R.string.subagent_add),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        SettingsSection.SubAgentDetail -> selectedSubAgent?.let { entry ->
                            IconButton(onClick = {
                                editingSubAgent = entry
                                subAgentEditorReturn = SettingsSection.SubAgentDetail
                                section = SettingsSection.SubAgentEditor
                            }) {
                                Icon(
                                    FeatherIcons.Edit2,
                                    contentDescription = stringResource(R.string.subagent_edit),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        SettingsSection.Log -> {
                            IconButton(onClick = { viewModel.refreshLogs() }) {
                                Icon(FeatherIcons.RefreshCw, contentDescription = stringResource(R.string.settings_refresh_logs))
                            }
                        }
                        SettingsSection.TokenStats -> {
                            IconButton(onClick = { showResetTokenStats = true }) {
                                Icon(
                                    FeatherIcons.Trash2,
                                    contentDescription = stringResource(R.string.settings_token_stats_reset),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        SettingsSection.Prompts -> {
                            // 多选：批量删除自定义提示词（本地/内置来源只读、不可勾选）。
                            // 片段全部来自只读层（如未自定义时的全「本地」）时置灰开关——进多选也无项可勾。
                            val promptsViewModel: com.nox.feature.settings.presentation.PromptsViewModel =
                                androidx.hilt.navigation.compose.hiltViewModel()
                            val promptsState by promptsViewModel.state.collectAsStateWithLifecycle()
                            SelectionToggleAction(
                                selectionFor(SettingsSection.Prompts),
                                enabled = promptsState.fragments.any { it.editable }
                            )
                            // 帮助入口只保留这一个：原来「+」弹层里的帮助项与它重复，弹层已去掉。
                            IconButton(onClick = { showPromptsAnnouncement = true }) {
                                Icon(
                                    FeatherIcons.Info,
                                    contentDescription = stringResource(R.string.prompts_help),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            // 重置：清空自定义提示词，各编号回落到内置（排在「+」左侧）。
                            IconButton(onClick = { showResetPrompts = true }) {
                                Icon(
                                    FeatherIcons.RotateCcw,
                                    contentDescription = stringResource(R.string.prompts_reset_custom),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            // 「+」直接进新建页，不再弹方式选择。
                            IconButton(onClick = {
                                promptEditTarget = PromptEditTarget(null)
                                promptEditorReturn = SettingsSection.Prompts
                                section = SettingsSection.PromptEditor
                            }) {
                                Icon(
                                    FeatherIcons.Plus,
                                    contentDescription = stringResource(R.string.prompts_add_prompt),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        SettingsSection.PromptDetail -> selectedPrompt?.let { fragment ->
                            IconButton(onClick = {
                                promptEditTarget = PromptEditTarget(fragment.number)
                                promptEditorReturn = SettingsSection.PromptDetail
                                section = SettingsSection.PromptEditor
                            }) {
                                Icon(
                                    FeatherIcons.Edit2,
                                    contentDescription = stringResource(R.string.subagent_edit),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        SettingsSection.Storage -> {
                            IconButton(onClick = { storageViewModel?.refresh() }) {
                                Icon(
                                    FeatherIcons.RefreshCw,
                                    contentDescription = stringResource(R.string.storage_refresh),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        else -> {}
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (current) {
                // 大屏菜单已常驻左栏，右栏在没选中分区时给个占位提示
                SettingsSection.Menu -> if (expanded) SettingsDetailPlaceholder() else menuBody()
                SettingsSection.General -> GeneralSettingsSection(
                    autoRemoveStaleModels = autoRemoveStaleModels,
                    onToggleAutoRemoveStaleModels = { viewModel.setAutoRemoveStaleModels(it) },
                    startupSessionMode = startupSessionMode,
                    onSelectStartupSessionMode = { viewModel.setStartupSessionMode(it) },
                    firstByteTimeoutSec = firstByteTimeoutSec,
                    onSetFirstByteTimeoutSec = { viewModel.setFirstByteTimeoutSec(it) },
                    streamIdleTimeoutSec = streamIdleTimeoutSec,
                    onSetStreamIdleTimeoutSec = { viewModel.setStreamIdleTimeoutSec(it) },
                    maxNetworkRetries = maxNetworkRetries,
                    onSetMaxNetworkRetries = { viewModel.setMaxNetworkRetries(it) },
                    enterToSend = enterToSend,
                    onToggleEnterToSend = { viewModel.setEnterToSend(it) },
                    autoExpandReasoning = autoExpandReasoning,
                    onToggleAutoExpandReasoning = { viewModel.setAutoExpandReasoning(it) },
                    compactionThresholdPercent = compactionThresholdPercent,
                    onSetCompactionThresholdPercent = { viewModel.setCompactionThresholdPercent(it) },
                    sendFileMaxSizeMb = sendFileMaxSizeMb,
                    onSetSendFileMaxSizeMb = { viewModel.setSendFileMaxSizeMb(it) },
                    goalMaxTurns = goalMaxTurns,
                    onSetGoalMaxTurns = { viewModel.setGoalMaxTurns(it) },
                    goalMaxTokens = goalMaxTokens,
                    onSetGoalMaxTokens = { viewModel.setGoalMaxTokens(it) },
                    deleteExternalWorkspaceSessions = deleteExternalWorkspaceSessions,
                    onToggleDeleteExternalWorkspaceSessions = { viewModel.setDeleteExternalWorkspaceSessions(it) }
                )
                SettingsSection.Providers -> ProvidersSection(
                    providers = providers,
                    selection = selectionFor(SettingsSection.Providers),
                    onEdit = {
                        editingProvider = it
                        section = SettingsSection.ProviderEditor
                    },
                    onDelete = { viewModel.deleteProvider(it.id) },
                    onReorder = { fromIndex, toIndex ->
                        viewModel.reorderProviders(fromIndex, toIndex)
                    },
                    onBatchDelete = { ids -> viewModel.deleteProviders(ids) },
                    onBatchSetEnabled = { ids, enabled -> viewModel.setProvidersEnabled(ids, enabled) }
                )
                SettingsSection.DefaultModels -> DefaultModelsSection(
                    providers = providers,
                    visionProviderId = visionProviderId,
                    visionModel = visionModel,
                    compactionProviderId = compactionProviderId,
                    compactionModel = compactionModel,
                    titleProviderId = titleProviderId,
                    titleModel = titleModel,
                    imageGenProviderId = imageGenProviderId,
                    imageGenModel = imageGenModel,
                    subagentTierSelections = subagentTierSelections,
                    modelMetadata = modelMetadata,
                    onLoadMetadata = { viewModel.loadAllModelMetadata() },
                    onSelectVisionModel = { pid, m -> viewModel.setVisionModel(pid, m) },
                    onClearVisionModel = { viewModel.clearVisionModel() },
                    onSelectCompactionModel = { pid, m -> viewModel.setCompactionModel(pid, m) },
                    onClearCompactionModel = { viewModel.clearCompactionModel() },
                    onSelectTitleModel = { pid, m -> viewModel.setTitleModel(pid, m) },
                    onClearTitleModel = { viewModel.clearTitleModel() },
                    onSelectImageGenModel = { pid, m -> viewModel.setImageGenModel(pid, m) },
                    onClearImageGenModel = { viewModel.clearImageGenModel() },
                    onSelectSubagentTierModel = { tier, pid, m -> viewModel.setSubagentTierModel(tier, pid, m) },
                    onClearSubagentTierModel = { tier -> viewModel.clearSubagentTier(tier) }
                )
                SettingsSection.Mcp -> McpSection(
                    entries = mcpEntries,
                    statuses = mcpStatuses,
                    reloading = mcpReloading,
                    selection = selectionFor(SettingsSection.Mcp),
                    onReload = { viewModel.reloadMcp() },
                    onToggle = { name, enabled, scope -> viewModel.setMcpServerEnabled(name, enabled, scope) },
                    onEdit = {
                        editingMcp = it
                        showMcpDialog = true
                    },
                    onDelete = { name, scope -> viewModel.deleteMcpServer(name, scope) },
                    onBatchDelete = { targets -> viewModel.deleteMcpServers(targets) },
                    onBatchSetEnabled = { targets, enabled -> viewModel.setMcpServersEnabled(targets, enabled) },
                    onBatchReconnect = { names -> viewModel.reconnectMcpServers(names) }
                )
                SettingsSection.Skills -> SkillsSection(
                    projectName = currentProjectName,
                    entries = skills,
                    selection = selectionFor(SettingsSection.Skills),
                    deletingInProgress = skillDeleting.isNotEmpty(),
                    onDelete = { skillToDelete = it },
                    onOpenDetail = {
                        selectionFor(SettingsSection.Skills).exit()
                        selectedSkill = it
                        section = SettingsSection.SkillDetail
                    },
                    onBatchDelete = { targets ->
                        viewModel.deleteSkills(targets.map { it.name to it.scope })
                    },
                    onBatchSetEnabled = { targets, enabled ->
                        viewModel.setSkillsEnabled(targets.map { it.name to it.scope }, enabled)
                    }
                )
                SettingsSection.Roles -> {
                    val rolesViewModel: RolesViewModel =
                        androidx.hilt.navigation.compose.hiltViewModel()
                    val rolesState by rolesViewModel.state.collectAsStateWithLifecycle()
                    val pendingCrop by rolesViewModel.pendingCrop.collectAsStateWithLifecycle()
                    RolesSection(
                        state = rolesState,
                        pendingCrop = pendingCrop,
                        onSelect = rolesViewModel::select,
                        onCreate = rolesViewModel::create,
                        onSave = rolesViewModel::save,
                        onDelete = rolesViewModel::delete,
                        onPickAvatar = rolesViewModel::pickAvatar,
                        onCancelCrop = rolesViewModel::cancelCrop,
                        onCommitCrop = rolesViewModel::commitAvatar,
                        onRemoveAvatar = rolesViewModel::removeAvatar
                    )
                }
                SettingsSection.Memory -> {
                    val memoryViewModel: MemoryViewModel =
                        androidx.hilt.navigation.compose.hiltViewModel()
                    MemorySection(viewModel = memoryViewModel)
                }
                SettingsSection.Prompts -> {
                    val promptsViewModel: com.nox.feature.settings.presentation.PromptsViewModel =
                        androidx.hilt.navigation.compose.hiltViewModel()
                    val promptsState by promptsViewModel.state.collectAsStateWithLifecycle()
                    LaunchedEffect(Unit) { promptsViewModel.refresh() }
                    PromptsSection(
                        state = promptsState,
                        selection = selectionFor(SettingsSection.Prompts),
                        onOpenFragment = { fragment ->
                            selectionFor(SettingsSection.Prompts).exit()
                            selectedPrompt = fragment
                            section = SettingsSection.PromptDetail
                        },
                        onDeleteFragment = promptsViewModel::deleteFragment,
                        onReorder = promptsViewModel::reorderFragments,
                        onBatchDeleteFragments = promptsViewModel::deleteFragments,
                        disabledNumbers = promptsState.disabledNumbers,
                        onToggleFragment = promptsViewModel::setFragmentEnabled
                    )
                    if (showResetPrompts) {
                        AlertDialog(
                            onDismissRequest = { showResetPrompts = false },
                            title = { Text(stringResource(R.string.prompts_reset_custom)) },
                            text = { Text(stringResource(R.string.prompts_reset_confirm)) },
                            confirmButton = {
                                TextButton(onClick = {
                                    promptsViewModel.resetCustomFragments()
                                    showResetPrompts = false
                                }) { Text(stringResource(R.string.common_reset)) }
                            },
                            dismissButton = {
                                TextButton(onClick = { showResetPrompts = false }) {
                                    Text(stringResource(R.string.common_cancel))
                                }
                            }
                        )
                    }
                }
                SettingsSection.PromptDetail -> {
                    val promptsViewModel: com.nox.feature.settings.presentation.PromptsViewModel =
                        androidx.hilt.navigation.compose.hiltViewModel()
                    val promptsState by promptsViewModel.state.collectAsStateWithLifecycle()
                    selectedPrompt?.let { sel ->
                        promptsState.fragments.firstOrNull { it.number == sel.number }?.let { fragment ->
                            PromptDetailSection(fragment = fragment)
                        }
                    }
                }
                SettingsSection.PromptEditor -> Unit
                SettingsSection.SkillDetail -> selectedSkill?.let { entry ->
                    SkillDetailSection(
                        entry = entry,
                        cache = skillMarkdownCache,
                        onToggle = { enabled ->
                            viewModel.setSkillEnabled(entry.name, enabled, entry.scope)
                            // 同步更新详情页快照，开关立即响应
                            selectedSkill = selectedSkill?.copy(disabled = !enabled)
                        }
                    )
                }
                SettingsSection.Plugins -> com.nox.feature.plugin.presentation.PluginsSection(
                    plugins = plugins,
                    loaded = pluginsLoaded,
                    devMode = pluginDevMode,
                    devProjects = pluginDevProjects,
                    devRootPath = pluginsViewModel.devRootPath,
                    refreshing = pluginsRefreshing,
                    devRefreshing = pluginDevRefreshing,
                    onRefresh = pluginsViewModel::refresh,
                    onRefreshDevProjects = pluginsViewModel::refreshDevProjects,
                    onOpenDevDetail = {
                        selectedDevProject = it
                        section = SettingsSection.PluginDevDetail
                    },
                    onSetDevEnabled = { project, enabled ->
                        val installed = plugins.firstOrNull { it.id == project.pluginId }
                        when {
                            installed != null -> if (installed.status ==
                                com.nox.feature.plugin.domain.PluginStatus.OK
                            ) {
                                pluginsViewModel.setEnabled(installed.id, enabled)
                            }

                            enabled && project.error == null ->
                                pluginsViewModel.installDevProject(project)
                        }
                    },
                    onDeleteDevProject = { project ->
                        devProjectToDelete = project
                    },
                    onOpenDetail = {
                        selectedPluginId = it.id
                        section = SettingsSection.PluginDetail
                    },
                    onToggleEnabled = { plugin, enabled ->
                        pluginsViewModel.setEnabled(plugin.id, enabled)
                    },
                    onShowStorePreview = pluginsViewModel::showPreview,
                    onExportPackage = { plugin, share ->
                        scope.launch {
                            val msg = exportInstalledPlugin(plugin, share)
                            if (msg == PENDING_DIR_PICK) {
                                // 还没选过导出目录：拉起 SAF 目录选择器，选完记住
                                exportDirPicker.launch(null)
                            } else if (msg != null) {
                                // LENGTH_LONG：导出成功时要展示完整保存路径，
                                // SHORT（2 秒）根本读不完，用户只会看到一闪而过。
                                android.widget.Toast.makeText(
                                    pluginDrawerAppContext,
                                    msg,
                                    android.widget.Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    onOpenStoreDetail = {
                        selectedStoreItem = it
                        section = SettingsSection.PluginStoreDetail
                    },
                    blockedIds = pluginBlockedIds,
                    onSetBlocked = { plugin, blocked ->
                        pluginsViewModel.setPluginBlocked(plugin.id, blocked)
                        android.widget.Toast.makeText(
                            pluginDrawerAppContext,
                            pluginDrawerAppContext.getString(
                                if (blocked) R.string.plugin_blocked_toast
                                else R.string.plugin_unblocked_toast,
                                plugin.displayName(pluginDrawerLanguageTag)
                            ),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    },
                    onSetBlockedPluginId = { pluginId, blocked ->
                        pluginsViewModel.setPluginBlocked(pluginId, blocked)
                        // 商店里的条目可能没装，查不到 InstalledPlugin 时退回用 id 当名字
                        val name = plugins.firstOrNull { it.id == pluginId }
                            ?.displayName(pluginDrawerLanguageTag) ?: pluginId
                        android.widget.Toast.makeText(
                            pluginDrawerAppContext,
                            pluginDrawerAppContext.getString(
                                if (blocked) R.string.plugin_blocked_toast
                                else R.string.plugin_unblocked_toast,
                                name
                            ),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    },
                )
                SettingsSection.PluginDetail -> selectedPlugin?.let { plugin ->
                    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
                    com.nox.feature.plugin.presentation.PluginDetailSection(
                        plugin = plugin,
                        onToggleEnabled = { pluginsViewModel.setEnabled(plugin.id, it) },
                        bridgeFactory = { page, post, onClosePage ->
                            pluginsViewModel.createWebBridge(
                                page = page,
                                pluginVersion = page.pluginVersion,
                                languageTag = pluginLanguageTag,
                                theme = { if (isDark) "dark" else "light" },
                                onClosePage = onClosePage,
                                post = post
                            )
                        },
                        onClosePage = { section = SettingsSection.Plugins },
                        dependencyState = pluginDependencyStates[plugin.id],
                        onPrepareDependencies = { pluginsViewModel.prepareDependencies(plugin.id) },
                        shizukuGranted = plugin.id in shizukuGrantedPluginIds,
                        shizukuState = pluginShizukuState,
                        onSetShizukuGranted = { pluginsViewModel.setShizukuGranted(plugin, it) },
                        overlayGranted = plugin.id in overlayGrantedPluginIds,
                        onSetOverlayGranted = { pluginsViewModel.setOverlayGranted(plugin, it) },
                        backupGranted = plugin.id in backupGrantedPluginIds,
                        onSetBackupGranted = { pluginsViewModel.setBackupGranted(plugin, it) }
                    )
                }
                SettingsSection.PluginStoreDetail -> selectedStoreItem?.let { item ->
                    com.nox.feature.plugin.presentation.PluginStoreDetailSection(
                        item = item,
                        onShowPreview = pluginsViewModel::showPreview
                    )
                }
                SettingsSection.PluginDevDetail -> currentDevProject?.let { project ->
                    com.nox.feature.plugin.presentation.PluginDevDetailSection(
                        project = project,
                        plugins = plugins,
                        devRootPath = pluginsViewModel.devRootPath,
                        onInstall = { pluginsViewModel.installDevProject(project) }
                    )
                }
                SettingsSection.SubAgents -> SubAgentsSection(
                    projectName = currentProjectName,
                    entries = subAgents,
                    selection = selectionFor(SettingsSection.SubAgents),
                    deletingInProgress = subAgentDeleting.isNotEmpty(),
                    onDelete = { subAgentToDelete = it },
                    onOpenDetail = {
                        selectionFor(SettingsSection.SubAgents).exit()
                        selectedSubAgent = it
                        section = SettingsSection.SubAgentDetail
                    },
                    onBatchDelete = { targets ->
                        viewModel.deleteSubAgents(targets.map { it.name to it.scope })
                    },
                    onBatchSetEnabled = { targets, enabled ->
                        viewModel.setSubAgentsEnabled(targets.map { it.name to it.scope }, enabled)
                    }
                )
                SettingsSection.SubAgentDetail -> selectedSubAgent?.let { entry ->
                    SubAgentDetailSection(
                        entry = entry,
                        cache = subAgentMarkdownCache,
                        onToggle = { enabled ->
                            viewModel.setSubAgentEnabled(entry.name, enabled, entry.scope)
                            // 同步更新详情页快照，开关立即响应
                            selectedSubAgent = selectedSubAgent?.copy(disabled = !enabled)
                        }
                    )
                }
                SettingsSection.Container -> ContainerSection(
                    profiles = containerProfiles,
                    activeProfileId = activeProfileId,
                    defaultContainerId = defaultContainerId,
                    osMap = containerOsMap,
                    showAddSheetExternal = showContainerAddSheet,
                    onDismissAddSheet = { showContainerAddSheet = false },
                    onSelect = { viewModel.setActiveContainerProfile(it) },
                    onSetDefaultContainer = { viewModel.setDefaultContainerId(it) },
                    onSaveCustom = { viewModel.saveCustomContainerProfile(it) },
                    onEditCustom = { viewModel.editCustomContainerProfile(it) },
                    onDeleteProfile = { viewModel.deleteContainerProfile(it) },
                    onSwitchConfirmed = onStopAllAndCloseTerminal,
                    onResetProfile = { profile ->
                        // 重置与切换容器同等破坏性：rootfs 整体删掉，AI 会话与终端标签必须全部停掉，
                        // 否则它们会继续读写正在被删的目录。
                        onStopAllAndCloseTerminal()
                        viewModel.resetContainer(profile)
                    },
                    resetState = containerReset,
                    remoteConnections = remoteConnections,
                    onReorder = { fromIndex, toIndex ->
                        viewModel.reorderContainerProfiles(fromIndex, toIndex)
                    }
                )
                SettingsSection.ContainerDownloads -> ContainerImageDownloadSection(
                    catalog = imageCatalog,
                    imageVersions = imageVersions,
                    state = imageDownload,
                    downloadedImages = downloadedImages,
                    sourceUnavailableIds = sourceUnavailableIds,
                    selectedSourceName = viewModel.sourceDisplayName(selectedImageSource, languageTag),
                    selection = selectionFor(SettingsSection.ContainerDownloads),
                    onDownload = { entry -> viewModel.startContainerImageDownload(entry, selectedImageSource) },
                    onCancel = { viewModel.cancelContainerImageDownload() },
                    onImport = { entryId, fileUri -> viewModel.importDownloadedImage(entryId, fileUri) },
                    onDelete = { entryId -> viewModel.deleteDownloadedImage(entryId) },
                    onBatchDelete = { ids -> viewModel.deleteDownloadedImages(ids) }
                )
                SettingsSection.Proxy -> ProxySection(
                    config = proxyConfig,
                    testState = proxyTestState,
                    onTestProxy = viewModel::testProxy,
                    onSetEnabled = viewModel::setProxyEnabled,
                    onSetType = viewModel::setProxyType,
                    onSetHost = viewModel::setProxyHost,
                    onSetPort = viewModel::setProxyPort,
                    onSetUsername = viewModel::setProxyUsername,
                    onSetPassword = viewModel::setProxyPassword,
                    onSetNoProxy = viewModel::setProxyNoProxy
                )
                SettingsSection.Log -> LogSection(
                    current = logLevel,
                    onOpenLevelSheet = { showLogLevelSheet = true },
                    state = logViewerState,
                    onSelectSource = { viewModel.selectLogSource(it) },
                    onSelectFile = { viewModel.selectLogFile(it) },
                    onDeleteFile = { viewModel.deleteLogFile(it) },
                    onSelectLevelFilter = { viewModel.setLogLevelFilter(it) },
                    onSelectTagFilter = { viewModel.setLogTagFilter(it) },
                    onClearMcpFilter = { viewModel.refreshLogs(filterServerName = null) },
                    onLoadEarlier = { viewModel.loadEarlierLogs() },
                    onLoadAiDetail = { viewModel.loadAiBlockDetail(it) },
                    onRefresh = { viewModel.refreshLogs(silent = true) }
                )
                SettingsSection.Permissions -> PermissionsSection(
                    projectName = currentProjectName,
                    projectRules = projectRules,
                    globalRules = globalRules,
                    disableSafetyInterception = disableSafetyInterception,
                    onToggleSafetyInterception = { viewModel.setDisableSafetyInterception(it) },
                    onDeleteProject = { viewModel.deleteProjectRule(it) },
                    onPromote = { viewModel.promoteRuleToGlobal(it) },
                    onDeleteGlobal = { viewModel.deleteGlobalRule(it) },
                    onAllowAll = { viewModel.allowAllTools() },
                    onDisallowAll = { viewModel.disallowAllTools() }
                )
                SettingsSection.PermissionHealth -> {
                    PermissionHealthScreen(
                        onBack = onNavigateBack,
                    )
                }
                SettingsSection.AppPermissions -> {
                    val shizukuViewModel: ShizukuViewModel =
                        androidx.hilt.navigation.compose.hiltViewModel()
                    val shizukuState by shizukuViewModel.state.collectAsStateWithLifecycle()
                    // 悬浮窗开关默认为开：进入权限页时若已授权，自动拉起服务。
                    androidx.compose.runtime.LaunchedEffect(petOverlayEnabled) {
                        if (petOverlayEnabled && android.provider.Settings.canDrawOverlays(context)) {
                            PetOverlayService.start(context)
                        }
                    }
                    AppPermissionsSection(
                        shizukuState = shizukuState,
                        onRequestShizukuPermission = { shizukuViewModel.requestPermission() },
                        onOpenShizuku = { shizukuViewModel.openShizukuApp() },
                        onRefreshShizuku = { shizukuViewModel.refresh() },
                        onOpenPetOverlay = { showPetOverlaySheet = true }
                    )

                    // 无障碍保活：排在权限页末尾，因为它依赖「无障碍服务是否开着」这个前提，
                    // 上面那一组讲的是怎么开，这里讲开了之后怎么不掉。
                    val a11yGuardViewModel: AccessibilityGuardViewModel =
                        androidx.hilt.navigation.compose.hiltViewModel()
                    val a11yStatus by a11yGuardViewModel.status.collectAsStateWithLifecycle()
                    val a11yKeepEnabled by a11yGuardViewModel.keepEnabled.collectAsStateWithLifecycle()

                    // 从系统设置页返回时刷一次：用户可能刚手动开启了服务。
                    LifecycleResumeEffect(Unit) {
                        a11yGuardViewModel.refresh()
                        onPauseOrDispose { }
                    }

                    AccessibilityGuardSection(
                        status = a11yStatus,
                        enabled = a11yKeepEnabled,
                        onEnabledChange = { a11yGuardViewModel.setKeepEnabled(it) },
                        onOpenSystemSettings = { a11yGuardViewModel.openSystemSettings() },
                    )
                }
                SettingsSection.BackgroundRun -> BackgroundRunSection(
                    keepaliveEnabled = keepaliveEnabled,
                    onToggleKeepalive = { viewModel.setKeepaliveEnabled(it) },
                    screenOnEnabled = screenOnEnabled,
                    onToggleScreenOn = { viewModel.setScreenOnEnabled(it) },
                    agentSoundEnabled = agentSoundEnabled,
                    onToggleAgentSound = { viewModel.setAgentSoundEnabled(it) },
                    liveNotificationEnabled = liveNotificationEnabled,
                    onToggleLiveNotification = { viewModel.setLiveNotificationEnabled(it) },
                    approvalNotificationEnabled = approvalNotificationEnabled,
                    onToggleApprovalNotification = { viewModel.setApprovalNotificationEnabled(it) }
                )
                SettingsSection.TokenStats -> TokenStatsSection(
                    state = tokenStats,
                    onSelectPeriod = { viewModel.setTokenStatsPeriod(it) },
                    onSelectPage = { viewModel.setTokenStatsPage(it) },
                    onSelectProviderPage = { viewModel.setProviderStatsPage(it) },
                    onSelectModelPage = { viewModel.setModelStatsPage(it) },
                    onSelectFilterProvider = { viewModel.setFilterProviderId(it) },
                    onSelectFilterModel = { viewModel.setFilterModel(it) },
                    onClearFilters = { viewModel.clearTokenStatsFilters() }
                )
                SettingsSection.Storage -> storageViewModel?.let { StorageSectionHost(viewModel = it) }
                SettingsSection.SessionManagement -> sessionManagementViewModel?.let { vm ->
                    SessionManagementSectionHost(
                        viewModel = vm,
                        selection = selectionFor(SettingsSection.SessionManagement),
                        onOpenDetail = { section = SettingsSection.SessionDetail },
                        onOpenInChat = onOpenSessionInWorkspace,
                        onFollowMovedSession = onFollowMovedSession,
                        onStopAllAndCloseTerminal = onStopAllAndCloseTerminal,
                        onSessionsMutated = onSessionsMutated
                    )
                }
                SettingsSection.SessionDetail -> sessionManagementViewModel?.let { vm ->
                    SessionDetailSectionHost(
                        viewModel = vm,
                        onOpenInChat = onOpenSessionInWorkspace,
                        onFollowMovedSession = onFollowMovedSession,
                        onStopAllAndCloseTerminal = onStopAllAndCloseTerminal,
                        onSessionsMutated = onSessionsMutated,
                        onDeletedNavigateBack = { section = SettingsSection.SessionManagement }
                    )
                }
                SettingsSection.ProviderEditor -> {} // 已在上方 early return 处理
                SettingsSection.SkillEditor -> {} // 已在上方 early return 处理
                SettingsSection.SubAgentEditor -> {} // 已在上方 early return 处理
                SettingsSection.RemoteServers -> {} // 已在上方 early return 处理
                SettingsSection.Backup -> {} // 已在上方 early return 处理
                SettingsSection.LegacyMigration -> {
                    val migrationViewModel: LegacyMigrationViewModel =
                        androidx.hilt.navigation.compose.hiltViewModel()
                    val migrationState by migrationViewModel.state.collectAsStateWithLifecycle()
                    var showMigrationConfirm by remember { mutableStateOf(false) }

                    // 进页时只做只读检查，不自动迁移。
                    LaunchedEffect(Unit) { migrationViewModel.inspect() }

                    LegacyMigrationSection(
                        state = migrationState,
                        onInspect = migrationViewModel::inspect,
                        onMigrate = { showMigrationConfirm = true },
                        onDismissResult = migrationViewModel::dismissLastResult,
                        onToggleRootfs = migrationViewModel::setIncludeRootfs,
                        onToggleRenameWorkDir = migrationViewModel::setRenameWorkDir,
                        onRepairWorkDir = migrationViewModel::repairWorkDir
                    )
                    if (showMigrationConfirm) {
                        LegacyMigrationConfirmDialog(
                            onConfirm = {
                                showMigrationConfirm = false
                                migrationViewModel.migrate()
                            },
                            onDismiss = { showMigrationConfirm = false }
                        )
                    }
                }
                SettingsSection.About -> {
                    // 进入关于页即拉一次更新日志；失败保持空列表，不打断页面。
                    LaunchedEffect(Unit) { viewModel.loadReleaseNotes() }
                    AboutSection(
                    updateCheckEnabled = updateCheckEnabled,
                    updateCheckChannel = updateCheckChannel,
                    updateCheckMirror = updateCheckMirror,
                    onToggleUpdateCheck = { viewModel.setUpdateCheckEnabled(it) },
                    onSelectChannel = { viewModel.setUpdateCheckChannel(it) },
                    onSelectMirror = { viewModel.setUpdateCheckMirror(it) },
                    onCheckUpdate = { viewModel.checkUpdate(manual = true) },
                    releaseNotes = releaseNotes,
                    releaseNotesLoading = releaseNotesLoading
                    )
                }
            }
        }
    }
        } // SaveableStateProvider 结束
        } // else 分支结束（storageViewModel 作用域）
        } // 详情区 when 结束
        } // AnimatedContent 结束
        } // 右栏结束
    } // Row 结束

    if (showMcpAddSheet) {
        McpAddSheet(
            scope = mcpAddScope,
            onScopeChange = { mcpAddScope = it },
            onManual = {
                showMcpAddSheet = false
                editingMcp = null
                showMcpDialog = true
            },
            onImportJson = {
                showMcpAddSheet = false
                showMcpJsonImport = true
            },
            onDismiss = { showMcpAddSheet = false }
        )
    }

    if (showMcpJsonImport) {
        LaunchedEffect(mcpImportState.importedCount) {
            if (mcpImportState.importedCount != null) {
                showMcpJsonImport = false
                viewModel.clearMcpImportState()
            }
        }
        McpJsonImportDialog(
            inProgress = mcpImportState.inProgress,
            error = mcpImportState.error,
            onDismiss = {
                showMcpJsonImport = false
                viewModel.clearMcpImportState()
            },
            onConfirm = { json -> viewModel.importMcpServersFromJson(json, mcpAddScope) }
        )
    }

    if (showMcpDialog) {
        McpServerEditDialog(
            initial = editingMcp?.server,
            initialScope = editingMcp?.scope,
            tools = viewModel.getMcpServerTools(editingMcp?.server?.name),
            authState = mcpAuthState,
            needsAuth = mcpStatuses.firstOrNull { it.name == editingMcp?.server?.name }
                ?.state == McpServerStatus.State.NEEDS_AUTH,
            connected = mcpStatuses.firstOrNull { it.name == editingMcp?.server?.name }
                ?.state == McpServerStatus.State.CONNECTED,
            onRefreshTools = { editingMcp?.let { viewModel.reloadMcpServer(it.server.name) } },
            onOpenLogs = editingMcp?.let { existing ->
                {
                    showMcpDialog = false
                    logReturnSection = SettingsSection.Mcp
                    viewModel.refreshLogs(filterServerName = existing.server.name)
                    section = SettingsSection.Log
                }
            },
            onAuthorize = { config, scope ->
                viewModel.saveAndAuthorizeMcpServer(editingMcp?.server?.name, editingMcp?.scope, config, scope)
            },
            onLogout = { viewModel.logoutMcpServer(it) },
            onCancel = { viewModel.cancelMcpAuthorize(it) },
            onDismiss = {
                showMcpDialog = false
                viewModel.clearMcpAuthState()
            },
            onSave = { config, scope ->
                viewModel.upsertMcpServer(editingMcp?.server?.name, editingMcp?.scope, config, scope)
                showMcpDialog = false
            }
        )
    }

    if (showAddProviderSheet) {
        ProviderPresetSheet(
            onDismiss = { showAddProviderSheet = false },
            onSelectCustom = {
                showAddProviderSheet = false
                editingProvider = null
                providerPresetPrefill = null
                section = SettingsSection.ProviderEditor
            },
            onSelectOfficial = { preset ->
                showAddProviderSheet = false
                editingProvider = null
                providerPresetPrefill = preset
                section = SettingsSection.ProviderEditor
            }
        )
    }

    if (showSkillAddSheet) {
        SkillAddSheet(
            scope = skillImportScope,
            onScopeChange = { skillImportScope = it },
            onManual = {
                showSkillAddSheet = false
                editingSkill = null
                skillEditorReturn = SettingsSection.Skills
                section = SettingsSection.SkillEditor
            },
            onPickFile = {
                showSkillAddSheet = false
                skillFileLauncher.launch(arrayOf("text/*", "application/octet-stream"))
            },
            onPickZip = {
                showSkillAddSheet = false
                skillZipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
            },
            onDismiss = { showSkillAddSheet = false }
        )
    }

    if (showThemeSheet) {
        ThemeSelectionSheet(
            selected = themeMode,
            selectedPresetId = themePresetId,
            dynamicColorEnabled = dynamicColorEnabled,
            onSelected = { viewModel.setThemeMode(it) },
            onPresetSelected = { viewModel.setThemePreset(it) },
            onDynamicColorChanged = { viewModel.setDynamicColorEnabled(it) },
            onDismiss = { showThemeSheet = false }
        )
    }

    if (showTerminalSettingsSheet) {
        TerminalSettingsSheet(
            settings = terminalSettings,
            onDismiss = { showTerminalSettingsSheet = false },
            onSelectTheme = { viewModel.setTerminalTheme(it) },
            onChangeFontSize = { viewModel.setTerminalFontSize(it) },
            onChangeCursorStyle = { viewModel.setTerminalCursorStyle(it) },
            onChangeFontPath = { viewModel.setTerminalFontPath(it) }
        )
    }

    if (showBackgroundSheet) {
        BackgroundImageSheet(
            imagePath = backgroundImagePath,
            alpha = backgroundAlpha,
            onPickImage = { viewModel.setBackgroundImage(it) },
            onAlphaChange = { viewModel.setBackgroundAlpha(it) },
            onRemove = { viewModel.clearBackgroundImage() },
            onDismiss = { showBackgroundSheet = false }
        )
    }

    if (showChatBubbleSheet) {
        ChatBubbleStyleSheet(
            selected = chatBubbleStyle,
            onSelect = { viewModel.setChatBubbleStyle(it) },
            onDismiss = { showChatBubbleSheet = false }
        )
    }

    if (showPetOverlaySheet) {
        PetOverlaySettingsSheet(
            enabled = petOverlayEnabled,
            sizeDp = petOverlaySizeDp,
            onToggle = { enabled ->
                viewModel.setPetOverlayEnabled(enabled)
                if (enabled) {
                    if (android.provider.Settings.canDrawOverlays(context)) {
                        PetOverlayService.start(context)
                    }
                } else {
                    PetOverlayService.stop(context)
                }
            },
            onSizeChange = { viewModel.setPetOverlaySizeDp(it) },
            onDismiss = { showPetOverlaySheet = false }
        )
    }

    if (showLanguageSheet) {
        LanguageSelectionSheet(
            currentTag = languageTag,
            onSelect = { viewModel.setLanguage(it) },
            onDismiss = { showLanguageSheet = false }
        )
    }

    if (showImageSourceSheet) {
        SourceSelectionSheet(
            options = imageSourceOptions.map { it to viewModel.sourceDisplayName(it, languageTag) },
            selected = selectedImageSource,
            onSelected = { viewModel.setImageSource(it) },
            onDismiss = { showImageSourceSheet = false }
        )
    }

    if (showResetTokenStats) {
        AlertDialog(
            onDismissRequest = { showResetTokenStats = false },
            title = { Text(stringResource(R.string.settings_token_stats_reset_title)) },
            text = { Text(stringResource(R.string.settings_token_stats_reset_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.resetTokenStats()
                    showResetTokenStats = false
                }) { Text(stringResource(R.string.settings_token_stats_reset)) }
            },
            dismissButton = {
                TextButton(onClick = { showResetTokenStats = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }

    skillToDelete?.let { target ->
        val deleting = target.name in skillDeleting
        // 删除进行中保持弹窗（转圈），完成后才关闭，避免无反馈地“突然消失”。
        var deleteStarted by remember(target) { mutableStateOf(false) }
        LaunchedEffect(deleteStarted, deleting) {
            if (deleteStarted && !deleting) skillToDelete = null
        }
        AlertDialog(
            onDismissRequest = { if (!deleting) skillToDelete = null },
            title = { Text(stringResource(R.string.skills_delete_confirm_title)) },
            text = { Text(stringResource(R.string.skills_delete_confirm_message, target.name)) },
            confirmButton = {
                TextButton(
                    enabled = !deleting,
                    onClick = {
                        deleteStarted = true
                        viewModel.deleteSkill(target.name, target.scope)
                    }
                ) {
                    if (deleting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.common_delete))
                    }
                }
            },
            dismissButton = {
                TextButton(enabled = !deleting, onClick = { skillToDelete = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    SkillImportResultDialog(state = skillImportState, onDismiss = { viewModel.clearSkillImportState() })

    com.nox.feature.plugin.presentation.PluginImportHost(viewModel = pluginsViewModel)

    if (showPluginUninstallConfirm) {
        selectedPlugin?.let { plugin ->
            AlertDialog(
                onDismissRequest = { showPluginUninstallConfirm = false },
                title = { Text(stringResource(R.string.plugins_uninstall_confirm_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.plugins_uninstall_confirm_message,
                            plugin.displayName(pluginLanguageTag)
                        )
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        showPluginUninstallConfirm = false
                        pluginsViewModel.uninstall(plugin.id)
                    }) { Text(stringResource(R.string.common_delete)) }
                },
                dismissButton = {
                    TextButton(onClick = { showPluginUninstallConfirm = false }) {
                        Text(stringResource(R.string.common_cancel))
                    }
                }
            )
        }
    }

    devProjectToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { devProjectToDelete = null },
            title = { Text(stringResource(R.string.plugins_dev_delete)) },
            text = {
                Text(
                    "删除开发目录里的「${target.displayName(pluginLanguageTag)}」？" +
                        "已安装的副本会一并卸载。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pluginsViewModel.deleteDevProject(target)
                    devProjectToDelete = null
                }) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { devProjectToDelete = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    if (showPluginPublishDialog) {
        com.nox.feature.plugin.presentation.PluginPublishStatusDialog(
            busy = publishing,
            statusText = publishResult,
            onDismiss = {
                showPluginPublishDialog = false
                publishResult = ""
            },
            onPickPackage = if (publishing) {
                null
            } else {
                {
                    publishLauncher.launch(
                        arrayOf("application/zip", "application/octet-stream")
                    )
                }
            }
        )
    }

    if (showPluginSettingsSheet && section == SettingsSection.Plugins) {
        com.nox.feature.plugin.presentation.PluginSettingsSheet(
            devMode = pluginDevMode,
            devRootPath = pluginsViewModel.devRootPath,
            indexSourceText = pluginIndexSourceText,
            downloadMirror = pluginDownloadMirror,
            onSetIndexSourceText = pluginsViewModel::setIndexSourceText,
            onSetDownloadMirror = pluginsViewModel::setDownloadMirror,
            onAddIndexSource = pluginsViewModel::addIndexSource,
            onRemoveIndexSource = pluginsViewModel::removeIndexSource,
            onSetDevMode = pluginsViewModel::setDevMode,
            drawerEntries = pluginDrawerEntries,
            hiddenEntryKeys = hiddenPluginEntryKeys,
            onToggleEntryVisible = { entry, visible ->
                scope.launch { pluginDrawerVisibility.setVisible(entry.key, visible) }
            },
            onToggleMoreRow = { visible ->
                scope.launch {
                    pluginDrawerVisibility.setVisible(
                        com.nox.feature.plugin.presentation.MORE_PLUGINS_ROW_KEY,
                        visible
                    )
                }
            },
            pluginLanguageTag = pluginDrawerLanguageTag,
            onDismiss = {
                pluginsViewModel.savePluginSettings()
                showPluginSettingsSheet = false
            }
        )
    }

    subAgentToDelete?.let { target ->
        val deleting = target.name in subAgentDeleting
        var deleteStarted by remember(target) { mutableStateOf(false) }
        LaunchedEffect(deleteStarted, deleting) {
            if (deleteStarted && !deleting) subAgentToDelete = null
        }
        AlertDialog(
            onDismissRequest = { if (!deleting) subAgentToDelete = null },
            title = { Text(stringResource(R.string.subagents_delete_confirm_title)) },
            text = { Text(stringResource(R.string.subagents_delete_confirm_message, target.name)) },
            confirmButton = {
                TextButton(
                    enabled = !deleting,
                    onClick = {
                        deleteStarted = true
                        viewModel.deleteSubAgent(target.name, target.scope)
                    }
                ) {
                    if (deleting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.common_delete))
                    }
                }
            },
            dismissButton = {
                TextButton(enabled = !deleting, onClick = { subAgentToDelete = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    // 「容器与镜像」使用说明公告：首次进入（或内容更新后）自动弹出，右上角 Info 按钮可随时重看。
    if (showContainerAnnouncement) {
        val dismiss = {
            showContainerAnnouncement = false
            viewModel.markContainerAnnouncementShown()
        }
        Dialog(onDismissRequest = dismiss) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = LocalConfiguration.current.screenHeightDp.dp * 0.72f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(20.dp)
                ) {
                    Text(
                        text = stringResource(R.string.container_announcement_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (containerAnnouncementText.isNotBlank()) {
                        // mikepenz Markdown 内部是 Column（非 LazyColumn），本身不可滚动，
                        // 必须由外层提供滚动容器，否则超出弹窗高度的内容被直接裁剪。
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(top = 8.dp, bottom = Spacing.lg)
                        ) {
                            MarkdownContent(
                                text = containerAnnouncementText,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.fillMaxWidth(),
                                loading = {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 24.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator()
                                    }
                                }
                            )
                        }
                    }
                    Button(
                        onClick = dismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .padding(top = 4.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.container_announcement_got_it))
                    }
                }
            }
        }
    }

    // 提示词使用说明公告：首次进入（或内容更新后）自动弹出，右上角 Info 按钮可随时重看。
    if (showPromptsAnnouncement) {
        val dismiss = {
            showPromptsAnnouncement = false
            viewModel.markPromptsAnnouncementShown()
        }
        Dialog(onDismissRequest = dismiss) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = LocalConfiguration.current.screenHeightDp.dp * 0.72f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(20.dp)
                ) {
                    Text(
                        text = stringResource(R.string.prompts_help),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (promptsAnnouncementText.isNotBlank()) {
                        // mikepenz Markdown 内部是 Column（非 LazyColumn），本身不可滚动，
                        // 必须由外层提供滚动容器，否则超出弹窗高度的内容被直接裁剪。
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(top = 8.dp, bottom = Spacing.lg)
                        ) {
                            MarkdownContent(
                                text = promptsAnnouncementText,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.fillMaxWidth(),
                                loading = {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 24.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator()
                                    }
                                }
                            )
                        }
                    }
                    Button(
                        onClick = dismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .padding(top = 4.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.common_got_it))
                    }
                }
            }
        }
    }
    }

    // 插件整屏接管：叠在设置页之上，插件槽位页若也打开了仍然盖在它上面。
    com.nox.feature.plugin.dsl.PluginScreenOverlay(
        target = com.nox.feature.plugin.domain.PluginScreenTargets.SETTINGS
    )

    // 插件槽位页：覆盖整个设置页，关闭后回到原位置。
    activePluginPage?.let { page ->
        com.nox.feature.plugin.presentation.PluginPageHost(
            page = page,
            languageTag = pluginLanguageTag,
            pluginsViewModel = pluginsViewModel,
            onClose = { activePluginPage = null }
        )
    }

    if (showLogLevelSheet) {
        LogLevelSheet(
            current = logLevel,
            onSelect = {
                viewModel.setLogLevel(it)
                showLogLevelSheet = false
            },
            onDismiss = { showLogLevelSheet = false }
        )
    }
}

/** 大屏右栏未选中分区时的占位提示。 */
@Composable
private fun SettingsDetailPlaceholder() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = stringResource(R.string.settings_select_section_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.semanticColors.subtleText
        )
    }
}

/** 设置首页：每个分区一个可点击的二级菜单入口。 */
@Composable
internal fun SettingsMenu(
    scrollState: ScrollState,
    themeMode: AppThemeMode,
    themePresetId: String?,
    dynamicColorEnabled: Boolean,
    terminalSettings: TerminalSettings,
    currentLanguageDisplayName: String,
    backgroundImagePath: String?,
    backgroundAlpha: Float,
    chatBubbleStyle: ChatBubbleStyle,
    onOpenThemeSheet: () -> Unit,
    onOpenTerminalSettingsSheet: () -> Unit,
    onOpenBackgroundSheet: () -> Unit,
    onOpenChatBubbleSheet: () -> Unit,
    onOpenLanguageSheet: () -> Unit,
    onOpenManual: () -> Unit,
    onRerunOnboarding: () -> Unit,
    onOpen: (SettingsSection) -> Unit,
    pluginPages: List<com.nox.feature.plugin.domain.PluginPage> = emptyList(),
    pluginLanguageTag: String = "",
    onOpenPluginPage: (com.nox.feature.plugin.domain.PluginPage) -> Unit = {},
    pluginDataEntries: List<com.nox.feature.plugin.domain.PluginUiEntry> = emptyList(),
    onRunPluginDataEntry: (com.nox.feature.plugin.domain.PluginUiEntry) -> Unit = {}
) {
    val appIconContext = LocalContext.current
    var appIcon by remember { mutableStateOf(AppIconManager.current(appIconContext)) }
    var showAppIconSheet by remember { mutableStateOf(false) }
    val appIconScope = rememberCoroutineScope()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = Spacing.lg)
            .padding(bottom = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        // ── 通用设置 ──
        SettingsGroupHeader(text = stringResource(R.string.settings_category_general))
        SettingsGroup {
            SettingsRow(
                icon = FeatherIcons.Sliders,
                title = stringResource(SettingsSection.General.titleRes),
                onClick = { onOpen(SettingsSection.General) }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Moon,
                title = stringResource(R.string.settings_theme_title),
                onClick = onOpenThemeSheet,
                trailing = {
                    val colorLabel = if (dynamicColorEnabled && isDynamicColorSupported) {
                        stringResource(R.string.theme_dynamic_color)
                    } else {
                        stringResource(AppThemePreset.findById(themePresetId).nameRes)
                    }
                    Text(
                        text = "${stringResource(themeMode.labelRes)} · $colorLabel",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.semanticColors.subtleText
                    )
                }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Smartphone,
                title = stringResource(R.string.settings_app_icon),
                onClick = { showAppIconSheet = true },
                trailing = {
                    Text(
                        text = stringResource(appIcon.labelRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.semanticColors.subtleText
                    )
                }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Terminal,
                title = stringResource(R.string.terminal_settings_title),
                onClick = onOpenTerminalSettingsSheet,
                trailing = {
                    Text(
                        text = stringResource(terminalSettings.theme.nameRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.semanticColors.subtleText
                    )
                }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Image,
                title = stringResource(R.string.settings_background_image),
                onClick = onOpenBackgroundSheet,
                trailing = {
                    Text(
                        text = if (backgroundImagePath != null) "${BackgroundSettingsRepository.alphaToSlider(backgroundAlpha).toInt()}%"
                        else stringResource(R.string.settings_background_image_none),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.semanticColors.subtleText
                    )
                }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.MessageSquare,
                title = stringResource(R.string.settings_chat_bubble),
                onClick = onOpenChatBubbleSheet,
                trailing = {
                    Text(
                        text = chatBubbleStyle.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.semanticColors.subtleText
                    )
                }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Globe,
                title = stringResource(R.string.settings_language),
                onClick = onOpenLanguageSheet,
                trailing = {
                    Text(
                        text = currentLanguageDisplayName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.semanticColors.subtleText
                    )
                }
            )
            PluginSettingsRows(
                pages = pluginPages,
                slot = com.nox.feature.plugin.domain.PluginUiSlots.SETTINGS_GENERAL,
                languageTag = pluginLanguageTag,
                onOpen = onOpenPluginPage
            )
        }

        // ── AI 配置 ──
        SettingsGroupHeader(text = stringResource(R.string.settings_category_ai))
        SettingsGroup {
            SettingsRow(
                icon = FeatherIcons.Cloud,
                title = stringResource(SettingsSection.Providers.titleRes),
                onClick = { onOpen(SettingsSection.Providers) },
                modifier = Modifier.onboardingTarget(OnboardingStep.CONFIG_PROVIDER)
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Cpu,
                title = stringResource(SettingsSection.DefaultModels.titleRes),
                onClick = { onOpen(SettingsSection.DefaultModels) }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Box,
                title = stringResource(SettingsSection.Mcp.titleRes),
                onClick = { onOpen(SettingsSection.Mcp) }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Book,
                title = stringResource(SettingsSection.Skills.titleRes),
                onClick = { onOpen(SettingsSection.Skills) }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.BookOpen,
                title = stringResource(SettingsSection.Memory.titleRes),
                onClick = { onOpen(SettingsSection.Memory) }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Users,
                title = stringResource(SettingsSection.SubAgents.titleRes),
                onClick = { onOpen(SettingsSection.SubAgents) }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Package,
                title = stringResource(SettingsSection.Plugins.titleRes),
                onClick = { onOpen(SettingsSection.Plugins) }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Square,
                title = stringResource(SettingsSection.Prompts.titleRes),
                onClick = { onOpen(SettingsSection.Prompts) }
            )
            PluginSettingsRows(
                pages = pluginPages,
                slot = com.nox.feature.plugin.domain.PluginUiSlots.SETTINGS_AI,
                languageTag = pluginLanguageTag,
                onOpen = onOpenPluginPage
            )
        }

        // ── 运行环境 ──
        SettingsGroupHeader(text = stringResource(R.string.settings_category_environment))
        SettingsGroup {
            SettingsRow(
                icon = FeatherIcons.HardDrive,
                title = stringResource(SettingsSection.Container.titleRes),
                onClick = { onOpen(SettingsSection.Container) }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Globe,
                title = stringResource(SettingsSection.Proxy.titleRes),
                onClick = { onOpen(SettingsSection.Proxy) }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Server,
                title = stringResource(SettingsSection.RemoteServers.titleRes),
                onClick = { onOpen(SettingsSection.RemoteServers) }
            )
            PluginSettingsRows(
                pages = pluginPages,
                slot = com.nox.feature.plugin.domain.PluginUiSlots.SETTINGS_ENVIRONMENT,
                languageTag = pluginLanguageTag,
                onOpen = onOpenPluginPage
            )
        }

        // ── 权限与后台 ──
        SettingsGroupHeader(text = stringResource(R.string.settings_category_permissions))
        SettingsGroup {
            // 权限健康排最前：它是一屏总览，用户先看这里就知道还差什么，
            // 再决定进哪个具体页面。放后面会变成「先点开一堆才知道缺什么」。
            SettingsRow(
                icon = FeatherIcons.Activity,
                title = stringResource(SettingsSection.PermissionHealth.titleRes),
                onClick = { onOpen(SettingsSection.PermissionHealth) }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Shield,
                title = stringResource(SettingsSection.AppPermissions.titleRes),
                onClick = { onOpen(SettingsSection.AppPermissions) }
            )
            SettingsDivider()
            // 无障碍服务与自动保持放在主菜单，不埋在权限子页里：
            // 它们是「手机控制能不能用」的直接开关，用户排查时第一眼就该看到。
            // 主设置页直接给「无障碍服务」状态与「强制保持」开关，不埋进子页。
            PermissionHealthAccessibilityRows()
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.RefreshCw,
                title = stringResource(SettingsSection.BackgroundRun.titleRes),
                onClick = { onOpen(SettingsSection.BackgroundRun) }
            )
            PluginSettingsRows(
                pages = pluginPages,
                slot = com.nox.feature.plugin.domain.PluginUiSlots.SETTINGS_PERMISSIONS,
                languageTag = pluginLanguageTag,
                onOpen = onOpenPluginPage
            )
        }

        // ── 数据与诊断 ──
        SettingsGroupHeader(text = stringResource(R.string.settings_category_data))
        SettingsGroup {
            SettingsRow(
                icon = FeatherIcons.BarChart2,
                title = stringResource(SettingsSection.TokenStats.titleRes),
                onClick = { onOpen(SettingsSection.TokenStats) }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.PieChart,
                title = stringResource(SettingsSection.Storage.titleRes),
                onClick = { onOpen(SettingsSection.Storage) }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.RefreshCw,
                title = stringResource(SettingsSection.LegacyMigration.titleRes),
                onClick = { onOpen(SettingsSection.LegacyMigration) }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Clock,
                title = stringResource(SettingsSection.SessionManagement.titleRes),
                onClick = { onOpen(SettingsSection.SessionManagement) }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Save,
                title = stringResource(SettingsSection.Backup.titleRes),
                onClick = { onOpen(SettingsSection.Backup) }
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.FileText,
                title = stringResource(SettingsSection.Log.titleRes),
                onClick = { onOpen(SettingsSection.Log) }
            )
            PluginSettingsRows(
                pages = pluginPages,
                slot = com.nox.feature.plugin.domain.PluginUiSlots.SETTINGS_DATA,
                languageTag = pluginLanguageTag,
                onOpen = onOpenPluginPage
            )
            pluginDataEntries.forEach { entry ->
                SettingsDivider()
                SettingsRow(
                    icon = com.nox.feature.plugin.presentation.pluginPageIcon(entry.icon),
                    title = entry.title.resolve(pluginLanguageTag),
                    subtitle = entry.pluginId,
                    onClick = { onRunPluginDataEntry(entry) }
                )
            }
        }

        // ── 帮助与关于 ──
        SettingsGroupHeader(text = stringResource(R.string.settings_category_help))
        SettingsGroup {
            SettingsRow(
                icon = FeatherIcons.BookOpen,
                title = stringResource(R.string.settings_user_guide),
                onClick = onOpenManual
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Zap,
                title = stringResource(R.string.settings_rerun_onboarding),
                onClick = onRerunOnboarding
            )
            SettingsDivider()
            SettingsRow(
                icon = FeatherIcons.Info,
                title = stringResource(SettingsSection.About.titleRes),
                onClick = { onOpen(SettingsSection.About) }
            )
            PluginSettingsRows(
                pages = pluginPages,
                slot = com.nox.feature.plugin.domain.PluginUiSlots.SETTINGS_HELP,
                languageTag = pluginLanguageTag,
                onOpen = onOpenPluginPage
            )
        }
    }

    if (showAppIconSheet) {
        AppIconSheet(
            current = appIcon,
            onDismiss = { showAppIconSheet = false },
            onSelect = { option ->
                AppIconManager.apply(appIconContext, option)
                appIcon = option
                showAppIconSheet = false
                appIconScope.launch {
                    delay(260)
                    AppIconManager.goHome(appIconContext)
                }
            }
        )
    }
}

/** 把某个槽位下的插件入口渲染成设置行；页面通过 [onOpen] 交给宿主挂 WebView。 */
@Composable
private fun PluginSettingsRows(
    pages: List<com.nox.feature.plugin.domain.PluginPage>,
    slot: String,
    languageTag: String,
    onOpen: (com.nox.feature.plugin.domain.PluginPage) -> Unit
) {
    pages.filter { it.slot == slot }.forEach { page ->
        SettingsDivider()
        SettingsRow(
            icon = com.nox.feature.plugin.presentation.pluginPageIcon(page.icon),
            title = page.title.resolve(languageTag),
            subtitle = "插件 · ${page.pluginId}",
            onClick = { onOpen(page) }
        )
    }
}

/** 导入结果弹窗：导入中显示转圈；完成时展示成功数量与逐个跳过原因（整体失败则直接报错误）。 */
@Composable
private fun SkillImportResultDialog(state: SkillImportState, onDismiss: () -> Unit) {
    when (state) {
        SkillImportState.Idle -> Unit
        SkillImportState.Running -> AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.skills_import_running)) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            },
            confirmButton = {}
        )
        is SkillImportState.Done -> {
            val report = state.report
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.skills_import_result_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        val fatal = report.fatal
                        if (fatal != null) {
                            Text(stringResource(fatal.messageRes()))
                        } else {
                            Text(
                                stringResource(
                                    if (report.failures.isEmpty()) R.string.skills_import_success
                                    else R.string.skills_import_partial,
                                    report.imported.size,
                                    report.failures.size
                                )
                            )
                            report.failures.forEach { failure ->
                                Text(
                                    text = stringResource(
                                        R.string.skills_import_failure_line,
                                        failure.name,
                                        stringResource(failure.error.messageRes())
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_got_it)) }
                }
            )
        }
    }
}

private fun SkillImportError.messageRes(): Int = when (this) {
    SkillImportError.INVALID_NAME -> R.string.skills_import_error_invalid_name
    SkillImportError.NAME_CONFLICT -> R.string.skills_import_error_name_conflict
    SkillImportError.EMPTY_CONTENT -> R.string.skills_import_error_empty_content
    SkillImportError.NO_SKILL_FOUND -> R.string.skills_import_error_no_skill
    SkillImportError.INVALID_ARCHIVE -> R.string.skills_import_error_invalid_archive
    SkillImportError.UNSUPPORTED_FILE -> R.string.skills_import_error_unsupported_file
    SkillImportError.IO_FAILED -> R.string.skills_import_error_io
}

/** 插件设置面板需要读抽屉可见性，用 EntryPoint 取单例，避免沿调用链传参。 */
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
@dagger.hilt.EntryPoint
interface PluginDrawerVisibilityEntryPoint {
    fun pluginDrawerVisibilityRepository(): com.nox.feature.settings.data.repository.PluginDrawerVisibilityRepository

    fun pluginPackageExporter(): com.nox.feature.plugin.data.PluginPackageExporter

    fun pluginManager(): com.nox.feature.plugin.domain.PluginManager
}
