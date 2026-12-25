package tv.own.owntv.mobile.ui.player

import androidx.compose.runtime.produceState
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.mobile.ui.components.CategoryPickerSheet
import android.content.Context
import android.content.pm.ActivityInfo
import android.os.Build
import android.content.res.Configuration
import android.provider.Settings as AndroidSettings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.cast.CastController
import tv.own.owntv.mobile.playback.PipController
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.subtitles.SubtitleController
import tv.own.owntv.mobile.ui.screens.ContentActions
import tv.own.owntv.mobile.ui.setup.copyPickedFile
import tv.own.owntv.mobile.ui.theme.LocalAccentOnVideo
import tv.own.owntv.mobile.ui.components.MobileBottomSheet
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.screens.settings.SheetText
import tv.own.owntv.mobile.ui.screens.settings.StageConfirmSheet
import tv.own.owntv.mobile.ui.stage.StageButton
import tv.own.owntv.mobile.ui.stage.LocalPhoneUi
import tv.own.owntv.mobile.ui.stage.StageButtonStyle
import tv.own.owntv.mobile.ui.stage.StageMenuItem
import tv.own.owntv.mobile.ui.stage.StageSheetHeader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.semantics.Role
import tv.own.owntv.mobile.ui.screens.library.VodTuner
import tv.own.owntv.mobile.ui.screens.live.LiveTuner
import tv.own.owntv.player.ErrorInfo
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.player.PlaybackErrorLog
import tv.own.owntv.player.PlaybackFailure
import tv.own.owntv.player.describe
import tv.own.owntv.player.displayText
import tv.own.owntv.player.titleRes

private const val CONTROLS_TIMEOUT_MS = 3_000L
private const val HUD_TIMEOUT_MS = 900L
/** How long the unlock pill stays up after a touch on the locked screen. */
private const val UNLOCK_PILL_MS = 3_000L

/** How long the phone must be held the other way before the rotate button appears, and how long it stays. */
private const val ROTATE_SETTLE_MS = 1_000L
private const val ROTATE_OFFER_MS = 5_000L

/** How long a confirmation line stays over the picture. */
private const val TOAST_MS = 1_800L
private const val HINT_MS = 6_000L
private const val SPEED_HOLD = 2.0

/** How many notches the brightness slide is divided into for its haptic tick. */
private const val NOTCHES = 20

/** Player-owned preferences (brightness and the last player-level volume). */
private const val PLAYER_PREFS = "owntv_player_prefs"
private const val KEY_PLAYER_BRIGHTNESS = "player_brightness"
private const val KEY_PLAYER_VOLUME = "player_volume"

/**
 * The picture, full screen, with everything on top of it.
 *
 * It is a route rather than its own activity, so the stream it shows is the one [LiveTuner] already
 * has running — going full screen and coming back out is a change of view, never a restart. The
 * swipe down and the mini-player button leave it playing, which is what puts it into the mini
 * player; Back and the player's own Back button end playback and close the page ([onClose]).
 *
 * The screen asks for landscape when it opens and then lets go of the orientation again, so a video
 * lands the right way up without a user who prefers portrait being trapped in landscape.
 */
@Composable
fun PlayerScreen(
    onExit: () -> Unit,
    /** Back / the player's own Back button: ends playback and closes the page (no mini player). */
    onClose: () -> Unit = onExit,
    /** Custom 버전22: the bottom bar's `홈` tool — ends playback and clears the back stack to Home. */
    onHome: () -> Unit = onClose,
    /** Custom 버전22: the left list's `🔍` — ends playback and opens the Search screen. */
    onSearch: () -> Unit = onClose,
    modifier: Modifier = Modifier,
    tuner: LiveTuner = koinInject(),
    vodTuner: VodTuner = koinInject(),
    pip: PipController = koinInject(),
    settings: SettingsRepository = koinInject(),
    channelVersions: tv.own.owntv.core.live.ChannelVersions = koinInject(),
    actions: ContentActions = koinInject(),
    subtitles: SubtitleController = koinInject(),
    cast: CastController = koinInject(),
    downloadWatchGuard: tv.own.owntv.core.download.DownloadWatchGuard = koinInject(),
) {
    val player = tuner.player
    val downloadWatchPrompt by downloadWatchGuard.prompt.collectAsStateWithLifecycle()

    // Live now has two engines. `liveOnExo` says which one holds the picture, so the stage knows
    // whose surface to draw and the HUD's engine button knows which way it flips.
    val liveOnExo by tuner.liveOnExo.collectAsStateWithLifecycle()

    // The engine actually holding the stream. For VOD and for live-on-mpv this is a thin delegate
    // over `player`, so nothing changes there; on live-on-ExoPlayer it is the other engine.
    val activeEngine by tuner.activeEngine.collectAsStateWithLifecycle()
    val engineVolume by activeEngine.volume.collectAsStateWithLifecycle()
    val castEngine by cast.engine.collectAsStateWithLifecycle()
    val castDevice by cast.deviceName.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val inPip by pip.inPip.collectAsStateWithLifecycle()
    val res = LocalResources.current
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val channel by tuner.channel.collectAsStateWithLifecycle()
    val autoFrameRateFilms by settings.autoFrameRateFilms.collectAsStateWithLifecycle(initialValue = false)
    val autoFrameRateLive by settings.autoFrameRateLive.collectAsStateWithLifecycle(initialValue = false)
    val previousChannel by tuner.previousChannel.collectAsStateWithLifecycle()
    val film by vodTuner.playing.collectAsStateWithLifecycle()
    val nowNext by tuner.nowNext.collectAsStateWithLifecycle()
    val siblings by tuner.siblings.collectAsStateWithLifecycle()
    // Held as States, not values: both tick about once a second while an archive plays, and only
    // the dock's clock, the Now/Next card and the live bar read them — values here would recompose
    // this whole screen on every tick.
    val offsetSecState = tuner.offsetSec.collectAsStateWithLifecycle()
    val watchingWallMsState = tuner.watchingWallMs.collectAsStateWithLifecycle()
    val timelineProgrammes by tuner.timelineProgrammes.collectAsStateWithLifecycle()
    // The same switch the Live TV list reads: off hides every number in the app, this one included.
    val showChannelNumbers by settings.directTune.collectAsStateWithLifecycle(true)
    // All four describe the stream that is playing, so they come from the engine that HAS it. Read
    // from `player` they described a stopped mpv while ExoPlayer held a live channel: `isPlaying`
    // was false for ever, which left the spinner turning over a moving picture and stopped the
    // controls from ever auto-hiding, because both are gated on it.
    val duration by activeEngine.duration.collectAsStateWithLifecycle()
    val error by activeEngine.error.collectAsStateWithLifecycle()
    val errorInfo by activeEngine.errorInfo.collectAsStateWithLifecycle()
    val isPlaying by activeEngine.isPlaying.collectAsStateWithLifecycle()
    // Waiting for the stream is NOT the same as not playing: a user who pressed pause is also "not
    // playing", and the spinner over a deliberately paused picture reads as a stall. The television
    // has always drawn this from `buffering`; so does this now.
    val buffering by activeEngine.buffering.collectAsStateWithLifecycle()
    val stalledSinceMs by activeEngine.stalledSinceMs.collectAsStateWithLifecycle()
    // Only the stream that never had a picture — a radio channel — reaches this screen without one.
    // The user's own sound-only choice cannot, see below.
    val audioOnlyMedia by activeEngine.audioOnlyMedia.collectAsStateWithLifecycle()
    // Held as the State, not its value: only the countdown below reads it, so the tick every second
    // does not recompose the whole screen.
    val positionState = activeEngine.position.collectAsStateWithLifecycle()
    val nav by player.nav.collectAsStateWithLifecycle()
    val nextUpTitle by player.nextUpTitle.collectAsStateWithLifecycle()
    // The sleep timer's "End of episode" stops there, so there is no next to count down to.
    val stopsAtItemEnd by player.stopsAtItemEnd.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val playerPrefs = remember(context) { context.getSharedPreferences(PLAYER_PREFS, Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()

    // Multiview. Off by default and opt-in, so the button is not even drawn until the user has
    // switched it on; the grid owns its own engines and stops this one while it is up.
    val multiviewEnabled by settings.multiviewEnabled.collectAsStateWithLifecycle(false)
    val multiviewTiles by settings.multiviewTiles.collectAsStateWithLifecycle(
        tv.own.owntv.core.live.DEFAULT_MULTIVIEW_TILES,
    )
    val enginePool = koinInject<tv.own.owntv.player.LiveEnginePool>()
    val streamRegistry = koinInject<tv.own.owntv.core.live.OpenStreamRegistry>()
    var multiview by remember {
        mutableStateOf<tv.own.owntv.mobile.ui.screens.multiview.MobileMultiviewState?>(null)
    }
    // The relock reads the grid's tiles and empties those on a channel of a category it has just closed.
    val sealedHost = koinInject<tv.own.owntv.mobile.ui.categorylock.SealedPlaybackHost>()
    androidx.compose.runtime.DisposableEffect(multiview, sealedHost) {
        val grid = multiview
        sealedHost.tiles = grid?.let { g -> { g.tiles.map { it.channel?.categoryId } } }
        sealedHost.clear = grid?.let { g -> g::clear }
        onDispose {
            sealedHost.tiles = null
            sealedHost.clear = null
        }
    }
    // Custom 버전06: the screen went dark while the grid was up — going Home disposes this page
    // without pressing Exit, so the tiles' engines are freed here rather than left playing unseen.
    ReleaseMultiviewOnDispose(multiview)
    var multiviewPickFor by remember { mutableStateOf<Int?>(null) }
    // Which category the Multiview picker is inside, and what it holds. Null = showing categories.
    var multiviewCategory by remember { mutableStateOf<LiveKey?>(null) }
    var multiviewChannels by remember { mutableStateOf<List<ChannelEntity>>(emptyList()) }
    var multiviewCategories by remember { mutableStateOf<List<Pair<LiveKey, String>>>(emptyList()) }
    // The same two steps for the player's own channel button. Null = showing categories.
    var playerCategory by remember { mutableStateOf<LiveKey?>(null) }
    var playerChannels by remember { mutableStateOf<List<ChannelEntity>>(emptyList()) }
    var playerCategories by remember { mutableStateOf<List<Pair<LiveKey, String>>>(emptyList()) }
    var playerCategoriesLoaded by remember { mutableStateOf(false) }
    // Loaded when the picker opens, not when the player does: it is a database read nobody watching
    // a channel has asked for.
    LaunchedEffect(multiviewPickFor) {
        if (multiviewPickFor != null && multiviewCategories.isEmpty()) {
            multiviewCategories = tuner.liveCategoriesForPicker()
        }
        if (multiviewPickFor == null) multiviewCategory = null
    }
    // Channels kept from the Live list (the second way into the grid). Playing any channel is what says
    // "now": the grid opens with them already in it, and the selection is spent.
    val multiviewSelection by tuner.multiviewSelection.collectAsStateWithLifecycle()
    LaunchedEffect(channel?.id, multiviewSelection.size, multiviewEnabled) {
        val current = channel
        if (multiviewEnabled && multiview == null && multiviewSelection.isNotEmpty() && current != null) {
            val kept = multiviewSelection
            tuner.clearMultiviewSelection()
            // BOTH engines, exactly as the HUD button does. This is the *other* way into the grid —
            // the one most used — and it stopped only mpv, so a channel playing on the
            // ExoPlayer engine carried on underneath: a second sound, and a connection spent on a
            // stream nobody could see.
            tuner.releaseForMultiview()
            player.stop()
            tuner.exoEngine.stop()
            val grid = tv.own.owntv.mobile.ui.screens.multiview.MobileMultiviewState(
                pool = enginePool,
                registry = streamRegistry,
                tuner = tuner,
                scope = scope,
                maxTiles = multiviewTiles,
            )
            var tile = 0
            grid.fill(tile++, current)
            // Channels kept by name size the grid themselves, up to the ceiling: the user already
            // said how many they wanted.
            kept.filter { it.id != current.id }.forEach { keptChannel ->
                if (tile >= grid.tiles.size) grid.addTile()
                if (tile < grid.tiles.size) grid.fill(tile++, keptChannel)
            }
            multiview = grid
        }
    }

    // What Favourite would act on: the channel, the film, or — for an episode — the show it is from,
    // because an episode is never favourited on its own.
    val favoriteType = channel?.let { MediaType.LIVE }
        ?: film?.let { if (it.mediaType == MediaType.EPISODE) MediaType.SERIES else it.mediaType }
    val favoriteId = channel?.id ?: film?.let { it.seriesId ?: it.itemId }
    val favoriteIds by remember(favoriteType) {
        favoriteType?.let { actions.favoriteIds(it) } ?: flowOf(emptySet())
    }.collectAsStateWithLifecycle(emptySet())

    // A line over the picture: the engine swap, the report, a subtitle file that would not load.
    var toast by remember { mutableStateOf<String?>(null) }
    // A channel juddering on ExoPlayer: said once that the other engine may play it smoothly. It stays
    // longer than the other lines — this one has to be read.
    val smoothnessHint by activeEngine.smoothnessHint.collectAsStateWithLifecycle()
    val smoothnessHintText = stringResource(R.string.player_smoothness_hint)
    LaunchedEffect(smoothnessHint) { if (smoothnessHint) toast = smoothnessHintText }
    LaunchedEffect(toast) { if (toast != null) { delay(if (toast == smoothnessHintText) HINT_MS else TOAST_MS); toast = null } }
    val reportSaved = stringResource(R.string.player_report_saved)
    val subtitleFailed = stringResource(R.string.content_subtitle_load_failed)

    // A subtitle file already on the phone. Copied into the cache first: the player opens it by path,
    // and a document-provider Uri is not one.
    val pickSubtitle = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val file = copyPickedFile(context, uri, java.io.File(context.cacheDir, "subtitles"))
            if (file == null || runCatching { subtitles.applyLocal(file) }.isFailure) toast = subtitleFailed
        }
    }

    // **There is no full-screen sound-only mode.** Full screen is the one place in the app that
    // exists to show the picture, so arriving here turns it back on, however the session came to be
    // without it. Closing the floating window switches it off deliberately, and tapping the
    // quick-panel controls afterwards used to land here on a black rectangle with sound; expanding a
    // sound-only mini player did the same. Sound only lives in the docked bar, which is where its
    // own button sends it.
    LaunchedEffect(activeEngine) { activeEngine.exitAudioOnly() }
    // How far a value moves per centimetre of finger. 100 is the untouched behaviour.
    val gestureSensitivity by settings.gestureSensitivityPct.collectAsStateWithLifecycle(100)
    // Settings › Watching: what the swipes do. The defaults are the gestures the player always had.
    val swipeSidewaysLive by settings.swipeSidewaysLive.collectAsStateWithLifecycle(SettingsRepository.SwipeSidewaysLive.SEEK)
    val swipeDownAction by settings.swipeDownAction.collectAsStateWithLifecycle(SettingsRepository.SwipeDownAction.MINI_PLAYER)
    val swipeLevels by settings.swipeLevels.collectAsStateWithLifecycle(true)
    // Custom 버전24: the two-finger pinch resizes the subtitles. It writes the same stored scale
    // the Settings → 자막 크기 slider writes (both engines), and turns 자막 모양 on if it was off so
    // the new size actually reaches the renderer.
    val subtitleScaleMpv by settings.subtitleScaleMpv.collectAsStateWithLifecycle(initialValue = 1f)
    val subtitleStyleEnabled by settings.subtitleStyleEnabled.collectAsStateWithLifecycle(initialValue = false)

    // A replay has an end and therefore a seek bar; the live edge and a rewind into the archive have
    // neither, and get the live bar instead.
    //
    // Asked of the tuner, never of the duration: a live stream reports whatever its rolling window
    // is, and providers that report a plausible twenty-odd hours had their channels classed as
    // recordings — a scrub bar offering 25 hours of live television, and no clock, Now/Next, live
    // badge, Go Live pill or programme timeline anywhere.
    val replaying by tuner.replaying.collectAsStateWithLifecycle()
    val isLive = channel != null && !replaying

    // "Go back to…", for a live channel whose provider keeps an archive — or its own saved copy,
    // which exists only once the tune has started saving. Recomputed per channel, since the depth of
    // the archive is the channel's, not the playlist's.
    val hasLocalCopy by tuner.hasLocalCopy.collectAsStateWithLifecycle()
    val catchup = remember(channel?.id, hasLocalCopy) {
        tuner.jumpOptions().takeIf { it.isNotEmpty() }?.let { offsets ->
            CatchupOptions(offsets, tuner.archiveWindowSec(), tuner::jumpBackTo, tuner::currentProgrammeStart)
        }
    }

    // Back on a channel whose saved copy was kept: continue from there, or stay live.
    val timeshiftResumeAt by tuner.timeshiftResumeAt.collectAsStateWithLifecycle()
    if (timeshiftResumeAt != null) {
        // Resume clears the offer itself, so the sheet's dismiss after it is a no-op.
        StageConfirmSheet(
            title = stringResource(R.string.player_timeshift_resume_title),
            text = stringResource(R.string.player_timeshift_resume_message),
            confirm = stringResource(R.string.common_resume),
            onConfirm = tuner::resumeTimeshift,
            onDismiss = tuner::dismissTimeshiftResume,
            cancel = stringResource(R.string.player_go_live),
        )
    }

    // Back, the player's own Back button and leaving the multiview grid all mean "I am finished
    // watching": the page closes and the stream ends (the host stops the active engine once the
    // picture is gone). Leaving the player *playing* is what the mini-player button and the swipe
    // down are for — both of them say so, and Back does not. Guarded: a double Back, or the button
    // and the key together, must not close two pages or stop a stream started afterwards.
    val closing = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val stopAndExit: () -> Unit = { if (closing.compareAndSet(false, true)) onClose() }
    // Custom 버전22: the two leaving tools that end playback and land somewhere new — the bottom
    // bar's `홈` and the left list's `🔍`. Mono one way, exactly like Back (same guard).
    val stopAndHome: () -> Unit = { if (closing.compareAndSet(false, true)) onHome() }
    val stopAndSearch: () -> Unit = { if (closing.compareAndSet(false, true)) onSearch() }
    // Custom 버전22: the chrome's measured bounds (written by PlayerControls), so the loading poster
    // and the side list's preview card can be placed against the real docks and centre capsule.
    val layoutMetrics = remember { PlayerLayoutMetrics() }

    // A one-stream playlist a download was using: core has paused the download and asks what next.
    // Dismissing is watching — the picture is already on and the download stays paused.
    downloadWatchPrompt?.let { p ->
        var rememberAnswer by remember(p) { mutableStateOf(false) }
        MobileBottomSheet(
            onDismissRequest = { downloadWatchGuard.answer(watch = true, remember = rememberAnswer) },
        ) {
            StageSheetHeader(stringResource(R.string.content_download_watch_title))
            SheetText(stringResource(R.string.content_download_watch_body, p.playlistName))
            StageMenuItem(
                stringResource(R.string.content_download_watch_remember),
                onClick = { rememberAnswer = !rememberAnswer },
                checked = rememberAnswer,
                role = Role.Checkbox,
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StageButton(
                    onClick = {
                        downloadWatchGuard.answer(watch = false, remember = rememberAnswer)
                        // Stopped, not left playing in the mini player: the download needs the stream.
                        stopAndExit()
                    },
                    text = stringResource(R.string.content_download_watch_keep),
                    modifier = Modifier.weight(1f),
                )
                StageButton(
                    onClick = { downloadWatchGuard.answer(watch = true, remember = rememberAnswer) },
                    text = stringResource(R.string.content_download_watch_watch),
                    style = StageButtonStyle.PRIMARY,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    // Skip intro & credits: core decides what the button does and when the episode moves on.
    val skip = org.koin.compose.koinInject<tv.own.owntv.player.SkipSegmentController>()
    val activeSkip by skip.active.collectAsStateWithLifecycle()
    val upNext by skip.upNext.collectAsStateWithLifecycle()
    val skipButtonShow by skip.buttonShow.collectAsStateWithLifecycle()
    // An automatic skip says so, in the player's short toast.
    val skippedTexts = mapOf(
        tv.own.owntv.core.skip.SkipKind.INTRO to stringResource(R.string.player_skipped_intro),
        tv.own.owntv.core.skip.SkipKind.RECAP to stringResource(R.string.player_skipped_recap),
        tv.own.owntv.core.skip.SkipKind.CREDITS to stringResource(R.string.player_skipped_credits),
        tv.own.owntv.core.skip.SkipKind.PREVIEW to stringResource(R.string.player_skipped_preview),
    )
    LaunchedEffect(skip) { skip.skipped.collect { kind -> toast = skippedTexts[kind] } }

    // The automatic advance, made visible: from core's card time — 30 s before the end of the file, or
    // the start of the end credits when they are known — counting down to the advance. Skipping the
    // end credits automatically shows a short notice instead, which a tap turns into watching them.
    var autoNextDismissed by remember { mutableStateOf(false) }
    // A new episode (or reaching the last one) starts with the card undismissed again.
    LaunchedEffect(nextUpTitle, nav.hasNext, film?.itemId) { autoNextDismissed = false }
    // Derived, so the screen recomposes only when the countdown's second changes, not on every tick.
    val secondsToAdvance by remember(isLive, duration, positionState, upNext, film?.itemId) {
        derivedStateOf {
            // Custom 버전15: never show "다음 에피소드까지 30초" right on start. Core's up-next state
            // can carry cardAtMs = 0 before the stream length is known, which used to satisfy the
            // countdown at position 0. Require a real duration (> 1 minute), playback past the first
            // 30 seconds, and a genuinely remaining time inside the countdown window.
            val pos = positionState.value
            if (isLive || duration <= 60_000L || pos < 30_000L) return@derivedStateOf null
            if (upNext.cardAtMs <= 0L || upNext.advanceAtMs <= 0L) return@derivedStateOf null
            val remaining = duration - pos
            val msToAdvance = upNext.advanceAtMs - pos
            if (remaining in 1L..60_000L && pos >= upNext.cardAtMs && msToAdvance in 0L..30_000L) {
                ((msToAdvance + 999L) / 1000L).toInt().coerceIn(0, 30)
            } else null
        }
    }
    val nextDue = !isLive && error == null && nav.hasNext && nextUpTitle != null && !stopsAtItemEnd &&
        secondsToAdvance != null && !autoNextDismissed
    val showNextCard = nextDue && !upNext.notice
    val showNextNotice = nextDue && upNext.notice

    var controlsVisible by remember { mutableStateOf(true) }
    // Custom 버전03: when a film or episode starts, its poster (with a spinner) is held over the
    // picture for ~2 seconds, or for as long as the stream is still buffering, then fades into
    // playback. A title without a poster goes straight to the picture.
    val posterUrl = film?.posterUrl?.takeIf { it.isNotBlank() }
    val posterTitle = film?.title.orEmpty()
    val posterAlpha = remember { Animatable(0f) }
    var posterShowing by remember { mutableStateOf(false) }
    val posterStillBuffering by rememberUpdatedState(buffering)
    val posterFailed by rememberUpdatedState(error != null)
    LaunchedEffect(film?.itemId, film?.title, posterUrl) {
        if (posterUrl == null) {
            posterShowing = false
            posterAlpha.snapTo(0f)
            return@LaunchedEffect
        }
        posterShowing = true
        posterAlpha.snapTo(1f)
        delay(POSTER_HOLD_MS)
        // Buffering longer than the hold keeps the poster up until the picture arrives (or fails).
        while (posterStillBuffering && !posterFailed) delay(50)
        posterAlpha.animateTo(0f, tween(durationMillis = POSTER_FADE_MS))
        posterShowing = false
    }
    // The skip button: its first seconds (and whenever the controls are up), or the whole part.
    val skipWindowOpen by remember(activeSkip, skipButtonShow, positionState) {
        derivedStateOf {
            val a = activeSkip
            a != null && skipButtonShow.showsAt(positionState.value - a.enteredAtMs)
        }
    }
    val showSkipPill = activeSkip != null && !isLive && error == null && !showNextCard && !showNextNotice &&
        (skipWindowOpen || controlsVisible)
    // Derived, so the screen recomposes only when the live edge is crossed, not on every tick.
    val atLiveEdge by remember { derivedStateOf { (offsetSecState.value ?: 0) <= 1 } }
    // Pure except for the channel (and the cast route) it reads: recompute on those, not on ticks.
    val archiveWindowSec = remember(isLive, channel?.id, castDevice) { tuner.archiveWindowSec() }
    var sheet by remember { mutableStateOf<PlayerSheet?>(null) }

    // "Find in folder": a folder chosen once with the system picker. The read grant is made persistent, or
    // the folder could no longer be read after the app restarts.
    val playerSettings = koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    val subtitleFolder by playerSettings.subtitleFolder.collectAsStateWithLifecycle(null)
    val chooseSubtitleFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        scope.launch {
            playerSettings.setSubtitleFolder(uri.toString())
            sheet = PlayerSheet.SUBTITLE_FOLDER
        }
    }
    // The screen lock, for this viewing only. Locked, a touch does nothing but show the unlock pill
    // (held to unlock), and Back only shows it too; the volume keys and the next-episode card still work.
    var locked by rememberSaveable { mutableStateOf(false) }
    var unlockShown by remember { mutableStateOf(false) }
    // Bumped on every touch while locked, so each one keeps the pill up for its full time.
    var unlockTouch by remember { mutableIntStateOf(0) }
    LaunchedEffect(unlockTouch) {
        if (unlockShown) {
            delay(UNLOCK_PILL_MS)
            unlockShown = false
        }
    }
    val showUnlock: () -> Unit = { unlockShown = true; unlockTouch++ }
    // Custom 버전06: the list panel on the left, shown together with the controls on a tap of the
    // picture — live channels, a show's episodes, or a film's category list. Tapping the picture
    // again (or the auto-hide timing out) closes it with the controls.
    var sidePanelOpen by remember { mutableStateOf(false) }
    // The panel's pointer events keep the 3-second auto-hide timer still while a finger is down and
    // restart it on every touch or scroll. State objects handed to a tiny composable, so scrolling
    // the list does not recompose this whole screen.
    val sidePanelTouchHeld = remember { mutableStateOf(false) }
    val sidePanelInteraction = remember { mutableIntStateOf(0) }
    // Custom 버전15: the poster preview of the non-playing item highlighted in the side list.
    var sidePreview by remember { mutableStateOf<SidePreview?>(null) }
    // Whether what is playing has a list to show at all: a live channel; an episode of a show; a
    // catalogue film (a local file or a recording has nothing to list and is left out quietly).
    val playingFilm = film
    val sidePanelAvailable = channel != null || (
        playingFilm != null && playingFilm.itemId > 0 && (
            (playingFilm.mediaType == MediaType.EPISODE && playingFilm.seriesId != null) || playingFilm.mediaType == MediaType.MOVIE
        )
    )
    // About 28% of the width, 240–280 dp (a tablet in landscape), and never more than 55% on a
    // narrow portrait phone.
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val sidePanelWidth = minOf((screenWidthDp * 0.28f).coerceIn(240f, 280f), screenWidthDp * 0.55f).dp
    val sidePanelVisible = sidePanelOpen && controlsVisible && !inPip && !locked && sheet == null &&
        multiview == null && sidePanelAvailable
    // The controls slide right by the panel's width (plus its margin) while the panel is up, so
    // `< 나가기`, the centre transport and the title all stay clear of it.
    val controlsStartInset by animateDpAsState(
        targetValue = if (sidePanelVisible) sidePanelWidth + 10.dp else 0.dp,
        animationSpec = tween(200),
        label = "sideInset",
    )
    // Sports Hub: the extras exist only while the playing channel is one of the match's it was started from.
    val sportsPlayback: tv.own.owntv.mobile.ui.screens.sports.SportsPlayback = koinInject()
    val sportsSession by sportsPlayback.session.collectAsStateWithLifecycle()
    val sportsConfig by koinInject<tv.own.owntv.core.settings.SettingsRepository>().activeSportsConfig
        .collectAsStateWithLifecycle(tv.own.owntv.core.sports.SportsConfig())
    val matchSession = sportsSession?.takeIf { s -> isLive && s.options.any { it.channel.id == channel?.id } }
    var otherChannels by remember { mutableStateOf(false) }
    var showSources by remember { mutableStateOf(false) }
    // Closing the sheet forgets which category was open, so the next press starts at the categories.
    LaunchedEffect(sheet) { if (sheet != PlayerSheet.CHANNELS) playerCategory = null }
    // Custom 버전06: opening any picker takes the left list away; the next tap brings it back.
    LaunchedEffect(sheet) { if (sheet != null) sidePanelOpen = false }
    val recordWatchingEnabled by settings.recordWhatImWatching.collectAsStateWithLifecycle(initialValue = false)
    val playerRecording by tuner.playerRecording.collectAsStateWithLifecycle()
    // The player's brightness is remembered across videos and launches; until the user picks one,
    // the system brightness is shown and the window is left untouched (NONE) instead of forcing 50%.
    val savedBrightness = remember(playerPrefs) {
        playerPrefs.getFloat(KEY_PLAYER_BRIGHTNESS, 0f).takeIf { it > 0f }?.coerceIn(0.01f, 1f)
    }
    var brightness by remember { mutableFloatStateOf(savedBrightness ?: systemBrightness(context)) }
    // While a HUD mute is on, the volume observer below must not immediately undo the mute.
    val userMuted = remember { mutableStateOf(false) }
    var hud by remember { mutableStateOf<GestureFeedback?>(null) }
    // Which *showing* this is, counted up on every one. Two forward double taps at the same seek step
    // produce an equal `GestureFeedback.Skip`, and Compose compares state by value: the second tap was
    // therefore not a change at all, so the hide timer below — keyed on the value — never restarted.
    // Worse, when a tap landed in the same frame as the timer's own `null`, the composition only ever
    // saw the value it started with, the key never moved, and the finished timer was never relaunched:
    // the badge then sat on the picture until some *different* gesture replaced it. Counting makes
    // every showing distinct, so every one of them arms its own timer.
    var hudShowing by remember { mutableIntStateOf(0) }
    fun showHud(feedback: GestureFeedback?) {
        hud = feedback
        hudShowing++
    }
    val haptics = LocalHapticFeedback.current
    // How far the screen-wide scrub gesture has moved so far, as a fraction of the whole, or null
    // when no such gesture is in progress. The seek bar draws it; nothing has been seeked yet.
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    // Fractional carry: one flick of a thumb is many tiny deltas, and rounding each one to a whole
    // percent on its own would throw most of the movement away.
    val carry = remember { Carry() }

    // Full screen means full screen: no status bar, no navigation bar. The display is kept awake by
    // VideoStage, which knows whether there is a picture to stay awake for.
    //
    // This is also where the activity learns that the picture is on screen, which is the difference
    // between "home was pressed while watching" (Picture-in-Picture) and "home was pressed" (leave).
    DisposableEffect(activity) {
        val window = activity?.window
        val insets = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        // Transient, not permanent. Left at the default, a swipe from the edge brought the clock and
        // the navigation bar back over the picture and *left them there* for the rest of the film —
        // the top bar in the middle of a scene. This way the swipe still shows them, and they leave
        // again on their own.
        insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets?.hide(WindowInsetsCompat.Type.systemBars())
        // Hiding the bars is not enough: the strip the camera sits in stays outside the window
        // unless the window is told to lay out into it, and the wallpaper shows through there.
        // The field itself only exists from Android 9, so it is read and restored inside the guard —
        // touching it on an older phone is a NoSuchFieldError, not a no-op.
        val cutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window?.attributes?.layoutInDisplayCutoutMode
        } else {
            null
        }
        if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    // Before Android 11 only the short edges can be drawn into, which is the phone's
                    // top in portrait — the one that matters on a notched device.
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
        // Re-apply the brightness last chosen in the player. With no stored value the window keeps
        // the system brightness (onDispose restores NONE), so a fresh video is never forced dark.
        val saved = playerPrefs.getFloat(KEY_PLAYER_BRIGHTNESS, 0f)
        if (window != null && saved > 0f) {
            window.attributes = window.attributes.apply { screenBrightness = saved.coerceIn(0.01f, 1f) }
        }
        // Hiding once is not enough either: the keyboard in the channel-number field pulls the bars
        // back up with it, and they do not always leave again when it goes. Anything that puts them
        // back while the picture is on screen puts them away again. The insets are returned exactly
        // as they arrived — this watches, it does not consume.
        val decor = window?.decorView
        if (decor != null) {
            ViewCompat.setOnApplyWindowInsetsListener(decor) { _, applied ->
                if (applied.isVisible(WindowInsetsCompat.Type.systemBars())) {
                    insets?.hide(WindowInsetsCompat.Type.systemBars())
                }
                applied
            }
        }
        // Turn to landscape only while auto-rotate is on. With it off the player holds the device's
        // natural orientation (below) and offers its own rotate button: forcing landscape there turned
        // the screen, and the phone's lock turned it straight back a moment later.
        if (ScreenOrientation.autoRotateOn(context)) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        pip.playerOnScreen.value = true
        onDispose {
            pip.playerOnScreen.value = false
            if (decor != null) ViewCompat.setOnApplyWindowInsetsListener(decor, null)
            insets?.show(WindowInsetsCompat.Type.systemBars())
            // Back to the browse screens' orientation: natural with auto-rotate off, the phone's with it on.
            activity?.let { it.requestedOrientation = ScreenOrientation.browse(it) }
            if (window != null) {
                window.attributes = window.attributes.apply {
                    screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    if (cutoutMode != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        layoutInDisplayCutoutMode = cutoutMode
                    }
                }
            }
        }
    }
    // Auto-rotate on: once the rotation has actually happened, hand the orientation back — the request
    // above was to arrive in landscape, not to stay there. With it off this would hand the screen to
    // the phone's lock, which turns it back.
    val autoRotate by rememberAutoRotateOn()
    LaunchedEffect(landscape, autoRotate) {
        if (autoRotate && landscape) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    // Auto-rotate off: hold the natural orientation, or the other one once the viewer turned the
    // picture with the rotate button. Switched on mid-film, the phone takes over again.
    var turned by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    LaunchedEffect(autoRotate, turned) {
        val host = activity ?: return@LaunchedEffect
        if (!autoRotate) {
            host.requestedOrientation = ScreenOrientation.player(host, turned)
            holding = true
        } else if (holding) {
            host.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            holding = false
            turned = false
        }
    }
    // The system's rotate button moves the phone's lock and is hidden while an app holds an
    // orientation, so with auto-rotate off the player offers its own: held the other way than the
    // picture for a moment, the phone gets a rotate button in a corner, which fades again.
    val heldTurned by rememberHeldTurned(enabled = !autoRotate && !inPip)
    val shownTurned = landscape != ScreenOrientation.naturalIsLandscape(context)
    var rotateOffered by remember { mutableStateOf(false) }
    LaunchedEffect(heldTurned, shownTurned) {
        rotateOffered = false
        val held = heldTurned ?: return@LaunchedEffect
        if (held == shownTurned) return@LaunchedEffect
        delay(ROTATE_SETTLE_MS)
        rotateOffered = true
        delay(ROTATE_OFFER_MS)
        rotateOffered = false
    }

    fun setBrightness(value: Float) {
        brightness = value.coerceIn(0.01f, 1f)
        playerPrefs.edit().putFloat(KEY_PLAYER_BRIGHTNESS, brightness).apply()
        val window = activity?.window ?: return
        window.attributes = window.attributes.apply { screenBrightness = brightness }
    }

    // The player's own level (>100 % boost included) is reset to the default when a new video or
    // channel starts. Keep the last audible level and put it back whenever the engine resets it.
    // Mute (0) stays momentary: it is not written over the saved level, and a new playback starts
    // at the saved level rather than silently muted.
    fun rememberVolume(level: Int) {
        if (!activeEngine.playsLocally) return
        if (level > 0) {
            userMuted.value = false
            playerPrefs.edit().putInt(KEY_PLAYER_VOLUME, level).apply()
        } else {
            userMuted.value = true
        }
    }
    val playbackKey: Any? = channel?.let { it.id to isLive } ?: film?.let { it.itemId to it.title }
    LaunchedEffect(activeEngine, playbackKey) { userMuted.value = false }
    LaunchedEffect(activeEngine, engineVolume, userMuted.value) {
        val preferred = playerPrefs.getInt(KEY_PLAYER_VOLUME, 0)
        if (!userMuted.value && activeEngine.playsLocally && preferred in 1..150 && engineVolume != preferred) {
            activeEngine.adjustVolume(preferred - engineVolume)
        }
    }
    // The volume sheet adjusts user volume directly, so hand it an engine whose deliberate volume
    // changes are remembered too; everything else is delegated unchanged.
    val sheetEngine = VolumeRememberingEngine(activeEngine) { level -> rememberVolume(level) }

    /** A short tick when a gesture crosses a step: a volume notch, a skip firing, fast play engaging. */
    fun tick() {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    // Every readout is a burst except fast play, which lasts exactly as long as the finger is down.
    LaunchedEffect(hudShowing) {
        if (hud != null && hud !is GestureFeedback.Speed) {
            delay(HUD_TIMEOUT_MS)
            showHud(null)
        }
    }
    // The controls go away on their own, but never while a picker is open over them and never in the
    // middle of a scrub — the bar is the only thing saying where letting go would land.
    // Custom 버전06: the left list goes with them, and touching/scrolling inside the list holds the
    // timer still (and restarts it) without recomposing this screen.
    val scrubbing = scrubFraction != null
    ControlsAutoHide(
        active = controlsVisible && sheet == null && isPlaying && !scrubbing,
        held = sidePanelTouchHeld,
        tick = sidePanelInteraction,
        onTimeout = {
            controlsVisible = false
            sidePanelOpen = false
        },
    )

    // Back means "I am finished watching" (see stopAndExit above). A stream that outlived a Back
    // press was the app quietly holding one of the provider's allowed connections open with
    // nothing on screen to say so.
    BackHandler(onBack = stopAndExit)
    // Registered after the one above, so it wins while the screen is locked.
    BackHandler(enabled = locked) { showUnlock() }

    // Casting replaces the screen rather than decorating it. Everything below this point drives the
    // engine on this phone — the surface, the gestures, the track pickers — and while the television
    // has the stream there is no such engine to drive.
    val remote = castEngine
    if (remote != null) {
        CastStage(
            engine = remote,
            deviceName = castDevice,
            title = channel?.name ?: film?.title.orEmpty(),
            subtitle = if (channel != null) nowNext?.now?.title else film?.subtitle,
            artworkUrl = channel?.displayLogoUrl ?: film?.posterUrl,
            onBack = stopAndExit,
            modifier = modifier,
        )
        return
    }

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(if (locked) Modifier.pointerInput(Unit) { detectTapGestures { showUnlock() } } else Modifier.playerGestures(
                // Custom 버전06: a tap shows the controls and, when there is a list for what is
                // playing, the left panel; a tap while they are up closes both.
                onTap = {
                    if (controlsVisible) {
                        controlsVisible = false
                        sidePanelOpen = false
                    } else {
                        controlsVisible = true
                        sidePanelOpen = sidePanelAvailable
                    }
                },
                onDoubleTapLeft = {
                    skip(tuner, isLive, forward = false)
                    tick()
                    showHud(GestureFeedback.Skip(forward = false, deltaMs = player.seekStepMs.value))
                },
                onDoubleTapRight = {
                    skip(tuner, isLive, forward = true)
                    tick()
                    showHud(GestureFeedback.Skip(forward = true, deltaMs = player.seekStepMs.value))
                },
                onScrub = {
                    carry.scrub += it
                    // The chrome is what shows the target, so a scrub that started on a bare picture
                    // brings the bar back rather than moving the film blind.
                    controlsVisible = true
                    scrubFraction = carry.scrub
                },
                onScrubEnd = {
                    scrubFraction = null
                    if (isLive) {
                        val window = tuner.archiveWindowSec()
                        if (window > 0) tuner.scrubLive((-carry.scrub * window).toInt())
                    } else if (duration > 0) {
                        activeEngine.seekBy((carry.scrub * duration).toLong())
                    }
                    carry.scrub = 0f
                },
                onBrightness = { delta ->
                    val before = (brightness * NOTCHES).toInt()
                    setBrightness(brightness + delta)
                    if ((brightness * NOTCHES).toInt() != before) tick()
                    showHud(GestureFeedback.Level(volume = false, percent = (brightness * 100).toInt()))
                },
                onVolume = { delta ->
                    val engine = activeEngine
                    if (engine is tv.own.owntv.mobile.cast.CastPlaybackEngine) {
                        // Casting: the swipe is the receiver's volume, as before.
                        carry.volume += delta * 150f
                        val whole = carry.volume.toInt()
                        if (whole != 0) {
                            carry.volume -= whole
                            engine.adjustVolumeByUser(whole)
                            tick()
                        }
                        showHud(GestureFeedback.Level(volume = true, percent = engine.volume.value))
                    } else {
                        // The phone's own media volume, like VLC: the same level the volume keys move.
                        // Past the phone's maximum the swipe goes on into the player's boost (to 150 %).
                        val swipe = SystemVolumeSwipe(context, engine)
                        carry.volume += delta * swipe.steps
                        val whole = carry.volume.toInt()
                        if (whole != 0) {
                            carry.volume -= whole
                            repeat(kotlin.math.abs(whole)) { swipe.step(up = whole > 0) }
                            tick()
                        }
                        showHud(GestureFeedback.Level(volume = true, percent = swipe.percent()))
                    }
                    rememberVolume(activeEngine.volume.value)
                },
                // Custom 버전24: the two-finger pinch now sizes the subtitles live (was the zoom
                // toggle; the zoom modes stay on the 화면비 `]` button's sheet).
                onPinchStart = {
                    if (!subtitleStyleEnabled) scope.launch { settings.setSubtitleStyleEnabled(true) }
                    carry.subtitlePercent = (subtitleScaleMpv * 100f).coerceIn(
                        SubtitleTuningStore.MIN_SIZE_PERCENT.toFloat(),
                        SubtitleTuningStore.MAX_SIZE_PERCENT.toFloat(),
                    )
                    carry.subtitleShownPercent = 0
                },
                onPinch = { ratio ->
                    val min = SubtitleTuningStore.MIN_SIZE_PERCENT
                    val max = SubtitleTuningStore.MAX_SIZE_PERCENT
                    // 5 % stops, the same steps the Settings size slider snaps to.
                    val percent = (kotlin.math.round(carry.subtitlePercent * ratio / 5f) * 5f)
                        .toInt().coerceIn(min, max)
                    if (percent != carry.subtitleShownPercent) {
                        carry.subtitleShownPercent = percent
                        val scale = percent / 100f
                        scope.launch {
                            settings.setSubtitleScaleExo(scale)
                            settings.setSubtitleScaleMpv(scale)
                        }
                        tick()
                        showHud(GestureFeedback.SubtitleSize(percent))
                    }
                },
                onPinchEnd = { carry.subtitleShownPercent = 0 },
                onSwipeDown = {
                    // Films and series have no channel list, so for them the swipe always docks.
                    if (isLive && swipeDownAction == SettingsRepository.SwipeDownAction.CHANNELS) {
                        sheet = PlayerSheet.CHANNELS
                    } else {
                        onExit()
                    }
                },
                onSwipeUp = { if (isLive) sheet = PlayerSheet.CHANNELS },
                onSpeedHold = { held ->
                    if (isLive) return@playerGestures
                    if (held) {
                        carry.speedBefore = player.speed.value
                        player.setSpeed(SPEED_HOLD)
                        tick()
                        showHud(GestureFeedback.Speed(SPEED_HOLD))
                    } else {
                        player.setSpeed(carry.speedBefore)
                        showHud(null)
                    }
                },
                onTwoFingerTap = {
                    activeEngine.toggleMute()
                    rememberVolume(activeEngine.volume.value)
                    // Silence has no level to show; coming back out of it, the level is the answer.
                    showHud(
                        if (activeEngine.volume.value == 0) {
                            GestureFeedback.Muted
                        } else {
                            GestureFeedback.Level(volume = true, percent = activeEngine.volume.value)
                        },
                    )
                },
                sensitivity = gestureSensitivity / 100f,
                levelSwipes = swipeLevels,
                // Same step as Channel +/- in the picture-in-picture window, debounce included.
                onZap = if (isLive && swipeSidewaysLive == SettingsRepository.SwipeSidewaysLive.CHANNEL) {
                    { next ->
                        tuner.step(if (next) 1 else -1)
                        tick()
                    }
                } else {
                    null
                },
            )),
    ) {
        VideoStage(
            player = player,
            // Settings › Picture › Frame rate has one switch for Live TV and one for films and series.
            autoFrameRate = if (isLive) autoFrameRateLive else autoFrameRateFilms,
            // Where the picture actually is, so entering the little window is the picture shrinking
            // into the corner rather than the whole screen fading into it. Cleared on the way out,
            // or the system would be handed a rectangle from a screen that is no longer there.
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    val box = coords.boundsInWindow()
                    pip.videoBounds = android.graphics.Rect(
                        box.left.toInt(),
                        box.top.toInt(),
                        box.right.toInt(),
                        box.bottom.toInt(),
                    )
                },
        )
        DisposableEffect(Unit) { onDispose { pip.videoBounds = null } }

        // A radio channel has no picture to show and never will, so the rectangle it would fill shows
        // what is playing instead. Not a screen of its own — the controls and the gestures are still
        // these. This is the *only* way full screen ends up without a picture.
        val noPicture = audioOnlyMedia && !inPip
        if (noPicture) {
            AudioOnlyBackdrop(
                title = channel?.name ?: film?.title.orEmpty(),
                playing = isPlaying,
                compact = controlsVisible,
                subtitle = if (channel != null) nowNext?.now?.title else film?.subtitle,
                artworkUrl = channel?.displayLogoUrl ?: film?.posterUrl,
                programmeEndMs = nowNext?.now?.stopMs,
            )
        }

        // Custom 버전19: while a preview poster from the left list is floating, the currently
        // playing film's loading poster (and the top bar thumbnail) step aside so there is only ever
        // one poster over the picture — never two overlapping ones.
        // Custom 버전24: the loading poster itself is drawn after [PlayerControls] (see below), so
        // it covers the centre `||` capsule while loading.
        val hideLoaderPoster = sidePreview != null && sidePanelVisible

        val failure = error
        if (failure != null) {
            ErrorPanel(failure = failure, info = errorInfo, onRetry = activeEngine::retry)
        } else if (buffering && !noPicture && !posterShowing) {
            // On the same material as every other message over the picture, rather than a bare ring.
            PlayerToast(Modifier.align(Alignment.Center)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(32.dp))
                    // As on the TV, a live channel that had been playing and has stalled for
                    // 10 s says so under the spinner; gone as soon as the picture returns.
                    val stalledSince = stalledSinceMs
                    if (isLive && stalledSince != null) {
                        val showNotice by produceState(false, stalledSince) {
                            kotlinx.coroutines.delay(RECONNECT_NOTICE_AFTER_MS - (android.os.SystemClock.elapsedRealtime() - stalledSince))
                            value = true
                        }
                        if (showNotice) {
                            Text(
                                stringResource(R.string.player_reconnecting),
                                style = tv.own.owntv.mobile.ui.stage.stageText(14f, 600),
                                color = Color(0xFFE6ECE9),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.padding(top = 14.dp),
                            )
                        }
                    }
                }
            }
        }

        PlayerControls(
            player = player,
            engine = activeEngine,
            // Custom 버전09: the chrome is laid out in the room left of the left list panel
            // (startInset), so its top bar, centre transport and bottom bar end at the screen's
            // right edge instead of being pushed past it.
            startInset = controlsStartInset,
            // Whichever tuner has the surface. Only one of them ever does.
            title = channel?.name ?: film?.title.orEmpty(),
            // On a channel with a guide the Now/Next card carries the programme, so repeating it on
            // the title line would say the same thing twice on the narrowest row of the dock.
            subtitle = if (channel != null) null else film?.subtitle,
            logoUrl = channel?.displayLogoUrl ?: film?.posterUrl,
            // Custom 버전05: the film's or show's title logo for the top-centre title art.
            titleLogoUrl = if (isLive) null else film?.titleLogoUrl,
            // Custom 버전19: no second copy of the poster in the top dock while the loading poster is up.
            hidePosterThumb = posterShowing && posterUrl != null && !hideLoaderPoster,
            // Nothing is drawn over the picture in the little window: it is a thumbnail, and the
            // system draws its own buttons on top of it.
            // Held sideways the channel list is a panel over the picture alone: the controls step aside.
            visible = controlsVisible && !inPip && !locked && !(sheet == PlayerSheet.CHANNELS && landscape),
            isLive = isLive,
            offsetSec = offsetSecState,
            archiveWindowSec = archiveWindowSec,
            epg = nowNext,
            watchingWallMs = watchingWallMsState,
            timelineProgrammes = timelineProgrammes,
            channelNumber = channel?.number?.takeIf { showChannelNumbers },
            liveOnExo = liveOnExo,
            // Offered only where a swap makes sense. Rewound into the archive, a swap would
            // re-open the channel at the live edge and throw the user out of the rewind; a protected
            // channel has only one engine that can obtain its key, so swapping would trade a playing
            // picture for a guaranteed failure. `isLive` already excludes a replay.
            onToggleLiveEngine = tuner::toggleLiveEngine.takeIf {
                isLive && (atLiveEdge || hasLocalCopy) && channel?.drmConfig == null
            },
            onBack = stopAndExit,
            // Custom 버전22: the bottom bar's `홈` tool.
            onHome = stopAndHome,
            // Custom 버전22: the measured docks, for the loading poster and the preview card.
            layoutMetrics = layoutMetrics,
            onGoLive = tuner::goToLive,
            onScrubLive = tuner::scrubLive,
            onSkipLive = tuner::skipLive.takeIf { archiveWindowSec > 0 },
            liveGaps = tuner::timeshiftGaps,
            onOpenSheet = { sheet = it },
            // Shrink the picture without stopping it: the stream carries on in the mini player, docked
            // or floating as the user set it. This is the app's own small window and stays inside the
            // app — the system one that floats over *other* apps is what pressing Home gives.
            onMini = onExit,
            // A stream with no video track has nothing to go back to, so for that one the button
            // only ever reports the state it is already in. Every other stream is showing its
            // picture here, because full screen is never sound-only — so the button is only ever
            // one way round.
            audioOnly = audioOnlyMedia,
            // Sound only is a way of leaving the picture, so it leaves the full screen with it —
            // otherwise the user is staring at a black rectangle they asked to stop drawing. What it
            // leaves behind is the docked bar, there being no picture to float.
            onAudioOnly = {
                if (!audioOnlyMedia) {
                    tuner.setAudioOnly(true)
                    onExit()
                }
            },
            favorite = favoriteId != null && favoriteId in favoriteIds,
            onToggleFavorite = {
                val type = favoriteType ?: return@PlayerControls
                val id = favoriteId ?: return@PlayerControls
                scope.launch { actions.toggleFavorite(type, id) }
            },
            // Only a live channel whose provider keeps an archive has anything to go back into.
            onCatchup = if (catchup != null) ({ sheet = PlayerSheet.CATCHUP }) else null,
            onPreviousChannel = if (isLive && previousChannel != null) tuner::tunePrevious else null,
            // The previous/next channel of the same category, wrapping at both ends. Offered only
            // with a list worth stepping through — a lone channel has nowhere to go.
            onChannelPrevious = if (isLive && siblings.size >= 2) ({ tuner.step(-1) }) else null,
            onChannelNext = if (isLive && siblings.size >= 2) ({ tuner.step(1) }) else null,
            // Live channels only, and only once Multiview is switched on. The channel on screen
            // becomes tile 1 and the grid takes over from this player.
            onMultiview = if (multiviewEnabled && isLive && channel != null) {
                {
                    // The fullscreen stream goes first: tile 1 opens its own engine, and a playlist
                    // that allows two streams would otherwise be asked for three.
                    val current = channel
                    // BOTH engines. Live plays on the ExoPlayer engine whenever that is the
                    // chosen engine, and stopping only mpv left that stream running behind the grid —
                    // audible, and holding one of the provider's connections, while a tile played the
                    // same or another channel over the top of it. Two sounds at once.
                    tuner.releaseForMultiview()
                    player.stop()
                    tuner.exoEngine.stop()
                    val grid = tv.own.owntv.mobile.ui.screens.multiview.MobileMultiviewState(
                        pool = enginePool,
                        registry = streamRegistry,
                        tuner = tuner,
                        scope = scope,
                        maxTiles = multiviewTiles,
                    )
                    current?.let { grid.fill(0, it) }
                    multiview = grid
                }
            } else {
                null
            },
            onReport = {
                val meta = activeEngine.currentMeta.value
                scope.launch {
                    val snapshot = activeEngine.streamInfo().joinToString("\n") { row ->
                        "  ${res.getString(row.label.titleRes)}: ${row.value.displayText(res)}"
                    }
                    PlaybackErrorLog.report(
                        context = context,
                        engine = player.engineChip.value ?: "?",
                        live = isLive,
                        title = meta.title,
                        snapshot = snapshot,
                    )
                }
                // Acknowledged at once: the user pressed a button, and the gathering takes a moment.
                toast = reportSaved
            },
            onToast = { toast = it },
            gestureScrubMs = scrubFraction?.takeIf { duration > 0 }?.let { (it * duration).toLong() },
            // Report is offered only while Info is open, the television's rule on both apps.
            infoOpen = sheet == PlayerSheet.INFO,
            // Live channels only, and only once the setting is on. Null hides the button.
            onRecordThis = if (recordWatchingEnabled && isLive && channel != null) {
                { tuner.togglePlayerRecording() }
            } else {
                null
            },
            recordingThis = playerRecording != null,
            matchLine = matchSession?.takeIf { sportsConfig.scoreInInfoBar }?.let { session ->
                { tv.own.owntv.mobile.ui.screens.sports.MatchScoreLine(sportsPlayback, session.match, sportsConfig.spoilerFree) }
            },
            onOtherChannels = matchSession?.takeIf { it.options.size > 1 }?.let { { otherChannels = true } },
            onSources = channel?.takeIf { isLive }?.let { { showSources = true } },
            onLock = {
                locked = true
                sheet = null
                showSources = false
                otherChannels = false
                controlsVisible = false
                sidePanelOpen = false
                // Shown once at the start, so the way out is seen before it is needed.
                showUnlock()
            },
        )
        // Custom 버전24: the loading poster — the same big 2:3 card as the left list's preview
        // poster — centred where the `||` capsule is, so while loading it covers the capsule. Drawn
        // after [PlayerControls] (that is what lets it cover the capsule) and it fades out with
        // `posterShowing = false` the moment the hold ends, handing the pause button straight back.
        if (posterShowing && posterUrl != null && !hideLoaderPoster) {
            PlayerPosterLoader(
                posterUrl = posterUrl,
                title = posterTitle,
                startInset = controlsStartInset,
                layoutMetrics = layoutMetrics,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = posterAlpha.value },
            )
        }
        // Custom 버전06: the left list panel — live channels, a show's episodes, a film's category
        // list — drawn over the picture with the controls on a tap.
        if (sidePanelVisible) {
            PlayerSideListPanel(
                channel = channel,
                film = film,
                liveChannels = siblings,
                onTouch = { sidePanelTouchHeld.value = it },
                onInteraction = { sidePanelInteraction.intValue++ },
                onPreview = { sidePreview = it },
                // Custom 버전22: the list's 🔍 — ends playback and opens Search.
                onSearch = stopAndSearch,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 10.dp, top = 10.dp, bottom = 10.dp)
                    .width(sidePanelWidth)
                    .fillMaxHeight(),
            )
            // Custom 버전15: the highlighted item's poster floats right beside the list, clear of the
            // top and bottom control bars; tapping it starts that item.
            val preview = sidePreview
            if (preview != null) {
                // Custom 버전19: on a phone the preview card is smaller and sits higher, so it never
                // covers the play/pause capsule, the seek bar or the bottom buttons.
                // Custom 버전20: on a phone held sideways the top dock is short (~63 dp) and the
                // bottom seek dock starts ~225 dp down, so the card keeps a 68 dp top margin and
                // is a little smaller (92 dp wide -> 138 dp tall): it fits in the space between the
                // two docks and no longer covers the top dock's < button or the bottom dock.
                val phonePreview = LocalPhoneUi.current
                val sidewaysPreview = phonePreview &&
                    LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
                val previewWidth = if (phonePreview) {
                    if (sidewaysPreview) (sidePanelWidth * 0.36f).coerceIn(84.dp, 96.dp)
                    else (sidePanelWidth * 0.46f).coerceIn(90.dp, 132.dp)
                } else {
                    (sidePanelWidth * 0.62f).coerceIn(120.dp, 190.dp)
                }
                // Custom 버전22: dead centre of the band between the top dock's bottom edge and the
                // bottom dock's top edge — the real, measured docks ([PlayerLayoutMetrics]), so the
                // card clears both the top dock (its `<` button included) and the bottom seek dock.
                // Unmeasured (first frame) keeps the old dp paddings.
                val previewHeight = previewWidth * 1.5f
                val previewDensity = LocalDensity.current
                val previewTop = run {
                    val topPx = layoutMetrics.topDockBottomPx
                    val bottomPx = layoutMetrics.bottomDockTopPx
                    if (topPx <= 0 || bottomPx <= topPx) return@run null
                    val bandTop = with(previewDensity) { topPx.toDp() }
                    val bandBottom = with(previewDensity) { bottomPx.toDp() }
                    val gap = 4.dp
                    val centred = (bandTop + bandBottom) / 2 - previewHeight / 2
                    val lowest = (bandBottom - previewHeight - gap).coerceAtLeast(bandTop + gap)
                    centred.coerceIn(bandTop + gap, lowest)
                }
                val previewPlacement = if (previewTop != null) {
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 10.dp + sidePanelWidth + 8.dp)
                        .offset(y = previewTop)
                } else {
                    Modifier
                        .align(Alignment.CenterStart)
                        .padding(
                            start = 10.dp + sidePanelWidth + 8.dp,
                            top = if (phonePreview) (if (sidewaysPreview) 68.dp else 58.dp) else 72.dp,
                            bottom = if (phonePreview) (if (sidewaysPreview) 122.dp else 150.dp) else 132.dp,
                        )
                }
                SidePreviewCard(
                    preview = preview,
                    onPlay = {
                        sidePreview = null
                        scope.launch {
                            sidePanelInteraction.intValue++
                            when (preview.kind) {
                                MediaType.MOVIE -> vodTuner.playMovie(preview.itemId)
                                MediaType.EPISODE -> vodTuner.playEpisode(preview.itemId)
                                else -> Unit
                            }
                        }
                    },
                    modifier = previewPlacement
                        .width(previewWidth)
                        .aspectRatio(2f / 3f),
                )
            }
        }
        channel?.takeIf { showSources }?.let { playing ->
            SourcesSheet(
                load = { channelVersions.of(playing) },
                playingId = playing.id,
                onPick = { tuner.switchTo(it) },
                onDismiss = { showSources = false },
            )
        }
        if (otherChannels) {
            val session = matchSession
            if (session == null) otherChannels = false
            else tv.own.owntv.mobile.ui.screens.sports.OtherChannelsSheet(
                session = session,
                playingId = channel?.id,
                onSwitch = { tuner.switchTo(it); otherChannels = false },
                onDismiss = { otherChannels = false },
            )
        }

        // Independent of the controls, so it still appears after they have faded out on their own.
        if (showNextCard) {
            NextEpisodeCard(
                seconds = secondsToAdvance ?: 0,
                title = nextUpTitle.orEmpty(),
                onPlayNow = { autoNextDismissed = true; player.next() },
                onCancel = { autoNextDismissed = true; player.cancelAutoNext() },
                atCredits = upNext.coreAdvances,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .systemBarsPadding()
                    .padding(end = 16.dp, bottom = 96.dp),
            )
        }
        // The 3-second notice when the end credits are skipped automatically: a tap stays on them.
        if (showNextNotice) {
            PlayerToast(
                Modifier
                    .align(Alignment.BottomEnd)
                    .systemBarsPadding()
                    .padding(end = 16.dp, bottom = 96.dp)
                    .clickable { autoNextDismissed = true; player.cancelAutoNext() },
            ) {
                Text(
                    text = stringResource(R.string.content_action_next_episode),
                    style = MaterialTheme.typography.labelLarge,
                    color = LocalAccentOnVideo.current,
                )
                Text(
                    text = nextUpTitle.orEmpty(),
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.player_keep_credits_mobile),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                )
            }
        }
        // The skip button, where the next-episode card sits (the two never show together).
        activeSkip?.let { a ->
            if (showSkipPill) {
                androidx.compose.material3.Button(
                    onClick = { skip.skip() },
                    // Clear of the control dock's top edge, so the two never touch.
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .systemBarsPadding()
                        .padding(end = 16.dp, bottom = 140.dp),
                ) {
                    Text(
                        stringResource(
                            when (a.action) {
                                tv.own.owntv.player.SkipAction.SKIP_INTRO -> R.string.player_skip_intro
                                tv.own.owntv.player.SkipAction.SKIP_RECAP -> R.string.player_skip_recap
                                tv.own.owntv.player.SkipAction.SKIP_CREDITS -> R.string.player_skip_credits
                                tv.own.owntv.player.SkipAction.SKIP_PREVIEW -> R.string.player_skip_preview
                                tv.own.owntv.player.SkipAction.NEXT_EPISODE -> R.string.content_action_next_episode
                            },
                        ),
                    )
                }
            }
        }

        // The rotate button, in the corner across from the skip button and as clear of the dock.
        androidx.compose.animation.AnimatedVisibility(
            visible = rotateOffered && !locked && !inPip,
            enter = androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .systemBarsPadding()
                .padding(start = 16.dp, bottom = 140.dp),
        ) {
            TransportCapsule {
                CtrlButton(
                    icon = MobileIcons.ScreenRotation,
                    label = stringResource(R.string.player_rotate_screen),
                    onClick = {
                        turned = heldTurned == true
                        rotateOffered = false
                    },
                )
            }
        }

        toast?.let { message ->
            PlayerToast(
                Modifier
                    .align(Alignment.BottomCenter)
                    .systemBarsPadding()
                    .padding(bottom = 96.dp),
            ) {
                Text(message, style = MaterialTheme.typography.labelLarge, color = Color.White)
            }
        }

        GestureHud(hud.takeIf { !inPip })

        if (locked && unlockShown && !inPip) {
            PlayerToast(
                Modifier
                    .align(Alignment.TopCenter)
                    .systemBarsPadding()
                    .padding(top = 24.dp)
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = showUnlock,
                        onLongClick = {
                            tick()
                            locked = false
                            unlockShown = false
                            controlsVisible = true
                        },
                    ),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(MobileIcons.Lock, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.player_hold_to_unlock),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }

    // Multiview draws over the whole player, including the picture it grew out of, and owns its own
    // engines. The stream behind it was stopped when the grid opened.
    multiview?.let { grid ->
        tv.own.owntv.mobile.ui.screens.multiview.MultiviewScreen(
            state = grid,
            onPickChannel = { tile -> multiviewPickFor = tile },
            onFullscreen = { picked ->
                grid.releaseAll()
                multiview = null
                multiviewPickFor = null
                tuner.switchTo(picked)
            },
            onExit = {
                grid.releaseAll()
                multiview = null
                multiviewPickFor = null
                // Leaving the grid leaves *playback*, by design.
                //
                // It used to promote whichever tile had the sound to the single stream. In use that
                // is wrong twice over: a grid is put away by someone who has finished watching, and
                // being handed one of the tiles means a stream is still running and still costing a
                // connection when the user believes they closed everything.
                stopAndExit()
            },
            modifier = Modifier.fillMaxSize(),
        )
        // Filling a tile: categories first, then that category's channels. The player's own picker
        // starts at channels because it already has one playing; an empty tile has no such context,
        // and a flat list of every channel is tens of thousands of rows on a real playlist.
        multiviewPickFor?.let { tile ->
            if (multiviewCategory == null && multiviewCategories.isNotEmpty()) {
                // The Live screen's own category sheet, not a second one: it already has the search
                // field a list of hundreds of categories needs on a phone.
                CategoryPickerSheet(
                    labels = multiviewCategories.map { it.second },
                    selectedIndex = -1,
                    onSelect = { index ->
                        multiviewCategories.getOrNull(index)?.first?.let { catId ->
                            multiviewCategory = catId
                            scope.launch { multiviewChannels = tuner.channelsInCategoryForPicker(catId) }
                        }
                    },
                    // Backing out of the categories leaves the picker entirely.
                    onDismiss = { multiviewPickFor = null },
                    // Two steps: choosing a category opens its channels, it does not close the sheet.
                    dismissOnSelect = false,
                )
            } else {
                PlayerSheetHost(
                    sheet = PlayerSheet.CHANNELS,
                    player = activeEngine,
                    channels = multiviewChannels,
                brightness = brightness,
                onBrightness = { setBrightness(it) },
                    onPickChannel = { picked ->
                        grid.fill(tile, picked)
                        multiviewPickFor = null
                        multiviewCategory = null
                    },
                    onOpenSheet = {},
                    canAddSubtitles = false,
                    onPickLocalSubtitle = {},
                    onFindSubtitleInFolder = {},
                    onChangeSubtitleFolder = {},
                    onFolderSubtitleFailed = {},
                    onTuneToNumber = null,
                    catchup = null,
                    // Back goes UP to the categories, not out of the picker.
                    onDismiss = { multiviewCategory = null },
                )
            }
        }
    }

    // The channel button goes through the categories first, like Multiview's picker: the phone's
    // sheet used to open on one category's channels, so a channel in any *other* category — or any
    // other playlist — could not be reached from the player at all. The category the user is
    // watching is pre-selected, so the common case is still one tap.
    if (sheet == PlayerSheet.CHANNELS && !inPip && multiview == null && playerCategory == null) {
        LaunchedEffect(Unit) {
            if (!playerCategoriesLoaded) {
                playerCategories = tuner.liveCategoriesForPicker()
                playerCategoriesLoaded = true
            }
        }
    }
    // Composed only once the list exists. A sheet is handed to the host as a lambda and drawn there,
    // and the host went on drawing the lambda it was first given: opened while the categories were
    // still being read, it showed its search field and an empty list for ever — until a rotation
    // rebuilt everything. Waiting for the data costs one database read and cannot go stale.
    if (sheet == PlayerSheet.CHANNELS && !inPip && multiview == null && playerCategory == null &&
        playerCategoriesLoaded && playerCategories.isNotEmpty()
    ) {
        CategoryPickerSheet(
            labels = playerCategories.map { it.second },
            selectedIndex = playerCategories.indexOfFirst { it.first == channel?.categoryId?.let { id -> LiveKey.Folder(id) } },
            onSelect = { index ->
                playerCategories.getOrNull(index)?.first?.let { catId ->
                    playerCategory = catId
                    scope.launch { playerChannels = tuner.channelsInCategoryForPicker(catId) }
                }
            },
            onDismiss = { sheet = null },
            dismissOnSelect = false,
        )
    }

    sheet.takeIf { !inPip && multiview == null && (it != PlayerSheet.CHANNELS || playerCategory != null) }?.let { open ->
        PlayerSheetHost(
            sheet = open,
            player = sheetEngine,
            channels = if (open == PlayerSheet.CHANNELS) playerChannels else siblings,
            channelsTitle = playerCategories.firstOrNull { it.first == playerCategory }?.second,
            brightness = brightness,
            onBrightness = { setBrightness(it) },
            onPickChannel = { tuner.switchTo(it) },
            onOpenSheet = { sheet = it },
            // A live channel has nothing to match a subtitle against, and no file to hash.
            canAddSubtitles = film != null,
            onPickLocalSubtitle = { pickSubtitle.launch(arrayOf("*/*")) },
            onFindSubtitleInFolder = {
                if (subtitleFolder == null) { sheet = null; chooseSubtitleFolder.launch(null) } else sheet = PlayerSheet.SUBTITLE_FOLDER
            },
            onChangeSubtitleFolder = { sheet = null; chooseSubtitleFolder.launch(null) },
            onFolderSubtitleFailed = { toast = subtitleFailed },
            // A phone's answer to the remote's number keys — offered on the same setting that shows
            // the numbers at all.
            onTuneToNumber = if (showChannelNumbers) tuner::tuneByNumber else null,
            catchup = catchup,
            programmeEndMs = if (channel != null) nowNext?.now?.stopMs else null,
            // Back out of a channel list returns to the categories, not out of the player's sheets.
            onDismiss = { if (open == PlayerSheet.CHANNELS) playerCategory = null else sheet = null },
        )
    }
}

/** Whatever a double tap means here: the user's own skip step, or the live rewind step of archive. */
private fun skip(tuner: LiveTuner, isLive: Boolean, forward: Boolean) {
    if (isLive) {
        tuner.skipLive(forward)
    } else {
        val step = tuner.player.seekStepMs.value
        tuner.player.seekBy(if (forward) step else -step)
    }
}

@Composable
private fun ErrorPanel(failure: PlaybackFailure, info: ErrorInfo?, onRetry: () -> Unit) {
    val res = LocalResources.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        PlayerToast {
            Text(
                // Core owns the wording, so the phone and the television explain a failure alike.
                text = failure.describe { id, args -> res.getString(id, *args.toTypedArray()) },
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            // Plain reason, then the media it choked on, then the engine's own line. The last two are
            // what turns "it did not play" into a report somebody can act on without a cable and adb.
            info?.reason?.let {
                Text(
                    text = stringResource(it.messageRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            info?.spec?.let {
                Text(
                    text = it.displayText(),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.55f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            info?.raw?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = stringResource(R.string.player_raw_error, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            TextButton(onClick = onRetry) { Text(stringResource(R.string.common_retry)) }
        }
    }
}

/**
 * "Next episode in 8" — the automatic advance, with a way to take it now and a way to stop it.
 *
 * Bottom right, clear of the transport in the middle and of the tool bar along the bottom, so the two
 * buttons are reachable without the thumb crossing anything else that would react to it.
 */
@Composable
private fun NextEpisodeCard(
    seconds: Int,
    title: String,
    onPlayNow: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    /** At the start of the end credits, staying means watching them: "Watch credits" instead of Cancel. */
    atCredits: Boolean = false,
) {
    PlayerToast(modifier) {
        Text(
            text = stringResource(R.string.player_next_episode, seconds),
            style = MaterialTheme.typography.labelLarge,
            color = LocalAccentOnVideo.current,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row {
            TextButton(onClick = onPlayNow) { Text(stringResource(R.string.player_play_now)) }
            TextButton(onClick = onCancel) { Text(stringResource(if (atCredits) R.string.player_watch_credits else R.string.common_cancel)) }
        }
    }
}

/** The phone's current screen brightness as a 0–1 fraction, for the slider before the user picks one. */
private fun systemBrightness(context: Context): Float {
    val value = runCatching {
        AndroidSettings.System.getInt(context.contentResolver, AndroidSettings.System.SCREEN_BRIGHTNESS)
    }.getOrNull() ?: return 0.5f
    if (value <= 0) return 0.5f
    return (value / 255f).coerceIn(0.01f, 1f)
}

/**
 * The active engine as the player's sheets see it: a deliberate volume or mute change made in the
 * volume sheet is reported to [onUserVolume] so the last level can be remembered across videos.
 */
private class VolumeRememberingEngine(
    private val base: PlaybackEngine,
    private val onUserVolume: (Int) -> Unit,
) : PlaybackEngine by base {
    override fun adjustVolumeByUser(delta: Int) {
        base.adjustVolumeByUser(delta)
        onUserVolume(base.volume.value)
    }

    override fun toggleMute() {
        base.toggleMute()
        onUserVolume(base.volume.value)
    }
}

/** The leftovers of a gesture that has not yet added up to a whole step. */
/**
 * The volume swipe on the phone's media stream ([AudioManager.STREAM_MUSIC]): one step of the swipe
 * is one step of the system volume, and once that is at its maximum, [BOOST_STEPS] more steps raise
 * the player's own volume from 100 % to its 150 % ceiling. Coming down, the boost goes first.
 */
private class SystemVolumeSwipe(context: android.content.Context, private val engine: tv.own.owntv.player.PlaybackEngine) {
    private val audio = context.getSystemService(android.media.AudioManager::class.java)
    private val stream = android.media.AudioManager.STREAM_MUSIC
    private val max = audio.getStreamMaxVolume(stream).coerceAtLeast(1)
    val steps: Float get() = (max + BOOST_STEPS).toFloat()

    fun step(up: Boolean) {
        val level = audio.getStreamVolume(stream)
        val player = engine.volume.value
        if (up) {
            if (level < max) audio.setStreamVolume(stream, level + 1, 0)
            else if (player < MAX_PERCENT) engine.adjustVolumeByUser(minOf(BOOST_STEP_PERCENT, MAX_PERCENT - player))
        } else {
            if (player > FULL_PERCENT) engine.adjustVolumeByUser(-minOf(BOOST_STEP_PERCENT, player - FULL_PERCENT))
            else if (level > 0) audio.setStreamVolume(stream, level - 1, 0)
        }
    }

    /** What the readout shows: the boost while there is one, otherwise the phone's level. */
    fun percent(): Int {
        val player = engine.volume.value
        return if (player > FULL_PERCENT) player else audio.getStreamVolume(stream) * FULL_PERCENT / max
    }

    private companion object {
        const val FULL_PERCENT = 100
        const val MAX_PERCENT = 150
        const val BOOST_STEP_PERCENT = 10
        const val BOOST_STEPS = (MAX_PERCENT - FULL_PERCENT) / BOOST_STEP_PERCENT
    }
}

private class Carry {
    var scrub = 0f
    var volume = 0f
    var speedBefore = 1.0
    // Custom 버전24: the subtitle size the pinch started from (percent) and the last one shown.
    var subtitlePercent = 100f
    var subtitleShownPercent = 0
}

/** How long a live stall lasts before the player says it is reconnecting (the TV's value). */
private const val RECONNECT_NOTICE_AFTER_MS = 10_000L

/**
 * Custom 버전06: the 3-second controls auto-hide, reading its [held] and [tick] states inside its
 * own scope so the panel's pointer traffic never recomposes the player screen above it.
 */
@Composable
private fun ControlsAutoHide(
    active: Boolean,
    held: State<Boolean>,
    tick: State<Int>,
    onTimeout: () -> Unit,
) {
    val latest by rememberUpdatedState(onTimeout)
    LaunchedEffect(active, held.value, tick.value) {
        if (active && !held.value) {
            delay(CONTROLS_TIMEOUT_MS)
            latest()
        }
    }
}

/** Custom 버전06: the player's left list panel is released with its page too. */
@Composable
private fun ReleaseMultiviewOnDispose(multiview: tv.own.owntv.mobile.ui.screens.multiview.MobileMultiviewState?) {
    val latest by rememberUpdatedState(multiview)
    DisposableEffect(Unit) { onDispose { latest?.releaseAll() } }
}
