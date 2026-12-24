package com.veylco.chatmate.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.util.Base64
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import com.veylco.chatmate.R
import com.veylco.chatmate.data.PartnerPresence
import com.veylco.chatmate.data.model.ChatMessage
import com.veylco.chatmate.data.model.MessageStatus
import com.veylco.chatmate.data.model.MessageType
import com.veylco.chatmate.ui.ChatUiState
import com.veylco.chatmate.ui.theme.ChatMateColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun ChatScreen(
    partnerName: String,
    messages: LazyPagingItems<ChatMessage>,
    uiState: ChatUiState,
    partnerPresence: PartnerPresence,
    isOnline: Boolean,
    onDraftChanged: (String) -> Unit,
    onSendText: () -> Unit,
    onCameraClick: () -> Unit,
    onGalleryClick: () -> Unit,
    onAttachClick: () -> Unit,
    onStartRecording: () -> Unit,
    onStopAndSendRecording: () -> Unit,
    onCancelRecording: () -> Unit,
    onDismissSafetyCode: () -> Unit,
    onOpenSettingsClick: () -> Unit,
    onMessageMediaClick: (ChatMessage) -> Unit,
    onDismissMediaViewer: () -> Unit,
    onDecryptVoiceFile: (ChatMessage) -> File?,
    onRetryMessage: (String) -> Unit,
    onDeleteForBoth: (String) -> Unit,
    onDismissBannerError: () -> Unit,
    onImportInstagramClick: () -> Unit,
    onDismissImportStatus: () -> Unit,
    onChatVisible: () -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var deleteCandidate by remember { mutableStateOf<ChatMessage?>(null) }
    var activeVoiceId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        onChatVisible()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ChatMateColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Header matching mockup + Instagram Chrome Custom Tab button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val partnerAvatarBitmap = remember(partnerPresence.photoBase64) {
                partnerPresence.photoBase64?.let { b64 ->
                    runCatching {
                        val bytes = Base64.decode(b64, Base64.NO_WRAP)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }.getOrNull()
                }
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(ChatMateColors.Accent),
                contentAlignment = Alignment.Center
            ) {
                if (partnerAvatarBitmap != null) {
                    Image(
                        bitmap = partnerAvatarBitmap,
                        contentDescription = partnerName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        tint = ChatMateColors.TextPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = partnerName,
                    style = MaterialTheme.typography.titleMedium,
                    color = ChatMateColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val statusText = when {
                    partnerPresence.typing -> stringResource(R.string.typing_status)
                    partnerPresence.online -> stringResource(R.string.active_now)
                    partnerPresence.lastSeen > 0L -> "Last seen ${formatTime(partnerPresence.lastSeen)}"
                    else -> stringResource(R.string.offline_status)
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (partnerPresence.online || partnerPresence.typing) {
                        ChatMateColors.Online
                    } else {
                        ChatMateColors.TextHint
                    },
                    maxLines = 1
                )
            }

            // Single clean Settings button (contains Safety Code, Import Instagram chat, Profile, Security, Backup & Sign out)
            IconButton(
                onClick = onOpenSettingsClick,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = "Settings",
                    tint = ChatMateColors.TextPrimary,
                    modifier = Modifier.size(23.dp)
                )
            }
        }

        HorizontalDivider(color = ChatMateColors.ReceivedBubble, thickness = 1.dp)

        // One-tap banner when an Instagram import bundle is waiting in app external files
        if (uiState.hasPendingImport && !uiState.isImporting) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ChatMateColors.Accent.copy(alpha = 0.22f))
                    .clickable(onClick = onImportInstagramClick)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Download,
                    contentDescription = null,
                    tint = ChatMateColors.TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Instagram backup ready — tap to import & encrypt",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = ChatMateColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Completed import banner
        if (!uiState.isImporting && !uiState.importStatus.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ChatMateColors.Online.copy(alpha = 0.16f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = uiState.importStatus,
                    style = MaterialTheme.typography.labelSmall,
                    color = ChatMateColors.Online,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismissImportStatus,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss",
                        tint = ChatMateColors.Online,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Offline indicator
        if (!isOnline) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ChatMateColors.Surface)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.WifiOff,
                    contentDescription = null,
                    tint = ChatMateColors.TextHint,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Offline — messages stay pending until connected",
                    style = MaterialTheme.typography.labelSmall,
                    color = ChatMateColors.TextHint
                )
            }
        }

        // Dismissible error banner
        if (!uiState.bannerError.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ChatMateColors.Danger.copy(alpha = 0.16f))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = uiState.bannerError,
                    style = MaterialTheme.typography.labelSmall,
                    color = ChatMateColors.Danger,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismissBannerError,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss",
                        tint = ChatMateColors.Danger,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Messages list (reverseLayout = true: newest at bottom; scrolling up loads older pages of 30)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val isInitialLoading = messages.loadState.refresh is LoadState.Loading
            val isEmpty = messages.itemCount == 0 && messages.loadState.refresh is LoadState.NotLoading

            when {
                isInitialLoading -> {
                    CircularProgressIndicator(
                        color = ChatMateColors.Accent,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                isEmpty -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(ChatMateColors.Surface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Security,
                                contentDescription = null,
                                tint = ChatMateColors.Accent,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.empty_chat_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = ChatMateColors.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.empty_chat_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = ChatMateColors.TextHint,
                            textAlign = TextAlign.Center
                        )
                    }
                    if (partnerPresence.typing) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            TypingIndicatorBubble(partnerPhotoBase64 = partnerPresence.photoBase64)
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        state = listState,
                        reverseLayout = true,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        // Live animated typing bubble (Instagram DM style) at bottom of chat
                        if (partnerPresence.typing) {
                            item(key = "partner_typing_indicator") {
                                TypingIndicatorBubble(
                                    partnerPhotoBase64 = partnerPresence.photoBase64
                                )
                            }
                        }

                        items(
                            count = messages.itemCount,
                            key = { index -> messages.peek(index)?.id ?: "idx_$index" }
                        ) { index ->
                            val msg = messages[index] ?: return@items
                            val older = if (index + 1 < messages.itemCount) messages.peek(index + 1) else null
                            val showDateSeparator = older == null || !isSameDay(msg.timestamp, older.timestamp)

                            Column(modifier = Modifier.fillMaxWidth()) {
                                if (showDateSeparator) {
                                    Text(
                                        text = formatDateSeparator(msg.timestamp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ChatMateColors.TextHint,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp)
                                    )
                                }
                                MessageBubbleRow(
                                    message = msg,
                                    isVoiceActive = activeVoiceId == msg.id,
                                    onVoiceToggle = {
                                        activeVoiceId = if (activeVoiceId == msg.id) null else msg.id
                                    },
                                    onDecryptVoiceFile = onDecryptVoiceFile,
                                    onMediaClick = {
                                        if (msg.type == MessageType.FILE) {
                                            val decrypted = onDecryptVoiceFile(msg)
                                            if (decrypted != null) {
                                                val uri = FileProvider.getUriForFile(
                                                    context,
                                                    "${context.packageName}.fileprovider",
                                                    decrypted
                                                )
                                                val openIntent = Intent(Intent.ACTION_VIEW).apply {
                                                    setDataAndType(uri, msg.mimeType ?: "*/*")
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                runCatching { context.startActivity(openIntent) }
                                            }
                                        } else {
                                            onMessageMediaClick(msg)
                                        }
                                    },
                                    onRetryClick = { onRetryMessage(msg.id) },
                                    onLongPressMine = {
                                        if (msg.isMine && !msg.isDeleted) {
                                            deleteCandidate = msg
                                        }
                                    }
                                )
                            }
                        }

                        // Loading indicator at the top when paging older batches of 30 messages
                        if (messages.loadState.append is LoadState.Loading) {
                            item(key = "loading_older") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = ChatMateColors.Accent,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Local encryption/compression indicator
        if (uiState.isUploadingLocal) {
            LinearProgressIndicator(
                color = ChatMateColors.Accent,
                trackColor = ChatMateColors.Surface,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Input pill matching design spec (mic turns into Send when typing)
        if (uiState.isRecording) {
            RecordingInputBar(
                seconds = uiState.recordingSeconds,
                onCancel = onCancelRecording,
                onStopAndSend = onStopAndSendRecording
            )
        } else {
            ChatInputPill(
                draft = uiState.draft,
                onDraftChanged = onDraftChanged,
                onCameraClick = onCameraClick,
                onMicClick = onStartRecording,
                onSendClick = onSendText,
                onGalleryClick = onGalleryClick,
                onAttachClick = onAttachClick
            )
        }
    }

    // Delete for both confirmation dialog
    deleteCandidate?.let { candidate ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            containerColor = ChatMateColors.Surface,
            title = { Text("Delete message?", color = ChatMateColors.TextPrimary) },
            text = {
                Text(
                    "This removes the message and any attached file from both phones.",
                    color = ChatMateColors.TextHint
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteForBoth(candidate.id)
                        deleteCandidate = null
                    }
                ) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = null,
                        tint = ChatMateColors.Danger,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Delete for both", color = ChatMateColors.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text("Cancel", color = ChatMateColors.TextHint)
                }
            }
        )
    }

    // Safety code verification dialog
    if (uiState.safetyCodeDialogVisible) {
        AlertDialog(
            onDismissRequest = onDismissSafetyCode,
            containerColor = ChatMateColors.Surface,
            title = { Text(stringResource(R.string.safety_code_title), color = ChatMateColors.TextPrimary) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Compare this code on both phones to verify end-to-end encryption.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChatMateColors.TextHint,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = uiState.safetyCode ?: "Waiting for partner's public key…",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.sp,
                            lineHeight = 26.sp
                        ),
                        color = ChatMateColors.TextPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ChatMateColors.Background, RoundedCornerShape(12.dp))
                            .border(1.dp, ChatMateColors.Border, RoundedCornerShape(12.dp))
                            .padding(16.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissSafetyCode) {
                    Text("Done", color = ChatMateColors.Accent)
                }
            }
        )
    }

    // Import progress dialog
    if (uiState.isImporting) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = ChatMateColors.Surface,
            title = { Text("Importing Instagram chat", color = ChatMateColors.TextPrimary) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = uiState.importStatus ?: "Encrypting messages and media…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChatMateColors.TextHint
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    if (uiState.importTotal > 0) {
                        LinearProgressIndicator(
                            progress = {
                                (uiState.importDone.toFloat() / uiState.importTotal.toFloat())
                                    .coerceIn(0f, 1f)
                            },
                            color = ChatMateColors.Accent,
                            trackColor = ChatMateColors.Border,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(
                            color = ChatMateColors.Accent,
                            trackColor = ChatMateColors.Border,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Keep ChatMate open until done. Temp files are deleted automatically.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ChatMateColors.TextHint
                    )
                }
            },
            confirmButton = {}
        )
    }

    // Full-screen photo / video viewer dialog
    val viewerMsg = uiState.viewerMessage
    val viewerFile = uiState.viewerFile
    if (viewerMsg != null && viewerFile != null) {
        MediaViewerDialog(
            message = viewerMsg,
            file = viewerFile,
            onDismiss = onDismissMediaViewer
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubbleRow(
    message: ChatMessage,
    isVoiceActive: Boolean,
    onVoiceToggle: () -> Unit,
    onDecryptVoiceFile: (ChatMessage) -> File?,
    onMediaClick: () -> Unit,
    onRetryClick: () -> Unit,
    onLongPressMine: () -> Unit
) {
    val arrangement = if (message.isMine) Arrangement.End else Arrangement.Start
    val bubbleColor = if (message.isMine) ChatMateColors.Accent else ChatMateColors.ReceivedBubble

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = arrangement
    ) {
        Column(horizontalAlignment = if (message.isMine) Alignment.End else Alignment.Start) {
            if (message.isDeleted) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 260.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(ChatMateColors.Surface)
                        .border(1.dp, ChatMateColors.Border, RoundedCornerShape(22.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.deleted_message),
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChatMateColors.TextHint
                    )
                }
            } else {
                when (message.type) {
                    MessageType.TEXT -> {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 260.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(bubbleColor)
                                .combinedClickable(
                                    onClick = {},
                                    onLongClick = onLongPressMine
                                )
                                .padding(horizontal = 16.dp, vertical = 11.dp)
                        ) {
                            Text(
                                text = message.text,
                                style = MaterialTheme.typography.bodyLarge,
                                color = ChatMateColors.TextPrimary
                            )
                        }
                    }

                    MessageType.PHOTO -> {
                        val thumbBitmap = remember(message.thumbnailBase64) {
                            message.thumbnailBase64?.let { b64 ->
                                runCatching {
                                    val bytes = Base64.decode(b64, Base64.NO_WRAP)
                                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                                }.getOrNull()
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(width = 210.dp, height = 165.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(ChatMateColors.ReceivedBubble)
                                .combinedClickable(
                                    onClick = onMediaClick,
                                    onLongClick = onLongPressMine
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (thumbBitmap != null) {
                                Image(
                                    bitmap = thumbBitmap,
                                    contentDescription = "Photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text("Photo", color = ChatMateColors.TextHint)
                            }
                            if (message.status == MessageStatus.UPLOADING) {
                                UploadProgressOverlay(message.uploadProgress)
                            }
                        }
                    }

                    MessageType.VIDEO -> {
                        val thumbBitmap = remember(message.thumbnailBase64) {
                            message.thumbnailBase64?.let { b64 ->
                                runCatching {
                                    val bytes = Base64.decode(b64, Base64.NO_WRAP)
                                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                                }.getOrNull()
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(width = 220.dp, height = 165.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(ChatMateColors.ReceivedBubble)
                                .combinedClickable(
                                    onClick = onMediaClick,
                                    onLongClick = onLongPressMine
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (thumbBitmap != null) {
                                Image(
                                    bitmap = thumbBitmap,
                                    contentDescription = "Video",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(ChatMateColors.Background.copy(alpha = 0.65f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Play video",
                                    tint = ChatMateColors.TextPrimary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            if (message.durationMs > 0L) {
                                Text(
                                    text = formatDuration(message.durationMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ChatMateColors.TextPrimary,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(8.dp)
                                        .background(ChatMateColors.Background.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            if (message.status == MessageStatus.UPLOADING) {
                                UploadProgressOverlay(message.uploadProgress)
                            }
                        }
                    }

                    MessageType.VOICE -> {
                        VoiceBubble(
                            message = message,
                            bubbleColor = bubbleColor,
                            isActive = isVoiceActive,
                            onToggle = onVoiceToggle,
                            onDecryptVoiceFile = onDecryptVoiceFile,
                            onLongPressMine = onLongPressMine
                        )
                    }

                    MessageType.FILE -> {
                        Row(
                            modifier = Modifier
                                .widthIn(max = 260.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(bubbleColor)
                                .combinedClickable(
                                    onClick = onMediaClick,
                                    onLongClick = onLongPressMine
                                )
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.InsertDriveFile,
                                contentDescription = null,
                                tint = ChatMateColors.TextPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Text(
                                    text = message.fileName ?: "Attachment",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = ChatMateColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = formatFileSize(message.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ChatMateColors.TextPrimary.copy(alpha = 0.78f)
                                )
                            }
                        }
                        if (message.status == MessageStatus.UPLOADING) {
                            LinearProgressIndicator(
                                progress = { message.uploadProgress },
                                color = ChatMateColors.Accent,
                                trackColor = ChatMateColors.Surface,
                                modifier = Modifier
                                    .width(180.dp)
                                    .padding(top = 4.dp)
                            )
                        }
                    }
                }
            }

            // Timestamp + status row
            Row(
                modifier = Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = formatTime(message.timestamp),
                    style = MaterialTheme.typography.labelSmall,
                    color = ChatMateColors.TextHint
                )
                if (message.isMine && !message.isDeleted) {
                    when (message.status) {
                        MessageStatus.PENDING, MessageStatus.UPLOADING -> Icon(
                            Icons.Filled.Schedule,
                            contentDescription = "Pending",
                            tint = ChatMateColors.TextHint,
                            modifier = Modifier.size(13.dp)
                        )
                        MessageStatus.SENT -> Icon(
                            Icons.Filled.Check,
                            contentDescription = "Sent",
                            tint = ChatMateColors.TextHint,
                            modifier = Modifier.size(13.dp)
                        )
                        MessageStatus.DELIVERED -> Icon(
                            Icons.Filled.DoneAll,
                            contentDescription = "Delivered",
                            tint = ChatMateColors.TextHint,
                            modifier = Modifier.size(13.dp)
                        )
                        MessageStatus.SEEN -> Icon(
                            Icons.Filled.DoneAll,
                            contentDescription = "Seen",
                            tint = ChatMateColors.Accent,
                            modifier = Modifier.size(13.dp)
                        )
                        MessageStatus.FAILED -> Row(
                            modifier = Modifier.clickable(onClick = onRetryClick),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.ErrorOutline,
                                contentDescription = "Failed — tap to retry",
                                tint = ChatMateColors.Danger,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Retry",
                                style = MaterialTheme.typography.labelSmall,
                                color = ChatMateColors.Danger
                            )
                        }
                        MessageStatus.DELETED -> Unit
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VoiceBubble(
    message: ChatMessage,
    bubbleColor: androidx.compose.ui.graphics.Color,
    isActive: Boolean,
    onToggle: () -> Unit,
    onDecryptVoiceFile: (ChatMessage) -> File?,
    onLongPressMine: () -> Unit
) {
    val barHeights = remember { listOf(12, 24, 34, 18, 42, 28, 20, 14) }
    var isPlaying by remember { mutableStateOf(false) }

    DisposableEffect(isActive, message.id) {
        var player: MediaPlayer? = null
        if (isActive) {
            val file = onDecryptVoiceFile(message)
            if (file != null) {
                runCatching {
                    player = MediaPlayer().apply {
                        setDataSource(file.absolutePath)
                        prepare()
                        setOnCompletionListener {
                            isPlaying = false
                            onToggle()
                        }
                        start()
                    }
                    isPlaying = true
                }
            }
        } else {
            isPlaying = false
        }
        onDispose {
            runCatching {
                player?.stop()
                player?.release()
            }
            isPlaying = false
        }
    }

    Row(
        modifier = Modifier
            .widthIn(min = 210.dp, max = 260.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(bubbleColor)
            .combinedClickable(
                onClick = onToggle,
                onLongClick = onLongPressMine
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(36.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (isPlaying) "Pause" else "Play",
                tint = ChatMateColors.TextPrimary,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.weight(1f)
        ) {
            barHeights.forEach { h ->
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(h.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(ChatMateColors.TextPrimary.copy(alpha = if (isPlaying) 1f else 0.85f))
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = formatDuration(message.durationMs),
            style = MaterialTheme.typography.labelSmall,
            color = ChatMateColors.TextPrimary.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun UploadProgressOverlay(progress: Float) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ChatMateColors.Background.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            color = ChatMateColors.Accent,
            trackColor = ChatMateColors.Border,
            modifier = Modifier.size(40.dp)
        )
    }
}

@Composable
private fun ChatInputPill(
    draft: String,
    onDraftChanged: (String) -> Unit,
    onCameraClick: () -> Unit,
    onMicClick: () -> Unit,
    onSendClick: () -> Unit,
    onGalleryClick: () -> Unit,
    onAttachClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(ChatMateColors.Surface)
            .border(1.dp, ChatMateColors.Border, RoundedCornerShape(30.dp))
            .padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Camera button (accent circle, 44dp touch target)
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(ChatMateColors.Accent)
                .clickable(onClick = onCameraClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.CameraAlt,
                contentDescription = "Camera",
                tint = ChatMateColors.TextPrimary,
                modifier = Modifier.size(22.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (draft.isEmpty()) {
                Text(
                    text = stringResource(R.string.message_placeholder),
                    style = MaterialTheme.typography.bodyLarge,
                    color = ChatMateColors.TextHint
                )
            }
            BasicTextField(
                value = draft,
                onValueChange = onDraftChanged,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = ChatMateColors.TextPrimary),
                cursorBrush = SolidColor(ChatMateColors.Accent),
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (draft.isNotBlank()) {
            // Mic transforms into Send while typing
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(ChatMateColors.Accent)
                    .clickable(onClick = onSendClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send",
                    tint = ChatMateColors.TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        } else {
            IconButton(onClick = onMicClick, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Filled.Mic,
                    contentDescription = "Record voice",
                    tint = ChatMateColors.TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            IconButton(onClick = onGalleryClick, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Image,
                    contentDescription = "Gallery",
                    tint = ChatMateColors.TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            IconButton(onClick = onAttachClick, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Attach file",
                    tint = ChatMateColors.TextPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun RecordingInputBar(
    seconds: Int,
    onCancel: () -> Unit,
    onStopAndSend: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(ChatMateColors.Surface)
            .border(1.dp, ChatMateColors.Danger.copy(alpha = 0.6f), RoundedCornerShape(30.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onCancel, modifier = Modifier.size(44.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "Cancel", tint = ChatMateColors.Danger)
        }
        Spacer(modifier = Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(ChatMateColors.Danger)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Recording ${formatDuration(seconds * 1000L)}",
            style = MaterialTheme.typography.bodyLarge,
            color = ChatMateColors.TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(ChatMateColors.Accent)
                .clickable(onClick = onStopAndSend),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Send,
                contentDescription = "Send voice message",
                tint = ChatMateColors.TextPrimary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private fun formatTime(millis: Long): String {
    val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
    return fmt.format(Date(millis))
}

private fun formatDateSeparator(millis: Long): String {
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = millis }
    return when {
        now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR) ->
            "Today ${formatTime(millis)}"
        now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR) == 1 ->
            "Yesterday ${formatTime(millis)}"
        else -> SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(millis))
    }
}

private fun isSameDay(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
        ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val mins = totalSeconds / 60L
    val secs = totalSeconds % 60L
    return "$mins:${secs.toString().padStart(2, '0')}"
}

private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "File"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return if (mb >= 1.0) {
        String.format(Locale.getDefault(), "%.1f MB", mb)
    } else {
        String.format(Locale.getDefault(), "%.0f KB", kb.coerceAtLeast(1.0))
    }
}

@Composable
private fun TypingIndicatorBubble(partnerPhotoBase64: String?) {
    val transition = rememberInfiniteTransition(label = "typing_dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "typing_phase"
    )
    val avatarBitmap = remember(partnerPhotoBase64) {
        partnerPhotoBase64?.let { b64 ->
            runCatching {
                val bytes = Base64.decode(b64, Base64.NO_WRAP)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(ChatMateColors.Accent),
            contentAlignment = Alignment.Center
        ) {
            if (avatarBitmap != null) {
                Image(
                    bitmap = avatarBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.FavoriteBorder,
                    contentDescription = null,
                    tint = ChatMateColors.TextPrimary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(22.dp))
                .background(ChatMateColors.ReceivedBubble)
                .padding(horizontal = 16.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(3) { idx ->
                val dist = kotlin.math.abs(phase - idx)
                val alpha = (1f - (dist.coerceAtMost(1f) * 0.65f)).coerceIn(0.35f, 1f)
                val sizeDp = (6.5f + (1f - dist.coerceAtMost(1f)) * 2f).dp
                Box(
                    modifier = Modifier
                        .size(sizeDp)
                        .clip(CircleShape)
                        .background(ChatMateColors.TextPrimary.copy(alpha = alpha))
                )
            }
        }
    }
}
