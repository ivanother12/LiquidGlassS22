package com.example.liquidglass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.intellij.lang.annotations.Language

@Immutable
data class GlassTokens(
    val tintColor: Color,
    val borderStart: Color,
    val borderEnd: Color,
    val cornerRadius: Dp = 28.dp,
    val refractionStrength: Float = 28f,
    val blurSpread: Float = 8f,
    val tintAlpha: Float = 0.16f
)

val LightGlassTokens = GlassTokens(
    tintColor = Color.White,
    borderStart = Color.White.copy(alpha = 0.72f),
    borderEnd = Color.White.copy(alpha = 0.18f),
    tintAlpha = 0.20f
)

val DarkGlassTokens = GlassTokens(
    tintColor = Color(0xFF161D2B),
    borderStart = Color.White.copy(alpha = 0.45f),
    borderEnd = Color.White.copy(alpha = 0.10f),
    tintAlpha = 0.26f
)

val LocalGlassTokens = staticCompositionLocalOf { DarkGlassTokens }

@Composable
fun LiquidGlassTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val tokens = if (darkTheme) DarkGlassTokens else LightGlassTokens
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = Color(0xFF7CC4FF),
            surface = Color(0xFF0A0F1A),
            onSurface = Color.White
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF007AFF),
            surface = Color(0xFFF2F6FC),
            onSurface = Color(0xFF0A0F1A)
        )
    }

    CompositionLocalProvider(LocalGlassTokens provides tokens) {
        MaterialTheme(colorScheme = colorScheme, content = content)
    }
}

@Language("AGSL")
private const val LIQUID_GLASS_AGSL = """
    uniform shader backdrop;
    uniform float2 uSize;
    uniform float uRadius;
    uniform float uRefraction;
    uniform float uBlur;
    uniform half4 uTint;
    uniform float uTintAlpha;

    float sdRoundedBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + r;
        return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    }

    half4 sampleBlur(float2 coord, float spread) {
        half4 sum = half4(0.0);
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                sum += backdrop.eval(coord + float2(float(x), float(y)) * spread);
            }
        }
        return sum / 9.0;
    }

    half4 main(float2 fragCoord) {
        float2 halfSize = uSize * 0.5;
        float2 p = fragCoord - halfSize;
        float d = sdRoundedBox(p, halfSize, uRadius);

        float2 eps = float2(1.0, 0.0);
        float2 normal = normalize(float2(
            sdRoundedBox(p + eps.xy, halfSize, uRadius) - sdRoundedBox(p - eps.xy, halfSize, uRadius),
            sdRoundedBox(p + eps.yx, halfSize, uRadius) - sdRoundedBox(p - eps.yx, halfSize, uRadius)
        ) + float2(1e-4));

        float edgeMask = smoothstep(-32.0, 0.0, d);
        float2 refracted = fragCoord - normal * (edgeMask * uRefraction);

        float dispersion = edgeMask * 2.8;
        half4 rCol = sampleBlur(refracted + normal * dispersion, uBlur);
        half4 gCol = sampleBlur(refracted, uBlur);
        half4 bCol = sampleBlur(refracted - normal * dispersion, uBlur);
        half4 glassColor = half4(rCol.r, gCol.g, bCol.b, 1.0);

        float sheen = smoothstep(0.4, -0.8, (p.x + p.y) / max(uSize.x, uSize.y)) * 0.14;
        glassColor = mix(glassColor, uTint, uTintAlpha) + half4(sheen, sheen, sheen, 0.0);

        float alpha = 1.0 - smoothstep(-1.0, 0.5, d);
        return half4(glassColor.rgb, alpha);
    }
"""

@Composable
fun LiquidGlassCard(
    backdropBitmap: Bitmap?,
    modifier: Modifier = Modifier,
    backdropRootOffset: Offset = Offset.Zero,
    tokens: GlassTokens = LocalGlassTokens.current,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    val radiusPx = with(density) { tokens.cornerRadius.toPx() }
    val shape = RoundedCornerShape(tokens.cornerRadius)
    var cardOffset by remember { mutableStateOf(Offset.Zero) }

    val rimBrush = Brush.linearGradient(listOf(tokens.borderStart, tokens.borderEnd))

    val glassModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backdropBitmap != null) {
        val shader = remember { RuntimeShader(LIQUID_GLASS_AGSL) }
        val bitmapShader = remember(backdropBitmap) {
            BitmapShader(backdropBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        val paint = remember { Paint().apply { isAntiAlias = true } }
        val matrix = remember { Matrix() }

        Modifier
            .onGloballyPositioned { coords ->
                cardOffset = coords.positionInRoot()
            }
            .clip(shape)
            .drawBehind {
                val rel = cardOffset - backdropRootOffset
                matrix.setTranslate(-rel.x, -rel.y)
                bitmapShader.setLocalMatrix(matrix)

                shader.setInputShader("backdrop", bitmapShader)
                shader.setFloatUniform("uSize", size.width, size.height)
                shader.setFloatUniform("uRadius", radiusPx)
                shader.setFloatUniform("uRefraction", tokens.refractionStrength)
                shader.setFloatUniform("uBlur", tokens.blurSpread)
                shader.setFloatUniform(
                    "uTint",
                    tokens.tintColor.red,
                    tokens.tintColor.green,
                    tokens.tintColor.blue,
                    1f
                )
                shader.setFloatUniform("uTintAlpha", tokens.tintAlpha)

                paint.shader = shader
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawRoundRect(
                        0f, 0f, size.width, size.height,
                        radiusPx, radiusPx, paint
                    )
                }
            }
    } else {
        Modifier
            .clip(shape)
            .background(tokens.tintColor.copy(alpha = tokens.tintAlpha + 0.18f))
    }

    Box(
        modifier = modifier
            .then(glassModifier)
            .border(width = 1.2.dp, brush = rimBrush, shape = shape)
            .padding(20.dp),
        content = content
    )
}
