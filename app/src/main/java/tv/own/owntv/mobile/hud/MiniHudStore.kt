package tv.own.owntv.mobile.hud

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Custom 버전25: the three 미니 HUD settings — always show the overlay, hide it while idle (no
 * navigation), and the optional HUD server address. One process-wide store backed by
 * SharedPreferences, so the settings page and the overlay service always read the same values.
 */
class MiniHudStore private constructor(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, false))

    /** `미니 HUD 항상 표시` — the user's intent to keep the overlay on (permission checked separately). */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _hideIdleClock = MutableStateFlow(prefs.getBoolean(KEY_HIDE_IDLE_CLOCK, false))

    /** `대기 중(내비 꺼짐)에는 시계 숨기기` — default off, so a small clock stays visible. */
    val hideIdleClock: StateFlow<Boolean> = _hideIdleClock.asStateFlow()

    private val _serverHost = MutableStateFlow(prefs.getString(KEY_SERVER_HOST, "").orEmpty())

    /** `HUD 서버 주소 (선택)` — blank means auto-detect the Wi-Fi gateway (공폰 핫스팟). */
    val serverHost: StateFlow<String> = _serverHost.asStateFlow()

    fun setEnabled(value: Boolean) {
        if (_enabled.value == value) return
        _enabled.value = value
        prefs.edit().putBoolean(KEY_ENABLED, value).apply()
    }

    fun setHideIdleClock(value: Boolean) {
        if (_hideIdleClock.value == value) return
        _hideIdleClock.value = value
        prefs.edit().putBoolean(KEY_HIDE_IDLE_CLOCK, value).apply()
    }

    fun setServerHost(value: String) {
        val trimmed = value.trim()
        if (_serverHost.value == trimmed) return
        _serverHost.value = trimmed
        prefs.edit().putString(KEY_SERVER_HOST, trimmed).apply()
    }

    companion object {
        private const val PREFS_NAME = "owntv_mini_hud"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_HIDE_IDLE_CLOCK = "hide_idle_clock"
        private const val KEY_SERVER_HOST = "server_host"

        @Volatile
        private var instance: MiniHudStore? = null

        fun get(context: Context): MiniHudStore =
            instance ?: synchronized(this) {
                instance ?: MiniHudStore(context).also { instance = it }
            }
    }
}
