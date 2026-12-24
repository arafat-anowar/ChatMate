package com.veylco.chatmate.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.rememberWindowState
import com.veylco.chatmate.desktop.config.DesktopConfig
import com.veylco.chatmate.desktop.data.ChatMessage
import com.veylco.chatmate.desktop.data.DesktopChatRepository
import com.veylco.chatmate.desktop.data.DesktopInstagramImporter
import com.veylco.chatmate.desktop.data.EncryptedDatabase
import com.veylco.chatmate.desktop.data.MessageType
import com.veylco.chatmate.desktop.media.DesktopVoiceRecorder
import com.veylco.chatmate.desktop.security.DesktopCryptoManager
import com.veylco.chatmate.desktop.security.DesktopMediaStore
import com.veylco.chatmate.desktop.security.HelloResult
import com.veylco.chatmate.desktop.security.WindowCaptureProtection
import com.veylco.chatmate.desktop.security.WindowsHelloHelper
import com.veylco.chatmate.desktop.ui.ChatMateDesktopTheme
import com.veylco.chatmate.desktop.ui.DesktopChatScreen
import com.veylco.chatmate.desktop.ui.DesktopLockScreen
import com.veylco.chatmate.desktop.ui.DesktopLoginScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.net.URI
import javax.swing.JFileChooser

fun main() = application {
    val trayState = rememberTrayState()
    val windowState = rememberWindowState(width = 480.dp, height = 780.dp)
    var windowVisible by remember { mutableStateOf(true) }

    val cryptoManager = remember { DesktopCryptoManager() }
    val mediaStore = remember { DesktopMediaStore(cryptoManager) }
    val database = remember { EncryptedDatabase(cryptoManager) }
    val importer = remember { DesktopInstagramImporter(database, cryptoManager, mediaStore) }
    val voiceRecorder = remember { DesktopVoiceRecorder() }

    val repository = remember {
        DesktopChatRepository(
            cryptoManager = cryptoManager,
            database = database,
            mediaStore = mediaStore,
            onIncomingMessageAlert = {
                // Strictly contentless desktop notification (no sender name or message text).
                trayState.sendNotification(
                    Notification("ChatMate", "New message", Notification.Type.Info)
                )
            }
        )
    }

    val scope = rememberCoroutineScope()
    val currentUid by repository.currentUid.collectAsState()
    val partnerPresence by repository.partnerPresence.collectAsState()
    val isOnline by repository.isOnline.collectAsState()
    val messagesVersion by repository.messagesVersion.collectAsState()

    var isLocked by remember { mutableStateOf(true) }
    var isVerifyingHello by remember { mutableStateOf(false) }
    var lockError by remember { mutableStateOf<String?>(null) }

    var loginLoading by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }

    var loadedLimit by remember { mutableIntStateOf(DesktopConfig.PAGE_SIZE) }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var totalCount by remember { mutableIntStateOf(0) }

    var draft by remember { mutableStateOf("") }
    var isRecording by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var bannerError by remember { mutableStateOf<String?>(null) }

    var isImporting by remember { mutableStateOf(false) }
    var importDone by remember { mutableIntStateOf(0) }
    var importTotal by remember { mutableIntStateOf(0) }
    var importStatus by remember { mutableStateOf<String?>(null) }

    var safetyCodeDialogVisible by remember { mutableStateOf(false) }
    var safetyCode by remember { mutableStateOf<String?>(null) }
    var viewerImageBytes by remember { mutableStateOf<ByteArray?>(null) }

    fun lockAndWipeMemory() {
        isLocked = true
        messages = emptyList()
        viewerImageBytes = null
        loadedLimit = DesktopConfig.PAGE_SIZE
        mediaStore.clearDecryptedCache()
        voiceRecorder.cancel()
        isRecording = false
    }

    fun requestUnlock() {
        if (isVerifyingHello) return
        scope.launch {
            isVerifyingHello = true
            lockError = null
            val res = withContext(Dispatchers.IO) {
                WindowsHelloHelper.verify("Unlock ChatMate")
            }
            isVerifyingHello = false
            when (res) {
                HelloResult.Verified -> {
                    isLocked = false
                    repository.startPolling()
                    repository.markIncomingSeen()
                }
                HelloResult.Unavailable -> {
                    // Graceful message if Windows Hello / PIN is not set up yet on the PC
                    lockError = "Windows Hello / PIN is unavailable on this PC. Set up a Windows PIN in Settings → Accounts → Sign-in options."
                }
                is HelloResult.Failed -> {
                    lockError = res.message
                }
            }
        }
    }

    // Load only the requested page (starts at 30) whenever unlocked or messages change
    LaunchedEffect(currentUid, isLocked, loadedLimit, messagesVersion) {
        if (!currentUid.isNullOrBlank() && !isLocked) {
            val (page, total) = withContext(Dispatchers.IO) {
                repository.loadPageNewestFirst(loadedLimit, 0) to repository.totalMessageCount()
            }
            messages = page
            totalCount = total
            repository.markIncomingSeen()
        } else {
            messages = emptyList()
        }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordingSeconds = 0
            while (isRecording) {
                delay(1000)
                recordingSeconds++
            }
        }
    }

    val trayIcon = remember { ChatMateTrayPainter }

    Tray(
        state = trayState,
        icon = trayIcon,
        tooltip = "ChatMate",
        onAction = {
            windowVisible = true
        },
        menu = {
            Item("Open ChatMate") { windowVisible = true }
            Item("Lock now") { lockAndWipeMemory() }
            Separator()
            Item("Quit") {
                lockAndWipeMemory()
                repository.stopPolling()
                database.close()
                exitApplication()
            }
        }
    )

    if (windowVisible) {
        Window(
            state = windowState,
            title = "ChatMate",
            icon = trayIcon,
            onCloseRequest = {
                // Hide to system tray and lock immediately (wipe decrypted memory/cache).
                lockAndWipeMemory()
                windowVisible = false
            }
        ) {
            // Apply native Windows screen-capture protection (WDA_EXCLUDEFROMCAPTURE)
            LaunchedEffect(window) {
                WindowCaptureProtection.protectWindow(window)
            }

            ChatMateDesktopTheme {
                when {
                    currentUid.isNullOrBlank() -> {
                        DesktopLoginScreen(
                            isLoading = loginLoading,
                            error = loginError,
                            isFirebaseConfigured = DesktopConfig.isFirebaseConfigured,
                            onLogin = { email, password ->
                                if (email.isBlank() || password.isBlank()) {
                                    loginError = "Enter both email and password."
                                    return@DesktopLoginScreen
                                }
                                scope.launch {
                                    loginLoading = true
                                    loginError = null
                                    val res = repository.signIn(email, password)
                                    loginLoading = false
                                    if (res.isSuccess) {
                                        lockAndWipeMemory()
                                    } else {
                                        loginError = res.exceptionOrNull()?.message ?: "Sign in failed."
                                    }
                                }
                            }
                        )
                    }

                    isLocked -> {
                        DesktopLockScreen(
                            isVerifying = isVerifyingHello,
                            error = lockError,
                            onUnlockClick = { requestUnlock() },
                            onSignOutClick = {
                                repository.signOut()
                                lockAndWipeMemory()
                            }
                        )
                    }

                    else -> {
                        DesktopChatScreen(
                            partnerName = DesktopConfig.partnerNameFor(currentUid.orEmpty()),
                            messages = messages,
                            totalCount = totalCount,
                            hasMoreOlder = messages.size < totalCount,
                            draft = draft,
                            partnerPresence = partnerPresence,
                            isOnline = isOnline,
                            isRecording = isRecording,
                            recordingSeconds = recordingSeconds,
                            bannerError = bannerError,
                            importStatus = importStatus,
                            isImporting = isImporting,
                            importDone = importDone,
                            importTotal = importTotal,
                            safetyCodeDialogVisible = safetyCodeDialogVisible,
                            safetyCode = safetyCode,
                            viewerImageBytes = viewerImageBytes,
                            onDraftChanged = {
                                draft = it
                                repository.setTyping(it.isNotBlank())
                            },
                            onSendText = {
                                val text = draft
                                if (text.isNotBlank()) {
                                    draft = ""
                                    repository.setTyping(false)
                                    scope.launch { repository.sendTextMessage(text) }
                                }
                            },
                            onLoadOlder = {
                                loadedLimit += DesktopConfig.PAGE_SIZE
                            },
                            onAttachClick = {
                                val chooser = JFileChooser().apply {
                                    dialogTitle = "Select photo, video, audio, or file (max 25 MB)"
                                }
                                if (chooser.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) {
                                    val selected = chooser.selectedFile
                                    scope.launch {
                                        val res = repository.sendFileOrMedia(selected)
                                        if (res.isFailure) {
                                            bannerError = res.exceptionOrNull()?.message ?: "Could not send file."
                                        }
                                    }
                                }
                            },
                            onStartRecording = {
                                val res = voiceRecorder.start()
                                if (res.isSuccess) isRecording = true
                                else bannerError = res.exceptionOrNull()?.message ?: "Microphone unavailable."
                            },
                            onStopAndSendRecording = {
                                isRecording = false
                                scope.launch {
                                    val rec = voiceRecorder.stop()
                                    if (rec.isSuccess) {
                                        val v = rec.getOrThrow()
                                        repository.sendMediaBytes(
                                            MessageType.VOICE,
                                            v.wavBytes,
                                            "voice_${System.currentTimeMillis()}.wav",
                                            "audio/wav",
                                            v.durationMs
                                        )
                                    } else {
                                        bannerError = rec.exceptionOrNull()?.message ?: "Recording failed."
                                    }
                                }
                            },
                            onCancelRecording = {
                                voiceRecorder.cancel()
                                isRecording = false
                            },
                            onInstagramClick = {
                                runCatching {
                                    Desktop.getDesktop().browse(URI(DesktopConfig.INSTAGRAM_URL))
                                }
                            },
                            onSafetyCodeClick = {
                                safetyCode = repository.getSafetyCode()
                                safetyCodeDialogVisible = true
                            },
                            onDismissSafetyCode = { safetyCodeDialogVisible = false },
                            onImportInstagramClick = {
                                val chooser = JFileChooser().apply {
                                    dialogTitle = "Select converted Instagram folder (containing messages.json)"
                                    fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                                }
                                if (chooser.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) {
                                    val folder = chooser.selectedFile
                                    scope.launch {
                                        isImporting = true
                                        importDone = 0
                                        importTotal = 0
                                        importStatus = "Reading messages.json…"
                                        val res = importer.importFromFolder(folder) { done, total ->
                                            importDone = done
                                            importTotal = total
                                            importStatus = "Encrypting $done / $total"
                                        }
                                        isImporting = false
                                        if (res.isSuccess) {
                                            val info = res.getOrThrow()
                                            importStatus = "Imported ${info.totalInFile} messages & ${info.mediaEncryptedCount} media files!"
                                            repository.notifyMessagesChanged()
                                        } else {
                                            bannerError = res.exceptionOrNull()?.message ?: "Import failed."
                                            importStatus = null
                                        }
                                    }
                                }
                            },
                            onDismissImportStatus = { importStatus = null },
                            onLockNowClick = { lockAndWipeMemory() },
                            onSignOutClick = {
                                repository.signOut()
                                lockAndWipeMemory()
                            },
                            onMediaClick = { msg ->
                                val key = msg.mediaKeyBase64 ?: return@DesktopChatScreen
                                scope.launch(Dispatchers.IO) {
                                    if (msg.type == MessageType.PHOTO) {
                                        val bytes = mediaStore.decryptToBytes(msg.id, key)
                                        if (bytes != null) viewerImageBytes = bytes
                                        else bannerError = "Photo file is not available locally."
                                    } else {
                                        val temp = mediaStore.decryptToTempFile(msg.id, key, msg.fileName, msg.mimeType)
                                        if (temp != null) {
                                            runCatching { Desktop.getDesktop().open(temp) }
                                                .onFailure { bannerError = "No app found to open ${msg.fileName ?: "file"}." }
                                        } else {
                                            bannerError = "Media file is not available locally."
                                        }
                                    }
                                }
                            },
                            onDismissImageViewer = { viewerImageBytes = null },
                            onRetryMessage = { id -> scope.launch { repository.retryMessage(id) } },
                            onDeleteForBoth = { id -> scope.launch { repository.deleteForBoth(id) } },
                            onDismissError = { bannerError = null }
                        )
                    }
                }
            }
        }
    }
}

private object ChatMateTrayPainter : Painter() {
    override val intrinsicSize: Size = Size(64f, 64f)
    override fun DrawScope.onDraw() {
        drawCircle(color = Color(0xFF4B48D6))
        drawCircle(
            color = Color(0xFFF5F5F5),
            radius = size.minDimension * 0.22f
        )
    }
}
