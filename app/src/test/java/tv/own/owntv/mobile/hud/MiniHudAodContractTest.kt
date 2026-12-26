package tv.own.owntv.mobile.hud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Custom 버전28: the fullscreen AOD navi screen's contract — three big rows from the DroidPod v8
 * snapshot, the same green ranges as the mini HUD pill (도착 / 남음 / turn arrow), the idle clock
 * fallback, the dimmed window brightness and the auto-AOD timeout logic.
 * Custom 버전29: the auto-AOD choices now include 2분 (default 3분) and playback holds the auto-AOD
 * back — a playing/buffering engine or an open player screen stops it however long the wait, and
 * the idle timer starts its full window over the moment playback ends.
 * Custom 버전30: the passenger guide — header, three numbered lines, physical button hints and the
 * camera notice — with every parenthetical yellow.
 * Custom 버전31: four polishes on the real tablet photo — the volume hint is stacked as
 * `우측 아래 버튼 2개` above an all-yellow `(볼륨 업·다운)` line, guide line 3 drops its
 * return-minutes parenthetical and splits around a real Compose Row home icon (no U+FFFC /
 * InlineTextContent placeholder), and the faint bottom-left corner clock is gone.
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
    fun `auto AOD choices are off 1 2 3 5 minutes with 3 minutes as the default`() {
        assertEquals(listOf(0, 1, 2, 3, 5), MiniHudContract.AOD_AUTO_MINUTE_CHOICES)
        assertEquals(3, MiniHudContract.AOD_AUTO_DEFAULT_MINUTES)
        assertTrue(MiniHudContract.AOD_AUTO_DEFAULT_MINUTES in MiniHudContract.AOD_AUTO_MINUTE_CHOICES)
    }

    @Test
    fun `auto AOD timeout maps minutes to milliseconds including the 2 minute choice`() {
        assertEquals(0L, MiniHudContract.aodAutoTimeoutMs(0))
        assertEquals(0L, MiniHudContract.aodAutoTimeoutMs(-3))
        assertEquals(60_000L, MiniHudContract.aodAutoTimeoutMs(1))
        assertEquals(120_000L, MiniHudContract.aodAutoTimeoutMs(2))
        assertEquals(180_000L, MiniHudContract.aodAutoTimeoutMs(3))
        assertEquals(300_000L, MiniHudContract.aodAutoTimeoutMs(5))
    }

    @Test
    fun `auto AOD never triggers while off and fires exactly at the chosen timeout`() {
        assertFalse(MiniHudContract.shouldEnterAod(0, 10 * 60 * 60 * 1000L))
        assertFalse(MiniHudContract.shouldEnterAod(-1, 10 * 60 * 60 * 1000L))

        assertFalse(MiniHudContract.shouldEnterAod(1, 59_999L))
        assertTrue(MiniHudContract.shouldEnterAod(1, 60_000L))

        assertFalse(MiniHudContract.shouldEnterAod(2, 119_999L))
        assertTrue(MiniHudContract.shouldEnterAod(2, 120_000L))

        assertFalse(MiniHudContract.shouldEnterAod(3, 179_999L))
        assertTrue(MiniHudContract.shouldEnterAod(3, 180_000L))

        assertFalse(MiniHudContract.shouldEnterAod(5, 299_999L))
        assertTrue(MiniHudContract.shouldEnterAod(5, 300_000L))
    }

    // --- Custom 버전29: playback-aware auto AOD ---------------------------------------------------

    @Test
    fun `playing blocks auto AOD even long past the timeout`() {
        // A film or live channel left running for hours: no timeout matters while it plays.
        assertFalse(MiniHudContract.shouldEnterAod(3, 3 * 60 * 60 * 1000L, playbackActive = true))
        assertFalse(MiniHudContract.shouldEnterAod(1, 10 * 60 * 1000L, playbackActive = true))
        assertFalse(MiniHudContract.shouldEnterAod(2, 120_000L, playbackActive = true))
        assertFalse(MiniHudContract.shouldEnterAod(MiniHudContract.AOD_AUTO_DEFAULT_MINUTES, 24 * 60 * 60 * 1000L, playbackActive = true))
    }

    @Test
    fun `with nothing playing the same idle time enters AOD after the timeout`() {
        assertFalse(MiniHudContract.shouldEnterAod(3, 179_999L, playbackActive = false))
        assertTrue(MiniHudContract.shouldEnterAod(3, 180_000L, playbackActive = false))
        assertTrue(MiniHudContract.shouldEnterAod(2, 120_000L, playbackActive = false))
        assertTrue(MiniHudContract.shouldEnterAod(3, 3 * 60 * 60 * 1000L, playbackActive = false))
        // Off stays off whatever the idle time and playback state.
        assertFalse(MiniHudContract.shouldEnterAod(0, 24 * 60 * 60 * 1000L, playbackActive = false))
    }

    @Test
    fun `a player screen, a playing engine or a buffering engine each count as playback`() {
        assertTrue(MiniHudContract.isAodPlaybackActive(playerScreenVisible = true, enginePlaying = false))
        assertTrue(MiniHudContract.isAodPlaybackActive(playerScreenVisible = false, enginePlaying = true))
        assertTrue(MiniHudContract.isAodPlaybackActive(false, false, engineBuffering = true))
        assertTrue(MiniHudContract.isAodPlaybackActive(true, true, engineBuffering = true))
        assertFalse(MiniHudContract.isAodPlaybackActive(playerScreenVisible = false, enginePlaying = false))
        assertFalse(MiniHudContract.isAodPlaybackActive(false, false, engineBuffering = false))
    }

    @Test
    fun `while playing the idle clock reads zero and the anchor follows the clock`() {
        val anchorBefore = 1_000_000L
        val now = anchorBefore + 4 * 60 * 60 * 1000L
        assertEquals(0L, MiniHudContract.aodIdleMs(now, anchorBefore, playbackActive = true))
        assertEquals(now, MiniHudContract.nextAodIdleAnchor(anchorBefore, now, playbackActive = true))
        // Not playing: the anchor stays where the last touch (or the end of playback) put it.
        assertEquals(4 * 60 * 60 * 1000L, MiniHudContract.aodIdleMs(now, anchorBefore, playbackActive = false))
        assertEquals(anchorBefore, MiniHudContract.nextAodIdleAnchor(anchorBefore, now, playbackActive = false))
        // A clock that somehow went backwards never shows negative idle.
        assertEquals(0L, MiniHudContract.aodIdleMs(anchorBefore, now, playbackActive = false))
    }

    @Test
    fun `returning from playback restarts the full idle window`() {
        val timeout = MiniHudContract.aodAutoTimeoutMs(3) // 180 s
        val startAnchor = 1_000_000L
        var anchor = startAnchor
        // A three-hour film plays: every 5 s tick pushes the anchor on, idle stays zero.
        for (tick in 1..2160) {
            val now = anchor + 5_000L
            anchor = MiniHudContract.nextAodIdleAnchor(anchor, now, playbackActive = true)
            val idle = MiniHudContract.aodIdleMs(now, anchor, playbackActive = true)
            assertEquals(0L, idle)
            assertFalse(MiniHudContract.shouldEnterAod(3, idle, playbackActive = true))
        }
        // The film ends with the anchor at the last playing tick: counted from the pre-film anchor
        // the same moment is hours past the timeout, but the window now starts again in full.
        val playbackEnd = anchor
        assertTrue(MiniHudContract.shouldEnterAod(3, playbackEnd - startAnchor, playbackActive = false))
        assertFalse(MiniHudContract.shouldEnterAod(3, MiniHudContract.aodIdleMs(playbackEnd + timeout - 1, anchor, false), false))
        assertTrue(MiniHudContract.shouldEnterAod(3, MiniHudContract.aodIdleMs(playbackEnd + timeout, anchor, false), false))
        // Ticks after playback ends do not move the anchor on their own.
        assertEquals(anchor, MiniHudContract.nextAodIdleAnchor(anchor, playbackEnd + 30_000L, playbackActive = false))
        assertEquals(30_000L, MiniHudContract.aodIdleMs(playbackEnd + 30_000L, anchor, playbackActive = false))
    }

    // --- Custom 버전30/31: the passenger guide, physical button hints and camera notice ----------

    private fun guide(
        line3: String = "3. 영상 시청 중 원치 않으시면 홈 아이콘을 누르세요",
        homeWord: String = "홈",
        volumeHint: String = "우측 아래 버튼 2개 (볼륨 업·다운)",
    ): AodGuide = MiniHudContract.formatAodGuide(
        header = "안전운전 하겠습니다.",
        line1 = "1. 화면을 터치하면 바로 피클티비가 열립니다.",
        line2 = "2. 원하시는 영상 맘편히 사용하세요. (무료)",
        line3 = line3,
        powerHint = "우측 측면 버튼 (전원)",
        volumeHint = volumeHint,
        cameraNotice = "카메라는 스티커로 가렸습니다.",
        homeWord = homeWord,
    )

    private fun AodGuideLine.yellowText(): String =
        if (yellowStart >= 0 && yellowEnd > yellowStart) text.substring(yellowStart, yellowEnd) else ""

    /** What the AOD screen draws for this line: the home icon is drawn at [AodGuideLine.iconAfter]. */
    private fun AodGuideLine.renderedText(): String =
        if (iconAfter in 0..text.length) text.substring(0, iconAfter) + "⌂" + text.substring(iconAfter) else text

    private fun AodGuide.allText(): List<String> =
        lines.map { it.text } + listOfNotNull(powerHint.text, volumeHint.text, volumeHintParen?.text, cameraNotice)

    @Test
    fun `the v31 guide carries the exact passenger-facing wording`() {
        val g = guide()
        assertEquals("안전운전 하겠습니다.", g.header)
        assertFalse(g.header.contains("태블릿 사용법"))
        assertEquals(
            listOf(
                "1. 화면을 터치하면 바로 피클티비가 열립니다.",
                "2. 원하시는 영상 맘편히 사용하세요. (무료)",
                "3. 영상 시청 중 원치 않으시면 홈 아이콘을 누르세요",
            ),
            g.lines.map { it.text },
        )
        assertEquals("우측 측면 버튼 (전원)", g.powerHint.text)
        assertEquals("우측 아래 버튼 2개", g.volumeHint.text)
        assertEquals("(볼륨 업·다운)", g.volumeHintParen!!.text)
        assertEquals("카메라는 스티커로 가렸습니다.", g.cameraNotice)
        assertFalse(g.cameraNotice.contains("만지지 마세요"))
    }

    @Test
    fun `line 3 drops the return-minutes suffix and has no yellow or placeholder character`() {
        val line3 = guide().lines[2]
        assertFalse(line3.text.contains("내비 화면으로 돌아갑니다"))
        assertFalse(line3.text.contains("분 후"))
        assertFalse(line3.text.contains("("))
        assertFalse(line3.text.contains(")"))
        // No yellow on line 3 at all — the whole line is soft white.
        assertEquals(-1, line3.yellowStart)
        assertEquals(-1, line3.yellowEnd)
        assertEquals("", line3.yellowText())
        // The v30 inline slot character must not appear anywhere in the guide.
        val g = guide()
        for (text in g.allText() + g.header) {
            assertFalse(text.contains('\uFFFC'))
        }
    }

    @Test
    fun `line 3 splits at the home icon right after 홈 and nowhere else`() {
        val g = guide()
        val line3 = g.lines[2]
        assertTrue(line3.iconAfter in 1 until line3.text.length)
        assertEquals("홈", line3.text.substring(line3.iconAfter - 1, line3.iconAfter))
        assertEquals("3. 영상 시청 중 원치 않으시면 홈", line3.text.substring(0, line3.iconAfter))
        assertEquals(" 아이콘을 누르세요", line3.text.substring(line3.iconAfter))
        assertEquals(
            "3. 영상 시청 중 원치 않으시면 홈⌂ 아이콘을 누르세요",
            line3.renderedText(),
        )
        // Only line 3 carries the icon; line 1, line 2 and the hints never do.
        assertEquals(-1, g.lines[0].iconAfter)
        assertEquals(-1, g.lines[1].iconAfter)
        assertEquals(-1, g.powerHint.iconAfter)
        // (volume hint fields are checked in the volume-hint test below)
    }

    @Test
    fun `no home icon is placed when the home word is absent or blank`() {
        assertEquals(-1, guide(homeWord = "").lines[2].iconAfter)
        assertEquals(-1, guide(homeWord = "없는말").lines[2].iconAfter)
        val noIcon = guide(homeWord = "").lines[2]
        assertEquals(noIcon.text, noIcon.renderedText())
    }

    @Test
    fun `volume hint is stacked as the label then the all-yellow parenthetical`() {
        val g = guide()
        val paren = g.volumeHintParen!!
        assertEquals("우측 아래 버튼 2개", g.volumeHint.text)
        assertEquals(-1, g.volumeHint.yellowStart)
        assertEquals(-1, g.volumeHint.yellowEnd)
        assertEquals(-1, g.volumeHint.iconAfter)
        assertEquals("(볼륨 업·다운)", paren.text)
        // The whole parenthetical line is yellow, parentheses included.
        assertEquals(0, paren.yellowStart)
        assertEquals(paren.text.length, paren.yellowEnd)
        assertEquals("(볼륨 업·다운)", paren.yellowText())
        assertEquals('(', paren.text.first())
        assertEquals(')', paren.text.last())
        assertEquals(-1, paren.iconAfter)
        // The label and the parenthetical are the one original hint line, cut at the '('.
        assertEquals("우측 아래 버튼 2개 (볼륨 업·다운)", g.volumeHint.text + " " + paren.text)
        // Without a parenthetical there is no second line to draw.
        val bare = guide(volumeHint = "우측 아래 버튼 2개")
        assertEquals("우측 아래 버튼 2개", bare.volumeHint.text)
        assertEquals(null, bare.volumeHintParen)
    }

    @Test
    fun `yellow strictly wraps each parenthetical including its parentheses`() {
        val g = guide()
        // Line 1 has no parenthetical → no yellow at all.
        assertEquals(-1, g.lines[0].yellowStart)
        assertEquals(-1, g.lines[0].yellowEnd)
        assertEquals("", g.lines[0].yellowText())

        assertEquals("(무료)", g.lines[1].yellowText())
        assertEquals("2. 원하시는 영상 맘편히 사용하세요. ", g.lines[1].text.substring(0, g.lines[1].yellowStart))
        assertEquals(g.lines[1].text.length, g.lines[1].yellowEnd)

        // v31: line 3 has no parenthetical any more.
        assertEquals("", g.lines[2].yellowText())
        assertEquals(-1, g.lines[2].yellowStart)

        assertEquals("(전원)", g.powerHint.yellowText())
        assertEquals("우측 측면 버튼 ", g.powerHint.text.substring(0, g.powerHint.yellowStart))
        assertEquals(g.powerHint.text.length, g.powerHint.yellowEnd)

        // Every yellow range stays inside its line.
        for (line in g.lines + listOfNotNull(g.powerHint, g.volumeHint, g.volumeHintParen)) {
            if (line.yellowStart >= 0) {
                assertTrue(line.yellowEnd > line.yellowStart)
                assertTrue(line.yellowEnd <= line.text.length)
            }
        }
        for (line in g.lines + g.powerHint) {
            if (line.yellowStart >= 0) {
                assertEquals('(', line.text[line.yellowStart])
                assertEquals(')', line.text[line.yellowEnd - 1])
            }
        }
    }

    @Test
    fun `the yellow range helper finds the last parenthetical or nothing`() {
        assertEquals(null, MiniHudContract.aodYellowParenRange("괄호 없음"))
        assertEquals(null, MiniHudContract.aodYellowParenRange("("))
        assertEquals(null, MiniHudContract.aodYellowParenRange(")"))
        assertEquals(2..4, MiniHudContract.aodYellowParenRange("가 (나)"))
        val text = "앞 (하나) (둘)"
        val range = MiniHudContract.aodYellowParenRange(text)!!
        assertEquals("(둘)", text.substring(range.first, range.last + 1))
    }

    @Test
    fun `the AOD activity uses a real Row home icon and has no placeholder or corner clock`() {
        val source = File("src/main/java/tv/own/owntv/mobile/hud/MiniHudAodActivity.kt")
        assertTrue("expected to run from the app module, cwd=${File(".").absolutePath}", source.isFile)
        // Comments explain the old v30 approach; only the compiled code is checked.
        val code = source.readText()
            .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("//.*"), "")
        // v31: no inline placeholder character (it rendered as a literal [OBJ] box on the tablet).
        assertFalse(code.contains("InlineTextContent"))
        assertFalse(code.contains("Placeholder"))
        assertFalse(code.contains("uFFFC", ignoreCase = true))
        assertFalse(code.contains("\uFFFC"))
        // v31: the faint bottom-left corner clock is gone; the centre idle clock stays.
        assertFalse(code.contains("AodCornerClock"))
        assertFalse(code.contains("AOD_CLOCK_START"))
        assertFalse(code.contains("AOD_CLOCK_BOTTOM"))
        assertFalse(code.contains("AOD_CLOCK_FRACTION"))
        assertTrue(code.contains("formatAodClock"))
        // v31: line 3 carries no return-minutes suffix, and the volume hint is two Texts.
        assertFalse(code.contains("aodGuideMinutes"))
        assertFalse(code.contains("내비 화면으로 돌아갑니다"))
        assertFalse(code.contains("만지지 마세요"))
        assertTrue(code.contains("MobileIcons.Home"))
        assertTrue(code.contains("volumeHintParen"))
    }
}
