package com.stefanvasilescu.tvlauncher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent

/**
 * Optional, off by default. Fire OS always sends Home to Amazon's launcher, so this opens ours when
 * that one comes to the front. Fire TV settings live inside Amazon's launcher and are left alone.
 */
class HomeButtonService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val open = Runnable {
        startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .setClass(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
        )
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (rules.onWindow(pkg)) {
            handler.removeCallbacks(open)
            handler.post(open)
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        handler.removeCallbacks(open)
        return super.onUnbind(intent)
    }

    companion object {
        /** Shared with [MainActivity], which lives in the same process. Main thread only. */
        val rules = HomeRules()
    }
}

/** Decides when to step in. Kept free of Android so it can be tested. */
class HomeRules {
    private var oursInFront = false
    private var amazonAllowed = false

    fun onOurs(inFront: Boolean) {
        oursInFront = inFront
        if (inFront) amazonAllowed = false
    }

    /** The user opened Amazon's launcher from ours on purpose. */
    fun allowAmazon() {
        amazonAllowed = true
    }

    /** True when our launcher should open now. */
    fun onWindow(pkg: String): Boolean = when (pkg) {
        AMAZON_HOME -> !oursInFront && !amazonAllowed
        // Settings announce themselves right before the launcher that hosts them.
        in SETTINGS -> false.also { amazonAllowed = true }
        else -> false.also { amazonAllowed = false }
    }

    companion object {
        const val AMAZON_HOME = "com.amazon.tv.launcher"
        private val SETTINGS = setOf("com.amazon.tv.settings.v2", "com.amazon.tv.parentalcontrols")
    }
}
