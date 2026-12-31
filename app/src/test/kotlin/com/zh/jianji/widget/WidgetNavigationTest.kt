package com.zh.jianji.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetNavigationTest {
    @Test
    fun acceptsKnownDestinations() {
        assertEquals(WidgetNavigation.DEST_HOME, WidgetNavigation.normalize("home"))
        assertEquals(WidgetNavigation.DEST_STATS, WidgetNavigation.normalize("stats"))
        assertEquals(WidgetNavigation.DEST_BUDGET, WidgetNavigation.normalize("budget"))
        assertEquals("home", WidgetNavigation.DEST_HOME)
        assertEquals("stats", WidgetNavigation.DEST_STATS)
        assertEquals("budget", WidgetNavigation.DEST_BUDGET)
    }

    @Test
    fun rejectsUnknownValues() {
        assertNull(WidgetNavigation.normalize(null))
        assertNull(WidgetNavigation.normalize(""))
        assertNull(WidgetNavigation.normalize("unknown"))
        assertNull(WidgetNavigation.normalize("HOME"))
        assertNull(WidgetNavigation.normalize(" home "))
    }
}
