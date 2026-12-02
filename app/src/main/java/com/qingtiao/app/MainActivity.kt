package com.qingtiao.app

import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qingtiao.app.app.QingtiaoApplication
import com.qingtiao.app.presentation.home.HomeViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var repository: PreferencesRepository
    private val screenCaptureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_START
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
            }
            ContextCompat.startForegroundService(this, serviceIntent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = PreferencesRepository(this)
        enableEdgeToEdge()
        setContent {
            QingtiaoTheme {
                QingtiaoRoot(
                    repository = repository,
                    onOpenAccessibilitySettings = {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    onOpenBatterySettings = { DeviceBackgroundSettings.openBatterySettings(this) },
                    onOpenAutoStartSettings = { DeviceBackgroundSettings.openAutoStartSettings(this) },
                    onRequestScreenCapture = {
                        val manager = getSystemService(MediaProjectionManager::class.java)
                        screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
                    },

                )
            }
        }
    }

}

@Composable
fun QingtiaoRoot(
    repository: PreferencesRepository,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAutoStartSettings: () -> Unit,
    onRequestScreenCapture: () -> Unit,
) {
    val context = LocalContext.current
    val appContainer = (context.applicationContext as QingtiaoApplication).container
    val loginUserId = PreferencesRepository.currentUserId(context)
    var showOnboarding by rememberSaveable {
        mutableStateOf(NewUserOnboardingStore.isPending(context, loginUserId))
    }
    if (showOnboarding) {
        NewUserOnboardingScreen(
            onFinish = {
                NewUserOnboardingStore.complete(context, loginUserId)
                showOnboarding = false
            },
        )
        return
    }
    val homeViewModel: HomeViewModel = viewModel(
        key = "home-${loginUserId ?: "anonymous"}",
        factory = HomeViewModel.Factory(
            loadSnapshot = repository::load,
            skipLogRepository = appContainer.skipLogRepository,
            keywordRepository = appContainer.keywordRepository,
            userId = loginUserId ?: "anonymous",
        ),
    )
    val homeUiState by homeViewModel.uiState.collectAsStateWithLifecycle()
    var debugSnapshot by remember { mutableStateOf<SessionDebugSnapshot?>(null) }
    val snapshot = (homeUiState.snapshot ?: repository.load()).let { base ->
        debugSnapshot?.let { base.copy(sessionDebug = it) } ?: base
    }
    var currentTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var screen by rememberSaveable { mutableStateOf(AppScreen.HOME) }
    var guideReturnScreen by rememberSaveable { mutableStateOf(AppScreen.HOME) }
    var showAddKeyword by rememberSaveable { mutableStateOf(false) }
    var showWhitelist by rememberSaveable { mutableStateOf(false) }


    var successMessage by remember { mutableStateOf<String?>(null) }
    var knownLatestLogId by remember { mutableStateOf(repository.lastSeenLogId()) }
    val snackbar = remember { SnackbarHostState() }
    var snackbarJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun reload() { homeViewModel.refresh() }

    fun notify(message: String) {
        snackbar.currentSnackbarData?.dismiss()
        snackbarJob?.cancel()
        snackbarJob = scope.launch { snackbar.showSnackbar(message) }
    }
    fun clearLocalLogs() {
        repository.clearLogs()
        reload()
        notify("跳过记录已清空")
    }
    fun openGuide() {
        if (screen != AppScreen.GUIDE) guideReturnScreen = screen
        screen = AppScreen.GUIDE
    }
    fun closeGuide() { screen = guideReturnScreen }
    fun setScanDuration(seconds: Int) {
        repository.setScanDurationSeconds(seconds)
        reload()
        
        notify("检测时长已设为 ${seconds} 秒")
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                currentTime = System.currentTimeMillis()
                val updated = repository.load()
                val newest = updated.logs.firstOrNull()
                if (newest != null && newest.id != knownLatestLogId) {
                    successMessage = "${newest.appName} · 匹配关键词「${newest.keyword}」"
                    knownLatestLogId = newest.id
                    repository.markLogsSeen(newest.id)
                }
                homeViewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }


    LaunchedEffect(Unit) {
        val newest = snapshot.logs.firstOrNull()
        if (newest != null && newest.id != knownLatestLogId) {
            successMessage = "${newest.appName} · 匹配关键词「${newest.keyword}」"
            knownLatestLogId = newest.id
            repository.markLogsSeen(newest.id)
        }
    }
    LaunchedEffect(successMessage) {
        if (successMessage != null) {
            delay(4_200)
            successMessage = null
        }
    }
    LaunchedEffect(screen) {
        if (screen != AppScreen.SETTINGS) return@LaunchedEffect
        while (true) {
            val debug = repository.loadSessionDebug()
            if (debug != snapshot.sessionDebug) {
                debugSnapshot = debug
            }
            delay(350)
        }
    }

    BackHandler(enabled = showAddKeyword || screen != AppScreen.HOME) {
        if (showAddKeyword) {
            showAddKeyword = false
        } else {
            screen = if (screen == AppScreen.GUIDE) guideReturnScreen else AppScreen.HOME
        }
    }

    fun serviceToggle() {
        if (snapshot.serviceEnabled) {
            notify("请在系统设置中关闭无障碍服务")
            onOpenAccessibilitySettings()
        } else {
            openGuide()
            notify("请先完成无障碍授权")
        }
    }

    fun openAccessibility() {
        notify("请找到「轻跳 · 技术展示版」并开启服务")
        onOpenAccessibilitySettings()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val expanded = maxWidth >= 760.dp
            if (expanded) {
                Row(Modifier.fillMaxSize()) {
                    if (screen != AppScreen.GUIDE) {
                        DesktopRail(screen) { selected ->
                            screen = selected
                        }
                    }
                    Column(Modifier.weight(1f).fillMaxSize()) {
                        if (screen != AppScreen.GUIDE) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.End,
                            ) {
                            }
                        }
                        Box(Modifier.weight(1f).fillMaxSize()) {
                            ScreenContent(
                                screen = screen,
                                snapshot = snapshot,
                                expanded = expanded,
                                now = currentTime,
                                onServiceToggle = ::serviceToggle,
                                onOpenGuide = ::openGuide,
                                onScanDurationChange = ::setScanDuration,
                                onOpenAccessibilitySettings = ::openAccessibility,
                                onOpenBatterySettings = onOpenBatterySettings,
                                onOpenAutoStartSettings = onOpenAutoStartSettings,
                                onConfirmAutoStart = { repository.setAutoStartConfirmed(); reload() },
                                onRequestScreenCapture = onRequestScreenCapture,
                                onManageKeywords = { screen = AppScreen.KEYWORDS },
                                onToggleKeyword = { id -> repository.toggleCustomKeyword(id); reload();  },
                                onDeleteKeyword = { id -> repository.deleteCustomKeyword(id); reload(); ; notify("关键词已删除") },
                                onAddKeyword = { showAddKeyword = true },
                                onClearLogs = ::clearLocalLogs,

                            onOpenWhitelist = { showWhitelist = true },

                                onCopyDiagnostic = {
                                    snapshot.lastDiagnostic?.let { diagnostic ->
                                        clipboard.setText(AnnotatedString("package=${diagnostic.packageName}\n${diagnostic.snapshot}"))
                                        notify("诊断信息已复制")
                                    }
                                },
                                onBack = ::closeGuide,
                            )
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    if (screen != AppScreen.GUIDE) {
                        BrandBar()
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        ScreenContent(
                            screen = screen,
                            snapshot = snapshot,
                            expanded = false,
                            now = currentTime,
                            onServiceToggle = ::serviceToggle,
                            onOpenGuide = ::openGuide,
                            onScanDurationChange = ::setScanDuration,
                            onOpenAccessibilitySettings = ::openAccessibility,
                            onOpenBatterySettings = onOpenBatterySettings,
                            onOpenAutoStartSettings = onOpenAutoStartSettings,
                            onConfirmAutoStart = { repository.setAutoStartConfirmed(); reload() },
                            onRequestScreenCapture = onRequestScreenCapture,
                            onManageKeywords = { screen = AppScreen.KEYWORDS },
                            onToggleKeyword = { id -> repository.toggleCustomKeyword(id); reload();  },
                            onDeleteKeyword = { id -> repository.deleteCustomKeyword(id); reload(); ; notify("关键词已删除") },
                            onAddKeyword = { showAddKeyword = true },
                            onClearLogs = ::clearLocalLogs,

                            onOpenWhitelist = { showWhitelist = true },

                            onCopyDiagnostic = {
                                snapshot.lastDiagnostic?.let { diagnostic ->
                                    clipboard.setText(AnnotatedString("package=${diagnostic.packageName}\n${diagnostic.snapshot}"))
                                    notify("诊断信息已复制")
                                }
                            },

                            onBack = ::closeGuide,
                        )
                    }
                    if (screen != AppScreen.GUIDE) {
                        BottomNavigation(screen) { selected -> screen = selected }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 74.dp, start = 16.dp, end = 16.dp),
        )

        successMessage?.let { detail ->
            SuccessToast(
                detail = detail,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 16.dp, start = 16.dp, end = 16.dp),
                onDismiss = { successMessage = null },
            )
        }
    }

    if (showAddKeyword) {
        AddKeywordDialog(
            onDismiss = { showAddKeyword = false },
            onConfirm = { text ->
                repository.addCustomKeyword(text).fold(
                    onSuccess = {
                        reload()
                        
                        showAddKeyword = false
                        notify("已添加「${it.text}」")
                        null
                    },
                    onFailure = { it.message ?: "添加失败" },
                )
            },
        )
    }
    if (showWhitelist) {
        AppWhitelistDialog(
            whitelistedPackages = snapshot.whitelistedPackages,
            onToggle = { packageName, enabled ->
                repository.setAppWhitelisted(packageName, enabled)
                reload()
                
            },
            onDismiss = { showWhitelist = false },
        )
    }

}

@Composable
private fun ScreenContent(
    screen: AppScreen,
    snapshot: AppSnapshot,
    expanded: Boolean,
    now: Long,
    onServiceToggle: () -> Unit,
    onOpenGuide: () -> Unit,
    onScanDurationChange: (Int) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAutoStartSettings: () -> Unit,
    onConfirmAutoStart: () -> Unit,
    onRequestScreenCapture: () -> Unit,
    onManageKeywords: () -> Unit,
    onToggleKeyword: (String) -> Unit,
    onDeleteKeyword: (String) -> Unit,
    onAddKeyword: () -> Unit,
    onClearLogs: () -> Unit,
    onOpenWhitelist: () -> Unit,

    onCopyDiagnostic: () -> Unit,

    onBack: () -> Unit,
) {
    when (screen) {
        AppScreen.HOME -> HomeScreen(snapshot, expanded, now, onServiceToggle, onOpenGuide, onManageKeywords)
        AppScreen.KEYWORDS -> KeywordsScreen(
            snapshot = snapshot,
            expanded = expanded,
            onToggleKeyword = onToggleKeyword,
            onDeleteKeyword = onDeleteKeyword,
            onAddKeyword = onAddKeyword,
            onScanDurationChange = onScanDurationChange,
            onOpenWhitelist = onOpenWhitelist,
        )
        AppScreen.SETTINGS -> SettingsScreen(snapshot, expanded, now, onOpenGuide, onClearLogs, onCopyDiagnostic)
        AppScreen.GUIDE -> GuideScreen(snapshot.serviceEnabled, snapshot.batteryUnrestricted, snapshot.autoStartConfirmed, expanded, onBack, onOpenAccessibilitySettings, onOpenBatterySettings, onOpenAutoStartSettings, onConfirmAutoStart, onRequestScreenCapture)
    }
}

@Composable
private fun SuccessToast(detail: String, modifier: Modifier = Modifier, onDismiss: () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(19.dp),
        color = SurfaceWhite,
        shadowElevation = 18.dp,
    ) {
        Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clip(CircleShape).background(Green).padding(10.dp), contentAlignment = Alignment.Center) {
                CheckMark(Color.White, Modifier.width(21.dp).height(21.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("已跳过开屏广告", style = MaterialTheme.typography.titleSmall, color = Ink, fontWeight = FontWeight.SemiBold)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(
                Modifier.clip(RoundedCornerShape(9.dp)).background(SurfaceAlt).clickable(onClick = onDismiss).padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Text("×", style = MaterialTheme.typography.titleMedium, color = Muted)
            }
        }
    }
}



