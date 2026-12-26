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

    /**
     * Custom 버전28–29: `일정 시간 조작 없을 때 자동 AOD 전환` in minutes — one of
     * [MiniHudContract.AOD_AUTO_MINUTE_CHOICES] (`꺼짐 / 1분 / 2분 / 3분 / 5분`). A value already
     * saved (v28 stored it only when the user picked one, 꺼짐 included) is kept; with nothing saved
     * yet the default is 3분 ([MiniHudContract.AOD_AUTO_DEFAULT_MINUTES]).
     */
    private val _aodAutoMinutes = MutableStateFlow(sanitizeAodMinutes(prefs.getInt(KEY_AOD_AUTO_MINUTES, MiniHudContract.AOD_AUTO_DEFAULT_MINUTES)))
    val aodAutoMinutes: StateFlow<Int> = _aodAutoMinutes.asStateFlow()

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

    fun setAodAutoMinutes(minutes: Int) {
        val clean = sanitizeAodMinutes(minutes)
        if (_aodAutoMinutes.value == clean) return
        _aodAutoMinutes.value = clean
        prefs.edit().putInt(KEY_AOD_AUTO_MINUTES, clean).apply()
    }

    private fun sanitizeAodMinutes(value: Int): Int =
        if (value in MiniHudContract.AOD_AUTO_MINUTE_CHOICES) value else MiniHudContract.AOD_AUTO_DEFAULT_MINUTES

    companion object {
        private const val PREFS_NAME = "owntv_mini_hud"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_HIDE_IDLE_CLOCK = "hide_idle_clock"
        private const val KEY_SERVER_HOST = "server_host"
        private const val KEY_AOD_AUTO_MINUTES = "aod_auto_minutes"

        @Volatile
        private var instance: MiniHudStore? = null

        fun get(context: Context): MiniHudStore =
            instance ?: synchronized(this) {
                instance ?: MiniHudStore(context).also { instance = it }
            }
    }
}
