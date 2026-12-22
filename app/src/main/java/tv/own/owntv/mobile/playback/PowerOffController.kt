package tv.own.owntv.mobile.playback

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Custom 버전06: the screen went dark (the power button, or the screen timeout) and the app must go
 * back to Home.
 *
 * The Activity sees the screen-off first and stops every stream itself; only the navigation target
 * — Home is a Compose destination — and the shell's mini-player flag live on the other side, so one
 * boolean carries the request across. The shell consumes it when it acts on it, and the Activity
 * sets it again on the next screen-off.
 */
class PowerOffController {

    /** Set by the Activity, consumed (cleared) by the shell. */
    val screenOff = MutableStateFlow(false)

    /** True means: the screen just went dark; end playback and show Home. */
    fun request() {
        screenOff.value = true
    }

    fun consume() {
        screenOff.value = false
    }
}
