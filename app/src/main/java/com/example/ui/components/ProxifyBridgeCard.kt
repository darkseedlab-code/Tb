package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Emerald500
import com.example.ui.theme.Slate800
import com.example.ui.theme.Slate900
import com.example.util.ProxifyBridgeManager
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProxifyBridgeCard(
    onCopy: (String, String) -> Unit,
    onOutputUpdate: (title: String, output: String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val proxyState by ProxifyBridgeManager.state.collectAsStateWithLifecycle()

    var isBusy by remember { mutableStateOf(false) }
    var targetWebsite by remember { mutableStateOf(proxyState.targetDomain) }
    var httpAddr by remember { mutableStateOf(ProxifyBridgeManager.DEFAULT_HTTP_ADDR) }
    var upstreamUrl by remember { mutableStateOf(ProxifyBridgeManager.DEFAULT_UPSTREAM) }
    var logDir by remember { mutableStateOf(ProxifyBridgeManager.DEFAULT_LOG_DIR) }

    fun runAction(title: String, block: suspend () -> String) {
        if (isBusy) return
        scope.launch {
            isBusy = true
            onOutputUpdate(title, "Executing Proxify Bridge action...")
            val output = try {
                block()
            } catch (e: Exception) {
                "Error: ${e.message}"
            }
            onOutputUpdate(title, output)
            isBusy = false
        }
    }

    val accentPurple = Color(0xFFA855F7)
    val accentRed = Color(0xFFEF4444)

    Card(
        colors = CardDefaults.cardColors(containerColor = Slate900),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (proxyState.isBrowserRouted) Emerald400.copy(alpha = 0.65f) else accentPurple.copy(alpha = 0.45f),
                RoundedCornerShape(12.dp)
            )
            .testTag("proxify_bridge_card")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Hub,
                        contentDescription = "Proxify Live Proxy Bridge",
                        tint = if (proxyState.isBrowserRouted) Emerald400 else accentPurple,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Proxify Target Capture & Live Bridge (v6.8)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (proxyState.isBrowserRouted) Emerald400 else Color(0xFF94A3B8))
                            )
                        }
                        Text(
                            text = if (proxyState.isBrowserRouted) {
                                "LIVE -> ${proxyState.proxyAddress} • Scope: ${proxyState.scopeLabel}"
                            } else {
                                proxyState.lastMessage
                            },
                            fontSize = 10.sp,
                            color = if (proxyState.isBrowserRouted) Emerald400 else Color(0xFF94A3B8)
                        )
                    }
                }

                IconButton(
                    onClick = {
                        val t = targetWebsite.trim()
                        val cmd = if (t.isNotEmpty()) {
                            "tbrowser proxify capture $t && tbrowser proxify live $t"
                        } else {
                            "tbrowser proxify start && tbrowser proxify live"
                        }
                        onCopy(cmd, "Copied Proxify capture + live stream command!")
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("copy_proxify_cmd_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy Proxify CLI command",
                        tint = Cyan400,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = targetWebsite,
                onValueChange = { targetWebsite = it },
                label = { Text("Target Website / Domain (blank = ALL traffic)", fontSize = 10.sp) },
                placeholder = { Text("example.com or https://api.site.com", fontSize = 11.sp, color = Color(0xFF64748B)) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Emerald400,
                    unfocusedBorderColor = Slate800,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("proxify_target_domain_input")
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = httpAddr,
                    onValueChange = { httpAddr = it },
                    label = { Text("Proxify Addr", fontSize = 10.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accentPurple,
                        unfocusedBorderColor = Slate800,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("proxify_addr_input")
                )
                OutlinedTextField(
                    value = upstreamUrl,
                    onValueChange = { upstreamUrl = it },
                    label = { Text("Upstream (-hp)", fontSize = 10.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accentPurple,
                        unfocusedBorderColor = Slate800,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1.2f)
                        .testTag("proxify_upstream_input")
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            OutlinedTextField(
                value = logDir,
                onValueChange = { logDir = it },
                label = { Text("Kali NH Base Save Dir (-o)", fontSize = 10.sp) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accentPurple,
                    unfocusedBorderColor = Slate800,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("proxify_logdir_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = {
                        runAction("🎯 Start Scoped Proxify Capture") {
                            ProxifyBridgeManager.startStack(
                                httpAddr = httpAddr.trim(),
                                upstream = upstreamUrl.trim(),
                                logDir = logDir.trim(),
                                useTinyproxy = upstreamUrl.contains("8888"),
                                autoRouteBrowser = true,
                                targetDomain = targetWebsite.trim()
                            )
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald500),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("proxify_start_button")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        if (targetWebsite.isBlank()) "Start + Route" else "Capture Target",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Button(
                    onClick = {
                        runAction("🔀 Toggle Browser Proxy Route") {
                            if (proxyState.isBrowserRouted) {
                                ProxifyBridgeManager.disableBrowserProxy().second
                            } else {
                                val parsed = ProxifyBridgeManager.parseHostPort(httpAddr)
                                val normDom = ProxifyBridgeManager.normalizeTargetDomain(targetWebsite)
                                when {
                                    parsed == null -> "❌ Invalid address: $httpAddr"
                                    normDom == null -> "❌ Invalid target domain: $targetWebsite"
                                    else -> ProxifyBridgeManager.enableBrowserProxy(
                                        host = parsed.first,
                                        port = parsed.second,
                                        upstreamUrl = upstreamUrl.trim(),
                                        logDir = ProxifyBridgeManager.resolveScopedLogDir(logDir.trim(), normDom),
                                        targetDomain = normDom
                                    ).second
                                }
                            }
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (proxyState.isBrowserRouted) accentRed else accentPurple
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("proxify_route_toggle_button")
                ) {
                    Icon(Icons.Default.SyncAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        if (proxyState.isBrowserRouted) "Route OFF" else "Route ON",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Button(
                    onClick = {
                        runAction("🎯 Apply Target Scope") {
                            ProxifyBridgeManager.setTargetDomainScope(targetWebsite.trim()).second
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("proxify_scope_button")
                ) {
                    Icon(Icons.Default.FilterAlt, contentDescription = null, tint = Emerald400, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Set Scope", fontSize = 12.sp, color = Color.White)
                }

                Button(
                    onClick = {
                        runAction("🕸️ Proxify Status") {
                            ProxifyBridgeManager.getStatus().formattedText
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("proxify_status_button")
                ) {
                    Text("Status", fontSize = 12.sp, color = Cyan400)
                }

                Button(
                    onClick = {
                        runAction("📂 Captured Target Sites") {
                            ProxifyBridgeManager.listCapturedDomains(logDir.trim())
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("proxify_domains_button")
                ) {
                    Icon(Icons.Default.FolderCopy, contentDescription = null, tint = Cyan400, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Sites", fontSize = 12.sp, color = Color.White)
                }

                Button(
                    onClick = {
                        runAction("📜 Proxify Saved & Live Logs") {
                            val norm = ProxifyBridgeManager.normalizeTargetDomain(targetWebsite).orEmpty()
                            val dir = ProxifyBridgeManager.resolveScopedLogDir(logDir.trim(), norm)
                            ProxifyBridgeManager.readLogs(lines = 80, filter = norm, logDir = dir)
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("proxify_logs_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ReceiptLong,
                        contentDescription = null,
                        tint = Emerald400,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Logs", fontSize = 12.sp, color = Color.White)
                }

                Button(
                    onClick = {
                        runAction("🛑 Stop Proxify Stack") {
                            ProxifyBridgeManager.stopStack(disableBrowserProxy = true)
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("proxify_stop_button")
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null, tint = accentRed, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Stop", fontSize = 12.sp, color = Color(0xFFFCA5A5))
                }

                Button(
                    onClick = {
                        runAction("🧹 Clear Proxify Logs") {
                            val norm = ProxifyBridgeManager.normalizeTargetDomain(targetWebsite).orEmpty()
                            val dir = ProxifyBridgeManager.resolveScopedLogDir(logDir.trim(), norm)
                            ProxifyBridgeManager.clearLogs(dir)
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("proxify_clear_button")
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Clear", fontSize = 12.sp, color = Color(0xFFFBBF24))
                }
            }
        }
    }
}
