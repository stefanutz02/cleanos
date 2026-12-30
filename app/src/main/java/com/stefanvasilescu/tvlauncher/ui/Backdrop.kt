package com.stefanvasilescu.tvlauncher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import com.stefanvasilescu.tvlauncher.data.Art
import com.stefanvasilescu.tvlauncher.data.ArtKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate

/** Soft colour wash that follows [source]. One stretched 160x90 bitmap, two while cross-fading. */
@Composable
fun Backdrop(art: Art, source: ArtKey?) {
    val current by rememberUpdatedState(source)
    var from by remember { mutableStateOf<ImageBitmap?>(null) }
    var to by remember { mutableStateOf<ImageBitmap?>(null) }
    val mix = remember { Animatable(1f) }

    LaunchedEffect(art) {
        // conflate: while a fade runs only the latest focus is kept, so quick scrolling stays calm.
        snapshotFlow { current }.conflate().collect {
            delay(90)
            val image = current?.let { art.load(ArtKey.Ambient(it)) } ?: return@collect
            if (image === to) return@collect
            from = to
            mix.snapTo(0f)
            to = image
            mix.animateTo(1f, tween(480, easing = LinearEasing))
            from = null
        }
    }

    Spacer(
        Modifier.fillMaxSize().drawWithCache {
            val empty = Brush.verticalGradient(listOf(Color(0xFF151B28), Ink))
            onDrawBehind {
                val old = from
                val new = to
                if (old == null && (new == null || mix.value < 1f)) drawRect(empty)
                if (mix.value < 1f) old?.let { drawCropped(it, 1f) }
                new?.let { drawCropped(it, mix.value) }
            }
        },
    )
}
