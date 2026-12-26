package tv.own.owntv.mobile.hud

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Custom 버전28: whether the fullscreen AOD (always-on display) navi screen is in front. While it
 * is, the small top-right 미니 HUD pill hides itself so the same route is never drawn twice.
 */
object MiniHudAodState {
    private val _showing = MutableStateFlow(false)
    val showing: StateFlow<Boolean> = _showing.asStateFlow()

    fun setShowing(value: Boolean) {
        if (_showing.value != value) _showing.value = value
    }
}
