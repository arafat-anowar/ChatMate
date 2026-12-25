package com.veylco.chatmate.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veylco.chatmate.ui.theme.ChatMateColors
import kotlinx.coroutines.delay

/**
 * Convincing disguised Screen Recorder screen shown when triple-tapping the LockScreen header.
 * Triple-tap the "Screen Recorder" title to return to the real PIN lock screen.
 */
@Composable
fun DecoyScreenRecorderScreen(onExitDecoy: () -> Unit) {
    var recording by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableIntStateOf(0) }
    var selectedRes by remember { mutableStateOf("1080p") }
    var selectedFps by remember { mutableStateOf("60 fps") }
    var audioOn by remember { mutableStateOf(true) }

    var tapCount by remember { mutableIntStateOf(0) }
    var lastTapMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(recording) {
        if (recording) {
            elapsedSec = 0
            while (recording) {
                delay(1000L)
                elapsedSec += 1
            }
        }
    }

    val mm = elapsedSec / 60
    val ss = elapsedSec % 60
    val timerText = "%02d:%02d".format(mm, ss)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A10))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    val now = System.currentTimeMillis()
                    if (now - lastTapMs < 550L) {
                        tapCount += 1
                    } else {
                        tapCount = 1
                    }
                    lastTapMs = now
                    if (tapCount >= 3) {
                        tapCount = 0
                        onExitDecoy()
                    }
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ChatMateColors.AccentGradient),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Videocam, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Screen Recorder",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = ChatMateColors.TextPrimary
            )
        }

        Spacer(modifier = Modifier.height(28.dp))

        // Settings pills
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            listOf("720p", "1080p", "1440p").forEach { res ->
                val active = selectedRes == res
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) ChatMateColors.Accent.copy(alpha = 0.24f) else Color(0xFF15151E))
                        .border(
                            1.dp,
                            if (active) ChatMateColors.AccentBright.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.06f),
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { selectedRes = res }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(res, color = if (active) ChatMateColors.AccentBright else ChatMateColors.TextSecondary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            listOf("30 fps", "60 fps").forEach { fps ->
                val active = selectedFps == fps
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) ChatMateColors.Accent.copy(alpha = 0.24f) else Color(0xFF15151E))
                        .border(
                            1.dp,
                            if (active) ChatMateColors.AccentBright.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.06f),
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { selectedFps = fps }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(fps, color = if (active) ChatMateColors.AccentBright else ChatMateColors.TextSecondary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (audioOn) ChatMateColors.Accent.copy(alpha = 0.24f) else Color(0xFF15151E))
                    .border(
                        1.dp,
                        if (audioOn) ChatMateColors.AccentBright.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.06f),
                        RoundedCornerShape(12.dp)
                    )
                    .clickable { audioOn = !audioOn }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.Mic, null, tint = if (audioOn) ChatMateColors.AccentBright else ChatMateColors.TextHint, modifier = Modifier.size(16.dp))
                    Text(if (audioOn) "Mic On" else "Muted", color = if (audioOn) ChatMateColors.AccentBright else ChatMateColors.TextHint, fontSize = 13.sp)
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Record status timer & big button
        Text(
            text = if (recording) "Recording · $timerText" else "Ready to record",
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = if (recording) ChatMateColors.AccentBright else ChatMateColors.TextHint
        )

        Spacer(modifier = Modifier.height(22.dp))

        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(if (recording) Color(0xFFFF4B5C).copy(alpha = 0.22f) else ChatMateColors.Accent.copy(alpha = 0.22f))
                .border(2.dp, if (recording) Color(0xFFFF4B5C) else ChatMateColors.AccentBright, CircleShape)
                .clickable { recording = !recording },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (recording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                contentDescription = if (recording) "Stop" else "Record",
                tint = if (recording) Color(0xFFFF4B5C) else ChatMateColors.AccentBright,
                modifier = Modifier.size(40.dp)
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF14141C))
                .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(16.dp))
                .padding(18.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No screen recordings yet",
                fontSize = 13.5.sp,
                color = ChatMateColors.TextHint
            )
        }
    }
}
