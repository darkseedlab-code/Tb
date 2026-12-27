package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.model.CommandLogItem
import com.example.model.ServerStatus
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Emerald500
import com.example.ui.theme.Slate800
import com.example.ui.theme.Slate900
import com.example.ui.theme.TerminalBlack
import com.example.ui.theme.TerminalTextGreen
import com.example.util.ResponseInterceptorManager
import com.example.viewmodel.BrowserViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TermuxCommandCenterSheet(
    serverStatus: ServerStatus,
    logs: List<CommandLogItem>,
    viewModel: BrowserViewModel,
    initialTab: Int = 0,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val pendingIntercepts by ResponseInterceptorManager.pendingIntercepts.collectAsStateWithLifecycle()
    val isInterceptEnabled by ResponseInterceptorManager.isInterceptEnabled.collectAsStateWithLifecycle()
    var selectedTab by remember {
        mutableIntStateOf(if (pendingIntercepts.isNotEmpty()) 0 else initialTab)
    }

    // Active URL for dynamic command target substitution
    val currentActiveUrl = remember {
        viewModel.tabs.value.find { it.id == viewModel.activeTabId.value }?.url ?: "https://www.google.com"
    }

    // In-app test command state
    var testCommandInput by remember { mutableStateOf("open https://github.com") }
    var testCommandOutput by remember { mutableStateOf("Output will appear here...") }
    var isExecutingTest by remember { mutableStateOf(false) }

    // Port editing state
    var editPortInput by remember { mutableStateOf(serverStatus.port.toString()) }
    var showPortDialog by remember { mutableStateOf(false) }

    fun copyToClipboard(text: String, message: String = "Copied to clipboard!") {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("Termux Command", text)
        clipboard.setPrimaryClip(clip)
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("termux_command_center_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .padding(horizontal = 16.dp)
        ) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Emerald500.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Terminal,
                            contentDescription = "Termux Hub",
                            tint = Emerald400,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Termux Command Hub",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Control browser directly from Termux terminal",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Server Status Card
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(if (serverStatus.isRunning) Emerald400 else Color.Red)
                            )
                            Text(
                                text = if (serverStatus.isRunning) "SERVER ACTIVE" else "SERVER STOPPED",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (serverStatus.isRunning) Emerald400 else Color.Red,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            // Restart / Rebind button
                            IconButton(
                                onClick = {
                                    val port = editPortInput.toIntOrNull() ?: 8765
                                    viewModel.startServer(port)
                                    Toast.makeText(context, "Server restarted on port $port", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Restart server",
                                    tint = Emerald400,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    SelectionContainer {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Local: ${serverStatus.termuxUrl}",
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                                IconButton(
                                    onClick = { copyToClipboard(serverStatus.termuxUrl, "Server URL copied!") },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy URL",
                                        tint = Emerald400,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }

                            if (serverStatus.wifiAddress != null) {
                                Text(
                                    text = "Wi-Fi: ${serverStatus.lanUrl}",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = Cyan400
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // 1-Tap Termux Setup Command Box
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(TerminalBlack)
                            .border(1.dp, Emerald500.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                            .padding(8.dp)
                    ) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "⚡ 1-Tap Termux Setup Script:",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Emerald400
                                )
                                Button(
                                    onClick = {
                                        val installCmd = "curl -fsSL ${serverStatus.termuxUrl}/cli.sh -o \"\$PREFIX/bin/tbrowser\" && chmod +x \"\$PREFIX/bin/tbrowser\""
                                        copyToClipboard(installCmd, "Termux setup command copied! Open Termux and paste.")
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Emerald500),
                                    shape = RoundedCornerShape(6.dp),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Copy Install", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "curl -fsSL ${serverStatus.termuxUrl}/cli.sh -o \"\$PREFIX/bin/tbrowser\" && chmod +x \"\$PREFIX/bin/tbrowser\"",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = TerminalTextGreen,
                                maxLines = 2
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Navigation Tabs (Live Intercept, Bug Hunt A-Z, Playground, Live Logs, Cheat Sheet)
            val interceptTitle = when {
                pendingIntercepts.isNotEmpty() -> "⚡ Intercept (${pendingIntercepts.size} paused)"
                isInterceptEnabled -> "⚡ Intercept (ON)"
                else -> "⚡ Intercept"
            }
            val tabTitles = listOf(
                interceptTitle,
                "🛡️ Tools & ZIP",
                "🎯 Bug Hunt A-Z (${com.example.util.BugHuntCommandsRepository.commands.size})",
                "Playground",
                "Live Logs (${logs.size})",
                "Cheat Sheet"
            )
            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                edgePadding = 0.dp,
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth()
            ) {
                tabTitles.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = {
                            Text(
                                text = title,
                                fontSize = 12.sp,
                                fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            when (selectedTab) {
                // Tab 0: Burp-Style Live Response Intercept, Rules & HTTP History
                0 -> InterceptProxyTab()

                // Tab 1: Full Website Source ZIP Downloader & Built-In Security Toolkit
                1 -> SecurityToolsTab(
                    initialTargetUrl = currentActiveUrl,
                    viewModel = viewModel,
                    onCopy = { text, msg -> copyToClipboard(text, msg) }
                )

                // Tab 2: Bug Hunting A to Z Commands
                2 -> BugHuntTab(
                    initialTargetUrl = currentActiveUrl,
                    onRunInPlayground = { cmd ->
                        testCommandInput = cmd
                        selectedTab = 3
                        scope.launch {
                            isExecutingTest = true
                            testCommandOutput = executeTestCommand(cmd, viewModel)
                            isExecutingTest = false
                        }
                    }
                )

                // Tab 3: In-App Terminal Playground
                3 -> PlaygroundTab(
                    testCommandInput = testCommandInput,
                    onCommandInputChange = { testCommandInput = it },
                    testCommandOutput = testCommandOutput,
                    isExecuting = isExecutingTest,
                    onExecute = {
                        scope.launch {
                            isExecutingTest = true
                            testCommandOutput = executeTestCommand(testCommandInput, viewModel)
                            isExecutingTest = false
                        }
                    },
                    onQuickCommand = { cmd ->
                        testCommandInput = cmd
                        scope.launch {
                            isExecutingTest = true
                            testCommandOutput = executeTestCommand(cmd, viewModel)
                            isExecutingTest = false
                        }
                    },
                    onCopyOutput = {
                        copyToClipboard(testCommandOutput, "Output copied!")
                    }
                )

                // Tab 4: Live Command Logs
                4 -> LiveLogsTab(
                    logs = logs,
                    onClear = { viewModel.clearLogs() },
                    onCopyAll = {
                        val text = logs.joinToString("\n") {
                            "[${SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it.timestamp))}] ${it.method} ${it.endpoint} (${it.statusCode}) - ${it.responseSummary}"
                        }
                        copyToClipboard(text, "All logs copied!")
                    }
                )

                // Tab 5: Cheatsheet & Scripts Guide
                5 -> CheatSheetTab(
                    port = serverStatus.port,
                    onCopy = { text, msg -> copyToClipboard(text, msg) }
                )
            }
        }
    }
}

@Composable
private fun PlaygroundTab(
    testCommandInput: String,
    onCommandInputChange: (String) -> Unit,
    testCommandOutput: String,
    isExecuting: Boolean,
    onExecute: () -> Unit,
    onQuickCommand: (String) -> Unit,
    onCopyOutput: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "⚡ Quick Preset Commands (Tap to execute):",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))

        val presetCommands = listOf(
            "audit",
            "jwt",
            "endpoints",
            "ssl",
            "structure",
            "intercept status",
            "open https://github.com",
            "eval document.title",
            "status"
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(presetCommands) { cmd ->
                FilterChip(
                    selected = false,
                    onClick = { onQuickCommand(cmd) },
                    label = { Text(cmd, fontSize = 11.sp, fontFamily = FontFamily.Monospace) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = testCommandInput,
                onValueChange = onCommandInputChange,
                modifier = Modifier
                    .weight(1f)
                    .testTag("test_command_input"),
                placeholder = { Text("e.g. open https://example.com or eval document.title", fontSize = 11.sp) },
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Emerald400,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                )
            )

            Button(
                onClick = onExecute,
                enabled = !isExecuting && testCommandInput.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Emerald500),
                modifier = Modifier.testTag("execute_test_command_button")
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Execute"
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text("Run", fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Output Console Box
        Card(
            colors = CardDefaults.cardColors(containerColor = TerminalBlack),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "CONSOLE OUTPUT:",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Emerald400,
                        fontFamily = FontFamily.Monospace
                    )
                    IconButton(
                        onClick = onCopyOutput,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy Output",
                            tint = Emerald400,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                SelectionContainer {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        item {
                            Text(
                                text = testCommandOutput,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = TerminalTextGreen
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveLogsTab(
    logs: List<CommandLogItem>,
    onClear: () -> Unit,
    onCopyAll: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Real-time requests received from Termux:",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = onCopyAll, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy all logs",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Clear logs",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        if (logs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No commands received yet.\nSend commands from Termux via curl or tbrowser!",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(logs, key = { it.id }) { item ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Slate900),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    // Method Badge
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(
                                                when (item.method) {
                                                    "GET" -> Cyan400.copy(alpha = 0.2f)
                                                    "POST" -> Emerald400.copy(alpha = 0.2f)
                                                    "AM-BROADCAST" -> Color(0xFFF59E0B).copy(alpha = 0.2f)
                                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                                }
                                            )
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = item.method,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = when (item.method) {
                                                "GET" -> Cyan400
                                                "POST" -> Emerald400
                                                "AM-BROADCAST" -> Color(0xFFF59E0B)
                                                else -> Color.White
                                            }
                                        )
                                    }

                                    Text(
                                        text = item.endpoint,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = Color.White
                                    )
                                }

                                if (!item.payload.isNullOrBlank()) {
                                    Text(
                                        text = "Payload: ${item.payload}",
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = Color(0xFF94A3B8),
                                        maxLines = 1
                                    )
                                }

                                Text(
                                    text = "→ ${item.responseSummary}",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (item.isSuccess) Emerald400 else Color.Red,
                                    maxLines = 1
                                )
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(item.timestamp)),
                                    fontSize = 9.sp,
                                    color = Color(0xFF64748B),
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(
                                    text = "${item.durationMs}ms",
                                    fontSize = 9.sp,
                                    color = Cyan400,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheatSheetTab(
    port: Int,
    onCopy: (String, String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                text = "📚 Termux Command & Automation Recipes (Hindi & English Guide)",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Emerald400
            )
            Text(
                text = "Apne Termux terminal se browser ko chalane ke 3 aasan tarike hain:",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Section 0: Burp-Style Live Response Intercept & Modify
        item {
            CodeSnippetCard(
                title = "0. ⚡ Live Response Intercept & Modify (Burp Suite Style)",
                description = "Termux se live HTTP responses ko pause karke edit, replace aur forward karo:",
                code = """
# Step 1: Live Intercept ON karo (optional scope filter ke sath):
tbrowser intercept on "example.com"

# Step 2: Paused responses dekho & body inspect karo:
tbrowser intercept list
tbrowser intercept show

# Step 3: Live response ko nano/vi me open karke edit & send karo:
tbrowser intercept edit

# Step 4: Ya 1-command me text replace karke forward karo:
tbrowser intercept replace '"role":"user"' '"role":"admin"'
tbrowser intercept forward

# Step 5: Automatic Match & Replace Rule (bina pause kiye auto-modify):
tbrowser rewrite add "*api/profile*" '"pro":false' '"pro":true' 200
tbrowser rewrite header "*example.com*" "X-Debug-Mode" "enabled"
tbrowser rewrite list

# Step 6: HTTP History & Session-Aware Repeater:
tbrowser traffic on
tbrowser traffic list
tbrowser repeat GET "https://example.com/api/me"
                """.trimIndent(),
                onCopy = { onCopy(it, "Live Intercept recipes copied!") }
            )
        }

        // Section 1: Headless Background Automation
        item {
            CodeSnippetCard(
                title = "1. 👻 Headless Background Automation (Bina App Open Kiye)",
                description = "Background me automation scripts chalao bina screen par browser open kiye:",
                code = """
# Step 1: Open page in background (Headless)
tbrowser headless open "https://wikipedia.org"

# Step 2: Scroll headless page down or up
tbrowser headless scroll down
tbrowser headless scroll up

# Step 3: Click buttons & fill forms headlessly
tbrowser headless click "button.search"
tbrowser headless type "input[name=q]" "Termux automation"

# Step 4: Extract page text & source
tbrowser headless text
tbrowser headless source > output.html

# Step 5: Capture headless screenshot
tbrowser headless screenshot headless_shot.png

# Step 6: Start / Stop background service
tbrowser headless start
tbrowser headless stop
                """.trimIndent(),
                onCopy = { onCopy(it, "Headless recipes copied!") }
            )
        }

        // Section 2: tbrowser CLI Tool
        item {
            CodeSnippetCard(
                title = "2. tbrowser CLI (Interactive UI Mode)",
                description = "Ek baar install karo, phir Termux me seedha yeh commands chalao:",
                code = """
# Step 1: Install in Termux (One-time)
curl -fsSL http://127.0.0.1:$port/cli.sh -o "${'$'}PREFIX/bin/tbrowser" && chmod +x "${'$'}PREFIX/bin/tbrowser"

# Step 2: Use in Termux:
tbrowser open "https://google.com"
tbrowser scroll down
tbrowser click "button.search"
tbrowser type "input[name=q]" "Android Python"
tbrowser source > page_source.html
tbrowser text > page_text.txt
tbrowser screenshot snap.png

# Step 3: Export cookies to cookies.txt (Netscape Format):
tbrowser cookies "https://amazon.in"
# (Pehle cookies.txt rm karega aur fresh cookies.txt save karega)
                """.trimIndent(),
                onCopy = { onCopy(it, "CLI recipes copied!") }
            )
        }

        // Section 2: Pure cURL REST API
        item {
            CodeSnippetCard(
                title = "2. Pure cURL Commands (HTTP API)",
                description = "Bina kisi tool ke direct curl se chalao:",
                code = """
# Open URL
curl -X POST http://127.0.0.1:$port/open -d '{"url":"https://wikipedia.org"}'

# Execute JavaScript
curl -X POST http://127.0.0.1:$port/eval -d '{"script":"document.title"}'

# Click Element
curl -X POST http://127.0.0.1:$port/click -d '{"selector":"#my-btn"}'

# Type Text into Form Input
curl -X POST http://127.0.0.1:$port/type -d '{"selector":"input#user","text":"termux"}'

# Extract Full Page HTML (Web Scraping)
curl http://127.0.0.1:$port/source > web.html

# Download Screenshot to Termux
curl http://127.0.0.1:$port/screenshot -o screenshot.png
                """.trimIndent(),
                onCopy = { onCopy(it, "cURL commands copied!") }
            )
        }

        // Section 3: Android am broadcast
        item {
            CodeSnippetCard(
                title = "3. Zero-Setup Android am broadcast",
                description = "Termux ke inbuilt Activity Manager se broadcast bhejo:",
                code = """
# Open URL
am broadcast -a com.aistudio.termuxbrowser.CMD --es cmd open --es url "https://github.com"

# Run JavaScript
am broadcast -a com.aistudio.termuxbrowser.CMD --es cmd js --es script "document.body.style.background='yellow'"

# Reload / Back
am broadcast -a com.aistudio.termuxbrowser.CMD --es cmd reload
am broadcast -a com.aistudio.termuxbrowser.CMD --es cmd back
am broadcast -a com.aistudio.termuxbrowser.CMD --es cmd scroll --ei y 800
                """.trimIndent(),
                onCopy = { onCopy(it, "am broadcast commands copied!") }
            )
        }

        // Section 4: Python Script
        item {
            CodeSnippetCard(
                title = "4. Python Automation Script in Termux",
                description = "Termux me Python se automate karne ke liye:",
                code = """
# Termux me run karo:
curl -s http://127.0.0.1:$port/python.py > bot.py
python bot.py
                """.trimIndent(),
                onCopy = { onCopy(it, "Python runner script copied!") }
            )
        }

        // Section 5: DOM & Element Attributes Inspection (Dynamic Interaction)
        item {
            CodeSnippetCard(
                title = "5. 🔍 DOM & Element Inspection (Dynamic Page Interaction)",
                description = "CSS selector se elements ke attributes (href, src, value, HTML) aur page DOM fetch karo:",
                code = """
# 1. Fetch complete page DOM summary (counts of headings, inputs, buttons, links):
curl -s http://127.0.0.1:$port/dom
# Ya CLI se:
tbrowser dom

# 2. Fetch specific element & all its attributes (class, id, value, rect, outerHTML):
curl -s "http://127.0.0.1:$port/element?selector=button.submit"
# Ya CLI se:
tbrowser element "button.submit"

# 3. Fetch a specific attribute directly (e.g. href, src, placeholder, disabled):
curl -s "http://127.0.0.1:$port/element?selector=a.link&attr=href"
tbrowser element "a.link" href

# 4. Fetch list of multiple matching elements:
curl -s "http://127.0.0.1:$port/elements?selector=a&limit=10"
tbrowser elements "a" 10

# 5. Background Headless DOM Inspection (Bina App Open Kiye):
tbrowser headless element "input[name=q]" placeholder
tbrowser headless dom
curl -s "http://127.0.0.1:$port/headless/element?selector=h1&attr=text"
                """.trimIndent(),
                onCopy = { onCopy(it, "DOM inspection recipes copied!") }
            )
        }
    }
}

@Composable
private fun CodeSnippetCard(
    title: String,
    description: String,
    code: String,
    onCopy: (String) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Slate900),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                IconButton(
                    onClick = { onCopy(code) },
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy code",
                        tint = Emerald400,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Text(
                text = description,
                fontSize = 10.sp,
                color = Color(0xFF94A3B8)
            )

            Spacer(modifier = Modifier.height(6.dp))

            SelectionContainer {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(TerminalBlack)
                        .padding(8.dp)
                ) {
                    Text(
                        text = code,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TerminalTextGreen
                    )
                }
            }
        }
    }
}

private suspend fun executeTestCommand(cmd: String, viewModel: BrowserViewModel): String {
    val trimmed = cmd.trim()
    val parts = trimmed.split(" ", limit = 2)
    val action = parts[0].lowercase()
    val arg = if (parts.size > 1) parts[1] else ""

    return try {
        when (action) {
            "intercept" -> {
                val sub = arg.trim().lowercase()
                when {
                    sub.startsWith("on") -> {
                        val scope = arg.trim().substringAfter("on", "").trim()
                        if (scope.isNotEmpty()) ResponseInterceptorManager.setScopeFilter(scope)
                        ResponseInterceptorManager.setInterceptEnabled(true)
                        "Live Intercept ON (scope='${ResponseInterceptorManager.scopeFilter.value}')"
                    }
                    sub == "off" -> {
                        ResponseInterceptorManager.setInterceptEnabled(false)
                        "Live Intercept OFF (all pending forwarded)"
                    }
                    sub == "forward" -> {
                        val count = ResponseInterceptorManager.forwardAllPending()
                        "Forwarded $count pending response(s)"
                    }
                    else -> ResponseInterceptorManager.getStatusSummaryJson().toString(2)
                }
            }
            "structure", "tree", "sitemap" -> {
                if (arg.isNotBlank() && !arg.startsWith("-")) {
                    viewModel.openUrl(arg, waitForLoad = true)
                }
                val js = com.example.util.WebsiteStructureExtractor.buildExtractionJs()
                val raw = viewModel.executeJs(js)
                val tree = com.example.util.WebsiteStructureExtractor.parseAndBuildTree(raw)
                tree.asciiTree
            }
            "audit", "headers", "ssl", "tls", "tech" -> {
                val activeUrl = (viewModel.getBrowserState()["url"] as? String) ?: "https://example.com"
                val target = arg.trim().ifBlank { activeUrl }
                val report = com.example.util.WebSecurityAuditor.runFullAudit(target)
                when (action) {
                    "tech" -> "🧬 Tech Stack (${report.url}):\n" +
                        (report.technologies.ifEmpty { listOf("None fingerprinted") }).joinToString("\n• ", prefix = "• ")
                    "ssl", "tls" -> buildString {
                        appendLine("🔐 TLS/SSL: ${report.ssl.url}")
                        appendLine("Protocol : ${report.ssl.tlsVersion} (${report.ssl.cipherSuite})")
                        appendLine("Subject  : ${report.ssl.subject}")
                        appendLine("Issuer   : ${report.ssl.issuer}")
                        appendLine("Validity : ${report.ssl.validFrom} -> ${report.ssl.validUntil} (${report.ssl.daysRemaining}d left)")
                        if (report.ssl.sans.isNotEmpty()) appendLine("SANs     : ${report.ssl.sans.joinToString(", ")}")
                    }
                    else -> report.formattedText
                }
            }
            "storage", "jwt" -> {
                val (_, formatted) = com.example.util.WebSecurityAuditor.inspectStorageAndJwt(viewModel)
                formatted
            }
            "endpoints" -> {
                val (_, formatted) = com.example.util.WebSecurityAuditor.inspectEndpointsAndForms(viewModel)
                formatted
            }
            "zip", "mirror", "download-zip" -> {
                val res = com.example.util.SiteZipExporter.exportSiteToZip(
                    controller = viewModel,
                    requestedUrl = arg.trim().takeIf { it.isNotBlank() }
                )
                res.summaryText + "\nTip: Use the '🛡️ Tools & ZIP' tab to save ${res.filename} to device, or run `tbrowser zip` in Termux!"
            }
            "open" -> {
                val url = if (arg.isNotBlank()) arg else "https://www.google.com"
                val ok = viewModel.openUrl(url)
                "Navigating to $url (Success: $ok)"
            }
            "eval", "js" -> {
                val script = if (arg.isNotBlank()) arg else "document.title"
                val res = viewModel.executeJs(script)
                "Result: $res"
            }
            "status" -> {
                val state = viewModel.getBrowserState()
                org.json.JSONObject(state).toString(2)
            }
            "source", "html" -> {
                val html = viewModel.getPageSource()
                "HTML Length: ${html.length} chars\nPreview:\n${html.take(300)}..."
            }
            "text" -> {
                val text = viewModel.getPageText()
                "Text Length: ${text.length} chars\nPreview:\n${text.take(300)}..."
            }
            "screenshot" -> {
                val bytes = viewModel.takeScreenshot()
                if (bytes != null) "Screenshot captured successfully! Size: ${bytes.size} bytes PNG"
                else "Failed to capture screenshot"
            }
            "scroll" -> {
                val y = arg.toIntOrNull() ?: 500
                val ok = viewModel.scroll(0, y)
                "Scrolled to $y (Success: $ok)"
            }
            "click" -> {
                val sel = if (arg.isNotBlank()) arg else "button"
                val ok = viewModel.clickElement(sel)
                "Clicked selector '$sel' (Success: $ok)"
            }
            "type", "fill" -> {
                val typeParts = arg.split(" ", limit = 2)
                val sel = typeParts.getOrNull(0) ?: "input"
                val txt = typeParts.getOrNull(1) ?: "Test from playground"
                val ok = viewModel.fillInput(sel, txt)
                "Typed '$txt' into '$sel' (Success: $ok)"
            }
            "back" -> {
                val ok = viewModel.goBack()
                "Navigated back: $ok"
            }
            "forward" -> {
                val ok = viewModel.goForward()
                "Navigated forward: $ok"
            }
            "reload" -> {
                viewModel.reload()
                "Reloaded page"
            }
            else -> {
                // If user just typed a URL or search query directly
                viewModel.openUrl(cmd)
                "Navigating to $cmd"
            }
        }
    } catch (e: Exception) {
        "Error executing command: ${e.message}"
    }
}
