package tv.own.owntv.mobile.hud

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileIcons
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Custom 버전28: the fullscreen AOD (always-on display style) navi screen the owner asked for —
 * "올웨이즈 디스플레이처럼 네비만 크게".
 *
 * A pure-black (`#000000`) screen that stays on (`FLAG_KEEP_SCREEN_ON`) while dimming the window
 * to [MiniHudContract.AOD_WINDOW_BRIGHTNESS] (8 %), with the system bars hidden. It polls the same
 * 공폰 DroidPod `/hud` endpoint as the 미니 HUD pill (1.5 s, same 20 s grace / 2-inactive flicker
 * guard) and draws only the big route facts, centred:
 *   - `14:14 도착`  — huge white time, bright green `도착`
 *   - `23분 남음 · 10km` — `남음` green
 *   - `↱ 43m` — a huge green turn arrow with the distance in large white
 * When no navigation is running it shows one large, gently dimmed clock. A single tap anywhere
 * (or Back) leaves the screen and restores the normal brightness — the brightness override is
 * per-window, so finishing the activity puts the backlight back at once. While it is in front the
 * small top-right 미니 HUD pill hides itself ([MiniHudAodState]).
 *
 * Custom 버전30 (owner-approved sample `work/aod_v30_sample_v2.png`, 2000×1200): the screen now also
 * carries the passenger guide. Every size and position below is a fraction of the sampled
 * 2000×1200 canvas — expressed against [BoxWithConstraints]' maxWidth for sizes/horizontal edges
 * and maxHeight for vertical edges — so the screen maps onto the sample at any display density:
 *   - top centre: `안전운전 하겠습니다.` (`#F2F2F2`, no "태블릿 사용법")
 *   - centre: the huge navigation rows (unchanged colours) or the idle clock
 *   - a thin `#262626` divider above the bottom guide zone (at 70 % of the height)
 *   - bottom-left: the three numbered guide lines (`#C8C8C8`, every parenthetical `#FACC15`);
 *     line 3 reads `3. 영상 시청 중 원치 않으시면 홈 [icon] 아이콘을 누르세요` with the bottom bar's
 *     own home glyph between `홈` and `아이콘을 누르세요` — a real vector `Icon` inside a `Row`
 *     with the text split around it (Custom 버전31)
 *   - bottom-right: `우측 측면 버튼 (전원) →` and, stacked under it, the label `우측 아래 버튼 2개`
 *     above the all-yellow `(볼륨 업·다운)` with a painted yellow `→` at the right edge and `↓`
 *     under it, pointing at the physical buttons
 *   - bottom-centre: `카메라는 스티커로 가렸습니다.` all `#FACC15`
 * The anti-burn-in drift moves only the centre navigation block, so the bottom arrows keep
 * pointing at the tablet's real buttons.
 *
 * Custom 버전31 (owner's real-tablet photo `camera-a3069bb6…`): four tiny surgical polishes on the
 * v30 screen — ① the volume hint's `(볼륨 업·다운)` wrapped onto its own right-aligned yellow line
 * right under `우측 아래 버튼 2개` and right above the ↓ arrow; ② guide line 3's home icon is now
 * a plain Compose `Row` + `Icon(MobileIcons.Home)` instead of the v30 inline placeholder
 * (`InlineTextContent` / U+FFFC), which rendered as a literal `[OBJ]` box on the owner's Android 13
 * tablet; ③ the faint bottom-left corner clock is gone; ④ `(N분 후 내비 화면으로 돌아갑니다)` is
 * gone from line 3. The hint rows run a little tighter ([AOD_HINT_LINE_HEIGHT], [AOD_HINT_BOTTOM])
 * so the now three-line hint stack still starts below the divider.
 */
class MiniHudAodActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyDimBrightness()
        hideSystemBars()
        MiniHudAodState.setShowing(true)
        setContent {
            BackHandler { finish() }
            AodScreen(onExit = { finish() })
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onDestroy() {
        MiniHudAodState.setShowing(false)
        restoreBrightness()
        super.onDestroy()
    }

    private fun applyDimBrightness() {
        runCatching {
            val lp = window.attributes
            lp.screenBrightness = MiniHudContract.AOD_WINDOW_BRIGHTNESS
            window.attributes = lp
        }
    }

    private fun restoreBrightness() {
        runCatching {
            val lp = window.attributes
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = lp
        }
    }

    private fun hideSystemBars() {
        runCatching {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}

private val AodGreen = Color(0xFF4ADE80)
private val AodWhite = Color(0xFFFFFFFF)
private val AodHeaderWhite = Color(0xFFF2F2F2)
private val AodGuideGrey = Color(0xFFC8C8C8)
private val AodYellow = Color(0xFFFACC15)
private val AodDivider = Color(0xFF262626)
private val AodDimClock = Color(0xB3FFFFFF)

/** Custom 버전28: the subtle anti-burn-in drift — the route block steps ±8 dp once a minute. */
private const val AOD_DRIFT_DP = 8
private const val AOD_DRIFT_INTERVAL_MS = 60_000L

/** Custom 버전28: `HH:mm`, the same clock the 미니 HUD pill uses. */
private const val AOD_CLOCK_PATTERN = "HH:mm"

/**
 * Custom 버전30: the centre navigation rows — title, detail, turn — as a fraction of the screen
 * width, matching the owner-approved 2000×1200 sample (180 / 90 / 210 / 138 px).
 */
private const val AOD_TITLE_FRACTION = 0.090f
private const val AOD_DETAIL_FRACTION = 0.045f
private const val AOD_ARROW_FRACTION = 0.110f
private const val AOD_TURN_DISTANCE_FRACTION = 0.069f
private const val AOD_IDLE_CLOCK_FRACTION = 0.160f
private const val AOD_ROW_GAP_FRACTION = 0.012f

/** Custom 버전30: the passenger guide geometry, measured from the same 2000×1200 sample. */
private const val AOD_ROW_LINE_HEIGHT = 1.15f
private const val AOD_HEADER_TOP = 0.049f          // 60 / 1200
private const val AOD_HEADER_FRACTION = 0.022f     // 44 / 2000
private const val AOD_CENTER_TOP = 0.094f         // 113 / 1200 — just below the header
private const val AOD_DIVIDER_Y = 0.70167f         // 842 / 1200
private const val AOD_DIVIDER_MARGIN = 0.045f      // 90 / 2000
private const val AOD_GUIDE_START = 0.042f         // 84 / 2000
private const val AOD_GUIDE_BOTTOM = 0.1283f       // 154 / 1200
private const val AOD_GUIDE_FRACTION = 0.017f      // 34 / 2000
private const val AOD_GUIDE_LINE_HEIGHT = 0.029f   // 58 / 2000
private const val AOD_HINT_FRACTION = 0.016f       // 32 / 2000
// Custom 버전31: the hint block is now three rows (power, volume label, volume parenthetical) plus
// the ↓ arrow, so its rows sit a little tighter and the block starts just below the divider.
private const val AOD_HINT_LINE_HEIGHT = 0.030f    // 60 / 2000 (was 70 in v30)
private const val AOD_HINT_RIGHT = 0.009f          // 18 / 2000
private const val AOD_HINT_BOTTOM = 0.070f         // 84 / 1200 (was 98 in v30)
private const val AOD_HINT_ARROW_GAP = 0.0115f     // 23 / 2000
private const val AOD_HINT_ROW2_END = 0.0485f      // 97 / 2000
private const val AOD_HINT_DOWN_END = 0.016f       // 32 / 2000
private const val AOD_ARROW_RIGHT_W = 0.039f       // 78 / 2000
private const val AOD_ARROW_RIGHT_H = 0.014f       // 28 / 2000
private const val AOD_ARROW_DOWN_W = 0.014f        // 28 / 2000
private const val AOD_ARROW_DOWN_H = 0.041f        // 82 / 2000
private const val AOD_CAMERA_BOTTOM = 0.043f       // 51 / 1200
private const val AOD_CAMERA_FRACTION = 0.016f     // 32 / 2000

/** Custom 버전31: the inline home icon on guide line 3 — a real vector Icon inside a Row. */
private const val AOD_GUIDE_ICON_WIDTH = 1.05f     // icon width in font-size units (v30 placeholder)
private const val AOD_GUIDE_ICON_GAP = 0.24f       // air either side of the icon, in font-size units

@Composable
private fun AodScreen(onExit: () -> Unit) {
    val context = LocalContext.current
    val store = remember { MiniHudStore.get(context) }
    val labels = HudLabels(
        arrivalSuffix = stringResource(R.string.settings_hud_eta_suffix),
        minutesSuffix = stringResource(R.string.settings_hud_min_suffix),
        detailSeparator = stringResource(R.string.settings_hud_detail_separator),
        clockSeparator = stringResource(R.string.settings_hud_clock_separator),
    )
    val guide = MiniHudContract.formatAodGuide(
        header = stringResource(R.string.settings_hud_aod_safe_drive),
        line1 = stringResource(R.string.settings_hud_aod_guide_1),
        line2 = stringResource(R.string.settings_hud_aod_guide_2),
        line3 = stringResource(R.string.settings_hud_aod_guide_3),
        powerHint = stringResource(R.string.settings_hud_aod_button_power),
        volumeHint = stringResource(R.string.settings_hud_aod_button_volume),
        cameraNotice = stringResource(R.string.settings_hud_aod_camera_notice),
        homeWord = stringResource(R.string.settings_hud_aod_guide_home_word),
    )
    var shown by remember { mutableStateOf<HudSnapshot?>(null) }
    var clock by remember { mutableStateOf(formatAodClock(System.currentTimeMillis())) }
    var driftSign by remember { mutableFloatStateOf(1f) }

    // The same 1.5 s poll + stabilizer as the 미니 HUD overlay service.
    LaunchedEffect(Unit) {
        val stabilizer = MiniHudStabilizer()
        var gateway: String? = null
        while (isActive) {
            val setting = store.serverHost.value.trim()
            val snap = withContext(Dispatchers.IO) {
                val auto = setting.isEmpty()
                if (auto && gateway == null) gateway = MiniHudNetwork.detectGateway(context.applicationContext)
                val base = MiniHudContract.resolveBaseUrl(setting, if (auto) gateway else null)
                val fetched = base?.let { MiniHudNetwork.fetchSnapshot(MiniHudContract.hudUrl(it)) }
                if (auto && fetched == null) gateway = null
                fetched
            }
            val now = System.currentTimeMillis()
            shown = stabilizer.onPoll(snap, now)
            clock = formatAodClock(now)
            delay(MiniHudContract.POLL_INTERVAL_MS)
        }
    }

    // Ultra-subtle burn-in drift: one small step every minute, not a continuous animation.
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(AOD_DRIFT_INTERVAL_MS)
            driftSign = -driftSign
        }
    }

    val display = MiniHudContract.formatAod(shown, labels)

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { onExit() } },
    ) {
        val widthDp = maxWidth
        val heightDp = maxHeight
        val titleSize = widthDp.value * AOD_TITLE_FRACTION
        val detailSize = widthDp.value * AOD_DETAIL_FRACTION
        val arrowSize = widthDp.value * AOD_ARROW_FRACTION
        val turnDistanceSize = widthDp.value * AOD_TURN_DISTANCE_FRACTION
        val idleClockSize = widthDp.value * AOD_IDLE_CLOCK_FRACTION
        val rowGap = widthDp.value * AOD_ROW_GAP_FRACTION

        // 1. Top centre: the safe-driving header only (the owner removed "태블릿 사용법").
        AodHeader(
            text = guide.header,
            fontSize = widthDp.value * AOD_HEADER_FRACTION,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = heightDp * AOD_HEADER_TOP),
        )

        // 2. Centre: the huge navigation rows (or the dimmed idle clock), inside the zone above
        //    the divider. Only this block drifts, so the bottom arrows stay on the real buttons.
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = heightDp * AOD_CENTER_TOP, bottom = heightDp * (1f - AOD_DIVIDER_Y))
                .offset(y = (if (driftSign > 0f) AOD_DRIFT_DP else -AOD_DRIFT_DP).dp),
            contentAlignment = Alignment.Center,
        ) {
            if (display.active) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(rowGap.dp),
                ) {
                    display.rows.getOrNull(0)?.let { row ->
                        AodTextRow(row, titleSize.sp, titleSize * AOD_ROW_LINE_HEIGHT)
                    }
                    display.rows.getOrNull(1)?.let { row ->
                        AodTextRow(row, detailSize.sp, detailSize * AOD_ROW_LINE_HEIGHT)
                    }
                    display.rows.getOrNull(2)?.let { row ->
                        AodTurnRow(row, arrowSize.sp, turnDistanceSize.sp)
                    }
                }
            } else {
                Text(
                    clock,
                    color = AodDimClock,
                    fontSize = idleClockSize.sp,
                    lineHeight = (idleClockSize * AOD_ROW_LINE_HEIGHT).sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                )
            }
        }

        // 3. Subtle thin divider above the bottom guide zone.
        Box(
            Modifier
                .align(Alignment.TopStart)
                .offset(y = heightDp * AOD_DIVIDER_Y)
                .padding(start = widthDp * AOD_DIVIDER_MARGIN, end = widthDp * AOD_DIVIDER_MARGIN)
                .fillMaxWidth()
                .height(1.dp)
                .background(AodDivider),
        )

        // 4. Bottom-left: the three passenger guide lines. Line 3 has the home icon as a real
        //    vector Icon inside a Row (Custom 버전31 — no inline placeholder character).
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = widthDp * AOD_GUIDE_START, bottom = heightDp * AOD_GUIDE_BOTTOM),
        ) {
            guide.lines.forEach { line ->
                if (line.iconAfter in 1 until line.text.length) {
                    AodGuideIconRow(
                        line = line,
                        fontSize = widthDp.value * AOD_GUIDE_FRACTION,
                        lineHeight = widthDp.value * AOD_GUIDE_LINE_HEIGHT,
                    )
                } else {
                    AodGuideText(
                        line = line,
                        fontSize = widthDp.value * AOD_GUIDE_FRACTION,
                        lineHeight = widthDp.value * AOD_GUIDE_LINE_HEIGHT,
                    )
                }
            }
        }

        // 5. Bottom-right: the physical button hints with yellow arrows at the tablet's edge.
        //    Custom 버전31: the volume hint is two stacked right-aligned lines — `우측 아래 버튼 2개`
        //    above the all-yellow `(볼륨 업·다운)`, right above the ↓ arrow.
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = widthDp * AOD_HINT_RIGHT, bottom = heightDp * AOD_HINT_BOTTOM),
            horizontalAlignment = Alignment.End,
        ) {
            val hintSize = widthDp.value * AOD_HINT_FRACTION
            val hintLineHeight = widthDp.value * AOD_HINT_LINE_HEIGHT
            Row(verticalAlignment = Alignment.CenterVertically) {
                AodGuideText(guide.powerHint, hintSize, hintLineHeight)
                Spacer(Modifier.width(widthDp * AOD_HINT_ARROW_GAP))
                AodArrowRight(Modifier.size(widthDp * AOD_ARROW_RIGHT_W, widthDp * AOD_ARROW_RIGHT_H))
            }
            AodGuideText(
                line = guide.volumeHint,
                fontSize = hintSize,
                lineHeight = hintLineHeight,
                modifier = Modifier.padding(end = widthDp * AOD_HINT_ROW2_END),
            )
            guide.volumeHintParen?.let { paren ->
                AodGuideText(
                    line = paren,
                    fontSize = hintSize,
                    lineHeight = hintLineHeight,
                    modifier = Modifier.padding(end = widthDp * AOD_HINT_ROW2_END),
                )
            }
            AodArrowDown(
                Modifier
                    .padding(end = widthDp * AOD_HINT_DOWN_END)
                    .size(widthDp * AOD_ARROW_DOWN_W, widthDp * AOD_ARROW_DOWN_H),
            )
        }

        // 6. Bottom-centre: the camera sticker notice, the whole line in yellow.
        Text(
            text = guide.cameraNotice,
            color = AodYellow,
            fontSize = (widthDp.value * AOD_CAMERA_FRACTION).sp,
            lineHeight = (widthDp.value * AOD_CAMERA_FRACTION * AOD_ROW_LINE_HEIGHT).sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = heightDp * AOD_CAMERA_BOTTOM),
        )
    }
}

/** Custom 버전30: `안전운전 하겠습니다.` — crisp white, subtle, centred at the top. */
@Composable
private fun AodHeader(text: String, fontSize: Float, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = AodHeaderWhite,
        fontSize = fontSize.sp,
        lineHeight = (fontSize * AOD_ROW_LINE_HEIGHT).sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        softWrap = false,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

/**
 * Custom 버전31: guide line 3 with the home icon in the middle — a plain Compose [Row] holding
 * `3. 영상 시청 중 원치 않으시면 홈`, the crisp [MobileIcons.Home] vector and
 * `아이콘을 누르세요`. The v30 inline placeholder (`InlineTextContent` / U+FFFC) rendered as a
 * literal `[OBJ]` box on the owner's Android 13 tablet, so the line is split at
 * [AodGuideLine.iconAfter] instead and no slot character exists anywhere.
 */
@Composable
private fun AodGuideIconRow(line: AodGuideLine, fontSize: Float, lineHeight: Float) {
    val at = line.iconAfter
    if (at !in 1 until line.text.length) {
        AodGuideText(line = line, fontSize = fontSize, lineHeight = lineHeight)
        return
    }
    val rawBefore = line.text.substring(0, at)
    val rawAfter = line.text.substring(at)
    val before = rawBefore.trimEnd()
    val after = rawAfter.trimStart()
    val afterFrom = at + (rawAfter.length - after.length)
    val iconGap = (fontSize * AOD_GUIDE_ICON_GAP).dp
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (before.isNotEmpty()) {
            AodGuideText(aodGuideSlice(line, 0, before.length), fontSize, lineHeight)
        }
        Spacer(Modifier.width(iconGap))
        Icon(
            imageVector = MobileIcons.Home,
            contentDescription = null,
            tint = AodGuideGrey,
            modifier = Modifier.size(
                width = (fontSize * AOD_GUIDE_ICON_WIDTH).dp,
                height = fontSize.dp,
            ),
        )
        Spacer(Modifier.width(iconGap))
        if (after.isNotEmpty()) {
            AodGuideText(aodGuideSlice(line, afterFrom, line.text.length), fontSize, lineHeight)
        }
    }
}

/** Custom 버전31: the `from`..`to` part of a guide line, its yellow range shifted to match (if any). */
private fun aodGuideSlice(line: AodGuideLine, from: Int, to: Int): AodGuideLine {
    val text = line.text.substring(from, to)
    if (line.yellowStart < 0) return AodGuideLine(text)
    val start = (line.yellowStart - from).coerceIn(0, text.length)
    val end = (line.yellowEnd - from).coerceIn(0, text.length)
    return if (end > start) AodGuideLine(text, start, end) else AodGuideLine(text)
}

/** Custom 버전30: one guide line — soft white with the parenthetical range painted yellow. */
@Composable
private fun AodGuideText(line: AodGuideLine, fontSize: Float, lineHeight: Float, modifier: Modifier = Modifier) {
    Text(
        text = aodGuideAnnotated(line),
        color = AodGuideGrey,
        fontSize = fontSize.sp,
        lineHeight = lineHeight.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        softWrap = false,
        modifier = modifier,
    )
}

private fun aodGuideAnnotated(line: AodGuideLine): AnnotatedString = buildAnnotatedString {
    append(line.text)
    if (line.yellowStart >= 0 && line.yellowEnd > line.yellowStart && line.yellowEnd <= line.text.length) {
        addStyle(SpanStyle(color = AodYellow), line.yellowStart, line.yellowEnd)
    }
}

/** Custom 버전30: the crisp yellow `→` pointing at the tablet's right-side power button. */
@Composable
private fun AodArrowRight(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawLine(AodYellow, Offset(0f, h / 2f), Offset(w * 0.80f, h / 2f), strokeWidth = h * (5f / 28f))
        drawPath(
            Path().apply {
                moveTo(w * 0.74f, 0f)
                lineTo(w, h / 2f)
                lineTo(w * 0.74f, h)
                close()
            },
            AodYellow,
        )
    }
}

/** Custom 버전30: the crisp yellow `↓` under the volume hint, pointing at the two volume buttons. */
@Composable
private fun AodArrowDown(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawLine(AodYellow, Offset(w / 2f, 0f), Offset(w / 2f, h * 0.79f), strokeWidth = w * (5f / 28f))
        drawPath(
            Path().apply {
                moveTo(0f, h * 0.63f)
                lineTo(w / 2f, h)
                lineTo(w, h * 0.63f)
                close()
            },
            AodYellow,
        )
    }
}

/** One centred row: white text with the contract's green range (#4ADE80) painted over it. */
@Composable
private fun AodTextRow(row: AodRow, fontSize: TextUnit, lineHeight: Float) {
    Text(
        text = aodAnnotated(row),
        color = AodWhite,
        fontSize = fontSize,
        lineHeight = lineHeight.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        softWrap = false,
        textAlign = TextAlign.Center,
    )
}

/** The turn row: the arrow glyph huge and green, the distance large and white beside it. */
@Composable
private fun AodTurnRow(row: AodRow, arrowSize: TextUnit, distanceSize: TextUnit) {
    val hasArrow = row.greenStart == 0 && row.greenEnd > 0 && row.greenEnd <= row.text.length
    if (!hasArrow) {
        AodTextRow(row, distanceSize, distanceSize.value * AOD_ROW_LINE_HEIGHT)
        return
    }
    val arrow = row.text.substring(row.greenStart, row.greenEnd)
    val rest = row.text.substring(row.greenEnd).trim()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            arrow,
            color = AodGreen,
            fontSize = arrowSize,
            lineHeight = (arrowSize.value * AOD_ROW_LINE_HEIGHT).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
        )
        if (rest.isNotEmpty()) {
            Text(
                rest,
                color = AodWhite,
                fontSize = distanceSize,
                lineHeight = (distanceSize.value * AOD_ROW_LINE_HEIGHT).sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(start = (arrowSize.value * 0.06f).coerceIn(8f, 20f).dp),
            )
        }
    }
}

private fun aodAnnotated(row: AodRow): AnnotatedString = buildAnnotatedString {
    append(row.text)
    if (row.greenStart >= 0 && row.greenEnd > row.greenStart && row.greenEnd <= row.text.length) {
        addStyle(SpanStyle(color = AodGreen), row.greenStart, row.greenEnd)
    }
}

private fun formatAodClock(nowMs: Long): String =
    SimpleDateFormat(AOD_CLOCK_PATTERN, Locale.getDefault()).format(Date(nowMs))
