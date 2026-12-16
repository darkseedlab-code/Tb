package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.model.CommandLogItem
import com.example.server.ServerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * BroadcastReceiver for Termux automation commands sent via `am broadcast`.
 * Can start the background headless service, open URLs, and execute scripts
 * without opening the user interface.
 */
class TermuxBroadcastReceiver : BroadcastReceiver() {

    companion object {
        var onBroadcastReceived: ((Intent) -> Unit)? = null
        var logDispatcher: ((CommandLogItem) -> Unit)? = null
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == "com.aistudio.termuxbrowser.CMD") {
            val cmd = intent.getStringExtra("cmd") ?: intent.getStringExtra("action") ?: "open"
            val url = intent.getStringExtra("url")
            val script = intent.getStringExtra("script") ?: intent.getStringExtra("js")
            val selector = intent.getStringExtra("selector")
            val text = intent.getStringExtra("text")
            val y = intent.getIntExtra("y", 500)
            val dir = intent.getStringExtra("dir") ?: intent.getStringExtra("direction")

            Log.d("TermuxReceiver", "Received am broadcast: cmd=$cmd url=$url")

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
            if (onBroadcastReceived != null) {
                onBroadcastReceived?.invoke(intent)
            } else {
                // Background execution on Headless WebEngine without opening UI
                ServerManager.start(context.applicationContext, 8765)
                val engine = ServerManager.headlessEngine
                if (engine != null) {
                    CoroutineScope(Dispatchers.Main).launch {
                        when (cmd.lowercase()) {
                            "open", "headless_open" -> {
                                if (!url.isNullOrBlank()) engine.openUrl(url)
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
                            "reload" -> engine.reload()
                            "back" -> engine.goBack()
                            "forward" -> engine.goForward()
                            "clear_cookies" -> engine.clearCookies()
                        }
                    }
                }
            }
        }
    }
}
