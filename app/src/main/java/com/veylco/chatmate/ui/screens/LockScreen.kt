package com.veylco.chatmate.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veylco.chatmate.R
import com.veylco.chatmate.ui.theme.ChatMateColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun LockScreen(
    lockEpoch: Long,
    fingerprintEnabled: Boolean,
    pinEnabled: Boolean,
    pinLength: Int,
    errorMessage: String?,
    onRequestFingerprint: () -> Unit,
    onSubmitPin: (String) -> Boolean
) {
    var showPinPad by remember(lockEpoch, fingerprintEnabled, pinEnabled) {
        mutableStateOf(pinEnabled && !fingerprintEnabled)
    }

    val shuffledDigits = remember(lockEpoch) {
        (0..9).toList().shuffled()
    }

    var enteredPin by remember(lockEpoch) { mutableStateOf("") }
    var pinError by remember(lockEpoch) { mutableStateOf<String?>(null) }
    val shakeOffset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(lockEpoch, fingerprintEnabled) {
        if (fingerprintEnabled && !showPinPad) {
            onRequestFingerprint()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0x3D524FE2), Color.Transparent),
                    center = Offset(540f, 400f),
                    radius = 900f
                )
            )
            .background(ChatMateColors.Background.copy(alpha = 0.78f))
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(ChatMateColors.SurfaceGlass)
                .border(1.dp, ChatMateColors.BorderSubtle, RoundedCornerShape(26.dp))
                .padding(horizontal = 22.dp, vertical = 30.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .shadow(14.dp, CircleShape, ambientColor = ChatMateColors.Accent, spotColor = ChatMateColors.Accent)
                    .clip(CircleShape)
                    .background(ChatMateColors.AccentGradient),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (showPinPad) Icons.Outlined.Lock else Icons.Outlined.FavoriteBorder,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.lock_title),
                style = MaterialTheme.typography.titleLarge,
                color = ChatMateColors.TextPrimary
            )

            if (showPinPad && pinEnabled) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .border(1.dp, ChatMateColors.BorderSubtle, RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shuffle,
                        contentDescription = null,
                        tint = ChatMateColors.AccentBright,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "$pinLength-digit randomized keypad",
                        fontSize = 11.5.sp,
                        color = ChatMateColors.TextHint
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
                ) {
                    repeat(pinLength) { index ->
                        val filled = index < enteredPin.length
                        Box(
                            modifier = Modifier
                                .size(if (filled) 16.dp else 15.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        pinError != null -> ChatMateColors.Danger
                                        filled -> ChatMateColors.AccentBright
                                        else -> Color.White.copy(alpha = 0.08f)
                                    }
                                )
                                .border(
                                    1.5.dp,
                                    when {
                                        pinError != null -> ChatMateColors.Danger
                                        filled -> ChatMateColors.AccentBright
                                        else -> ChatMateColors.Border
                                    },
                                    CircleShape
                                )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = pinError.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = ChatMateColors.Danger,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.height(18.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))

                val rows = listOf(
                    shuffledDigits.subList(0, 3),
                    shuffledDigits.subList(3, 6),
                    shuffledDigits.subList(6, 9)
                )
                val lastDigit = shuffledDigits[9]

                val onDigitTap: (Int) -> Unit = { digit ->
                    if (enteredPin.length < pinLength) {
                        pinError = null
                        val next = enteredPin + digit
                        enteredPin = next
                        if (next.length == pinLength) {
                            val ok = onSubmitPin(next)
                            if (!ok) {
                                pinError = "Wrong PIN. Try again."
                                scope.launch {
                                    listOf(-18f, 18f, -12f, 12f, -6f, 0f).forEach { target ->
                                        shakeOffset.animateTo(target, tween(45))
                                    }
                                    enteredPin = ""
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    rows.forEach { rowDigits ->
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            rowDigits.forEach { digit ->
                                PinKeyButton(label = digit.toString(), onClick = { onDigitTap(digit) })
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        if (fingerprintEnabled) {
                            Box(
                                modifier = Modifier
                                    .size(70.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.05f))
                                    .border(1.dp, ChatMateColors.BorderSubtle, CircleShape)
                                    .clickable(onClick = onRequestFingerprint),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Fingerprint,
                                    contentDescription = "Use fingerprint",
                                    tint = ChatMateColors.AccentBright,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.size(70.dp))
                        }

                        PinKeyButton(label = lastDigit.toString(), onClick = { onDigitTap(lastDigit) })

                        Box(
                            modifier = Modifier
                                .size(70.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.05f))
                                .border(1.dp, ChatMateColors.BorderSubtle, CircleShape)
                                .clickable {
                                    if (enteredPin.isNotEmpty()) {
                                        enteredPin = enteredPin.dropLast(1)
                                        pinError = null
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Backspace,
                                contentDescription = "Delete digit",
                                tint = ChatMateColors.TextPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(36.dp))

                Box(
                    modifier = Modifier
                        .size(108.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.05f))
                        .border(1.5.dp, ChatMateColors.Border, CircleShape)
                        .clickable(onClick = onRequestFingerprint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Fingerprint,
                        contentDescription = stringResource(R.string.lock_hint),
                        tint = ChatMateColors.AccentBright,
                        modifier = Modifier.size(54.dp)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = stringResource(R.string.lock_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = ChatMateColors.TextHint,
                    textAlign = TextAlign.Center
                )

                if (pinEnabled) {
                    Spacer(modifier = Modifier.height(22.dp))
                    TextButton(
                        onClick = { showPinPad = true },
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(1.dp, ChatMateColors.BorderSubtle, RoundedCornerShape(999.dp))
                            .padding(horizontal = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = ChatMateColors.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "Use PIN instead", color = ChatMateColors.TextPrimary)
                    }
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = ChatMateColors.Danger,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun PinKeyButton(
    label: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(70.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, ChatMateColors.BorderSubtle, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 25.sp,
            fontWeight = FontWeight.Medium,
            color = ChatMateColors.TextPrimary
        )
    }
}
