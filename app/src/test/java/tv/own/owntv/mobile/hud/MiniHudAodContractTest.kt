package tv.own.owntv.mobile.hud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Custom 버전28: the fullscreen AOD navi screen's contract — three big rows from the DroidPod v8
 * snapshot, the same green ranges as the mini HUD pill (도착 / 남음 / turn arrow), the idle clock
 * fallback, the dimmed window brightness and the auto-AOD timeout logic.
 */
class MiniHudAodContractTest {

    private val labels = HudLabels(
        arrivalSuffix = " 도착",
        minutesSuffix = "분 남음",
        detailSeparator = " · ",
        clockSeparator = " | ",
    )

    private val now = 1_798_254_000_000L

    private fun route(
        eta: String? = "14:14",
        remainingMin: Int? = 23,
        distance: String? = "10km",
        turnDir: String? = "right",
        turnDistance: String? = "43m",
    ) = HudSnapshot(
        active = true,
        eta = eta,
        remainingMin = remainingMin,
        remainingDistance = distance,
        speedKmh = 0,
        updatedAtMs = now,
        turnDir = turnDir,
        turnDistance = turnDistance,
    )

    private fun AodRow.greenText(): String =
        if (greenStart >= 0 && greenEnd > greenStart) text.substring(greenStart, greenEnd) else ""

    // --- rows ---------------------------------------------------------------------------------------

    @Test
    fun `a full v8 route becomes three big rows - arrival, detail, turn`() {
        val display = MiniHudContract.formatAod(route(), labels)
        assertTrue(display.active)
        assertEquals(3, display.rows.size)

        val arrival = display.rows[0]
        assertEquals("14:14 도착", arrival.text)
        assertEquals("도착", arrival.greenText())
        assertEquals("14:14 ", arrival.text.substring(0, arrival.greenStart))
        assertEquals(arrival.text.length, arrival.greenEnd)

        val detail = display.rows[1]
        assertEquals("23분 남음 · 10km", detail.text)
        assertEquals("남음", detail.greenText())
        assertEquals("23분 ", detail.text.substring(0, detail.greenStart))
        // The distance after the separator stays white.
        assertFalse(detail.text.substring(detail.greenEnd).contains("남음"))

        val turn = display.rows[2]
        assertEquals("↱ 43m", turn.text)
        assertEquals(0, turn.greenStart)
        assertEquals(1, turn.greenEnd)
        assertEquals("↱", turn.greenText())
        // Only the arrow glyph is green; the distance beside it is white.
        assertEquals("43m", turn.text.substring(turn.greenEnd).trim())
    }

    @Test
    fun `without turn info the AOD has just the two route rows`() {
        val v7 = HudSnapshot(true, "14:14", 23, "10km", 0, now)
        val display = MiniHudContract.formatAod(v7, labels)
        assertTrue(display.active)
        assertEquals(listOf("14:14 도착", "23분 남음 · 10km"), display.rows.map { it.text })
    }

    @Test
    fun `idle missing or empty navigation falls back to the large clock`() {
        assertFalse(MiniHudContract.formatAod(null, labels).active)
        assertTrue(MiniHudContract.formatAod(null, labels).rows.isEmpty())

        val idle = HudSnapshot(false, "14:14", 23, "10km", 0, now, "right", "43m")
        assertFalse(MiniHudContract.formatAod(idle, labels).active)
        assertTrue(MiniHudContract.formatAod(idle, labels).rows.isEmpty())

        val empty = HudSnapshot(true, null, null, null, null, now, null, null)
        assertFalse(MiniHudContract.formatAod(empty, labels).active)
        assertTrue(MiniHudContract.formatAod(empty, labels).rows.isEmpty())
    }

    @Test
    fun `the arrive glyph is the single green character, not an emoji pair`() {
        val display = MiniHudContract.formatAod(route(turnDir = "arrive", turnDistance = "80m"), labels)
        val turn = display.rows[2]
        assertEquals("● 80m", turn.text)
        assertEquals("●", turn.greenText())
        assertEquals(1, turn.greenEnd - turn.greenStart)
    }

    @Test
    fun `a turn with only a direction or only a distance still shows what exists`() {
        val directionOnly = MiniHudContract.formatAod(route(turnDir = "straight", turnDistance = null), labels)
        assertEquals("↑", directionOnly.rows[2].text)
        assertEquals("↑", directionOnly.rows[2].greenText())

        val distanceOnly = MiniHudContract.formatAod(route(turnDir = null, turnDistance = "120m"), labels)
        assertEquals("120m", distanceOnly.rows[2].text)
        assertEquals(-1, distanceOnly.rows[2].greenStart)
        assertEquals(-1, distanceOnly.rows[2].greenEnd)
        assertEquals("", distanceOnly.rows[2].greenText())
    }

    @Test
    fun `missing route fields drop out without a dangling separator`() {
        val etaOnly = MiniHudContract.formatAod(route(remainingMin = null, distance = null, turnDir = null, turnDistance = null), labels)
        assertEquals(listOf("14:14 도착"), etaOnly.rows.map { it.text })

        val noEta = MiniHudContract.formatAod(route(eta = null), labels)
        assertEquals(listOf("23분 남음 · 10km", "↱ 43m"), noEta.rows.map { it.text })
        assertEquals("남음", noEta.rows[0].greenText())

        val distanceOnly = MiniHudContract.formatAod(route(eta = null, remainingMin = null, turnDir = null, turnDistance = null), labels)
        assertEquals(listOf("10km"), distanceOnly.rows.map { it.text })
        assertEquals(-1, distanceOnly.rows[0].greenStart)

        val minutesOnly = MiniHudContract.formatAod(route(eta = null, distance = null, turnDir = null, turnDistance = null), labels)
        assertEquals(listOf("23분 남음"), minutesOnly.rows.map { it.text })
        assertEquals("남음", minutesOnly.rows[0].greenText())

        for (row in (etaOnly.rows + noEta.rows + distanceOnly.rows + minutesOnly.rows)) {
            assertFalse(row.text.endsWith(" · "))
            assertFalse(row.text.endsWith(" | "))
            assertFalse(row.text.trim().endsWith("·"))
        }
    }

    @Test
    fun `the green range is always inside the row text`() {
        val snapshots = listOf(
            route(),
            route(eta = null),
            route(remainingMin = null),
            route(turnDir = "uturn", turnDistance = null),
            route(turnDir = null, turnDistance = "9m"),
        )
        for (snap in snapshots) {
            val display = MiniHudContract.formatAod(snap, labels)
            for (row in display.rows) {
                if (row.greenStart >= 0) {
                    assertTrue(row.greenEnd > row.greenStart)
                    assertTrue(row.greenEnd <= row.text.length)
                }
            }
        }
    }

    // --- brightness & auto timeout -------------------------------------------------------------------

    @Test
    fun `window brightness stays in the gentle night range`() {
        assertTrue(
            "AOD brightness was ${MiniHudContract.AOD_WINDOW_BRIGHTNESS}",
            MiniHudContract.AOD_WINDOW_BRIGHTNESS in 0.06f..0.10f,
        )
    }

    @Test
    fun `auto AOD choices are off 1 3 5 minutes with off as the default`() {
        assertEquals(listOf(0, 1, 3, 5), MiniHudContract.AOD_AUTO_MINUTE_CHOICES)
        assertEquals(0, MiniHudContract.AOD_AUTO_DEFAULT_MINUTES)
    }

    @Test
    fun `auto AOD timeout maps minutes to milliseconds and off is zero`() {
        assertEquals(0L, MiniHudContract.aodAutoTimeoutMs(0))
        assertEquals(0L, MiniHudContract.aodAutoTimeoutMs(-3))
        assertEquals(60_000L, MiniHudContract.aodAutoTimeoutMs(1))
        assertEquals(180_000L, MiniHudContract.aodAutoTimeoutMs(3))
        assertEquals(300_000L, MiniHudContract.aodAutoTimeoutMs(5))
    }

    @Test
    fun `auto AOD never triggers while off and fires exactly at the chosen timeout`() {
        assertFalse(MiniHudContract.shouldEnterAod(0, 10 * 60 * 60 * 1000L))
        assertFalse(MiniHudContract.shouldEnterAod(-1, 10 * 60 * 60 * 1000L))

        assertFalse(MiniHudContract.shouldEnterAod(1, 59_999L))
        assertTrue(MiniHudContract.shouldEnterAod(1, 60_000L))

        assertFalse(MiniHudContract.shouldEnterAod(3, 179_999L))
        assertTrue(MiniHudContract.shouldEnterAod(3, 180_000L))

        assertFalse(MiniHudContract.shouldEnterAod(5, 299_999L))
        assertTrue(MiniHudContract.shouldEnterAod(5, 300_000L))
    }
}
