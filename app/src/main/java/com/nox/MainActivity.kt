package com.nox

import com.nox.feature.plugin.presentation.displayName
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import android.view.View
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nox.core.theme.AIEditorTheme
import com.nox.core.theme.CompactTypography
import com.nox.core.theme.AppThemePreset
import com.nox.core.ui.BetaWatermark
import com.nox.core.ui.ImageSource
import com.nox.core.ui.ImageViewerHost
import com.nox.core.ui.ImageViewerRequest
import com.nox.core.ui.LocalImageViewer
import com.nox.core.ui.PAGE_MOTION_MS
import com.nox.core.ui.VerticalSplitHandle
import com.nox.core.ui.drawerWidth
import com.nox.core.ui.isExpandedWidth
import com.nox.core.ui.pageEnter
import com.nox.core.ui.pageExit
import com.nox.core.ui.rememberImageViewerState
import com.nox.core.ui.rememberViewerDecodeSpec
import com.nox.core.util.ApkInstaller
import com.nox.feature.agent.presentation.AIAgentViewModel
import com.nox.feature.agent.presentation.AgentAttachment
import com.nox.feature.agent.presentation.component.AIChatPanel
import com.nox.feature.agent.presentation.component.ChatDrawerContent
import com.nox.feature.agent.presentation.component.chatImageLoader
import com.nox.feature.agent.presentation.component.openSentAttachment
import com.nox.feature.agent.presentation.component.openInExternalFileManager
import com.nox.feature.agreement.presentation.AgreementGate
import com.nox.feature.editor.presentation.CodeEditorScreen
import com.nox.feature.editor.presentation.EditorLeaveGuard
import com.nox.feature.browser.presentation.BrowserScreen
import com.nox.feature.git.presentation.GitViewModel
import com.nox.feature.credentials.presentation.component.CredentialScreen
import com.nox.feature.git.presentation.component.GitScreen
import com.nox.feature.onboarding.data.OnboardingStatus
import com.nox.feature.onboarding.domain.OnboardingCoordinator
import com.nox.feature.onboarding.domain.OnboardingStateHolder
import com.nox.feature.onboarding.domain.OnboardingStep
import com.nox.feature.onboarding.presentation.LocalOnboardingTargetRegistry
import com.nox.feature.onboarding.presentation.OnboardingOverlay
import com.nox.feature.onboarding.presentation.OnboardingTargetRegistry
import com.nox.feature.settings.data.repository.KeepaliveSettingsRepository
import com.nox.feature.settings.data.repository.AppThemeMode
import com.nox.feature.settings.data.repository.BackgroundSettingsRepository
import com.nox.feature.settings.data.repository.ScreenOnSettingsRepository
import com.nox.feature.settings.data.repository.ThemeSettingsRepository
import com.nox.feature.settings.presentation.SettingsViewModel
import com.nox.feature.settings.presentation.FetchState
import com.nox.feature.settings.presentation.UpdateCheckUiState
import com.nox.feature.settings.presentation.component.githubReleaseUrl
import com.nox.feature.settings.presentation.component.SettingsScreen
import com.nox.feature.settings.presentation.component.UpdateCheckDialog
import com.nox.feature.settings.presentation.component.decodeBackgroundBitmap
import com.nox.feature.settings.presentation.component.openUrl
import com.nox.feature.settings.presentation.component.settingsPageBackground
import com.nox.feature.terminal.domain.TerminalKeepaliveService
import com.nox.feature.terminal.presentation.TerminalViewModel
import com.nox.feature.terminal.presentation.component.TerminalScreen
import com.nox.feature.workspace.presentation.WorkspaceViewModel
import com.nox.feature.workspace.presentation.component.WorkspaceBrowserScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import com.nox.R

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    /** 防误触锁屏是否生效。存内存即可：Activity 重建时锁屏自动退出更安全。 */
    private val touchLockActiveFlow = MutableStateFlow(false)

    /** 进入锁屏前的窗口亮度；退出时原样恢复，避免把用户手调的亮度改掉。 */
    private var savedScreenBrightness: Float? = null

    /** 用于冷启动时在前台恢复常驻保活通知（App.onCreate 的启动可能被后台 FGS 限制挡掉）。 */
    @Inject
    lateinit var keepaliveSettings: KeepaliveSettingsRepository

    @Inject
    lateinit var themeSettings: ThemeSettingsRepository

    @Inject
    lateinit var backgroundSettings: BackgroundSettingsRepository

    /** 屏幕常亮开关：只在 App 前台约束屏幕，切后台由系统自动失效。 */
    @Inject
    lateinit var screenOnSettings: ScreenOnSettingsRepository

    /** 语言偏好：attachBaseContext 时同步读取以应用 locale，变化时 recreate。 */
    @Inject
    lateinit var languageSettings: com.nox.feature.settings.data.repository.LanguageSettingsRepository

    /** App 回到前台时，远程模式下若 SSH 断了触发重连。 */
    @Inject
    lateinit var remoteSshConnection: com.nox.feature.agent.domain.container.RemoteSshConnection

    @Inject
    lateinit var executionModeHolder: com.nox.feature.settings.data.repository.ExecutionModeHolder

    /** 三端（UI/AI Bash/交互终端）git 缺凭据统一弹窗桥：在 AIEditorApp 启动后监听 helper 的文件 IPC 请求。 */
    @Inject
    lateinit var credentialRequestBridge: com.nox.feature.credentials.data.CredentialRequestBridge

    /** 首次启动引导的进度持久化。 */
    @Inject
    lateinit var onboardingRepository: com.nox.feature.onboarding.data.OnboardingRepository

    @Inject
    lateinit var agreementRepository: com.nox.feature.agreement.data.AgreementRepository

    /**
     * 防误触状态：激活时要禁掉左右抽屉的边缘滑出手势。
     * 遮罩本身只能拦触摸，抽屉手势由 ModalNavigationDrawer 在更外层消费，
     * 不在这里禁用的话，从屏幕左缘往右划仍会把侧边栏拉出来（防误触形同虚设）。
     */
    @Inject
    lateinit var touchLockManager: com.nox.feature.agent.data.touchlock.TouchLockManager

    @Inject
    lateinit var browserManager: com.nox.feature.agent.domain.tool.browser.BrowserManager

    /** 悬浮窗开关与尺寸：启动时按开关自动拉起。 */
    @Inject
    lateinit var petOverlaySettings: com.nox.feature.pet.data.PetOverlaySettingsRepository

    override fun attachBaseContext(newBase: android.content.Context) {
        // 在 Activity 创建前同步应用用户选择的语言，确保冷启动也生效。
        // Hilt 尚未注入，直接从 SharedPreferences 同步读取。
        val tag = newBase.getSharedPreferences("language_prefs_sync", android.content.Context.MODE_PRIVATE)
            .getString("language_tag", null)
        val context = if (tag.isNullOrBlank()) {
            newBase
        } else {
            val config = android.content.res.Configuration(newBase.resources.configuration)
            config.setLocale(java.util.Locale.forLanguageTag(tag))
            newBase.createConfigurationContext(config)
        }
        super.attachBaseContext(context)
    }

    @Suppress("DEPRECATION") // 全局更新 application resources locale，createConfigurationContext 无法替代
    override fun onCreate(savedInstanceState: Bundle?) {
        // 从冷启动闪屏主题恢复为应用主主题
        setTheme(R.style.Theme_AICode)
        // 绘制到系统状态栏/导航栏之下，让应用背景与系统栏融为一体（消除割裂的色块）。
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // 一打开 App 就拉起悬浮窗（开关默认开启，需已授予悬浮权限）。
        lifecycleScope.launch {
            if (petOverlaySettings.enabledFlow.first() &&
                android.provider.Settings.canDrawOverlays(this@MainActivity)
            ) {
                com.nox.feature.pet.presentation.PetOverlayService.start(this@MainActivity)
            }
        }

        // 挂载离屏 WebView 隐藏宿主，确保后台/离屏状态下 WebView 也能触发 onAttachedToWindow 完成首帧真实光栅化渲染
        val hiddenHost = android.widget.FrameLayout(this).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(1, 1)
            alpha = 0.001f
            translationX = -10000f
        }
        findViewById<android.view.ViewGroup>(android.R.id.content)?.addView(hiddenHost)
        browserManager.attachHiddenHost(hiddenHost)
        // 监听语言偏好变化，更新 Application/Activity locale 后重建。
        lifecycleScope.launch {
            languageSettings.languageFlow.drop(1).distinctUntilChanged().collect { tag ->
                // 同步更新 Application context 的 Configuration，确保非 Activity 来源的
                // Resources（如 ViewModel 中 context.getString）也能拿到正确 locale。
                val app = applicationContext
                if (tag.isNullOrBlank()) {
                    // 跟随系统：重置为系统默认 Configuration
                    val sysConfig = android.content.res.Configuration(resources.configuration)
                    sysConfig.setLocale(java.util.Locale.getDefault())
                    app.resources.updateConfiguration(sysConfig, app.resources.displayMetrics)
                } else {
                    val config = android.content.res.Configuration(app.resources.configuration)
                    config.setLocale(java.util.Locale.forLanguageTag(tag))
                    app.resources.updateConfiguration(config, app.resources.displayMetrics)
                }
                recreate()
            }
        }
        // 屏幕常亮：窗口标志只在 Activity 可见时约束屏幕，退到后台系统自动放开，无需手动释放。
        lifecycleScope.launch {
            screenOnSettings.enabledFlow.collect { enabled ->
                if (enabled) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }
        // API 30+：全局切到 ADJUST_NOTHING，由 rememberImeBottomInset() 接管键盘内边距。
        // 必须在 Activity 级别统一设置，不能在每个 composable 里各自 save/restore——
        // NavHost 过渡动画期间新旧页面共存，旧页面 dispose 恢复 softInputMode 会触发窗口重布局导致白屏。
        if (Build.VERSION.SDK_INT >= 30) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        }
        setContent {
            val themeMode by themeSettings.themeModeFlow.collectAsStateWithLifecycle(initialValue = AppThemeMode.AUTO)
            val themePresetId by themeSettings.themePresetIdFlow.collectAsStateWithLifecycle(initialValue = null)
            val dynamicColor by themeSettings.dynamicColorFlow.collectAsStateWithLifecycle(initialValue = false)
            val systemDarkTheme = isSystemInDarkTheme()
            val darkTheme = when (themeMode) {
                AppThemeMode.AUTO -> systemDarkTheme
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
            }
            val view = LocalView.current
            val touchLockActive by touchLockActiveFlow.collectAsStateWithLifecycle()

            // 解锁时长：沿用 TouchLockManager 的持久化设置（用户可在设置页调 0.1~5 秒）。
            // 上游默认固定 3 秒，这里覆盖成用户的值，避免设置项变成假控件。
            val touchLockHoldMs by touchLockManager.holdMillisFlow
                .collectAsStateWithLifecycle(initialValue = 1_000L)
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                // 锁屏时状态栏必须用浅色图标，否则在纯黑遮罩上看不见
                controller.isAppearanceLightStatusBars = if (touchLockActive) false else !darkTheme
                controller.isAppearanceLightNavigationBars = if (touchLockActive) false else !darkTheme
            }

            // 进/出锁屏时调暗窗口并隐藏系统栏；退出时恢复原亮度与栏位
            var appliedTouchLock by remember { mutableStateOf(false) }
            LaunchedEffect(touchLockActive, view) {
                if (touchLockActive) {
                    appliedTouchLock = true
                    applyTouchLockWindowMode(locked = true, anchorView = view)
                } else if (appliedTouchLock) {
                    appliedTouchLock = false
                    applyTouchLockWindowMode(locked = false, anchorView = view)
                }
            }

            LaunchedEffect(darkTheme) {
                browserManager.setAppDarkTheme(darkTheme)
            }

            AIEditorTheme(
                darkTheme = darkTheme,
                preset = AppThemePreset.findById(themePresetId),
                dynamicColor = dynamicColor
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    // 全局自定义背景图：叠加在所有页面内容之上（水印效果），透明度可调。
                    // 不拦截触摸事件；弹窗（Dialog 独立窗口）不受层级影响。
                    val bgPath by backgroundSettings.imagePathFlow.collectAsStateWithLifecycle(initialValue = null)
                    val bgAlpha by backgroundSettings.alphaFlow.collectAsStateWithLifecycle(initialValue = BackgroundSettingsRepository.DEFAULT_ALPHA)
                    Box(modifier = Modifier.fillMaxSize()) {
                        AgreementGate(repository = agreementRepository) { agreementAccepted ->
                            AppNavigation(
                                onboardingRepository = onboardingRepository,
                                agreementAccepted = agreementAccepted,
                                touchLockActive = touchLockActive,
                                onEnterTouchLock = { touchLockActiveFlow.value = true }
                            )
                            if (agreementAccepted && !touchLockActive) {
                                // 全局凭据弹窗：覆盖所有页面，命令行 git 缺凭据在任意页面都能弹。
                                com.nox.feature.credentials.presentation.component.GlobalCredentialDialogHost(
                                    bridge = credentialRequestBridge
                                )
                            }
                        }
                        if (bgPath != null && bgAlpha > 0f) {
                            val screen = LocalView.current
                            val bitmap by produceState<ImageBitmap?>(initialValue = null, bgPath) {
                                value = kotlinx.coroutines.withContext(Dispatchers.IO) {
                                    decodeBackgroundBitmap(
                                        bgPath!!,
                                        screen.width.coerceAtLeast(1),
                                        screen.height.coerceAtLeast(1)
                                    )
                                }
                            }
                            bitmap?.let {
                                Image(
                                    bitmap = it,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .alpha(bgAlpha)
                                )
                            }
                        }
                        // beta 包全局水印，置于最上层，不拦截触摸。
                        BetaWatermark()
                        // 防误触遮罩盖在最上面：纯黑全屏、吞掉全部触摸，长按才能退出
                        if (touchLockActive) {
                            // 解锁时长取用户设置（0.1~5 秒，默认 1 秒）。
                            //
                            // 上游 TouchLockOverlay 的默认值是固定 3 秒，
                            // 而我们在早期实现里做了可调时长并保留了设置项；
                            // 这里把用户选择传进去，而不是退回固定值——
                            // 否则设置页那个滑杆会变成一个不生效的假控件。
                            com.nox.core.ui.TouchLockOverlay(
                                onUnlock = { touchLockActiveFlow.value = false },
                                holdDurationMs = touchLockHoldMs,
                            )
                        }
                    }
                }
            }
        }

        // 此时处于前台，启动前台服务一定被允许：若用户曾开启常驻保活，补上通知。
        lifecycleScope.launch {
            if (keepaliveSettings.isEnabled()) {
                TerminalKeepaliveService.enablePersistent(this@MainActivity)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 远程模式回到前台时，若 SSH 断了立即触发重连，不等 supervisor 轮询
        if (executionModeHolder.currentMode() == com.nox.feature.settings.data.repository.ExecutionMode.REMOTE_SSH) {
            lifecycleScope.launch {
                runCatching { remoteSshConnection.tryReconnectIfDisconnected() }
            }
        }
    }

    override fun onDestroy() {
        // 锁屏中途被销毁（返回桌面后回收）也要把亮度恢复，否则下次打开会一直是黑的
        if (savedScreenBrightness != null) {
            applyTouchLockWindowMode(locked = false, anchorView = window.decorView)
        }
        browserManager.detachHiddenHost()
        super.onDestroy()
    }

    /**
     * 锁屏时调暗窗口并隐藏系统栏，退出时原样恢复。
     *
     * 只改窗口级亮度（`screenBrightness`），不动系统设置，退出应用即失效；
     * 进入时记下原值，之所以不直接设回 BRIGHTNESS_OVERRIDE_NONE，
     * 是因为用户可能在系统里手调过亮度，恢复原值才不会跳变。
     */
    private fun applyTouchLockWindowMode(locked: Boolean, anchorView: View = window.decorView) {
        if (locked) {
            if (savedScreenBrightness == null) {
                savedScreenBrightness = window.attributes.screenBrightness
            }
            val target = com.nox.core.ui.resolveTouchLockTargetBrightness(
                savedScreenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            )
            if (window.attributes.screenBrightness != target) {
                window.attributes = window.attributes.apply { screenBrightness = target }
            }
        } else {
            savedScreenBrightness?.let { previous ->
                if (window.attributes.screenBrightness != previous) {
                    window.attributes = window.attributes.apply { screenBrightness = previous }
                }
                savedScreenBrightness = null
            }
        }
        val controller = WindowCompat.getInsetsController(window, anchorView)
        if (locked) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        } else {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

}

/** 大屏右栏默认占宽比，以及拖拽分栏的上下限——两边都至少留 30% 宽度。 */
private const val DEFAULT_PANE_SPLIT = 0.5f
private const val MIN_PANE_SPLIT = 0.3f
private const val MAX_PANE_SPLIT = 0.7f

/**
 * 根导航容器。
 *
 * [ModalNavigationDrawer] 放在 [NavHost] **外面**，使 Drawer 的生命周期独立于页面切换。
 *
 * 页面过渡统一走 [pageEnter] / [pageExit]。
 *
 * **注意**：终端页承载的是原生 TerminalView，历史上启用过渡曾导致「退出终端后立即点侧边栏白屏」——
 * 当时过渡期间新旧页面共存，旧页 dispose 把 softInputMode 切回 adjustResize 触发窗口重布局，
 * 与 Drawer 打开动画叠加后渲染管线中断。该路径已由 onCreate 统一设置 softInputMode 与
 * `rememberImeBottomInset` 的空 onDispose 兜住；若白屏复现，先把终端路由的过渡降级为 None 排除嫌疑。
 *
 * ViewModel 提升到这一层创建，以便 Drawer 内容和 AIChatPanel 共享同一实例。
 */
@Composable
fun AppNavigation(
    onboardingRepository: com.nox.feature.onboarding.data.OnboardingRepository,
    agreementAccepted: Boolean,
    touchLockActive: Boolean = false,
    onEnterTouchLock: () -> Unit = {}
) {
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    // 用于判断当前路由：仅在聊天页允许 Drawer 手势。
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStackEntry?.destination?.route

    // 记录当前路由到全局，崩溃报告用它定位崩溃页面。
    LaunchedEffect(currentRoute) {
        AIEditorApp.currentRoute = currentRoute
    }

    // 防误触被打开时，若抽屉已经是展开的，主动收起：
    // 否则遮罩盖不住已展开的侧栏（遮罩在抽屉内容层），锁屏形态不完整。
    // 注：必须写在 rightDrawerState 声明之后，否则引用不到。

    // Activity 级别的 ViewModel——Drawer 和 AIChatPanel 共享同一个实例。
    val agentViewModel: AIAgentViewModel = hiltViewModel()
    val settingsViewModel: SettingsViewModel = hiltViewModel()
    val workspaceViewModel: WorkspaceViewModel = hiltViewModel()
    // 右侧工具抽屉：项目可用工具由插件贡献，数据来自插件运行时。
    val projectToolsViewModel: com.nox.feature.plugin.presentation.drawer.ProjectToolsViewModel =
        hiltViewModel()
    val pluginsViewModel: com.nox.feature.plugin.presentation.PluginsViewModel = hiltViewModel()

    val installedPluginsForSlots by pluginsViewModel.plugins.collectAsStateWithLifecycle()
    val pluginLanguageTagForSlots = com.nox.feature.plugin.presentation.currentLanguageTag()
    // 插件槽位入口：全部启用插件的 uiEntries，按插件名排序保证顺序稳定。
    val pluginSlotEntries = remember(installedPluginsForSlots, pluginLanguageTagForSlots) {
        installedPluginsForSlots.filter { it.isActive }
            .sortedBy { it.displayName(pluginLanguageTagForSlots) }
            .flatMap { plugin ->
                plugin.content.uiEntries.map { entry ->
                    entry.copy(page = entry.page?.copy(pluginVersion = plugin.record.version))
                }
            }
    }
    val drawerPluginEntries = remember(pluginSlotEntries) {
        pluginSlotEntries.filter { it.slot == com.nox.feature.plugin.domain.PluginUiSlots.DRAWER_FOOTER }
    }
    // 抽屉只展示用户勾选的插件入口：隐藏集合保存在 DataStore，默认空集（全显示）。
    // AppNavigation 是独立 Composable，拿不到 Activity 的 @Inject 字段，走 EntryPoint。
    val pluginDrawerAppContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val pluginDrawerActivityContext = androidx.compose.ui.platform.LocalContext.current
    val pluginDrawerDeps = remember(pluginDrawerAppContext) {
        dagger.hilt.android.EntryPointAccessors
            .fromApplication(
                pluginDrawerAppContext,
                com.nox.PluginDrawerEntryPoint::class.java
            )
    }
    val hiddenDrawerPluginKeys by pluginDrawerDeps.pluginDrawerVisibilityRepository()
        .hiddenKeysFlow.collectAsState(initial = emptySet())
    val visibleDrawerPluginEntries = remember(drawerPluginEntries, hiddenDrawerPluginKeys) {
        drawerPluginEntries.filter { it.key !in hiddenDrawerPluginKeys }
    }
    val headerPluginEntries = remember(pluginSlotEntries) {
        pluginSlotEntries.filter { it.slot == com.nox.feature.plugin.domain.PluginUiSlots.CHAT_HEADER_MENU }
    }
    val welcomePluginEntries = remember(pluginSlotEntries) {
        pluginSlotEntries.filter { it.slot == com.nox.feature.plugin.domain.PluginUiSlots.CHAT_WELCOME }
    }
    val sessionPluginEntries = remember(pluginSlotEntries) {
        pluginSlotEntries.filter { it.slot == com.nox.feature.plugin.domain.PluginUiSlots.CHAT_SESSION_MENU }
    }
    val editorPluginEntries = remember(pluginSlotEntries) {
        pluginSlotEntries.filter { it.slot == com.nox.feature.plugin.domain.PluginUiSlots.EDITOR_SELECTION_MENU }
    }
    val fileTreePluginEntries = remember(pluginSlotEntries) {
        pluginSlotEntries.filter { it.slot == com.nox.feature.plugin.domain.PluginUiSlots.FILES_TREE_MENU }
    }
    // 插件样式令牌：把全部启用插件声明的令牌按字段合并，各插件可以各管一块。
    // 同名字段取排在前面的插件，顺序由插件 id 排序保证稳定。
    val pluginStyleTokens = remember(installedPluginsForSlots) {
        com.nox.feature.plugin.domain.mergeStyleTokens(
            installedPluginsForSlots
                .filter { it.isActive }
                .mapNotNull { it.manifest?.styleTokens }
        )
    }
    val pluginChatInputStyle = remember(pluginStyleTokens) {
        com.nox.feature.plugin.dsl.chatInputStyleOf(pluginStyleTokens)
    }
    val pluginUiStyle = remember(pluginStyleTokens) {
        com.nox.feature.plugin.dsl.pluginUiStyleOf(pluginStyleTokens)
    }

    // 打开的插件页：动作型入口直接执行，页面型入口挂全屏 WebView。
    var activePluginEntryPage by remember {
        mutableStateOf<com.nox.feature.plugin.domain.PluginPage?>(null)
    }
    var pluginActionMessage by remember { mutableStateOf<String?>(null) }
    val runPluginEntry: (com.nox.feature.plugin.domain.PluginUiEntry, com.nox.feature.plugin.presentation.PluginEntryContext) -> Unit =
        { entry, entryContext ->
            // 先挂页面再关抽屉，且用 snapTo 立即闭合：
            // close() 是几百毫秒的弹簧动画，动画期间遮罩盖在新挂的页面上，
            // 抽屉内容又先一步卸载，看起来就是「侧栏收起、页面没出来」。
            val closeDrawer = { if (drawerState.isOpen) scope.launch { drawerState.snapTo(DrawerValue.Closed) } }
            when (entry.kind) {
                com.nox.feature.plugin.domain.PluginUiEntryKind.PAGE ->
                    entry.page?.let {
                        activePluginEntryPage = it
                        closeDrawer()
                    }
                com.nox.feature.plugin.domain.PluginUiEntryKind.DATA -> Unit
                com.nox.feature.plugin.domain.PluginUiEntryKind.ACTION -> {
                    closeDrawer()
                    pluginsViewModel.runUiAction(
                        entry,
                        entryContext.copy(
                            sessionId = entryContext.sessionId ?: agentViewModel.currentSessionId.value
                        )
                    ) { pluginActionMessage = it }
                }
            }
        }
    val rightDrawerState = com.nox.core.ui.rememberEndDrawerState()

    // 防误触被打开时，若抽屉已经是展开的，主动收起：
    // 否则遮罩盖不住已展开的侧栏（遮罩在抽屉内容层），锁屏形态不完整。
    LaunchedEffect(touchLockActive) {
        if (touchLockActive) {
            if (drawerState.isOpen) drawerState.close()
            if (rightDrawerState.isOpen) rightDrawerState.close()
        }
    }

    /**
     * 导出插件安装包，[share] 为 true 时直接拉起系统分享。
     *
     * 只打 `installed/<id>`，不含 `data/<id>` 里的用户数据，所以导出的包可以安全地发给别人。
     * 返回非 null 表示需要提示用户（错误信息）。
     */
    val exportPluginPackage: suspend (String, Boolean) -> String? = { pluginId, share ->
        val ctx = pluginDrawerAppContext
        val activityCtx = pluginDrawerActivityContext
        val zip = withContext(Dispatchers.IO) {
            runCatching {
                val plugin = installedPluginsForSlots.firstOrNull { it.id == pluginId }
                    ?: run {
                        android.util.Log.w("PluginShare", "export: plugin not found id=$pluginId")
                        return@runCatching null
                    }
                val version = plugin.manifest?.version?.toString() ?: plugin.record.version
                pluginDrawerDeps.pluginPackageExporter().export(
                    pluginId,
                    version,
                    pluginDrawerDeps.pluginManager().installDirFor(pluginId)
                )
            }.onFailure {
                android.util.Log.w("PluginShare", "export failed id=$pluginId", it)
            }.getOrNull()
        }
        if (zip == null) {
            ctx.getString(R.string.plugins_export_failed)
        } else if (!share) {
            null
        } else {
            // 不再走系统分享。实测同一个 zip 用系统文件管理器分享给微信
            // 同样失败，而微信自己的「聊天 → + → 文件」能发——微信的
            // ShareImgUI 不处理 zip，这是对方行为，改我方 Intent 无效。
            val saved = runCatching { pluginDrawerDeps.pluginPackageExporter().publishToDefault(zip) }
                .getOrNull()
            if (saved == null) ctx.getString(R.string.plugins_export_failed)
            else ctx.getString(R.string.plugins_exported_for_wechat, saved.absolutePath)
        }
    }

    // 从工具详情页返回时，若入口是右侧抽屉，要把抽屉重新弹出来——
    // 否则看完一个工具就退回聊天页，还得再滑一次抽屉。
    var reopenRightDrawerOnDetailBack by remember { mutableStateOf(false) }
    val returnFromToolDetail: () -> Unit = {
        if (reopenRightDrawerOnDetailBack) {
            reopenRightDrawerOnDetailBack = false
            scope.launch { rightDrawerState.open() }
        }
        navController.popBackStack()
    }

    // 内嵌网页沿用内置浏览器的 UA。BrowserManager 是单例，从 Application 的 EntryPoint 取，
    // 免得把 UA 字符串沿着 NavHost 逐层传下来。
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val chatBrowserUserAgent = remember(appContext) {
        runCatching {
            dagger.hilt.android.EntryPointAccessors
                .fromApplication(appContext, BrowserUserAgentEntryPoint::class.java)
                .browserManager()
                .resolveCurrentUserAgent()
        }.getOrNull()
    }

    // ── 首次启动引导 ──
    val onboardingStateHolder = remember { OnboardingStateHolder() }
    val onboardingUiState by onboardingStateHolder.state.collectAsStateWithLifecycle()
    val onboardingRegistry = remember { OnboardingTargetRegistry() }
    val onboardingScope = rememberCoroutineScope()
    val onboardingCoordinator = remember {
        OnboardingCoordinator(
            stateHolder = onboardingStateHolder,
            onPersist = { status ->
                onboardingRepository.markStatus(status)
            },
            scope = onboardingScope
        )
    }
    // 启动判断：IN_PROGRESS 则激活引导。
    LaunchedEffect(agreementAccepted) {
        if (!agreementAccepted) return@LaunchedEffect
        val status = onboardingRepository.status()
        onboardingCoordinator.initialize(status ?: OnboardingStatus.IN_PROGRESS)
    }

    // 自动检查更新：进入主页时异步检测（开关开启且每天最多一次，失败静默）
    LaunchedEffect(agreementAccepted) {
        if (agreementAccepted) settingsViewModel.checkUpdate(manual = false)
    }

    // 侧边栏打开时，系统返回键先收起侧边栏。
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    // 防误触期间吞掉返回键：否则侧滑返回 / 实体返回会直接退出 App，
    // 同样属于「防误触盖不住的路径」。优先级要高于其他返回处理，故放在前面。
    BackHandler(enabled = touchLockActive) {
        // 不做事，只负责拦截
    }

    // 侧边栏需要的数据。
    val currentWorkspace by workspaceViewModel.current.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(currentWorkspace) {
        // 远程模式连接未就绪时 currentWorkspace 为 null，不触发 setWorkspace，避免空路径点燃 session 加载
        val path = currentWorkspace?.path ?: return@LaunchedEffect
        agentViewModel.setWorkspace(path)
    }

    val sessions by agentViewModel.sessions.collectAsStateWithLifecycle()
    val currentSessionId by agentViewModel.currentSessionId.collectAsStateWithLifecycle()
    val agentStates by agentViewModel.agentStates.collectAsStateWithLifecycle()
    val awaitingPermissionSessionIds by agentViewModel.awaitingPermissionSessionIds.collectAsStateWithLifecycle()
    val subSessionsByParent by agentViewModel.subSessionsByParent.collectAsStateWithLifecycle()
    val expandedPaths by agentViewModel.expandedPaths.collectAsStateWithLifecycle()
    val expandingPath by agentViewModel.expandingPath.collectAsStateWithLifecycle()
    val fileOpPaths by agentViewModel.fileOpPaths.collectAsStateWithLifecycle()
    val browseState by agentViewModel.browseState.collectAsStateWithLifecycle()
    val browseClipboard by agentViewModel.browseClipboard.collectAsStateWithLifecycle()
    val pasteConflict by agentViewModel.pasteConflict.collectAsStateWithLifecycle()
    val chatSearchQuery by agentViewModel.chatSearchQuery.collectAsStateWithLifecycle()
    val chatSearchState by agentViewModel.chatSearchState.collectAsStateWithLifecycle()

    // ── 导出会话：SAF 保存文件 ──
    var pendingExportSessionId by remember { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val sessionExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val sessionId = pendingExportSessionId
        if (uri != null && sessionId != null) {
            scope.launch {
                val os = withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri) }
                if (os != null) {
                    agentViewModel.exportSession(sessionId, os) { success ->
                        Toast.makeText(
                            context,
                            context.getString(if (success) R.string.chat_export_session_done else R.string.chat_export_session_failed),
                            if (success) Toast.LENGTH_SHORT else Toast.LENGTH_LONG
                        ).show()
                    }
                } else {
                    Toast.makeText(context, context.getString(R.string.chat_export_session_failed), Toast.LENGTH_LONG).show()
                }
                pendingExportSessionId = null
            }
        } else {
            pendingExportSessionId = null
        }
    }

    // ── 大屏（平板横屏及以上）布局 ──
    val expanded = isExpandedWidth()
    // 常驻侧栏只在聊天页开：终端 / 编辑器 / 设置都是全屏页，被侧栏挤窄反而难用。
    // 常驻侧栏只看窗口宽度：它只在聊天页展开，切到其他页会滑回去（见下方 sidebarWidth）。
    val permanentDrawer = expanded

    // 侧栏出现时刷一次文件列表：本地模式兼顾 inotify 漏事件，远程模式无 inotify 则完全靠它。
    // 不能直接盯 drawerState.isOpen：大屏常驻侧栏不走 ModalNavigationDrawer，drawerState 永远是 Closed，
    // 那样大屏远程模式下文件树只能靠手动刷新按钮。改取「侧栏可见」：窄窗看抽屉开没开，
    // 大屏看是否停在聊天页（侧栏只在聊天页展开）。
    val sidebarVisible = if (permanentDrawer) currentRoute == "chat" else drawerState.isOpen
    LaunchedEffect(sidebarVisible) {
        if (sidebarVisible) agentViewModel.refreshBrowse()
    }

    // 右栏工作台：大屏下编辑器 / 终端 / Git 与聊天并排，窄窗仍走全屏路由。
    var paneKind by rememberSaveable { mutableStateOf(WorkbenchPaneKind.NONE) }
    var paneEditorPath by rememberSaveable { mutableStateOf("") }
    var paneEditorLine by rememberSaveable { mutableIntStateOf(0) }
    var paneSplit by rememberSaveable { mutableFloatStateOf(DEFAULT_PANE_SPLIT) }
    // 右栏编辑器有未保存修改时，换文件前先弹保存提示（窄窗全屏编辑器由返回键拦截，不经过这里）。
    val editorLeaveGuard = remember { EditorLeaveGuard() }

    // 右栏打开时返回键先收起它。限定聊天页：其他页面右栏不渲染，不能在那里吞掉返回事件。
    BackHandler(
        enabled = expanded && currentRoute == "chat" &&
            paneKind != WorkbenchPaneKind.NONE && !drawerState.isOpen
    ) {
        paneKind = WorkbenchPaneKind.NONE
    }

    // 打开文件：大屏进右栏，窄窗跳全屏编辑器页。
    val openFile: (String, Int, Boolean) -> Unit = { filePath, line, fromDrawer ->
        if (expanded) {
            val apply = {
                paneEditorPath = filePath
                paneEditorLine = line
                paneKind = WorkbenchPaneKind.EDITOR
            }
            // 重复点同一个文件：内容不换，只是重新走到目标行（交给编辑器的行定位 effect），
            // 不必问「要不要保存」——保存与否都不影响结果。
            if (paneKind == WorkbenchPaneKind.EDITOR && paneEditorPath == filePath) {
                apply()
            } else {
                // 编辑器里有未保存修改时，由编辑器先弹保存提示，确认后再换。
                editorLeaveGuard.requestLeave(apply)
            }
            // 常驻侧栏不需要关；平板竖屏等仍用 modal 抽屉的情况下选完文件要收起。
            if (!permanentDrawer) scope.launch { drawerState.close() }
        } else {
            scope.launch { drawerState.close() }
            navController.navigate(
                "editor?path=${android.net.Uri.encode(filePath)}&line=$line&drawer=$fromDrawer"
            )
        }
    }

    // 文件树里点文件：图片进内置全屏查看器、APK 走系统安装器，其余仍进编辑器。
    val drawerImageViewerState = rememberImageViewerState()
    val drawerDecodeSpec = rememberViewerDecodeSpec()
    val drawerImageLoad = remember(agentViewModel.fileAccess, drawerDecodeSpec) {
        chatImageLoader(context, agentViewModel.fileAccess, drawerDecodeSpec.maxEdge, drawerDecodeSpec.maxPixels)
    }
    val openTreeEntry: (String) -> Unit = { path ->
        val name = path.trimEnd('/').substringAfterLast('/')
        val ext = name.substringAfterLast('.', "").lowercase()
        when {
            ext in PREVIEWABLE_IMAGE_EXTS -> drawerImageViewerState.show(
                ImageViewerRequest(listOf(ImageSource.ContainerPath(path)), name)
            )
            ext in INSTALLABLE_APK_EXTS -> scope.launch {
                openSentAttachment(
                    context,
                    AgentAttachment(
                        fileName = name,
                        containerPath = path,
                        localPath = "",
                        mimeType = ApkInstaller.APK_MIME_TYPE,
                        sizeBytes = 0L,
                        isImage = false
                    ),
                    agentViewModel.fileAccess
                )
            }
            else -> openFile(path, 0, true)
        }
    }

    // 终端 / Git：大屏在右栏内开合切换，窄窗跳全屏页。
    val openWorkbench: (WorkbenchPaneKind) -> Unit = { target ->
        if (expanded) {
            val next = if (paneKind == target) WorkbenchPaneKind.NONE else target
            // 从编辑器切走（含再点一次图标收起）同样会丢掉未保存的修改，走同一套确认。
            if (paneKind == WorkbenchPaneKind.EDITOR && next != WorkbenchPaneKind.EDITOR) {
                editorLeaveGuard.requestLeave { paneKind = next }
            } else {
                paneKind = next
            }
        } else {
            val route = when (target) {
                WorkbenchPaneKind.TERMINAL -> "terminal"
                WorkbenchPaneKind.GIT -> "git"
                WorkbenchPaneKind.BROWSER -> "browser"
                else -> "chat"
            }
            navController.navigate(route)
        }
    }

    // 侧栏内容：modal 抽屉与大屏常驻栏共用同一份，不在两处重复几十行参数。
    val drawerBody: @Composable () -> Unit = {
        ChatDrawerContent(
            sessions = sessions,
            currentSessionId = currentSessionId,
            agentStates = agentStates,
            awaitingPermissionSessionIds = awaitingPermissionSessionIds,
            subSessionsByParent = subSessionsByParent,
            browseState = browseState,
            expandedPaths = expandedPaths,
            expandingPath = expandingPath,
            fileOpPaths = fileOpPaths,
            clipboard = browseClipboard,
            pasteConflict = pasteConflict,
            onToggleExpand = { agentViewModel.toggleExpand(it) },
            onOpenFile = openTreeEntry,
            onRefreshBrowse = { agentViewModel.refreshBrowse() },
            onCreateFile = { parent, name ->
                agentViewModel.createBrowseFile(parent, name) { ok ->
                    if (!ok) toastFileOpFailed(context, R.string.file_browser_create_failed)
                }
            },
            onCreateFolder = { parent, name ->
                agentViewModel.createBrowseFolder(parent, name) { ok ->
                    if (!ok) toastFileOpFailed(context, R.string.file_browser_create_failed)
                }
            },
            onRenameEntry = { path, newName ->
                agentViewModel.renameBrowseEntry(path, newName) { ok ->
                    if (!ok) toastFileOpFailed(context, R.string.file_browser_rename_failed)
                }
            },
            onDeleteEntry = { path ->
                agentViewModel.deleteBrowseEntry(path) { ok ->
                    if (!ok) toastFileOpFailed(context, R.string.file_browser_delete_failed)
                }
            },
            onCopyEntry = { path, name ->
                agentViewModel.copyBrowseEntry(path, name)
            },
            onCutEntry = { path, name ->
                agentViewModel.cutBrowseEntry(path, name)
            },
            onPasteEntry = { targetDir, onResult ->
                agentViewModel.pasteBrowseEntry(targetDir, onResult)
            },
            onClearClipboard = { agentViewModel.clearBrowseClipboard() },
            onOpenExternal = { path ->
                scope.launch { openInExternalFileManager(context, path, agentViewModel.fileAccess) }
            },
            onPasteOverwrite = { agentViewModel.pasteBrowseEntryOverwrite() },
            onCancelPasteOverwrite = { agentViewModel.clearPasteConflict() },
            onSelect = {
                agentViewModel.selectSession(it.id)
                if (!permanentDrawer) scope.launch { drawerState.close() }
            },
            onDelete = { agentViewModel.deleteSession(it.id) },
            onDeleteSessions = { agentViewModel.deleteSessions(it) },
            onRename = { session, title -> agentViewModel.renameSession(session.id, title) },
            onTogglePin = { agentViewModel.togglePinSession(it.id) },
            onExport = { session ->
                pendingExportSessionId = session.id
                val safeTitle = session.title.replace(Regex("[^\\w\\u4e00-\\u9fa5\\-]"), "_")
                sessionExportLauncher.launch("aimax-session-$safeTitle-${System.currentTimeMillis()}.tar.gz")
            },
            onNavigateToBrowser = {
                openWorkbench(WorkbenchPaneKind.BROWSER)
                if (!permanentDrawer) scope.launch { drawerState.close() }
            },
            onNavigateToSettings = {
                navController.navigate("settings")
                if (!permanentDrawer) scope.launch { drawerState.snapTo(DrawerValue.Closed) }
            },
            onNavigateToPlugins = {
                navController.navigate("settings?section=plugins&from=chat")
                if (!permanentDrawer) scope.launch { drawerState.snapTo(DrawerValue.Closed) }
            },
            pluginEntries = visibleDrawerPluginEntries,
            filePluginEntries = fileTreePluginEntries,
            sessionPluginEntries = sessionPluginEntries,
            pluginLanguageTag = pluginLanguageTagForSlots,
            onPluginEntry = { entry -> runPluginEntry(entry, com.nox.feature.plugin.presentation.PluginEntryContext()) },
            onExportPluginPackage = { entry ->
                scope.launch {
                    val msg = exportPluginPackage(entry.pluginId, false)
                    if (msg != null) pluginActionMessage = msg
                }
            },
            onSharePluginPackage = { entry ->
                scope.launch {
                    val msg = exportPluginPackage(entry.pluginId, true)
                    if (msg != null) pluginActionMessage = msg
                }
            },
            onHidePluginEntry = { entry ->
                scope.launch {
                    pluginDrawerDeps.pluginDrawerVisibilityRepository()
                        .setVisible(entry.key, false)
                }
            },
            morePluginsRowVisible = com.nox.feature.plugin.presentation.MORE_PLUGINS_ROW_KEY !in
                hiddenDrawerPluginKeys,
            onSessionPluginEntry = { session, entry ->
                runPluginEntry(
                    entry,
                    com.nox.feature.plugin.presentation.PluginEntryContext(sessionId = session.id)
                )
            },
            onNavigateToRoles = {
                navController.navigate("settings?section=roles&from=chat")
                if (!permanentDrawer) scope.launch { drawerState.snapTo(DrawerValue.Closed) }
            },
            searchQuery = chatSearchQuery,
            searchState = chatSearchState,
            onSearchQueryChange = { agentViewModel.updateChatSearchQuery(it) },
            onClearSearch = { agentViewModel.clearChatSearch() },
            onOpenSearchHit = { hit ->
                agentViewModel.openChatSearchHit(hit)
                if (!permanentDrawer) scope.launch { drawerState.close() }
            }
        )
    }

    // 页面主体（NavHost）：大屏放进 Row 的右侧，窄窗放进 modal 抽屉容器里。
    val navBody: @Composable () -> Unit = {
        NavHost(
            navController = navController,
            startDestination = "chat",
            // 过渡期间退场页会向左移出自身区域，大屏下不夹住会画到左侧常驻会话侧栏上。
            modifier = Modifier.fillMaxSize().clipToBounds(),
            enterTransition = { pageEnter(forward = true) },
            exitTransition = { pageExit(forward = true) },
            popEnterTransition = { pageEnter(forward = false) },
            popExitTransition = { pageExit(forward = false) }
        ) {
            composable("chat") {
                // 聊天区内覆盖 LocalUriHandler：Markdown 链接点击默认经此 handler 派发。
                // 文件路径类链接（无 scheme 或 file://）拦下来跳编辑器，其余（http/https 等）仍走系统浏览器。
                val defaultUriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                val fileUriHandler = remember(defaultUriHandler, expanded) {
                    FileAwareUriHandler(defaultUriHandler) { filePath, line ->
                        openFile(filePath, line, false)
                    }
                }
                val paneOpen = expanded && paneKind != WorkbenchPaneKind.NONE
                // 聊天列表是否超出视口、视口顶部是哪条：由 AIChatPanel 回写，导航器据此决定显不显示、停在哪
                val chatScrollable = remember { mutableStateOf(false) }
                val chatAnchor = remember { mutableStateOf<String?>(null) }
                // 拖动把手时要把位移像素换算成分栏比例，所以记下容器实测宽度与左栏宽度。
                var rowWidthPx by remember { mutableIntStateOf(0) }
                var leftPaneWidthPx by remember { mutableIntStateOf(0) }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .onSizeChanged { rowWidthPx = it.width }
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .weight(if (paneOpen) paneSplit else 1f)
                                .onSizeChanged { leftPaneWidthPx = it.width }
                        ) {
                            CompositionLocalProvider(
                                androidx.compose.ui.platform.LocalUriHandler provides fileUriHandler
                            ) {
                                AIChatPanel(
                                    viewModel = agentViewModel,
                                    settingsViewModel = settingsViewModel,
                                    workspaceViewModel = workspaceViewModel,
                                    onOpenDrawer = { scope.launch { drawerState.open() } },
                                    showMenuButton = !permanentDrawer,
                                    browserUserAgent = chatBrowserUserAgent,
                                    onNavigateToTerminal = { openWorkbench(WorkbenchPaneKind.TERMINAL) },
                                    onNavigateToGit = { openWorkbench(WorkbenchPaneKind.GIT) },
                                    onNavigateToBrowser = { openWorkbench(WorkbenchPaneKind.BROWSER) },
                                    pluginEntries = headerPluginEntries,
                                    welcomePluginEntries = welcomePluginEntries,
                                    pluginLanguageTag = pluginLanguageTagForSlots,
                                    onPluginEntry = { entry ->
                                        runPluginEntry(
                                            entry,
                                            com.nox.feature.plugin.presentation.PluginEntryContext()
                                        )
                                    },
                                    onNavigateToProviders = {
                                        navController.navigate("settings?section=providers&from=chat")
                                    },
                                    onNavigateToMcp = {
                                        navController.navigate("settings?section=mcp&from=chat")
                                    },
                                    onOpenWorkspaceBrowser = { rootPath, sessionId ->
                                        navController.navigate(
                                            "workspace-files?root=" + android.net.Uri.encode(rootPath) +
                                                "&session=" + android.net.Uri.encode(sessionId)
                                        )
                                    },
                                    terminalActive = paneOpen && paneKind == WorkbenchPaneKind.TERMINAL,
                                    gitActive = paneOpen && paneKind == WorkbenchPaneKind.GIT,
                                    browserActive = paneOpen && paneKind == WorkbenchPaneKind.BROWSER,
                                    onboardingStep = if (onboardingUiState.active) onboardingUiState.step else null,
                                    onSelectModelInOnboarding = {
                                        if (onboardingUiState.active && onboardingUiState.step == OnboardingStep.SIMULATE_CHOOSE_MODEL) {
                                            onboardingCoordinator.nextStep()
                                        }
                                    },
                                    onDismissModelSheetInOnboarding = {
                                        if (onboardingUiState.active && onboardingUiState.step == OnboardingStep.SIMULATE_CHOOSE_MODEL) {
                                            onboardingCoordinator.goToStep(OnboardingStep.OPEN_MODEL_PICKER)
                                        }
                                    },
                                    chatScrollableState = chatScrollable,
                                    chatAnchorState = chatAnchor,
                                    onEnterTouchLock = onEnterTouchLock
                                )
                            }
                            // 消息导航：贴在聊天列右缘、垂直居中，长按展开气泡选择器
                            com.nox.feature.agent.presentation.component.MessageNavigatorLayer(
                                viewModel = agentViewModel,
                                scrollable = chatScrollable.value,
                                anchorMessageId = chatAnchor.value,
                                modifier = Modifier.align(androidx.compose.ui.Alignment.CenterEnd)
                            )
                        }
                        if (paneOpen) {
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            WorkbenchPaneContent(
                                kind = paneKind,
                                editorPath = paneEditorPath,
                                editorLine = paneEditorLine,
                                onClose = { paneKind = WorkbenchPaneKind.NONE },
                                onOpenFile = { path -> openFile(path, 0, false) },
                                // rc5 的平板右栏脏状态确认：主分支把调用重构进了 if (paneOpen)，
                                // 故把该参数落在这里，而不是保留旧位置那份重复调用
                                editorLeaveGuard = editorLeaveGuard,
                                modifier = Modifier.weight(1f - paneSplit)
                            )
                        }
                    }
                    if (paneOpen && leftPaneWidthPx > 0) {
                        VerticalSplitHandle(
                            anchorX = leftPaneWidthPx,
                            onDragDelta = { dx ->
                                if (rowWidthPx > 0) {
                                    paneSplit = (paneSplit + dx / rowWidthPx)
                                        .coerceIn(MIN_PANE_SPLIT, MAX_PANE_SPLIT)
                                }
                            }
                        )
                    }
                    // 插件整屏接管：叠在聊天内容之上、抽屉之下，抽屉仍能滑出盖住它。
                    // 没有插件声明接管时它不画任何东西。
                    com.nox.feature.plugin.dsl.PluginScreenOverlay(target = com.nox.feature.plugin.domain.PluginScreenTargets.CHAT)
                }
            }
            composable(
                "settings?section={section}&from={from}",
                arguments = listOf(
                    androidx.navigation.navArgument("section") {
                        type = androidx.navigation.NavType.StringType
                        defaultValue = ""
                    },
                    androidx.navigation.navArgument("from") {
                        type = androidx.navigation.NavType.StringType
                        defaultValue = ""
                    }
                )
            ) { entry ->
                val initialSectionKey = entry.arguments?.getString("section").orEmpty()
                // 从聊天页快捷入口进来的：返回时直接回聊天，不代开侧栏抽屉。
                val fromChat = entry.arguments?.getString("from") == "chat"
                // 复用 Activity 级 settingsViewModel（MainActivity 顶部已创建并 init），
                // 避免进入设置页时再建一个 NavBackStackEntry 级实例、重复跑 init 与 9 路 flow 订阅，
                // 这是侧边栏点设置「卡一下」的主因。
                CompactTypography(0.9f) {
                SettingsScreen(
                    initialSectionKey = initialSectionKey,
                    viewModel = settingsViewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                        // 大屏返回聊天页后侧栏本就常驻；从聊天快捷入口进来的也不弹抽屉。
                        if (!expanded && !fromChat) scope.launch { drawerState.open() }
                    },
                    onStopAllAndCloseTerminal = { agentViewModel.stopAllAndCloseTerminal() },
                    onOpenSessionInWorkspace = { targetWs, sessionId ->
                        agentViewModel.prepareFollowSession(targetWs.path, sessionId)
                        if (currentWorkspace?.path != targetWs.path) {
                            workspaceViewModel.selectWorkspace(targetWs.name)
                        }
                        navController.popBackStack()
                    },
                    onFollowMovedSession = { targetWs, sessionId ->
                        agentViewModel.prepareFollowSession(targetWs.path, sessionId)
                        if (currentWorkspace?.path != targetWs.path) {
                            workspaceViewModel.selectWorkspace(targetWs.name)
                        }
                    },
                    onSessionsMutated = { agentViewModel.ensureCurrentSessionStillInWorkspace() },
                    onRerunOnboarding = {
                        // 从设置页「重新运行引导」：清状态回 in_progress、激活引导并回聊天页。
                        scope.launch {
                            onboardingRepository.resetToInProgress()
                            onboardingCoordinator.resetAndStart()
                            navController.navigate("chat") {
                                popUpTo("chat") { inclusive = false }
                            }
                        }
                    },
                    onboardingStep = onboardingUiState.step.takeIf { onboardingUiState.active },
                    onOnboardingModelAdded = {
                        if (onboardingUiState.active && onboardingUiState.step == OnboardingStep.SIMULATE_FETCH_DIALOG) {
                            navController.popBackStack()
                            onboardingCoordinator.nextStep()
                        }
                    },
                    onOnboardingDismissFetchDialog = {
                        if (onboardingUiState.active && onboardingUiState.step == OnboardingStep.SIMULATE_FETCH_DIALOG) {
                            onboardingCoordinator.goToStep(OnboardingStep.PROVIDER_FETCH_MODELS)
                        }
                    }
                )
                }
            }
            composable("terminal") { entry ->
                val terminalViewModel: TerminalViewModel = hiltViewModel()
                TerminalScreen(
                    viewModel = terminalViewModel,
                    onNavigateBack = {
                        // 退场期间仍可能收到点击，不能弹出已经成为当前页的聊天首页。
                        if (navController.currentBackStackEntry === entry) {
                            navController.popBackStack()
                        }
                    }
                )
            }
            composable(
                "workspace-files?root={root}&session={session}",
                arguments = listOf(
                    androidx.navigation.navArgument("root") {
                        type = androidx.navigation.NavType.StringType
                        defaultValue = ""
                    },
                    androidx.navigation.navArgument("session") {
                        type = androidx.navigation.NavType.StringType
                        defaultValue = ""
                    }
                )
            ) { entry ->
                // 路由参数经过 Uri.encode，取出后需解码还原成原始路径。
                val rootPath = entry.arguments?.getString("root").orEmpty()
                    .let { if (it.isBlank()) null else android.net.Uri.decode(it) }
                val sessionId = entry.arguments?.getString("session").orEmpty()
                    .let { if (it.isBlank()) "" else android.net.Uri.decode(it) }
                CompactTypography(0.9f) {
                    WorkspaceBrowserScreen(
                        sessionId = sessionId,
                        rootPath = rootPath,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
            }
            composable("browser") {
                val browserViewModel: com.nox.feature.browser.presentation.BrowserViewModel = hiltViewModel()
                CompactTypography(0.9f) {
                BrowserScreen(
                    browserManager = browserViewModel.browserManager,
                    onNavigateBack = { navController.popBackStack() }
                )
                }
            }
            composable("git") {
                val gitViewModel: GitViewModel = hiltViewModel()
                GitScreen(
                    viewModel = gitViewModel,
                    onNavigateToCredentials = { navController.navigate("credentials") },
                    onNavigateBack = { navController.popBackStack() },
                    onOpenFile = { path -> openFile(path, 0, false) }
                )
            }
            composable("credentials") {
                val credentialViewModel: com.nox.feature.credentials.presentation.CredentialViewModel = hiltViewModel()
                CredentialScreen(
                    viewModel = credentialViewModel,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            composable(
                route = "editor?path={path}&line={line}&drawer={drawer}",
                arguments = listOf(
                    navArgument("path") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("line") {
                        type = NavType.IntType
                        defaultValue = 0
                    },
                    navArgument("drawer") {
                        type = NavType.BoolType
                        defaultValue = false
                    }
                )
            ) { entry ->
                // 从侧边栏文件页进入时返回要重新弹出抽屉（否则看完一个文件就得重新拉开抽屉进目录）；
                // 从聊天区链接进入时返回应回到聊天，不弹抽屉。
                val openDrawerOnBack = entry.arguments?.getBoolean("drawer") ?: false
                CodeEditorScreen(
                    path = entry.arguments?.getString("path").orEmpty(),
                    initialLine = entry.arguments?.getInt("line") ?: 0,
                    onBack = {
                        navController.popBackStack()
                        if (openDrawerOnBack && !expanded) scope.launch { drawerState.open() }
                    },
                    pluginEntries = editorPluginEntries,
                    pluginLanguageTag = pluginLanguageTagForSlots,
                    onPluginEntry = { entry, context -> runPluginEntry(entry, context) }
                )
            }
            // 右侧「项目工具」抽屉的「添加工具」与工具详情。
            // 这两个路由原先漏了：抽屉里点「添加工具」只把抽屉关掉，什么都不打开，
            // AllToolsScreen / ToolDetailScreen 成了没人调用的死代码。
            composable("plugin_all_tools") {
                val allTools by projectToolsViewModel.allPluginTools.collectAsStateWithLifecycle()
                val projectTools by projectToolsViewModel.projectTools.collectAsStateWithLifecycle()
                val enabledKeys = remember(projectTools) { projectTools.map { it.toolKey }.toSet() }

                com.nox.feature.plugin.presentation.drawer.AllToolsScreen(
                    availableTools = allTools,
                    enabledToolKeys = enabledKeys,
                    languageTag = pluginLanguageTagForSlots,
                    onBack = { navController.popBackStack() },
                    onAddTool = { tool -> projectToolsViewModel.addToolToProject(tool, pluginLanguageTagForSlots) },
                    onRemoveTool = { tool -> projectToolsViewModel.removeToolFromProject(tool.key) },
                    onViewDetail = { tool ->
                        projectToolsViewModel.selectTool(tool)
                        navController.navigate("plugin_tool_detail/${android.net.Uri.encode(tool.key)}")
                    }
                )
            }
            composable("plugin_tool_detail/{toolKey}") { backStackEntry ->
                val toolKey = backStackEntry.arguments?.getString("toolKey").orEmpty()
                LaunchedEffect(toolKey) {
                    projectToolsViewModel.selectToolByKey(toolKey)
                }
                val tool by projectToolsViewModel.selectedTool.collectAsStateWithLifecycle()

                BackHandler { returnFromToolDetail() }
                // bridgeFactory 是普通 lambda，不是 @Composable，读不了 MaterialTheme，
                // 主题得在组合作用域里先算好再闭包带进去。
                val pageDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
                val selected = tool
                if (selected != null) {
                    com.nox.feature.plugin.presentation.drawer.ToolDetailScreen(
                        tool = selected,
                        languageTag = pluginLanguageTagForSlots,
                        bridgeFactory = { page, post, onClose ->
                            pluginsViewModel.createWebBridge(
                                page = page,
                                pluginVersion = page.pluginVersion,
                                languageTag = pluginLanguageTagForSlots,
                                theme = { if (pageDark) "dark" else "light" },
                                onClosePage = onClose,
                                post = post
                            )
                        },
                        onBack = returnFromToolDetail
                    )
                } else {
                    com.nox.feature.plugin.presentation.drawer.ToolUnavailableScreen(
                        onBack = returnFromToolDetail
                    )
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalOnboardingTargetRegistry provides onboardingRegistry,
        LocalImageViewer provides drawerImageViewerState,
        // 插件样式令牌在这里统一下发：大屏常驻侧栏与抽屉两套布局都能收到，
        // 不需要在每个屏幕/侧栏入口各披一层。
        com.nox.feature.plugin.dsl.LocalChatInputStyle provides pluginChatInputStyle,
        com.nox.feature.plugin.dsl.LocalPluginUiStyle provides pluginUiStyle
    ) {
    Box(modifier = Modifier.fillMaxSize()) {
    // 文件树里点开的图片走这个查看器；聊天面板自带一个，两层互不影响。
    ImageViewerHost(state = drawerImageViewerState, load = drawerImageLoad)
    if (expanded) {
        // 大屏不套 ModalNavigationDrawer：侧栏常驻在左，抽屉那套 scrim / 手势 / 锚点在这里完全用不上。
        // 侧栏只在聊天页展开：设置页自己就是「菜单 + 详情」两栏，外面再套一层会话侧栏就成了三栏。
        // 宽度走补间而不是直接增删，否则右侧区域宽度突变，切页时会明显闪一下；
        // 时长与页面过渡取同一个值，两段动画同时收尾。
        val sidebarWidth by animateDpAsState(
            targetValue = if (currentRoute == "chat") drawerWidth() else 0.dp,
            animationSpec = tween(durationMillis = PAGE_MOTION_MS),
            label = "sidebar-width"
        )
        // 侧栏完全收起后整棵子树离开组合，要拿 SaveableStateHolder 接住内部状态，
        // 否则每次从设置页回来 tab 都跳回「会话」、文件树滚动位置也丢。
        val sidebarStateHolder = rememberSaveableStateHolder()
        Row(modifier = Modifier.fillMaxSize()) {
            if (sidebarWidth > 0.dp) {
                Box(
                    modifier = Modifier
                        .width(sidebarWidth)
                        .fillMaxHeight()
                        .clipToBounds()
                ) {
                    // 内容按完整宽度渲染再裁剪：收起过程中不去重排侧栏内部布局。
                    Box(
                        modifier = Modifier
                            .width(drawerWidth())
                            .fillMaxHeight()
                    ) {
                        sidebarStateHolder.SaveableStateProvider("chat-sidebar") {
                            drawerBody()
                        }
                    }
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            Box(modifier = Modifier.weight(1f)) {
                navBody()
            }
        }
    } else {
        // 右侧抽屉：插件贡献的项目工具，从屏幕右缘滑出。
        val rightDrawerSheet: @Composable () -> Unit = {
            ModalDrawerSheet(
                drawerShape = RectangleShape,
                drawerContainerColor = settingsPageBackground(),
                drawerTonalElevation = 0.dp,
                modifier = Modifier.width(drawerWidth())
            ) {
                val tools by projectToolsViewModel.projectTools.collectAsStateWithLifecycle()
                val activeTools by projectToolsViewModel.activePluginTools
                    .collectAsStateWithLifecycle()
                val toolsMap = remember(activeTools) { activeTools.associateBy { it.key } }

                com.nox.feature.plugin.presentation.drawer.ProjectToolsDrawer(
                    workspacePath = projectToolsViewModel.currentWorkspacePath,
                    tools = tools,
                    pluginToolsMap = toolsMap,
                    onOpenToolDetail = { tool, _ ->
                        reopenRightDrawerOnDetailBack = true
                        scope.launch { rightDrawerState.close() }
                        projectToolsViewModel.selectTool(tool)
                        navController.navigate("plugin_tool_detail/${android.net.Uri.encode(tool.key)}")
                    },
                    onOpenAllTools = {
                        scope.launch { rightDrawerState.close() }
                        navController.navigate("plugin_all_tools")
                    }
                )
            }
        }

        ModalNavigationDrawer(
            drawerState = drawerState,
            // 仅在聊天页启用手势滑出；其他页面禁止（但已打开时始终可关闭）。
            // 防误触激活时同样禁止：遮罩拦不住抽屉的边缘滑出手势，
            // 否则从左缘往右划会把侧栏拉出来，防误触失去意义。
            gesturesEnabled = (currentRoute == "chat" || drawerState.isOpen) && !touchLockActive,
            drawerContent = {
                ModalDrawerSheet(
                    drawerShape = RectangleShape,
                    drawerContainerColor = settingsPageBackground(),
                    drawerTonalElevation = 0.dp,
                    modifier = Modifier.width(drawerWidth())
                ) {
                    drawerBody()
                }
            }
        ) {
            // 右侧抽屉必须放在左侧抽屉内层：外层的 ModalNavigationDrawer 会消费水平拖拽，
            // 反过来包会让右滑手势永远收不到事件。
            com.nox.core.ui.EndModalDrawer(
                state = rightDrawerState,
                // 右侧抽屉同理：防误触期间连滑出手势一起禁掉。
                gesturesEnabled = currentRoute == "chat" && !touchLockActive,
                drawerWidth = drawerWidth(),
                drawerContent = { rightDrawerSheet() }
            ) {
                navBody()
            }
        }

        // 插件槽位打开的页面：必须放在抽屉之后，后写的才会画在上面盖住侧栏
        // （早先它排在 Box 之前，被 ModalNavigationDrawer 与 scrim 遮住，表现为点开闪一下就没）。
        // 同时留在主窗口内而不是 Dialog 独立窗口——全局背景水印是叠在 AppNavigation 之上的，
        // 放进 Dialog 就收不到水印，插件页会变成一块固定纯色。
        activePluginEntryPage?.let { page ->
            com.nox.feature.plugin.presentation.PluginPageHost(
                page = page,
                languageTag = pluginLanguageTagForSlots,
                pluginsViewModel = pluginsViewModel,
                onClose = { activePluginEntryPage = null }
            )
        }
    }

    // 检查更新弹窗（全局宿主：自动检测与关于页手动检查共用，覆盖所有页面）
    val updateCheckState by settingsViewModel.updateCheckState.collectAsStateWithLifecycle()
    val updateCheckVisible by settingsViewModel.updateCheckVisible.collectAsStateWithLifecycle()
    if (agreementAccepted && updateCheckVisible && updateCheckState != UpdateCheckUiState.Idle) {
        val version = remember {
            runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
            }.getOrDefault("unknown")
        }
        UpdateCheckDialog(
            state = updateCheckState,
            currentVersion = version,
            canInstallInApp = settingsViewModel.inAppInstallSupported,
            onDismiss = { settingsViewModel.dismissUpdateCheck() },
            onOpenRelease = { tag ->
                openUrl(context, githubReleaseUrl(tag))
                settingsViewModel.dismissUpdateCheck()
            },
            onDownload = { settingsViewModel.downloadAndInstall() }
        )
    }

    // 首次启动引导覆层（覆盖所有路由之上，全程常驻顶层，页面切换平滑过渡绝不闪烁）。
    if (agreementAccepted && onboardingUiState.active) {
        OnboardingOverlay(
            stateHolder = onboardingStateHolder,
            coordinator = onboardingCoordinator,
            registry = onboardingRegistry,
            onNextStep = {
                val step = onboardingStateHolder.state.value.step
                when (step) {
                    OnboardingStep.OPEN_SIDEBAR -> {
                        scope.launch { drawerState.open() }
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.ENTER_SETTINGS -> {
                        navController.navigate("settings")
                        scope.launch { drawerState.snapTo(DrawerValue.Closed) }
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.CONFIG_PROVIDER -> {
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.PROVIDER_ADD -> {
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.PROVIDER_CONFIG_INFO -> {
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.PROVIDER_FETCH_MODELS -> {
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.SIMULATE_FETCH_DIALOG -> {
                        val current = settingsViewModel.providers.value.firstOrNull()
                        if (current != null && current.models.isEmpty()) {
                            settingsViewModel.saveProvider(current.copy(models = listOf("deepseek-v4-flash")))
                        }
                        navController.popBackStack()
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.OPEN_MODEL_PICKER -> {
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.SIMULATE_CHOOSE_MODEL -> {
                        val current = settingsViewModel.providers.value.firstOrNull()
                        if (current != null && current.models.isNotEmpty()) {
                            agentViewModel.setSessionProviderModel(current.id, current.effectiveModel.ifEmpty { current.models.first() })
                        }
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.SEND_MESSAGE -> {
                        onboardingCoordinator.complete()
                    }
                }
            },
            onTargetClick = {
                val step = onboardingStateHolder.state.value.step
                when (step) {
                    OnboardingStep.OPEN_SIDEBAR -> {
                        scope.launch { drawerState.open() }
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.ENTER_SETTINGS -> {
                        navController.navigate("settings")
                        scope.launch { drawerState.snapTo(DrawerValue.Closed) }
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.CONFIG_PROVIDER -> {
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.PROVIDER_ADD -> {
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.PROVIDER_CONFIG_INFO -> {
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.PROVIDER_FETCH_MODELS -> {
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.SIMULATE_FETCH_DIALOG -> {
                        val current = settingsViewModel.providers.value.firstOrNull()
                        if (current != null && current.models.isEmpty()) {
                            settingsViewModel.saveProvider(current.copy(models = listOf("deepseek-v4-flash")))
                        }
                        navController.popBackStack()
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.OPEN_MODEL_PICKER -> {
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.SIMULATE_CHOOSE_MODEL -> {
                        val current = settingsViewModel.providers.value.firstOrNull()
                        if (current != null && current.models.isNotEmpty()) {
                            agentViewModel.setSessionProviderModel(current.id, current.effectiveModel.ifEmpty { current.models.first() })
                        }
                        onboardingCoordinator.nextStep()
                    }
                    OnboardingStep.SEND_MESSAGE -> {
                        onboardingCoordinator.complete()
                    }
                }
            }
        )
    }
    }
    }
}

/** 侧边栏文件页写操作失败提示（新建 / 重命名 / 删除共用）。 */
private fun toastFileOpFailed(context: android.content.Context, messageRes: Int) {
    Toast.makeText(context, context.getString(messageRes), Toast.LENGTH_SHORT).show()
}

/**
 * 聊天区 Markdown 链接处理：把「容器文件路径」链接拦下来交给 [onOpenFile] 打开编辑器，
 * 其余（http/https/mailto 等网址）委托给系统默认 [delegate]（浏览器）。
 *
 * 约定：AI 用 `[显示文本](路径)` 输出可点击路径，路径可带 `:行号` 后缀（如 `~/workspace/a.kt:42`）。
 */
private class FileAwareUriHandler(
    private val delegate: androidx.compose.ui.platform.UriHandler,
    private val onOpenFile: (path: String, line: Int) -> Unit
) : androidx.compose.ui.platform.UriHandler {
    override fun openUri(uri: String) {
        val filePath = asChatFilePath(uri)
        if (filePath == null) {
            delegate.openUri(uri)
            return
        }
        val (path, line) = splitPathAndLine(filePath)
        onOpenFile(path, line)
    }
}

/** 带 `//` 的层级式 scheme：`http://`、`https://`、`file://`、`content://` 等。 */
private val HIERARCHICAL_SCHEME = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*)://")

/**
 * 不带 `//` 的网址型 scheme 只能白名单枚举：scheme 语法允许 `.`，因此工作区根目录下的
 * 文件链接 `notes.md:12` 与 `mailto:x` 在语法上无从区分，按「有冒号即网址」判定会让
 * 这类链接被丢给浏览器而点不开。
 */
private val OPAQUE_URL_SCHEME = Regex(
    "^(mailto|tel|sms|smsto|geo|data|market|intent|about|javascript):",
    RegexOption.IGNORE_CASE
)

private val TRAILING_LINE = Regex("^(.*):(\\d+)$")

/** 文件树里点击即在内置查看器预览的图片格式（与 sendFile 的图片判定一致）。 */
private val PREVIEWABLE_IMAGE_EXTS = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp")

/** 文件树里点击即调系统安装器的安装包格式。 */
private val INSTALLABLE_APK_EXTS = setOf("apk", "apks", "xapk")

/** 聊天区链接目标 → 归一化后的文件路径；判定为网址（非 `file` scheme）时返回 null。 */
internal fun asChatFilePath(uri: String): String? {
    val hierarchical = HIERARCHICAL_SCHEME.find(uri)?.groupValues?.get(1)?.lowercase()
    return when {
        hierarchical == "file" -> android.net.Uri.decode(uri.removePrefix("file://"))
        hierarchical != null -> null // http/https/content 等交给系统
        OPAQUE_URL_SCHEME.containsMatchIn(uri) -> null // mailto/tel 等
        else -> uri // 容器绝对路径或相对工作区路径，含 `notes.md:12` 这种纯文件名
    }
}

/** 拆出可选的 `:行号` 后缀；无则行号为 0。 */
internal fun splitPathAndLine(path: String): Pair<String, Int> {
    val cleaned = path.substringBefore('#').trim()
    val m = TRAILING_LINE.find(cleaned) ?: return cleaned to 0
    return m.groupValues[1] to (m.groupValues[2].toIntOrNull() ?: 0)
}

/** 只暴露 BrowserManager 供 UI 读取当前 UA。 */
@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
interface BrowserUserAgentEntryPoint {
    fun browserManager(): com.nox.feature.agent.domain.tool.browser.BrowserManager
}

/** 抽屉插件区的可见性与插件包导出所需的单例。 */
@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
interface PluginDrawerEntryPoint {
    fun pluginDrawerVisibilityRepository():
        com.nox.feature.settings.data.repository.PluginDrawerVisibilityRepository

    fun pluginPackageExporter(): com.nox.feature.plugin.data.PluginPackageExporter

    fun pluginManager(): com.nox.feature.plugin.domain.PluginManager
}
