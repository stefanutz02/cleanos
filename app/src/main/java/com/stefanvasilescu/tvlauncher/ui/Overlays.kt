package com.stefanvasilescu.tvlauncher.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.stefanvasilescu.tvlauncher.AppAction
import com.stefanvasilescu.tvlauncher.LauncherState
import com.stefanvasilescu.tvlauncher.Overlay
import com.stefanvasilescu.tvlauncher.data.AppEntry
import com.stefanvasilescu.tvlauncher.data.Art
import com.stefanvasilescu.tvlauncher.data.ArtKey
import com.stefanvasilescu.tvlauncher.data.Extra
import com.stefanvasilescu.tvlauncher.data.Title
import com.stefanvasilescu.tvlauncher.data.backdrop

@Composable
fun OverlayContent(overlay: Overlay, state: LauncherState, art: Art, extras: Map<Title, Extra>) {
    when (overlay) {
        is Overlay.AppMenu ->
            Menu(overlay.app, art, overlay.app.label, overlay.actions.map(AppAction::label), state.overlayIndex)
        is Overlay.ReplaceInDock ->
            Menu(overlay.app, art, "The dock is full. Replace:", state.dock.map { it.label }, state.overlayIndex)
        is Overlay.Details -> Details(overlay.title, extras[overlay.title], state, art)
    }
}

@Composable
private fun Menu(app: AppEntry, art: Art, heading: String, items: List<String>, index: Int) {
    Box(Modifier.fillMaxSize().background(Color(0xA6000000)), contentAlignment = Alignment.Center) {
        Row(
            Modifier.glassPanel(24.dp).padding(22.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppTile(app, art, focused = false, width = 176.dp)
            Column(Modifier.width(230.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    heading, Modifier.padding(start = 14.dp, bottom = 7.dp),
                    style = Type.card, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                items.forEachIndexed { i, item -> MenuRow(item, i == index) }
            }
        }
    }
}

@Composable
private fun MenuRow(label: String, focused: Boolean) {
    val fill by animateColorAsState(if (focused) Bright else Color.White.copy(alpha = 0f), glide(), label = "row")
    Box(
        Modifier.fillMaxWidth().height(34.dp).background(fill, RoundedCornerShape(11.dp)).padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(label, style = Type.label, color = if (focused) Ink else Bright, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Details(title: Title, extra: Extra?, state: LauncherState, art: Art) {
    val key = backdrop(title)
    val base = rememberArt(art, key)
    val sharp = rememberArt(art, key?.copy(size = "w1280"))
    val baseFade = fadeFor(base)
    val sharpFade = fadeFor(sharp)

    Box(Modifier.fillMaxSize()) {
        Backdrop(art, key)
        // Artwork fades into the background on its left and bottom edges.
        Spacer(
            Modifier.align(Alignment.TopEnd).width(600.dp).height(338.dp)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val left = Brush.horizontalGradient(0f to Color.Transparent, 0.6f to Color.Black)
                    val bottom = Brush.verticalGradient(0.45f to Color.Black, 1f to Color.Transparent)
                    onDrawBehind {
                        if (sharpFade.value < 1f) base.value?.let { drawCropped(it, baseFade.value) }
                        sharp.value?.let { drawCropped(it, sharpFade.value) }
                        drawRect(left, blendMode = BlendMode.DstIn)
                        drawRect(bottom, blendMode = BlendMode.DstIn)
                    }
                },
        )
        Column(Modifier.fillMaxHeight().padding(horizontal = SafeX, vertical = SafeY)) {
            Spacer(Modifier.height(44.dp))
            Column(Modifier.width(500.dp).weight(1f)) {
                Text(title.name, style = Type.display, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                Text(title.meta, style = Type.meta)
                extra?.facts?.takeIf { it.isNotEmpty() }?.let { Text(it, style = Type.meta) }
                extra?.tagline?.takeIf { it.isNotEmpty() }?.let {
                    Text(it, Modifier.padding(top = 12.dp), style = Type.card)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    title.overview.ifEmpty { "No description available." },
                    style = Type.body, maxLines = 6, overflow = TextOverflow.Ellipsis,
                )
                extra?.cast?.takeIf { it.isNotEmpty() }?.let {
                    Text("With $it", Modifier.padding(top = 10.dp), style = Type.meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text("Open an app to look for it", Modifier.padding(start = 4.dp, bottom = 8.dp), style = Type.meta)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Dock(state.dock, state.overlayIndex, null, art)
                Text(
                    "This product uses the TMDB API but is not endorsed or certified by TMDB.",
                    Modifier.padding(start = 20.dp),
                    style = Type.meta, color = Faint,
                )
            }
        }
    }
}
