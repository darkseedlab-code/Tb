package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BrowserTab
import com.example.model.ServerStatus
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Emerald500
import com.example.ui.theme.Slate800
import com.example.ui.theme.Slate900

@Composable
fun BrowserTopBar(
    activeTab: BrowserTab,
    tabsCount: Int,
    serverStatus: ServerStatus,
    isAdBlockEnabled: Boolean = true,
    blockedAdsCount: Long = 0L,
    isHUDVisible: Boolean = true,
    onNavigate: (String) -> Unit,
    onReload: () -> Unit,
    onStop: () -> Unit,
    onOpenTabs: () -> Unit,
    onOpenTermuxCenter: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onViewSource: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onClearCookies: () -> Unit,
    onToggleAdBlock: () -> Unit = {},
    onBypassCaptcha: () -> Unit = {},
    onToggleHUD: () -> Unit = {},
    isFastMode: Boolean = false,
    onToggleFastMode: () -> Unit = {}
) {
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var isEditing by remember { mutableStateOf(false) }
    var textValue by remember { mutableStateOf(activeTab.url) }
    var showMenu by remember { mutableStateOf(false) }

    LaunchedEffect(activeTab.url) {
        if (!isEditing) {
            textValue = activeTab.url
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Termux Live Status Badge Pill
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (serverStatus.isRunning) Emerald500.copy(alpha = 0.15f)
                            else Color.Red.copy(alpha = 0.15f)
                        )
                        .clickable { onOpenTermuxCenter() }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("termux_status_badge"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (serverStatus.isRunning) Emerald400 else Color.Red)
                        )
                        Icon(
                            imageVector = Icons.Default.Terminal,
                            contentDescription = "Termux Port",
                            tint = if (serverStatus.isRunning) Emerald400 else Color.Red,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = ":${serverStatus.port}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = if (serverStatus.isRunning) Emerald400 else Color.Red
                        )
                    }
                }

                // Address & Search Bar
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(21.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // SSL Lock or Globe Icon
                        val isHttps = activeTab.url.startsWith("https://")
                        Icon(
                            imageVector = if (isHttps) Icons.Default.Lock else Icons.Default.Public,
                            contentDescription = if (isHttps) "Secure connection" else "Web connection",
                            tint = if (isHttps) Emerald400 else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )

                        // Editable URL input
                        BasicTextField(
                            value = textValue,
                            onValueChange = { textValue = it },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(focusRequester)
                                .onFocusChanged { state ->
                                    isEditing = state.isFocused
                                }
                                .testTag("url_text_field"),
                            textStyle = TextStyle(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 13.sp,
                                fontFamily = if (isEditing) FontFamily.Monospace else FontFamily.Default
                            ),
                            singleLine = true,
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go
                            ),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    focusManager.clearFocus()
                                    onNavigate(textValue)
                                }
                            )
                        )

                        // Clear text or Refresh/Stop button
                        if (isEditing && textValue.isNotEmpty()) {
                            IconButton(
                                onClick = { textValue = "" },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear URL",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    if (activeTab.isLoading) onStop() else onReload()
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = if (activeTab.isLoading) Icons.Default.Close else Icons.Default.Refresh,
                                    contentDescription = if (activeTab.isLoading) "Stop loading" else "Refresh page",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                // Tabs Counter Button
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onOpenTabs() }
                        .testTag("tabs_count_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$tabsCount",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                // Overflow Menu
                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Menu options",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (activeTab.isDesktopMode) "✓ Desktop Site (Active)" else "Desktop Site"
                                )
                            },
                            onClick = {
                                showMenu = false
                                onToggleDesktopMode()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("View Page Source (HTML)") },
                            onClick = {
                                showMenu = false
                                onViewSource()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Bookmarks & History") },
                            onClick = {
                                showMenu = false
                                onOpenBookmarks()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Termux Command Center") },
                            onClick = {
                                showMenu = false
                                onOpenTermuxCenter()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isAdBlockEnabled) "🛡️ Ad Blocker (ON: $blockedAdsCount blocked)" else "🛡️ Ad Blocker (OFF)"
                                )
                            },
                            onClick = {
                                showMenu = false
                                onToggleAdBlock()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("⚡ Auto-Bypass / Solve Captcha") },
                            onClick = {
                                showMenu = false
                                onBypassCaptcha()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isHUDVisible) "🖥️ On-Screen Debug HUD (ON)" else "🖥️ On-Screen Debug HUD (OFF)"
                                )
                            },
                            onClick = {
                                showMenu = false
                                onToggleHUD()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isFastMode) "⚡ Fast Mode: No Images (ON)" else "⚡ Fast Mode: No Images (OFF)"
                                )
                            },
                            onClick = {
                                showMenu = false
                                onToggleFastMode()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Clear Cookies") },
                            onClick = {
                                showMenu = false
                                onClearCookies()
                            }
                        )
                    }
                }
            }

            // Animated Loading Progress Bar
            AnimatedVisibility(visible = activeTab.isLoading) {
                LinearProgressIndicator(
                    progress = { activeTab.progress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                    color = Emerald400,
                    trackColor = Color.Transparent,
                )
            }
        }
    }
}
