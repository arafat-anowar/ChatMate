package com.veylco.chatmate.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.util.Base64
import android.widget.Toast
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SentimentSatisfiedAlt
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.abs
import kotlin.math.roundToInt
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
    onOpenMediaGallery: () -> Unit = {},
    onMessageMediaClick: (ChatMessage) -> Unit,
    onDismissMediaViewer: () -> Unit,
    onDecryptVoiceFile: (ChatMessage) -> File?,
    onRetryMessage: (String) -> Unit,
    onReplyToMessage: (ChatMessage) -> Unit,
    onCancelReply: () -> Unit,
    onDeleteForBoth: (String) -> Unit,
    onDismissBannerError: () -> Unit,
    onImportInstagramClick: () -> Unit,
    onDismissImportStatus: () -> Unit,
    onChatVisible: () -> Unit,
    openSearchOnLaunch: Boolean = false,
    onSearchOpened: () -> Unit = {}
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var actionCandidate by remember { mutableStateOf<ChatMessage?>(null) }
    var deleteCandidate by remember { mutableStateOf<ChatMessage?>(null) }
    var activeVoiceId by remember { mutableStateOf<String?>(null) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    LaunchedEffect(openSearchOnLaunch) {
        if (openSearchOnLaunch) {
            searchOpen = true
            onSearchOpened()
        }
    }
    var emojiOpen by remember { mutableStateOf(false) }
    var attachMenuOpen by remember { mutableStateOf(false) }
    var highlightedMessageId by remember { mutableStateOf<String?>(null) }

    // Persisted Instagram-style quick reactions (messageId -> emoji)
    val reactionPrefs = remember(context) {
        context.getSharedPreferences("chatmate_reactions", android.content.Context.MODE_PRIVATE)
    }
    val reactions = remember {
        mutableStateMapOf<String, String>().apply {
            reactionPrefs.all.forEach { (k, v) ->
                if (v is String && v.isNotBlank()) put(k, v)
            }
        }
    }
    val toggleReaction: (String, String) -> Unit = { msgId, emoji ->
        if (reactions[msgId] == emoji) {
            reactions.remove(msgId)
            reactionPrefs.edit().remove(msgId).apply()
        } else {
            reactions[msgId] = emoji
            reactionPrefs.edit().putString(msgId, emoji).apply()
        }
    }

    // Persisted WhatsApp prefs (wallpaper, read receipts, disappearing timer, starred IDs, edits)
    val waPrefs = remember(context) {
        context.getSharedPreferences("chatmate_wa_prefs", android.content.Context.MODE_PRIVATE)
    }
    var wallpaperPreset by remember { mutableStateOf(waPrefs.getString("wallpaper_preset", "default") ?: "default") }
    var doodleEnabled by remember { mutableStateOf(waPrefs.getBoolean("doodle_enabled", true)) }
    var wallpaperDim by remember { mutableStateOf(waPrefs.getFloat("wallpaper_dim", 0f)) }
    val editedTexts = remember {
        mutableStateMapOf<String, String>().apply {
            runCatching {
                val json = org.json.JSONObject(waPrefs.getString("edited_texts", "{}") ?: "{}")
                json.keys().forEach { k -> put(k, json.optString(k)) }
            }
        }
    }
    val persistEditedTexts: () -> Unit = {
        val obj = org.json.JSONObject()
        editedTexts.forEach { (k, v) -> obj.put(k, v) }
        waPrefs.edit().putString("edited_texts", obj.toString()).apply()
    }
    var waMenuOpen by remember { mutableStateOf(false) }
    var showWallpaperDialog by remember { mutableStateOf(false) }
    var editingCandidate by remember { mutableStateOf<ChatMessage?>(null) }

    val wallpaperBrush = remember(wallpaperPreset, ChatMateColors.isDark) {
        val dark = ChatMateColors.isDark
        when (wallpaperPreset) {
            "teal" -> androidx.compose.ui.graphics.Brush.verticalGradient(
                if (dark) listOf(Color(0xFF062825), Color(0xFF0B141A)) else listOf(Color(0xFFD7F3EA), Color(0xFFEFEAE2))
            )
            "midnight" -> androidx.compose.ui.graphics.Brush.verticalGradient(
                if (dark) listOf(Color(0xFF0F172A), Color(0xFF090D16)) else listOf(Color(0xFFE2E8F0), Color(0xFFF1F5F9))
            )
            "warm" -> androidx.compose.ui.graphics.Brush.verticalGradient(
                if (dark) listOf(Color(0xFF271F1A), Color(0xFF12100E)) else listOf(Color(0xFFF8E9D8), Color(0xFFF2E4D5))
            )
            "ocean" -> androidx.compose.ui.graphics.Brush.verticalGradient(
                if (dark) listOf(Color(0xFF082032), Color(0xFF0B141A)) else listOf(Color(0xFFD8EEFB), Color(0xFFEEF6FB))
            )
            else -> androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(ChatMateColors.Background, ChatMateColors.Background)
            )
        }
    }

    // Persisted pinned message (Instagram-style single pin bar at top)
    val pinPrefs = remember(context) {
        context.getSharedPreferences("chatmate_pins", android.content.Context.MODE_PRIVATE)
    }
    var pinnedMessageId by remember { mutableStateOf(pinPrefs.getString("pinned_id", null)) }
    var pinnedPreview by remember { mutableStateOf(pinPrefs.getString("pinned_preview", null)) }
    val togglePin: (ChatMessage) -> Unit = { msg ->
        if (pinnedMessageId == msg.id) {
            pinnedMessageId = null
            pinnedPreview = null
            pinPrefs.edit().clear().apply()
        } else {
            val preview = when (msg.type) {
                MessageType.TEXT -> msg.text.ifBlank { "Message" }
                MessageType.PHOTO -> "Photo"
                MessageType.VIDEO -> "Video"
                MessageType.VOICE -> "Voice message"
                MessageType.FILE -> msg.fileName ?: "File"
            }
            pinnedMessageId = msg.id
            pinnedPreview = preview
            pinPrefs.edit()
                .putString("pinned_id", msg.id)
                .putString("pinned_preview", preview)
                .apply()
        }
    }

    // Auto-scroll smoothly to the newest message (index 0 in reverseLayout = true)
    // whenever I send a message OR a new message arrives while I'm near the bottom.
    val newestMessageId = if (messages.itemCount > 0) messages.peek(0)?.id else null
    val newestIsMine = if (messages.itemCount > 0) messages.peek(0)?.isMine == true else false
    LaunchedEffect(newestMessageId) {
        if (newestMessageId != null && (newestIsMine || listState.firstVisibleItemIndex <= 2)) {
            listState.animateScrollToItem(0)
        }
        if (newestMessageId != null && !newestIsMine) {
            onChatVisible()
        }
    }
    LaunchedEffect(partnerPresence.typing) {
        if (partnerPresence.typing && listState.firstVisibleItemIndex <= 1) {
            listState.animateScrollToItem(0)
        }
    }

    LaunchedEffect(Unit) {
        onChatVisible()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(wallpaperBrush)
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0x224B48D6), Color.Transparent),
                    center = Offset(920f, 80f),
                    radius = 900f
                )
            )
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0x184B48D6), Color.Transparent),
                    center = Offset(140f, 2100f),
                    radius = 780f
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Glassmorphic Header matching Web ChatView UI
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ChatMateColors.SurfaceGlass)
                .padding(horizontal = 16.dp, vertical = 11.dp),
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
            Box(modifier = Modifier.size(42.dp)) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(ChatMateColors.AccentGradient)
                        .border(1.dp, ChatMateColors.BorderSubtle, CircleShape)
                        .clickable { onOpenMediaGallery() },
                    contentAlignment = Alignment.Center
                ) {
                    if (partnerAvatarBitmap != null) {
                        Image(
                            bitmap = partnerAvatarBitmap,
                            contentDescription = partnerName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                        )
                    } else {
                        Text(
                            text = partnerName.take(1).uppercase(Locale.getDefault()),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                    }
                }
                if (partnerPresence.online || partnerPresence.typing) {
                    Box(
                        modifier = Modifier
                            .size(13.dp)
                            .align(Alignment.BottomEnd)
                            .clip(CircleShape)
                            .background(ChatMateColors.Online)
                            .border(2.5.dp, ChatMateColors.Background, CircleShape)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = partnerName,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp
                    ),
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (partnerPresence.online || partnerPresence.typing) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(ChatMateColors.Online)
                        )
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                        color = if (partnerPresence.online || partnerPresence.typing) {
                            ChatMateColors.Online
                        } else {
                            ChatMateColors.TextHint
                        },
                        maxLines = 1
                    )
                }
            }

            // Sleek minimal right-side actions (Light mode & Search moved to Settings!)
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(1.dp, ChatMateColors.BorderSubtle, CircleShape)
                    .clickable { onOpenMediaGallery() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.PermMedia,
                    contentDescription = "Media gallery",
                    tint = ChatMateColors.TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(6.dp))

            // WhatsApp More menu (Starred, Wallpaper, Disappearing, Read receipts, Settings)
            Box {
                IconButton(
                    onClick = { waMenuOpen = true },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "More options",
                        tint = ChatMateColors.TextPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                androidx.compose.material3.DropdownMenu(
                    expanded = waMenuOpen,
                    onDismissRequest = { waMenuOpen = false },
                    modifier = Modifier.background(ChatMateColors.Surface)
                ) {
                    DropdownMenuItem(
                        text = { Text("Media, videos & voice", color = ChatMateColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.Filled.PermMedia, null, tint = ChatMateColors.AccentBright) },
                        onClick = {
                            waMenuOpen = false
                            onOpenMediaGallery()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Wallpaper", color = ChatMateColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.Filled.Palette, null, tint = ChatMateColors.Accent) },
                        onClick = {
                            waMenuOpen = false
                            showWallpaperDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Settings", color = ChatMateColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.Filled.Settings, null, tint = ChatMateColors.TextHint) },
                        onClick = {
                            waMenuOpen = false
                            onOpenSettingsClick()
                        }
                    )
                }
            }
        }

        HorizontalDivider(color = ChatMateColors.BorderSubtle, thickness = 1.dp)

        if (searchOpen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ChatMateColors.Surface)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = ChatMateColors.TextHint,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search loaded messages…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ChatMateColors.TextHint
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = ChatMateColors.TextPrimary),
                        cursorBrush = SolidColor(ChatMateColors.Accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                IconButton(
                    onClick = {
                        searchQuery = ""
                        searchOpen = false
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close search", tint = ChatMateColors.TextHint, modifier = Modifier.size(18.dp))
                }
            }
            HorizontalDivider(color = ChatMateColors.Border.copy(alpha = 0.6f), thickness = 1.dp)
        }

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

        // Pinned message bar (Instagram DM style)
        if (!pinnedMessageId.isNullOrBlank() && !pinnedPreview.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1A1C22))
                    .clickable {
                        val targetId = pinnedMessageId ?: return@clickable
                        val targetIdx = (0 until messages.itemCount).firstOrNull {
                            messages.peek(it)?.id == targetId
                        }
                        if (targetIdx != null) {
                            coroutineScope.launch {
                                val scrollIdx = targetIdx + if (partnerPresence.typing) 1 else 0
                                listState.animateScrollToItem(scrollIdx)
                                highlightedMessageId = targetId
                                delay(1100L)
                                if (highlightedMessageId == targetId) highlightedMessageId = null
                            }
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.PushPin,
                    contentDescription = "Pinned",
                    tint = ChatMateColors.Accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PINNED MESSAGE",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp
                        ),
                        color = ChatMateColors.Accent
                    )
                    Text(
                        text = pinnedPreview.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = ChatMateColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = {
                        pinnedMessageId = null
                        pinnedPreview = null
                        pinPrefs.edit().clear().apply()
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Unpin",
                        tint = ChatMateColors.TextHint,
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
            // Exact Web WhatsApp-style tiled doodle wallpaper overlay + optional dim layer
            if (doodleEnabled) {
                DoodleWallpaperBackground(modifier = Modifier.fillMaxSize())
            }
            if (wallpaperDim > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = wallpaperDim.coerceIn(0f, 0.7f)))
                )
            }

            // Only show full-screen spinner when list is completely empty on first open.
            // Never replace visible messages during send/status/sync Paging invalidations.
            val isInitialLoading = messages.itemCount == 0 && messages.loadState.refresh is LoadState.Loading
            val isEmpty = messages.itemCount == 0 && messages.loadState.refresh is LoadState.NotLoading

            when {
                isInitialLoading -> {
                    ChatSkeletonList(modifier = Modifier.fillMaxSize())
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
                            if (msg.isDeleted) return@items
                            val q = searchQuery.trim().lowercase(Locale.getDefault())
                            if (q.isNotEmpty()) {
                                val matchesText = !msg.isDeleted && msg.text.lowercase(Locale.getDefault()).contains(q)
                                val matchesFile = (msg.fileName ?: "").lowercase(Locale.getDefault()).contains(q)
                                if (!matchesText && !matchesFile) return@items
                            }
                            val older = if (index + 1 < messages.itemCount) messages.peek(index + 1) else null
                            val newer = if (index - 1 >= 0) messages.peek(index - 1) else null
                            val showDateSeparator = q.isEmpty() && (older == null || !isSameDay(msg.timestamp, older.timestamp))
                            val sameAsOlder = q.isEmpty() && older != null &&
                                older.senderUid == msg.senderUid &&
                                !older.isDeleted &&
                                !msg.isDeleted &&
                                isSameDay(msg.timestamp, older.timestamp) &&
                                abs(msg.timestamp - older.timestamp) < 120_000L
                            val sameAsNewer = q.isEmpty() && newer != null &&
                                newer.senderUid == msg.senderUid &&
                                !newer.isDeleted &&
                                !msg.isDeleted &&
                                isSameDay(msg.timestamp, newer.timestamp) &&
                                abs(newer.timestamp - msg.timestamp) < 120_000L

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem()
                            ) {
                                if (showDateSeparator) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(Color(0xFF1A1A21).copy(alpha = 0.92f))
                                                .border(1.dp, ChatMateColors.BorderSubtle, RoundedCornerShape(999.dp))
                                                .padding(horizontal = 13.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = formatDateSeparator(msg.timestamp),
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    letterSpacing = 0.2.sp
                                                ),
                                                color = Color(0xFFA0A4B0)
                                            )
                                        }
                                    }
                                }
                                MessageBubbleRow(
                                    message = msg,
                                    partnerPhotoBase64 = partnerPresence.photoBase64,
                                    sameAsOlder = sameAsOlder,
                                    sameAsNewer = sameAsNewer,
                                    reaction = reactions[msg.id],
                                    isHighlighted = highlightedMessageId == msg.id,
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
                                    onSwipeReply = {
                                        if (!msg.isDeleted) {
                                            onReplyToMessage(msg)
                                        }
                                    },
                                    onDoubleTapHeart = {
                                        if (!msg.isDeleted) {
                                            toggleReaction(msg.id, "❤️")
                                        }
                                    },
                                    onJumpToReply = { targetId ->
                                        val targetIdx = (0 until messages.itemCount).firstOrNull {
                                            messages.peek(it)?.id == targetId
                                        }
                                        if (targetIdx != null) {
                                            coroutineScope.launch {
                                                val scrollIdx = targetIdx + if (partnerPresence.typing) 1 else 0
                                                listState.animateScrollToItem(scrollIdx)
                                                highlightedMessageId = targetId
                                                delay(1100L)
                                                if (highlightedMessageId == targetId) {
                                                    highlightedMessageId = null
                                                }
                                            }
                                        }
                                    },
                                    onLongPressMine = {
                                        if (!msg.isDeleted) {
                                            actionCandidate = msg
                                        }
                                    },
                                    editedText = editedTexts[msg.id],
                                    onDecryptMediaFile = onDecryptVoiceFile
                                )
                            }
                        }

                        // Compact shimmer skeleton at the top when paging older batches of 30 messages
                        if (messages.loadState.append is LoadState.Loading) {
                            item(key = "loading_older") {
                                ChatSkeletonOlderRow()
                            }
                        }
                    }

                    // Floating scroll-to-bottom pill
                    val showScrollToBottom by remember {
                        androidx.compose.runtime.derivedStateOf {
                            listState.firstVisibleItemIndex > 2
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showScrollToBottom,
                        enter = fadeIn(tween(150)) + scaleIn(tween(150)),
                        exit = fadeOut(tween(150)) + scaleOut(tween(150)),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 14.dp, bottom = 14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .shadow(8.dp, CircleShape, ambientColor = Color.Black, spotColor = ChatMateColors.Accent)
                                .clip(CircleShape)
                                .background(Color(0xFF1A1A24))
                                .border(1.dp, ChatMateColors.AccentBright.copy(alpha = 0.45f), CircleShape)
                                .clickable {
                                    coroutineScope.launch { listState.animateScrollToItem(0) }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Scroll to bottom",
                                tint = ChatMateColors.AccentBright,
                                modifier = Modifier.size(22.dp)
                            )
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

        // Quoted reply preview bar above input pill
        uiState.replyingTo?.let { replyRef ->
            if (!uiState.isRecording) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ChatMateColors.Surface)
                        .border(1.dp, ChatMateColors.Border, RoundedCornerShape(14.dp))
                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(30.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(ChatMateColors.Accent)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Replying to ${replyRef.senderName}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = ChatMateColors.Accent,
                            maxLines = 1
                        )
                        Text(
                            text = replyRef.preview,
                            style = MaterialTheme.typography.labelSmall,
                            color = ChatMateColors.TextHint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onCancelReply, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Cancel reply", tint = ChatMateColors.TextHint, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Quick Emoji Picker tray
        if (emojiOpen && !uiState.isRecording) {
            val emojis = remember {
                listOf(
                    "❤️", "😍", "😘", "😊", "🥰", "😂", "🥺", "✨",
                    "🔥", "👍", "🙏", "😭", "😅", "🤝", "🎉", "🤍",
                    "💜", "🫶", "🙈", "😴", "☕", "🌙", "💫", "🌹"
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ChatMateColors.Surface)
                    .border(1.dp, ChatMateColors.Border, RoundedCornerShape(16.dp))
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                emojis.chunked(8).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        rowItems.forEach { emoji ->
                            Text(
                                text = emoji,
                                fontSize = 22.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onDraftChanged(uiState.draft + emoji) }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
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
                emojiOpen = emojiOpen,
                attachMenuOpen = attachMenuOpen,
                onToggleEmoji = { emojiOpen = !emojiOpen },
                onToggleAttachMenu = { attachMenuOpen = !attachMenuOpen },
                onDismissAttachMenu = { attachMenuOpen = false },
                onDraftChanged = onDraftChanged,
                onCameraClick = onCameraClick,
                onMicClick = onStartRecording,
                onSendClick = {
                    emojiOpen = false
                    onSendText()
                    coroutineScope.launch { listState.animateScrollToItem(0) }
                },
                onGalleryClick = {
                    attachMenuOpen = false
                    onGalleryClick()
                },
                onAttachClick = {
                    attachMenuOpen = false
                    onAttachClick()
                }
            )
        }
    }

    // Instagram DM fullscreen dark overlay with floating reaction pill + vertical menu card
    actionCandidate?.let { candidate ->
        val primaryReactions = remember { listOf("❤️", "😂", "😮", "😢", "😡", "👍") }
        val extraReactions = remember { listOf("🔥", "😍", "🥺", "🙏", "🎉", "💯", "✨") }
        var showMoreEmojis by remember(candidate.id) { mutableStateOf(false) }
        val isPinned = pinnedMessageId == candidate.id

        Dialog(
            onDismissRequest = { actionCandidate = null },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .clickable(onClick = { actionCandidate = null }),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp)
                        .clickable(enabled = false) {},
                    horizontalAlignment = if (candidate.isMine) Alignment.End else Alignment.Start
                ) {
                    // Floating Reaction Pill (matches Instagram screenshot)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(30.dp))
                            .background(Color(0xFF26282E))
                            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(30.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Tap to react",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Normal
                            ),
                            color = Color(0xFF9FA3AD)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            primaryReactions.forEach { emoji ->
                                val selected = reactions[candidate.id] == emoji
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) Color.White.copy(alpha = 0.14f)
                                            else Color.Transparent
                                        )
                                        .clickable {
                                            toggleReaction(candidate.id, emoji)
                                            actionCandidate = null
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(text = emoji, fontSize = 25.sp)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .clickable { showMoreEmojis = !showMoreEmojis },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (showMoreEmojis) Icons.Filled.Close else Icons.Filled.Add,
                                    contentDescription = "More reactions",
                                    tint = Color(0xFFC9CDD6),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = showMoreEmojis,
                            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(),
                            exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically()
                        ) {
                            Column {
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    extraReactions.forEach { emoji ->
                                    val selected = reactions[candidate.id] == emoji
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (selected) Color.White.copy(alpha = 0.14f)
                                                else Color.Transparent
                                            )
                                            .clickable {
                                                toggleReaction(candidate.id, emoji)
                                                actionCandidate = null
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(text = emoji, fontSize = 22.sp)
                                    }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Floating Vertical Context Menu Card (matches Instagram screenshot)
                    Column(
                        modifier = Modifier
                            .width(232.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color(0xFF26282E))
                            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(22.dp))
                            .padding(vertical = 8.dp)
                    ) {
                        Text(
                            text = formatDateSeparator(candidate.timestamp),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.5.sp
                            ),
                            color = Color(0xFF9FA3AD),
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                        )

                        InstagramMenuItem(
                            icon = Icons.AutoMirrored.Filled.Reply,
                            label = "Reply",
                            onClick = {
                                onReplyToMessage(candidate)
                                actionCandidate = null
                            }
                        )

                        if (candidate.type == MessageType.TEXT && candidate.text.isNotBlank()) {
                            InstagramMenuItem(
                                icon = Icons.Filled.ContentCopy,
                                label = "Copy",
                                onClick = {
                                    clipboard.setText(AnnotatedString(candidate.text))
                                    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                                    actionCandidate = null
                                }
                            )
                        }

                        if (candidate.type == MessageType.TEXT && candidate.text.isNotBlank() &&
                            candidate.isMine && (System.currentTimeMillis() - candidate.timestamp) < 15 * 60 * 1000L
                        ) {
                            InstagramMenuItem(
                                icon = Icons.Filled.Edit,
                                label = "Edit",
                                onClick = {
                                    editingCandidate = candidate
                                    actionCandidate = null
                                }
                            )
                        }

                        InstagramMenuItem(
                            icon = Icons.Filled.PushPin,
                            label = if (isPinned) "Unpin" else "Pin",
                            onClick = {
                                togglePin(candidate)
                                actionCandidate = null
                            }
                        )

                        if (candidate.isMine) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        deleteCandidate = candidate
                                        actionCandidate = null
                                    }
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .border(1.6.dp, Color(0xFFFF5C6C), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Undo,
                                        contentDescription = null,
                                        tint = Color(0xFFFF5C6C),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(
                                    text = "Unsend",
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Normal
                                    ),
                                    color = Color(0xFFFF5C6C)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Edit message dialog
    editingCandidate?.let { candidate ->
        var editText by remember(candidate.id) { mutableStateOf(editedTexts[candidate.id] ?: candidate.text) }
        AlertDialog(
            onDismissRequest = { editingCandidate = null },
            containerColor = ChatMateColors.Surface,
            title = { Text("Edit message", color = ChatMateColors.TextPrimary) },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = editText,
                    onValueChange = { editText = it },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = editText.isNotBlank(),
                    onClick = {
                        editedTexts[candidate.id] = editText.trim()
                        persistEditedTexts()
                        Toast.makeText(context, "Message edited", Toast.LENGTH_SHORT).show()
                        editingCandidate = null
                    }
                ) {
                    Text("Save", color = ChatMateColors.Accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingCandidate = null }) {
                    Text("Cancel", color = ChatMateColors.TextHint)
                }
            }
        )
    }

    // Wallpaper picker dialog (presets + doodle toggle + dim slider)
    if (showWallpaperDialog) {
        val presets = listOf(
            "default" to "AMOLED Black",
            "midnight" to "Midnight Purple",
            "teal" to "Deep Teal",
            "ocean" to "Ocean Night",
            "warm" to "Warm Dark"
        )
        AlertDialog(
            onDismissRequest = { showWallpaperDialog = false },
            containerColor = ChatMateColors.Surface,
            title = { Text("Chat wallpaper", color = ChatMateColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { (id, label) ->
                        val selected = wallpaperPreset == id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) ChatMateColors.Accent.copy(alpha = 0.16f) else ChatMateColors.BackgroundElevated)
                                .clickable {
                                    wallpaperPreset = id
                                    waPrefs.edit().putString("wallpaper_preset", id).apply()
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label, color = ChatMateColors.TextPrimary, modifier = Modifier.weight(1f))
                            if (selected) Icon(Icons.Filled.Check, null, tint = ChatMateColors.AccentBright, modifier = Modifier.size(18.dp))
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Doodle pattern", color = ChatMateColors.TextSecondary, modifier = Modifier.weight(1f))
                        Switch(
                            checked = doodleEnabled,
                            onCheckedChange = {
                                doodleEnabled = it
                                waPrefs.edit().putBoolean("doodle_enabled", it).apply()
                            },
                            colors = SwitchDefaults.colors(checkedTrackColor = ChatMateColors.Accent)
                        )
                    }
                    Text(
                        text = "Dimness (${(wallpaperDim * 100).toInt()}%)",
                        style = MaterialTheme.typography.labelSmall,
                        color = ChatMateColors.TextHint
                    )
                    Slider(
                        value = wallpaperDim,
                        onValueChange = {
                            wallpaperDim = it
                            waPrefs.edit().putFloat("wallpaper_dim", it).apply()
                        },
                        valueRange = 0f..0.65f,
                        colors = SliderDefaults.colors(
                            thumbColor = ChatMateColors.AccentBright,
                            activeTrackColor = ChatMateColors.Accent
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showWallpaperDialog = false }) {
                    Text("Done", color = ChatMateColors.AccentBright)
                }
            }
        )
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
    partnerPhotoBase64: String?,
    sameAsOlder: Boolean,
    sameAsNewer: Boolean,
    reaction: String?,
    isHighlighted: Boolean,
    isVoiceActive: Boolean,
    onVoiceToggle: () -> Unit,
    onDecryptVoiceFile: (ChatMessage) -> File?,
    onMediaClick: () -> Unit,
    onRetryClick: () -> Unit,
    onSwipeReply: () -> Unit,
    onDoubleTapHeart: () -> Unit,
    onJumpToReply: (String) -> Unit,
    onLongPressMine: () -> Unit,
    editedText: String? = null,
    onDecryptMediaFile: (ChatMessage) -> File? = { null }
) {
    val arrangement = if (message.isMine) Arrangement.End else Arrangement.Start
    val bubbleColor = if (message.isMine) ChatMateColors.SentBubble else ChatMateColors.ReceivedBubble
    val bubbleShape = remember(message.isMine, sameAsOlder, sameAsNewer) {
        if (message.isMine) {
            RoundedCornerShape(
                topStart = 20.dp,
                bottomStart = 20.dp,
                topEnd = if (sameAsOlder) 6.dp else 20.dp,
                bottomEnd = if (sameAsNewer) 6.dp else 20.dp
            )
        } else {
            RoundedCornerShape(
                topStart = if (sameAsOlder) 6.dp else 20.dp,
                bottomStart = if (sameAsNewer) 6.dp else 20.dp,
                topEnd = 20.dp,
                bottomEnd = 20.dp
            )
        }
    }

    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val offsetX = remember(message.id) { Animatable(0f) }
    var hapticFired by remember(message.id) { mutableStateOf(false) }
    var showHeartBurst by remember(message.id) { mutableStateOf(false) }
    val thresholdPx = with(density) { 54.dp.toPx() }
    val maxDragPx = with(density) { 78.dp.toPx() }

    LaunchedEffect(showHeartBurst) {
        if (showHeartBurst) {
            delay(650L)
            showHeartBurst = false
        }
    }

    val swipeProgress = (abs(offsetX.value) / thresholdPx).coerceIn(0f, 1f)

    val swipeModifier = if (!message.isDeleted) {
        Modifier.pointerInput(message.id, message.isMine) {
            detectHorizontalDragGestures(
                onDragStart = { hapticFired = false },
                onDragCancel = {
                    scope.launch {
                        offsetX.animateTo(
                            0f,
                            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
                        )
                    }
                },
                onDragEnd = {
                    val triggered = abs(offsetX.value) >= thresholdPx
                    scope.launch {
                        offsetX.animateTo(
                            0f,
                            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
                        )
                    }
                    if (triggered) {
                        onSwipeReply()
                    }
                },
                onHorizontalDrag = { _, dragAmount ->
                    val candidate = offsetX.value + dragAmount * 0.85f
                    val clamped = if (message.isMine) {
                        candidate.coerceIn(-maxDragPx, 0f)
                    } else {
                        candidate.coerceIn(0f, maxDragPx)
                    }
                    if (!hapticFired && abs(clamped) >= thresholdPx) {
                        hapticFired = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    } else if (hapticFired && abs(clamped) < thresholdPx * 0.85f) {
                        hapticFired = false
                    }
                    scope.launch { offsetX.snapTo(clamped) }
                }
            )
        }
    } else Modifier

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isHighlighted) {
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(ChatMateColors.Accent.copy(alpha = 0.14f))
                } else Modifier
            )
            .then(swipeModifier)
    ) {
        // Instagram-style reply arrow indicator revealed behind the bubble during swipe
        if (swipeProgress > 0.05f) {
            Box(
                modifier = Modifier
                    .align(if (message.isMine) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 10.dp)
                    .size(34.dp)
                    .scale(0.6f + 0.45f * swipeProgress)
                    .alpha(swipeProgress)
                    .clip(CircleShape)
                    .background(
                        if (swipeProgress >= 1f) ChatMateColors.Accent
                        else ChatMateColors.Surface
                    )
                    .border(1.dp, ChatMateColors.BorderSubtle, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Reply,
                    contentDescription = "Reply",
                    tint = ChatMateColors.TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) },
            horizontalArrangement = arrangement,
            verticalAlignment = Alignment.Bottom
        ) {
            Column(horizontalAlignment = if (message.isMine) Alignment.End else Alignment.Start) {
                // Quoted reply preview inside bubble (tap to jump to original message)
                message.replyTo?.let { replyRef ->
                    if (!message.isDeleted) {
                        Row(
                            modifier = Modifier
                                .widthIn(max = 250.dp)
                                .padding(bottom = 3.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(ChatMateColors.Surface)
                                .border(1.dp, ChatMateColors.Border, RoundedCornerShape(12.dp))
                                .clickable { onJumpToReply(replyRef.id) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(24.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(ChatMateColors.Accent)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = replyRef.senderName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = ChatMateColors.Accent,
                                    maxLines = 1
                                )
                                Text(
                                    text = replyRef.preview,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ChatMateColors.TextHint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Box(contentAlignment = Alignment.Center) {
                    if (message.isDeleted) {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 260.dp)
                                .clip(bubbleShape)
                                .background(ChatMateColors.Surface)
                                .border(1.dp, ChatMateColors.Border, bubbleShape)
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
                                        .widthIn(max = 285.dp)
                                        .then(
                                            if (message.isMine) {
                                                Modifier.shadow(
                                                    elevation = 10.dp,
                                                    shape = bubbleShape,
                                                    ambientColor = Color(0x554B48D6),
                                                    spotColor = Color(0x664B48D6)
                                                )
                                            } else Modifier
                                        )
                                        .clip(bubbleShape)
                                        .then(
                                            if (message.isMine) {
                                                Modifier.background(ChatMateColors.AccentGradient)
                                            } else {
                                                Modifier.background(ChatMateColors.ReceivedBubble)
                                            }
                                        )
                                        .combinedClickable(
                                            onClick = {},
                                            onDoubleClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                showHeartBurst = true
                                                onDoubleTapHeart()
                                            },
                                            onLongClick = onLongPressMine
                                        )
                                        .padding(start = 13.dp, end = 10.dp, top = 7.dp, bottom = 6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.Bottom,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = editedText ?: message.text,
                                            style = MaterialTheme.typography.bodyLarge.copy(
                                                fontSize = 14.5.sp,
                                                lineHeight = 20.sp
                                            ),
                                            color = if (message.isMine) ChatMateColors.SentText else ChatMateColors.TextPrimary,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            modifier = Modifier.padding(bottom = 1.dp)
                                        ) {
                                            if (editedText != null) {
                                                Text(
                                                    text = "Edited",
                                                    fontSize = 10.sp,
                                                    color = if (message.isMine) Color.White.copy(alpha = 0.72f) else ChatMateColors.TextHint
                                                )
                                            }
                                            Text(
                                                text = formatTime(message.timestamp),
                                                fontSize = 10.5.sp,
                                                color = if (message.isMine) Color.White.copy(alpha = 0.76f) else ChatMateColors.TextHint
                                            )
                                            if (message.isMine && !message.isDeleted) {
                                                when (message.status) {
                                                    MessageStatus.PENDING, MessageStatus.UPLOADING -> Icon(
                                                        Icons.Filled.Schedule,
                                                        contentDescription = "Pending",
                                                        tint = Color.White.copy(alpha = 0.72f),
                                                        modifier = Modifier
                                                            .size(12.dp)
                                                            .clickable(onClick = onRetryClick)
                                                    )
                                                    MessageStatus.SENT -> Icon(
                                                        Icons.Filled.Check,
                                                        contentDescription = "Sent",
                                                        tint = Color.White.copy(alpha = 0.80f),
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    MessageStatus.DELIVERED -> Icon(
                                                        Icons.Filled.DoneAll,
                                                        contentDescription = "Delivered",
                                                        tint = Color.White.copy(alpha = 0.80f),
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    MessageStatus.SEEN -> Icon(
                                                        Icons.Filled.DoneAll,
                                                        contentDescription = "Seen",
                                                        tint = ChatMateColors.TickBlue,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    MessageStatus.FAILED -> Icon(
                                                        Icons.Filled.ErrorOutline,
                                                        contentDescription = "Failed — tap to retry",
                                                        tint = Color(0xFFFFB4B4),
                                                        modifier = Modifier
                                                            .size(13.dp)
                                                            .clickable(onClick = onRetryClick)
                                                    )
                                                    MessageStatus.DELETED -> Unit
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            MessageType.PHOTO -> {
                                var fullBitmap by remember(message.id, message.hasLocalEncryptedMedia) {
                                    mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
                                }
                                LaunchedEffect(message.id, message.hasLocalEncryptedMedia) {
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        val file = runCatching { onDecryptMediaFile(message) }.getOrNull()
                                        if (file != null && file.exists()) {
                                            val bmp = runCatching {
                                                BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                                            }.getOrNull()
                                            if (bmp != null) fullBitmap = bmp
                                        }
                                    }
                                }
                                val thumbBitmap = remember(message.thumbnailBase64) {
                                    message.thumbnailBase64?.let { b64 ->
                                        runCatching {
                                            val bytes = Base64.decode(b64, Base64.NO_WRAP)
                                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                                        }.getOrNull()
                                    }
                                }
                                val displayBitmap = fullBitmap ?: thumbBitmap
                                Box(
                                    modifier = Modifier
                                        .widthIn(min = 200.dp, max = 276.dp)
                                        .heightIn(min = 140.dp, max = 420.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(ChatMateColors.ReceivedBubble)
                                        .combinedClickable(
                                            onClick = onMediaClick,
                                            onDoubleClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                showHeartBurst = true
                                                onDoubleTapHeart()
                                            },
                                            onLongClick = onLongPressMine
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (displayBitmap != null) {
                                        Image(
                                            bitmap = displayBitmap,
                                            contentDescription = "Photo",
                                            contentScale = ContentScale.FillWidth,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    } else {
                                        Text("Photo", color = ChatMateColors.TextHint, modifier = Modifier.padding(24.dp))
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
                                            onDoubleClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                showHeartBurst = true
                                                onDoubleTapHeart()
                                            },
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
                                            color = Color.White,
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
                                        .clip(bubbleShape)
                                        .background(bubbleColor)
                                        .combinedClickable(
                                            onClick = onMediaClick,
                                            onDoubleClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                showHeartBurst = true
                                                onDoubleTapHeart()
                                            },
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
                                            color = if (message.isMine) ChatMateColors.SentText else ChatMateColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = formatFileSize(message.sizeBytes),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (message.isMine) ChatMateColors.SentText else ChatMateColors.TextPrimary.copy(alpha = 0.78f)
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

                    // Double-tap heart burst animation
                    this@Column.AnimatedVisibility(
                        visible = showHeartBurst,
                        enter = scaleIn(
                            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
                        ) + fadeIn(tween(120)),
                        exit = scaleOut(tween(220)) + fadeOut(tween(220))
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = null,
                            tint = Color(0xFFFF3B6B),
                            modifier = Modifier.size(46.dp)
                        )
                    }
                }

                // Reaction pill badge tucked neatly under the bubble
                if (!reaction.isNullOrBlank() && !message.isDeleted) {
                    Box(
                        modifier = Modifier
                            .offset(y = (-6).dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(ChatMateColors.Surface)
                            .border(1.dp, ChatMateColors.BorderSubtle, RoundedCornerShape(999.dp))
                            .clickable { onLongPressMine() }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(text = reaction, fontSize = 13.sp)
                    }
                }

                // Timestamp + status row (TEXT messages show inline inside bubble unless FAILED)
                if ((message.type != MessageType.TEXT && (!sameAsNewer || message.status == MessageStatus.FAILED || message.status == MessageStatus.PENDING)) || message.status == MessageStatus.FAILED) {
                    Row(
                        modifier = Modifier.padding(top = if (!reaction.isNullOrBlank()) 0.dp else 3.dp, start = 4.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (editedText != null) {
                            Text(
                                text = "Edited",
                                style = MaterialTheme.typography.labelSmall,
                                color = ChatMateColors.TextHint
                            )
                        }
                        Text(
                            text = formatTime(message.timestamp),
                            style = MaterialTheme.typography.labelSmall,
                            color = ChatMateColors.TextHint
                        )
                        if (message.isMine && !message.isDeleted) {
                            when (message.status) {
                                MessageStatus.PENDING -> Icon(
                                    Icons.Filled.Schedule,
                                    contentDescription = "Pending — tap to retry",
                                    tint = ChatMateColors.TextHint,
                                    modifier = Modifier
                                        .size(13.dp)
                                        .clickable(onClick = onRetryClick)
                                )
                                MessageStatus.UPLOADING -> Icon(
                                    Icons.Filled.Schedule,
                                    contentDescription = "Uploading",
                                    tint = ChatMateColors.TextHint,
                                    modifier = Modifier.size(13.dp)
                                )
                                MessageStatus.SENT -> Icon(
                                    Icons.Filled.Check,
                                    contentDescription = "Sent",
                                    tint = Color(0xFF9FA3AD),
                                    modifier = Modifier.size(14.dp)
                                )
                                MessageStatus.DELIVERED -> Icon(
                                    Icons.Filled.DoneAll,
                                    contentDescription = "Delivered",
                                    tint = Color(0xFF9FA3AD),
                                    modifier = Modifier.size(14.dp)
                                )
                                MessageStatus.SEEN -> Icon(
                                    Icons.Filled.DoneAll,
                                    contentDescription = "Seen",
                                    tint = ChatMateColors.TickBlue,
                                    modifier = Modifier.size(14.dp)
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
    }
}

@Composable
private fun rememberShimmerBrush(): Brush {
    val transition = rememberInfiniteTransition(label = "chat_skeleton_shimmer")
    val x by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_x"
    )
    return Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.04f),
            Color.White.copy(alpha = 0.11f),
            Color.White.copy(alpha = 0.04f)
        ),
        start = Offset(x, 0f),
        end = Offset(x + 280f, 0f)
    )
}

@Composable
private fun ChatSkeletonList(modifier: Modifier = Modifier) {
    val brush = rememberShimmerBrush()
    val rows = remember {
        listOf(
            Triple(false, 180.dp, 38.dp),
            Triple(false, 120.dp, 36.dp),
            Triple(true, 165.dp, 38.dp),
            Triple(false, 220.dp, 54.dp),
            Triple(true, 130.dp, 36.dp),
            Triple(true, 195.dp, 42.dp),
            Triple(false, 150.dp, 38.dp)
        )
    }
    Column(
        modifier = modifier.padding(horizontal = 14.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom)
    ) {
        rows.forEachIndexed { idx, (mine, w, h) ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
                verticalAlignment = Alignment.Bottom
            ) {
                if (!mine) {
                    if (idx == 0 || idx == 3 || idx == 6) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(brush)
                        )
                    } else {
                        Spacer(modifier = Modifier.size(28.dp))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Box(
                    modifier = Modifier
                        .width(w)
                        .height(h)
                        .clip(
                            RoundedCornerShape(
                                topStart = 20.dp,
                                topEnd = 20.dp,
                                bottomStart = if (mine) 20.dp else 6.dp,
                                bottomEnd = if (mine) 6.dp else 20.dp
                            )
                        )
                        .background(brush)
                )
            }
        }
    }
}

@Composable
private fun ChatSkeletonOlderRow() {
    val brush = rememberShimmerBrush()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
            Box(
                modifier = Modifier
                    .width(150.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(brush)
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Box(
                modifier = Modifier
                    .width(120.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(brush)
            )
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
    val barHeights = remember(message.id) {
        val seed = message.id.hashCode()
        List(16) { idx ->
            val h = ((kotlin.math.abs(seed * 31 + idx * 17) % 24) + 8)
            h
        }
    }
    val waveTransition = rememberInfiniteTransition(label = "voice_wave")
    val wavePhase by waveTransition.animateFloat(
        initialValue = 0f,
        targetValue = 16f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "wave_phase"
    )
    var isPlaying by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf(1f) }
    var activePlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(isActive, message.id) {
        var player: MediaPlayer? = null
        if (isActive) {
            val file = onDecryptVoiceFile(message)
            if (file != null) {
                runCatching {
                    player = MediaPlayer().apply {
                        setDataSource(file.absolutePath)
                        prepare()
                        playbackParams = playbackParams.setSpeed(speed)
                        setOnCompletionListener {
                            isPlaying = false
                            onToggle()
                        }
                        start()
                    }
                    activePlayer = player
                    isPlaying = true
                }
            }
        } else {
            isPlaying = false
            activePlayer = null
        }
        onDispose {
            runCatching {
                player?.stop()
                player?.release()
            }
            activePlayer = null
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
            horizontalArrangement = Arrangement.spacedBy(2.5.dp),
            modifier = Modifier.weight(1f)
        ) {
            barHeights.forEachIndexed { idx, h ->
                val pulse = if (isPlaying) {
                    val d = kotlin.math.abs(wavePhase - idx).coerceAtMost(4f)
                    (1f - d * 0.14f).coerceIn(0.45f, 1.15f)
                } else 1f
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .height((h * pulse).coerceIn(6f, 34f).dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            ChatMateColors.TextPrimary.copy(
                                alpha = if (isPlaying) (if (idx <= wavePhase) 1f else 0.45f) else 0.78f
                            )
                        )
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = formatDuration(message.durationMs),
            style = MaterialTheme.typography.labelSmall,
            color = ChatMateColors.TextPrimary.copy(alpha = 0.85f)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = when (speed) {
                1.5f -> "1.5x"
                2f -> "2x"
                else -> "1x"
            },
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = ChatMateColors.TextPrimary,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White.copy(alpha = 0.16f))
                .clickable {
                    val next = when (speed) {
                        1f -> 1.5f
                        1.5f -> 2f
                        else -> 1f
                    }
                    speed = next
                    runCatching {
                        activePlayer?.let { p ->
                            p.playbackParams = p.playbackParams.setSpeed(next)
                        }
                    }
                }
                .padding(horizontal = 6.dp, vertical = 2.dp)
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
    emojiOpen: Boolean,
    attachMenuOpen: Boolean,
    onToggleEmoji: () -> Unit,
    onToggleAttachMenu: () -> Unit,
    onDismissAttachMenu: () -> Unit,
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
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(Color(0xFF222429))
            .padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Camera button (Instagram-style blue/accent circle on the left)
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(Color(0xFF4A5DF9))
                .clickable(onClick = onCameraClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.CameraAlt,
                contentDescription = "Camera",
                tint = ChatMateColors.TextPrimary,
                modifier = Modifier.size(21.dp)
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (draft.isEmpty()) {
                Text(
                    text = "Message...",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color(0xFF9FA3AD)
                )
            }
            BasicTextField(
                value = draft,
                onValueChange = onDraftChanged,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = ChatMateColors.TextPrimary),
                cursorBrush = SolidColor(Color(0xFF4A5DF9)),
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (draft.isNotBlank()) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF4A5DF9))
                    .clickable(onClick = onSendClick)
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Send",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White
                )
            }
        } else {
            IconButton(onClick = onMicClick, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Filled.Mic,
                    contentDescription = "Record voice",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            IconButton(onClick = onGalleryClick, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Image,
                    contentDescription = "Gallery",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            IconButton(onClick = onToggleEmoji, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Filled.SentimentSatisfiedAlt,
                    contentDescription = "Emoji",
                    tint = if (emojiOpen) Color(0xFF4A5DF9) else Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Box {
                IconButton(onClick = onToggleAttachMenu, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "Attach",
                        tint = if (attachMenuOpen) Color(0xFF4A5DF9) else Color.White,
                        modifier = Modifier
                            .size(23.dp)
                            .border(1.6.dp, if (attachMenuOpen) Color(0xFF4A5DF9) else Color.White, CircleShape)
                            .padding(2.dp)
                    )
                }
                DropdownMenu(
                    expanded = attachMenuOpen,
                    onDismissRequest = onDismissAttachMenu,
                    modifier = Modifier.background(Color(0xFF26282E))
                ) {
                    DropdownMenuItem(
                        text = { Text("Photo / Video", color = ChatMateColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.Image, contentDescription = null, tint = Color(0xFF4A5DF9)) },
                        onClick = onGalleryClick
                    )
                    DropdownMenuItem(
                        text = { Text("File / Document", color = ChatMateColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null, tint = ChatMateColors.Online) },
                        onClick = onAttachClick
                    )
                    DropdownMenuItem(
                        text = { Text("Camera", color = ChatMateColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.Filled.Videocam, contentDescription = null, tint = ChatMateColors.TextPrimary) },
                        onClick = {
                            onDismissAttachMenu()
                            onCameraClick()
                        }
                    )
                }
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

@Composable
private fun InstagramMenuItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Normal
            ),
            color = Color.White
        )
    }
}

private fun formatTime(millis: Long): String {
    val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
    return fmt.format(Date(millis))
}

private fun formatDateSeparator(millis: Long): String {
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = millis }
    return when {
        now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR) ->
            "TODAY ${formatTime(millis)}".uppercase(Locale.getDefault())
        now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR) == 1 ->
            "YESTERDAY ${formatTime(millis)}".uppercase(Locale.getDefault())
        else -> SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
            .format(Date(millis))
            .uppercase(Locale.getDefault())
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

/**
 * Renders the exact same subtle WhatsApp-style tiled doodle wallpaper as the Web UI
 * (pin/heart, smiley, camera, paper plane, star) at crisp vector sharpness.
 */
@Composable
private fun DoodleWallpaperBackground(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val tileSize = 132.dp.toPx()
        val s = tileSize / 120f
        val stroke = Stroke(width = 1.4f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val color = Color(0xFF8696A0).copy(alpha = 0.065f)

        val pinPath = Path().apply {
            moveTo(16f * s, 24f * s)
            cubicTo(16f * s, 19f * s, 20f * s, 15f * s, 25f * s, 15f * s)
            cubicTo(30f * s, 15f * s, 34f * s, 19f * s, 34f * s, 24f * s)
            cubicTo(34f * s, 28f * s, 30f * s, 32f * s, 25f * s, 36f * s)
            cubicTo(20f * s, 32f * s, 16f * s, 28f * s, 16f * s, 24f * s)
            close()
        }
        val smilePath = Path().apply {
            moveTo(82f * s, 27f * s)
            quadraticTo(86f * s, 30f * s, 90f * s, 27f * s)
        }
        val camTopPath = Path().apply {
            moveTo(22f * s, 74f * s)
            lineTo(25f * s, 70f * s)
            lineTo(35f * s, 70f * s)
            lineTo(38f * s, 74f * s)
        }
        val planePath = Path().apply {
            moveTo(78f * s, 76f * s)
            lineTo(96f * s, 84f * s)
            lineTo(78f * s, 92f * s)
            lineTo(82f * s, 84f * s)
            close()
        }
        val starPath = Path().apply {
            moveTo(56f * s, 50f * s)
            lineTo(59f * s, 56f * s)
            lineTo(65f * s, 57f * s)
            lineTo(61f * s, 61f * s)
            lineTo(62f * s, 67f * s)
            lineTo(56f * s, 64f * s)
            lineTo(50f * s, 67f * s)
            lineTo(51f * s, 61f * s)
            lineTo(47f * s, 57f * s)
            lineTo(53f * s, 56f * s)
            close()
        }

        val cols = (size.width / tileSize).toInt() + 1
        val rows = (size.height / tileSize).toInt() + 1
        for (r in 0..rows) {
            for (c in 0..cols) {
                val ox = c * tileSize
                val oy = r * tileSize
                withTransform({ translate(left = ox, top = oy) }) {
                    drawPath(pinPath, color, style = stroke)
                    drawCircle(color, radius = 9f * s, center = Offset(86f * s, 24f * s), style = stroke)
                    drawCircle(color, radius = 0.9f * s, center = Offset(82.5f * s, 22f * s))
                    drawCircle(color, radius = 0.9f * s, center = Offset(89.5f * s, 22f * s))
                    drawPath(smilePath, color, style = stroke)
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(18f * s, 74f * s),
                        size = Size(24f * s, 18f * s),
                        cornerRadius = CornerRadius(4f * s, 4f * s),
                        style = stroke
                    )
                    drawPath(camTopPath, color, style = stroke)
                    drawCircle(color, radius = 4f * s, center = Offset(30f * s, 83f * s), style = stroke)
                    drawPath(planePath, color, style = stroke)
                    drawPath(starPath, color, style = stroke)
                }
            }
        }
    }
}
