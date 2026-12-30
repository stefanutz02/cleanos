package com.stefanvasilescu.tvlauncher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.stefanvasilescu.tvlauncher.GRID_COLUMNS
import com.stefanvasilescu.tvlauncher.LauncherState
import com.stefanvasilescu.tvlauncher.Section
import com.stefanvasilescu.tvlauncher.data.AppEntry
import com.stefanvasilescu.tvlauncher.data.Art
import com.stefanvasilescu.tvlauncher.data.ArtKey

private val TileFill = Color(0xFF1C2230)

@Composable
fun AppTile(app: AppEntry, art: Art, focused: Boolean, width: Dp, scale: Float = 1.09f, dimmed: Boolean = false) {
    val image = rememberArt(art, ArtKey.Tile(app))
    val fade = fadeFor(image)
    Spacer(
        Modifier.focusFrame(focused, 12.dp, scale).size(width, width * 9 / 16).drawBehind {
            if (fade.value < 1f) drawRect(TileFill)
            image.value?.let { drawCropped(it, fade.value) }
            if (dimmed) drawRect(Ink.copy(alpha = 0.55f))
        },
    )
}

/** Row of favourites on glass. Shared by the home screen and the details page. */
@Composable
fun Dock(apps: List<AppEntry>, focusedIndex: Int, moving: AppEntry?, art: Art) {
    Row(
        Modifier.glass(26.dp).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        apps.forEachIndexed { i, app ->
            key(app.pkg) {
                AppTile(app, art, focused = i == focusedIndex, width = 112.dp, scale = if (moving == app) 1.18f else 1.09f)
            }
        }
    }
}

private val TileWidth = 156.dp
private val TileGap = 21.dp
private val RowHeight = 130.dp

@Composable
fun AppGrid(state: LauncherState, art: Art) {
    val focusedRow = state.gridIndex / GRID_COLUMNS
    val rows = (state.gridCount + GRID_COLUMNS - 1) / GRID_COLUMNS
    // Keep the focused row second from the top, without scrolling past the end.
    val target = (focusedRow - 1).coerceIn(0, (rows - 3).coerceAtLeast(0))
    val scroll = remember { Animatable(target.toFloat()) }
    LaunchedEffect(target) { scroll.animateTo(target.toFloat(), glide()) }
    val visible by remember(rows) {
        derivedStateOf {
            val first = scroll.value.toInt()
            (first - 1).coerceAtLeast(0)..(first + 4).coerceAtMost(rows - 1)
        }
    }

    Column(Modifier.fillMaxSize().padding(top = SafeY)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = SafeX), verticalAlignment = Alignment.CenterVertically) {
            Text("All apps", Modifier.weight(1f), style = Type.title)
            Text(
                if (state.moving != null) "Arrows move  ·  Select to finish" else "Hold Select for options",
                style = Type.meta,
            )
        }
        Box(Modifier.padding(top = 6.dp).fillMaxSize().clipToBounds()) {
            Box(Modifier.fillMaxSize().graphicsLayer { translationY = -scroll.value * RowHeight.toPx() }) {
                for (row in visible) key(row) {
                    Row(
                        Modifier.offset(y = RowHeight * row + 14.dp).padding(start = SafeX),
                        horizontalArrangement = Arrangement.spacedBy(TileGap),
                    ) {
                        for (i in row * GRID_COLUMNS until minOf((row + 1) * GRID_COLUMNS, state.gridCount)) {
                            val app = state.grid.getOrNull(i)
                            val focused = state.section == Section.Grid && state.gridIndex == i
                            key(app?.pkg ?: "hidden") {
                                if (app != null) GridCell(app, art, focused, state) else HiddenCell(focused, state)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GridCell(app: AppEntry, art: Art, focused: Boolean, state: LauncherState) {
    Column(Modifier.width(TileWidth)) {
        AppTile(
            app, art, focused, TileWidth,
            scale = if (state.moving == app) 1.14f else 1.07f,
            dimmed = app.pkg in state.saved.hidden,
        )
        CellLabel(app.label, focused)
    }
}

@Composable
private fun HiddenCell(focused: Boolean, state: LauncherState) {
    Column(Modifier.width(TileWidth)) {
        Box(
            Modifier.focusFrame(focused, 12.dp, 1.07f).size(TileWidth, TileWidth * 9 / 16)
                .background(TileFill).glass(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(state.hiddenCount.toString(), style = Type.title)
        }
        CellLabel(if (state.showHidden) "Hide again" else "Show hidden apps", focused)
    }
}

@Composable
private fun CellLabel(text: String, focused: Boolean) {
    Spacer(Modifier.height(9.dp))
    Text(
        text,
        Modifier.fillMaxWidth(),
        style = Type.label,
        color = if (focused) Bright else Soft,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
