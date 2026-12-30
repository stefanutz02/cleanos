package com.stefanvasilescu.tvlauncher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.stefanvasilescu.tvlauncher.HeroItem
import com.stefanvasilescu.tvlauncher.data.Art
import com.stefanvasilescu.tvlauncher.data.ArtKey
import com.stefanvasilescu.tvlauncher.data.backdrop
import com.stefanvasilescu.tvlauncher.data.poster
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

private val CardHeight = 216.dp
private val PosterWidth = 144.dp
private val WideWidth = 384.dp
private val Gap = 16.dp
private val HeroHeight = 266.dp
private val CardRadius = 16.dp

val HeroItem.name get() = when (this) {
    is HeroItem.Film -> title.name
    is HeroItem.App -> app.label
}
private val HeroItem.meta get() = when (this) {
    is HeroItem.Film -> title.meta
    is HeroItem.App -> "Favourite app"
}
private val HeroItem.id get() = when (this) {
    is HeroItem.Film -> "${title.tv}${title.id}"
    is HeroItem.App -> app.pkg
}
val HeroItem.wideArt: ArtKey? get() = when (this) {
    is HeroItem.Film -> backdrop(title)
    is HeroItem.App -> ArtKey.Tile(app, large = true)
}
private val HeroItem.posterArt: ArtKey? get() = when (this) {
    is HeroItem.Film -> poster(title)
    is HeroItem.App -> ArtKey.Poster(app)
}

/** How wide open card [i] is while the focus sits at (fractional) position [pos]. */
private fun openness(i: Int, pos: Float) = (1f - abs(i - pos)).coerceIn(0f, 1f)

/**
 * The row is driven by a single animated number, the focus position. Card widths and offsets are
 * derived from it during layout, so moving never recomposes and nothing can jump.
 */
@Composable
fun HeroRow(items: List<HeroItem>, index: Int, focused: Boolean, art: Art, modifier: Modifier = Modifier) {
    val pos = remember { Animatable(index.toFloat()) }
    LaunchedEffect(index) { pos.animateTo(index.toFloat(), glide()) }
    val ring = animateFloatAsState(if (focused) 1f else 0f, glide(), label = "hero")
    val shown by remember(items) {
        derivedStateOf {
            val first = floor(pos.value).toInt()
            (first - 5).coerceAtLeast(0)..(first + 5).coerceAtMost(items.lastIndex)
        }
    }

    Layout(
        modifier = modifier.fillMaxWidth(),
        content = { for (i in shown) key(items[i].id) { HeroCard(items[i], art, ring) { openness(i, pos.value) } } },
    ) { measurables, constraints ->
        val p = pos.value
        val first = shown.first
        val poster = PosterWidth.toPx()
        val extra = WideWidth.toPx() - poster
        val step = poster + Gap.toPx()
        val margin = SafeX.toPx()
        val total = step * items.size - Gap.toPx() + extra
        val scroll = (p * step).coerceIn(0f, (total - (constraints.maxWidth - margin * 2)).coerceAtLeast(0f))
        val height = HeroHeight.roundToPx()
        val left = floor(p).toInt()
        val placeables = measurables.mapIndexed { n, measurable ->
            measurable.measure(Constraints.fixed((poster + extra * openness(first + n, p)).roundToInt(), height))
        }
        layout(constraints.maxWidth, height) {
            placeables.forEachIndexed { n, placeable ->
                val i = first + n
                var x = margin + i * step - scroll
                if (left < i) x += extra * openness(left, p)
                if (left + 1 < i) x += extra * openness(left + 1, p)
                placeable.place(x.roundToInt(), 0)
            }
        }
    }
}

private val placeholder = Brush.linearGradient(listOf(Color(0xFF2A3244), Color(0xFF161B27)))
private val sheen = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.07f), 0.4f to Color.Transparent)

@Composable
private fun HeroCard(
    item: HeroItem,
    art: Art,
    ring: androidx.compose.runtime.State<Float>,
    open: () -> Float,
) {
    val posterImage = rememberArt(art, item.posterArt)
    val wideImage = rememberArt(art, item.wideArt)
    val posterFade = fadeFor(posterImage)
    val wideFade = fadeFor(wideImage)
    val shape = remember { RoundedCornerShape(CardRadius) }

    Layout(
        modifier = Modifier.graphicsLayer {
            val s = 1f + 0.025f * open() * ring.value
            scaleX = s
            scaleY = s
        },
        content = {
            Spacer(
                Modifier
                    .drawBehind { drawFocusRing(ring.value * ((open() - 0.5f) * 2f).coerceIn(0f, 1f), CardRadius) }
                    .graphicsLayer {
                        clip = true
                        this.shape = shape
                    }
                    .drawBehind {
                        val wide = open() * wideFade.value
                        if (posterFade.value < 1f && wide < 1f) drawRect(placeholder)
                        if (wide < 1f) posterImage.value?.let { drawCropped(it, posterFade.value) }
                        wideImage.value?.let { drawCropped(it, wide) }
                        drawRect(sheen)
                    },
            )
            // Two titles with constant widths: only their alpha animates, text is never re-laid out.
            Text(
                item.name,
                Modifier.graphicsLayer { alpha = 1f - (open() * 2f).coerceAtMost(1f) },
                style = Type.meta, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                item.name,
                Modifier.graphicsLayer { alpha = (open() * 2f - 1f).coerceAtLeast(0f) },
                style = Type.card, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                item.meta,
                Modifier.graphicsLayer { alpha = (open() * 2f - 1f).coerceAtLeast(0f) },
                style = Type.meta, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        },
    ) { (card, small, large, meta), constraints ->
        val cardHeight = CardHeight.roundToPx()
        val cardPlaceable = card.measure(Constraints.fixed(constraints.maxWidth, cardHeight))
        val narrow = Constraints(maxWidth = PosterWidth.roundToPx())
        val wide = Constraints(maxWidth = WideWidth.roundToPx())
        val smallPlaceable = small.measure(narrow)
        val largePlaceable = large.measure(wide)
        val metaPlaceable = meta.measure(wide)
        layout(constraints.maxWidth, constraints.maxHeight) {
            val top = cardHeight + 9.dp.roundToPx()
            cardPlaceable.place(0, 0)
            smallPlaceable.place(2.dp.roundToPx(), top)
            largePlaceable.place(2.dp.roundToPx(), top)
            metaPlaceable.place(2.dp.roundToPx(), top + largePlaceable.height + 1.dp.roundToPx())
        }
    }
}
