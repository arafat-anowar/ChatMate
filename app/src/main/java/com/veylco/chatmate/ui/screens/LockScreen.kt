package com.veylco.chatmate.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veylco.chatmate.R
import com.veylco.chatmate.ui.theme.ChatMateColors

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
    // When PIN is enabled and fingerprint is off, go straight to the randomized PIN keypad.
    var showPinPad by remember(lockEpoch, fingerprintEnabled, pinEnabled) {
        mutableStateOf(pinEnabled && !fingerprintEnabled)
    }

    // Shuffle 0-9 randomly every time the app locks so tap positions never leak the PIN.
    val shuffledDigits = remember(lockEpoch) {
        (0..9).toList().shuffled()
    }

    var enteredPin by remember(lockEpoch) { mutableStateOf("") }
    var pinError by remember(lockEpoch) { mutableStateOf<String?>(null) }

    LaunchedEffect(lockEpoch, fingerprintEnabled) {
        if (fingerprintEnabled && !showPinPad) {
            onRequestFingerprint()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ChatMateColors.Background)
            .padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(ChatMateColors.Accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (showPinPad) Icons.Outlined.Lock else Icons.Outlined.FavoriteBorder,
                    contentDescription = null,
                    tint = ChatMateColors.TextPrimary,
                    modifier = Modifier.size(30.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.lock_title),
                style = MaterialTheme.typography.titleLarge,
                color = ChatMateColors.TextPrimary
            )

            if (showPinPad && pinEnabled) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Enter your $pinLength-digit PIN (randomized keypad)",
                    style = MaterialTheme.typography.labelSmall,
                    color = ChatMateColors.TextHint,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(22.dp))

                // PIN Dots
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(pinLength) { index ->
                        val filled = index < enteredPin.length
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(
                                    if (filled) ChatMateColors.Accent else ChatMateColors.Surface
                                )
                                .border(
                                    1.5.dp,
                                    when {
                                        pinError != null -> ChatMateColors.Danger
                                        filled -> ChatMateColors.Accent
                                        else -> ChatMateColors.Border
                                    },
                                    CircleShape
                                )
                        )
                    }
                }

                if (!pinError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = pinError.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = ChatMateColors.Danger,
                        textAlign = TextAlign.Center
                    )
                } else {
                    Spacer(modifier = Modifier.height(28.dp))
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Randomized 3x4 keypad grid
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
                                enteredPin = ""
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    rows.forEach { rowDigits ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(22.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            rowDigits.forEach { digit ->
                                PinKeyButton(
                                    label = digit.toString(),
                                    onClick = { onDigitTap(digit) }
                                )
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (fingerprintEnabled) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(ChatMateColors.Surface)
                                    .border(1.dp, ChatMateColors.Border, CircleShape)
                                    .clickable(onClick = onRequestFingerprint),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Fingerprint,
                                    contentDescription = "Use fingerprint",
                                    tint = ChatMateColors.Accent,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.size(72.dp))
                        }

                        PinKeyButton(
                            label = lastDigit.toString(),
                            onClick = { onDigitTap(lastDigit) }
                        )

                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(ChatMateColors.Surface)
                                .border(1.dp, ChatMateColors.Border, CircleShape)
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
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            } else {
                // Fingerprint unlock view
                Spacer(modifier = Modifier.height(48.dp))

                Box(
                    modifier = Modifier
                        .size(110.dp)
                        .clip(CircleShape)
                        .background(ChatMateColors.Surface)
                        .border(1.5.dp, ChatMateColors.Border, CircleShape)
                        .clickable(onClick = onRequestFingerprint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Fingerprint,
                        contentDescription = stringResource(R.string.lock_hint),
                        tint = ChatMateColors.Accent.copy(alpha = 0.92f),
                        modifier = Modifier.size(56.dp)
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
                            .clip(RoundedCornerShape(22.dp))
                            .background(ChatMateColors.Surface)
                            .border(1.dp, ChatMateColors.Border, RoundedCornerShape(22.dp))
                            .padding(horizontal = 12.dp)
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
                            color = ChatMateColors.TextPrimary
                        )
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
            .size(72.dp)
            .clip(CircleShape)
            .background(ChatMateColors.Surface)
            .border(1.dp, ChatMateColors.Border, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 26.sp,
            fontWeight = FontWeight.Medium,
            color = ChatMateColors.TextPrimary
        )
    }
}
