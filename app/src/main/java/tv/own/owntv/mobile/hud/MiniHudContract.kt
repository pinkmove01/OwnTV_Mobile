package tv.own.owntv.mobile.hud

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Custom 버전27: the always-on mini HUD overlay's shared contract with DroidPod v8.
 *
 * DroidPod (공폰) serves one small JSON document at `GET http://{host}:18480/hud` while navigation
 * runs; the tablet's HUD polls it every 1.5 s and shows a single line in the top-right corner.
 *
 * While navigating (`active == true`) the line has NO leading clock and NO speed anymore — the
 * arrival time carries the clock and the turn-by-turn arrow sits at the FAR RIGHT:
 * `13:34 도착 · 29분 남음 · 16km | ↱ 43m` (the ` | ↱ 43m` turn segment is omitted when DroidPod
 * sends no `turn_dir` / `turn_distance`, e.g. the v7 payload; there is never a trailing
 * separator). `도착`, the `남음` word and the turn arrow glyph are bright green #4ADE80 in the
 * overlay, everything else crisp white. When idle the line falls back to the quiet clock alone
 * (`12:01`) — or disappears when the user chose `대기 중(내비 꺼짐)에는 시계 숨기기`.
 *
 * Everything here is plain Kotlin with no Android imports so it can be unit tested on the JVM:
 * the parser, the formatting rules (and where the overlay colours `도착` / `남음` / the arrow),
 * the pinned top coordinate and the gateway/address selection. The flicker guard lives in
 * [MiniHudStabilizer].
 */
data class HudSnapshot(
    val active: Boolean,
    val eta: String?,
    val remainingMin: Int?,
    val remainingDistance: String?,
    /** Still parsed for compatibility with the DroidPod payload, but Custom 버전27 never shows it. */
    val speedKmh: Int?,
    val updatedAtMs: Long,
    /** DroidPod v8: `left`, `right`, `slight_left`, `slight_right`, `straight`, `uturn`, `exit`, `arrive` or null. */
    val turnDir: String? = null,
    /** DroidPod v8: the distance to the next turn, e.g. `43m` — null with v7 or when unknown. */
    val turnDistance: String? = null,
)

/** Words the single HUD line is built from. Passed in from resources, so the logic stays translatable. */
data class HudLabels(
    val arrivalSuffix: String,
    /** Custom 버전26: `분 남음` (was `분`); Custom 버전27 colours its trailing `남음` word green. */
    val minutesSuffix: String,
    val detailSeparator: String,
    val clockSeparator: String,
)

/**
 * One formatted HUD line plus the character ranges the overlay paints bright green (#4ADE80):
 * the `도착` word, the trailing `남음` word of `분 남음`, and the turn arrow glyph at the far
 * right. Any range is -1 (start) / -1 (end) when that piece is not on the line.
 */
data class HudLine(
    val text: String,
    val arrivalStart: Int = -1,
    val arrivalEnd: Int = -1,
    val arrowStart: Int = -1,
    val arrowEnd: Int = -1,
    val minutesWordStart: Int = -1,
    val minutesWordEnd: Int = -1,
)

/**
 * Custom 버전28: one big row of the fullscreen AOD screen — [text] plus the character range the
 * screen paints bright green (#4ADE80), exactly like the mini HUD pill: `도착`, the trailing `남음`
 * word, and the turn arrow glyph. -1 / -1 means no green part in that row.
 */
data class AodRow(
    val text: String,
    val greenStart: Int = -1,
    val greenEnd: Int = -1,
)

/**
 * Custom 버전28: what the AOD screen draws. While navigating ([active]) [rows] holds up to three
 * centred rows, biggest first: `14:14 도착`, `23분 남음 · 10km`, `↱ 43m`. Idle (or a route with no
 * field to show) is [active] false with no rows — the screen then shows the large dimmed clock.
 */
data class AodDisplay(
    val active: Boolean,
    val rows: List<AodRow>,
)

/**
 * Custom 버전30: one line of the AOD screen's passenger guide — the numbered instructions at the
 * bottom-left and the physical button hints at the bottom-right. [yellowStart]..[yellowEnd] (end
 * exclusive) is the part painted yellow (#FACC15): the parenthetical `(...)`, parentheses included;
 * everything else stays soft white (#C8C8C8). -1 / -1 means no yellow part on that line.
 *
 * [iconAfter] is the character index after which the home icon (the bottom tab bar's Home glyph in
 * `#C8C8C8`) is drawn — after `홈` on guide line 3; -1 means no icon on that line. It is a plain
 * split index: the screen draws `text[0..iconAfter)` and `text[iconAfter..)` as two Texts with a
 * real vector [Icon] between them (Custom 버전31: no inline placeholder character is inserted).
 */
data class AodGuideLine(
    val text: String,
    val yellowStart: Int = -1,
    val yellowEnd: Int = -1,
    val iconAfter: Int = -1,
)

/**
 * Custom 버전30: everything the AOD screen shows besides the huge navigation rows — the top
 * `안전운전 하겠습니다.` header, the three passenger guide lines (bottom-left), the two physical
 * button hints (bottom-right) and the camera sticker notice (bottom-centre, all yellow).
 *
 * Custom 버전31: the bottom-right volume hint is stacked on two lines — [volumeHint] is the soft
 * white label (`우측 아래 버튼 2개`) and [volumeHintParen] is the all-yellow parenthetical
 * (`(볼륨 업·다운)`) drawn right under it, right above the ↓ arrow. [volumeHintParen] is null when
 * the hint carries no parenthetical (nothing to draw on the second line).
 */
data class AodGuide(
    val header: String,
    val lines: List<AodGuideLine>,
    val powerHint: AodGuideLine,
    val volumeHint: AodGuideLine,
    val volumeHintParen: AodGuideLine?,
    val cameraNotice: String,
)

/** One default-route (or other) gateway candidate, flattened from LinkProperties.RouteInfo for testing. */
data class GatewayCandidate(
    val address: String?,
    val defaultRoute: Boolean,
    val ipv4: Boolean,
)

object MiniHudContract {
    const val DEFAULT_PORT = 18480
    const val HUD_PATH = "/hud"

    /** How old `updated_at_ms` may be before an `active == true` payload stops counting as a live reading. */
    const val FRESH_WINDOW_MS = 15_000L

    /** Custom 버전26: how long the last active snapshot is held while polls fail or go silent. */
    const val GRACE_WINDOW_MS = 20_000L

    /** Custom 버전26: how many `active == false` answers in a row are needed to drop back to the clock. */
    const val INACTIVE_DROP_COUNT = 2

    const val POLL_INTERVAL_MS = 1_500L

    /** Custom 버전26: smoother timeouts (was 1.2 s for both) so a slow Wi-Fi hop does not count as a miss. */
    const val CONNECT_TIMEOUT_MS = 1_800
    const val READ_TIMEOUT_MS = 2_200

    const val MAX_BODY_CHARS = 4_096

    private const val KEY_ACTIVE = "active"
    private const val KEY_ETA = "eta"
    private const val KEY_REMAINING_MIN = "remaining_min"
    private const val KEY_REMAINING_DISTANCE = "remaining_distance"
    private const val KEY_SPEED_KMH = "speed_kmh"
    private const val KEY_TURN_DIR = "turn_dir"
    private const val KEY_TURN_DISTANCE = "turn_distance"
    private const val KEY_UPDATED_AT_MS = "updated_at_ms"

    private val KNOWN_KEYS = setOf(
        KEY_ACTIVE, KEY_ETA, KEY_REMAINING_MIN, KEY_REMAINING_DISTANCE, KEY_SPEED_KMH,
        KEY_TURN_DIR, KEY_TURN_DISTANCE, KEY_UPDATED_AT_MS,
    )

    private const val DIR_LEFT = "left"
    private const val DIR_RIGHT = "right"
    private const val DIR_SLIGHT_LEFT = "slight_left"
    private const val DIR_SLIGHT_RIGHT = "slight_right"
    private const val DIR_STRAIGHT = "straight"
    private const val DIR_UTURN = "uturn"
    private const val DIR_EXIT = "exit"
    private const val DIR_ARRIVE = "arrive"

    private const val ARROW_LEFT = "↰"
    private const val ARROW_RIGHT = "↱"
    private const val ARROW_SLIGHT_LEFT = "↖"
    private const val ARROW_SLIGHT_RIGHT = "↗"
    private const val ARROW_STRAIGHT = "↑"
    private const val ARROW_UTURN = "↺"
    private const val ARROW_EXIT = "⤴"
    // Custom 버전26: a plain glyph rather than the 🏁 emoji so it takes the same green tint as 도착
    // (the user: "방향도 녹색으로").
    private const val ARROW_ARRIVE = "●"

    /**
     * Parse the `/hud` document. Tolerant of null or missing fields (they become null / false),
     * including `turn_dir` / `turn_distance` which a DroidPod v7 payload never sends. A document
     * that is not a flat JSON object or carries none of the contract's keys is rejected as null so
     * a stray HTML error page never looks like navigation data.
     */
    fun parseHudJson(json: String): HudSnapshot? {
        val fields = parseFlatObject(json) ?: return null
        if (fields.keys.none { it in KNOWN_KEYS }) return null
        val active = (fields[KEY_ACTIVE] as? JsonValue.Bool)?.value ?: false
        val eta = stringValue(fields[KEY_ETA])
        val remainingMin = intValue(fields[KEY_REMAINING_MIN])
        val distance = distanceValue(fields[KEY_REMAINING_DISTANCE])
        val speed = intValue(fields[KEY_SPEED_KMH])
        val turnDir = stringValue(fields[KEY_TURN_DIR])?.lowercase()
        val turnDistance = stringValue(fields[KEY_TURN_DISTANCE])
        val updated = longValue(fields[KEY_UPDATED_AT_MS]) ?: 0L
        return HudSnapshot(
            active = active,
            eta = eta,
            remainingMin = remainingMin,
            remainingDistance = distance,
            speedKmh = speed,
            updatedAtMs = updated,
            turnDir = turnDir,
            turnDistance = turnDistance,
        )
    }

    /** Active navigation whose payload was refreshed within the last 15 seconds. */
    fun isFresh(snapshot: HudSnapshot, nowMs: Long): Boolean =
        snapshot.active && abs(nowMs - snapshot.updatedAtMs) <= FRESH_WINDOW_MS

    /** DroidPod v8's `turn_dir` → the arrow glyph; an unknown or missing direction is null. */
    fun turnArrow(turnDir: String?): String? = when (turnDir?.trim()?.lowercase()) {
        DIR_LEFT -> ARROW_LEFT
        DIR_RIGHT -> ARROW_RIGHT
        DIR_SLIGHT_LEFT -> ARROW_SLIGHT_LEFT
        DIR_SLIGHT_RIGHT -> ARROW_SLIGHT_RIGHT
        DIR_STRAIGHT -> ARROW_STRAIGHT
        DIR_UTURN -> ARROW_UTURN
        DIR_EXIT -> ARROW_EXIT
        DIR_ARRIVE -> ARROW_ARRIVE
        else -> null
    }

    /**
     * The v27 route body: `13:34 도착 · 29분 남음 · 16km`, or null when the snapshot is not an active
     * navigation or carries no field to show. The speed (`0km/h`) is gone — Custom 버전27 shows no
     * speed at all even though `speed_kmh` is still parsed. The caller has already decided (through
     * [MiniHudStabilizer]) that this snapshot is the one to display, so the timestamp is not
     * re-checked here.
     */
    fun formatDetails(snapshot: HudSnapshot?, labels: HudLabels): String? {
        if (snapshot == null || !snapshot.active) return null
        val parts = ArrayList<String>(3)
        snapshot.eta?.let { parts.add(it + labels.arrivalSuffix) }
        snapshot.remainingMin?.let { parts.add(it.toString() + labels.minutesSuffix) }
        snapshot.remainingDistance?.let { parts.add(it) }
        if (parts.isEmpty()) return null
        return parts.joinToString(labels.detailSeparator)
    }

    /** `↱ 43m`, `↱`, `43m`, or null when there is neither a known direction nor a distance. */
    fun formatTurn(snapshot: HudSnapshot?): String? {
        if (snapshot == null) return null
        val arrow = turnArrow(snapshot.turnDir)
        val distance = snapshot.turnDistance
        return when {
            arrow != null && distance != null -> arrow + TURN_GAP + distance
            arrow != null -> arrow
            distance != null -> distance
            else -> null
        }
    }

    /**
     * The whole HUD line. Active navigation: `13:34 도착 · 29분 남음 · 16km | ↱ 43m` — the turn
     * arrow + distance moved to the FAR RIGHT (Custom 버전27); no leading clock, no speed, and no
     * trailing separator ever (without turn info, e.g. DroidPod v7, it is just the route body).
     * Idle: the clock alone (`12:01`).
     *
     * The returned [HudLine] also carries the ranges the overlay colours bright green (#4ADE80):
     * the `도착` word, the trailing `남음` word of the minutes suffix, and the arrow glyph itself
     * (not the turn distance). Everything else — numbers, time, `분`, `km`, the turn distance —
     * stays crisp white.
     */
    fun formatLine(clock: String, snapshot: HudSnapshot?, labels: HudLabels): HudLine {
        if (snapshot == null || !snapshot.active) return HudLine(clock)

        val sb = StringBuilder()
        var arrivalStart = -1
        var arrivalEnd = -1
        var minutesWordStart = -1
        var minutesWordEnd = -1

        snapshot.eta?.let { eta ->
            if (sb.isNotEmpty()) sb.append(labels.detailSeparator)
            val partStart = sb.length
            sb.append(eta).append(labels.arrivalSuffix)
            val word = labels.arrivalSuffix.trim()
            if (word.isNotEmpty()) {
                val at = sb.indexOf(word, partStart)
                if (at >= 0) {
                    arrivalStart = at
                    arrivalEnd = at + word.length
                }
            }
        }
        snapshot.remainingMin?.let { min ->
            if (sb.isNotEmpty()) sb.append(labels.detailSeparator)
            val partStart = sb.length
            val suffix = labels.minutesSuffix
            sb.append(min).append(suffix)
            // Custom 버전27: the trailing word of `분 남음` (i.e. `남음`) takes the green; the
            // number and `분` stay white. A locale whose suffix has no separate word colours none.
            val trimmed = suffix.trimEnd()
            val word = trimmed.substringAfterLast(' ', "").trim()
            if (word.isNotEmpty()) {
                val end = partStart + min.toString().length + trimmed.length
                val start = end - word.length
                if (start >= partStart && end <= sb.length) {
                    minutesWordStart = start
                    minutesWordEnd = end
                }
            }
        }
        snapshot.remainingDistance?.let { distance ->
            if (sb.isNotEmpty()) sb.append(labels.detailSeparator)
            sb.append(distance)
        }
        if (sb.isEmpty()) return HudLine(clock)

        val details = sb.toString()
        val turn = formatTurn(snapshot)
        if (turn == null) {
            return HudLine(details, arrivalStart, arrivalEnd, minutesWordStart = minutesWordStart, minutesWordEnd = minutesWordEnd)
        }

        // Custom 버전27: turn arrow + distance at the FAR RIGHT, after ` | `; there is never a
        // trailing separator because the turn is the last thing on the line.
        val text = details + labels.clockSeparator + turn
        val turnStart = details.length + labels.clockSeparator.length
        val arrow = turnArrow(snapshot.turnDir)
        val arrowStart = if (arrow == null) -1 else turnStart
        val arrowEnd = if (arrow == null) -1 else turnStart + arrow.length
        return HudLine(
            text = text,
            arrivalStart = arrivalStart,
            arrivalEnd = arrivalEnd,
            arrowStart = arrowStart,
            arrowEnd = arrowEnd,
            minutesWordStart = minutesWordStart,
            minutesWordEnd = minutesWordEnd,
        )
    }

    // --- Custom 버전28: the fullscreen AOD (always-on display) navi screen ------------------------

    /**
     * Custom 버전28: the AOD screen's window brightness (`window.attributes.screenBrightness`) —
     * 8 % keeps the LCD tablet gentle on the eyes at night and saves battery while the screen stays
     * on (`FLAG_KEEP_SCREEN_ON`). A per-window override, so leaving the screen restores the normal
     * backlight at once.
     */
    const val AOD_WINDOW_BRIGHTNESS = 0.08f

    /**
     * Custom 버전29: the 자동 AOD 전환 choices, in minutes: `꺼짐 / 1분 / 2분 / 3분 / 5분`. 0 means off.
     * `2분` was added for the owner's "목록에서 2~3분 가만히 있을 때" — the default is 3 minutes.
     */
    val AOD_AUTO_MINUTE_CHOICES = listOf(0, 1, 2, 3, 5)

    /**
     * Default 자동 AOD 전환 = 3분 — with the playback guard below, a listed screen turns into the
     * black navi AOD after three quiet minutes while a film or channel keeps playing untouched.
     * A value the owner already stored (including an explicit 꺼짐) is kept as it is.
     */
    const val AOD_AUTO_DEFAULT_MINUTES = 3

    /**
     * Custom 버전28: `일정 시간 조작 없을 때 자동 AOD 전환` in milliseconds. Any non-positive value
     * (꺼짐, an unknown stored value) is 0 = never.
     */
    fun aodAutoTimeoutMs(minutes: Int): Long = if (minutes <= 0) 0L else minutes.toLong() * 60_000L

    /**
     * Custom 버전29: whether playback holds the auto-AOD back. A player screen that is open (the full
     * screen video player, Audio Player or Multiview) or an engine that is playing or buffering (a
     * live channel, a preview, a film, a recording, a local file or music) means the passenger is
     * watching something, so the screen must stay as it is however long nobody touches it.
     */
    fun isAodPlaybackActive(
        playerScreenVisible: Boolean,
        enginePlaying: Boolean,
        engineBuffering: Boolean = false,
    ): Boolean = playerScreenVisible || enginePlaying || engineBuffering

    /**
     * Custom 버전29: true when the idle monitor should open the AOD screen — the option is on,
     * [idleMs] elapsed and nothing is playing ([playbackActive]). Playback always wins: a film left
     * running for hours never drops into AOD.
     */
    fun shouldEnterAod(autoMinutes: Int, idleMs: Long, playbackActive: Boolean = false): Boolean {
        if (playbackActive) return false
        val timeout = aodAutoTimeoutMs(autoMinutes)
        return timeout > 0L && idleMs >= timeout
    }

    /**
     * Custom 버전29: idle time since the last touch, key, or end of playback. While [playbackActive]
     * the clock reads zero, so the full idle window starts over once playback ends.
     */
    fun aodIdleMs(nowMs: Long, lastInteractionMs: Long, playbackActive: Boolean): Long =
        if (playbackActive) 0L else (nowMs - lastInteractionMs).coerceAtLeast(0L)

    /**
     * Custom 버전29: the next anchor the idle timer counts from. Every tick spent with [playbackActive]
     * moves the anchor to now, so returning from a movie gives the passenger the whole idle window
     * again (a film that ran for two hours is not followed by an AOD a second after it ends).
     */
    fun nextAodIdleAnchor(lastInteractionMs: Long, nowMs: Long, playbackActive: Boolean): Long =
        if (playbackActive) nowMs else lastInteractionMs

    /**
     * Custom 버전28: the AOD screen's rows — the same DroidPod v8 facts and colour convention as
     * [formatLine], laid out for reading from across the car at night:
     *  1. `14:14 도착` — `도착` green, the time white.
     *  2. `23분 남음 · 10km` — `남음` green; missing parts drop out, never a dangling separator.
     *  3. `↱ 43m` — the arrow glyph green, the distance white (omitted without turn info).
     * Idle, null, or an active route with nothing to show → inactive with no rows (idle clock).
     */
    fun formatAod(snapshot: HudSnapshot?, labels: HudLabels): AodDisplay {
        if (snapshot == null || !snapshot.active) return AodDisplay(false, emptyList())
        val rows = ArrayList<AodRow>(3)

        snapshot.eta?.let { eta ->
            val text = eta + labels.arrivalSuffix
            val word = labels.arrivalSuffix.trim()
            val at = if (word.isEmpty()) -1 else text.indexOf(word, eta.length)
            rows.add(if (at >= 0) AodRow(text, at, at + word.length) else AodRow(text))
        }

        val detail = StringBuilder()
        var minutesWordStart = -1
        var minutesWordEnd = -1
        snapshot.remainingMin?.let { min ->
            val partStart = detail.length
            val suffix = labels.minutesSuffix
            detail.append(min).append(suffix)
            // The trailing word of `분 남음` (i.e. `남음`) is the green part, as on the pill.
            val trimmed = suffix.trimEnd()
            val word = trimmed.substringAfterLast(' ', "").trim()
            if (word.isNotEmpty()) {
                val end = partStart + min.toString().length + trimmed.length
                val start = end - word.length
                if (start >= partStart && end <= detail.length) {
                    minutesWordStart = start
                    minutesWordEnd = end
                }
            }
        }
        snapshot.remainingDistance?.let { distance ->
            if (detail.isNotEmpty()) detail.append(labels.detailSeparator)
            detail.append(distance)
        }
        if (detail.isNotEmpty()) {
            rows.add(AodRow(detail.toString(), minutesWordStart, minutesWordEnd))
        }

        formatTurn(snapshot)?.let { turn ->
            val arrow = turnArrow(snapshot.turnDir)
            rows.add(if (arrow != null) AodRow(turn, 0, arrow.length) else AodRow(turn))
        }

        if (rows.isEmpty()) return AodDisplay(false, emptyList())
        return AodDisplay(true, rows)
    }

    // --- Custom 버전30: the passenger guide and physical button hints ---------------------------

    /**
     * Custom 버전30: the yellow range of [text] — the last parenthetical `(...)`, both parentheses
     * included; null when there is none. The owner's rule: "괄호안 노란색" — yellow strictly inside
     * the parentheses.
     */
    fun aodYellowParenRange(text: String): IntRange? {
        val close = text.lastIndexOf(')')
        if (close < 0) return null
        val open = text.lastIndexOf('(', close)
        if (open < 0) return null
        return open..close
    }

    /**
     * Custom 버전30: build the AOD passenger guide from already-resolved text (Compose passes
     * `stringResource(...)`), marking each parenthetical yellow. [homeWord] is the word naming the
     * Home tab (`홈`): the home icon sits right after its first occurrence on line 3 (blank or
     * missing → no icon).
     *
     * Custom 버전31: guide line 3 carries no return-minutes parenthetical any more (the whole line
     * is `3. 영상 시청 중 원치 않으시면 홈 [icon] 아이콘을 누르세요`, soft white), and the volume
     * hint is cut at its parenthetical into two stacked lines: [AodGuide.volumeHint] (the label,
     * soft white) above [AodGuide.volumeHintParen] (the parenthetical, the whole line yellow).
     */
    fun formatAodGuide(
        header: String,
        line1: String,
        line2: String,
        line3: String,
        powerHint: String,
        volumeHint: String,
        cameraNotice: String,
        homeWord: String,
    ): AodGuide {
        fun line(text: String): AodGuideLine {
            val range = aodYellowParenRange(text)
            return if (range == null) AodGuideLine(text) else AodGuideLine(text, range.first, range.last + 1)
        }
        val third = line(line3).let { base ->
            val at = if (homeWord.isBlank()) -1 else line3.indexOf(homeWord)
            if (at < 0) base else base.copy(iconAfter = at + homeWord.length)
        }
        val volume = line(volumeHint)
        val volumeLabel = if (volume.yellowStart >= 0) {
            volumeHint.substring(0, volume.yellowStart).trimEnd()
        } else {
            volumeHint
        }
        val volumeParen: AodGuideLine? = if (volume.yellowStart >= 0) {
            val paren = volumeHint.substring(volume.yellowStart, volume.yellowEnd)
            AodGuideLine(paren, 0, paren.length)
        } else {
            null
        }
        return AodGuide(
            header = header,
            lines = listOf(line(line1), line(line2), third),
            powerHint = line(powerHint),
            volumeHint = AodGuideLine(volumeLabel),
            volumeHintParen = volumeParen,
            cameraNotice = cameraNotice,
        )
    }

    /**
     * Custom 버전27: the overlay pill's pinned top edge (px) — the stable status-bar inset measured
     * once at service creation (ignoring visibility) plus the top margin. Heads-up notifications and
     * fullscreen status-bar transitions never change it, so the pill stays put instead of bouncing
     * down and snapping back.
     */
    fun pinnedTop(statusBarInsetPx: Int, marginPx: Int): Int =
        statusBarInsetPx.coerceAtLeast(0) + marginPx.coerceAtLeast(0)

    /**
     * Base URL (`http://host:18480`) from the optional setting, else the auto-detected gateway.
     * A blank setting and no gateway means "nothing to poll" → null. A custom value may carry a
     * scheme, a path or its own `:port`; the default port is 18480.
     */
    fun resolveBaseUrl(setting: String, autoGateway: String?): String? {
        val raw = setting.trim().ifEmpty { autoGateway?.trim().orEmpty() }
        if (raw.isEmpty()) return null
        val withScheme = if (raw.startsWith(SCHEME_HTTP, true) || raw.startsWith(SCHEME_HTTPS, true)) raw else SCHEME_HTTP + raw
        val afterScheme = withScheme.substringAfter(SCHEME_SEPARATOR)
        val authority = afterScheme.substringBefore('/').trim()
        if (authority.isEmpty()) return null
        val scheme = withScheme.substringBefore(SCHEME_SEPARATOR).lowercase()
        val hostPort = when {
            hasPort(authority) -> authority
            authority.startsWith("[") -> authority + ":" + DEFAULT_PORT
            // A bare IPv6 literal (fe80::1, fe80::1%wlan0) needs brackets before a port can follow.
            authority.count { it == ':' } > 1 -> "[$authority]:" + DEFAULT_PORT
            else -> authority + ":" + DEFAULT_PORT
        }
        return scheme + SCHEME_SEPARATOR + hostPort
    }

    /** `http://host:port` + `/hud`. */
    fun hudUrl(baseUrl: String): String = baseUrl.trimEnd('/') + HUD_PATH

    /**
     * Pick the Wi-Fi default gateway (on the 공폰 hotspot that is the phone itself): an IPv4
     * default-route gateway first, then another usable default-route gateway, then the DHCP info's
     * gateway as the older fallback. Loopback, link-local (`169.254.x`, `fe80::`) and unspecified
     * addresses are never chosen.
     */
    fun pickGateway(candidates: List<GatewayCandidate>, dhcpGateway: String?): String? {
        val fromRoutes = candidates
            .asSequence()
            .filter { it.defaultRoute }
            .mapNotNull { c -> c.address?.trim()?.takeIf { isUsableGateway(it) } }
            .toList()
        fromRoutes.firstOrNull { isIpv4Literal(it) }?.let { return it }
        fromRoutes.firstOrNull()?.let { return it }
        val dhcp = dhcpGateway?.trim()?.takeIf { isUsableGateway(it) && isIpv4Literal(it) }
        return dhcp
    }

    private const val TURN_GAP = " "
    private const val SCHEME_HTTP = "http://"
    private const val SCHEME_HTTPS = "https://"
    private const val SCHEME_SEPARATOR = "://"

    private fun hasPort(authority: String): Boolean {
        if (authority.startsWith("[")) return authority.contains("]:")
        val colon = authority.lastIndexOf(':')
        return colon > 0 && authority.indexOf(':') == colon && authority.substring(colon + 1).toIntOrNull() != null
    }
    private fun isUsableGateway(address: String): Boolean {
        if (address.isEmpty()) return false
        val bare = address.substringBefore('%')
        if (bare == "0.0.0.0" || bare == "::" || bare == "::1" || bare == "127.0.0.1") return false
        if (bare.startsWith("169.254.")) return false
        if (bare.startsWith("fe80", ignoreCase = true)) return false
        if (bare.startsWith("127.")) return false
        return true
    }

    private fun isIpv4Literal(address: String): Boolean {
        val parts = address.split('.')
        if (parts.size != 4) return false
        return parts.all { p -> p.isNotEmpty() && p.length <= 3 && p.all { it.isDigit() } && (p.toIntOrNull() ?: -1) in 0..255 }
    }

    private fun stringValue(value: JsonValue?): String? = when (value) {
        is JsonValue.Str -> value.value.trim().takeIf { it.isNotEmpty() }
        is JsonValue.Num -> value.raw.takeIf { it.isNotEmpty() }
        else -> null
    }

    private fun distanceValue(value: JsonValue?): String? = when (value) {
        is JsonValue.Str -> value.value.trim().takeIf { it.isNotEmpty() }
        is JsonValue.Num -> value.raw.takeIf { it.isNotEmpty() }
        else -> null
    }

    private fun intValue(value: JsonValue?): Int? = when (value) {
        is JsonValue.Num -> value.raw.toDoubleOrNull()?.roundToInt()
        is JsonValue.Str -> value.value.trim().toDoubleOrNull()?.roundToInt()
        else -> null
    }

    private fun longValue(value: JsonValue?): Long? = when (value) {
        is JsonValue.Num -> value.raw.toLongOrNull() ?: value.raw.toDoubleOrNull()?.toLong()
        is JsonValue.Str -> value.value.trim().toLongOrNull()
        else -> null
    }

    // --- tiny flat-object JSON reader (no org.json: plain JVM unit tests can run it) ---------------

    private sealed interface JsonValue {
        data class Str(val value: String) : JsonValue
        data class Num(val raw: String) : JsonValue
        data class Bool(val value: Boolean) : JsonValue
        data object Null : JsonValue
    }

    private const val LIT_TRUE = "true"
    private const val LIT_FALSE = "false"
    private const val LIT_NULL = "null"

    private fun parseFlatObject(json: String): Map<String, JsonValue>? {
        val s = json.trim()
        if (s.length < 2 || s[0] != '{') return null
        var i = 1
        val out = HashMap<String, JsonValue>()

        fun skipWs() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        fun readString(): String? {
            skipWs()
            if (i >= s.length || s[i] != '"') return null
            i++
            val sb = StringBuilder()
            while (i < s.length) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) return null
                        when (val e = s[i++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) return null
                                val code = s.substring(i, i + 4).toIntOrNull(16) ?: return null
                                sb.append(code.toChar())
                                i += 4
                            }
                            else -> return null
                        }
                    }
                    else -> sb.append(c)
                }
            }
            return null
        }

        fun readLiteral(): String? {
            skipWs()
            val start = i
            while (i < s.length && s[i] != ',' && s[i] != '}' && !s[i].isWhitespace()) i++
            return if (i > start) s.substring(start, i) else null
        }

        skipWs()
        if (i < s.length && s[i] == '}') return emptyMap()
        while (true) {
            val key = readString() ?: return null
            skipWs()
            if (i >= s.length || s[i] != ':') return null
            i++
            skipWs()
            if (i >= s.length) return null
            val value: JsonValue = if (s[i] == '"') {
                JsonValue.Str(readString() ?: return null)
            } else if (s[i] == '{' || s[i] == '[') {
                // Nested objects/arrays are not part of the HUD contract.
                return null
            } else {
                val lit = readLiteral() ?: return null
                when {
                    lit == LIT_TRUE -> JsonValue.Bool(true)
                    lit == LIT_FALSE -> JsonValue.Bool(false)
                    lit == LIT_NULL -> JsonValue.Null
                    lit.toDoubleOrNull() != null -> JsonValue.Num(lit)
                    else -> return null
                }
            }
            out[key] = value
            skipWs()
            if (i >= s.length) return null
            when (s[i]) {
                ',' -> i++
                '}' -> return out
                else -> return null
            }
        }
    }
}
