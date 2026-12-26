package tv.own.owntv.mobile.hud

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Color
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
private val AodDimClock = Color(0xB3FFFFFF)
private val AodCornerClock = Color(0x59FFFFFF)

/** Custom 버전28: the subtle anti-burn-in drift — the route block steps ±8 dp once a minute. */
private const val AOD_DRIFT_DP = 8
private const val AOD_DRIFT_INTERVAL_MS = 60_000L

/** Custom 버전28: `HH:mm`, the same clock the 미니 HUD pill uses. */
private const val AOD_CLOCK_PATTERN = "HH:mm"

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
        val widthDp = maxWidth.value
        val titleSize = (widthDp * 0.105f).coerceIn(44f, 132f)
        val detailSize = (widthDp * 0.058f).coerceIn(26f, 72f)
        val arrowSize = (widthDp * 0.20f).coerceIn(64f, 230f)
        val turnDistanceSize = (widthDp * 0.10f).coerceIn(36f, 120f)
        val idleClockSize = (widthDp * 0.20f).coerceIn(64f, 240f)
        val rowGap = (widthDp * 0.025f).coerceIn(12f, 32f)

        Box(
            Modifier
                .fillMaxSize()
                .offset(y = (if (driftSign > 0f) AOD_DRIFT_DP else -AOD_DRIFT_DP).dp),
            contentAlignment = Alignment.Center,
        ) {
            if (display.active) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(rowGap.dp),
                ) {
                    display.rows.getOrNull(0)?.let { row -> AodTextRow(row, titleSize.sp) }
                    display.rows.getOrNull(1)?.let { row -> AodTextRow(row, detailSize.sp) }
                    display.rows.getOrNull(2)?.let { row -> AodTurnRow(row, arrowSize.sp, turnDistanceSize.sp) }
                }
            } else {
                Text(
                    clock,
                    color = AodDimClock,
                    fontSize = idleClockSize.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                )
            }
        }

        if (display.active) {
            Text(
                clock,
                color = AodCornerClock,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            )
        }
    }
}

/** One centred row: white text with the contract's green range (#4ADE80) painted over it. */
@Composable
private fun AodTextRow(row: AodRow, fontSize: TextUnit) {
    Text(
        text = aodAnnotated(row),
        color = AodWhite,
        fontSize = fontSize,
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
        AodTextRow(row, distanceSize)
        return
    }
    val arrow = row.text.substring(row.greenStart, row.greenEnd)
    val rest = row.text.substring(row.greenEnd).trim()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            arrow,
            color = AodGreen,
            fontSize = arrowSize,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
        )
        if (rest.isNotEmpty()) {
            Text(
                rest,
                color = AodWhite,
                fontSize = distanceSize,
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
