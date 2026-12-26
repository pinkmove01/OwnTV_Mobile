package tv.own.owntv.mobile.hud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Custom 버전25: the 미니 HUD's shared DroidPod v7 contract — parsing, freshness, formatting, gateway. */
class MiniHudContractTest {

    private val labels = HudLabels(
        arrivalSuffix = " 도착",
        minutesSuffix = "분",
        speedSuffix = "km/h",
        detailSeparator = " · ",
        clockSeparator = " | ",
    )

    private val now = 1_798_250_000_000L

    private fun fullJson(updatedAt: Long = now - 1_000L): String =
        """{"active": true, "eta": "10:32", "remaining_min": 7, "remaining_distance": "2.4km", """ +
            """"speed_kmh": 48, "updated_at_ms": $updatedAt}"""

    // --- parsing ---------------------------------------------------------------------------------

    @Test
    fun `parses the full DroidPod v7 payload`() {
        val snap = MiniHudContract.parseHudJson(fullJson())!!
        assertTrue(snap.active)
        assertEquals("10:32", snap.eta)
        assertEquals(7, snap.remainingMin)
        assertEquals("2.4km", snap.remainingDistance)
        assertEquals(48, snap.speedKmh)
        assertEquals(now - 1_000L, snap.updatedAtMs)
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

    // --- freshness & formatting --------------------------------------------------------------------

    @Test
    fun `fresh active navigation formats the full line`() {
        val snap = MiniHudContract.parseHudJson(fullJson())!!
        assertEquals(
            "10:25 | 10:32 도착 · 7분 · 2.4km · 48km/h",
            MiniHudContract.formatLine("10:25", snap, now, labels),
        )
    }

    @Test
    fun `stale payload older than 15 seconds falls back to the clock`() {
        val stale = MiniHudContract.parseHudJson(fullJson(updatedAt = now - 15_001L))!!
        assertFalse(MiniHudContract.isFresh(stale, now))
        assertNull(MiniHudContract.formatDetails(stale, now, labels))
        assertEquals("10:25", MiniHudContract.formatLine("10:25", stale, now, labels))

        val atBoundary = MiniHudContract.parseHudJson(fullJson(updatedAt = now - 15_000L))!!
        assertTrue(MiniHudContract.isFresh(atBoundary, now))
    }

    @Test
    fun `inactive navigation shows only the clock`() {
        val inactive = HudSnapshot(false, "10:32", 7, "2.4km", 48, now)
        assertNull(MiniHudContract.formatDetails(inactive, now, labels))
        assertEquals("10:25", MiniHudContract.formatLine("10:25", inactive, now, labels))
    }

    @Test
    fun `missing navigation data shows only the clock`() {
        assertNull(MiniHudContract.formatDetails(null, now, labels))
        assertEquals("10:25", MiniHudContract.formatLine("10:25", null, now, labels))
        // active and fresh but every field null: nothing to append.
        val empty = HudSnapshot(true, null, null, null, null, now)
        assertEquals("10:25", MiniHudContract.formatLine("10:25", empty, now, labels))
    }

    @Test
    fun `null fields are omitted from the line`() {
        val etaOnly = HudSnapshot(true, "10:32", null, null, null, now)
        assertEquals("10:32 도착", MiniHudContract.formatDetails(etaOnly, now, labels))

        val noEta = HudSnapshot(true, null, 7, "2.4km", null, now)
        assertEquals("7분 · 2.4km", MiniHudContract.formatDetails(noEta, now, labels))

        val etaAndSpeed = HudSnapshot(true, "10:32", null, null, 0, now)
        assertEquals("10:32 도착 · 0km/h", MiniHudContract.formatDetails(etaAndSpeed, now, labels))

        val distanceOnly = HudSnapshot(true, null, null, "2.4km", null, now)
        assertEquals("2.4km", MiniHudContract.formatDetails(distanceOnly, now, labels))
        assertEquals("10:25 | 2.4km", MiniHudContract.formatLine("10:25", distanceOnly, now, labels))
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
