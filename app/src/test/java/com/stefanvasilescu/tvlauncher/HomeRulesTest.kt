package com.stefanvasilescu.tvlauncher

import com.stefanvasilescu.tvlauncher.HomeRules.Companion.AMAZON_HOME
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRulesTest {
    private val settings = "com.amazon.tv.settings.v2"
    private val rules = HomeRules()
    private fun visitOurs() { rules.onOurs(true); rules.onOurs(false) }

    @Test fun opensWhenAmazonHomeAppears() {
        rules.onWindow("some.app")
        assertTrue(rules.onWindow(AMAZON_HOME))
    }

    @Test fun lateAmazonEventIsIgnoredWhileOursIsInFront() {
        rules.onWindow(AMAZON_HOME)
        rules.onOurs(true)
        assertFalse(rules.onWindow(AMAZON_HOME))
        rules.onOurs(false)
        assertTrue(rules.onWindow(AMAZON_HOME))
    }

    @Test fun leavesSettingsAloneUntilAnotherAppOpens() {
        visitOurs()
        rules.onWindow(settings)
        assertFalse(rules.onWindow(AMAZON_HOME))
        assertFalse(rules.onWindow(AMAZON_HOME))
        rules.onWindow("some.app")
        assertTrue(rules.onWindow(AMAZON_HOME))
    }

    @Test fun amazonHomeCanBeOpenedOnPurposeOnce() {
        rules.onOurs(true)
        rules.allowAmazon()
        rules.onOurs(false)
        assertFalse(rules.onWindow(AMAZON_HOME))
        visitOurs()
        assertTrue(rules.onWindow(AMAZON_HOME))
    }
}
