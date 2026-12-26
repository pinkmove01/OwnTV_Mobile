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
 * Custom 버전25: an always-on mini HUD in the top-right corner, floating over 피클티비, YouTube, the
 * home screen and every other app on the backseat taxi tablet.
 *
 * A minimal foreground service (quiet low-importance notification) owns one small, non-focusable,
 * non-touchable overlay pill. Every 1.5 s it polls DroidPod v7's `GET http://{host}:18480/hud` with
 * short timeouts; with fresh active navigation it draws
 * `10:25 | 10:32 도착 · 7분 · 2.4km · 48km/h`, otherwise just `10:25` (or hides itself when
 * `대기 중(내비 꺼짐)에는 시계 숨기기` is on). With no server address typed in, the 공폰 hotspot's
 * gateway is detected from the Wi-Fi default route.
 */
class MiniHudOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var store: MiniHudStore
    private lateinit var windowManager: WindowManager
    private var hudView: TextView? = null
    private var lastText: String = ""
    private val clockFormat = SimpleDateFormat(CLOCK_PATTERN, Locale.getDefault())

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
            textSize = TEXT_SIZE_SP
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
            gravity = Gravity.CENTER
            maxLines = 1
            letterSpacing = LETTER_SPACING
            setShadowLayer(dp(1).toFloat(), 0f, dp(1).toFloat(), TEXT_SHADOW_COLOR)
            setPadding(dp(PADDING_H_DP), dp(PADDING_V_DP), dp(PADDING_H_DP), dp(PADDING_V_DP))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(CORNER_RADIUS_DP).toFloat()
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
            // Below the system status bar so its icons stay visible; the pill keeps a tidy margin.
            y = statusBarHeight() + dp(MARGIN_TOP_DP)
            // Android 12+ blocks touches passing through an untrusted overlay window whose opacity
            // is above 0.8 ("hidden by another app"). At 0.8 the passengers keep tapping straight
            // through the pill onto the player underneath.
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

    private fun render(snapshot: HudSnapshot?) {
        val view = hudView ?: return
        val now = System.currentTimeMillis()
        val details = MiniHudContract.formatDetails(snapshot, now, hudLabels())
        if (details == null && store.hideIdleClock.value) {
            if (view.visibility != View.GONE) view.visibility = View.GONE
            return
        }
        val clock = clockFormat.format(Date(now))
        val text = MiniHudContract.formatLine(clock, snapshot, now, hudLabels())
        if (view.visibility != View.VISIBLE) view.visibility = View.VISIBLE
        if (text != lastText) {
            view.text = text
            lastText = text
        }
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

        private const val TEXT_SIZE_SP = 14f
        private const val LETTER_SPACING = 0.02f
        private const val PADDING_H_DP = 12
        private const val PADDING_V_DP = 6
        private const val CORNER_RADIUS_DP = 18
        private const val BORDER_DP = 1
        private const val MARGIN_RIGHT_DP = 12
        private const val MARGIN_TOP_DP = 6
        private const val PILL_COLOR = 0xC8121319.toInt()
        private const val MAX_PASS_THROUGH_ALPHA = 0.8f
        private const val BORDER_COLOR = 0x40FFFFFF
        private const val TEXT_COLOR = Color.WHITE
        private const val TEXT_SHADOW_COLOR = 0x99000000.toInt()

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
