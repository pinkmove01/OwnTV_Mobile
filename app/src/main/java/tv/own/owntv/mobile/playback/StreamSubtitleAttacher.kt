package tv.own.owntv.mobile.playback

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.core.subtitles.SubtitleController
import tv.own.owntv.player.ExternalSubtitleSource
import tv.own.owntv.player.OwnTVPlayer

/**
 * Attaches the matching local subtitle from [BundledSubtitles] to every streamed film or episode,
 * once per playback, on whichever engine plays it (mpv and ExoPlayer both fire the player's VOD
 * file-loaded hook).
 *
 * The two halves of the old race are handled here, in the app:
 *  - [begin] is called with the film/episode identity BEFORE `player.play(...)`, so the target is
 *    already known when the hook fires even though `SubtitleController.setMovie/setEpisode` only
 *    happens after the slow TMDB lookup. Core's own restore skips itself while that context is
 *    null; this class does not depend on it.
 *  - The hook is chained after the one [SubtitleController] installed in its constructor, so the
 *    core re-list of previously downloaded subtitles still runs. The attach waits a short settle
 *    time so that re-list's (re)prepare finishes first and the folder subtitle is the one left
 *    selected.
 *
 * One-shot guard: [attemptedGeneration] is recorded once per [begin], so ExoPlayer's first-frame
 * hook firing again after its own side-load re-prepare cannot attach the file a second time (which
 * would make the subtitle flicker). [cancel] (leaving VOD playback) disarms it.
 */
class StreamSubtitleAttacher(
    private val player: OwnTVPlayer,
    /** Only a construction-order dependency: its init installs the player hook we chain after. */
    @Suppress("UNUSED_PARAMETER") subtitleController: SubtitleController,
) {
    private data class Target(val title: String, val year: Int?, val season: Int?, val episode: Int?)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var target: Target? = null
    private var generation = 0
    private var attemptedGeneration = -1
    private var attachJob: Job? = null

    init {
        val existing = player.onVodFileLoaded
        player.onVodFileLoaded = {
            existing?.invoke()
            onVodFileLoaded()
        }
    }

    /**
     * A streamed VOD is about to start: [title] is the film's name or the show's name, [season]/
     * [episode] only for an episode. Call it right before `player.play(...)`/`playEpisodes(...)`.
     */
    fun begin(title: String, year: Int?, season: Int? = null, episode: Int? = null) {
        if (title.isBlank()) {
            cancel()
            return
        }
        generation++
        attachJob?.cancel()
        attachJob = null
        target = Target(title, year, season, episode)
    }

    /** Nothing VOD is ours any more (stopped, live started, a file opened from Files). */
    fun cancel() {
        generation++
        target = null
        attachJob?.cancel()
        attachJob = null
    }

    private fun onVodFileLoaded() {
        val t = target ?: return
        val gen = generation
        if (attemptedGeneration == gen) return
        if (attachJob?.isActive == true) return
        attachJob = scope.launch {
            delay(SETTLE_MS)
            if (gen != generation || attemptedGeneration == gen) return@launch
            attemptedGeneration = gen
            val file = withContext(Dispatchers.IO) {
                runCatching { BundledSubtitles.match(t.title, t.year, t.season, t.episode) }.getOrNull()
            } ?: return@launch
            if (gen != generation) return@launch
            Log.i(TAG, "attach ${file.name} -> ${t.title}")
            val sub = BundledSubtitles.externalSub(file)
            player.addExternalSubtitle(
                path = sub.path,
                title = sub.title,
                lang = sub.lang,
                source = ExternalSubtitleSource.LOCAL,
            )
        }
    }

    private companion object {
        const val TAG = "SubMatch"
        /** Lets core's re-list of already-downloaded subtitles issue its (re)prepare first. */
        const val SETTLE_MS = 350L
    }
}
