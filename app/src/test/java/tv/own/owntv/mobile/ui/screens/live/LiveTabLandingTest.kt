package tv.own.owntv.mobile.ui.screens.live

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Custom 버전26: the bottom 실시간 TV tab landing on the 실시간TV tab only when that playlist exists. */
class LiveTabLandingTest {

    @Test
    fun `a 실시간TV playlist allows the landing`() {
        assertTrue(canLandOnLiveTab(listOf("실시간TV", "삼성티비", "내리스트")))
        assertTrue(canLandOnLiveTab(listOf("실시간 TV")))
    }

    @Test
    fun `without a 실시간TV playlist the remembered category stands`() {
        assertFalse(canLandOnLiveTab(emptyList()))
        assertFalse(canLandOnLiveTab(listOf("삼성티비", "내리스트")))
    }
}
