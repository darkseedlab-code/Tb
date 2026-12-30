package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.model.CommandLogItem
import com.example.server.ServerManager
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * BroadcastReceiver for Termux automation commands sent via `am broadcast`.
 * Can start the background headless service, open URLs, and execute scripts
 * without opening the user interface.
 */
class TermuxBroadcastReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "TermuxReceiver"
        var onBroadcastReceived: ((Intent) -> Unit)? = null
        var logDispatcher: ((CommandLogItem) -> Unit)? = null
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "com.aistudio.termuxbrowser.CMD") return
        try {
            val cmd = intent.getStringExtra("cmd") ?: intent.getStringExtra("action") ?: "open"
            val url = intent.getStringExtra("url")
            val script = intent.getStringExtra("script") ?: intent.getStringExtra("js")
            val selector = intent.getStringExtra("selector")
            val text = intent.getStringExtra("text")
            val y = intent.getIntExtra("y", 500)
            val dir = intent.getStringExtra("dir") ?: intent.getStringExtra("direction")

            Log.d(TAG, "Received am broadcast: cmd=$cmd url=$url")

            val logItem = CommandLogItem(
                method = "AM-BROADCAST",
                endpoint = "am:$cmd",
                payload = "url=$url script=$script sel=$selector text=$text y=$y dir=$dir",
                statusCode = 200,
                responseSummary = "Executed: $cmd",
                durationMs = 5,
                isSuccess = true
            )
            logDispatcher?.invoke(logItem)

            // Handle service control commands
            when (cmd.lowercase()) {
                "start", "start_service", "headless_start" -> {
                    TermuxBrowserService.start(context)
                    return
                }
                "stop", "stop_service", "headless_stop" -> {
                    TermuxBrowserService.stop(context)
                    return
                }
            }

            // If UI is attached, forward to UI listener
            val uiListener = onBroadcastReceived
            if (uiListener != null) {
                uiListener.invoke(intent)
                return
            }

            // Background execution on Headless WebEngine without opening UI
            ServerManager.start(context.applicationContext, 8765)
            val engine = ServerManager.headlessEngine ?: return
            val pendingResult = goAsync()
            val errorHandler = CoroutineExceptionHandler { _, throwable ->
                Log.e(TAG, "Broadcast background command failed: $cmd", throwable)
            }
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + errorHandler).launch {
                try {
                    withTimeoutOrNull(8000L) {
                        when (cmd.lowercase()) {
                            "open", "headless_open" -> {
                                if (!url.isNullOrBlank()) engine.openUrl(url, waitForLoad = false)
                            }
                            "scroll", "headless_scroll" -> {
                                val scrollY = when (dir?.lowercase()) {
                                    "down" -> 600
                                    "up" -> -600
                                    "top" -> -999999
                                    "bottom" -> 999999
                                    else -> y
                                }
                                engine.scroll(0, scrollY)
                            }
                            "click", "headless_click" -> {
                                if (!selector.isNullOrBlank()) engine.clickElement(selector)
                            }
                            "type", "fill", "headless_type" -> {
                                if (!selector.isNullOrBlank() && text != null) engine.fillInput(selector, text)
                            }
                            "eval", "js", "headless_eval" -> {
                                if (!script.isNullOrBlank()) engine.executeJs(script)
                            }
                            "reload" -> engine.reload(waitForLoad = false)
                            "back" -> engine.goBack()
                            "forward" -> engine.goForward()
                            "clear_cookies" -> engine.clearCookies()
                        }
                    }
                } catch (e: Throwable) {
                    Log.e(TAG, "Error handling broadcast command '$cmd'", e)
                } finally {
                    try {
                        pendingResult.finish()
                    } catch (_: Exception) {}
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Fatal error in TermuxBroadcastReceiver.onReceive", e)
        }
    }
}
