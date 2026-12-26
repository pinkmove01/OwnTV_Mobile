package tv.own.owntv.mobile.hud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Custom 버전27: the 미니 HUD's shared DroidPod v8 contract — parsing, turn arrows, formatting, colour spans, pinned top, flicker guard, gateway. */
class MiniHudContractTest {

    private val labels = HudLabels(
        arrivalSuffix = " 도착",
        minutesSuffix = "분 남음",
        detailSeparator = " · ",
        clockSeparator = " | ",
    )

    private val now = 1_798_254_000_000L

    private fun fullJson(updatedAt: Long = now - 1_000L, turnDir: String? = "right", turnDistance: String? = "43m"): String {
        val turn = buildString {
            if (turnDir != null) append(""" "turn_dir": "$turnDir",""")
            if (turnDistance != null) append(""" "turn_distance": "$turnDistance",""")
        }
        return """{"active": true, "eta": "12:48", "remaining_min": 35, "remaining_distance": "26km", """ +
            """"speed_kmh": 0,$turn "updated_at_ms": $updatedAt}"""
    }

    private fun v7Json(updatedAt: Long = now - 1_000L): String =
        """{"active": true, "eta": "12:48", "remaining_min": 35, "remaining_distance": "26km", """ +
            """"speed_kmh": 0, "updated_at_ms": $updatedAt}"""

    // --- parsing ---------------------------------------------------------------------------------

    @Test
    fun `parses the full DroidPod v8 payload including the turn`() {
        val snap = MiniHudContract.parseHudJson(fullJson())!!
        assertTrue(snap.active)
        assertEquals("12:48", snap.eta)
        assertEquals(35, snap.remainingMin)
        assertEquals("26km", snap.remainingDistance)
        assertEquals(0, snap.speedKmh)
        assertEquals("right", snap.turnDir)
        assertEquals("43m", snap.turnDistance)
        assertEquals(now - 1_000L, snap.updatedAtMs)
    }

    @Test
    fun `a DroidPod v7 payload without turn fields still parses`() {
        val snap = MiniHudContract.parseHudJson(v7Json())!!
        assertTrue(snap.active)
        assertEquals("12:48", snap.eta)
        assertEquals(35, snap.remainingMin)
        assertNull(snap.turnDir)
        assertNull(snap.turnDistance)
    }

    @Test
    fun `null turn fields become null`() {
        val json = """{"active": true, "eta": "12:48", "remaining_min": 35, "remaining_distance": "26km", """ +
            """"speed_kmh": 0, "turn_dir": null, "turn_distance": null, "updated_at_ms": ${now - 1_000L}}"""
        val snap = MiniHudContract.parseHudJson(json)!!
        assertNull(snap.turnDir)
        assertNull(snap.turnDistance)
    }

    @Test
    fun `turn_dir is normalised to lower case and blank values become null`() {
        val upper = MiniHudContract.parseHudJson(fullJson(turnDir = "LEFT", turnDistance = "120m"))!!
        assertEquals("left", upper.turnDir)
        val blank = MiniHudContract.parseHudJson(fullJson(turnDir = "  ", turnDistance = ""))!!
        assertNull(blank.turnDir)
        assertNull(blank.turnDistance)
    }

    @Test
    fun `null and missing fields become null`() {
        val json = """{"active": true, "eta": null, "remaining_min": null, "remaining_distance": null, "speed_kmh": null, "updated_at_ms": ${now}}"""
        val snap = MiniHudContract.parseHudJson(json)!!
        assertTrue(snap.active)
        assertNull(snap.eta)
        assertNull(snap.remainingMin)
        assertNull(snap.remainingDistance)
        assertNull(snap.speedKmh)

        val partial = MiniHudContract.parseHudJson("""{"remaining_min": 3}""")!!
        assertFalse(partial.active)
        assertNull(partial.eta)
        assertEquals(3, partial.remainingMin)
        assertEquals(0L, partial.updatedAtMs)
    }

    @Test
    fun `unrelated or malformed documents are rejected`() {
        assertNull(MiniHudContract.parseHudJson(""))
        assertNull(MiniHudContract.parseHudJson("<html>502 Bad Gateway</html>"))
        assertNull(MiniHudContract.parseHudJson("""{"hello": "world"}"""))
        assertNull(MiniHudContract.parseHudJson("""{"active": true, """))
        assertNull(MiniHudContract.parseHudJson("""{"active": {"nested": true}}"""))
        assertNull(MiniHudContract.parseHudJson("""[1, 2, 3]"""))
    }

    @Test
    fun `numeric fields accept numbers and numeric strings`() {
        val json = """{"active": true, "remaining_min": "12", "speed_kmh": 0, "updated_at_ms": ${now}}"""
        val snap = MiniHudContract.parseHudJson(json)!!
        assertEquals(12, snap.remainingMin)
        assertEquals(0, snap.speedKmh)
    }

    // --- turn arrows -----------------------------------------------------------------------------

    @Test
    fun `turn_dir maps to the eight arrow glyphs`() {
        assertEquals("↰", MiniHudContract.turnArrow("left"))
        assertEquals("↱", MiniHudContract.turnArrow("right"))
        assertEquals("↖", MiniHudContract.turnArrow("slight_left"))
        assertEquals("↗", MiniHudContract.turnArrow("slight_right"))
        assertEquals("↑", MiniHudContract.turnArrow("straight"))
        assertEquals("↺", MiniHudContract.turnArrow("uturn"))
        assertEquals("⤴", MiniHudContract.turnArrow("exit"))
        assertEquals("●", MiniHudContract.turnArrow("arrive"))
        // Tolerant of case and stray blanks; unknown or missing is omitted.
        assertEquals("↱", MiniHudContract.turnArrow(" Right "))
        assertNull(MiniHudContract.turnArrow(null))
        assertNull(MiniHudContract.turnArrow("roundabout"))
        assertNull(MiniHudContract.turnArrow(""))
    }

    // --- formatting ------------------------------------------------------------------------------

    @Test
    fun `v8 payload puts the turn arrow and distance at the far right with no leading clock`() {
        val snap = MiniHudContract.parseHudJson(fullJson())!!
        val line = MiniHudContract.formatLine("12:01", snap, labels)
        assertEquals("12:48 도착 · 35분 남음 · 26km | ↱ 43m", line.text)
        assertFalse(line.text.startsWith("12:01"))
        assertTrue(line.text.endsWith(" | ↱ 43m"))
        // The route body comes first, the turn is the last thing on the line.
        assertEquals("12:48 도착 · 35분 남음 · 26km", line.text.substringBefore(" | "))
    }

    @Test
    fun `without turn info the line is just the route body`() {
        val v7 = MiniHudContract.parseHudJson(v7Json())!!
        assertEquals(
            "12:48 도착 · 35분 남음 · 26km",
            MiniHudContract.formatLine("12:01", v7, labels).text,
        )
        val noTurn = HudSnapshot(true, "12:48", 35, "26km", 0, now - 1_000L)
        assertEquals(
            "12:48 도착 · 35분 남음 · 26km",
            MiniHudContract.formatLine("12:01", noTurn, labels).text,
        )
    }

    @Test
    fun `the speed is never shown even when DroidPod sends it`() {
        val snap = MiniHudContract.parseHudJson(fullJson())!!
        assertEquals(0, snap.speedKmh)
        val moving = HudSnapshot(true, "13:34", 29, "16km", 57, now)
        val line = MiniHudContract.formatLine("12:01", moving, labels)
        assertEquals("13:34 도착 · 29분 남음 · 16km", line.text)
        assertFalse(line.text.contains("km/h"))
        assertFalse(line.text.contains("57"))
        assertFalse(MiniHudContract.formatLine("12:01", snap, labels).text.contains("km/h"))
        assertFalse(MiniHudContract.formatDetails(snap, labels)!!.contains("km/h"))
    }

    @Test
    fun `there is never a trailing separator`() {
        val withTurn = MiniHudContract.parseHudJson(fullJson())!!
        val turnLine = MiniHudContract.formatLine("12:01", withTurn, labels).text
        assertFalse(turnLine.endsWith(" · "))
        assertFalse(turnLine.trimEnd().endsWith("·"))
        assertFalse(turnLine.endsWith(" | "))

        val v7 = MiniHudContract.parseHudJson(v7Json())!!
        val noTurnLine = MiniHudContract.formatLine("12:01", v7, labels).text
        assertFalse(noTurnLine.endsWith(" · "))
        assertFalse(noTurnLine.trimEnd().endsWith("·"))
        assertFalse(noTurnLine.contains(" | "))

        // Single-field payloads too: no separator dangles after the only part.
        val etaOnly = HudSnapshot(true, "12:48", null, null, null, now)
        assertEquals("12:48 도착", MiniHudContract.formatLine("12:01", etaOnly, labels).text)
        val distanceOnly = HudSnapshot(true, null, null, "26km", null, now)
        assertEquals("26km", MiniHudContract.formatLine("12:01", distanceOnly, labels).text)
    }

    @Test
    fun `minutes carry the 남음 suffix`() {
        val snap = HudSnapshot(true, null, 35, null, null, now - 1_000L)
        assertEquals("35분 남음", MiniHudContract.formatDetails(snap, labels))
    }

    @Test
    fun `도착 남음 and the far-right arrow ranges are reported for the green colouring`() {
        val snap = MiniHudContract.parseHudJson(fullJson())!!
        val line = MiniHudContract.formatLine("12:01", snap, labels)
        assertEquals("12:48 도착 · 35분 남음 · 26km | ↱ 43m", line.text)

        // 도착: green; the time before it stays white.
        assertTrue(line.arrivalStart >= 0)
        assertEquals("도착", line.text.substring(line.arrivalStart, line.arrivalEnd))
        assertEquals("12:48 ", line.text.substring(0, line.arrivalStart))

        // 남음: green; the number and 분 before it stay white.
        assertTrue(line.minutesWordStart >= 0)
        assertEquals("남음", line.text.substring(line.minutesWordStart, line.minutesWordEnd))
        assertEquals("35분 ", line.text.substring(line.minutesWordStart - 4, line.minutesWordStart))

        // The arrow is the glyph of the far-right turn segment, NOT the first character.
        assertTrue(line.arrowStart > line.arrivalEnd)
        assertEquals("↱", line.text.substring(line.arrowStart, line.arrowEnd))
        assertEquals(line.text.length - 4, line.arrowEnd)
        // The turn distance right after the arrow is NOT coloured.
        assertEquals("43m", line.text.substring(line.arrowEnd, line.arrowEnd + 4).trim())
        assertFalse(line.text.substring(line.arrowEnd).contains("↱"))
    }

    @Test
    fun `the arrive glyph is one coloured character, not an emoji pair`() {
        val snap = MiniHudContract.parseHudJson(fullJson(turnDir = "arrive", turnDistance = "80m"))!!
        val line = MiniHudContract.formatLine("12:01", snap, labels)
        assertEquals("12:48 도착 · 35분 남음 · 26km | ● 80m", line.text)
        assertEquals(1, line.arrowEnd - line.arrowStart)
        assertEquals("●", line.text.substring(line.arrowStart, line.arrowEnd))
        assertEquals(line.text.length - 5, line.arrowStart)
    }

    @Test
    fun `turn fields drop out cleanly when one side is missing`() {
        val noDistance = MiniHudContract.parseHudJson(fullJson(turnDir = "straight", turnDistance = null))!!
        val straight = MiniHudContract.formatLine("12:01", noDistance, labels)
        assertEquals("12:48 도착 · 35분 남음 · 26km | ↑", straight.text)
        assertEquals("↑", straight.text.substring(straight.arrowStart, straight.arrowEnd))
        assertEquals(straight.text.length - 1, straight.arrowStart)

        val noDirection = MiniHudContract.parseHudJson(fullJson(turnDir = null, turnDistance = "120m"))!!
        val line = MiniHudContract.formatLine("12:01", noDirection, labels)
        assertEquals("12:48 도착 · 35분 남음 · 26km | 120m", line.text)
        assertEquals(-1, line.arrowStart)
        assertEquals(-1, line.arrowEnd)
    }

    @Test
    fun `no arrow range when there is no turn`() {
        val v7 = MiniHudContract.parseHudJson(v7Json())!!
        val line = MiniHudContract.formatLine("12:01", v7, labels)
        assertEquals(-1, line.arrowStart)
        assertEquals(-1, line.arrowEnd)
        assertEquals("도착", line.text.substring(line.arrivalStart, line.arrivalEnd))
    }

    @Test
    fun `idle or missing navigation shows only the clock`() {
        val inactive = HudSnapshot(false, "12:48", 35, "26km", 0, now)
        assertEquals("12:01", MiniHudContract.formatLine("12:01", inactive, labels).text)
        assertEquals("12:01", MiniHudContract.formatLine("12:01", null, labels).text)
        val clockOnly = MiniHudContract.formatLine("12:01", null, labels)
        assertEquals(-1, clockOnly.arrivalStart)
        assertEquals(-1, clockOnly.arrowStart)
        assertEquals(-1, clockOnly.minutesWordStart)

        // active but every field null: nothing to append, so the clock stays.
        val empty = HudSnapshot(true, null, null, null, null, now)
        assertEquals("12:01", MiniHudContract.formatLine("12:01", empty, labels).text)
    }

    @Test
    fun `null fields are omitted from the line`() {
        val etaOnly = HudSnapshot(true, "12:48", null, null, null, now)
        assertEquals("12:48 도착", MiniHudContract.formatDetails(etaOnly, labels))
        assertEquals(-1, MiniHudContract.formatLine("12:01", etaOnly, labels).minutesWordStart)

        val noEta = HudSnapshot(true, null, 35, "26km", null, now)
        assertEquals("35분 남음 · 26km", MiniHudContract.formatDetails(noEta, labels))
        val noEtaLine = MiniHudContract.formatLine("12:01", noEta, labels)
        assertEquals(-1, noEtaLine.arrivalStart)
        assertEquals("남음", noEtaLine.text.substring(noEtaLine.minutesWordStart, noEtaLine.minutesWordEnd))

        val etaAndSpeed = HudSnapshot(true, "12:48", null, null, 0, now)
        assertEquals("12:48 도착", MiniHudContract.formatDetails(etaAndSpeed, labels))

        val distanceOnly = HudSnapshot(true, null, null, "26km", null, now)
        assertEquals("26km", MiniHudContract.formatDetails(distanceOnly, labels))
        assertEquals("26km", MiniHudContract.formatLine("12:01", distanceOnly, labels).text)

        // A real speed value is parsed but never shown.
        val speedZero = HudSnapshot(true, "12:48", 35, "26km", 0, now)
        assertEquals("12:48 도착 · 35분 남음 · 26km", MiniHudContract.formatDetails(speedZero, labels))
        assertFalse(MiniHudContract.formatDetails(speedZero, labels)!!.contains("km/h"))
    }

    @Test
    fun `the pinned top is the stable status bar inset plus the margin`() {
        // Same inset (ignoring visibility) — same y — whether or not a heads-up is showing.
        assertEquals(50, MiniHudContract.pinnedTop(48, 2))
        assertEquals(2, MiniHudContract.pinnedTop(0, 2))
        assertEquals(0, MiniHudContract.pinnedTop(-10, -1))
    }

    // --- freshness -------------------------------------------------------------------------------

    @Test
    fun `isFresh accepts active payloads up to 15 seconds old`() {
        val fresh = MiniHudContract.parseHudJson(fullJson(updatedAt = now - 15_000L))!!
        assertTrue(MiniHudContract.isFresh(fresh, now))
        val stale = MiniHudContract.parseHudJson(fullJson(updatedAt = now - 15_001L))!!
        assertFalse(MiniHudContract.isFresh(stale, now))
        val inactive = HudSnapshot(false, "12:48", 35, "26km", 0, now)
        assertFalse(MiniHudContract.isFresh(inactive, now))
    }

    // --- flicker guard (20 s grace window, 2 consecutive active=false) -----------------------------

    @Test
    fun `a single missed poll keeps the last active snapshot`() {
        val guard = MiniHudStabilizer()
        val snap = MiniHudContract.parseHudJson(fullJson(updatedAt = now))!!
        assertEquals(snap, guard.onPoll(snap, now))
        // Wi-Fi hiccup: null poll 1.5 s later → still the route.
        assertEquals(snap, guard.onPoll(null, now + 1_500L))
        assertEquals(snap, guard.onPoll(null, now + 10_000L))
        // Back to normal: a fresh reading replaces it.
        val next = MiniHudContract.parseHudJson(fullJson(updatedAt = now + 12_000L))!!
        assertEquals(next, guard.onPoll(next, now + 12_000L))
    }

    @Test
    fun `the held snapshot survives for the 20 second grace window and then drops to idle`() {
        val guard = MiniHudStabilizer()
        val snap = MiniHudContract.parseHudJson(fullJson(updatedAt = now))!!
        guard.onPoll(snap, now)
        assertNotNull(guard.onPoll(null, now + 20_000L))
        assertNull(guard.onPoll(null, now + 20_001L))
        assertNull(guard.heldSnapshot)
    }

    @Test
    fun `one active false answer is not enough to drop the route`() {
        val guard = MiniHudStabilizer()
        val snap = MiniHudContract.parseHudJson(fullJson(updatedAt = now))!!
        val idle = HudSnapshot(false, null, null, null, null, now + 1_500L)
        guard.onPoll(snap, now)
        // First inactive answer → still the held route.
        assertEquals(snap, guard.onPoll(idle, now + 1_500L))
        // Second one in a row → idle (the clock).
        val dropped = guard.onPoll(idle, now + 3_000L)
        assertEquals(idle, dropped)
        assertNull(guard.heldSnapshot)
    }

    @Test
    fun `an active reading between two inactive ones resets the count`() {
        val guard = MiniHudStabilizer()
        val snap = MiniHudContract.parseHudJson(fullJson(updatedAt = now))!!
        val idle = HudSnapshot(false, null, null, null, null, now + 1_500L)
        guard.onPoll(snap, now)
        assertEquals(snap, guard.onPoll(idle, now + 1_500L))
        val again = MiniHudContract.parseHudJson(fullJson(updatedAt = now + 3_000L))!!
        assertEquals(again, guard.onPoll(again, now + 3_000L))
        // The next inactive answer is again just the first in a row.
        assertEquals(again, guard.onPoll(idle, now + 4_500L))
    }

    @Test
    fun `inactive then a missed poll still keeps the route inside the grace window`() {
        val guard = MiniHudStabilizer()
        val snap = MiniHudContract.parseHudJson(fullJson(updatedAt = now))!!
        val idle = HudSnapshot(false, null, null, null, null, now + 1_500L)
        guard.onPoll(snap, now)
        assertEquals(snap, guard.onPoll(idle, now + 1_500L))
        assertEquals(snap, guard.onPoll(null, now + 3_000L))
        assertEquals(snap, guard.onPoll(null, now + 5_000L))
    }

    @Test
    fun `an active flag with a stale timestamp is treated as a miss`() {
        val guard = MiniHudStabilizer()
        val snap = MiniHudContract.parseHudJson(fullJson(updatedAt = now))!!
        guard.onPoll(snap, now)
        // 16 s later DroidPod answers again but its updated_at_ms did not move.
        val stale = MiniHudContract.parseHudJson(fullJson(updatedAt = now))!!
        assertFalse(MiniHudContract.isFresh(stale, now + 16_000L))
        assertEquals(snap, guard.onPoll(stale, now + 16_000L))
        // …and past the grace window it finally lets go.
        assertNull(guard.onPoll(stale, now + 20_001L))
    }

    @Test
    fun `no held route means null and inactive reads as idle`() {
        val guard = MiniHudStabilizer()
        assertNull(guard.onPoll(null, now))
        val idle = HudSnapshot(false, null, null, null, null, now)
        assertEquals(idle, guard.onPoll(idle, now))
        assertNull(guard.heldSnapshot)
    }

    // --- gateway selection -------------------------------------------------------------------------

    @Test
    fun `ipv4 default route gateway wins over ipv6 and non-default routes`() {
        val picked = MiniHudContract.pickGateway(
            listOf(
                GatewayCandidate("192.168.0.1", defaultRoute = false, ipv4 = true),
                GatewayCandidate("2001:db8::1", defaultRoute = true, ipv4 = false),
                GatewayCandidate("192.168.43.1", defaultRoute = true, ipv4 = true),
            ),
            dhcpGateway = "10.0.0.1",
        )
        assertEquals("192.168.43.1", picked)
    }

    @Test
    fun `link-local and loopback gateways are skipped`() {
        val picked = MiniHudContract.pickGateway(
            listOf(
                GatewayCandidate("fe80::1%wlan0", defaultRoute = true, ipv4 = false),
                GatewayCandidate("169.254.10.1", defaultRoute = true, ipv4 = true),
                GatewayCandidate(null, defaultRoute = true, ipv4 = true),
                GatewayCandidate("10.0.0.1", defaultRoute = true, ipv4 = true),
            ),
            dhcpGateway = null,
        )
        assertEquals("10.0.0.1", picked)
    }

    @Test
    fun `falls back to dhcp gateway when no default route is usable`() {
        val picked = MiniHudContract.pickGateway(
            listOf(GatewayCandidate("192.168.1.1", defaultRoute = false, ipv4 = true)),
            dhcpGateway = "192.168.43.1",
        )
        assertEquals("192.168.43.1", picked)

        val globalV6Only = MiniHudContract.pickGateway(
            listOf(GatewayCandidate("2001:db8::1", defaultRoute = true, ipv4 = false)),
            dhcpGateway = null,
        )
        assertEquals("2001:db8::1", globalV6Only)
    }

    @Test
    fun `no usable gateway is null`() {
        assertNull(MiniHudContract.pickGateway(emptyList(), null))
        assertNull(MiniHudContract.pickGateway(emptyList(), "0.0.0.0"))
        assertNull(MiniHudContract.pickGateway(listOf(GatewayCandidate("127.0.0.1", defaultRoute = true, ipv4 = true)), null))
    }

    // --- server address ----------------------------------------------------------------------------

    @Test
    fun `blank setting uses the auto-detected gateway on the default port`() {
        assertEquals("http://192.168.43.1:18480", MiniHudContract.resolveBaseUrl("", "192.168.43.1"))
        assertEquals("http://192.168.43.1:18480", MiniHudContract.resolveBaseUrl("   ", " 192.168.43.1 "))
        assertNull(MiniHudContract.resolveBaseUrl("", null))
    }

    @Test
    fun `custom setting wins over the gateway and keeps its own port`() {
        assertEquals("http://192.168.1.5:18480", MiniHudContract.resolveBaseUrl("192.168.1.5", "192.168.43.1"))
        assertEquals("http://10.0.0.2:9000", MiniHudContract.resolveBaseUrl("http://10.0.0.2:9000/", "192.168.43.1"))
        assertEquals("http://myphone:8080", MiniHudContract.resolveBaseUrl("myphone:8080", null))
        assertEquals("http://[fe80::1]:18480", MiniHudContract.resolveBaseUrl("fe80::1", null))
        assertEquals("http://[fe80::1]:8080", MiniHudContract.resolveBaseUrl("[fe80::1]:8080", null))
        assertEquals("http://192.168.43.1:18480/hud", MiniHudContract.hudUrl(MiniHudContract.resolveBaseUrl("192.168.43.1", null)!!))
        assertEquals("http://192.168.43.1:18480/hud", MiniHudContract.hudUrl("http://192.168.43.1:18480/"))
    }
}
