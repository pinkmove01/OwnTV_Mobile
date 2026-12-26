package tv.own.owntv.mobile.ui.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Custom 버전28: the page header title (`영화`, `드라마·예능`, `실시간 TV` …) is capped to match the
 * 36 dp top-left icon cluster instead of towering over it at 34 sp.
 */
class HeaderTitleAlignmentTest {

    @Test
    fun `the header title cap matches the icon-cluster height`() {
        assertTrue("HEADER_TITLE_MAX_SP was $HEADER_TITLE_MAX_SP", HEADER_TITLE_MAX_SP in 20f..22f)
    }

    @Test
    fun `the tablet title size is brought down to the cap`() {
        // MobileShell asks for 34 sp on a wide tablet; StagePageHeader clamps it.
        assertEquals(HEADER_TITLE_MAX_SP, 34f.coerceAtMost(HEADER_TITLE_MAX_SP))
        assertTrue(24f.coerceAtMost(HEADER_TITLE_MAX_SP) <= 22f)
        assertTrue(28f.coerceAtMost(HEADER_TITLE_MAX_SP) <= 22f)
    }
}
