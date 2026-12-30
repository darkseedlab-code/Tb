package com.example.server

import android.content.Context
import android.util.Log
import com.example.model.CommandLogItem
import com.example.model.ServerStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Singleton server coordinator that manages TermuxHttpServer, HeadlessWebEngine,
 * and the active UI Controller (BrowserViewModel).
 *
 * Ensures commands and automation scripts execute in the background headlessly
 * even if the user has not opened the app UI.
 */
object ServerManager : BrowserController {

    private const val TAG = "ServerManager"

    private var appContext: Context? = null
    var uiController: BrowserController? = null
    var headlessEngine: HeadlessWebEngine? = null
        private set

    private var httpServer: TermuxHttpServer? = null

    private val _serverStatus = MutableStateFlow(ServerStatus(port = 8765, isRunning = false))
    val serverStatus: StateFlow<ServerStatus> = _serverStatus.asStateFlow()

    val isServerRunning: Boolean
        get() = httpServer?.isRunning() == true

    val isHeadlessActive: Boolean
        get() = headlessEngine != null

    val isUiAttached: Boolean
        get() = uiController != null

    @Synchronized
    fun start(context: Context, port: Int = 8765) {
        val app = context.applicationContext
        appContext = app
        try {
            app.cacheDir?.let { com.example.util.GroqAgentManager.init(it) }
        } catch (e: Throwable) {
            Log.w(TAG, "GroqAgentManager.init failed during startup", e)
        }

        if (headlessEngine == null) {
            try {
                headlessEngine = HeadlessWebEngine(app)
            } catch (e: Throwable) {
                Log.e(TAG, "HeadlessWebEngine init failed", e)
            }
        }

        if (httpServer == null || httpServer?.isRunning() == false) {
            Log.d(TAG, "Starting TermuxHttpServer on port $port")
            try {
                httpServer = TermuxHttpServer(
                    controller = this,
                    headlessController = headlessEngine,
                    onLog = { /* Logged automatically by CommandLogger */ },
                    onStatusChange = { status ->
                        _serverStatus.value = status
                    }
                )
                httpServer?.start(port)
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to start TermuxHttpServer on port $port", e)
            }
        }
    }

    @Synchronized
    fun stop() {
        Log.d(TAG, "Stopping TermuxHttpServer")
        httpServer?.stop()
        httpServer = null
        _serverStatus.value = _serverStatus.value.copy(isRunning = false)
    }

    @Synchronized
    fun releaseHeadless() {
        try {
            headlessEngine?.releaseWebView()
        } catch (e: Throwable) {
            Log.w(TAG, "Error releasing headless WebView", e)
        }
    }

    fun trimMemory(level: Int) {
        try {
            headlessEngine?.trimMemory(level)
        } catch (e: Throwable) {
            Log.w(TAG, "Error trimming headless WebView memory", e)
        }
    }

    fun registerUiController(controller: BrowserController) {
        Log.d(TAG, "Registering active UI controller")
        uiController = controller
    }

    fun unregisterUiController(controller: BrowserController) {
        if (uiController == controller) {
            Log.d(TAG, "Unregistering UI controller; headless engine will now handle background commands")
            uiController = null
        }
    }

    /**
     * Determines whether to dispatch to the active UI (if app is open on screen)
     * or to the Headless WebEngine (if app is in the background or command requests headless).
     */
    fun getEffectiveController(forceHeadless: Boolean = false): BrowserController {
        val ui = uiController
        if (forceHeadless || ui == null) {
            val engine = headlessEngine ?: synchronized(this) {
                headlessEngine ?: appContext?.let {
                    val newEngine = HeadlessWebEngine(it)
                    headlessEngine = newEngine
                    newEngine
                }
            } ?: error("HeadlessWebEngine not initialized and no application context available")
            return engine
        }
        return ui
    }

    // --- BrowserController Delegation ---

    override suspend fun openUrl(url: String, tabId: String?, waitForLoad: Boolean): Boolean {
        return getEffectiveController().openUrl(url, tabId, waitForLoad)
    }

    override suspend fun goBack(tabId: String?): Boolean {
        return getEffectiveController().goBack(tabId)
    }

    override suspend fun goForward(tabId: String?): Boolean {
        return getEffectiveController().goForward(tabId)
    }

    override suspend fun reload(tabId: String?, waitForLoad: Boolean): Boolean {
        return getEffectiveController().reload(tabId, waitForLoad)
    }

    override suspend fun stopLoading(tabId: String?): Boolean {
        return getEffectiveController().stopLoading(tabId)
    }

    override suspend fun executeJs(script: String, tabId: String?): String {
        return getEffectiveController().executeJs(script, tabId)
    }

    override suspend fun getPageSource(tabId: String?): String {
        return getEffectiveController().getPageSource(tabId)
    }

    override suspend fun getPageText(tabId: String?): String {
        return getEffectiveController().getPageText(tabId)
    }

    override suspend fun clickElement(selector: String, tabId: String?): Boolean {
        return getEffectiveController().clickElement(selector, tabId)
    }

    override suspend fun fillInput(selector: String, text: String, tabId: String?): Boolean {
        return getEffectiveController().fillInput(selector, text, tabId)
    }

    override suspend fun scroll(x: Int, y: Int, tabId: String?): Boolean {
        return getEffectiveController().scroll(x, y, tabId)
    }

    override suspend fun takeScreenshot(tabId: String?): ByteArray? {
        return getEffectiveController().takeScreenshot(tabId)
    }

    override suspend fun getCookies(url: String?): String {
        return getEffectiveController().getCookies(url)
    }

    override suspend fun setCookie(url: String, cookieValue: String): Boolean {
        return getEffectiveController().setCookie(url, cookieValue)
    }

    override suspend fun clearCookies(): Boolean {
        return getEffectiveController().clearCookies()
    }

    override suspend fun createTab(url: String?): String {
        return getEffectiveController().createTab(url)
    }

    override suspend fun switchTab(tabId: String): Boolean {
        return getEffectiveController().switchTab(tabId)
    }

    override suspend fun closeTab(tabId: String): Boolean {
        return getEffectiveController().closeTab(tabId)
    }

    override suspend fun setDesktopMode(enabled: Boolean, tabId: String?): Boolean {
        return getEffectiveController().setDesktopMode(enabled, tabId)
    }

    override suspend fun bypassCaptcha(tabId: String?): String {
        return getEffectiveController().bypassCaptcha(tabId)
    }

    override suspend fun setAdBlock(enabled: Boolean): Boolean {
        return getEffectiveController().setAdBlock(enabled)
    }

    override fun isAdBlockEnabled(): Boolean {
        return getEffectiveController().isAdBlockEnabled()
    }

    override suspend fun setFastMode(enabled: Boolean): Boolean {
        return getEffectiveController().setFastMode(enabled)
    }

    override fun isFastModeEnabled(): Boolean {
        return getEffectiveController().isFastModeEnabled()
    }

    override fun getLogs(): List<CommandLogItem> {
        return getEffectiveController().getLogs()
    }

    override fun clearCommandLogs() {
        getEffectiveController().clearCommandLogs()
    }

    override fun toggleOverlay(show: Boolean?): Boolean {
        return uiController?.toggleOverlay(show) ?: false
    }

    override suspend fun getElement(selector: String, attribute: String?, tabId: String?): String {
        return getEffectiveController().getElement(selector, attribute, tabId)
    }

    override suspend fun getElements(selector: String, limit: Int, tabId: String?): String {
        return getEffectiveController().getElements(selector, limit, tabId)
    }

    override fun getBrowserState(): Map<String, Any?> {
        val controller = getEffectiveController()
        val state = controller.getBrowserState().toMutableMap()
        state["isUiAttached"] = isUiAttached
        state["serverRunning"] = isServerRunning
        state["headlessActive"] = isHeadlessActive
        return state
    }
}
