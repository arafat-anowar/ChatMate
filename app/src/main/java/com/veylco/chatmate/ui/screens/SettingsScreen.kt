package com.veylco.chatmate.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.veylco.chatmate.data.MyProfile
import com.veylco.chatmate.data.SyncCheckState
import com.veylco.chatmate.data.SyncDiagnostics
import com.veylco.chatmate.security.SecuritySettings
import com.veylco.chatmate.ui.SettingsUiState
import com.veylco.chatmate.ui.theme.ChatMateColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    myProfile: MyProfile,
    securitySettings: SecuritySettings,
    uiState: SettingsUiState,
    syncDiagnostics: SyncDiagnostics?,
    checkingDiagnostics: Boolean,
    onRunDiagnostics: () -> Unit,
    onCleanOldDevices: () -> Unit,
    historySyncEnabled: Boolean,
    onEnableHistorySync: (String) -> Unit,
    onDisableHistorySync: () -> Unit,
    onUploadLocalHistory: () -> Unit,
    onArchiveToR2: () -> Unit,
    onRestoreFromR2: () -> Unit,
    onLinkDeviceQr: () -> Unit,
    onBack: () -> Unit,
    onPickProfilePhoto: () -> Unit,
    onRemoveProfilePhoto: () -> Unit,
    onUpdateDisplayName: (String) -> Unit,
    onChangeEmail: (currentPassword: String, newEmail: String) -> Unit,
    onChangePassword: (currentPassword: String, newPassword: String) -> Unit,
    onToggleFingerprint: (Boolean) -> Unit,
    onTogglePin: (Boolean) -> Unit,
    onSavePin: (String) -> Unit,
    onRemovePin: () -> Unit,
    onOpenSafetyCode: () -> Unit,
    onRequestBackup: (passphrase: String, includeMedia: Boolean) -> Unit,
    onRequestRestore: (passphrase: String) -> Unit,
    onEnableAutoBackup: (passphrase: String) -> Unit,
    onDisableAutoBackup: () -> Unit,
    hasPendingImport: Boolean,
    onImportInstagram: () -> Unit,
    onDismissStatus: () -> Unit,
    onSignOut: () -> Unit
) {
    var showNameDialog by remember { mutableStateOf(false) }
    var showEmailDialog by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var showAutoBackupDialog by remember { mutableStateOf(false) }
    var showSyncPassDialog by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf("All") }

    BackHandler(onBack = onBack)

    LaunchedEffect(Unit) {
        onRunDiagnostics()
    }

    val avatarBitmap = remember(myProfile.photoBase64) {
        myProfile.photoBase64?.let { b64 ->
            runCatching {
                val bytes = Base64.decode(b64, Base64.NO_WRAP)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ChatMateColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Glassmorphic Header matching Web UI
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ChatMateColors.SurfaceGlass)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = ChatMateColors.TextPrimary
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "Settings",
                style = MaterialTheme.typography.titleLarge,
                color = ChatMateColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Row(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(ChatMateColors.Online.copy(alpha = 0.12f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.VerifiedUser,
                    contentDescription = null,
                    tint = ChatMateColors.Online,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Encrypted",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = ChatMateColors.Online
                )
            }
        }

        HorizontalDivider(color = ChatMateColors.BorderSubtle, thickness = 1.dp)

        // Pill filter tabs matching Web UI
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("All", "Status", "Profile", "Security", "Backup").forEach { label ->
                val selected = activeTab == label
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) ChatMateColors.Accent else ChatMateColors.Surface)
                        .border(
                            1.dp,
                            if (selected) ChatMateColors.AccentBright else ChatMateColors.BorderSubtle,
                            RoundedCornerShape(999.dp)
                        )
                        .clickable { activeTab = label }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) androidx.compose.ui.graphics.Color.White else ChatMateColors.TextSecondary
                    )
                }
            }
        }

        if (uiState.isBusy) {
            LinearProgressIndicator(
                color = ChatMateColors.Accent,
                trackColor = ChatMateColors.Surface,
                modifier = Modifier.fillMaxWidth()
            )
            if (!uiState.statusMessage.isNullOrBlank()) {
                Text(
                    text = uiState.statusMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = ChatMateColors.TextHint,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ChatMateColors.Surface)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        } else if (!uiState.statusMessage.isNullOrBlank()) {
            val isErr = uiState.isError
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isErr) ChatMateColors.Danger.copy(alpha = 0.16f)
                        else ChatMateColors.Accent.copy(alpha = 0.18f)
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = uiState.statusMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isErr) ChatMateColors.Danger else ChatMateColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismissStatus, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss",
                        tint = if (isErr) ChatMateColors.Danger else ChatMateColors.TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Connection & Sync Status Card
            if (activeTab == "All" || activeTab == "Status") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionHeader("CONNECTION & SYNC STATUS")
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(ChatMateColors.Accent.copy(alpha = 0.16f))
                            .border(1.dp, ChatMateColors.AccentBright.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                            .clickable(enabled = !checkingDiagnostics, onClick = onRunDiagnostics)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Run check",
                            tint = ChatMateColors.AccentBright,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (checkingDiagnostics) "Checking…" else "Run check",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = ChatMateColors.AccentBright
                        )
                    }
                }
                SectionCard {
                    if (syncDiagnostics == null) {
                        Text(
                            text = "Running live diagnostics…",
                            style = MaterialTheme.typography.bodySmall,
                            color = ChatMateColors.TextHint,
                            modifier = Modifier.padding(16.dp)
                        )
                    } else {
                        syncDiagnostics.items.forEachIndexed { idx, item ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    color = ChatMateColors.BorderSubtle,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }
                            val dotColor = when (item.state) {
                                SyncCheckState.OK -> Color(0xFF3DDC84)
                                SyncCheckState.WARN -> Color(0xFFF7C948)
                                SyncCheckState.ERROR -> ChatMateColors.Danger
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.label,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = ChatMateColors.TextPrimary
                                    )
                                    Text(
                                        text = item.detail,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ChatMateColors.TextHint
                                    )
                                }
                            }
                        }
                        HorizontalDivider(
                            color = ChatMateColors.BorderSubtle,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .border(1.dp, ChatMateColors.BorderSubtle, RoundedCornerShape(999.dp))
                                    .clickable(onClick = onCleanOldDevices)
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "Clean old devices",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ChatMateColors.TextHint
                                )
                            }
                            Text(
                                text = "Last checked ${SimpleDateFormat("h:mm:ss a", Locale.getDefault()).format(Date(syncDiagnostics.checkedAt))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ChatMateColors.TextHint
                            )
                        }
                    }
                }
            }

            // Profile Card
            if (activeTab == "All" || activeTab == "Profile") {
            SectionHeader("PROFILE")
            SectionCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clickable(onClick = onPickProfilePhoto)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(ChatMateColors.AccentGradient),
                            contentAlignment = Alignment.Center
                        ) {
                            if (avatarBitmap != null) {
                                Image(
                                    bitmap = avatarBitmap,
                                    contentDescription = "Profile photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.FavoriteBorder,
                                    contentDescription = null,
                                    tint = ChatMateColors.TextPrimary,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .align(Alignment.BottomEnd)
                                .clip(CircleShape)
                                .background(ChatMateColors.Surface)
                                .border(1.5.dp, ChatMateColors.Border, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = "Edit photo",
                                tint = ChatMateColors.TextPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = myProfile.displayName.ifBlank { "Your name" },
                            style = MaterialTheme.typography.titleMedium,
                            color = ChatMateColors.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = myProfile.email.ifBlank { "No email" },
                            style = MaterialTheme.typography.labelSmall,
                            color = ChatMateColors.TextHint
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "Change photo",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = ChatMateColors.Accent,
                                modifier = Modifier.clickable(onClick = onPickProfilePhoto)
                            )
                            if (myProfile.photoBase64 != null) {
                                Text(
                                    text = "Remove",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ChatMateColors.Danger,
                                    modifier = Modifier.clickable(onClick = onRemoveProfilePhoto)
                                )
                            }
                        }
                    }
                }

                CardDivider()
                SettingsRow(
                    icon = Icons.Filled.Person,
                    title = "Name",
                    subtitle = myProfile.displayName.ifBlank { "Tap to set display name" },
                    onClick = { showNameDialog = true }
                )
                CardDivider()
                SettingsRow(
                    icon = Icons.Filled.Email,
                    title = "Email",
                    subtitle = myProfile.email.ifBlank { "Tap to update email" },
                    onClick = { showEmailDialog = true }
                )
                CardDivider()
                SettingsRow(
                    icon = Icons.Filled.Key,
                    title = "Password",
                    subtitle = "Change your account password",
                    onClick = { showPasswordDialog = true }
                )
            }
            }

            // Security Card
            if (activeTab == "All" || activeTab == "Security") {
            SectionHeader("SECURITY")
            SectionCard {
                SettingsSwitchRow(
                    icon = Icons.Filled.Fingerprint,
                    title = "Fingerprint unlock",
                    subtitle = if (securitySettings.fingerprintEnabled) {
                        "Ask for fingerprint when opening ChatMate"
                    } else {
                        "Fingerprint lock is turned off"
                    },
                    checked = securitySettings.fingerprintEnabled,
                    onCheckedChange = onToggleFingerprint
                )
                CardDivider()
                SettingsSwitchRow(
                    icon = Icons.Filled.Lock,
                    title = "App PIN lock",
                    subtitle = if (securitySettings.pinEnabled && securitySettings.hasPinSet) {
                        "${securitySettings.pinLength}-digit PIN with randomized keypad"
                    } else {
                        "Unlock with a custom PIN (shuffled keypad)"
                    },
                    checked = securitySettings.pinEnabled,
                    onCheckedChange = { wantOn ->
                        if (wantOn && !securitySettings.hasPinSet) {
                            showPinDialog = true
                        } else {
                            onTogglePin(wantOn)
                        }
                    }
                )
                if (securitySettings.hasPinSet) {
                    CardDivider()
                    SettingsRow(
                        icon = Icons.Filled.Key,
                        title = "Change PIN",
                        subtitle = "Keypad numbers shuffle randomly on every lock",
                        onClick = { showPinDialog = true }
                    )
                    CardDivider()
                    SettingsRow(
                        icon = Icons.Filled.Delete,
                        title = "Remove PIN",
                        subtitle = "Clear saved app PIN from this phone",
                        tint = ChatMateColors.Danger,
                        onClick = onRemovePin
                    )
                }
                CardDivider()
                SettingsRow(
                    icon = Icons.Filled.Security,
                    title = "Safety code",
                    subtitle = "Verify end-to-end encryption keys",
                    onClick = onOpenSafetyCode
                )
            }
            }

            // Linked Devices (opens dedicated sleek LinkedDevicesScreen)
            if (activeTab == "All" || activeTab == "Security" || activeTab == "Status") {
                SectionHeader("LINKED DEVICES")
                SectionCard {
                    SettingsRow(
                        icon = Icons.Filled.QrCodeScanner,
                        title = "Linked devices",
                        subtitle = "Link PC / Web browser with QR code & manage sessions",
                        tint = ChatMateColors.AccentBright,
                        onClick = onLinkDeviceQr
                    )
                }
            }

            // Cloud History Sync (Option B)
            if (activeTab == "All" || activeTab == "Backup") {
                SectionHeader("CLOUD HISTORY SYNC (OPTION B · E2EE)")
                SectionCard {
                    SettingsRow(
                        icon = Icons.Filled.Security,
                        title = if (historySyncEnabled) "Cloud Sync Active" else "Enable Cloud History Sync",
                        subtitle = if (historySyncEnabled) {
                            "Every text message syncs permanently in Firestore (E2EE)"
                        } else {
                            "Use the same passphrase on Android & Web (~10–13 lakh msgs free)"
                        },
                        tint = if (historySyncEnabled) Color(0xFF3DDC84) else ChatMateColors.Accent,
                        onClick = { if (!historySyncEnabled) showSyncPassDialog = true else onUploadLocalHistory() }
                    )
                    if (historySyncEnabled) {
                        if (com.veylco.chatmate.config.AppConfig.isR2Configured) {
                            HorizontalDivider(color = ChatMateColors.BorderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
                            SettingsRow(
                                icon = Icons.Filled.CloudUpload,
                                title = "Archive all to Cloudflare R2 (1 write)",
                                subtitle = "GZIP + E2EE single-file sync (saves Firestore quota)",
                                tint = ChatMateColors.Accent,
                                onClick = onArchiveToR2
                            )
                            HorizontalDivider(color = ChatMateColors.BorderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
                            SettingsRow(
                                icon = Icons.Filled.CloudDownload,
                                title = "Restore archive from Cloudflare R2",
                                subtitle = "Download & decrypt Instagram/chat archive in seconds",
                                tint = Color(0xFF3DDC84),
                                onClick = onRestoreFromR2
                            )
                        }
                        HorizontalDivider(color = ChatMateColors.BorderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
                        SettingsRow(
                            icon = Icons.Filled.CloudUpload,
                            title = "Upload local messages to Firestore",
                            subtitle = "Back up existing & imported messages (uses daily writes)",
                            onClick = onUploadLocalHistory
                        )
                        HorizontalDivider(color = ChatMateColors.BorderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
                        SettingsRow(
                            icon = Icons.Filled.Close,
                            title = "Disable Cloud Sync on this phone",
                            subtitle = "Local chats stay safe on device",
                            tint = ChatMateColors.TextHint,
                            onClick = onDisableHistorySync
                        )
                    }
                }
            }

            // Encrypted Google Drive Backup Card
            if (activeTab == "All" || activeTab == "Backup") {
            SectionHeader("GOOGLE DRIVE ENCRYPTED BACKUP")
            SectionCard {
                Column(modifier = Modifier.padding(16.dp)) {
                    val lastText = if (securitySettings.lastBackupAtMillis > 0L) {
                        val dateStr = SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault())
                            .format(Date(securitySettings.lastBackupAtMillis))
                        val sizeMb = securitySettings.lastBackupSizeBytes / (1024.0 * 1024.0)
                        "Last backup: $dateStr · ${securitySettings.lastBackupMessageCount} msgs · " +
                            String.format(Locale.getDefault(), "%.2f MB", sizeMb.coerceAtLeast(0.01))
                    } else {
                        "No backup created yet"
                    }
                    Text(
                        text = lastText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChatMateColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Your messages and media are encrypted on-device with AES-256-GCM using your backup password before saving to Google Drive (.cmbak). Even Google cannot read your chats.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ChatMateColors.TextHint
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { showBackupDialog = true },
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ChatMateColors.Accent),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Back up")
                        }
                        Button(
                            onClick = { showRestoreDialog = true },
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ChatMateColors.ReceivedBubble),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restore", color = ChatMateColors.TextPrimary)
                        }
                    }
                }
                CardDivider()
                SettingsRow(
                    icon = Icons.Filled.CloudUpload,
                    title = "Auto daily backup",
                    subtitle = if (securitySettings.autoBackupEnabled) {
                        "ON · Daily E2EE .cmbak saved to your selected folder (tap to disable)"
                    } else {
                        "OFF · Pick a Google Drive / synced folder once for daily backups"
                    },
                    onClick = {
                        if (securitySettings.autoBackupEnabled) {
                            onDisableAutoBackup()
                        } else {
                            showAutoBackupDialog = true
                        }
                    }
                )
                CardDivider()
                SettingsRow(
                    icon = Icons.Filled.Download,
                    title = "Import Instagram chat",
                    subtitle = if (hasPendingImport) {
                        "Import bundle found — tap to encrypt & import"
                    } else {
                        "Import exported Instagram messages into ChatMate"
                    },
                    onClick = onImportInstagram
                )
            }
            }

            // Account
            if (activeTab == "All") {
            SectionHeader("ACCOUNT")
            SectionCard {
                SettingsRow(
                    icon = Icons.AutoMirrored.Filled.Logout,
                    title = "Sign out",
                    subtitle = "Lock and disconnect this account",
                    tint = ChatMateColors.Danger,
                    onClick = onSignOut
                )
            }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }

    if (showSyncPassDialog) {
        var pass by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSyncPassDialog = false },
            containerColor = ChatMateColors.Surface,
            title = { Text("Shared Sync Passphrase", color = ChatMateColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter a passphrase (min 6 chars). Use this exact same passphrase on Android & Web to sync your entire encrypted history.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ChatMateColors.TextHint
                    )
                    DarkTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = "Sync passphrase",
                        isPassword = true
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = pass.length >= 6,
                    onClick = {
                        showSyncPassDialog = false
                        onEnableHistorySync(pass)
                    }
                ) {
                    Text("Enable", color = ChatMateColors.Accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSyncPassDialog = false }) {
                    Text("Cancel", color = ChatMateColors.TextHint)
                }
            }
        )
    }

    if (showNameDialog) {
        var name by remember { mutableStateOf(myProfile.displayName) }
        AlertDialog(
            onDismissRequest = { showNameDialog = false },
            containerColor = ChatMateColors.Surface,
            title = { Text("Edit name", color = ChatMateColors.TextPrimary) },
            text = {
                DarkTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = "Display name"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showNameDialog = false
                    onUpdateDisplayName(name)
                }) {
                    Text("Save", color = ChatMateColors.Accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNameDialog = false }) {
                    Text("Cancel", color = ChatMateColors.TextHint)
                }
            }
        )
    }

    if (showEmailDialog) {
        var newEmail by remember { mutableStateOf(myProfile.email) }
        var currentPassword by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showEmailDialog = false },
            containerColor = ChatMateColors.Surface,
            title = { Text("Change email", color = ChatMateColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "A verification link will be sent to the new email address.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ChatMateColors.TextHint
                    )
                    DarkTextField(
                        value = newEmail,
                        onValueChange = { newEmail = it },
                        label = "New email",
                        keyboardType = KeyboardType.Email
                    )
                    DarkTextField(
                        value = currentPassword,
                        onValueChange = { currentPassword = it },
                        label = "Current password",
                        isPassword = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showEmailDialog = false
                    onChangeEmail(currentPassword, newEmail)
                }) {
                    Text("Update", color = ChatMateColors.Accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmailDialog = false }) {
                    Text("Cancel", color = ChatMateColors.TextHint)
                }
            }
        )
    }

    if (showPasswordDialog) {
        var currentPassword by remember { mutableStateOf("") }
        var newPassword by remember { mutableStateOf("") }
        var confirmPassword by remember { mutableStateOf("") }
        var localError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showPasswordDialog = false },
            containerColor = ChatMateColors.Surface,
            title = { Text("Change password", color = ChatMateColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    DarkTextField(
                        value = currentPassword,
                        onValueChange = { currentPassword = it; localError = null },
                        label = "Current password",
                        isPassword = true
                    )
                    DarkTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it; localError = null },
                        label = "New password (min 6 chars)",
                        isPassword = true
                    )
                    DarkTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it; localError = null },
                        label = "Confirm new password",
                        isPassword = true
                    )
                    if (localError != null) {
                        Text(localError.orEmpty(), style = MaterialTheme.typography.labelSmall, color = ChatMateColors.Danger)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newPassword.length < 6) {
                        localError = "New password must be at least 6 characters."
                    } else if (newPassword != confirmPassword) {
                        localError = "Passwords do not match."
                    } else {
                        showPasswordDialog = false
                        onChangePassword(currentPassword, newPassword)
                    }
                }) {
                    Text("Update", color = ChatMateColors.Accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasswordDialog = false }) {
                    Text("Cancel", color = ChatMateColors.TextHint)
                }
            }
        )
    }

    if (showPinDialog) {
        var pin by remember { mutableStateOf("") }
        var confirmPin by remember { mutableStateOf("") }
        var localError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            containerColor = ChatMateColors.Surface,
            title = { Text("Set App PIN", color = ChatMateColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Choose a 4 or 6 digit PIN. Digits will be shuffled randomly on the lock keypad every time.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ChatMateColors.TextHint
                    )
                    DarkTextField(
                        value = pin,
                        onValueChange = {
                            if (it.length <= 6 && it.all(Char::isDigit)) {
                                pin = it
                                localError = null
                            }
                        },
                        label = "Enter 4 or 6 digits",
                        keyboardType = KeyboardType.NumberPassword,
                        isPassword = true
                    )
                    DarkTextField(
                        value = confirmPin,
                        onValueChange = {
                            if (it.length <= 6 && it.all(Char::isDigit)) {
                                confirmPin = it
                                localError = null
                            }
                        },
                        label = "Confirm PIN",
                        keyboardType = KeyboardType.NumberPassword,
                        isPassword = true
                    )
                    if (localError != null) {
                        Text(localError.orEmpty(), style = MaterialTheme.typography.labelSmall, color = ChatMateColors.Danger)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when {
                        pin.length != 4 && pin.length != 6 -> localError = "PIN must be exactly 4 or 6 digits."
                        pin != confirmPin -> localError = "PINs do not match."
                        else -> {
                            showPinDialog = false
                            onSavePin(pin)
                        }
                    }
                }) {
                    Text("Save PIN", color = ChatMateColors.Accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false }) {
                    Text("Cancel", color = ChatMateColors.TextHint)
                }
            }
        )
    }

    if (showAutoBackupDialog) {
        var pass by remember { mutableStateOf("") }
        var confirm by remember { mutableStateOf("") }
        var localError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showAutoBackupDialog = false },
            containerColor = ChatMateColors.Surface,
            title = { Text("Enable Auto Daily Backup", color = ChatMateColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Set a password (min 6 chars), then pick a folder (e.g. a Google Drive / synced folder). ChatMate saves a rolling encrypted chatmate-auto-backup.cmbak every 24h.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChatMateColors.TextSecondary
                    )
                    DarkTextField(
                        value = pass,
                        onValueChange = { pass = it; localError = null },
                        label = "Backup password (min 6 chars)",
                        isPassword = true
                    )
                    DarkTextField(
                        value = confirm,
                        onValueChange = { confirm = it; localError = null },
                        label = "Confirm password",
                        isPassword = true
                    )
                    if (localError != null) {
                        Text(localError!!, color = Color(0xFFFF6B7A), style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        when {
                            pass.length < 6 -> localError = "Use at least 6 characters."
                            pass != confirm -> localError = "Passwords do not match."
                            else -> {
                                showAutoBackupDialog = false
                                onEnableAutoBackup(pass)
                            }
                        }
                    }
                ) { Text("Pick Folder", color = ChatMateColors.Accent) }
            },
            dismissButton = {
                TextButton(onClick = { showAutoBackupDialog = false }) {
                    Text("Cancel", color = ChatMateColors.TextHint)
                }
            }
        )
    }

    if (showBackupDialog) {
        var pass by remember { mutableStateOf("") }
        var confirmPass by remember { mutableStateOf("") }
        var includeMedia by remember { mutableStateOf(true) }
        var localError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            containerColor = ChatMateColors.Surface,
            title = { Text("Create Encrypted Backup", color = ChatMateColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Remember this password! Without it, your encrypted backup on Google Drive cannot be decrypted.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ChatMateColors.TextHint
                    )
                    DarkTextField(
                        value = pass,
                        onValueChange = { pass = it; localError = null },
                        label = "Backup password (min 6 chars)",
                        isPassword = true
                    )
                    DarkTextField(
                        value = confirmPass,
                        onValueChange = { confirmPass = it; localError = null },
                        label = "Confirm backup password",
                        isPassword = true
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { includeMedia = !includeMedia }
                    ) {
                        Checkbox(
                            checked = includeMedia,
                            onCheckedChange = { includeMedia = it },
                            colors = CheckboxDefaults.colors(checkedColor = ChatMateColors.Accent)
                        )
                        Text(
                            "Include photos & voice notes (up to 45 MB)",
                            style = MaterialTheme.typography.labelSmall,
                            color = ChatMateColors.TextPrimary
                        )
                    }
                    if (localError != null) {
                        Text(localError.orEmpty(), style = MaterialTheme.typography.labelSmall, color = ChatMateColors.Danger)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when {
                        pass.length < 6 -> localError = "Password must be at least 6 characters."
                        pass != confirmPass -> localError = "Passwords do not match."
                        else -> {
                            showBackupDialog = false
                            onRequestBackup(pass, includeMedia)
                        }
                    }
                }) {
                    Text("Choose Google Drive", color = ChatMateColors.Accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBackupDialog = false }) {
                    Text("Cancel", color = ChatMateColors.TextHint)
                }
            }
        )
    }

    if (showRestoreDialog) {
        var pass by remember { mutableStateOf("") }
        var localError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showRestoreDialog = false },
            containerColor = ChatMateColors.Surface,
            title = { Text("Restore Encrypted Backup", color = ChatMateColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Enter the password used when creating the backup, then select your .cmbak file from Google Drive.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ChatMateColors.TextHint
                    )
                    DarkTextField(
                        value = pass,
                        onValueChange = { pass = it; localError = null },
                        label = "Backup password",
                        isPassword = true
                    )
                    if (localError != null) {
                        Text(localError.orEmpty(), style = MaterialTheme.typography.labelSmall, color = ChatMateColors.Danger)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (pass.isBlank()) {
                        localError = "Enter your backup password."
                    } else {
                        showRestoreDialog = false
                        onRequestRestore(pass)
                    }
                }) {
                    Text("Select Backup File", color = ChatMateColors.Accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreDialog = false }) {
                    Text("Cancel", color = ChatMateColors.TextHint)
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        color = ChatMateColors.TextHint,
        modifier = Modifier.padding(start = 6.dp)
    )
}

@Composable
private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ChatMateColors.Surface)
            .border(1.dp, ChatMateColors.Border, RoundedCornerShape(16.dp)),
        content = content
    )
}

@Composable
private fun CardDivider() {
    HorizontalDivider(
        color = ChatMateColors.Border.copy(alpha = 0.6f),
        thickness = 1.dp,
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: androidx.compose.ui.graphics.Color = ChatMateColors.TextPrimary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (tint == ChatMateColors.Danger) ChatMateColors.Danger else ChatMateColors.Accent,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = tint)
            Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = ChatMateColors.TextHint)
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = ChatMateColors.TextHint,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ChatMateColors.Accent,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = ChatMateColors.TextPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = ChatMateColors.TextHint)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ChatMateColors.TextPrimary,
                checkedTrackColor = ChatMateColors.Accent,
                uncheckedThumbColor = ChatMateColors.TextHint,
                uncheckedTrackColor = ChatMateColors.ReceivedBubble
            )
        )
    }
}

@Composable
private fun DarkTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        label = { Text(label) },
        visualTransformation = if (isPassword) {
            PasswordVisualTransformation()
        } else {
            androidx.compose.ui.text.input.VisualTransformation.None
        },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = ChatMateColors.TextPrimary,
            unfocusedTextColor = ChatMateColors.TextPrimary,
            focusedBorderColor = ChatMateColors.Accent,
            unfocusedBorderColor = ChatMateColors.Border,
            focusedLabelColor = ChatMateColors.Accent,
            unfocusedLabelColor = ChatMateColors.TextHint,
            cursorColor = ChatMateColors.Accent
        ),
        modifier = Modifier.fillMaxWidth()
    )
}
