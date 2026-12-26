package tv.own.owntv.mobile.hud

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Custom 버전26: the always-on mini HUD overlay's shared contract with DroidPod v8.
 *
 * DroidPod (공폰) serves one small JSON document at `GET http://{host}:18480/hud` while navigation
 * runs; the tablet's HUD polls it every 1.5 s and shows a single line in the top-right corner.
 *
 * While navigating (`active == true`) the line has NO leading clock anymore — the arrival time
 * carries it:
 * `↱ 43m | 12:48 도착 · 35분 남음 · 26km · 0km/h` (the `↱ 43m | ` turn segment is omitted when
 * DroidPod sends no `turn_dir` / `turn_distance`, e.g. the v7 payload). When idle the line falls
 * back to the quiet clock alone (`12:01`) — or disappears when the user chose
 * `대기 중(내비 꺼짐)에는 시계 숨기기`.
 *
 * Everything here is plain Kotlin with no Android imports so it can be unit tested on the JVM:
 * the parser, the formatting rules (and where the overlay colours `도착` and the arrow) and the
 * gateway/address selection. The flicker guard lives in [MiniHudStabilizer].
 */
data class HudSnapshot(
    val active: Boolean,
    val eta: String?,
    val remainingMin: Int?,
    val remainingDistance: String?,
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
    /** Custom 버전26: `분 남음` (was `분`). */
    val minutesSuffix: String,
    val speedSuffix: String,
    val detailSeparator: String,
    val clockSeparator: String,
)

/**
 * One formatted HUD line plus the character ranges the overlay paints: the leading turn arrow and
 * the `도착` word. [arrowEnd] is 0 when the line has no arrow; [arrivalStart]/[arrivalEnd] are -1
 * when the line has no arrival time.
 */
data class HudLine(
    val text: String,
    val arrowEnd: Int = 0,
    val arrivalStart: Int = -1,
    val arrivalEnd: Int = -1,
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
     * The v26 body: `12:48 도착 · 35분 남음 · 26km · 0km/h`, or null when the snapshot is not an
     * active navigation or carries no field to show. The caller has already decided (through
     * [MiniHudStabilizer]) that this snapshot is the one to display, so the timestamp is not
     * re-checked here.
     */
    fun formatDetails(snapshot: HudSnapshot?, labels: HudLabels): String? {
        if (snapshot == null || !snapshot.active) return null
        val parts = ArrayList<String>(4)
        snapshot.eta?.let { parts.add(it + labels.arrivalSuffix) }
        snapshot.remainingMin?.let { parts.add(it.toString() + labels.minutesSuffix) }
        snapshot.remainingDistance?.let { parts.add(it) }
        snapshot.speedKmh?.let { parts.add(it.toString() + labels.speedSuffix) }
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
     * The whole HUD line. Active navigation: `↱ 43m | 12:48 도착 · 35분 남음 · 26km · 0km/h` (no
     * leading clock; the turn segment drops out cleanly when there is no turn info). Idle: the
     * clock alone (`12:01`). The returned [HudLine] also carries the ranges to colour: the arrow
     * (0 until [HudLine.arrowEnd]) and the `도착` word ([HudLine.arrivalStart] until [HudLine.arrivalEnd]).
     * Both take the same bright green in the overlay (Custom 버전26: "방향도 녹색으로").
     */
    fun formatLine(clock: String, snapshot: HudSnapshot?, labels: HudLabels): HudLine {
        val details = formatDetails(snapshot, labels) ?: return HudLine(clock)
        val turn = formatTurn(snapshot)
        val prefix = if (turn == null) "" else turn + labels.clockSeparator
        val text = prefix + details

        var arrowEnd = 0
        val arrow = turnArrow(snapshot?.turnDir)
        if (prefix.isNotEmpty() && arrow != null) arrowEnd = arrow.length

        var arrivalStart = -1
        var arrivalEnd = -1
        val arrivalWord = labels.arrivalSuffix.trim()
        if (snapshot != null && snapshot.eta != null && arrivalWord.isNotEmpty()) {
            val at = text.indexOf(arrivalWord, startIndex = prefix.length)
            if (at >= 0) {
                arrivalStart = at
                arrivalEnd = at + arrivalWord.length
            }
        }
        return HudLine(text, arrowEnd, arrivalStart, arrivalEnd)
    }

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
