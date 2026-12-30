package com.stefanvasilescu.tvlauncher

import com.stefanvasilescu.tvlauncher.data.AppEntry
import com.stefanvasilescu.tvlauncher.data.Feed
import com.stefanvasilescu.tvlauncher.data.Saved
import com.stefanvasilescu.tvlauncher.data.Title
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherStateTest {
    private val launched = mutableListOf<String>()
    private var written: Saved? = null
    private val host = object : Host {
        override fun launch(app: AppEntry) { launched += app.pkg }
        override fun info(app: AppEntry) = Unit
        override fun uninstall(app: AppEntry) = Unit
        override fun systemSettings() { launched += "settings" }
        override fun save(saved: Saved) { written = saved }
        override fun feedShown(feed: Feed) = Unit
        override fun detailsShown(title: Title) = Unit
    }

    private fun app(n: Int) = AppEntry("p$n", "a", "App $n", system = false, updated = 0)
    private fun state(count: Int = 12) = LauncherState(host, hasFeeds = false).apply { updateApps(List(count, ::app)) }
    private fun LauncherState.press(vararg keys: Key) = keys.forEach(::onKey)
    private fun LauncherState.choose(action: AppAction) {
        val menu = overlay as Overlay.AppMenu
        repeat(menu.actions.indexOf(action)) { onKey(Key.Down) }
        onKey(Key.Select)
    }

    @Test fun firstRunFillsDock() {
        assertEquals(listOf("p0", "p1", "p2", "p3", "p4"), state().dock.map { it.pkg })
        assertEquals(5, written?.dock?.size)
    }

    @Test fun backOnHomeDoesNothing() {
        val s = state()
        s.press(Key.Back)
        assertEquals(Section.Hero, s.section)
        s.press(Key.Down, Key.Back)
        assertEquals(Section.Dock, s.section)
    }

    @Test fun dockToGridAndBack() {
        val s = state()
        s.press(Key.Down, Key.Right, Key.Down, Key.Down, Key.Down, Key.Down)
        assertEquals(10, s.gridIndex)
        s.press(Key.Back)
        assertEquals(Section.Dock, s.section)
        assertEquals(1, s.dockIndex)
    }

    @Test fun shortLastRowIsReachable() {
        val s = state()
        s.press(Key.Down, Key.Down, Key.Right, Key.Right, Key.Right, Key.Right, Key.Down, Key.Down)
        assertEquals(11, s.gridIndex)
    }

    @Test fun moveInGridKeepsFocusOnApp() {
        val s = state()
        s.press(Key.Down, Key.Down, Key.Menu)
        s.choose(AppAction.Move)
        s.press(Key.Right, Key.Down, Key.Select)
        assertEquals("p0", s.focusedApp?.pkg)
        assertEquals(6, s.gridIndex)
        assertEquals("p1", s.grid[0].pkg)
        assertEquals("p0", written!!.order[6])
        assertNull(s.moving)
    }

    @Test fun fullDockAsksWhatToReplace() {
        val s = state()
        s.press(Key.Down, Key.Down, Key.Down, Key.Menu)
        s.choose(AppAction.AddToDock)
        assertTrue(s.overlay is Overlay.ReplaceInDock)
        s.press(Key.Down, Key.Select)
        assertEquals(listOf("p0", "p5", "p2", "p3", "p4"), s.dock.map { it.pkg })
    }

    @Test fun hideAndUnhide() {
        val s = state()
        s.press(Key.Down, Key.Down, Key.Menu)
        s.choose(AppAction.Hide)
        assertEquals("p1", s.focusedApp?.pkg)
        assertEquals(4, s.dock.size)
        assertEquals(12, s.gridCount)
        s.press(Key.Down, Key.Down, Key.Right, Key.Select)
        assertTrue(s.showHidden)
        assertEquals(13, s.gridCount)
        s.press(Key.Up, Key.Up, Key.Left, Key.Left, Key.Menu)
        s.choose(AppAction.Unhide)
        assertEquals("p0", s.focusedApp?.pkg)
        assertEquals(12, s.gridCount)
    }

    @Test fun focusFollowsAppWhenAnotherIsRemoved() {
        val s = state()
        s.press(Key.Down, Key.Down, Key.Right, Key.Right)
        s.updateApps(List(12, ::app).filter { it.pkg != "p0" })
        assertEquals("p2", s.focusedApp?.pkg)
    }

    @Test fun removingWholeDockLeavesNoDeadFocus() {
        val s = state(1)
        s.press(Key.Menu)
        s.choose(AppAction.RemoveFromDock)
        assertEquals(Section.Grid, s.section)
        s.press(Key.Back)
        assertEquals(Section.Header, s.section)
        s.press(Key.Down, Key.Select)
        assertEquals(listOf("p0"), launched)
    }

    @Test fun focusSurvivesProcessDeath() {
        val s = state()
        s.press(Key.Down, Key.Down, Key.Down, Key.Right)
        val restored = LauncherState(host, false).apply { restoreFocus(s.saveFocus()); updateApps(List(12, ::app)) }
        assertEquals(s.focusedApp, restored.focusedApp)
    }
}
