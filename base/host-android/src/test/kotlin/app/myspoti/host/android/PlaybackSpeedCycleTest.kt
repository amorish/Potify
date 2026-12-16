package app.myspoti.host.android

import app.myspoti.host.android.PlaybackSpeedCycle.Icon
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackSpeedCycleTest {
    @Test fun cyclesThroughAllFivePresetsAndWraps() {
        var speed = 1f
        val seen = mutableListOf(speed)
        repeat(5) {
            speed = PlaybackSpeedCycle.next(speed)
            seen += speed
        }
        assertEquals(listOf(1f, 1.5f, 2f, 2.5f, 3f, 1f), seen)
    }

    @Test fun advancesFromArbitraryOrEdgeSpeeds() {
        assertEquals(1f, PlaybackSpeedCycle.next(0f), 0.001f)
        assertEquals(1f, PlaybackSpeedCycle.next(-1f), 0.001f)
        assertEquals(1f, PlaybackSpeedCycle.next(Float.NaN), 0.001f)
        assertEquals(1f, PlaybackSpeedCycle.next(0.8f), 0.001f)
        assertEquals(1.5f, PlaybackSpeedCycle.next(1.2f), 0.001f)
        assertEquals(2f, PlaybackSpeedCycle.next(1.49f), 0.001f)
        assertEquals(2.5f, PlaybackSpeedCycle.next(2.2f), 0.001f)
        assertEquals(3f, PlaybackSpeedCycle.next(2.7f), 0.001f)
        assertEquals(1f, PlaybackSpeedCycle.next(2.99f), 0.001f)
        assertEquals(1f, PlaybackSpeedCycle.next(3.5f), 0.001f)
    }

    @Test fun mapsSpeedToExpectedIcon() {
        assertEquals(Icon.X1, PlaybackSpeedCycle.iconFor(1f))
        assertEquals(Icon.X1, PlaybackSpeedCycle.iconFor(0.8f))
        assertEquals(Icon.X1_5, PlaybackSpeedCycle.iconFor(1.5f))
        assertEquals(Icon.X2, PlaybackSpeedCycle.iconFor(2f))
        assertEquals(Icon.X2_5, PlaybackSpeedCycle.iconFor(2.5f))
        assertEquals(Icon.X3, PlaybackSpeedCycle.iconFor(3f))
        assertEquals(Icon.X3, PlaybackSpeedCycle.iconFor(3.5f))
    }

    @Test fun formatsSpeedLabelsCleanly() {
        assertEquals("1", PlaybackSpeedCycle.formatSpeed(1f))
        assertEquals("1.5", PlaybackSpeedCycle.formatSpeed(1.5f))
        assertEquals("2", PlaybackSpeedCycle.formatSpeed(2f))
        assertEquals("2.5", PlaybackSpeedCycle.formatSpeed(2.5f))
        assertEquals("3", PlaybackSpeedCycle.formatSpeed(3f))
        assertEquals("1.25", PlaybackSpeedCycle.formatSpeed(1.25f))
        assertEquals("1", PlaybackSpeedCycle.formatSpeed(Float.NaN))
    }
}
