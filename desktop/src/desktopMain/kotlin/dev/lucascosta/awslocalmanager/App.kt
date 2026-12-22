package dev.lucascosta.awslocalmanager

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import dev.lucascosta.awslocalmanager.components.SideNav
import dev.lucascosta.awslocalmanager.components.TopBar
import dev.lucascosta.awslocalmanager.components.UpdateDialog
import dev.lucascosta.awslocalmanager.constants.AppConstants
import dev.lucascosta.awslocalmanager.constants.AppConstants.APP_ICON_RESOURCE
import dev.lucascosta.awslocalmanager.constants.AppConstants.APP_NAME
import dev.lucascosta.awslocalmanager.constants.AppConstants.WINDOW_HEIGHT_DP
import dev.lucascosta.awslocalmanager.constants.AppConstants.WINDOW_WIDTH_DP
import dev.lucascosta.awslocalmanager.data.model.aws.ResourceRegistry
import dev.lucascosta.awslocalmanager.data.model.resources.DynamoDbResource
import dev.lucascosta.awslocalmanager.data.model.resources.ElastiCacheResource
import dev.lucascosta.awslocalmanager.data.model.resources.GlueRegistryResource
import dev.lucascosta.awslocalmanager.data.model.resources.GlueSchemaResource
import dev.lucascosta.awslocalmanager.data.model.resources.MskClusterResource
import dev.lucascosta.awslocalmanager.data.model.resources.MskTopicResource
import dev.lucascosta.awslocalmanager.data.model.resources.S3Resource
import dev.lucascosta.awslocalmanager.data.model.resources.SnsResource
import dev.lucascosta.awslocalmanager.data.model.resources.SnsSubscriptionResource
import dev.lucascosta.awslocalmanager.data.model.resources.SqsResource
import dev.lucascosta.awslocalmanager.data.model.resources.SsmParameterResource
import dev.lucascosta.awslocalmanager.data.model.resources.StepFunctionsResource
import dev.lucascosta.awslocalmanager.data.remote.EmulatorClient
import dev.lucascosta.awslocalmanager.data.repository.AppPreferences
import dev.lucascosta.awslocalmanager.data.repository.PreferencesRepository
import dev.lucascosta.awslocalmanager.di.appModules
import dev.lucascosta.awslocalmanager.domain.HostProxySupervisor
import dev.lucascosta.awslocalmanager.features.dashboard.DashboardViewModel
import dev.lucascosta.awslocalmanager.features.infrastructure.InfrastructureViewModel
import dev.lucascosta.awslocalmanager.features.inspector.InspectorViewModel
import dev.lucascosta.awslocalmanager.features.inspector.handler.DynamoInspectorHandler
import dev.lucascosta.awslocalmanager.features.inspector.handler.ElastiCacheInspectorHandler
import dev.lucascosta.awslocalmanager.features.inspector.handler.GlueSchemaRegistryInspectorHandler
import dev.lucascosta.awslocalmanager.features.inspector.handler.InspectorHandlerRegistry
import dev.lucascosta.awslocalmanager.features.inspector.handler.MskInspectorHandler
import dev.lucascosta.awslocalmanager.features.inspector.handler.S3InspectorHandler
import dev.lucascosta.awslocalmanager.features.inspector.handler.SqsInspectorHandler
import dev.lucascosta.awslocalmanager.features.inspector.handler.SsmInspectorHandler
import dev.lucascosta.awslocalmanager.features.inspector.handler.StepFunctionsInspectorHandler
import dev.lucascosta.awslocalmanager.features.logs.LogsViewModel
import dev.lucascosta.awslocalmanager.features.project.ProjectSelectorViewModel
import dev.lucascosta.awslocalmanager.features.quick.QuickViewModel
import dev.lucascosta.awslocalmanager.features.running.RunningViewModel
import dev.lucascosta.awslocalmanager.features.settings.SettingsViewModel
import dev.lucascosta.awslocalmanager.features.setup.SetupViewModel
import dev.lucascosta.awslocalmanager.features.skills.SkillsViewModel
import dev.lucascosta.awslocalmanager.features.update.UpdateViewModel
import dev.lucascosta.awslocalmanager.i18n.LocalDashboardStrings
import dev.lucascosta.awslocalmanager.i18n.LocalInspectorStrings
import dev.lucascosta.awslocalmanager.i18n.LocalKafkaPublishStrings
import dev.lucascosta.awslocalmanager.i18n.LocalLanguage
import dev.lucascosta.awslocalmanager.i18n.LocalLogsStrings
import dev.lucascosta.awslocalmanager.i18n.LocalQuickStrings
import dev.lucascosta.awslocalmanager.i18n.LocalSkillsStrings
import dev.lucascosta.awslocalmanager.i18n.LocalStrings
import dev.lucascosta.awslocalmanager.i18n.dashboardStringsForLanguage
import dev.lucascosta.awslocalmanager.i18n.inspectorStringsForLanguage
import dev.lucascosta.awslocalmanager.i18n.kafkaPublishStringsForLanguage
import dev.lucascosta.awslocalmanager.i18n.logsStringsForLanguage
import dev.lucascosta.awslocalmanager.i18n.quickStringsForLanguage
import dev.lucascosta.awslocalmanager.i18n.skillsStringsForLanguage
import dev.lucascosta.awslocalmanager.i18n.stringsForLanguage
import dev.lucascosta.awslocalmanager.navigation.AppNavigation
import dev.lucascosta.awslocalmanager.navigation.Screen
import dev.lucascosta.awslocalmanager.theme.AppTheme
import dev.lucascosta.awslocalmanager.theme.DesktopAppTheme
import org.jetbrains.skia.Image
import org.koin.compose.KoinApplication
import org.koin.compose.koinInject
import java.awt.Desktop
import java.awt.Toolkit
import java.net.URI
import java.util.Locale

fun main() {
    alignLinuxWindowClass()

    ResourceRegistry.register(
        SnsResource,
        S3Resource,
        DynamoDbResource,
        SqsResource,
        StepFunctionsResource,
        SnsSubscriptionResource,
        ElastiCacheResource,
        SsmParameterResource,
        MskClusterResource,
        MskTopicResource,
        GlueRegistryResource,
        GlueSchemaResource,
    )

    InspectorHandlerRegistry.register(SqsInspectorHandler())
    InspectorHandlerRegistry.register(StepFunctionsInspectorHandler())
    InspectorHandlerRegistry.register(DynamoInspectorHandler())
    InspectorHandlerRegistry.register(S3InspectorHandler())
    InspectorHandlerRegistry.register(ElastiCacheInspectorHandler())
    InspectorHandlerRegistry.register(SsmInspectorHandler())
    InspectorHandlerRegistry.register(MskInspectorHandler())
    InspectorHandlerRegistry.register(GlueSchemaRegistryInspectorHandler())

    val appIcon = loadAppIcon()

    application {
        val windowState = WindowState(size = DpSize(WINDOW_WIDTH_DP.dp, WINDOW_HEIGHT_DP.dp))

        Window(
            onCloseRequest = ::exitApplication,
            title = APP_NAME,
            state = windowState,
            icon = appIcon,
        ) {
            KoinApplication(application = { modules(appModules) }) {
                AppRoot()
            }
        }
    }
}

private fun alignLinuxWindowClass() {
    if (!System.getProperty("os.name").lowercase(Locale.ROOT).contains("linux")) return
    // GNOME matches a window to its menu entry by window class, which AWT derives from the main
    // class name. Without this the dock cannot find the entry and falls back to a generic icon.
    runCatching {
        Toolkit.getDefaultToolkit()
        Class.forName("sun.awt.X11.XToolkit")
            .getDeclaredField("awtAppClassName")
            .apply { isAccessible = true }
            .set(null, BuildConfig.LINUX_WINDOW_CLASS)
    }
}

private fun loadAppIcon(): Painter {
    val stream =
        checkNotNull(AppConstants::class.java.getResourceAsStream("/$APP_ICON_RESOURCE")) {
            "Application icon $APP_ICON_RESOURCE is missing from the classpath"
        }
    val bytes = stream.use { it.readBytes() }
    return BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
}

@Composable
fun AppRoot() {
    val emulatorClient: EmulatorClient = koinInject()
    val preferencesRepository: PreferencesRepository = koinInject()
    val settingsViewModel: SettingsViewModel = koinInject()
    val updateViewModel: UpdateViewModel = koinInject()
    val hostProxySupervisor: HostProxySupervisor = koinInject()

    val allViewModels =
        listOf(
            koinInject<DashboardViewModel>(),
            settingsViewModel,
            koinInject<SetupViewModel>(),
            koinInject<ProjectSelectorViewModel>(),
            koinInject<InfrastructureViewModel>(),
            koinInject<RunningViewModel>(),
            koinInject<QuickViewModel>(),
            koinInject<InspectorViewModel>(),
            koinInject<SkillsViewModel>(),
            koinInject<LogsViewModel>(),
            updateViewModel,
        )

    DisposableEffect(Unit) {
        hostProxySupervisor.start()
        onDispose {
            hostProxySupervisor.stop()
            emulatorClient.close()
            allViewModels.forEach { it.onCleared() }
        }
    }

    val prefs by preferencesRepository.preferences.collectAsState(initial = AppPreferences())
    val updateAvailable by updateViewModel.updateAvailable.collectAsState()

    CompositionLocalProvider(
        LocalLanguage provides prefs.language,
        LocalStrings provides stringsForLanguage(prefs.language),
        LocalInspectorStrings provides inspectorStringsForLanguage(prefs.language),
        LocalSkillsStrings provides skillsStringsForLanguage(prefs.language),
        LocalLogsStrings provides logsStringsForLanguage(prefs.language),
        LocalQuickStrings provides quickStringsForLanguage(prefs.language),
        LocalDashboardStrings provides dashboardStringsForLanguage(prefs.language),
        LocalKafkaPublishStrings provides kafkaPublishStringsForLanguage(prefs.language),
    ) {
        DesktopAppTheme(appTheme = prefs.theme) {
            AppContent(
                currentTheme = prefs.theme,
                currentLanguage = prefs.language,
                autoCheckEnv = prefs.autoCheckEnv,
                onThemeToggle = { newTheme -> settingsViewModel.setTheme(newTheme) },
                onLanguageSelected = { lang -> settingsViewModel.setLanguage(lang) },
            )

            updateAvailable?.let { release ->
                UpdateDialog(
                    release = release,
                    onDownload = {
                        runCatching { Desktop.getDesktop().browse(URI(release.releaseUrl)) }
                        updateViewModel.dismissUpdate()
                    },
                    onSkip = { updateViewModel.skipVersion(release.version) },
                    onDismiss = { updateViewModel.dismissUpdate() },
                )
            }
        }
    }
}

@Composable
fun AppContent(
    currentTheme: AppTheme,
    currentLanguage: String,
    autoCheckEnv: Boolean,
    onThemeToggle: (AppTheme) -> Unit,
    onLanguageSelected: (String) -> Unit,
) {
    val dashboardViewModel: DashboardViewModel = koinInject()
    val setupViewModel: SetupViewModel = koinInject()

    val dashboardState by dashboardViewModel.state.collectAsState()

    val initialScreen: Screen =
        remember(autoCheckEnv) {
            if (autoCheckEnv) Screen.Setup else Screen.Dashboard
        }

    var currentScreen by remember { mutableStateOf<Screen>(initialScreen) }
    var isSideNavExpanded by remember { mutableStateOf(false) }

    var prevScreen by remember { mutableStateOf<Screen?>(null) }
    LaunchedEffect(currentScreen) {
        if (currentScreen == Screen.Setup && prevScreen != null) {
            setupViewModel.runChecks()
        }
        prevScreen = currentScreen
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopBar(
                isConnected = dashboardState.isConnected,
                currentTheme = currentTheme,
                currentLanguage = currentLanguage,
                onThemeToggle = onThemeToggle,
                onLanguageSelected = onLanguageSelected,
            )

            Row(modifier = Modifier.fillMaxSize()) {
                SideNav(
                    currentScreen = currentScreen,
                    isExpanded = isSideNavExpanded,
                    onScreenSelected = { currentScreen = it },
                    onToggleExpand = { isSideNavExpanded = !isSideNavExpanded },
                )

                Box(modifier = Modifier.fillMaxSize()) {
                    AppNavigation(
                        currentScreen = currentScreen,
                        onScreenSelected = { currentScreen = it },
                    )
                }
            }
        }
    }
}
