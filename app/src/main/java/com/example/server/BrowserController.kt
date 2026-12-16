package com.example.server

import com.example.model.CommandLogItem

interface BrowserController {
    suspend fun openUrl(url: String, tabId: String? = null, waitForLoad: Boolean = false): Boolean
    suspend fun goBack(tabId: String? = null): Boolean
    suspend fun goForward(tabId: String? = null): Boolean
    suspend fun reload(tabId: String? = null, waitForLoad: Boolean = false): Boolean
    suspend fun stopLoading(tabId: String? = null): Boolean
    suspend fun executeJs(script: String, tabId: String? = null): String
    suspend fun getPageSource(tabId: String? = null): String
    suspend fun getPageText(tabId: String? = null): String
    suspend fun clickElement(selector: String, tabId: String? = null): Boolean
    suspend fun fillInput(selector: String, text: String, tabId: String? = null): Boolean
    suspend fun scroll(x: Int, y: Int, tabId: String? = null): Boolean
    suspend fun takeScreenshot(tabId: String? = null): ByteArray?
    suspend fun getCookies(url: String? = null): String
    suspend fun setCookie(url: String, cookieValue: String): Boolean
    suspend fun clearCookies(): Boolean
    suspend fun createTab(url: String? = null): String
    suspend fun switchTab(tabId: String): Boolean
    suspend fun closeTab(tabId: String): Boolean
    suspend fun setDesktopMode(enabled: Boolean, tabId: String? = null): Boolean
    suspend fun bypassCaptcha(tabId: String? = null): String
    suspend fun setAdBlock(enabled: Boolean): Boolean
    fun isAdBlockEnabled(): Boolean
    suspend fun setFastMode(enabled: Boolean): Boolean
    fun isFastModeEnabled(): Boolean
    fun getLogs(): List<CommandLogItem>
    fun clearCommandLogs()
    fun toggleOverlay(show: Boolean? = null): Boolean
    fun getBrowserState(): Map<String, Any?>
    suspend fun getElement(selector: String, attribute: String? = null, tabId: String? = null): String
    suspend fun getElements(selector: String, limit: Int = 50, tabId: String? = null): String
}
