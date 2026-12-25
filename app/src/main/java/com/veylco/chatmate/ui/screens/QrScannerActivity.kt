package com.veylco.chatmate.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeView
import com.journeyapps.barcodescanner.CameraPreview
import com.journeyapps.barcodescanner.DefaultDecoderFactory
import com.veylco.chatmate.ui.theme.ChatMateColors
import com.veylco.chatmate.ui.theme.ChatMateTheme

/**
 * Custom full-screen dark-purple QR scanner using ZXing BarcodeView directly.
 * Never silently closes on camera denial or error — shows an actionable prompt instead.
 */
class QrScannerActivity : ComponentActivity() {

    private var barcodeViewRef: BarcodeView? = null
    private var hasPermission by mutableStateOf(false)
    private var permissionDenied by mutableStateOf(false)
    private var cameraErrorMsg by mutableStateOf<String?>(null)
    private var handledResult = false

    private val cameraPermLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            hasPermission = granted
            permissionDenied = !granted
            if (granted) {
                cameraErrorMsg = null
                barcodeViewRef?.resume()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        enableEdgeToEdge()

        hasPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) {
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        }

        setContent {
            ChatMateTheme {
                QrScannerOverlayScreen(
                    hasPermission = hasPermission,
                    permissionDenied = permissionDenied,
                    cameraErrorMsg = cameraErrorMsg,
                    onBindView = { view -> barcodeViewRef = view },
                    onCameraError = { msg -> cameraErrorMsg = msg },
                    onOpenSettings = {
                        runCatching {
                            startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", packageName, null)
                                )
                            )
                        }
                    },
                    onRetryPermission = {
                        cameraPermLauncher.launch(Manifest.permission.CAMERA)
                    },
                    onScanned = { value ->
                        if (!handledResult && value.isNotBlank()) {
                            handledResult = true
                            val data = Intent().putExtra(EXTRA_QR_TEXT, value)
                            setResult(Activity.RESULT_OK, data)
                            finish()
                        }
                    },
                    onClose = {
                        val err = cameraErrorMsg ?: if (permissionDenied) "Camera permission is required to scan QR code." else null
                        val data = if (err != null) Intent().putExtra(EXTRA_QR_ERROR, err) else null
                        setResult(Activity.RESULT_CANCELED, data)
                        finish()
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        hasPermission = granted
        if (granted) {
            permissionDenied = false
            runCatching { barcodeViewRef?.resume() }
                .onFailure { err -> cameraErrorMsg = err.message ?: "Failed to open camera." }
        }
    }

    override fun onPause() {
        runCatching { barcodeViewRef?.pause() }
        super.onPause()
    }

    companion object {
        const val EXTRA_QR_TEXT = "extra_qr_text"
        const val EXTRA_QR_ERROR = "extra_qr_error"
    }
}

@Composable
private fun QrScannerOverlayScreen(
    hasPermission: Boolean,
    permissionDenied: Boolean,
    cameraErrorMsg: String?,
    onBindView: (BarcodeView) -> Unit,
    onCameraError: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onRetryPermission: () -> Unit,
    onScanned: (String) -> Unit,
    onClose: () -> Unit
) {
    var torchOn by remember { mutableStateOf(false) }
    var scannerView by remember { mutableStateOf<BarcodeView?>(null) }

    val transition = rememberInfiniteTransition(label = "scanline")
    val scanProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scanProgress"
    )

    DisposableEffect(Unit) {
        onDispose {
            runCatching { scannerView?.pause() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Live camera preview via BarcodeView directly (stable on all Android/Samsung builds)
        if (hasPermission && cameraErrorMsg == null) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    BarcodeView(ctx).apply {
                        decoderFactory = DefaultDecoderFactory(listOf(BarcodeFormat.QR_CODE))
                        cameraSettings = cameraSettings.apply {
                            isAutoFocusEnabled = true
                            isContinuousFocusEnabled = true
                        }
                        addStateListener(object : CameraPreview.StateListener {
                            override fun previewSized() {}
                            override fun previewStarted() {}
                            override fun previewStopped() {}
                            override fun cameraError(error: Exception?) {
                                onCameraError(error?.message ?: "Could not start camera preview.")
                            }
                            override fun cameraClosed() {}
                        })
                        decodeContinuous(
                            BarcodeCallback { result ->
                                val text = result?.text
                                if (!text.isNullOrBlank()) {
                                    onScanned(text)
                                }
                            }
                        )
                        scannerView = this
                        onBindView(this)
                        post {
                            runCatching { resume() }
                                .onFailure { err -> onCameraError(err.message ?: "Failed to start camera.") }
                        }
                    }
                }
            )
        }

        // Translucent dark scrim + crisp rounded cutout + glowing purple brackets + animated scan line
        Canvas(modifier = Modifier.fillMaxSize()) {
            val frameSize = size.minDimension * 0.68f
            val left = (size.width - frameSize) / 2f
            val top = (size.height - frameSize) / 2f - size.height * 0.04f
            val radius = 26.dp.toPx()

            val fullPath = Path().apply {
                addRect(Rect(0f, 0f, size.width, size.height))
            }
            val cutoutPath = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = left,
                        top = top,
                        right = left + frameSize,
                        bottom = top + frameSize,
                        cornerRadius = CornerRadius(radius, radius)
                    )
                )
            }
            val overlayPath = Path.combine(PathOperation.Difference, fullPath, cutoutPath)
            drawPath(overlayPath, color = Color(0xB808080E))

            // Subtle frame border
            drawRoundRect(
                color = Color.White.copy(alpha = 0.16f),
                topLeft = Offset(left, top),
                size = Size(frameSize, frameSize),
                cornerRadius = CornerRadius(radius, radius),
                style = Stroke(width = 1.5.dp.toPx())
            )

            // Purple corner brackets
            val cornerLen = 34.dp.toPx()
            val strokePx = 4.5.dp.toPx()
            val accent = Color(0xFF706BF5)
            val right = left + frameSize
            val bottom = top + frameSize
            val cr = radius

            // Top-left
            val tl = Path().apply {
                moveTo(left, top + cornerLen)
                lineTo(left, top + cr)
                quadraticTo(left, top, left + cr, top)
                lineTo(left + cornerLen, top)
            }
            drawPath(tl, accent, style = Stroke(strokePx, cap = StrokeCap.Round))

            // Top-right
            val tr = Path().apply {
                moveTo(right - cornerLen, top)
                lineTo(right - cr, top)
                quadraticTo(right, top, right, top + cr)
                lineTo(right, top + cornerLen)
            }
            drawPath(tr, accent, style = Stroke(strokePx, cap = StrokeCap.Round))

            // Bottom-left
            val bl = Path().apply {
                moveTo(left, bottom - cornerLen)
                lineTo(left, bottom - cr)
                quadraticTo(left, bottom, left + cr, bottom)
                lineTo(left + cornerLen, bottom)
            }
            drawPath(bl, accent, style = Stroke(strokePx, cap = StrokeCap.Round))

            // Bottom-right
            val br = Path().apply {
                moveTo(right - cornerLen, bottom)
                lineTo(right - cr, bottom)
                quadraticTo(right, bottom, right, bottom - cr)
                lineTo(right, bottom - cornerLen)
            }
            drawPath(br, accent, style = Stroke(strokePx, cap = StrokeCap.Round))

            // Animated glowing purple scan line
            val pad = 16.dp.toPx()
            val lineY = top + pad + (frameSize - pad * 2f) * scanProgress
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFF706BF5),
                        Color(0xFFB4B1FF),
                        Color(0xFF706BF5),
                        Color.Transparent
                    ),
                    startX = left + pad,
                    endX = right - pad
                ),
                start = Offset(left + pad, lineY),
                end = Offset(right - pad, lineY),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // Top glass header (Close + Title + Torch)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Close scanner",
                    tint = Color.White,
                    modifier = Modifier.size(21.dp)
                )
            }

            Text(
                text = "Scan QR code",
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )

            IconButton(
                onClick = {
                    val next = !torchOn
                    torchOn = next
                    runCatching {
                        scannerView?.setTorch(next)
                    }
                },
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (torchOn) ChatMateColors.Accent.copy(alpha = 0.85f)
                        else Color.Black.copy(alpha = 0.45f)
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            ) {
                Icon(
                    imageVector = if (torchOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                    contentDescription = "Toggle flashlight",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (!hasPermission || cameraErrorMsg != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xE614141C))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (cameraErrorMsg != null) "Camera unavailable" else "Camera permission required",
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = cameraErrorMsg ?: if (permissionDenied) {
                        "Allow Camera permission for Screen Recorder in App Settings so you can scan ChatMate Web QR codes."
                    } else {
                        "Grant Camera permission to scan the QR code on ChatMate Web."
                    },
                    color = Color(0xFFB8B8C6),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = if (permissionDenied) onOpenSettings else onRetryPermission,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ChatMateColors.Accent)
                ) {
                    Text(if (permissionDenied) "Open App Settings" else "Allow Camera", color = Color.White)
                }
            }
        }

        // Bottom floating instruction pill
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xD9121218))
                    .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Point your camera at the QR code on ChatMate Web",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = Color(0xFF3DDC84),
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "End-to-end encrypted linking",
                        color = Color(0xFFB5B5C2),
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}
