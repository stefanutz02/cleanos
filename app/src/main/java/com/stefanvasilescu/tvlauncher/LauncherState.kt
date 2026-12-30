package com.stefanvasilescu.tvlauncher

import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.stefanvasilescu.tvlauncher.data.AppEntry
import com.stefanvasilescu.tvlauncher.data.Feed
import com.stefanvasilescu.tvlauncher.data.Saved
import com.stefanvasilescu.tvlauncher.data.Title

enum class Key { Up, Down, Left, Right, Select, Menu, Back }

enum class Section { Header, Hero, Dock, Grid }

enum class AppAction(val label: String) {
    Open("Open"),
    AddToDock("Add to dock"),
    RemoveFromDock("Remove from dock"),
    Move("Move"),
    Hide("Hide"),
    Unhide("Unhide"),
    Info("App info"),
    Uninstall("Uninstall"),
}

sealed interface HeroItem {
    data class Film(val title: Title) : HeroItem
    data class App(val app: AppEntry) : HeroItem
}

sealed interface Overlay {
    data class AppMenu(val app: AppEntry, val actions: List<AppAction>) : Overlay
    /** The dock is full: pick the app that [app] replaces. */
    data class ReplaceInDock(val app: AppEntry) : Overlay
    data class Details(val title: Title) : Overlay
}

/** Everything the UI asks the system to do. */
interface Host {
    fun launch(app: AppEntry)
    fun info(app: AppEntry)
    fun uninstall(app: AppEntry)
    fun systemSettings()
    fun save(saved: Saved)
    fun feedShown(feed: Feed)
    fun detailsShown(title: Title)
}

const val DOCK_SIZE = 5
const val GRID_COLUMNS = 5

/**
 * The whole screen as one state machine. Remote keys come in through [onKey] and focus is plain
 * data, so it can never get lost when a list changes, and it is trivial to save and restore.
 */
@Stable
class LauncherState(private val host: Host, hasFeeds: Boolean) {
    var apps by mutableStateOf<List<AppEntry>>(emptyList()); private set
    var saved by mutableStateOf(Saved()); private set
    val titles = mutableStateMapOf<Feed, List<Title>>()

    var section by mutableStateOf(Section.Hero); private set
    var headerIndex by mutableIntStateOf(0); private set
    private var heroRaw by mutableIntStateOf(0)
    private var dockRaw by mutableIntStateOf(0)
    private var gridRaw by mutableIntStateOf(0)
    var feed by mutableStateOf(Feed.Explore); private set
    var overlay by mutableStateOf<Overlay?>(null); private set
    var overlayIndex by mutableIntStateOf(0); private set
    var moving by mutableStateOf<AppEntry?>(null); private set
    var showHidden by mutableStateOf(false); private set

    /** Without a TMDB key only the first tab has content, so the others are left out. */
    val feeds: List<Feed> = if (hasFeeds) Feed.entries else listOf(Feed.Explore)
    private val gearIndex = feeds.size
    val gearFocused get() = section == Section.Header && headerIndex == gearIndex

    val dock: List<AppEntry> by derivedStateOf {
        val byPkg = apps.associateBy { it.pkg }
        saved.dock.orEmpty().mapNotNull(byPkg::get).take(DOCK_SIZE)
    }

    private val ordered: List<AppEntry> by derivedStateOf {
        val rank = saved.order.withIndex().associate { it.value to it.index }
        apps.sortedBy { rank[it.pkg] ?: Int.MAX_VALUE }
    }

    val grid: List<AppEntry> by derivedStateOf {
        if (showHidden) ordered else ordered.filter { it.pkg !in saved.hidden }
    }
    val hiddenCount by derivedStateOf { apps.count { it.pkg in saved.hidden } }

    /** The grid ends with a "hidden apps" tile when there is something hidden. */
    val gridCount get() = grid.size + if (hiddenCount > 0) 1 else 0

    val hero: List<HeroItem> by derivedStateOf {
        titles[feed].orEmpty().map(HeroItem::Film).ifEmpty { dock.map(HeroItem::App) }
    }

    val heroIndex get() = heroRaw.coerceIn(0, (hero.size - 1).coerceAtLeast(0))
    val dockIndex get() = dockRaw.coerceIn(0, (dock.size - 1).coerceAtLeast(0))
    val gridIndex get() = gridRaw.coerceIn(0, (gridCount - 1).coerceAtLeast(0))

    val focusedApp: AppEntry?
        get() = when (section) {
            Section.Header -> null
            Section.Hero -> (hero.getOrNull(heroIndex) as? HeroItem.App)?.app
            Section.Dock -> dock.getOrNull(dockIndex)
            Section.Grid -> grid.getOrNull(gridIndex)
        }

    // ---- data in ----

    fun restore(saved: Saved) {
        this.saved = saved
    }

    fun updateApps(list: List<AppEntry>) {
        if (list == apps) return
        keepingFocus {
            apps = list
            if (saved.dock == null && list.isNotEmpty()) save(saved.copy(dock = defaultDock(list)))
        }
        val gone = { app: AppEntry -> list.none { it.pkg == app.pkg } }
        if (moving?.let(gone) == true) moving = null
        when (val o = overlay) {
            is Overlay.AppMenu -> if (gone(o.app)) overlay = null
            is Overlay.ReplaceInDock -> if (gone(o.app)) overlay = null
            else -> Unit
        }
    }

    fun updateTitles(feed: Feed, list: List<Title>) {
        if (list.isEmpty() || list == titles[feed]) return
        val current = (hero.getOrNull(heroIndex) as? HeroItem.Film)?.title
        titles[feed] = list
        if (feed == this.feed) {
            heroRaw = list.indexOfFirst { it.id == current?.id && it.tv == current.tv }.coerceAtLeast(0)
        }
    }

    /** Compact focus position, for restoring after the process was killed. */
    fun saveFocus() = intArrayOf(section.ordinal, headerIndex, heroIndex, dockIndex, gridIndex, feed.ordinal)

    fun restoreFocus(f: IntArray) {
        section = Section.entries[f[0]]
        headerIndex = f[1].coerceIn(0, gearIndex)
        heroRaw = f[2]; dockRaw = f[3]; gridRaw = f[4]
        feed = Feed.entries[f[5]].takeIf { it in feeds } ?: Feed.Explore
    }

    fun goHome() {
        overlay = null
        moving = null
        section = Section.Hero
        heroRaw = 0
    }

    // ---- remote in ----

    fun onKey(key: Key) {
        val o = overlay
        when {
            o != null -> onOverlayKey(o, key)
            moving != null -> onMoveKey(moving!!, key)
            else -> when (section) {
                Section.Header -> onHeaderKey(key)
                Section.Hero -> onHeroKey(key)
                Section.Dock -> onDockKey(key)
                Section.Grid -> onGridKey(key)
            }
        }
    }

    /** Long-press on Select, same as the Menu button. */
    fun onLongSelect() {
        if (overlay == null && moving == null) onKey(Key.Menu)
    }

    private fun onHeaderKey(key: Key) {
        when (key) {
            Key.Left, Key.Right -> {
                headerIndex = (headerIndex + if (key == Key.Left) -1 else 1).coerceIn(0, gearIndex)
                feeds.getOrNull(headerIndex)?.let(::selectFeed)
            }
            Key.Down -> leaveHeader()
            Key.Select -> if (headerIndex == gearIndex) host.systemSettings() else leaveHeader()
            else -> Unit
        }
    }

    private fun leaveHeader() {
        section = if (hero.isNotEmpty()) Section.Hero else if (dock.isNotEmpty()) Section.Dock else Section.Grid
    }

    private fun selectFeed(next: Feed) {
        if (next == feed) return
        feed = next
        heroRaw = 0
        host.feedShown(next)
    }

    private fun onHeroKey(key: Key) {
        when (key) {
            Key.Left -> heroRaw = (heroIndex - 1).coerceAtLeast(0)
            Key.Right -> heroRaw = (heroIndex + 1).coerceAtMost((hero.size - 1).coerceAtLeast(0))
            Key.Up -> toHeader()
            Key.Down -> section = if (dock.isNotEmpty()) Section.Dock else Section.Grid
            Key.Select -> when (val item = hero.getOrNull(heroIndex)) {
                is HeroItem.Film -> openDetails(item.title)
                is HeroItem.App -> host.launch(item.app)
                null -> Unit
            }
            Key.Menu -> when (val item = hero.getOrNull(heroIndex)) {
                is HeroItem.Film -> openDetails(item.title)
                is HeroItem.App -> openMenu(item.app)
                null -> Unit
            }
            Key.Back -> Unit
        }
    }

    private fun toHeader() {
        headerIndex = feeds.indexOf(feed).coerceAtLeast(0)
        section = Section.Header
    }

    private fun onDockKey(key: Key) {
        when (key) {
            Key.Left -> dockRaw = (dockIndex - 1).coerceAtLeast(0)
            Key.Right -> dockRaw = (dockIndex + 1).coerceAtMost((dock.size - 1).coerceAtLeast(0))
            Key.Up -> if (hero.isNotEmpty()) section = Section.Hero else toHeader()
            Key.Down -> if (gridCount > 0) section = Section.Grid
            Key.Select -> dock.getOrNull(dockIndex)?.let(host::launch)
            Key.Menu -> dock.getOrNull(dockIndex)?.let(::openMenu)
            Key.Back -> Unit
        }
    }

    private fun onGridKey(key: Key) {
        val app = grid.getOrNull(gridIndex)
        when (key) {
            Key.Up -> if (gridIndex < GRID_COLUMNS) leaveGrid() else gridRaw = gridIndex - GRID_COLUMNS
            Key.Down, Key.Left, Key.Right -> gridRaw = gridStep(key, gridCount)
            Key.Select -> if (app != null) host.launch(app) else if (hiddenCount > 0) toggleHidden()
            Key.Menu -> app?.let(::openMenu)
            Key.Back -> leaveGrid()
        }
    }

    private fun leaveGrid() {
        if (dock.isNotEmpty()) section = Section.Dock else if (hero.isNotEmpty()) section = Section.Hero else toHeader()
    }

    private fun toggleHidden() {
        showHidden = !showHidden
        gridRaw = gridCount - 1
    }

    private fun gridStep(key: Key, count: Int): Int {
        val i = gridIndex
        return when (key) {
            Key.Left -> if (i % GRID_COLUMNS > 0) i - 1 else i
            Key.Right -> if (i % GRID_COLUMNS < GRID_COLUMNS - 1 && i + 1 < count) i + 1 else i
            Key.Up -> if (i >= GRID_COLUMNS) i - GRID_COLUMNS else i
            // A shorter last row is still reachable from every column.
            Key.Down -> if (i / GRID_COLUMNS < (count - 1) / GRID_COLUMNS) minOf(i + GRID_COLUMNS, count - 1) else i
            else -> i
        }
    }

    private fun onMoveKey(app: AppEntry, key: Key) {
        when (key) {
            Key.Select, Key.Back, Key.Menu -> {
                moving = null
                host.save(saved)
            }
            else -> if (section == Section.Dock) moveInDock(app, key) else moveInGrid(app, key)
        }
    }

    private fun moveInDock(app: AppEntry, key: Key) {
        val target = dockIndex + when (key) { Key.Left -> -1; Key.Right -> 1; else -> return }
        val list = dock.map { it.pkg }.toMutableList()
        if (target !in list.indices) return
        list.remove(app.pkg)
        list.add(target, app.pkg)
        saved = saved.copy(dock = list)
        dockRaw = target
    }

    private fun moveInGrid(app: AppEntry, key: Key) {
        val from = gridIndex
        val to = gridStep(key, grid.size)
        if (to == from) return
        val neighbour = grid[to].pkg
        val list = ordered.map { it.pkg }.toMutableList()
        list.remove(app.pkg)
        list.add(list.indexOf(neighbour) + if (to > from) 1 else 0, app.pkg)
        saved = saved.copy(order = list)
        gridRaw = to
    }

    // ---- overlays ----

    private fun openDetails(title: Title) {
        overlayIndex = 0
        overlay = Overlay.Details(title)
        host.detailsShown(title)
    }

    private fun openMenu(app: AppEntry) {
        overlayIndex = 0
        overlay = Overlay.AppMenu(
            app,
            buildList {
                add(AppAction.Open)
                add(if (dock.any { it.pkg == app.pkg }) AppAction.RemoveFromDock else AppAction.AddToDock)
                add(AppAction.Move)
                add(if (app.pkg in saved.hidden) AppAction.Unhide else AppAction.Hide)
                add(AppAction.Info)
                if (!app.system) add(AppAction.Uninstall)
            },
        )
    }

    private fun onOverlayKey(o: Overlay, key: Key) {
        if (key == Key.Back) {
            overlay = null
            return
        }
        val count = when (o) {
            is Overlay.AppMenu -> o.actions.size
            is Overlay.ReplaceInDock, is Overlay.Details -> dock.size
        }
        val (previous, next) = if (o is Overlay.Details) Key.Left to Key.Right else Key.Up to Key.Down
        when (key) {
            previous -> overlayIndex = (overlayIndex - 1).coerceAtLeast(0)
            next -> overlayIndex = (overlayIndex + 1).coerceAtMost((count - 1).coerceAtLeast(0))
            Key.Select -> when (o) {
                is Overlay.AppMenu -> run(o.app, o.actions[overlayIndex])
                is Overlay.ReplaceInDock -> {
                    val pkgs = dock.map { it.pkg }.toMutableList()
                    if (overlayIndex in pkgs.indices) pkgs[overlayIndex] = o.app.pkg
                    overlay = null
                    save(saved.copy(dock = pkgs))
                }
                is Overlay.Details -> dock.getOrNull(overlayIndex)?.let(host::launch)
            }
            else -> Unit
        }
    }

    private fun run(app: AppEntry, action: AppAction) {
        overlay = null
        val dockPkgs = dock.map { it.pkg }
        when (action) {
            AppAction.Open -> host.launch(app)
            AppAction.Info -> host.info(app)
            AppAction.Uninstall -> host.uninstall(app)
            AppAction.AddToDock -> if (dock.size < DOCK_SIZE) {
                save(saved.copy(dock = dockPkgs + app.pkg, hidden = saved.hidden - app.pkg))
            } else {
                overlayIndex = 0
                overlay = Overlay.ReplaceInDock(app)
            }
            AppAction.RemoveFromDock -> {
                save(saved.copy(dock = dockPkgs - app.pkg))
                leaveEmptySection()
            }
            AppAction.Move -> {
                // The favourites in the hero row mirror the dock, so that is where they move.
                if (section == Section.Hero) section = Section.Dock
                if (section == Section.Dock) dockRaw = dockPkgs.indexOf(app.pkg)
                moving = app
            }
            AppAction.Hide -> {
                save(saved.copy(dock = dockPkgs - app.pkg, hidden = saved.hidden + app.pkg))
                leaveEmptySection()
            }
            AppAction.Unhide -> {
                keepingFocus { save(saved.copy(hidden = saved.hidden - app.pkg)) }
                if (hiddenCount == 0) showHidden = false
            }
        }
    }

    private fun leaveEmptySection() {
        if (section == Section.Hero && hero.isEmpty() || section == Section.Dock && dock.isEmpty()) {
            section = Section.Grid
        }
    }

    private fun save(next: Saved) {
        saved = next
        host.save(next)
    }

    /** Lists may shift under the focus when apps come and go; follow the app, not the index. */
    private inline fun keepingFocus(change: () -> Unit) {
        val inDock = dock.getOrNull(dockIndex)?.pkg
        val inGrid = grid.getOrNull(gridIndex)?.pkg
        change()
        dock.indexOfFirst { it.pkg == inDock }.takeIf { it >= 0 }?.let { dockRaw = it }
        grid.indexOfFirst { it.pkg == inGrid }.takeIf { it >= 0 }?.let { gridRaw = it }
        leaveEmptySection()
    }

    companion object {
        private val PREFERRED = listOf(
            "com.netflix.ninja",
            "com.amazon.firetv.youtube",
            "com.amazon.firebat",
            "com.disney.disneyplus",
            "com.hbo.hbonow",
            "com.apple.atve.amazon.appletv",
            "com.spotify.tv.android",
        )

        fun defaultDock(apps: List<AppEntry>): List<String> {
            val installed = apps.map { it.pkg }
            val rest = apps.sortedBy { it.system }.map { it.pkg }
            return (PREFERRED.filter { it in installed } + rest).distinct().take(DOCK_SIZE)
        }
    }
}
