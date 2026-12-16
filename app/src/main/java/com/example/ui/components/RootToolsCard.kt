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
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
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
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Emerald500
import com.example.ui.theme.Slate800
import com.example.ui.theme.Slate900
import com.example.util.LocalDnsServerManager
import com.example.util.RootToolsManager
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RootToolsCard(
    onCopy: (String, String) -> Unit,
    onOutputUpdate: (title: String, output: String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var isBusy by remember { mutableStateOf(false) }
    var rootGranted by remember { mutableStateOf<Boolean?>(null) }
    var rootManagerLabel by remember { mutableStateOf("Tap 'Root Check' to verify Magisk / KernelSU / su") }
    var shellCmd by remember { mutableStateOf("id && getenforce") }

    fun runAction(title: String, block: suspend () -> String) {
        if (isBusy) return
        scope.launch {
            isBusy = true
            onOutputUpdate(title, "Running with su...")
            val output = try {
                block()
            } catch (e: Exception) {
                "Error: ${e.message}"
            }
            onOutputUpdate(title, output)
            isBusy = false
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = Slate900),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                when (rootGranted) {
                    true -> Emerald400.copy(alpha = 0.55f)
                    false -> Color(0xFFF97316).copy(alpha = 0.45f)
                    null -> Color(0xFFA78BFA).copy(alpha = 0.35f)
                },
                RoundedCornerShape(12.dp)
            )
            .testTag("root_tools_card")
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
                        imageVector = Icons.Default.AdminPanelSettings,
                        contentDescription = "Rooted Device Toolkit",
                        tint = if (rootGranted == true) Emerald400 else Color(0xFFA78BFA),
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Rooted Device Admin Toolkit (v6.2)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when (rootGranted) {
                                            true -> Emerald400
                                            false -> Color(0xFFF97316)
                                            null -> Color(0xFF94A3B8)
                                        }
                                    )
                            )
                        }
                        Text(
                            text = rootManagerLabel,
                            fontSize = 10.sp,
                            color = if (rootGranted == true) Emerald400 else Color(0xFF94A3B8)
                        )
                    }
                }

                IconButton(
                    onClick = {
                        onCopy(
                            "tbrowser root-status --log",
                            "Copied Root Status Termux command!"
                        )
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("copy_root_cli_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy Root CLI command",
                        tint = Cyan400,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = {
                        runAction("🔓 Root & SELinux Status") {
                            val rep = RootToolsManager.getRootStatus()
                            rootGranted = rep.isRooted
                            rootManagerLabel = if (rep.isRooted) {
                                "ROOTED • ${rep.rootManager} • SELinux: ${rep.selinuxMode}"
                            } else {
                                "Root not granted — allow Termux Browser in Magisk / KernelSU"
                            }
                            rep.formattedText
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("root_status_button")
                ) {
                    Icon(Icons.Default.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Root Check", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        val port = LocalDnsServerManager.getPort()
                        runAction("🌐 DNS :53 -> :$port Redirect ON") {
                            RootToolsManager.manageLocalDnsRedirect("on", port)
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald500),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("root_dns_redirect_on_button")
                ) {
                    Icon(Icons.Default.Route, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("DNS :53 ON", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        val port = LocalDnsServerManager.getPort()
                        runAction("⏹️ DNS :53 Redirect OFF") {
                            RootToolsManager.manageLocalDnsRedirect("off", port)
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("root_dns_redirect_off_button")
                ) {
                    Text("DNS :53 OFF", fontSize = 12.sp, color = Color(0xFFF97316))
                }

                Button(
                    onClick = {
                        runAction("📱 Root System Info") { RootToolsManager.getSystemInfo() }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("root_sysinfo_button")
                ) {
                    Icon(Icons.Default.Memory, contentDescription = null, tint = Cyan400, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sys Info", fontSize = 12.sp, color = Color.White)
                }

                Button(
                    onClick = {
                        runAction("🔌 Active Sockets & Ports") { RootToolsManager.getNetstat() }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("root_netstat_button")
                ) {
                    Icon(Icons.Default.Lan, contentDescription = null, tint = Emerald400, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Netstat", fontSize = 12.sp, color = Color.White)
                }

                Button(
                    onClick = {
                        runAction("🧱 iptables Rules") { RootToolsManager.getIptables("nat") }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("root_iptables_button")
                ) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = Color(0xFFA78BFA), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("iptables NAT", fontSize = 12.sp, color = Color.White)
                }

                Button(
                    onClick = {
                        runAction("📄 System /etc/hosts") { RootToolsManager.manageHosts("list") }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("root_hosts_button")
                ) {
                    Icon(Icons.Default.Description, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("/etc/hosts", fontSize = 12.sp, color = Color.White)
                }

                Button(
                    onClick = {
                        runAction("🔋 Battery & Thermal") { RootToolsManager.getBatteryAndThermal() }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("root_battery_button")
                ) {
                    Icon(Icons.Default.BatteryChargingFull, contentDescription = null, tint = Emerald400, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Thermal", fontSize = 12.sp, color = Color.White)
                }

                Button(
                    onClick = {
                        runAction("📜 System Logcat") { RootToolsManager.getLogcat(80) }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("root_logcat_button")
                ) {
                    Icon(Icons.Default.Terminal, contentDescription = null, tint = Cyan400, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Logcat", fontSize = 12.sp, color = Color.White)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = shellCmd,
                    onValueChange = { shellCmd = it },
                    label = { Text("Safe su -c Admin Command", fontSize = 10.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFFA78BFA),
                        unfocusedBorderColor = Slate800,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("root_shell_input")
                )
                IconButton(
                    onClick = {
                        val cmd = shellCmd.trim()
                        if (cmd.isNotEmpty()) {
                            runAction("# su -c $cmd") {
                                val res = RootToolsManager.runSafeRootShell(cmd)
                                "exit=${res.exitCode} (${res.durationMs}ms)\n${res.combinedOutput.ifBlank { "(empty output)" }}"
                            }
                        }
                    },
                    enabled = !isBusy,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF7C3AED))
                        .testTag("root_shell_run_button")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Run su command", tint = Color.White)
                }
            }
        }
    }
}
