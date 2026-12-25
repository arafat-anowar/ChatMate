package com.veylco.chatmate.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.veylco.chatmate.data.model.ChatMessage
import com.veylco.chatmate.data.model.MessageType
import com.veylco.chatmate.ui.theme.ChatMateColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class GalleryTab(val label: String) {
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    VOICE("Voice"),
    DOCS("Docs"),
    LINKS("Links")
}

private data class ExtractedLink(
    val url: String,
    val timestamp: Long,
    val isMine: Boolean
)

@Composable
fun MediaGalleryScreen(
    partnerName: String,
    mediaMessages: List<ChatMessage>,
    linkSourceMessages: List<ChatMessage>,
    isLoading: Boolean,
    onBack: () -> Unit,
    onOpenMedia: (ChatMessage) -> Unit,
    onDecryptVoiceFile: (ChatMessage) -> File?
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    var activeTab by remember { mutableStateOf(GalleryTab.PHOTOS) }
    var playingVoiceId by remember { mutableStateOf<String?>(null) }

    val photos = remember(mediaMessages) { mediaMessages.filter { it.type == MessageType.PHOTO } }
    val videos = remember(mediaMessages) { mediaMessages.filter { it.type == MessageType.VIDEO } }
    val voices = remember(mediaMessages) { mediaMessages.filter { it.type == MessageType.VOICE } }
    val docs = remember(mediaMessages) { mediaMessages.filter { it.type == MessageType.FILE } }
    val links = remember(linkSourceMessages) {
        val regex = Regex("https?://[^\\s<>\"{}|\\\\^`\\[\\]]+", RegexOption.IGNORE_CASE)
        buildList {
            for (m in linkSourceMessages) {
                regex.findAll(m.text).forEach { match ->
                    add(ExtractedLink(match.value, m.timestamp, m.isMine))
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ChatMateColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ChatMateColors.SurfaceGlass)
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = ChatMateColors.TextPrimary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Media, videos & voice",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = ChatMateColors.TextPrimary
                )
                Text(
                    text = partnerName,
                    style = MaterialTheme.typography.labelSmall,
                    color = ChatMateColors.TextHint
                )
            }
        }

        // WhatsApp-style category tabs
        ScrollableTabRow(
            selectedTabIndex = activeTab.ordinal,
            containerColor = ChatMateColors.Surface,
            contentColor = ChatMateColors.Accent,
            edgePadding = 12.dp,
            indicator = { positions ->
                TabRowDefaults.SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(positions[activeTab.ordinal]),
                    color = ChatMateColors.Accent,
                    height = 3.dp
                )
            },
            divider = { HorizontalDivider(color = ChatMateColors.BorderSubtle) }
        ) {
            GalleryTab.entries.forEach { tab ->
                val count = when (tab) {
                    GalleryTab.PHOTOS -> photos.size
                    GalleryTab.VIDEOS -> videos.size
                    GalleryTab.VOICE -> voices.size
                    GalleryTab.DOCS -> docs.size
                    GalleryTab.LINKS -> links.size
                }
                Tab(
                    selected = activeTab == tab,
                    onClick = {
                        playingVoiceId = null
                        activeTab = tab
                    },
                    text = {
                        Text(
                            text = "${tab.label} ($count)",
                            color = if (activeTab == tab) ChatMateColors.AccentBright else ChatMateColors.TextHint,
                            fontWeight = if (activeTab == tab) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 13.sp
                        )
                    }
                )
            }
        }

        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = ChatMateColors.Accent)
            }
        } else {
            when (activeTab) {
                GalleryTab.PHOTOS -> {
                    if (photos.isEmpty()) {
                        GalleryEmptyState(Icons.Filled.Image, "No photos yet")
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            contentPadding = PaddingValues(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(photos, key = { it.id }) { msg ->
                                GalleryThumbTile(msg = msg, isVideo = false, onClick = { onOpenMedia(msg) })
                            }
                        }
                    }
                }

                GalleryTab.VIDEOS -> {
                    if (videos.isEmpty()) {
                        GalleryEmptyState(Icons.Filled.Videocam, "No videos yet")
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            contentPadding = PaddingValues(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(videos, key = { it.id }) { msg ->
                                GalleryThumbTile(msg = msg, isVideo = true, onClick = { onOpenMedia(msg) })
                            }
                        }
                    }
                }

                GalleryTab.VOICE -> {
                    if (voices.isEmpty()) {
                        GalleryEmptyState(Icons.Filled.Mic, "No voice messages yet")
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(voices, key = { it.id }) { msg ->
                                GalleryVoiceRow(
                                    msg = msg,
                                    partnerName = partnerName,
                                    isActive = playingVoiceId == msg.id,
                                    onToggle = {
                                        playingVoiceId = if (playingVoiceId == msg.id) null else msg.id
                                    },
                                    onDecryptVoiceFile = onDecryptVoiceFile
                                )
                            }
                        }
                    }
                }

                GalleryTab.DOCS -> {
                    if (docs.isEmpty()) {
                        GalleryEmptyState(Icons.Filled.Description, "No documents yet")
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(docs, key = { it.id }) { msg ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(ChatMateColors.Surface)
                                        .border(1.dp, ChatMateColors.BorderSubtle, RoundedCornerShape(14.dp))
                                        .clickable { onOpenMedia(msg) }
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(ChatMateColors.Accent.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.Description,
                                            contentDescription = null,
                                            tint = ChatMateColors.AccentBright,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = msg.fileName ?: "Document",
                                            color = ChatMateColors.TextPrimary,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${formatBytesShort(msg.sizeBytes)} · ${formatDateShort(msg.timestamp)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ChatMateColors.TextHint
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                GalleryTab.LINKS -> {
                    if (links.isEmpty()) {
                        GalleryEmptyState(Icons.Filled.Link, "No links shared yet")
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(links) { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(ChatMateColors.Surface)
                                        .border(1.dp, ChatMateColors.BorderSubtle, RoundedCornerShape(14.dp))
                                        .clickable {
                                            val safeUri: Uri = item.url.toUri()
                                            if (safeUri.scheme == "https" || safeUri.scheme == "http") {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, safeUri).apply {
                                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Filled.Link,
                                        contentDescription = null,
                                        tint = ChatMateColors.AccentBright,
                                        modifier = Modifier.size(19.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.url,
                                            color = ChatMateColors.AccentBright,
                                            fontSize = 13.5.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${if (item.isMine) "You" else partnerName} · ${formatDateShort(item.timestamp)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ChatMateColors.TextHint
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        Icons.Filled.OpenInNew,
                                        contentDescription = null,
                                        tint = ChatMateColors.TextHint,
                                        modifier = Modifier.size(16.dp)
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

@Composable
private fun GalleryThumbTile(
    msg: ChatMessage,
    isVideo: Boolean,
    onClick: () -> Unit
) {
    val bmp = remember(msg.thumbnailBase64) {
        msg.thumbnailBase64?.takeIf { it.isNotBlank() }?.let { b64 ->
            runCatching {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(ChatMateColors.Surface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = msg.fileName ?: "Media",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = if (isVideo) Icons.Filled.Videocam else Icons.Filled.Image,
                contentDescription = null,
                tint = ChatMateColors.TextHint,
                modifier = Modifier.size(28.dp)
            )
        }
        if (isVideo) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            if (msg.durationMs > 0L) {
                Text(
                    text = formatDurShort(msg.durationMs),
                    color = Color.White,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
private fun GalleryVoiceRow(
    msg: ChatMessage,
    partnerName: String,
    isActive: Boolean,
    onToggle: () -> Unit,
    onDecryptVoiceFile: (ChatMessage) -> File?
) {
    var speed by remember { mutableStateOf(1f) }
    var activePlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(isActive, msg.id) {
        var player: MediaPlayer? = null
        if (isActive) {
            val file = onDecryptVoiceFile(msg)
            if (file != null) {
                runCatching {
                    player = MediaPlayer().apply {
                        setDataSource(file.absolutePath)
                        prepare()
                        playbackParams = playbackParams.setSpeed(speed)
                        setOnCompletionListener { onToggle() }
                        start()
                    }
                    activePlayer = player
                }
            }
        } else {
            activePlayer = null
        }
        onDispose {
            runCatching {
                player?.stop()
                player?.release()
            }
            activePlayer = null
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ChatMateColors.Surface)
            .border(1.dp, ChatMateColors.BorderSubtle, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(ChatMateColors.AccentGradient)
                .clickable(onClick = onToggle),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isActive) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (isActive) "Pause" else "Play",
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (msg.isMine) "You · Voice message" else "$partnerName · Voice message",
                color = ChatMateColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "${formatDurShort(msg.durationMs)} · ${formatDateShort(msg.timestamp)}",
                style = MaterialTheme.typography.labelSmall,
                color = ChatMateColors.TextHint
            )
        }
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
                .background(ChatMateColors.BackgroundElevated)
                .clickable {
                    val next = when (speed) {
                        1f -> 1.5f
                        1.5f -> 2f
                        else -> 1f
                    }
                    speed = next
                    runCatching {
                        activePlayer?.let { p -> p.playbackParams = p.playbackParams.setSpeed(next) }
                    }
                }
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun GalleryEmptyState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = null, tint = ChatMateColors.TextHint, modifier = Modifier.size(38.dp))
            Text(label, color = ChatMateColors.TextHint, fontSize = 14.sp)
        }
    }
}

private fun formatDurShort(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(totalSec / 60L, totalSec % 60L)
}

private fun formatBytesShort(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}

private fun formatDateShort(ts: Long): String =
    SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(ts))
