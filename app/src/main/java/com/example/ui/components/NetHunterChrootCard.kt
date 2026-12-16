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
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SystemUpdateAlt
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
import com.example.util.NetHunterChrootManager
import com.example.util.NetHunterExtendedTools
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NetHunterChrootCard(
    onCopy: (String, String) -> Unit,
    onOutputUpdate: (title: String, output: String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var isBusy by remember { mutableStateOf(false) }
    var chrootDetected by remember { mutableStateOf<Boolean?>(null) }
    var chrootMounted by remember { mutableStateOf(false) }
    var statusLabel by remember { mutableStateOf("Tap 'Chroot Status' to detect Kali NetHunter chroot") }
    var kaliCmd by remember { mutableStateOf("uname -a && cat /etc/os-release | head -n 2") }

    fun runAction(title: String, block: suspend () -> String) {
        if (isBusy) return
        scope.launch {
            isBusy = true
            onOutputUpdate(title, "Running in Kali NetHunter Chroot...")
            val output = try {
                block()
            } catch (e: Exception) {
                "Error: ${e.message}"
            }
            onOutputUpdate(title, output)
            isBusy = false
        }
    }

    val kaliBlue = Color(0xFF0284C7)
    val kaliSky = Color(0xFF38BDF8)

    Card(
        colors = CardDefaults.cardColors(containerColor = Slate900),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                when {
                    chrootDetected == true && chrootMounted -> Emerald400.copy(alpha = 0.55f)
                    chrootDetected == true -> kaliSky.copy(alpha = 0.50f)
                    chrootDetected == false -> Color(0xFFF97316).copy(alpha = 0.45f)
                    else -> kaliSky.copy(alpha = 0.35f)
                },
                RoundedCornerShape(12.dp)
            )
            .testTag("nethunter_chroot_card")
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
                        imageVector = Icons.Default.Terminal,
                        contentDescription = "Kali NetHunter Chroot Manager",
                        tint = if (chrootMounted) Emerald400 else kaliSky,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Kali NetHunter Chroot Ultra (v6.4 • 27 Tools)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            chrootDetected == true && chrootMounted -> Emerald400
                                            chrootDetected == true -> kaliSky
                                            chrootDetected == false -> Color(0xFFF97316)
                                            else -> Color(0xFF94A3B8)
                                        }
                                    )
                            )
                        }
                        Text(
                            text = statusLabel,
                            fontSize = 10.sp,
                            color = if (chrootMounted) Emerald400 else Color(0xFF94A3B8)
                        )
                    }
                }

                IconButton(
                    onClick = {
                        onCopy(
                            "tbrowser update && tbrowser nh-boot",
                            "Copied Kali NetHunter Full Bootstrap command!"
                        )
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("copy_nh_cli_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy Kali NetHunter CLI setup command",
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
                        runAction("🐉 Kali NetHunter Chroot Status") {
                            val rep = NetHunterChrootManager.getChrootStatus()
                            chrootDetected = rep.chrootExists
                            chrootMounted = rep.mounts.isCoreMounted
                            statusLabel = if (rep.chrootExists) {
                                "${rep.osRelease} • ${if (rep.mounts.isCoreMounted) "MOUNTED (${rep.mounts.activeCount}/5)" else "UNMOUNTED"} • CLI: ${if (rep.cliInstalledInChroot) "Ready" else "Not installed"}"
                            } else {
                                "Chroot not found — use tbrowser nh-path <dir> if custom"
                            }
                            rep.formattedText
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = kaliBlue),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nh_status_button")
                ) {
                    Icon(Icons.Default.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Chroot Status", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        runAction("📦 Install tbrowser in Kali Chroot") {
                            NetHunterChrootManager.installCliIntoChroot(8765)
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald500),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nh_install_cli_button")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Install CLI in Kali", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        runAction("🔗 Mount Kali Chroot") {
                            val out = NetHunterChrootManager.mountChroot()
                            if (out.contains("MOUNTED_OK", ignoreCase = true)) {
                                chrootDetected = true
                                chrootMounted = true
                                statusLabel = "Kali NetHunter Chroot MOUNTED (/proc, /sys, /dev, /sdcard)"
                            }
                            out
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nh_mount_button")
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, tint = Emerald400, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Mount Chroot", fontSize = 12.sp, color = Color.White)
                }

                Button(
                    onClick = {
                        runAction("⏏️ Unmount Kali Chroot") {
                            val out = NetHunterChrootManager.umountChroot()
                            chrootMounted = false
                            out
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nh_umount_button")
                ) {
                    Text("Unmount", fontSize = 12.sp, color = Color(0xFFF97316))
                }

                Button(
                    onClick = {
                        runAction("🌐 Sync Kali Chroot DNS") {
                            NetHunterChrootManager.syncChrootDns("1.1.1.1", "8.8.8.8")
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nh_dns_sync_button")
                ) {
                    Icon(Icons.Default.Dns, contentDescription = null, tint = Cyan400, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Fix Kali DNS", fontSize = 12.sp, color = Color.White)
                }

                Button(
                    onClick = {
                        runAction("🧰 Kali Chroot Tools Audit") {
                            NetHunterChrootManager.listChrootTools()
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nh_tools_button")
                ) {
                    Icon(Icons.Default.Build, contentDescription = null, tint = kaliSky, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Check Tools", fontSize = 12.sp, color = Color.White)
                }

                Button(
                    onClick = {
                        runAction("🚀 Kali NetHunter Full Boot") {
                            val out = NetHunterExtendedTools.bootChrootFull(8765)
                            if (out.contains("MOUNTED") || out.contains("Bootstrap Complete")) {
                                chrootDetected = true
                                chrootMounted = true
                                statusLabel = "Kali Bootstrapped • Mounted • DNS Synced • CLI Ready"
                            }
                            out
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0369A1)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nh_boot_button")
                ) {
                    Text("🚀 Full Boot", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }

                Button(
                    onClick = {
                        runAction("🔎 Chroot Deep Scan") { NetHunterChrootManager.scanChrootDiagnostics() }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nh_scan_button")
                ) {
                    Text("🔎 Scan Chroot", fontSize = 12.sp, color = Cyan400)
                }

                Button(
                    onClick = {
                        runAction("🖥️ Kali System Info") { NetHunterExtendedTools.getChrootSysInfo() }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nh_sysinfo_button")
                ) {
                    Text("Sys Info", fontSize = 12.sp, color = Color.White)
                }

                Button(
                    onClick = {
                        runAction("🔌 Kali Ports") { NetHunterExtendedTools.getChrootPorts() }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nh_ports_button")
                ) {
                    Text("Ports", fontSize = 12.sp, color = Color.White)
                }

                Button(
                    onClick = {
                        runAction("🖥️ Kali KeX Desktop") { NetHunterExtendedTools.manageKex("status") }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nh_kex_button")
                ) {
                    Text("KeX VNC", fontSize = 12.sp, color = kaliSky)
                }

                Button(
                    onClick = {
                        runAction("🔐 Kali OpenSSH") { NetHunterExtendedTools.manageSsh("status") }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nh_ssh_button")
                ) {
                    Text("SSH Status", fontSize = 12.sp, color = Emerald400)
                }

                Button(
                    onClick = {
                        runAction("📂 Shared Storage Bridge") { NetHunterExtendedTools.manageSharedStorage("ls") }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nh_share_button")
                ) {
                    Text("Shared Dir", fontSize = 12.sp, color = Color.White)
                }

                Button(
                    onClick = {
                        runAction("⬆️ Kali APT Update & Upgrade") {
                            NetHunterChrootManager.updateChrootPackages()
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nh_apt_update_button")
                ) {
                    Icon(Icons.Default.SystemUpdateAlt, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("APT Update", fontSize = 12.sp, color = Color.White)
                }

                Button(
                    onClick = {
                        runAction("🧹 Kali APT Clean") { NetHunterExtendedTools.aptClean() }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nh_apt_clean_button")
                ) {
                    Text("APT Clean", fontSize = 12.sp, color = Color(0xFFFBBF24))
                }

                Button(
                    onClick = {
                        runAction("💾 Backup Kali Configs") { NetHunterExtendedTools.backupChrootConfig() }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nh_backup_button")
                ) {
                    Text("Backup", fontSize = 12.sp, color = Cyan400)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = kaliCmd,
                    onValueChange = { kaliCmd = it },
                    label = { Text("Safe Kali Chroot Command", fontSize = 10.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = kaliSky,
                        unfocusedBorderColor = Slate800,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("nh_shell_input")
                )
                IconButton(
                    onClick = {
                        val cmd = kaliCmd.trim()
                        if (cmd.isNotEmpty()) {
                            runAction("🐉 kali: $cmd") {
                                val res = NetHunterChrootManager.runSafeChrootCommand(cmd)
                                "exit=${res.exitCode} (${res.durationMs}ms)\n${res.combinedOutput.ifBlank { "(empty output)" }}"
                            }
                        }
                    },
                    enabled = !isBusy,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(kaliBlue)
                        .testTag("nh_shell_run_button")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Run Kali chroot command", tint = Color.White)
                }
            }
        }
    }
}
