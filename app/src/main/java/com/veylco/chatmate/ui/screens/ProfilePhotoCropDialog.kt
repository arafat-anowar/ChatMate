package com.veylco.chatmate.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.exifinterface.media.ExifInterface
import com.veylco.chatmate.ui.theme.ChatMateColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Interactive circular crop & zoom dialog for profile photos.
 * Handles EXIF orientation properly, pinch-to-zoom (1x..4x), drag-to-pan, and zoom slider.
 */
@Composable
fun ProfilePhotoCropDialog(
    imageUri: Uri,
    onDismiss: () -> Unit,
    onConfirmCropped: (ByteArray) -> Unit
) {
    val context = LocalContext.current
    var sourceBitmap by remember(imageUri) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(imageUri) { mutableStateOf<String?>(null) }

    LaunchedEffect(imageUri) {
        val loaded = withContext(Dispatchers.IO) {
            loadUprightBitmap(context, imageUri)
        }
        if (loaded.isSuccess) {
            sourceBitmap = loaded.getOrThrow()
        } else {
            loadError = loaded.exceptionOrNull()?.message ?: "Could not load photo."
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ChatMateColors.Background)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = ChatMateColors.TextHint)
                }
                Text(
                    text = "Crop & zoom",
                    style = MaterialTheme.typography.titleMedium,
                    color = ChatMateColors.TextPrimary
                )
                TextButton(
                    onClick = {
                        // Reset button handled inside content via state below
                        onDismiss()
                    },
                    enabled = false
                ) {
                    Text("", color = Color.Transparent)
                }
            }

            val bmp = sourceBitmap
            if (bmp == null) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (loadError != null) {
                        Text(loadError.orEmpty(), color = ChatMateColors.Danger)
                    } else {
                        CircularProgressIndicator(color = ChatMateColors.Accent)
                    }
                }
            } else {
                var zoom by remember(bmp) { mutableFloatStateOf(1f) }
                var panX by remember(bmp) { mutableFloatStateOf(0f) }
                var panY by remember(bmp) { mutableFloatStateOf(0f) }

                val density = LocalDensity.current

                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds(),
                    contentAlignment = Alignment.Center
                ) {
                    val containerW = with(density) { maxWidth.toPx() }
                    val containerH = with(density) { maxHeight.toPx() }
                    val cropSizePx = min(containerW, containerH) * 0.78f

                    // Base scale ensures the shorter side of the bitmap always fills the crop circle.
                    val bmpW = bmp.width.toFloat()
                    val bmpH = bmp.height.toFloat()
                    val baseScale = max(cropSizePx / bmpW, cropSizePx / bmpH)

                    fun clampedPan(x: Float, y: Float, z: Float): Pair<Float, Float> {
                        val dispW = bmpW * baseScale * z
                        val dispH = bmpH * baseScale * z
                        val maxX = max(0f, (dispW - cropSizePx) / 2f)
                        val maxY = max(0f, (dispH - cropSizePx) / 2f)
                        return x.coerceIn(-maxX, maxX) to y.coerceIn(-maxY, maxY)
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(bmp, cropSizePx) {
                                detectTransformGestures { _, pan, gestureZoom, _ ->
                                    val nextZoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                                    val (nx, ny) = clampedPan(panX + pan.x, panY + pan.y, nextZoom)
                                    zoom = nextZoom
                                    panX = nx
                                    panY = ny
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val dispW = with(density) { (bmpW * baseScale).toDp() }
                        val dispH = with(density) { (bmpH * baseScale).toDp() }

                        Image(
                            bitmap = remember(bmp) { bmp.asImageBitmap() },
                            contentDescription = "Crop preview",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .size(dispW, dispH)
                                .graphicsLayer {
                                    scaleX = zoom
                                    scaleY = zoom
                                    translationX = panX
                                    translationY = panY
                                }
                        )

                        // Dimmed mask with crisp circular cutout
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        ) {
                            drawRect(color = Color.Black.copy(alpha = 0.68f))
                            val radius = cropSizePx / 2f
                            drawCircle(
                                color = Color.Transparent,
                                radius = radius,
                                center = Offset(size.width / 2f, size.height / 2f),
                                blendMode = BlendMode.Clear
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = 0.9f),
                                radius = radius,
                                center = Offset(size.width / 2f, size.height / 2f),
                                style = Stroke(width = 3f)
                            )
                        }
                    }

                    // Bottom controls overlay
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(ChatMateColors.Background.copy(alpha = 0.88f))
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Pinch to zoom · Drag to position",
                            style = MaterialTheme.typography.labelSmall,
                            color = ChatMateColors.TextHint
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Zoom",
                                style = MaterialTheme.typography.labelSmall,
                                color = ChatMateColors.TextHint
                            )
                            Slider(
                                value = zoom,
                                onValueChange = { next ->
                                    val (nx, ny) = clampedPan(panX, panY, next)
                                    zoom = next
                                    panX = nx
                                    panY = ny
                                },
                                valueRange = 1f..4f,
                                colors = SliderDefaults.colors(
                                    thumbColor = ChatMateColors.Accent,
                                    activeTrackColor = ChatMateColors.Accent,
                                    inactiveTrackColor = ChatMateColors.Border
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    zoom = 1f
                                    panX = 0f
                                    panY = 0f
                                }
                            ) {
                                Text("Reset", color = ChatMateColors.TextHint)
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Button(
                            onClick = {
                                val croppedBytes = cropSquareJpeg(
                                    bitmap = bmp,
                                    baseScale = baseScale,
                                    zoom = zoom,
                                    panX = panX,
                                    panY = panY,
                                    cropSizePx = cropSizePx
                                )
                                onConfirmCropped(croppedBytes)
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ChatMateColors.Accent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text("Set profile photo", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
    }
}

private fun cropSquareJpeg(
    bitmap: Bitmap,
    baseScale: Float,
    zoom: Float,
    panX: Float,
    panY: Float,
    cropSizePx: Float
): ByteArray {
    val totalScale = baseScale * zoom
    val srcCropSize = (cropSizePx / totalScale).coerceAtMost(min(bitmap.width, bitmap.height).toFloat())
    val centerX = bitmap.width / 2f - panX / totalScale
    val centerY = bitmap.height / 2f - panY / totalScale

    val left = (centerX - srcCropSize / 2f).roundToInt()
        .coerceIn(0, (bitmap.width - srcCropSize.roundToInt()).coerceAtLeast(0))
    val top = (centerY - srcCropSize / 2f).roundToInt()
        .coerceIn(0, (bitmap.height - srcCropSize.roundToInt()).coerceAtLeast(0))
    val size = srcCropSize.roundToInt()
        .coerceIn(1, min(bitmap.width - left, bitmap.height - top))

    val square = Bitmap.createBitmap(bitmap, left, top, size, size)
    val scaled = Bitmap.createScaledBitmap(square, 256, 256, true)
    val out = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
    return out.toByteArray()
}

private fun loadUprightBitmap(context: Context, uri: Uri): Result<Bitmap> = runCatching {
    val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: error("Could not open selected image.")

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
    var sample = 1
    while (bounds.outWidth / sample > 1280 || bounds.outHeight / sample > 1280) {
        sample *= 2
    }
    val decoded = BitmapFactory.decodeByteArray(
        raw,
        0,
        raw.size,
        BitmapFactory.Options().apply { inSampleSize = sample }
    ) ?: error("Invalid image file.")

    val orientation = runCatching {
        ByteArrayInputStream(raw).use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.postScale(-1f, 1f)
        }
        else -> return@runCatching decoded
    }
    Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
}
