package com.example

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.model.BrowserTab
import com.example.service.TermuxBrowserService
import com.example.ui.components.BookmarksHistoryDialog
import com.example.ui.components.BrowserBottomBar
import com.example.ui.components.BrowserTopBar
import com.example.ui.components.BrowserWebView
import com.example.ui.components.CommandDebugOverlay
import com.example.ui.components.PageSourceDialog
import com.example.ui.components.TabsSheet
import com.example.ui.components.TermuxCommandCenterSheet
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.BrowserViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: BrowserViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            enableEdgeToEdge()
        } catch (_: Throwable) {}

        // Handle URL passed via Intent (e.g. from Termux `termux-open-url` or `am start -a android.intent.action.VIEW`)
        try {
            handleIncomingIntent(intent)
        } catch (_: Throwable) {}

        setContent {
            MyApplicationTheme {
                MainBrowserScreen(
                    viewModel = viewModel,
                    onAddBookmarkCurrent = { tab ->
                        viewModel.addBookmark(tab.title, tab.url)
                        Toast.makeText(this, "Bookmarked ${tab.title}!", Toast.LENGTH_SHORT).show()
                    },
                    onClearCookies = {
                        lifecycleScope.launch {
                            val cleared = viewModel.clearCookies()
                            Toast.makeText(this@MainActivity, if (cleared) "Cookies cleared!" else "Failed to clear cookies", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }
        }

        // Start background service once UI window is attached so Android 12–16 treats launch as foreground
        window?.decorView?.post {
            try {
                TermuxBrowserService.start(applicationContext)
            } catch (_: Throwable) {}
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val data = intent?.dataString ?: intent?.getStringExtra(Intent.EXTRA_TEXT)
        if (!data.isNullOrBlank()) {
            lifecycleScope.launch {
                viewModel.openUrl(data)
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        try {
            viewModel.trimMemory(level)
            com.example.server.ServerManager.trimMemory(level)
        } catch (_: Throwable) {}
    }
}

@Composable
fun MainBrowserScreen(
    viewModel: BrowserViewModel,
    onAddBookmarkCurrent: (BrowserTab) -> Unit,
    onClearCookies: () -> Unit
) {
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeTabId by viewModel.activeTabId.collectAsStateWithLifecycle()
    val serverStatus by viewModel.serverStatus.collectAsStateWithLifecycle()
    val commandLogs by viewModel.commandLogs.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()

    val isCommandCenterOpen by viewModel.isCommandCenterOpen.collectAsStateWithLifecycle()
    val isTabsSheetOpen by viewModel.isTabsSheetOpen.collectAsStateWithLifecycle()
    val isSourceViewerOpen by viewModel.isSourceViewerOpen.collectAsStateWithLifecycle()
    val sourceContent by viewModel.currentSourceContent.collectAsStateWithLifecycle()
    val isBookmarksOpen by viewModel.isBookmarksOpen.collectAsStateWithLifecycle()
    val isAdBlockEnabled by viewModel.isAdBlockEnabled.collectAsStateWithLifecycle()
    val blockedAdsCount by com.example.util.AdBlocker.blockedCount.collectAsStateWithLifecycle()
    val isFastMode by viewModel.isFastMode.collectAsStateWithLifecycle()
    val isOverlayVisible by viewModel.isOverlayVisible.collectAsStateWithLifecycle()
    val isOverlayExpanded by viewModel.isOverlayExpanded.collectAsStateWithLifecycle()
    val pendingIntercepts by com.example.util.ResponseInterceptorManager.pendingIntercepts.collectAsStateWithLifecycle()
    val renderEpochs by viewModel.renderEpochs.collectAsStateWithLifecycle()

    val activeTab = tabs.find { it.id == activeTabId } ?: tabs.firstOrNull() ?: BrowserTab()
    val activeRenderEpoch = renderEpochs[activeTab.id] ?: 0

    // Proper Android BackHandler:
    // 1. Close sheets if open
    // 2. Collapse expanded HUD if expanded
    // 3. Go back in webview if possible
    // 4. Otherwise standard back
    BackHandler(
        enabled = isCommandCenterOpen || isTabsSheetOpen || isSourceViewerOpen || isBookmarksOpen || isOverlayExpanded || activeTab.canGoBack
    ) {
        when {
            isCommandCenterOpen -> viewModel.toggleCommandCenter(false)
            isTabsSheetOpen -> viewModel.toggleTabsSheet(false)
            isSourceViewerOpen -> viewModel.toggleSourceViewer(false)
            isBookmarksOpen -> viewModel.toggleBookmarks(false)
            isOverlayExpanded -> viewModel.setOverlayExpanded(false)
            activeTab.canGoBack -> viewModel.launchGoBack()
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("browser_main_scaffold"),
        topBar = {
            BrowserTopBar(
                activeTab = activeTab,
                tabsCount = tabs.size,
                serverStatus = serverStatus,
                isAdBlockEnabled = isAdBlockEnabled,
                blockedAdsCount = blockedAdsCount,
                isHUDVisible = isOverlayVisible,
                onNavigate = { url -> viewModel.launchOpenUrl(url) },
                onReload = { viewModel.launchReload() },
                onStop = { viewModel.launchStop() },
                onOpenTabs = { viewModel.toggleTabsSheet(true) },
                onOpenTermuxCenter = { viewModel.toggleCommandCenter(true) },
                onToggleDesktopMode = { viewModel.launchSetDesktopMode(!activeTab.isDesktopMode) },
                onViewSource = { viewModel.toggleSourceViewer(true) },
                onOpenBookmarks = { viewModel.toggleBookmarks(true) },
                onClearCookies = onClearCookies,
                onToggleAdBlock = { viewModel.toggleAdBlock() },
                onBypassCaptcha = { viewModel.launchBypassCaptcha() },
                onToggleHUD = { viewModel.toggleOverlay() },
                isFastMode = isFastMode,
                onToggleFastMode = { viewModel.toggleFastMode() }
            )
        },
        bottomBar = {
            BrowserBottomBar(
                activeTab = activeTab,
                onBack = { viewModel.launchGoBack() },
                onForward = { viewModel.launchGoForward() },
                onHome = { viewModel.launchOpenUrl("https://www.google.com") },
                onNewTab = { viewModel.launchCreateTab("https://www.google.com") },
                onOpenTermuxCenter = { viewModel.toggleCommandCenter(true) },
                onAddBookmark = { onAddBookmarkCurrent(activeTab) }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Active Tab WebView (keyed by tab ID + renderEpoch so tab switches and crash recovery mount cleanly)
            key(activeTab.id, activeRenderEpoch) {
                BrowserWebView(
                    tab = activeTab,
                    viewModel = viewModel,
                    renderEpoch = activeRenderEpoch,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // On-Screen Live Debug Overlay for Termux commands
            if (isOverlayVisible) {
                CommandDebugOverlay(
                    logs = commandLogs,
                    isExpanded = isOverlayExpanded,
                    onToggleExpand = { viewModel.setOverlayExpanded(it) },
                    onClose = { viewModel.toggleOverlay(false) },
                    onClearLogs = { viewModel.clearLogs() },
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }

            // Floating Live Intercept Paused-Response Alert Banner
            if (pendingIntercepts.isNotEmpty()) {
                Surface(
                    color = com.example.ui.theme.Slate900,
                    shadowElevation = 6.dp,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { viewModel.toggleCommandCenter(true) }
                        .testTag("pending_intercept_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .background(com.example.ui.theme.Amber400.copy(alpha = 0.2f))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PauseCircle,
                            contentDescription = "Intercepted response paused",
                            tint = com.example.ui.theme.Amber400,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "${pendingIntercepts.size} Live Response Paused — Tap to Edit / Send",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = com.example.ui.theme.Amber400
                        )
                    }
                }
            }
        }
    }

    // Termux Command Center Modal Sheet
    if (isCommandCenterOpen) {
        TermuxCommandCenterSheet(
            serverStatus = serverStatus,
            logs = commandLogs,
            viewModel = viewModel,
            onDismiss = { viewModel.toggleCommandCenter(false) }
        )
    }

    // Tabs Manager Sheet
    if (isTabsSheetOpen) {
        TabsSheet(
            tabs = tabs,
            activeTabId = activeTabId,
            onSelectTab = { id -> viewModel.launchSwitchTab(id) },
            onCloseTab = { id -> viewModel.launchCloseTab(id) },
            onNewTab = {
                viewModel.launchCreateTab("https://www.google.com")
                viewModel.toggleTabsSheet(false)
            },
            onDismiss = { viewModel.toggleTabsSheet(false) }
        )
    }

    // View Source Dialog
    if (isSourceViewerOpen) {
        PageSourceDialog(
            htmlSource = sourceContent,
            onDismiss = { viewModel.toggleSourceViewer(false) }
        )
    }

    // Bookmarks and History Dialog
    if (isBookmarksOpen) {
        BookmarksHistoryDialog(
            bookmarks = bookmarks,
            history = history,
            onSelectUrl = { url -> viewModel.launchOpenUrl(url) },
            onDeleteBookmark = { url -> viewModel.removeBookmark(url) },
            onClearHistory = { viewModel.clearHistory() },
            onDismiss = { viewModel.toggleBookmarks(false) }
        )
    }
}
