package tv.own.owntv.mobile.hud

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.mobile.MainActivity
import tv.own.owntv.mobile.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Custom 버전26: an always-on mini HUD in the top-right corner, floating over 피클티비, YouTube, the
 * home screen and every other app on the backseat taxi tablet.
 *
 * A minimal foreground service (quiet low-importance notification) owns one non-focusable,
 * non-touchable overlay pill, as high in the top-right corner as the system status icons allow.
 * Custom 버전26: the app's shortcut icons moved to the top-left (see MobileShell / StageChrome), so
 * the top-right corner is free for a pill about twice the size of 버전25 — 24 sp bold text, a dark
 * pill and a crisp rim.
 *
 * Every 1.5 s it polls DroidPod v8's `GET http://{host}:18480/hud`. With live navigation it draws
 * `↱ 43m | 12:48 도착 · 35분 남음 · 26km · 0km/h` (no leading clock; `도착` and the arrow are bright
 * green #4ADE80, everything else crisp white) — otherwise just the small clock `12:01` (or hidden
 * when `대기 중(내비 꺼짐)에는 시계 숨기기` is on). [MiniHudStabilizer] keeps the last active snapshot
 * through a missed poll (20 s) and needs two `active == false` answers in a row to go idle, so the
 * pill never flashes off and on. The TextView text is swapped in place: the window is added once.
 */
class MiniHudOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var store: MiniHudStore
    private lateinit var windowManager: WindowManager
    private var hudView: TextView? = null
    private var lastText: String = ""
    private var activeStyle: Boolean? = null
    private val clockFormat = SimpleDateFormat(CLOCK_PATTERN, Locale.getDefault())
    private val stabilizer = MiniHudStabilizer()

    @Volatile
    private var cachedGateway: String? = null

    override fun onCreate() {
        super.onCreate()
        store = MiniHudStore.get(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startForegroundCompat()
        if (!addOverlay()) {
            stopSelf()
            return
        }
        scope.launch {
            store.enabled.collect { enabled -> if (!enabled) stopSelf() }
        }
        scope.launch { pollLoop() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        // Re-checked on every start request: a revoked permission or a switched-off setting ends it.
        if (!store.enabled.value || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        hudView?.let { view -> runCatching { windowManager.removeView(view) } }
        hudView = null
        super.onDestroy()
    }

    // --- overlay ---------------------------------------------------------------------------------

    private fun addOverlay(): Boolean {
        if (!Settings.canDrawOverlays(this)) return false
        val density = resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density + 0.5f).toInt()

        val view = TextView(this).apply {
            setTextColor(TEXT_COLOR)
            textSize = IDLE_TEXT_SIZE_SP
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
            gravity = Gravity.CENTER
            maxLines = 1
            letterSpacing = LETTER_SPACING
            setShadowLayer(dp(1).toFloat(), 0f, dp(1).toFloat(), TEXT_SHADOW_COLOR)
            setPadding(dp(IDLE_PADDING_H_DP), dp(IDLE_PADDING_V_DP), dp(IDLE_PADDING_H_DP), dp(IDLE_PADDING_V_DP))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(CORNER_RADIUS_DP).toFloat()
                // Custom 버전26: a fully opaque dark fill in the drawable (the window's own alpha is
                // capped at 0.8 for touch pass-through, see MAX_PASS_THROUGH_ALPHA), so nothing bright
                // behind the pill — the poster, the player — bleeds through the text.
                setColor(PILL_COLOR)
                setStroke(dp(BORDER_DP), BORDER_COLOR)
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(MARGIN_RIGHT_DP)
            // Custom 버전26: as high as the system status icons allow — just 2 dp below the status
            // bar now that the top-right corner no longer carries any app icons.
            y = statusBarHeight() + dp(MARGIN_TOP_DP)
            // Android 12+ blocks touches passing through an untrusted overlay window whose opacity
            // is above 0.8 ("hidden by another app"). At 0.8 the passengers keep tapping straight
            // through the pill onto the player underneath; the pill itself is already opaque dark.
            alpha = MAX_PASS_THROUGH_ALPHA
        }
        return runCatching { windowManager.addView(view, params) }
            .onSuccess { hudView = view }
            .isSuccess
    }

    private fun statusBarHeight(): Int {
        val res = resources
        val id = res.getIdentifier(RES_STATUS_BAR_HEIGHT, RES_DIMEN, RES_ANDROID)
        return if (id > 0) res.getDimensionPixelSize(id) else 0
    }

    // --- polling & rendering -----------------------------------------------------------------------

    private suspend fun pollLoop() {
        while (scope.isActive) {
            val setting = store.serverHost.value.trim()
            val snapshot = withContext(Dispatchers.IO) {
                val auto = setting.isEmpty()
                if (auto && cachedGateway == null) {
                    cachedGateway = MiniHudNetwork.detectGateway(applicationContext)
                }
                val base = MiniHudContract.resolveBaseUrl(setting, if (auto) cachedGateway else null)
                val snap = base?.let { MiniHudNetwork.fetchSnapshot(MiniHudContract.hudUrl(it)) }
                // Re-read the gateway next tick after a failure (the hotspot may have come back with
                // another address), but keep it while requests succeed so we are not probing every tick.
                if (auto && snap == null) cachedGateway = null
                snap
            }
            render(snapshot)
            delay(MiniHudContract.POLL_INTERVAL_MS)
        }
    }

    /**
     * One poll result → the overlay. The stabilizer decides whether the last active route is held
     * (a missed poll or a first `active == false` never blanks the line); the TextView is updated
     * in place — never removed and re-added — so the window itself never flickers.
     */
    private fun render(snapshot: HudSnapshot?) {
        val view = hudView ?: return
        val now = System.currentTimeMillis()
        val shown = stabilizer.onPoll(snapshot, now)
        val active = shown?.active == true
        if (!active && store.hideIdleClock.value) {
            if (view.visibility != View.GONE) view.visibility = View.GONE
            return
        }
        val clock = clockFormat.format(Date(now))
        val line = MiniHudContract.formatLine(clock, shown, hudLabels())
        applyTextStyle(view, active)
        if (view.visibility != View.VISIBLE) view.visibility = View.VISIBLE
        if (line.text != lastText) {
            view.text = styledLine(line)
            lastText = line.text
        }
    }

    /** Active navigation: the 24 sp pill. Idle: the same pill shrunk to a small quiet clock. */
    private fun applyTextStyle(view: TextView, active: Boolean) {
        if (activeStyle == active) return
        activeStyle = active
        val density = resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density + 0.5f).toInt()
        view.textSize = if (active) TEXT_SIZE_SP else IDLE_TEXT_SIZE_SP
        val h = if (active) PADDING_H_DP else IDLE_PADDING_H_DP
        val v = if (active) PADDING_V_DP else IDLE_PADDING_V_DP
        view.setPadding(dp(h), dp(v), dp(h), dp(v))
    }

    /**
     * Custom 버전26: the arrow glyph and the `도착` word take the same bright legible green
     * (#4ADE80, the user: "도착글씨는 녹색으로" / "방향도 녹색으로"); the turn distance and every other
     * character stay crisp white.
     */
    private fun styledLine(line: HudLine): CharSequence {
        if (line.arrowEnd <= 0 && line.arrivalStart < 0) return line.text
        val sb = SpannableStringBuilder(line.text)
        if (line.arrowEnd > 0 && line.arrowEnd <= sb.length) {
            sb.setSpan(ForegroundColorSpan(ACCENT_GREEN), 0, line.arrowEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (line.arrivalStart >= 0 && line.arrivalEnd > line.arrivalStart && line.arrivalEnd <= sb.length) {
            sb.setSpan(ForegroundColorSpan(ACCENT_GREEN), line.arrivalStart, line.arrivalEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sb
    }

    private fun hudLabels(): HudLabels = HudLabels(
        arrivalSuffix = getString(R.string.settings_hud_eta_suffix),
        minutesSuffix = getString(R.string.settings_hud_min_suffix),
        speedSuffix = getString(R.string.settings_hud_kmh_suffix),
        detailSeparator = getString(R.string.settings_hud_detail_separator),
        clockSeparator = getString(R.string.settings_hud_clock_separator),
    )

    // --- foreground notification -------------------------------------------------------------------

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.settings_hud_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.settings_hud_notification_text)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun startForegroundCompat() {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_mini_hud)
            .setContentTitle(getString(R.string.settings_hud_notification_title))
            .setContentText(getString(R.string.settings_hud_notification_text))
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val CHANNEL_ID = "mini_hud_overlay"
        private const val NOTIFICATION_ID = 18480
        private const val ACTION_STOP = "tv.own.owntv.mobile.hud.ACTION_STOP"
        private const val CLOCK_PATTERN = "HH:mm"
        private const val RES_STATUS_BAR_HEIGHT = "status_bar_height"
        private const val RES_DIMEN = "dimen"
        private const val RES_ANDROID = "android"

        // Custom 버전26: ~2× the 버전25 pill (14 sp, 12/6 dp padding, 18 dp corner).
        private const val TEXT_SIZE_SP = 24f
        private const val IDLE_TEXT_SIZE_SP = 16f
        private const val LETTER_SPACING = 0.02f
        private const val PADDING_H_DP = 20
        private const val PADDING_V_DP = 10
        private const val IDLE_PADDING_H_DP = 14
        private const val IDLE_PADDING_V_DP = 6
        private const val CORNER_RADIUS_DP = 28
        private const val BORDER_DP = 1
        private const val MARGIN_RIGHT_DP = 8
        private const val MARGIN_TOP_DP = 2
        // Custom 버전26: opaque dark fill; the window alpha of 0.8 yields an ~80 % opaque pill
        // (v25's #C8121319 at 0.8 was only ~63 %).
        private const val PILL_COLOR = 0xFF0F1118.toInt()
        private const val MAX_PASS_THROUGH_ALPHA = 0.8f
        private const val BORDER_COLOR = 0x4DFFFFFF
        private const val TEXT_COLOR = Color.WHITE
        private const val TEXT_SHADOW_COLOR = 0x99000000.toInt()
        // Custom 버전26: `도착` and the turn arrow — bright legible green.
        private val ACCENT_GREEN = 0xFF4ADE80.toInt()

        /** Starts (or re-uses) the overlay service. Call from a foreground context only. */
        fun start(context: Context) {
            val app = context.applicationContext
            runCatching {
                ContextCompat.startForegroundService(app, Intent(app, MiniHudOverlayService::class.java))
            }
        }

        fun stop(context: Context) {
            val app = context.applicationContext
            runCatching { app.stopService(Intent(app, MiniHudOverlayService::class.java)) }
        }

        /** Makes the running state match the stored setting and the overlay permission. */
        fun sync(context: Context) {
            val store = MiniHudStore.get(context)
            if (store.enabled.value && Settings.canDrawOverlays(context)) start(context) else stop(context)
        }
    }
}
