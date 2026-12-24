package com.veylco.chatmate.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veylco.chatmate.desktop.data.ChatMessage
import com.veylco.chatmate.desktop.data.MessageStatus
import com.veylco.chatmate.desktop.data.MessageType
import com.veylco.chatmate.desktop.data.PartnerPresence
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.imageio.ImageIO

@Composable
fun DesktopLoginScreen(
    isLoading: Boolean,
    error: String?,
    isFirebaseConfigured: Boolean,
    onLogin: (String, String) -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DesktopColors.Background)
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "ChatMate",
                style = MaterialTheme.typography.headlineLarge,
                color = DesktopColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Windows Desktop · End-to-end encrypted",
                style = MaterialTheme.typography.labelSmall,
                color = DesktopColors.TextHint
            )
            Spacer(modifier = Modifier.height(30.dp))

            if (!isFirebaseConfigured) {
                Text(
                    text = "Firebase config missing — ensure app/google-services.json or local.properties is present.",
                    style = MaterialTheme.typography.labelSmall,
                    color = DesktopColors.TextHint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(DesktopColors.Surface, RoundedCornerShape(10.dp))
                        .border(1.dp, DesktopColors.Border, RoundedCornerShape(10.dp))
                        .padding(12.dp)
                )
                Spacer(modifier = Modifier.height(14.dp))
            }

            DesktopInputField(
                value = email,
                onValueChange = { email = it },
                placeholder = "Email",
                onEnter = { onLogin(email, password) }
            )
            Spacer(modifier = Modifier.height(12.dp))
            DesktopInputField(
                value = password,
                onValueChange = { password = it },
                placeholder = "Password",
                isPassword = true,
                onEnter = { onLogin(email, password) }
            )

            if (!error.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.labelSmall,
                    color = DesktopColors.Danger,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = { onLogin(email, password) },
                enabled = !isLoading,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = DesktopColors.Accent,
                    contentColor = DesktopColors.TextPrimary
                ),
                modifier = Modifier.fillMaxWidth().height(46.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = DesktopColors.TextPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Text("Log in", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun DesktopInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isPassword: Boolean = false,
    onEnter: () -> Unit = {}
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(DesktopColors.Surface, RoundedCornerShape(10.dp))
            .border(1.dp, DesktopColors.Border, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = DesktopColors.TextHint)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = DesktopColors.TextPrimary),
            cursorBrush = SolidColor(DesktopColors.Accent),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.key == Key.Enter) {
                    onEnter()
                    true
                } else false
            }
        )
    }
}

@Composable
fun DesktopLockScreen(
    isVerifying: Boolean,
    error: String?,
    onUnlockClick: () -> Unit,
    onSignOutClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DesktopColors.Background)
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier.size(72.dp).clip(CircleShape).background(DesktopColors.Accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.FavoriteBorder,
                    contentDescription = null,
                    tint = DesktopColors.TextPrimary,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            Text("ChatMate is locked", style = MaterialTheme.typography.titleLarge, color = DesktopColors.TextPrimary)
            Spacer(modifier = Modifier.height(40.dp))

            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(CircleShape)
                    .background(DesktopColors.Surface)
                    .border(1.5.dp, DesktopColors.Border, CircleShape)
                    .clickable(enabled = !isVerifying, onClick = onUnlockClick),
                contentAlignment = Alignment.Center
            ) {
                if (isVerifying) {
                    CircularProgressIndicator(color = DesktopColors.Accent, modifier = Modifier.size(38.dp))
                } else {
                    Icon(
                        imageVector = Icons.Filled.Fingerprint,
                        contentDescription = "Unlock with Windows Hello",
                        tint = DesktopColors.Accent,
                        modifier = Modifier.size(54.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text(
                "Click to unlock with Windows Hello / PIN",
                style = MaterialTheme.typography.bodyMedium,
                color = DesktopColors.TextHint
            )
            if (!error.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(error, style = MaterialTheme.typography.labelSmall, color = DesktopColors.Danger)
            }
            Spacer(modifier = Modifier.height(24.dp))
            TextButton(onClick = onSignOutClick) {
                Text("Sign out", color = DesktopColors.TextHint)
            }
        }
    }
}

@Composable
fun DesktopChatScreen(
    partnerName: String,
    messages: List<ChatMessage>,
    totalCount: Int,
    hasMoreOlder: Boolean,
    draft: String,
    partnerPresence: PartnerPresence,
    isOnline: Boolean,
    isRecording: Boolean,
    recordingSeconds: Int,
    bannerError: String?,
    importStatus: String?,
    isImporting: Boolean,
    importDone: Int,
    importTotal: Int,
    safetyCodeDialogVisible: Boolean,
    safetyCode: String?,
    viewerImageBytes: ByteArray?,
    onDraftChanged: (String) -> Unit,
    onSendText: () -> Unit,
    onLoadOlder: () -> Unit,
    onAttachClick: () -> Unit,
    onStartRecording: () -> Unit,
    onStopAndSendRecording: () -> Unit,
    onCancelRecording: () -> Unit,
    onInstagramClick: () -> Unit,
    onSafetyCodeClick: () -> Unit,
    onDismissSafetyCode: () -> Unit,
    onImportInstagramClick: () -> Unit,
    onDismissImportStatus: () -> Unit,
    onLockNowClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onMediaClick: (ChatMessage) -> Unit,
    onDismissImageViewer: () -> Unit,
    onRetryMessage: (String) -> Unit,
    onDeleteForBoth: (String) -> Unit,
    onDismissError: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<ChatMessage?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DesktopColors.Background)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(42.dp).clip(CircleShape).background(DesktopColors.Accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.FavoriteBorder,
                    contentDescription = null,
                    tint = DesktopColors.TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(partnerName, style = MaterialTheme.typography.titleMedium, color = DesktopColors.TextPrimary)
                val statusText = when {
                    partnerPresence.typing -> "Typing…"
                    partnerPresence.online -> "Active now"
                    partnerPresence.lastSeen > 0L -> "Last seen ${formatTime(partnerPresence.lastSeen)}"
                    else -> "Offline · $totalCount encrypted messages"
                }
                Text(
                    statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (partnerPresence.online || partnerPresence.typing) DesktopColors.Online else DesktopColors.TextHint
                )
            }

            // Instagram button (opens default browser, no WebView)
            Row(
                modifier = Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(19.dp))
                    .background(DesktopColors.Surface)
                    .border(1.dp, DesktopColors.Border, RoundedCornerShape(19.dp))
                    .clickable(onClick = onInstagramClick)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.OpenInBrowser, contentDescription = null, tint = DesktopColors.TextPrimary, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Instagram", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = DesktopColors.TextPrimary)
            }

            Spacer(modifier = Modifier.width(4.dp))
            IconButton(onClick = onLockNowClick, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.Lock, contentDescription = "Lock now", tint = DesktopColors.TextHint, modifier = Modifier.size(20.dp))
            }

            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Menu", tint = DesktopColors.TextPrimary)
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier.background(DesktopColors.Surface)
                ) {
                    DropdownMenuItem(
                        text = { Text("Safety code", color = DesktopColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.Filled.Security, null, tint = DesktopColors.Accent) },
                        onClick = { menuExpanded = false; onSafetyCodeClick() }
                    )
                    DropdownMenuItem(
                        text = { Text("Import Instagram backup", color = DesktopColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.Filled.Download, null, tint = DesktopColors.Accent) },
                        onClick = { menuExpanded = false; onImportInstagramClick() }
                    )
                    DropdownMenuItem(
                        text = { Text("Sign out", color = DesktopColors.Danger) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Logout, null, tint = DesktopColors.Danger) },
                        onClick = { menuExpanded = false; onSignOutClick() }
                    )
                }
            }
        }

        HorizontalDivider(color = DesktopColors.ReceivedBubble, thickness = 1.dp)

        if (!isOnline) {
            Row(
                modifier = Modifier.fillMaxWidth().background(DesktopColors.Surface).padding(6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.WifiOff, null, tint = DesktopColors.TextHint, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Offline — messages stay pending until connected", style = MaterialTheme.typography.labelSmall)
            }
        }

        if (!isImporting && !importStatus.isNullOrBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth().background(DesktopColors.Online.copy(alpha = 0.14f)).padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(importStatus, style = MaterialTheme.typography.labelSmall, color = DesktopColors.Online, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismissImportStatus, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Filled.Close, null, tint = DesktopColors.Online, modifier = Modifier.size(15.dp))
                }
            }
        }

        if (!bannerError.isNullOrBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth().background(DesktopColors.Danger.copy(alpha = 0.15f)).padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(bannerError, style = MaterialTheme.typography.labelSmall, color = DesktopColors.Danger, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismissError, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Filled.Close, null, tint = DesktopColors.Danger, modifier = Modifier.size(15.dp))
                }
            }
        }

        // Messages list (reverseLayout = true: newest at bottom; 30 per page)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty()) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Filled.Security, null, tint = DesktopColors.Accent, modifier = Modifier.size(40.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("No messages yet", style = MaterialTheme.typography.titleMedium, color = DesktopColors.TextPrimary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Send a message or click ⋮ → Import Instagram backup.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DesktopColors.TextHint
                    )
                }
            } else {
                LazyColumn(
                    reverseLayout = true,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(messages, key = { _, m -> m.id }) { idx, msg ->
                        val older = messages.getOrNull(idx + 1)
                        val showDate = older == null || !isSameDay(msg.timestamp, older.timestamp)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (showDate) {
                                Text(
                                    formatDateSeparator(msg.timestamp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DesktopColors.TextHint,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                                )
                            }
                            DesktopMessageBubble(
                                message = msg,
                                onMediaClick = { onMediaClick(msg) },
                                onRetryClick = { onRetryMessage(msg.id) },
                                onDeleteClick = { deleteCandidate = msg }
                            )
                        }
                    }

                    if (hasMoreOlder) {
                        item(key = "load_older") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                TextButton(onClick = onLoadOlder) {
                                    Text("Load 30 older messages", color = DesktopColors.Accent)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Input pill
        if (isRecording) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(DesktopColors.Surface)
                    .border(1.dp, DesktopColors.Danger.copy(alpha = 0.7f), RoundedCornerShape(28.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onCancelRecording) {
                    Icon(Icons.Filled.Close, "Cancel", tint = DesktopColors.Danger)
                }
                Text("Recording ${formatDuration(recordingSeconds * 1000L)}", color = DesktopColors.TextPrimary, modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(DesktopColors.Accent).clickable(onClick = onStopAndSendRecording),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = DesktopColors.TextPrimary, modifier = Modifier.size(18.dp))
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(DesktopColors.Surface)
                    .border(1.dp, DesktopColors.Border, RoundedCornerShape(28.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onAttachClick, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.Add, "Attach", tint = DesktopColors.TextPrimary)
                }
                Box(modifier = Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                    if (draft.isEmpty()) {
                        Text("Message...", style = MaterialTheme.typography.bodyLarge, color = DesktopColors.TextHint)
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = onDraftChanged,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = DesktopColors.TextPrimary),
                        cursorBrush = SolidColor(DesktopColors.Accent),
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth().onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.Enter && !ev.isShiftPressed) {
                                onSendText()
                                true
                            } else false
                        }
                    )
                }
                if (draft.isNotBlank()) {
                    Box(
                        modifier = Modifier.size(40.dp).clip(CircleShape).background(DesktopColors.Accent).clickable(onClick = onSendText),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = DesktopColors.TextPrimary, modifier = Modifier.size(18.dp))
                    }
                } else {
                    IconButton(onClick = onStartRecording, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Filled.Mic, "Voice", tint = DesktopColors.TextPrimary)
                    }
                }
            }
        }
    }

    deleteCandidate?.let { candidate ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            containerColor = DesktopColors.Surface,
            title = { Text("Delete message?", color = DesktopColors.TextPrimary) },
            text = { Text("Removes this message and any attached file for both users.", color = DesktopColors.TextHint) },
            confirmButton = {
                TextButton(onClick = { onDeleteForBoth(candidate.id); deleteCandidate = null }) {
                    Text("Delete for both", color = DesktopColors.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text("Cancel", color = DesktopColors.TextHint) }
            }
        )
    }

    if (safetyCodeDialogVisible) {
        AlertDialog(
            onDismissRequest = onDismissSafetyCode,
            containerColor = DesktopColors.Surface,
            title = { Text("Safety code", color = DesktopColors.TextPrimary) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Compare this code with your partner to verify encryption.", color = DesktopColors.TextHint, textAlign = TextAlign.Center)
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        safetyCode ?: "Waiting for partner's public key…",
                        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace, letterSpacing = 1.sp, lineHeight = 26.sp),
                        color = DesktopColors.TextPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().background(DesktopColors.Background, RoundedCornerShape(10.dp)).border(1.dp, DesktopColors.Border, RoundedCornerShape(10.dp)).padding(14.dp)
                    )
                }
            },
            confirmButton = { TextButton(onClick = onDismissSafetyCode) { Text("Done", color = DesktopColors.Accent) } }
        )
    }

    if (isImporting) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = DesktopColors.Surface,
            title = { Text("Importing Instagram backup", color = DesktopColors.TextPrimary) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(importStatus ?: "Encrypting into SQLCipher v4…", color = DesktopColors.TextHint)
                    Spacer(modifier = Modifier.height(12.dp))
                    if (importTotal > 0) {
                        LinearProgressIndicator(
                            progress = { (importDone.toFloat() / importTotal.toFloat()).coerceIn(0f, 1f) },
                            color = DesktopColors.Accent,
                            trackColor = DesktopColors.Border,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(color = DesktopColors.Accent, trackColor = DesktopColors.Border, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {}
        )
    }

    if (viewerImageBytes != null) {
        val img = remember(viewerImageBytes) {
            runCatching { ImageIO.read(ByteArrayInputStream(viewerImageBytes))?.toComposeImageBitmap() }.getOrNull()
        }
        Dialog(onDismissRequest = onDismissImageViewer) {
            Box(
                modifier = Modifier
                    .size(width = 760.dp, height = 560.dp)
                    .background(DesktopColors.Background, RoundedCornerShape(14.dp))
                    .border(1.dp, DesktopColors.Border, RoundedCornerShape(14.dp))
            ) {
                if (img != null) {
                    Image(img, contentDescription = "Photo", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(12.dp))
                }
                IconButton(
                    onClick = onDismissImageViewer,
                    modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).background(DesktopColors.Surface.copy(alpha = 0.85f), CircleShape)
                ) {
                    Icon(Icons.Filled.Close, "Close", tint = DesktopColors.TextPrimary)
                }
            }
        }
    }
}

@Composable
private fun DesktopMessageBubble(
    message: ChatMessage,
    onMediaClick: () -> Unit,
    onRetryClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val bubbleColor = if (message.isMine) DesktopColors.Accent else DesktopColors.ReceivedBubble
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isMine) Arrangement.End else Arrangement.Start
    ) {
        Column(horizontalAlignment = if (message.isMine) Alignment.End else Alignment.Start) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (message.isMine && !message.isDeleted) {
                    IconButton(onClick = onDeleteClick, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Delete, "Delete", tint = DesktopColors.TextHint.copy(alpha = 0.45f), modifier = Modifier.size(14.dp))
                    }
                }
                when {
                    message.isDeleted -> Box(
                        modifier = Modifier.widthIn(max = 360.dp).clip(RoundedCornerShape(22.dp)).background(DesktopColors.Surface).border(1.dp, DesktopColors.Border, RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 10.dp)
                    ) { Text("Message deleted", style = MaterialTheme.typography.bodyMedium) }

                    message.type == MessageType.TEXT -> Box(
                        modifier = Modifier.widthIn(max = 380.dp).clip(RoundedCornerShape(22.dp)).background(bubbleColor).padding(horizontal = 15.dp, vertical = 10.dp)
                    ) { Text(message.text, style = MaterialTheme.typography.bodyLarge, color = DesktopColors.TextPrimary) }

                    message.type == MessageType.PHOTO -> {
                        val thumb = remember(message.thumbnailBase64) {
                            message.thumbnailBase64?.let { b64 ->
                                runCatching {
                                    ImageIO.read(ByteArrayInputStream(Base64.getDecoder().decode(b64)))?.toComposeImageBitmap()
                                }.getOrNull()
                            }
                        }
                        Box(
                            modifier = Modifier.size(220.dp, 165.dp).clip(RoundedCornerShape(20.dp)).background(DesktopColors.ReceivedBubble).clickable(onClick = onMediaClick),
                            contentAlignment = Alignment.Center
                        ) {
                            if (thumb != null) Image(thumb, "Photo", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            else Text("Photo", color = DesktopColors.TextHint)
                        }
                    }

                    message.type == MessageType.VIDEO -> Row(
                        modifier = Modifier.widthIn(max = 260.dp).clip(RoundedCornerShape(22.dp)).background(bubbleColor).clickable(onClick = onMediaClick).padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.PlayArrow, null, tint = DesktopColors.TextPrimary, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(message.fileName ?: "Video", color = DesktopColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    message.type == MessageType.VOICE -> Row(
                        modifier = Modifier.widthIn(min = 190.dp, max = 260.dp).clip(RoundedCornerShape(22.dp)).background(bubbleColor).clickable(onClick = onMediaClick).padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.PlayArrow, "Play", tint = DesktopColors.TextPrimary, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            listOf(10, 20, 28, 16, 32, 22, 12).forEach { h ->
                                Box(Modifier.width(3.dp).height(h.dp).clip(RoundedCornerShape(2.dp)).background(DesktopColors.TextPrimary.copy(alpha = 0.85f)))
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (message.durationMs > 0) formatDuration(message.durationMs) else "Voice", style = MaterialTheme.typography.labelSmall, color = DesktopColors.TextPrimary)
                    }

                    message.type == MessageType.FILE -> Row(
                        modifier = Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(22.dp)).background(bubbleColor).clickable(onClick = onMediaClick).padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.AutoMirrored.Filled.InsertDriveFile, null, tint = DesktopColors.TextPrimary, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(message.fileName ?: "Attachment", color = DesktopColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            Row(
                modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(formatTime(message.timestamp), style = MaterialTheme.typography.labelSmall)
                if (message.isMine && !message.isDeleted) {
                    when (message.status) {
                        MessageStatus.PENDING, MessageStatus.UPLOADING -> Icon(Icons.Filled.Schedule, null, tint = DesktopColors.TextHint, modifier = Modifier.size(12.dp))
                        MessageStatus.SENT -> Icon(Icons.Filled.Check, null, tint = DesktopColors.TextHint, modifier = Modifier.size(12.dp))
                        MessageStatus.DELIVERED -> Icon(Icons.Filled.DoneAll, null, tint = DesktopColors.TextHint, modifier = Modifier.size(12.dp))
                        MessageStatus.SEEN -> Icon(Icons.Filled.DoneAll, null, tint = DesktopColors.Accent, modifier = Modifier.size(12.dp))
                        MessageStatus.FAILED -> Row(modifier = Modifier.clickable(onClick = onRetryClick), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.ErrorOutline, null, tint = DesktopColors.Danger, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Retry", style = MaterialTheme.typography.labelSmall, color = DesktopColors.Danger)
                        }
                        MessageStatus.DELETED -> Unit
                    }
                }
            }
        }
    }
}

private fun formatTime(millis: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

private fun formatDateSeparator(millis: Long): String {
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = millis }
    return when {
        now.get(Calendar.YEAR) == target.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR) ->
            "Today ${formatTime(millis)}"
        now.get(Calendar.YEAR) == target.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR) == 1 ->
            "Yesterday ${formatTime(millis)}"
        else -> SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(millis))
    }
}

private fun isSameDay(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) && ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
}

private fun formatDuration(durationMs: Long): String {
    val s = (durationMs / 1000L).coerceAtLeast(0L)
    return "${s / 60L}:${(s % 60L).toString().padStart(2, '0')}"
}
