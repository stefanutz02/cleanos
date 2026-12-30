package com.stefanvasilescu.tvlauncher.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.stefanvasilescu.tvlauncher.LauncherState
import com.stefanvasilescu.tvlauncher.Overlay
import com.stefanvasilescu.tvlauncher.Section
import com.stefanvasilescu.tvlauncher.data.Art
import com.stefanvasilescu.tvlauncher.data.ArtKey
import com.stefanvasilescu.tvlauncher.data.Extra
import com.stefanvasilescu.tvlauncher.data.Title
import kotlinx.coroutines.delay

@Composable
fun LauncherScreen(state: LauncherState, art: Art, extras: Map<Title, Extra>) {
    val inGrid = state.section == Section.Grid
    val page = animateFloatAsState(if (inGrid) 1f else 0f, glide(), label = "page")
    // The grid is composed shortly after start, off screen, so opening it is instant.
    var gridReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(1_500); gridReady = true }

    val ambient = when (state.section) {
        Section.Header, Section.Hero -> state.hero.getOrNull(state.heroIndex)?.wideArt
        else -> state.focusedApp?.let { ArtKey.Tile(it) }
    }

    Box(Modifier.fillMaxSize()) {
        Backdrop(art, ambient)
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                // Slide only. Fading a full page would need an off-screen layer, too slow at 1080p.
                translationY = -page.value * size.height
                alpha = if (page.value > 0.999f) 0f else 1f
            },
        ) { Home(state, art) }
        if (gridReady || inGrid) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    translationY = (1f - page.value) * size.height
                    alpha = if (page.value < 0.001f) 0f else 1f
                },
            ) { AppGrid(state, art) }
        }
        AnimatedContent(
            state.overlay,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
            label = "overlay",
        ) { overlay ->
            Box(Modifier.fillMaxSize()) { overlay?.let { OverlayContent(it, state, art, extras) } }
        }
    }
    Announce(state)
}

@Composable
private fun Home(state: LauncherState, art: Art) {
    Column(Modifier.fillMaxSize().padding(vertical = SafeY), horizontalAlignment = Alignment.CenterHorizontally) {
        Header(state, Modifier.padding(horizontal = SafeX))
        Spacer(Modifier.height(22.dp))
        if (state.hero.isEmpty()) {
            Spacer(Modifier.height(266.dp))
        } else {
            key(state.feed) {
                HeroRow(state.hero, state.heroIndex, state.section == Section.Hero, art)
            }
        }
        Spacer(Modifier.height(16.dp))
        if (state.dock.isNotEmpty()) {
            val inDock = state.section == Section.Dock
            Dock(state.dock, if (inDock) state.dockIndex else -1, state.moving, art)
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    inDock && state.moving != null -> "Left and Right move  ·  Select to finish"
                    inDock -> state.dock.getOrNull(state.dockIndex)?.label.orEmpty()
                    else -> "All apps below"
                },
                style = Type.meta,
                color = if (inDock) Bright else Faint,
            )
        }
    }
}

/** Focus is drawn by us, so tell the screen reader about it ourselves. */
@Composable
private fun Announce(state: LauncherState) {
    val view = LocalView.current
    val text = when (val o = state.overlay) {
        is Overlay.AppMenu -> o.actions.getOrNull(state.overlayIndex)?.label
        is Overlay.ReplaceInDock -> state.dock.getOrNull(state.overlayIndex)?.label
        is Overlay.Details -> "${o.title.name}. ${o.title.overview}"
        null -> when (state.section) {
            Section.Header -> if (state.gearFocused) "Fire TV settings" else state.feed.label
            Section.Hero -> state.hero.getOrNull(state.heroIndex)?.name
            else -> state.focusedApp?.label ?: "Hidden apps"
        }
    }
    @Suppress("DEPRECATION")
    LaunchedEffect(text) { text?.let(view::announceForAccessibility) }
}
