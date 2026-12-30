package com.stefanvasilescu.tvlauncher

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.lifecycleScope
import com.stefanvasilescu.tvlauncher.data.AppEntry
import com.stefanvasilescu.tvlauncher.data.Apps
import com.stefanvasilescu.tvlauncher.data.Art
import com.stefanvasilescu.tvlauncher.data.Extra
import com.stefanvasilescu.tvlauncher.data.Feed
import com.stefanvasilescu.tvlauncher.data.Prefs
import com.stefanvasilescu.tvlauncher.data.Saved
import com.stefanvasilescu.tvlauncher.data.Title
import com.stefanvasilescu.tvlauncher.data.Tmdb
import com.stefanvasilescu.tvlauncher.data.backdrop
import com.stefanvasilescu.tvlauncher.data.poster
import com.stefanvasilescu.tvlauncher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity(), Host {
    private lateinit var apps: Apps
    private lateinit var prefs: Prefs
    private lateinit var tmdb: Tmdb
    private lateinit var art: Art
    private lateinit var state: LauncherState
    private val extras = mutableStateMapOf<Title, Extra>()

    private var ready = false
    private var wasStopped = true // also before the first resume, e.g. when recreated after process death
    private var selectHeld = false
    private var appsJob: Job? = null
    private val feedJobs = HashMap<Feed, Job>()

    private val packageChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refreshApps(settle = 300)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        apps = Apps(applicationContext)
        prefs = Prefs(applicationContext)
        tmdb = Tmdb(filesDir)
        art = Art(applicationContext, apps)
        state = LauncherState(this, tmdb.enabled)
        savedInstanceState?.getIntArray(FOCUS)?.let(state::restoreFocus)

        lifecycleScope.launch {
            val saved = async(Dispatchers.IO) { prefs.read() }
            val list = async(Dispatchers.IO) { apps.cached() }
            val feed = state.feed
            val titles = async(Dispatchers.IO) { if (tmdb.enabled) tmdb.cached(feed) else emptyList() }
            state.restore(saved.await())
            state.updateTitles(feed, titles.await())
            state.updateApps(list.await())
            ready = true
            refreshApps()
            refreshFeeds()
            delay(5_000)
            withContext(Dispatchers.IO) { art.trimDisk() }
        }

        registerReceiver(
            packageChanges,
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            },
        )
        setContent { LauncherScreen(state, art, extras) }
        // The Compose background covers the screen; do not pay for drawing the window's as well.
        window.decorView.postDelayed({ window.setBackgroundDrawable(null) }, 1_000)
    }

    override fun onResume() {
        super.onResume()
        HomeButtonService.rules.onOurs(inFront = true)
        if (ready) {
            // Fire OS can keep two instances, one opened as an app and one as Home. Stay in step.
            if (wasStopped) lifecycleScope.launch { state.restore(prefs.read()) }
            refreshFeeds()
        }
        wasStopped = false
    }

    override fun onPause() {
        super.onPause()
        HomeButtonService.rules.onOurs(inFront = false)
    }

    override fun onStop() {
        super.onStop()
        wasStopped = true
        selectHeld = false
    }

    override fun onDestroy() {
        unregisterReceiver(packageChanges)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Home pressed while already here goes to the top. Coming back from an app keeps the focus.
        if (!wasStopped) state.goHome()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putIntArray(FOCUS, state.saveFocus())
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) art.clear()
    }

    @SuppressLint("RestrictedApi") // Lint false positive: this is Activity's public method.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val key = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> Key.Up
            KeyEvent.KEYCODE_DPAD_DOWN -> Key.Down
            KeyEvent.KEYCODE_DPAD_LEFT -> Key.Left
            KeyEvent.KEYCODE_DPAD_RIGHT -> Key.Right
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> Key.Select
            KeyEvent.KEYCODE_MENU -> Key.Menu
            KeyEvent.KEYCODE_BACK -> Key.Back
            else -> return super.dispatchKeyEvent(event)
        }
        val down = event.action == KeyEvent.ACTION_DOWN
        when (key) {
            // Select acts on release, so a long press can mean something else.
            Key.Select -> when {
                down && event.repeatCount == 0 -> selectHeld = true
                down && selectHeld && event.isLongPress -> {
                    selectHeld = false
                    state.onLongSelect()
                }
                !down && selectHeld -> {
                    selectHeld = false
                    if (!event.isCanceled) state.onKey(key)
                }
            }
            Key.Menu, Key.Back -> if (down && event.repeatCount == 0) state.onKey(key)
            else -> if (down) state.onKey(key)
        }
        return true
    }

    private fun refreshApps(settle: Long = 0) {
        appsJob?.cancel()
        appsJob = lifecycleScope.launch {
            delay(settle)
            state.updateApps(withContext(Dispatchers.IO) { apps.load() })
        }
    }

    private fun refreshFeeds() {
        if (!tmdb.enabled) return
        // Visible tab first, so its artwork is not queued behind the others.
        state.feeds.sortedBy { it != state.feed }.forEach(::refreshFeed)
    }

    private fun refreshFeed(feed: Feed) {
        if (feedJobs[feed]?.isActive == true) return
        feedJobs[feed] = lifecycleScope.launch {
            if (state.titles[feed] == null) state.updateTitles(feed, withContext(Dispatchers.IO) { tmdb.cached(feed) })
            if (withContext(Dispatchers.IO) { tmdb.isStale(feed) }) {
                withContext(Dispatchers.IO) { tmdb.fetch(feed) }?.let { state.updateTitles(feed, it) }
            }
            val titles = state.titles[feed].orEmpty()
            art.prefetch(titles.mapNotNull(::poster) + titles.mapNotNull(::backdrop))
        }
    }

    // ---- Host ----

    override fun launch(app: AppEntry) {
        if (app.pkg == HomeRules.AMAZON_HOME) HomeButtonService.rules.allowAmazon()
        orToast(apps.launch(app), "${app.label} could not be opened")
    }

    override fun info(app: AppEntry) = orToast(apps.info(app), "App info is not available")
    override fun uninstall(app: AppEntry) = orToast(apps.uninstall(app), "Uninstall is not available")
    override fun systemSettings() = orToast(apps.systemSettings(), "Settings could not be opened")

    override fun save(saved: Saved) {
        lifecycleScope.launch { prefs.write(saved) }
    }

    override fun feedShown(feed: Feed) = refreshFeed(feed)

    override fun detailsShown(title: Title) {
        if (title in extras) return
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { tmdb.cachedExtra(title) ?: tmdb.fetchExtra(title) }
                ?.let { extras[title] = it }
        }
    }

    private fun orToast(ok: Boolean, message: String) {
        if (!ok) Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        const val FOCUS = "focus"
    }
}
