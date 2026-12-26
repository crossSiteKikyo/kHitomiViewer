package com.example.khitomiviewer

import org.junit.Assert.*
import org.junit.Test

class AutoPlaySettingsTest {
    @Test fun everyTenthRoundTripsWithExactDelay() {
        for (value in 10..300) {
            val settings = AutoPlaySettings(value)
            assertEquals(value, AutoPlaySettings.parseTenths(settings.secondsText))
            assertEquals(value * 100L, settings.delayMillis)
        }
        assertEquals(17, AutoPlaySettings.parseTenths("1,7"))
        assertEquals(300, AutoPlaySettings.parseTenths("30.0"))
    }

    @Test fun invalidIntervalsAreNotPlayable() {
        for (input in listOf("", ".", "0", "0.9", "-1", "30.1", "31", "1.01", "5..1", "9".repeat(100))) {
            assertNull(input, AutoPlaySettings.parseTenths(input))
        }
    }

    @Test fun oldSecondsAreClampedAndNewTenthsTakePriority() {
        assertEquals(AutoPlaySettings(), AutoPlaySettings.fromStored(null, null, false))
        assertEquals(AutoPlaySettings(10), AutoPlaySettings.fromStored(null, 0, false))
        assertEquals(AutoPlaySettings(70, true), AutoPlaySettings.fromStored(null, 7, true))
        assertEquals(AutoPlaySettings(300), AutoPlaySettings.fromStored(null, 1000, false))
        assertEquals(AutoPlaySettings(53), AutoPlaySettings.fromStored(53, 7, false))
    }
}
