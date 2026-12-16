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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Emerald500
import com.example.ui.theme.Slate800
import com.example.ui.theme.Slate900
import com.example.ui.theme.TerminalBlack
import com.example.ui.theme.TerminalTextGreen
import com.example.util.SiteZipExporter
import com.example.util.SubdomainAndSecAuditEngine
import com.example.util.WebSecurityAuditor
import com.example.util.WebsiteStructureExtractor
import com.example.viewmodel.BrowserViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SecurityToolsTab(
    initialTargetUrl: String,
    viewModel: BrowserViewModel,
    onCopy: (String, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var targetUrl by remember { mutableStateOf(initialTargetUrl) }
    var includeExternalCdn by remember { mutableStateOf(false) }

    var isBuildingZip by remember { mutableStateOf(false) }
    var zipProgressText by remember { mutableStateOf("") }
    var lastZipResult by remember { mutableStateOf<SiteZipExporter.SiteZipResult?>(null) }

    var isRunningTool by remember { mutableStateOf(false) }
    var activeToolTitle by remember { mutableStateOf("Security & Recon Output") }
    var toolOutput by remember {
        mutableStateOf(
            "Select a tool above or tap 'Build & Save Full Site .ZIP' to archive HTML, JS, CSS, assets, headers & directory tree."
        )
    }

    // Zero-permission Android SAF launcher to save ZIP to Downloads / any folder
    val saveZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val zipData = lastZipResult?.zipBytes
        if (uri != null && zipData != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(zipData)
                        out.flush()
                    }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            context,
                            "ZIP saved successfully (${zipData.size / 1024} KB)!",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("security_tools_tab"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        // 0. Built-In Local UDP/DoH DNS Server & Vercel Live DoH Server Exporter
        item {
            DnsServerCard(
                onCopy = onCopy,
                onOutputUpdate = { title, out ->
                    activeToolTitle = title
                    toolOutput = out
                }
            )
        }

        // 0B. Rooted Device Admin & System Diagnostics Toolkit (v6.2)
        item {
            RootToolsCard(
                onCopy = onCopy,
                onOutputUpdate = { title, out ->
                    activeToolTitle = title
                    toolOutput = out
                }
            )
        }

        // 0C. Kali NetHunter Chroot Manager & CLI Bridge (v6.3)
        item {
            NetHunterChrootCard(
                onCopy = onCopy,
                onOutputUpdate = { title, out ->
                    activeToolTitle = title
                    toolOutput = out
                }
            )
        }

        // 0D. Kali NetHunter Proxify + Tinyproxy Live Traffic Bridge (v6.7)
        item {
            ProxifyBridgeCard(
                onCopy = onCopy,
                onOutputUpdate = { title, out ->
                    activeToolTitle = title
                    toolOutput = out
                }
            )
        }

        // 1. Full Website / Domain Source ZIP Downloader Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Slate900),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Emerald500.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderZip,
                            contentDescription = "Full Site ZIP Downloader",
                            tint = Emerald400,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Full Website Source ZIP Downloader",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Downloads HTML + JS + CSS + Assets + Headers + Tree into 1 .zip",
                                fontSize = 11.sp,
                                color = Color(0xFF94A3B8)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = targetUrl,
                        onValueChange = { targetUrl = it },
                        label = { Text("Target Website / Domain URL", fontSize = 11.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Emerald400,
                            unfocusedBorderColor = Slate800,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("zip_target_url_input")
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = includeExternalCdn,
                            onClick = { includeExternalCdn = !includeExternalCdn },
                            label = { Text("Include External CDN JS/CSS", fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Emerald500.copy(alpha = 0.25f),
                                selectedLabelColor = Emerald400
                            ),
                            modifier = Modifier.testTag("zip_include_external_chip")
                        )

                        IconButton(
                            onClick = {
                                val cleanUrl = targetUrl.trim().ifBlank { initialTargetUrl }
                                onCopy("tbrowser zip \"$cleanUrl\" site_source.zip", "Termux ZIP command copied!")
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy Termux ZIP command",
                                tint = Cyan400,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Button(
                        onClick = {
                            if (isBuildingZip) return@Button
                            scope.launch {
                                isBuildingZip = true
                                zipProgressText = "Starting site source capture..."
                                try {
                                    val normalizedTarget = targetUrl.trim().takeIf { it.isNotBlank() }
                                    val result = SiteZipExporter.exportSiteToZip(
                                        controller = viewModel,
                                        requestedUrl = normalizedTarget,
                                        includeExternal = includeExternalCdn,
                                        onProgress = { msg -> zipProgressText = msg }
                                    )
                                    lastZipResult = result
                                    activeToolTitle = "📦 ZIP Export Complete"
                                    toolOutput = result.summaryText +
                                        "\nTermux CLI:\ntbrowser zip \"${result.targetUrl}\" \"${result.filename}\""
                                    // Prompt zero-permission Android file save dialog immediately
                                    saveZipLauncher.launch(result.filename)
                                } catch (e: Exception) {
                                    activeToolTitle = "ZIP Export Error"
                                    toolOutput = "Failed to export site ZIP: ${e.message}"
                                } finally {
                                    isBuildingZip = false
                                    zipProgressText = ""
                                }
                            }
                        },
                        enabled = !isBuildingZip,
                        colors = ButtonDefaults.buttonColors(containerColor = Emerald500),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("export_site_zip_button")
                    ) {
                        if (isBuildingZip) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = zipProgressText.ifBlank { "Archiving website..." },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Build & Save Full Site Source (.ZIP)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (isBuildingZip) {
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            color = Emerald400,
                            trackColor = Slate800,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    lastZipResult?.let { res ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(TerminalBlack)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = res.filename,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = Emerald400,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${res.filesArchived} files • ${String.format(Locale.US, "%.1f KB", res.totalBytes / 1024.0)}",
                                    fontSize = 10.sp,
                                    color = Color(0xFF94A3B8)
                                )
                            }
                            OutlinedButton(
                                onClick = { saveZipLauncher.launch(res.filename) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .height(40.dp)
                                    .testTag("resave_zip_button")
                            ) {
                                Text("Save Again", fontSize = 11.sp, color = Cyan400)
                            }
                        }
                    }
                }
            }
        }

        // 2. Built-In Passive Security & Recon Toolkit Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Slate900),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "🛡️ Website Security Assessment & Subdomain Finder (v6.0)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Passive OSINT & defensive auditing: Subdomains, DNS/SPF/DMARC, WAF, TLS, Secrets & Scorecard",
                                fontSize = 11.sp,
                                color = Color(0xFF94A3B8)
                            )
                        }
                        IconButton(
                            onClick = {
                                val dom = SubdomainAndSecAuditEngine.extractRootDomain(
                                    targetUrl.trim().ifBlank { initialTargetUrl }
                                ).ifBlank { "example.com" }
                                onCopy("tbrowser subdomains $dom --log", "Copied Subdomain Finder CLI command!")
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("copy_subdomains_cli_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy Subdomain Finder Termux command",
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
                                scope.launch {
                                    isRunningTool = true
                                    activeToolTitle = "🌐 Passive Subdomain Finder"
                                    val tgt = targetUrl.trim().ifBlank { initialTargetUrl }
                                    toolOutput = "Querying Certificate Transparency (crt.sh), OSINT & DNS for $tgt..."
                                    val report = SubdomainAndSecAuditEngine.findSubdomains(tgt, resolveDns = true, probeHttp = false, full = false)
                                    toolOutput = report.formattedText
                                    isRunningTool = false
                                }
                            },
                            enabled = !isRunningTool,
                            colors = ButtonDefaults.buttonColors(containerColor = Emerald500),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("tool_subdomains_button")
                        ) {
                            Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Subdomains", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = {
                                scope.launch {
                                    isRunningTool = true
                                    activeToolTitle = "🛡️ Executive Security Report"
                                    val tgt = targetUrl.trim().ifBlank { initialTargetUrl }
                                    toolOutput = "Running full passive assessment (Headers + TLS + WAF + SPF/DMARC/CAA) for $tgt..."
                                    val (text, _) = SubdomainAndSecAuditEngine.runComprehensiveSecurityReport(tgt)
                                    toolOutput = text
                                    isRunningTool = false
                                }
                            },
                            enabled = !isRunningTool,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0E7490)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("tool_sec_report_button")
                        ) {
                            Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sec Report", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }

                        Button(
                            onClick = {
                                scope.launch {
                                    isRunningTool = true
                                    activeToolTitle = "📧 DNS & Email Security (SPF/DMARC/CAA)"
                                    val tgt = targetUrl.trim().ifBlank { initialTargetUrl }
                                    toolOutput = "Auditing SPF, DMARC, CAA & MX via DNS-over-HTTPS for $tgt..."
                                    val res = SubdomainAndSecAuditEngine.auditDnsAndEmailSecurity(tgt)
                                    toolOutput = res.formattedText
                                    isRunningTool = false
                                }
                            },
                            enabled = !isRunningTool,
                            colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("tool_dns_sec_button")
                        ) {
                            Icon(Icons.Default.Dns, contentDescription = null, tint = Cyan400, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("DNS / Mail Sec", fontSize = 12.sp, color = Color.White)
                        }

                        Button(
                            onClick = {
                                scope.launch {
                                    isRunningTool = true
                                    activeToolTitle = "🛡️ Passive WAF / CDN Fingerprint"
                                    val tgt = targetUrl.trim().ifBlank { initialTargetUrl }
                                    toolOutput = "Fingerprinting WAF & CDN response headers for $tgt..."
                                    val res = SubdomainAndSecAuditEngine.detectWafAndCdn(tgt)
                                    toolOutput = res.formattedText
                                    isRunningTool = false
                                }
                            },
                            enabled = !isRunningTool,
                            colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("tool_waf_button")
                        ) {
                            Icon(Icons.Default.Radar, contentDescription = null, tint = Emerald400, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("WAF / CDN", fontSize = 12.sp, color = Color.White)
                        }

                        Button(
                            onClick = {
                                scope.launch {
                                    isRunningTool = true
                                    activeToolTitle = "🕰️ Wayback URL Archive"
                                    val tgt = targetUrl.trim().ifBlank { initialTargetUrl }
                                    toolOutput = "Fetching passive historical URLs from Wayback Machine CDX for $tgt..."
                                    val (text, _) = SubdomainAndSecAuditEngine.fetchWaybackUrls(tgt)
                                    toolOutput = text
                                    isRunningTool = false
                                }
                            },
                            enabled = !isRunningTool,
                            colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("tool_wayback_button")
                        ) {
                            Icon(Icons.Default.History, contentDescription = null, tint = Color(0xFFA78BFA), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Wayback URLs", fontSize = 12.sp, color = Color.White)
                        }

                        Button(
                            onClick = {
                                scope.launch {
                                    isRunningTool = true
                                    activeToolTitle = "🔑 Client Secret Leak Audit"
                                    toolOutput = "Scanning active page DOM & inline scripts for exposed key patterns (masked)..."
                                    val raw = viewModel.executeJs(SubdomainAndSecAuditEngine.buildClientSecretAuditJs())
                                    toolOutput = raw
                                    isRunningTool = false
                                }
                            },
                            enabled = !isRunningTool,
                            colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("tool_secret_scan_button")
                        ) {
                            Icon(Icons.Default.VpnKey, contentDescription = null, tint = Color(0xFFF97316), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Secret Scan", fontSize = 12.sp, color = Color.White)
                        }

                        Button(
                            onClick = {
                                scope.launch {
                                    isRunningTool = true
                                    activeToolTitle = "🛡️ Full Security Audit"
                                    toolOutput = "Running headers grade, TLS inspection, DNS & tech fingerprinting..."
                                    val tgt = targetUrl.trim().ifBlank { initialTargetUrl }
                                    val report = WebSecurityAuditor.runFullAudit(tgt)
                                    toolOutput = report.formattedText
                                    isRunningTool = false
                                }
                            },
                            enabled = !isRunningTool,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0E7490)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("tool_full_audit_button")
                        ) {
                            Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Full Audit", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }

                        Button(
                            onClick = {
                                scope.launch {
                                    isRunningTool = true
                                    activeToolTitle = "🔐 SSL / TLS Certificate"
                                    toolOutput = "Inspecting TLS handshake & X.509 certificate chain..."
                                    val tgt = targetUrl.trim().ifBlank { initialTargetUrl }
                                    val report = WebSecurityAuditor.runFullAudit(tgt)
                                    val ssl = report.ssl
                                    toolOutput = buildString {
                                        appendLine("🔐 SSL / TLS Certificate: ${ssl.url}")
                                        if (ssl.error != null) {
                                            appendLine("Error: ${ssl.error}")
                                        } else if (!ssl.isHttps) {
                                            appendLine("Plain HTTP (No TLS certificate)")
                                        } else {
                                            appendLine("Protocol   : ${ssl.tlsVersion}")
                                            appendLine("Cipher     : ${ssl.cipherSuite}")
                                            appendLine("Subject    : ${ssl.subject}")
                                            appendLine("Issuer     : ${ssl.issuer}")
                                            appendLine("Valid      : ${ssl.validFrom} -> ${ssl.validUntil} (${ssl.daysRemaining} days left)")
                                            if (ssl.sans.isNotEmpty()) {
                                                appendLine("SANs (${ssl.sans.size}): ${ssl.sans.joinToString(", ")}")
                                            }
                                        }
                                    }
                                    isRunningTool = false
                                }
                            },
                            enabled = !isRunningTool,
                            colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("tool_ssl_button")
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = Emerald400, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("SSL / TLS", fontSize = 12.sp, color = Color.White)
                        }

                        Button(
                            onClick = {
                                scope.launch {
                                    isRunningTool = true
                                    activeToolTitle = "🔑 Storage & JWT Decoder"
                                    toolOutput = "Scanning localStorage, sessionStorage & cookies for JWT tokens..."
                                    val (_, formatted) = WebSecurityAuditor.inspectStorageAndJwt(viewModel)
                                    toolOutput = formatted
                                    isRunningTool = false
                                }
                            },
                            enabled = !isRunningTool,
                            colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("tool_jwt_button")
                        ) {
                            Icon(Icons.Default.Key, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Storage & JWT", fontSize = 12.sp, color = Color.White)
                        }

                        Button(
                            onClick = {
                                scope.launch {
                                    isRunningTool = true
                                    activeToolTitle = "📜 JS, Forms & API Recon"
                                    toolOutput = "Extracting scripts, forms, source maps & API paths..."
                                    val (_, formatted) = WebSecurityAuditor.inspectEndpointsAndForms(viewModel)
                                    toolOutput = formatted
                                    isRunningTool = false
                                }
                            },
                            enabled = !isRunningTool,
                            colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("tool_endpoints_button")
                        ) {
                            Icon(Icons.Default.Code, contentDescription = null, tint = Cyan400, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("JS & Endpoints", fontSize = 12.sp, color = Color.White)
                        }

                        Button(
                            onClick = {
                                scope.launch {
                                    isRunningTool = true
                                    activeToolTitle = "🌳 Website File Tree"
                                    toolOutput = "Extracting website directory & file structure..."
                                    val raw = viewModel.executeJs(WebsiteStructureExtractor.buildExtractionJs())
                                    val res = WebsiteStructureExtractor.parseAndBuildTree(raw)
                                    toolOutput = res.asciiTree
                                    isRunningTool = false
                                }
                            },
                            enabled = !isRunningTool,
                            colors = ButtonDefaults.buttonColors(containerColor = Slate800),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("tool_tree_button")
                        ) {
                            Icon(Icons.Default.AccountTree, contentDescription = null, tint = Emerald400, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("File Tree", fontSize = 12.sp, color = Color.White)
                        }
                    }
                }
            }
        }

        // 3. Formatted Report Output Console
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = TerminalBlack),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Slate800, RoundedCornerShape(12.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isRunningTool) {
                                CircularProgressIndicator(
                                    color = Emerald400,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = activeToolTitle,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Emerald400
                            )
                        }
                        IconButton(
                            onClick = { onCopy(toolOutput, "Report copied to clipboard!") },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("copy_security_report_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy report",
                                tint = Emerald400,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    SelectionContainer {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 160.dp)
                        ) {
                            Text(
                                text = toolOutput,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                fontFamily = FontFamily.Monospace,
                                color = TerminalTextGreen
                            )
                        }
                    }
                }
            }
        }
    }
}
