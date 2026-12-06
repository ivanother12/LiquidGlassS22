package com.example.liquidglass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var isDark by remember { mutableStateOf(true) }
            LiquidGlassTheme(darkTheme = isDark) {
                GlassPlaygroundScreen(
                    isDark = isDark,
                    onToggleDark = { isDark = it }
                )
            }
        }
    }
}

@Composable
private fun GlassPlaygroundScreen(
    isDark: Boolean,
    onToggleDark: (Boolean) -> Unit
) {
    val context = LocalContext.current
    var rootOffset by remember { mutableStateOf(Offset.Zero) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var refraction by remember { mutableFloatStateOf(28f) }
    var blur by remember { mutableFloatStateOf(8f) }

    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    var customWallpaper by remember { mutableStateOf<Bitmap?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedImageUri = uri
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootOffset = it.positionInRoot() }
    ) {
        val widthPx = max(constraints.maxWidth, 1)
        val heightPx = max(constraints.maxHeight, 1)

        val auroraBitmap = remember(widthPx, heightPx) {
            createAuroraWallpaper(widthPx, heightPx)
        }

        LaunchedEffect(selectedImageUri, widthPx, heightPx) {
            val uri = selectedImageUri
            customWallpaper = if (uri == null) {
                null
            } else {
                withContext(Dispatchers.IO) {
                    loadCroppedWallpaper(context, uri, widthPx, heightPx)
                }
            }
        }

        val activeBackdrop = customWallpaper ?: auroraBitmap

        Image(
            bitmap = activeBackdrop.asImageBitmap(),
            contentDescription = "Wallpaper backdrop",
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize()
        )

        val baseTokens = LocalGlassTokens.current
        val liveTokens = baseTokens.copy(
            refractionStrength = refraction,
            blurSpread = blur
        )

        val textColor = if (isDark) Color.White else Color(0xFF0A0F1A)

        // Draggable Liquid Glass Card
        LiquidGlassCard(
            backdropBitmap = activeBackdrop,
            backdropRootOffset = rootOffset,
            tokens = liveTokens,
            modifier = Modifier
                .align(Alignment.Center)
                .offset { IntOffset(dragOffset.x.roundToInt(), dragOffset.y.roundToInt()) }
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        dragOffset += dragAmount
                    }
                }
                .fillMaxWidth(0.86f)
        ) {
            Column {
                Text(
                    text = "Liquid Glass • S22",
                    style = MaterialTheme.typography.headlineSmall,
                    color = textColor
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Drag this card across your wallpaper to see real-time AGSL lens refraction.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor.copy(alpha = 0.85f)
                )
            }
        }

        // Bottom Controls Dock
        LiquidGlassCard(
            backdropBitmap = activeBackdrop,
            backdropRootOffset = rootOffset,
            tokens = liveTokens,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .systemBarsPadding()
                .padding(16.dp)
                .fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { imagePicker.launch("image/*") },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = textColor.copy(alpha = 0.18f),
                            contentColor = textColor
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Choose Wallpaper")
                    }

                    if (selectedImageUri != null) {
                        TextButton(
                            onClick = { selectedImageUri = null },
                            colors = ButtonDefaults.textButtonColors(contentColor = textColor)
                        ) {
                            Text("Reset")
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Dark Glass Mode", color = textColor)
                    Switch(checked = isDark, onCheckedChange = onToggleDark)
                }

                Text("Edge Refraction: ${refraction.roundToInt()}px", color = textColor)
                Slider(
                    value = refraction,
                    onValueChange = { refraction = it },
                    valueRange = 0f..60f
                )

                Text("Frosted Blur: ${blur.roundToInt()}", color = textColor)
                Slider(
                    value = blur,
                    onValueChange = { blur = it },
                    valueRange = 0f..18f
                )
            }
        }
    }
}

private fun loadCroppedWallpaper(
    context: Context,
    uri: Uri,
    targetWidth: Int,
    targetHeight: Int
): Bitmap? {
    return try {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val maxSrc = max(info.size.width, info.size.height)
                val maxDst = max(targetWidth, targetHeight)
                if (maxDst > 0 && maxSrc > maxDst * 2) {
                    decoder.setTargetSampleSize((maxSrc / maxDst).coerceAtLeast(2))
                }
            }
        } else {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        } ?: return null

        if (raw.width <= 0 || raw.height <= 0) return null

        val output = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val scale = max(
            targetWidth.toFloat() / raw.width,
            targetHeight.toFloat() / raw.height
        )
        val dx = (targetWidth - raw.width * scale) * 0.5f
        val dy = (targetHeight - raw.height * scale) * 0.5f

        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(dx, dy)
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        canvas.drawBitmap(raw, matrix, paint)

        if (raw != output) {
            raw.recycle()
        }
        output
    } catch (_: Exception) {
        null
    }
}

private fun createAuroraWallpaper(width: Int, height: Int): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    paint.shader = LinearGradient(
        0f, 0f, width.toFloat(), height.toFloat(),
        intArrayOf(0xFF08142E.toInt(), 0xFF1E1145.toInt(), 0xFF072B3B.toInt()),
        null,
        Shader.TileMode.CLAMP
    )
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)

    val blobs = listOf(
        Triple(0.25f, 0.28f, intArrayOf(0xFFFF4D8D.toInt(), 0x00FF4D8D)),
        Triple(0.78f, 0.36f, intArrayOf(0xFF00E5FF.toInt(), 0x0000E5FF)),
        Triple(0.45f, 0.62f, intArrayOf(0xFF7B61FF.toInt(), 0x007B61FF)),
        Triple(0.22f, 0.78f, intArrayOf(0xFFFFB800.toInt(), 0x00FFB800))
    )

    val radius = width * 0.65f
    for ((fx, fy, colors) in blobs) {
        paint.shader = RadialGradient(
            width * fx, height * fy, radius,
            colors, null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(width * fx, height * fy, radius, paint)
    }
    return bmp
}
