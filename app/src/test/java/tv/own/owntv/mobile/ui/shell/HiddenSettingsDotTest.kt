package tv.own.owntv.mobile.ui.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Custom 버전27: the stealth Settings dot at the far left of the top-left cluster replaces the
 * white gear — a short tap does nothing, and only a ~1.5 s hold opens More/Settings.
 */
class HiddenSettingsDotTest {

    @Test
    fun `the hidden dot needs a full 1_5 second hold to open settings`() {
        assertEquals(1_500L, HIDDEN_SETTINGS_HOLD_MS)
        // A short tap, even a slow one, stays below the hold threshold.
        assertTrue(0L < HIDDEN_SETTINGS_HOLD_MS)
        assertTrue(500L < HIDDEN_SETTINGS_HOLD_MS)
        assertTrue(1_499L < HIDDEN_SETTINGS_HOLD_MS)
    }
}
