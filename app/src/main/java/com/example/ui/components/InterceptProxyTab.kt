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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Http
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.InterceptAction
import com.example.model.InterceptRule
import com.example.model.PendingIntercept
import com.example.model.TrafficRecord
import com.example.ui.theme.Amber400
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Emerald500
import com.example.ui.theme.Red400
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate800
import com.example.ui.theme.Slate900
import com.example.ui.theme.TerminalBlack
import com.example.ui.theme.TerminalTextGreen
import com.example.util.ResponseInterceptorManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun InterceptProxyTab() {
    val context = LocalContext.current
    val isInterceptEnabled by ResponseInterceptorManager.isInterceptEnabled.collectAsStateWithLifecycle()
    val isTrafficCaptureEnabled by ResponseInterceptorManager.isTrafficCaptureEnabled.collectAsStateWithLifecycle()
    val scopeFilter by ResponseInterceptorManager.scopeFilter.collectAsStateWithLifecycle()
    val textOnly by ResponseInterceptorManager.interceptTextOnly.collectAsStateWithLifecycle()
    val pendingList by ResponseInterceptorManager.pendingIntercepts.collectAsStateWithLifecycle()
    val rules by ResponseInterceptorManager.rules.collectAsStateWithLifecycle()
    val history by ResponseInterceptorManager.trafficHistory.collectAsStateWithLifecycle()

    var subTab by remember { mutableIntStateOf(0) } // 0=Live Queue, 1=Auto Rules, 2=HTTP History
    var showAddRuleForm by remember { mutableStateOf(false) }
    var prefillRuleUrl by remember { mutableStateOf("") }

    fun copyText(text: String, toast: String = "Copied!") {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Termux Intercept", text))
        Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("intercept_proxy_tab")
    ) {
        // Master Proxy Control Card
        Card(
            colors = CardDefaults.cardColors(containerColor = Slate900),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    color = if (isInterceptEnabled) Amber400.copy(alpha = 0.6f) else Slate800,
                    shape = RoundedCornerShape(10.dp)
                )
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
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
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(if (isInterceptEnabled) Amber400 else Slate700)
                        )
                        Column {
                            Text(
                                text = if (isInterceptEnabled) "INTERCEPT IS ON" else "INTERCEPT IS OFF",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = if (isInterceptEnabled) Amber400 else Color(0xFF94A3B8)
                            )
                            Text(
                                text = "Burp-style Live Response Pause, Edit & Send",
                                fontSize = 9.sp,
                                color = Color(0xFF64748B)
                            )
                        }
                    }

                    Switch(
                        checked = isInterceptEnabled,
                        onCheckedChange = { ResponseInterceptorManager.setInterceptEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = Amber400
                        ),
                        modifier = Modifier.testTag("intercept_master_switch")
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Scope filter + quick toggles row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = scopeFilter,
                        onValueChange = { ResponseInterceptorManager.setScopeFilter(it) },
                        placeholder = { Text("Scope filter (e.g. api, example.com)", fontSize = 10.sp) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.FilterAlt,
                                contentDescription = "Scope filter",
                                tint = Cyan400,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color.White
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Cyan400,
                            unfocusedBorderColor = Slate700
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .testTag("intercept_scope_input")
                    )

                    FilterChip(
                        selected = isTrafficCaptureEnabled,
                        onClick = { ResponseInterceptorManager.setTrafficCaptureEnabled(!isTrafficCaptureEnabled) },
                        label = { Text("Log", fontSize = 10.sp, fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Emerald500.copy(alpha = 0.25f),
                            selectedLabelColor = Emerald400
                        ),
                        modifier = Modifier
                            .height(32.dp)
                            .testTag("intercept_capture_chip")
                    )

                    FilterChip(
                        selected = textOnly,
                        onClick = { ResponseInterceptorManager.setInterceptTextOnly(!textOnly) },
                        label = { Text("Text", fontSize = 10.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Cyan400.copy(alpha = 0.2f),
                            selectedLabelColor = Cyan400
                        ),
                        modifier = Modifier.height(32.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Sub-navigation pills: Live Queue | Auto Rules | HTTP History
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SubTabChip(
                label = "Queue (${pendingList.size})",
                selected = subTab == 0,
                accentColor = if (pendingList.isNotEmpty()) Amber400 else Emerald400,
                onClick = { subTab = 0 },
                modifier = Modifier.weight(1f).testTag("intercept_subtab_queue")
            )
            SubTabChip(
                label = "Rules (${rules.size})",
                selected = subTab == 1,
                accentColor = Cyan400,
                onClick = { subTab = 1 },
                modifier = Modifier.weight(1f).testTag("intercept_subtab_rules")
            )
            SubTabChip(
                label = "History (${history.size})",
                selected = subTab == 2,
                accentColor = Emerald400,
                onClick = { subTab = 2 },
                modifier = Modifier.weight(1f).testTag("intercept_subtab_history")
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        when (subTab) {
            0 -> LiveQueueSection(
                pendingList = pendingList,
                onCopy = { txt, msg -> copyText(txt, msg) }
            )
            1 -> RewriteRulesSection(
                rules = rules,
                showAddForm = showAddRuleForm,
                initialUrl = prefillRuleUrl,
                onToggleAddForm = { showAddRuleForm = it },
                onClearPrefill = { prefillRuleUrl = "" }
            )
            2 -> TrafficHistorySection(
                history = history,
                onCopy = { txt, msg -> copyText(txt, msg) },
                onCreateRuleFromUrl = { url ->
                    prefillRuleUrl = url.substringBefore("?")
                    showAddRuleForm = true
                    subTab = 1
                }
            )
        }
    }
}

@Composable
private fun SubTabChip(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accentColor.copy(alpha = 0.2f) else Slate900)
            .border(
                width = 1.dp,
                color = if (selected) accentColor else Slate800,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) accentColor else Color(0xFF94A3B8)
        )
    }
}

@Composable
private fun LiveQueueSection(
    pendingList: List<PendingIntercept>,
    onCopy: (String, String) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (pendingList.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Slate900),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PauseCircle,
                            contentDescription = "No paused responses",
                            tint = Emerald400,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "No Paused Responses in Queue",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Text(
                        text = "Turn ON 'INTERCEPT' above (or run `tbrowser intercept on` in Termux), then open or reload any page. Live responses will pause here and in Termux so you can edit & forward them!",
                        fontSize = 11.sp,
                        color = Color(0xFF94A3B8)
                    )

                    val termuxQuickCmd = """
tbrowser intercept on
tbrowser intercept list
tbrowser intercept edit
tbrowser intercept replace "false" "true"
tbrowser intercept forward
                    """.trimIndent()

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(TerminalBlack)
                            .border(1.dp, Slate800, RoundedCornerShape(8.dp))
                            .padding(8.dp)
                    ) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "⚡ Termux Live Intercept Commands:",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Amber400
                                )
                                IconButton(
                                    onClick = { onCopy(termuxQuickCmd, "Intercept CLI commands copied!") },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy commands",
                                        tint = Emerald400,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            SelectionContainer {
                                Text(
                                    text = termuxQuickCmd,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = TerminalTextGreen
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "⏸ ${pendingList.size} Response(s) Paused — Edit & Forward:",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Amber400
                )
                OutlinedButton(
                    onClick = { ResponseInterceptorManager.forwardAllPending() },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FastForward,
                        contentDescription = "Forward all",
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Forward All", fontSize = 10.sp)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(pendingList, key = { it.id }) { item ->
                    PendingInterceptCard(item = item)
                }
            }
        }
    }
}

@Composable
private fun PendingInterceptCard(item: PendingIntercept) {
    var editedStatus by remember(item.id) { mutableStateOf(item.statusCode.toString()) }
    var editedBody by remember(item.id) { mutableStateOf(item.responseBody) }

    Card(
        colors = CardDefaults.cardColors(containerColor = Slate900),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Amber400.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BadgePill(text = item.id, color = Amber400)
                    BadgePill(text = item.method, color = Cyan400)
                    BadgePill(text = item.source.uppercase(), color = Emerald400)
                }
                Text(
                    text = item.mimeType,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFF94A3B8)
                )
            }

            Text(
                text = item.url,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            // Editable HTTP Status Code
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Status:",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFCBD5E1)
                )
                OutlinedTextField(
                    value = editedStatus,
                    onValueChange = { editedStatus = it.filter { ch -> ch.isDigit() }.take(3) },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = Emerald400
                    ),
                    modifier = Modifier
                        .width(86.dp)
                        .height(44.dp)
                )
                Text(
                    text = "Body: ${editedBody.length} chars",
                    fontSize = 10.sp,
                    color = Color(0xFF94A3B8),
                    fontFamily = FontFamily.Monospace
                )
            }

            // Editable Response Body
            OutlinedTextField(
                value = editedBody,
                onValueChange = { editedBody = it },
                label = { Text("Live Response Body (Editable)", fontSize = 10.sp) },
                textStyle = TextStyle(
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = TerminalTextGreen
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = TerminalBlack,
                    unfocusedContainerColor = TerminalBlack,
                    focusedBorderColor = Emerald400,
                    unfocusedBorderColor = Slate700
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 100.dp, max = 180.dp)
            )

            // Action Buttons: Modify & Send | Forward | Drop
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = {
                        val code = editedStatus.toIntOrNull() ?: item.statusCode
                        ResponseInterceptorManager.resolvePending(
                            id = item.id,
                            action = InterceptAction.MODIFY,
                            modifiedStatusCode = code,
                            modifiedBody = editedBody
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald500),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.weight(1.3f).height(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Modify and send",
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Modify & Send", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        ResponseInterceptorManager.resolvePending(
                            id = item.id,
                            action = InterceptAction.FORWARD
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    modifier = Modifier.weight(0.9f).height(36.dp)
                ) {
                    Text("Forward", fontSize = 11.sp, color = Cyan400)
                }

                OutlinedButton(
                    onClick = {
                        ResponseInterceptorManager.resolvePending(
                            id = item.id,
                            action = InterceptAction.DROP
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    modifier = Modifier.weight(0.8f).height(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Block,
                        contentDescription = "Drop",
                        tint = Red400,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text("Drop", fontSize = 11.sp, color = Red400)
                }
            }
        }
    }
}

@Composable
private fun RewriteRulesSection(
    rules: List<InterceptRule>,
    showAddForm: Boolean,
    initialUrl: String,
    onToggleAddForm: (Boolean) -> Unit,
    onClearPrefill: () -> Unit
) {
    var ruleName by remember(initialUrl) { mutableStateOf(if (initialUrl.isNotBlank()) "Rule for ${initialUrl.take(20)}" else "") }
    var urlPattern by remember(initialUrl) { mutableStateOf(initialUrl) }
    var matchText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var overrideBody by remember { mutableStateOf("") }
    var overrideStatus by remember { mutableStateOf("") }
    var overrideHeader by remember { mutableStateOf("") } // "Name: Value"

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Auto Match & Replace / Response Override Rules:",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = { onToggleAddForm(!showAddForm) },
                colors = ButtonDefaults.buttonColors(containerColor = Emerald500),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.height(30.dp).testTag("add_rewrite_rule_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Add rule",
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(if (showAddForm) "Close" else "New Rule", fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }

        AnimatedVisibility(visible = showAddForm) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Slate900),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .border(1.dp, Cyan400.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "⚡ Create Auto Response Rewrite Rule",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Cyan400
                    )

                    OutlinedTextField(
                        value = urlPattern,
                        onValueChange = { urlPattern = it },
                        label = { Text("URL Pattern (* or substring, e.g. *api/user*)", fontSize = 10.sp) },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Color.White),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = matchText,
                            onValueChange = { matchText = it },
                            label = { Text("Match text", fontSize = 10.sp) },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Color.White),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = replaceText,
                            onValueChange = { replaceText = it },
                            label = { Text("Replace with", fontSize = 10.sp) },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Color.White),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = overrideStatus,
                            onValueChange = { overrideStatus = it.filter { c -> c.isDigit() }.take(3) },
                            label = { Text("Status (opt)", fontSize = 10.sp) },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Emerald400),
                            modifier = Modifier.width(100.dp)
                        )
                        OutlinedTextField(
                            value = overrideHeader,
                            onValueChange = { overrideHeader = it },
                            label = { Text("Header (opt, e.g. X-Test: 1)", fontSize = 10.sp) },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Color.White),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    OutlinedTextField(
                        value = overrideBody,
                        onValueChange = { overrideBody = it },
                        label = { Text("Full Body Override (optional — overrides Match/Replace)", fontSize = 10.sp) },
                        textStyle = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = TerminalTextGreen),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp, max = 96.dp)
                    )

                    Button(
                        onClick = {
                            val pat = urlPattern.trim().ifBlank { "*" }
                            val headersMap = mutableMapOf<String, String>()
                            if (overrideHeader.contains(":")) {
                                val idx = overrideHeader.indexOf(':')
                                val k = overrideHeader.substring(0, idx).trim()
                                val v = overrideHeader.substring(idx + 1).trim()
                                if (k.isNotEmpty()) headersMap[k] = v
                            }
                            ResponseInterceptorManager.addRule(
                                InterceptRule(
                                    name = ruleName.trim().ifBlank { "Rule: $pat" },
                                    urlPattern = pat,
                                    matchText = matchText,
                                    replaceText = replaceText,
                                    overrideBody = overrideBody.ifBlank { null },
                                    overrideStatusCode = overrideStatus.toIntOrNull(),
                                    overrideHeaders = headersMap
                                )
                            )
                            ruleName = ""
                            urlPattern = ""
                            matchText = ""
                            replaceText = ""
                            overrideBody = ""
                            overrideStatus = ""
                            overrideHeader = ""
                            onClearPrefill()
                            onToggleAddForm(false)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Emerald500),
                        modifier = Modifier.fillMaxWidth().height(36.dp)
                    ) {
                        Text("Save Rewrite Rule", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (rules.isEmpty() && !showAddForm) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "No rewrite rules",
                        tint = Slate700,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "No auto rewrite rules yet.\nAdd a Match & Replace rule above or via Termux:\ntbrowser rewrite add \"*api*\" \"false\" \"true\"",
                        fontSize = 11.sp,
                        color = Color(0xFF94A3B8),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(rules, key = { it.id }) { rule ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Slate900),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    BadgePill(text = rule.id, color = Cyan400)
                                    Text(
                                        text = rule.urlPattern,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    BadgePill(text = "${rule.hitCount} hits", color = Emerald400)
                                    Switch(
                                        checked = rule.enabled,
                                        onCheckedChange = { ResponseInterceptorManager.toggleRule(rule.id, it) },
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                    IconButton(
                                        onClick = { ResponseInterceptorManager.deleteRule(rule.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Delete rule",
                                            tint = Red400,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            if (rule.matchText.isNotEmpty()) {
                                Text(
                                    text = "Replace: \"${rule.matchText}\" → \"${rule.replaceText}\"",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = TerminalTextGreen
                                )
                            }
                            if (rule.overrideBody != null) {
                                Text(
                                    text = "Full Body Override (${rule.overrideBody.length} chars)",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = Amber400
                                )
                            }
                            if (rule.overrideStatusCode != null) {
                                Text(
                                    text = "Force Status: HTTP ${rule.overrideStatusCode}",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = Cyan400
                                )
                            }
                            if (rule.overrideHeaders.isNotEmpty()) {
                                Text(
                                    text = "Headers: ${rule.overrideHeaders.entries.joinToString { "${it.key}: ${it.value}" }}",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color(0xFFCBD5E1)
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
private fun TrafficHistorySection(
    history: List<TrafficRecord>,
    onCopy: (String, String) -> Unit,
    onCreateRuleFromUrl: (String) -> Unit
) {
    var expandedId by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Captured HTTP History (Tap to inspect response):",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (history.isNotEmpty()) {
                IconButton(
                    onClick = { ResponseInterceptorManager.clearTrafficHistory() },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Clear history",
                        tint = Red400,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        if (history.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Http,
                        contentDescription = "No traffic history",
                        tint = Slate700,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "No HTTP responses captured yet.\nEnable 'Log' or 'INTERCEPT' above to monitor live traffic.",
                        fontSize = 11.sp,
                        color = Color(0xFF94A3B8),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(history, key = { it.id }) { tx ->
                    val isExpanded = expandedId == tx.id
                    val statusColor = when {
                        tx.wasDropped -> Red400
                        tx.statusCode in 200..299 -> Emerald400
                        tx.statusCode in 300..399 -> Cyan400
                        tx.statusCode in 400..499 -> Amber400
                        else -> Red400
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = Slate900),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedId = if (isExpanded) null else tx.id }
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    BadgePill(text = tx.method, color = Cyan400)
                                    BadgePill(text = tx.statusCode.toString(), color = statusColor)
                                    if (tx.wasModified) {
                                        BadgePill(text = "MODIFIED", color = Amber400)
                                    }
                                    if (tx.wasDropped) {
                                        BadgePill(text = "DROPPED", color = Red400)
                                    }
                                }
                                Text(
                                    text = "${tx.durationMs}ms • ${tx.contentLength}B • ${
                                        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(tx.timestamp))
                                    }",
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color(0xFF64748B)
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            Text(
                                text = tx.url,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color.White,
                                maxLines = if (isExpanded) 4 else 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            AnimatedVisibility(visible = isExpanded) {
                                Column(
                                    modifier = Modifier.padding(top = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(
                                            onClick = { onCreateRuleFromUrl(tx.url) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier.height(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = "Create rule",
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Create Rewrite Rule", fontSize = 10.sp)
                                        }
                                        OutlinedButton(
                                            onClick = { onCopy(tx.responseBodyPreview, "Response body copied!") },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier.height(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ContentCopy,
                                                contentDescription = "Copy body",
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Copy Body", fontSize = 10.sp)
                                        }
                                    }

                                    SelectionContainer {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(TerminalBlack)
                                                .padding(8.dp)
                                        ) {
                                            Text(
                                                text = tx.responseBodyPreview.take(1500).ifBlank { "(empty body)" },
                                                fontSize = 10.sp,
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
            }
        }
    }
}

@Composable
private fun BadgePill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.2f))
            .padding(horizontal = 5.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = color
        )
    }
}
