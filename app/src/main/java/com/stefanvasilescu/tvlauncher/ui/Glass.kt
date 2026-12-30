package com.stefanvasilescu.tvlauncher.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stefanvasilescu.tvlauncher.data.Art
import com.stefanvasilescu.tvlauncher.data.ArtKey
import kotlin.math.roundToInt

/** 5% overscan-safe margins on a 960x540dp screen. */
val SafeX = 48.dp
val SafeY = 27.dp

val Ink = Color(0xFF07090E)
val Bright = Color.White
val Soft = Color.White.copy(alpha = 0.66f)
val Faint = Color.White.copy(alpha = 0.42f)

object Type {
    val display = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp, color = Bright)
    val title = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp, color = Bright)
    val card = TextStyle(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, color = Bright)
    val label = TextStyle(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, color = Bright)
    val meta = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, color = Soft)
    val body = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, color = Color.White.copy(alpha = 0.82f))
}

fun <T> glide(): FiniteAnimationSpec<T> = spring(Spring.DampingRatioNoBouncy, stiffness = 420f)

private val glassFill = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = 0.17f), Color.White.copy(alpha = 0.07f)),
)
private val glassEdge = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = 0.46f), Color.White.copy(alpha = 0.10f)),
)

/** Fake glass: translucent gradient plus a light edge. Nothing behind it is sampled or blurred. */
fun Modifier.glass(radius: Dp): Modifier {
    val shape = RoundedCornerShape(radius)
    return background(glassFill, shape).border(1.dp, glassEdge, shape)
}

/** Opaque enough to read on top of content, for menus. */
fun Modifier.glassPanel(radius: Dp): Modifier =
    background(Color(0xF0161B27), RoundedCornerShape(radius)).glass(radius)

@Composable
fun rememberArt(art: Art, key: ArtKey?): State<ImageBitmap?> =
    produceState(key?.let(art::peek), key) { value = key?.let { art.load(it) } }

@Composable
fun fadeFor(image: State<ImageBitmap?>): State<Float> =
    animateFloatAsState(if (image.value != null) 1f else 0f, tween(220), label = "art")

/** Draws [image] over the whole area, cropped around its centre. */
fun DrawScope.drawCropped(image: ImageBitmap, alpha: Float) {
    if (alpha <= 0f || size.width < 1f || size.height < 1f) return
    val scale = maxOf(size.width / image.width, size.height / image.height)
    val w = (size.width / scale).roundToInt().coerceIn(1, image.width)
    val h = (size.height / scale).roundToInt().coerceIn(1, image.height)
    drawImage(
        image,
        srcOffset = IntOffset((image.width - w) / 2, (image.height - h) / 2),
        srcSize = IntSize(w, h),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = alpha.coerceAtMost(1f),
    )
}

/** Bright ring just outside the content, with a hairline when not focused. */
fun DrawScope.drawFocusRing(focus: Float, radius: Dp) {
    val hair = 1.dp.toPx()
    drawRoundRect(
        Color.White.copy(alpha = 0.14f),
        topLeft = Offset(hair / 2, hair / 2),
        size = Size(size.width - hair, size.height - hair),
        cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(hair),
    )
    if (focus <= 0.01f) return
    val stroke = 2.5.dp.toPx()
    val gap = 1.5.dp.toPx() + stroke / 2
    drawRoundRect(
        Color.White.copy(alpha = focus.coerceAtMost(1f)),
        topLeft = Offset(-gap, -gap),
        size = Size(size.width + gap * 2, size.height + gap * 2),
        cornerRadius = CornerRadius(radius.toPx() + gap),
        style = Stroke(stroke),
    )
}

/** Scale and ring of a focusable tile. Reads the animation only while drawing. */
@Composable
fun Modifier.focusFrame(focused: Boolean, radius: Dp, scale: Float): Modifier {
    val focus by animateFloatAsState(if (focused) 1f else 0f, glide(), label = "focus")
    val shape = remember(radius) { RoundedCornerShape(radius) }
    return graphicsLayer {
        val s = 1f + (scale - 1f) * focus
        scaleX = s
        scaleY = s
    }
        .drawBehind { drawFocusRing(focus, radius) }
        .graphicsLayer {
            clip = true
            this.shape = shape
        }
}
