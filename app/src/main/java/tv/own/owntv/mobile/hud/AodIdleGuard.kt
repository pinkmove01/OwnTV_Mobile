package tv.own.owntv.mobile.hud

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Custom 버전29: the auto-AOD playback guard — the one piece of playback state the idle monitor in
 * `MainActivity` cannot read from the tuners itself: whether the Audio Player screen is in front.
 *
 * Every other player surface is already visible from outside: the video player (and the Multiview
 * grid inside it) raises `PipController.playerOnScreen`, and an engine that is playing or buffering
 * (live channel, live preview, film, episode, recording, local file, radio, music) is read straight
 * from `tuner.player` and `tuner.exoEngine`. The Audio Player screen is a Composable with no such
 * flag, so it marks itself here while it is drawn and clears it when it leaves.
 */
object AodIdleGuard {
    private val _audioPlayerOnScreen = MutableStateFlow(false)

    /** True while the audio-only player screen (local audio / Jellyfin music) is drawn. */
    val audioPlayerOnScreen: StateFlow<Boolean> = _audioPlayerOnScreen.asStateFlow()

    fun setAudioPlayerOnScreen(value: Boolean) {
        if (_audioPlayerOnScreen.value != value) _audioPlayerOnScreen.value = value
    }
}
