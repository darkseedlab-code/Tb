package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CommandLogItem
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Emerald500
import com.example.ui.theme.TerminalTextGreen
import com.example.util.CommandLogger
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * On-screen scrollable debug overlay for inspecting and troubleshooting incoming
 * Termux commands and automation scripts in real-time.
 */
@Composable
fun CommandDebugOverlay(
    logs: List<CommandLogItem>,
    isExpanded: Boolean,
    onToggleExpand: (Boolean) -> Unit,
    onClose: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current

    var selectedFilter by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var expandedLogId by remember { mutableStateOf<String?>(null) }

    // Auto-scroll to top when a new command arrives
    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.animateScrollToItem(0)
        }
    }

    fun copyToClipboard(text: String, msg: String = "Copied to clipboard") {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Termux Script Log", text))
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    // Filtered logs computation
    val filteredLogs by remember(logs, selectedFilter, searchQuery) {
        derivedStateOf {
            logs.filter { item ->
                val matchesFilter = when (selectedFilter) {
                    "ERRORS" -> !item.isSuccess || item.statusCode >= 400
                    "POST" -> item.method == "POST"
                    "GET" -> item.method == "GET"
                    "ACTIONS" -> item.endpoint.startsWith("/open") || item.endpoint.startsWith("/click") ||
                            item.endpoint.startsWith("/type") || item.endpoint.startsWith("/eval")
                    else -> true
                }
                val matchesSearch = if (searchQuery.isBlank()) true else {
                    item.endpoint.contains(searchQuery, ignoreCase = true) ||
                            (item.payload?.contains(searchQuery, ignoreCase = true) == true) ||
                            item.responseSummary.contains(searchQuery, ignoreCase = true) ||
                            item.method.contains(searchQuery, ignoreCase = true)
                }
                matchesFilter && matchesSearch
            }
        }
    }

    val errorCount by remember(logs) {
        derivedStateOf { logs.count { !it.isSuccess || it.statusCode >= 400 } }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag("command_debug_overlay"),
        contentAlignment = Alignment.TopCenter
    ) {
        if (!isExpanded) {
            // ==========================================
            // MINIMIZED FLOATING PILL (HUD)
            // ==========================================
            val latest = logs.firstOrNull()
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xF2090D16)
                ),
                shape = RoundedCornerShape(20.dp),
                border = androidx.compose.foundation.BorderStroke(1.2.dp, Emerald500.copy(alpha = 0.6f)),
                modifier = Modifier
                    .shadow(10.dp, RoundedCornerShape(20.dp))
                    .clickable { onToggleExpand(true) }
                    .testTag("command_debug_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Pulsing emerald indicator
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (latest?.isSuccess == false) Color(0xFFF87171) else Emerald400)
                    )
                    Icon(
                        imageVector = Icons.Default.Terminal,
                        contentDescription = "Termux Debug HUD",
                        tint = Emerald400,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (latest != null) {
                            "${latest.method} ${latest.endpoint} [${latest.statusCode}] • ${latest.durationMs}ms"
                        } else {
                            "Termux Debugger: :8765 ready"
                        },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (logs.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (errorCount > 0) Color(0xFFDC2626) else Emerald600)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "${logs.size}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Expand Debug Overlay",
                        tint = Emerald400,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        } else {
            // ==========================================
            // EXPANDED SCROLLABLE TERMINAL HUD
            // ==========================================
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xF7060A12) // Deep cyber terminal background
                ),
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.5.dp, Emerald400.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 220.dp, max = 340.dp)
                    .shadow(16.dp, RoundedCornerShape(14.dp))
                    .testTag("command_debug_expanded_hud")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp)
                ) {
                    // Header Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Emerald400)
                            )
                            Text(
                                text = ">_ TERMUX SCRIPT DEBUGGER",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Emerald400
                            )
                            Text(
                                text = "(${filteredLogs.size}/${logs.size})",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = Cyan400
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            // Copy All Button
                            IconButton(
                                onClick = {
                                    val dump = CommandLogger.exportLogsAsText()
                                    copyToClipboard(dump, "All script execution logs copied!")
                                },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = "Copy all logs",
                                    tint = Cyan400,
                                    modifier = Modifier.size(14.dp)
                                )
                            }

                            // Clear Button
                            IconButton(
                                onClick = onClearLogs,
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Clear logs",
                                    tint = Color(0xFFF87171),
                                    modifier = Modifier.size(15.dp)
                                )
                            }

                            // Minimize Button
                            IconButton(
                                onClick = { onToggleExpand(false) },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowUp,
                                    contentDescription = "Minimize HUD",
                                    tint = Color.White,
                                    modifier = Modifier.size(17.dp)
                                )
                            }

                            // Hide HUD Button
                            IconButton(
                                onClick = onClose,
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close HUD",
                                    tint = Color(0xFF94A3B8),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Filter Chips & Search Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LazyRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            item {
                                DebugFilterChip(
                                    label = "ALL (${logs.size})",
                                    selected = selectedFilter == "ALL",
                                    onClick = { selectedFilter = "ALL" }
                                )
                            }
                            item {
                                DebugFilterChip(
                                    label = "ERRORS ($errorCount)",
                                    selected = selectedFilter == "ERRORS",
                                    isError = errorCount > 0,
                                    onClick = { selectedFilter = "ERRORS" }
                                )
                            }
                            item {
                                DebugFilterChip(
                                    label = "ACTIONS",
                                    selected = selectedFilter == "ACTIONS",
                                    onClick = { selectedFilter = "ACTIONS" }
                                )
                            }
                            item {
                                DebugFilterChip(
                                    label = "POST",
                                    selected = selectedFilter == "POST",
                                    onClick = { selectedFilter = "POST" }
                                )
                            }
                            item {
                                DebugFilterChip(
                                    label = "GET",
                                    selected = selectedFilter == "GET",
                                    onClick = { selectedFilter = "GET" }
                                )
                            }
                        }

                        // Compact search box
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Filter...", fontSize = 10.sp, color = Color(0xFF64748B)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Emerald400,
                                unfocusedBorderColor = Color(0xFF334155),
                                focusedContainerColor = Color(0xFF0F172A),
                                unfocusedContainerColor = Color(0xFF0F172A)
                            ),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .width(90.dp)
                                .height(32.dp)
                                .testTag("log_search_input")
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Scrollable List of Logs
                    if (filteredLogs.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (logs.isEmpty())
                                        "⚡ Listening on 127.0.0.1:8765\nAwaiting commands from Termux..."
                                    else
                                        "No logs match filter '$selectedFilter'",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = Color(0xFF94A3B8),
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "Try: tbrowser open 'https://github.com'",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = Emerald400
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .testTag("log_lazy_column"),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(filteredLogs, key = { it.id }) { log ->
                                LogRowItem(
                                    log = log,
                                    isExpanded = expandedLogId == log.id,
                                    onToggleExpand = {
                                        expandedLogId = if (expandedLogId == log.id) null else log.id
                                    },
                                    onCopy = { text, msg -> copyToClipboard(text, msg) }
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
private fun DebugFilterChip(
    label: String,
    selected: Boolean,
    isError: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    selected && isError -> Color(0xFFDC2626)
                    selected -> Emerald500
                    isError -> Color(0x33DC2626)
                    else -> Color(0xFF1E293B)
                }
            )
            .border(
                1.dp,
                if (selected) Color.White.copy(alpha = 0.4f) else Color.Transparent,
                RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color.White else if (isError) Color(0xFFF87171) else Color(0xFF94A3B8)
        )
    }
}

@Composable
private fun LogRowItem(
    log: CommandLogItem,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onCopy: (String, String) -> Unit
) {
    val timeStr = remember(log.timestamp) {
        SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(Date(log.timestamp))
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF111827))
            .border(
                1.dp,
                if (!log.isSuccess) Color(0x66DC2626) else Color(0x2210B981),
                RoundedCornerShape(6.dp)
            )
            .clickable { onToggleExpand() }
            .padding(horizontal = 6.dp, vertical = 5.dp)
            .animateContentSize()
            .testTag("log_row_${log.id}")
    ) {
        Column {
            // Main Summary Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Timestamp
                    Text(
                        text = timeStr,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        color = Color(0xFF64748B)
                    )

                    // Method Badge
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                when (log.method) {
                                    "POST" -> Emerald500.copy(alpha = 0.25f)
                                    "GET" -> Cyan400.copy(alpha = 0.25f)
                                    "AM-BROADCAST" -> Color(0xFFF59E0B).copy(alpha = 0.25f)
                                    else -> Color.DarkGray
                                }
                            )
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = log.method,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = when (log.method) {
                                "POST" -> Emerald400
                                "GET" -> Cyan400
                                "AM-BROADCAST" -> Color(0xFFF59E0B)
                                else -> Color.White
                            }
                        )
                    }

                    // Endpoint
                    Text(
                        text = log.endpoint,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Status Code Badge
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (log.isSuccess) Emerald500.copy(alpha = 0.2f) else Color(0x44DC2626))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "${log.statusCode}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (log.isSuccess) Emerald400 else Color(0xFFF87171)
                        )
                    }

                    // Duration
                    Text(
                        text = "${log.durationMs}ms",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 8.sp,
                        color = Cyan400
                    )

                    // Toggle expand arrow
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = "Expand details",
                        tint = Color(0xFF64748B),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // Quick Request/Response preview if not expanded
            if (!isExpanded) {
                if (!log.payload.isNullOrBlank()) {
                    Text(
                        text = "req: ${log.payload}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        color = Color(0xFF94A3B8),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "res: ${log.responseSummary}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    color = if (log.isSuccess) TerminalTextGreen else Color(0xFFF87171),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                // ==========================================
                // EXPANDED INSPECTION VIEW FOR SCRIPT DEBUGGING
                // ==========================================
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF0B0F17))
                        .padding(6.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        if (!log.clientIp.isNullOrBlank()) {
                            Text(
                                text = "Client IP: ${log.clientIp}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                color = Color(0xFF94A3B8)
                            )
                        }

                        if (!log.payload.isNullOrBlank()) {
                            Text(
                                text = "REQUEST PAYLOAD:",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                color = Cyan400
                            )
                            Text(
                                text = log.payload,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                color = Color.White
                            )
                        }

                        Text(
                            text = "RESPONSE:",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (log.isSuccess) Emerald400 else Color(0xFFF87171)
                        )
                        Text(
                            text = log.responseSummary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            color = if (log.isSuccess) Color(0xFFE2E8F0) else Color(0xFFFCA5A5)
                        )

                        if (!log.errorMessage.isNullOrBlank()) {
                            Text(
                                text = "ERROR DETAILS: ${log.errorMessage}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                color = Color(0xFFF87171)
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        // Action Buttons: Copy cURL, Copy Response
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFF1E293B))
                                    .clickable {
                                        val curl = CommandLogger.generateCurlCommand(log)
                                        onCopy(curl, "cURL command copied to clipboard!")
                                    }
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy cURL",
                                        tint = Emerald400,
                                        modifier = Modifier.size(10.dp)
                                    )
                                    Text(
                                        text = "Copy cURL",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Emerald400
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFF1E293B))
                                    .clickable {
                                        onCopy(log.responseSummary, "Response copied to clipboard!")
                                    }
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy Response",
                                        tint = Cyan400,
                                        modifier = Modifier.size(10.dp)
                                    )
                                    Text(
                                        text = "Copy Response",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Cyan400
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
private val Emerald600 = Color(0xFF059669)
