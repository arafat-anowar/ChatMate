package com.veylco.chatmate.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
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
    var showDecoy by remember(lockEpoch) { mutableStateOf(false) }
    var headerTapCount by remember(lockEpoch) { mutableStateOf(0) }
    var lastHeaderTapMs by remember(lockEpoch) { mutableStateOf(0L) }

    if (showDecoy) {
        DecoyScreenRecorderScreen(onExitDecoy = { showDecoy = false })
        return
    }

    var enteredPin by remember(lockEpoch) { mutableStateOf("") }
    var pinError by remember(lockEpoch) { mutableStateOf<String?>(null) }
    val shakeOffset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(lockEpoch, fingerprintEnabled) {
        if (fingerprintEnabled && !showPinPad) {
            onRequestFingerprint()
        }
    }

    val verifyPin: (String) -> Unit = { candidate ->
        if (candidate.isNotEmpty()) {
            val ok = onSubmitPin(candidate)
            if (!ok) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                pinError = "Wrong PIN. Try again."
                scope.launch {
                    listOf(-18f, 18f, -12f, 12f, -6f, 0f).forEach { target ->
                        shakeOffset.animateTo(target, tween(42))
                    }
                    enteredPin = ""
                }
            }
        }
    }

    val onDigitTap: (Int) -> Unit = { digit ->
        if (enteredPin.length < pinLength) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            pinError = null
            val next = enteredPin + digit
            enteredPin = next
            if (next.length == pinLength) {
                verifyPin(next)
            }
        }
    }

    // Dimmed top area with subtle theme glow, bottom-aligned One UI style sheet
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0A0A12),
                        Color(0xFF101020),
                        Color(0xFF050508)
                    )
                )
            )
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0x33665EE9), Color.Transparent),
                    center = Offset(540f, 360f),
                    radius = 780f
                )
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        // One UI-style rounded bottom sheet
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                .background(Color(0xFF14141C))
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.14f), Color.Transparent)
                    ),
                    shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
                )
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 22.dp)
        ) {
            // Subtle sheet handle pill
            Box(
                modifier = Modifier
                    .width(38.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.16f))
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Small app icon + app name row (triple-tap opens stealth decoy Screen Recorder)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    val now = System.currentTimeMillis()
                    headerTapCount = if (now - lastHeaderTapMs < 550L) headerTapCount + 1 else 1
                    lastHeaderTapMs = now
                    if (headerTapCount >= 3) {
                        headerTapCount = 0
                        showDecoy = true
                    }
                }
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_foreground_img),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(6.dp))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = ChatMateColors.TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Verify your identity",
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = ChatMateColors.TextPrimary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = if (showPinPad && pinEnabled) {
                    "Enter your current PIN"
                } else {
                    stringResource(R.string.lock_hint)
                },
                fontSize = 13.5.sp,
                color = ChatMateColors.TextHint,
                textAlign = TextAlign.Center
            )

            if (showPinPad && pinEnabled) {
                Spacer(modifier = Modifier.height(22.dp))

                // PIN dot indicators
                Row(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
                ) {
                    repeat(pinLength) { index ->
                        val filled = index < enteredPin.length
                        val dotSize by animateDpAsState(
                            targetValue = if (filled) 15.dp else 13.dp,
                            animationSpec = tween(140),
                            label = "pinDot"
                        )
                        Box(
                            modifier = Modifier
                                .size(dotSize)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        pinError != null -> ChatMateColors.Danger
                                        filled -> ChatMateColors.AccentBright
                                        else -> Color.White.copy(alpha = 0.08f)
                                    }
                                )
                                .border(
                                    1.4.dp,
                                    when {
                                        pinError != null -> ChatMateColors.Danger
                                        filled -> ChatMateColors.AccentBright
                                        else -> Color.White.copy(alpha = 0.25f)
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

                Spacer(modifier = Modifier.height(10.dp))

                // Standard One UI 3×4 keypad with subtle T9 letters
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OneUiPinKey(digit = "1", letters = "", onClick = { onDigitTap(1) })
                        OneUiPinKey(digit = "2", letters = "ABC", onClick = { onDigitTap(2) })
                        OneUiPinKey(digit = "3", letters = "DEF", onClick = { onDigitTap(3) })
                    }
                    Row(
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OneUiPinKey(digit = "4", letters = "GHI", onClick = { onDigitTap(4) })
                        OneUiPinKey(digit = "5", letters = "JKL", onClick = { onDigitTap(5) })
                        OneUiPinKey(digit = "6", letters = "MNO", onClick = { onDigitTap(6) })
                    }
                    Row(
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OneUiPinKey(digit = "7", letters = "PQRS", onClick = { onDigitTap(7) })
                        OneUiPinKey(digit = "8", letters = "TUV", onClick = { onDigitTap(8) })
                        OneUiPinKey(digit = "9", letters = "WXYZ", onClick = { onDigitTap(9) })
                    }
                    Row(
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        // Bottom-left: Fingerprint if enabled, else Backspace
                        Box(
                            modifier = Modifier
                                .size(width = 86.dp, height = 60.dp)
                                .clip(RoundedCornerShape(30.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .clickable {
                                    if (fingerprintEnabled) {
                                        onRequestFingerprint()
                                    } else if (enteredPin.isNotEmpty()) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        enteredPin = enteredPin.dropLast(1)
                                        pinError = null
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (fingerprintEnabled) {
                                Icon(
                                    imageVector = Icons.Outlined.Fingerprint,
                                    contentDescription = "Use fingerprint",
                                    tint = ChatMateColors.AccentBright,
                                    modifier = Modifier.size(26.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Backspace,
                                    contentDescription = "Delete digit",
                                    tint = ChatMateColors.TextPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        OneUiPinKey(digit = "0", letters = "", onClick = { onDigitTap(0) })

                        // Bottom-right: Backspace when fingerprint occupies left, else OK
                        Box(
                            modifier = Modifier
                                .size(width = 86.dp, height = 60.dp)
                                .clip(RoundedCornerShape(30.dp))
                                .background(
                                    if (!fingerprintEnabled && enteredPin.isNotEmpty())
                                        ChatMateColors.Accent.copy(alpha = 0.24f)
                                    else
                                        Color.White.copy(alpha = 0.05f)
                                )
                                .clickable {
                                    if (fingerprintEnabled) {
                                        if (enteredPin.isNotEmpty()) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            enteredPin = enteredPin.dropLast(1)
                                            pinError = null
                                        }
                                    } else {
                                        verifyPin(enteredPin)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (fingerprintEnabled) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Backspace,
                                    contentDescription = "Delete digit",
                                    tint = ChatMateColors.TextPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            } else {
                                Text(
                                    text = "OK",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (enteredPin.isNotEmpty()) ChatMateColors.AccentBright else ChatMateColors.TextHint
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
            } else {
                Spacer(modifier = Modifier.height(28.dp))

                Box(
                    modifier = Modifier
                        .size(92.dp)
                        .clip(CircleShape)
                        .background(ChatMateColors.Accent.copy(alpha = 0.14f))
                        .border(1.5.dp, ChatMateColors.AccentBright.copy(alpha = 0.55f), CircleShape)
                        .clickable(onClick = onRequestFingerprint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Fingerprint,
                        contentDescription = stringResource(R.string.lock_hint),
                        tint = ChatMateColors.AccentBright,
                        modifier = Modifier.size(48.dp)
                    )
                }

                if (pinEnabled) {
                    Spacer(modifier = Modifier.height(24.dp))
                    TextButton(
                        onClick = { showPinPad = true },
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(1.dp, ChatMateColors.BorderSubtle, RoundedCornerShape(999.dp))
                            .padding(horizontal = 14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = ChatMateColors.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Use PIN instead",
                            color = ChatMateColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))
            }

            if (!errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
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
private fun OneUiPinKey(
    digit: String,
    letters: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(width = 86.dp, height = 60.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = digit,
                fontSize = 24.sp,
                fontWeight = FontWeight.Medium,
                color = ChatMateColors.TextPrimary,
                lineHeight = 25.sp
            )
            if (letters.isNotEmpty()) {
                Text(
                    text = letters,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.1.sp,
                    color = ChatMateColors.TextHint,
                    lineHeight = 10.sp
                )
            }
        }
    }
}
