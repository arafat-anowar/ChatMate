package com.veylco.chatmate.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.LaptopMac
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veylco.chatmate.ui.theme.ChatMateColors

@Composable
fun LinkedDevicesScreen(
    statusMessage: String?,
    statusIsError: Boolean,
    isBusy: Boolean,
    onBack: () -> Unit,
    onScanQrClick: () -> Unit,
    onCleanOldDevices: () -> Unit
) {
    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ChatMateColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Glass header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ChatMateColors.SurfaceGlass)
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = ChatMateColors.TextPrimary
                )
            }
            Text(
                text = "Linked devices",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp
                ),
                color = ChatMateColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .padding(end = 12.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(ChatMateColors.Online.copy(alpha = 0.12f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        tint = ChatMateColors.Online,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "E2EE",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ChatMateColors.Online
                    )
                }
            }
        }

        HorizontalDivider(color = ChatMateColors.BorderSubtle, thickness = 1.dp)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Hero card: Phone <-> Laptop pair illustration
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                ChatMateColors.Surface,
                                ChatMateColors.BackgroundElevated
                            )
                        )
                    )
                    .border(1.dp, ChatMateColors.BorderSubtle, RoundedCornerShape(24.dp))
                    .padding(horizontal = 22.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    DeviceBadge(Icons.Filled.PhoneAndroid)
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(ChatMateColors.Accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SyncAlt,
                            contentDescription = null,
                            tint = ChatMateColors.AccentBright,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    DeviceBadge(Icons.Filled.LaptopMac)
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = "Link ChatMate Web",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp
                    ),
                    color = ChatMateColors.TextPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Scan the QR code on your PC browser to sign in instantly and sync your encrypted chats.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ChatMateColors.TextHint,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(22.dp))

                // Gradient CTA button
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (isBusy) {
                                Brush.linearGradient(listOf(ChatMateColors.Border, ChatMateColors.Border))
                            } else {
                                ChatMateColors.AccentGradient
                            }
                        )
                        .clickable(enabled = !isBusy, onClick = onScanQrClick),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.QrCodeScanner,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (isBusy) "Linking browser…" else "Scan QR to link device",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (statusIsError) ChatMateColors.DangerBg
                                else ChatMateColors.Online.copy(alpha = 0.14f)
                            )
                            .border(
                                1.dp,
                                if (statusIsError) ChatMateColors.Danger.copy(alpha = 0.3f)
                                else ChatMateColors.Online.copy(alpha = 0.3f),
                                RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = statusMessage,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            color = if (statusIsError) ChatMateColors.Danger else ChatMateColors.Online,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Compact 3-step guide
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(ChatMateColors.Surface)
                    .border(1.dp, ChatMateColors.BorderSubtle, RoundedCornerShape(20.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "HOW IT WORKS",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp
                    ),
                    color = ChatMateColors.TextHint
                )
                LinkStepItem("1", "Open ChatMate Web on your PC browser")
                LinkStepItem("2", "Tap \"Scan QR to link device\" above")
                LinkStepItem("3", "Point your camera at the QR & confirm")
            }

            // Session management
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(ChatMateColors.Surface)
                    .border(1.dp, ChatMateColors.BorderSubtle, RoundedCornerShape(20.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onCleanOldDevices)
                        .padding(horizontal = 16.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(ChatMateColors.Accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CleaningServices,
                            contentDescription = null,
                            tint = ChatMateColors.AccentBright,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Clean old browser sessions",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = ChatMateColors.TextPrimary
                        )
                        Text(
                            text = "Remove inactive linked browsers anytime",
                            style = MaterialTheme.typography.labelSmall,
                            color = ChatMateColors.TextHint
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = ChatMateColors.TextHint,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "End-to-end encrypted · confirmation required before linking",
                    style = MaterialTheme.typography.labelSmall,
                    color = ChatMateColors.TextHint
                )
            }
        }
    }
}

@Composable
private fun DeviceBadge(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(
        modifier = Modifier
            .size(58.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(ChatMateColors.Accent.copy(alpha = 0.14f))
            .border(1.dp, ChatMateColors.Accent.copy(alpha = 0.3f), RoundedCornerShape(18.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ChatMateColors.AccentBright,
            modifier = Modifier.size(28.dp)
        )
    }
}

@Composable
private fun LinkStepItem(num: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(ChatMateColors.Accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = num,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = ChatMateColors.AccentBright
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = ChatMateColors.TextSecondary,
            modifier = Modifier.weight(1f)
        )
    }
}
