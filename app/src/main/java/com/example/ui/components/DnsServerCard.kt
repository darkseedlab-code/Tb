package com.example.ui.components

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Emerald500
import com.example.ui.theme.Slate800
import com.example.ui.theme.Slate900
import com.example.ui.theme.TerminalBlack
import com.example.util.LocalDnsServerManager
import com.example.util.VercelDnsProjectGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DnsServerCard(
    onCopy: (String, String) -> Unit,
    onOutputUpdate: (title: String, output: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by LocalDnsServerManager.uiState.collectAsStateWithLifecycle()

    var recordHost by remember { mutableStateOf("myapp.local") }
    var recordType by remember { mutableStateOf("A") }
    var recordValue by remember { mutableStateOf("127.0.0.1") }
    var blockInput by remember { mutableStateOf("") }
    var pendingVercelZip by remember { mutableStateOf<ByteArray?>(null) }

    val saveVercelZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val bytes = pendingVercelZip
        if (uri != null && bytes != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                        out.flush()
                    }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Vercel Live DoH Server ZIP saved!", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = Slate900),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (state.isRunning) Emerald400.copy(alpha = 0.55f) else Cyan400.copy(alpha = 0.3f),
                RoundedCornerShape(12.dp)
            )
            .testTag("dns_server_card")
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
                        imageVector = Icons.Default.Dns,
                        contentDescription = "Local & Vercel DNS Server",
                        tint = if (state.isRunning) Emerald400 else Cyan400,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Local UDP/DoH & Vercel DNS Server",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (state.isRunning) Emerald400 else Color(0xFF64748B))
                            )
                        }
                        Text(
                            text = if (state.isRunning) {
                                "LIVE: UDP :${state.port} | DoH :8765/dns-query | Queries: ${state.totalQueries}"
                            } else {
                                "Stopped • Tap Start for Local UDP :${state.port} or Export Vercel Live DoH"
                            },
                            fontSize = 10.sp,
                            color = if (state.isRunning) Emerald400 else Color(0xFF94A3B8)
                        )
                    }
                }

                IconButton(
                    onClick = {
                        onCopy(
                            "tbrowser dns-server start && tbrowser dns-vercel ./my-vercel-dns",
                            "Copied Local + Vercel DNS CLI commands!"
                        )
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("copy_dns_cli_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy DNS CLI commands",
                        tint = Cyan400,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Primary Action Row: Start/Stop Local UDP DNS + Export Vercel Live DoH ZIP
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        scope.launch(Dispatchers.IO) {
                            if (state.isRunning) {
                                LocalDnsServerManager.stop()
                                withContext(Dispatchers.Main) {
                                    onOutputUpdate("⏹️ Local DNS Server Stopped", LocalDnsServerManager.formatStatusText())
                                }
                            } else {
                                LocalDnsServerManager.start(state.port)
                                val testOut = LocalDnsServerManager.testLocalUdpQuery("tbrowser.local", "A")
                                withContext(Dispatchers.Main) {
                                    onOutputUpdate("🌐 Local DNS Server LIVE", LocalDnsServerManager.formatStatusText() + "\n" + testOut)
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.isRunning) Color(0xFFDC2626) else Emerald500
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("dns_start_stop_button")
                ) {
                    Icon(
                        imageVector = if (state.isRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (state.isRunning) "Stop DNS" else "Start Local DNS",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Button(
                    onClick = {
                        val bundle = VercelDnsProjectGenerator.generateZipBundle()
                        pendingVercelZip = bundle.zipBytes
                        onOutputUpdate(
                            "☁️ Vercel Live DoH Server Ready",
                            buildString {
                                appendLine("Generated ready-to-deploy Vercel Live DNS-over-HTTPS project (${bundle.zipBytes.size / 1024} KB)!")
                                appendLine("Included files:")
                                bundle.files.keys.forEach { appendLine("  • vercel-dns-server/$it") }
                                appendLine("")
                                appendLine("Termux 1-Command Export & Deploy:")
                                appendLine("  tbrowser dns-vercel ./my-vercel-dns")
                                appendLine("  cd ./my-vercel-dns && npm i -g vercel && vercel --prod")
                            }
                        )
                        saveVercelZipLauncher.launch(bundle.filename)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0E7490)),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("export_vercel_dns_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudUpload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Vercel DoH .ZIP",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Upstream DNS Selector Chips
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf("1.1.1.1" to "Cloudflare", "8.8.8.8" to "Google", "9.9.9.9" to "Quad9").forEach { (ip, label) ->
                    FilterChip(
                        selected = state.upstreamHost == ip,
                        onClick = { LocalDnsServerManager.setUpstream(ip) },
                        label = { Text("$label ($ip)", fontSize = 10.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Emerald500.copy(alpha = 0.25f),
                            selectedLabelColor = Emerald400
                        ),
                        modifier = Modifier.testTag("dns_upstream_$ip")
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Add Custom Local / Vercel DNS Record
            Text(
                text = "Custom DNS Records (Syncs to Local DNS & Vercel DoH ZIP)",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFCBD5E1)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = recordHost,
                    onValueChange = { recordHost = it },
                    label = { Text("Domain", fontSize = 10.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Emerald400,
                        unfocusedBorderColor = Slate800,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1.2f)
                        .testTag("dns_record_host_input")
                )
                OutlinedTextField(
                    value = recordValue,
                    onValueChange = { recordValue = it },
                    label = { Text("IP / Value", fontSize = 10.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Emerald400,
                        unfocusedBorderColor = Slate800,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1.1f)
                        .testTag("dns_record_value_input")
                )
                IconButton(
                    onClick = {
                        if (recordHost.isNotBlank() && recordValue.isNotBlank()) {
                            val rec = LocalDnsServerManager.addRecord(recordHost, recordType, recordValue)
                            onOutputUpdate(
                                "✅ DNS Record Added",
                                "Added ${rec.host} [${rec.type}] -> ${rec.value} (TTL ${rec.ttl}s)"
                            )
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Emerald500)
                        .testTag("dns_record_add_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add custom DNS record", tint = Color.White)
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("A", "AAAA", "CNAME", "TXT").forEach { t ->
                    FilterChip(
                        selected = recordType == t,
                        onClick = { recordType = t },
                        label = { Text(t, fontSize = 10.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Cyan400.copy(alpha = 0.22f),
                            selectedLabelColor = Cyan400
                        )
                    )
                }
            }

            if (state.customRecords.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(TerminalBlack)
                        .padding(8.dp)
                ) {
                    state.customRecords.take(6).forEach { rec ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${rec.host} [${rec.type}] -> ${rec.value}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Emerald400,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { LocalDnsServerManager.removeRecord(rec.host, rec.type) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Delete ${rec.host}",
                                    tint = Color(0xFF94A3B8),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Quick Domain Sinkhole / Blocker Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = blockInput,
                    onValueChange = { blockInput = it },
                    label = { Text("Block Domain (Sinkhole -> 0.0.0.0)", fontSize = 10.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFFF97316),
                        unfocusedBorderColor = Slate800,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("dns_block_domain_input")
                )
                OutlinedButton(
                    onClick = {
                        if (blockInput.isNotBlank()) {
                            val d = LocalDnsServerManager.addBlockedDomain(blockInput)
                            blockInput = ""
                            onOutputUpdate("🚫 Domain Blocked", "Blocked $d (+ subdomains) -> 0.0.0.0")
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("dns_block_add_button")
                ) {
                    Icon(Icons.Default.Block, contentDescription = null, tint = Color(0xFFF97316), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Block", fontSize = 11.sp, color = Color(0xFFF97316))
                }
            }
        }
    }
}
