package tv.own.owntv.mobile.ui.player

import tv.own.owntv.mobile.ui.components.MobileIcons
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.mobile.R
import tv.own.owntv.core.player.PlayerControl
import tv.own.owntv.core.player.ControlCluster
import tv.own.owntv.mobile.cast.CastRouteButton
import tv.own.owntv.mobile.ui.components.ChannelLogoImage
import tv.own.owntv.mobile.ui.components.rememberClockTick
import tv.own.owntv.mobile.ui.theme.LocalAccentOnVideo
import tv.own.owntv.mobile.ui.theme.LocalMobileMotion
import tv.own.owntv.mobile.ui.theme.MobileDimens
import tv.own.owntv.mobile.ui.theme.SquircleShape
import tv.own.owntv.mobile.ui.stage.LocalPhoneUi
import tv.own.owntv.player.LiveProgramme
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.player.SleepTimer
import org.koin.compose.koinInject
import java.text.NumberFormat

/** The pickers the tool bar opens. Each one is a sheet; each one also has a gesture. */
enum class PlayerSheet {
    VOLUME, BRIGHTNESS, SUBTITLES, SUBTITLE_SEARCH, SUBTITLE_FOLDER, AUDIO, ASPECT, QUALITY, SPEED, INFO, CHANNELS, CATCHUP, SLEEP_TIMER,
}

/**
 * Custom 버전22: where the player's chrome actually sits (px, in the player's root box), written by
 * [PlayerControls] as it lays out, so the loading poster and the left list's preview card can be
 * placed against the real docks and the centre transport capsule instead of guessed dp constants.
 * `0` means "not measured yet" (first frame, or the controls were never shown).
 */
class PlayerLayoutMetrics {
    /** Bottom edge of the top title dock. */
    var topDockBottomPx by mutableIntStateOf(0)
    /** Top edge of the bottom seek/tools dock. */
    var bottomDockTopPx by mutableIntStateOf(0)
    /** Top edge of the centre play/pause transport capsule. */
    var capsuleTopPx by mutableIntStateOf(0)
}

/**
 * Everything drawn over the picture: the title dock, the transport capsule, the instrument and the
 * tools.
 *
 * It is one block that fades in and out together, so the picture is never half-covered, and every
 * control here is the visible twin of a gesture — the rule from the design is that no function is
 * reachable *only* by swiping.
 */
@Composable
fun PlayerControls(
    player: OwnTVPlayer,
    /**
     * The engine actually holding the stream, which on live is now either one.
     *
     * Everything the bar READS comes from here; `player` stays only for the two things that are mpv's
     * alone. Without this the HUD read a stopped mpv while ExoPlayer played: the title line said MPV
     * beside a button saying EXO, and the play/pause glyph showed "paused" over a moving picture.
     */
    engine: PlaybackEngine,
    title: String,
    subtitle: String?,
    logoUrl: String?,
    /** Custom 버전05: the film's or show's title logo from [tv.own.owntv.mobile.ui.screens.library.VodPlayback]. */
    titleLogoUrl: String? = null,
    /**
     * Custom 버전19: true while the loading poster fills the screen, so the top bar's small poster
     * beside `<` is not drawn as a second copy of the same picture.
     */
    hidePosterThumb: Boolean = false,
    visible: Boolean,
    isLive: Boolean,
    // Held as States, not values: both tick about once a second while an archive plays, and only
    // the clock, the Now/Next card and the live bar read them — values here would recompose this
    // whole column on every tick.
    offsetSec: State<Int?>,
    archiveWindowSec: Int,
    /** Now and Next for the channel playing, or null when its guide has nothing. */
    epg: EpgNowNext?,
    /** The wall-clock instant on screen while an archive plays; null at the live edge. */
    watchingWallMs: State<Long?>,
    /** The channel's guide window, as the live timeline's boundary ticks. */
    timelineProgrammes: List<LiveProgramme>,
    /** The provider's own number for the channel, or null when the user has numbers turned off. */
    channelNumber: Int?,
    modifier: Modifier = Modifier,
    /**
     * Custom 버전09: the room the left list panel takes (its width plus its margin). The chrome
     * lays itself out in what is left of the screen — the top bar's centred logo and its right-hand
     * controls, the centre transport and the bottom bar stay inside the remaining width instead of
     * being pushed past the right edge while the panel is open.
     */
    startInset: Dp = 0.dp,
    /**
     * Whether live is playing on ExoPlayer right now. Ignored off live.
     *
     * The engine button used to be hidden on live, and the comment beside it said why: the phone had
     * only mpv, so there was nothing to swap to. Now there is.
     */
    liveOnExo: Boolean = false,
    /**
     * Flip the live channel between ExoPlayer and mpv, remembering the choice for that channel —
     * the television's "compatibility mode". Null hides the button, which is what a replay, a rewind
     * and a protected channel all want.
     */
    onToggleLiveEngine: (() -> Unit)? = null,
    onBack: () -> Unit,
    /** Custom 버전22: the `홈` tool — ends playback and goes straight to the Home screen. */
    onHome: () -> Unit = onBack,
    /** Custom 버전22: the measured chrome bounds, so the loading poster / preview card can clear it. */
    layoutMetrics: PlayerLayoutMetrics = remember { PlayerLayoutMetrics() },
    onGoLive: () -> Unit,
    onScrubLive: (deltaSec: Int) -> Unit,
    /** The saved copy's holes, for the live bar. */
    liveGaps: () -> List<LongRange> = { emptyList() },
    /** One Live-rewind-step back (false) or forward (true); null on a channel that cannot be rewound. */
    onSkipLive: ((forward: Boolean) -> Unit)? = null,
    onOpenSheet: (PlayerSheet) -> Unit,
    /** Shrink into the app's own mini player, still playing. */
    onMini: () -> Unit,
    audioOnly: Boolean,
    onAudioOnly: () -> Unit,
    /** Whether what is playing is one of this profile's favourites. */
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    /** Opens "Go back to…", or null when this channel's provider keeps no archive. */
    onCatchup: (() -> Unit)?,
    /** Back to the channel watched before this one; null hides the button. */
    onPreviousChannel: (() -> Unit)? = null,
    /**
     * Step to the previous/next channel of the same category, wrapping at both ends; null
     * hides the button. Distinct from [onPreviousChannel], which returns to the channel
     * watched before this one rather than moving within the list.
     */
    onChannelPrevious: (() -> Unit)? = null,
    onChannelNext: (() -> Unit)? = null,
    // Live only, and only once Multiview is switched on in Settings. Null hides the button.
    onMultiview: (() -> Unit)? = null,
    /** Files a diagnostic report about the stream on screen. */
    onReport: () -> Unit,
    /** Flashes a line over the picture — what the engine toggle uses to name what it switched to. */
    onToast: (String) -> Unit,
    /** The screen-wide scrub gesture's running total, in media milliseconds, while it is happening. */
    gestureScrubMs: Long?,
    /** Whether the Info sheet is open — Report is offered only while it is. */
    infoOpen: Boolean = false,
    // Live only, and only once "Record what I'm watching" is switched on. Null hides it.
    onRecordThis: (() -> Unit)? = null,
    recordingThis: Boolean = false,
    /** Sports Hub: the match's score under the channel name, only for a channel started from a match. */
    matchLine: (@Composable () -> Unit)? = null,
    /** Sports Hub: the other channels showing that match; null hides the button. */
    onOtherChannels: (() -> Unit)? = null,
    /** Live only: the channel's other versions (Sources); null hides the button. */
    onSources: (() -> Unit)? = null,
    /** Locks the screen against touches until the unlock pill is held. */
    onLock: () -> Unit,
) {
    // Derived, so the ticking archive state above moves only its readers: the edge is crossed
    // rarely, and the clock's null-ness only on entering/leaving the archive.
    val behindLive by remember { derivedStateOf { (offsetSec.value ?: 0) > 1 } }
    val showClock by remember { derivedStateOf { isLive || watchingWallMs.value != null } }
    // The app's own effects spring, not Material's default: with animations off it snaps, so the
    // chrome is simply there or not there.
    val fade = LocalMobileMotion.current.fast<Float>()
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(fade),
        exit = fadeOut(fade),
        modifier = modifier,
    ) {
        Box(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    // Custom 버전22: tell the loading poster where this dock ends so it never lands here.
                    .onGloballyPositioned { coords ->
                        layoutMetrics.topDockBottomPx = (coords.positionInParent().y + coords.size.height).toInt()
                    }
                    .fillMaxWidth()
                    // Custom 버전09: laid out in the room left of the left list panel.
                    .padding(start = startInset)
                    .background(TopScrim)
                    .systemBarsPadding()
                    .padding(horizontal = MobileDimens.GapSmall, vertical = MobileDimens.GapTiny),
            ) {
                PlayerDock {
                    TopRow(
                        player = engine,
                        title = title,
                        subtitle = subtitle,
                        logoUrl = logoUrl,
                        titleLogoUrl = titleLogoUrl,
                        channelNumber = channelNumber,
                        isLive = isLive,
                        showClock = showClock,
                        watchingWallMs = watchingWallMs,
                        onBack = onBack,
                        onLock = onLock,
                        matchLine = matchLine,
                        hidePosterThumb = hidePosterThumb,
                    )
                    // Under the identity rather than beside it: the guide line is the longest text on
                    // the dock, and a phone has no width to spare on the row the title is already in.
                    MobileNowNextCard(
                        epg = epg,
                        atMs = watchingWallMs,
                        modifier = Modifier.padding(top = MobileDimens.GapTiny),
                    )
                }
            }

            TransportRow(
                player = engine,
                isLive = isLive,
                onSkipLive = onSkipLive,
                // Forward only while behind live, as on the television: at the edge there is nothing ahead.
                behindLive = behindLive,
                onChannelPrevious = onChannelPrevious,
                onChannelNext = onChannelNext,
                // Custom 버전09: padded on the start so its centre is the centre of what is left.
                // Custom 버전22: report the capsule's top edge for the loading poster above it.
                modifier = Modifier
                    .align(Alignment.Center)
                    .onGloballyPositioned { coords ->
                        layoutMetrics.capsuleTopPx = coords.positionInParent().y.toInt()
                    }
                    .padding(start = startInset),
            )

            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    // Custom 버전22: the bottom dock's top edge, for the preview card's centring.
                    .onGloballyPositioned { coords ->
                        layoutMetrics.bottomDockTopPx = coords.positionInParent().y.toInt()
                    }
                    .fillMaxWidth()
                    // Custom 버전09: laid out in the room left of the left list panel.
                    .padding(start = startInset)
                    .background(BottomScrim)
                    .systemBarsPadding()
                    .padding(horizontal = MobileDimens.GapSmall, vertical = MobileDimens.GapTiny),
            ) {
                PlayerDock {
                    if (isLive) {
                        LiveBar(
                            offsetSec = offsetSec,
                            archiveWindowSec = archiveWindowSec,
                            programmes = timelineProgrammes,
                            onScrubLive = onScrubLive,
                            gaps = liveGaps,
                        )
                    } else {
                        SeekBar(player, gestureScrubMs)
                    }
                    ToolBar(
                        onBack = onBack,
                        onHome = onHome,
                        onOpenSheet = onOpenSheet,
                    )
                }
            }
        }
    }
}

@Composable
private fun TopRow(
    player: PlaybackEngine,
    title: String,
    subtitle: String?,
    logoUrl: String?,
    titleLogoUrl: String?,
    channelNumber: Int?,
    isLive: Boolean,
    showClock: Boolean,
    watchingWallMs: State<Long?>,
    onBack: () -> Unit,
    onLock: () -> Unit,
    matchLine: (@Composable () -> Unit)? = null,
    hidePosterThumb: Boolean = false,
) {
    val meta by player.currentMeta.collectAsStateWithLifecycle()
    // Films and series: the title art at the top centre, once it has arrived and loaded. Drawn as it
    // is — this bar is always over the picture, so white lettering always shows. Custom 버전05: the
    // logo comes from the playing item's logoUrl or, failing that, the player's metadata; with no
    // logo (or one that fails to load) the plain Korean title is shown instead.
    val titleArt = if (isLive) {
        null
    } else {
        meta.titleLogoUrl?.takeIf { it.isNotBlank() } ?: titleLogoUrl?.takeIf { it.isNotBlank() }
    }
    var titleArtFailed by remember(titleArt) { mutableStateOf(false) }
    // Custom 버전03: the title sits centred at the top of the player instead of left-aligned.
    // On a wide (landscape tablet) bar the title is centred on the whole dock, with the back/logo
    // and the clock/lock/cast controls layered at the two ends; narrower bars put it centred in the
    // room left between those controls.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 640.dp) {
            // Custom 버전06: matchParentSize so the VOD poster can fill the bar's existing height
            // (the title's), without making the bar any taller.
            Row(
                Modifier.matchParentSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                    Icon(MobileIcons.ArrowBack, stringResource(R.string.common_back), tint = Color.White, modifier = Modifier.size(22.dp))
                }
                // Custom 버전06: live TV keeps only the back icon on the left — the channel logo
                // moved to the centre beside the channel name (see TopTitle). VOD keeps its poster
                // thumbnail here, grown to the bar's height.
                if (!isLive && !hidePosterThumb) {
                    if (!logoUrl.isNullOrBlank()) {
                        PosterThumb(
                            url = logoUrl,
                            title = title,
                            modifier = Modifier.fillMaxHeight().padding(vertical = 1.dp)
                                .aspectRatio(2f / 3f, matchHeightConstraintsFirst = true),
                        )
                    } else {
                        ChannelLogo(logoUrl = null, title = title, number = channelNumber)
                    }
                }
            }
            TopTitle(
                title = title,
                titleArt = titleArt,
                titleArtFailed = titleArtFailed,
                onTitleArtFailed = { titleArtFailed = true },
                subtitle = subtitle,
                matchLine = matchLine,
                live = isLive,
                liveLogoUrl = logoUrl,
                textAlign = TextAlign.Center,
                centered = true,
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(horizontal = 190.dp),
            )
            Row(
                Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TopRightControls(showClock = showClock, watchingWallMs = watchingWallMs, onLock = onLock)
            }
        } else {
            // Custom 버전19: the poster beside `<` no longer feeds the row's height through
            // IntrinsicSize.Min. AsyncImage's intrinsic height is the loaded poster's own (hundreds of
            // dp): on a portrait phone — or a phone sideways at a large UI zoom, where the bar is
            // narrower than 640 dp — the row grew to a huge poster card over the whole player (the
            // second poster over the loading card, covering the right-hand icons). The poster now has
            // a fixed height like a thumbnail, so the bar is always the title's own height.
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                    Icon(MobileIcons.ArrowBack, stringResource(R.string.common_back), tint = Color.White, modifier = Modifier.size(22.dp))
                }
                // Custom 버전06: live TV — back icon only on the left; the logo sits with the name.
                if (!isLive && !hidePosterThumb) {
                    if (!logoUrl.isNullOrBlank()) {
                        PosterThumb(
                            url = logoUrl,
                            title = title,
                            modifier = Modifier.height(36.dp).padding(vertical = 1.dp)
                                .aspectRatio(2f / 3f, matchHeightConstraintsFirst = true),
                        )
                    } else {
                        ChannelLogo(logoUrl = null, title = title, number = channelNumber)
                    }
                }
                TopTitle(
                    title = title,
                    titleArt = titleArt,
                    titleArtFailed = titleArtFailed,
                    onTitleArtFailed = { titleArtFailed = true },
                    subtitle = subtitle,
                    matchLine = matchLine,
                    live = isLive,
                    liveLogoUrl = logoUrl,
                    textAlign = TextAlign.Center,
                    centered = true,
                    modifier = Modifier.weight(1f).padding(horizontal = MobileDimens.GapSmall),
                )
                TopRightControls(showClock = showClock, watchingWallMs = watchingWallMs, onLock = onLock)
            }
        }
    }
}

/**
 * Custom 버전06: the film's or show's poster beside `<`, fitted inside the top bar's existing height
 * (a 2:3 box as tall as the bar, `ContentScale.Fit`, rounded corners like the old logo plate).
 */
@Composable
private fun PosterThumb(url: String, title: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(SquircleShape(10.dp))
            .background(Color.Black.copy(alpha = 0.30f)),
    ) {
        AsyncImage(
            model = url,
            contentDescription = title,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** Clock, lock and cast at the right end of the title dock. */
@Composable
private fun TopRightControls(showClock: Boolean, watchingWallMs: State<Long?>, onLock: () -> Unit) {    if (showClock) {
        MobilePlayerClock(
            watchingMs = watchingWallMs,
            modifier = Modifier.padding(horizontal = MobileDimens.GapTiny),
        )
    }
    IconButton(onClick = onLock, modifier = Modifier.size(40.dp)) {
        Icon(MobileIcons.Lock, stringResource(R.string.player_lock_screen), tint = Color.White, modifier = Modifier.size(22.dp))
    }
    // Always light: this one sits over the picture, and the picture is never a light surface.
    // It shows itself only when a receiver is actually within reach — the SDK's own behaviour,
    // and the reason the bar does not carry a permanently dead button.
    CastRouteButton(light = true)
}

/**
 * The title (or its title art) at the top centre of the dock.
 *
 * Custom 버전03: left-aligned before; the text is centred and carries a faint shadow so the
 * brighter lettering stays legible over the now much lighter dock and scrim.
 *
 * Custom 버전05: the technical line (`mpv · 1080p`, `EXO · 1080p`) is gone. When the title logo
 * is present and loads, it is drawn centred with the Korean title (and the episode label for a
 * series) small and subtle right underneath it; with no logo or a failed load, the plain text
 * title is shown cleanly.
 */
@Composable
private fun TopTitle(
    title: String,
    titleArt: String?,
    titleArtFailed: Boolean,
    onTitleArtFailed: () -> Unit,
    subtitle: String?,
    matchLine: (@Composable () -> Unit)?,
    textAlign: TextAlign,
    centered: Boolean,
    modifier: Modifier = Modifier,
    /** Custom 버전06: live TV — the channel logo beside the channel name, both centred. */
    live: Boolean = false,
    liveLogoUrl: String? = null,
) {
    val titleShadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1f), blurRadius = 4f)
    val separator = stringResource(R.string.player_metadata_separator)
    Column(modifier, horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        if (live) {
            // Custom 버전15: the channel logo stands alone at the centre of the top bar, as large
            // as the bar allows — the redundant white channel name beside it is gone. Only a channel
            // with no logo URL, or one whose logo fails to load (TopBarChannelLogo's fallback),
            // shows the white name text.
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (!liveLogoUrl.isNullOrBlank()) {
                    TopBarChannelLogo(url = liveLogoUrl, title = title)
                } else {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(shadow = titleShadow),
                        color = Color.White,
                        textAlign = textAlign,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else if (titleArt != null && !titleArtFailed) {
            // The title logo, up to 34 dp tall, fitted and centred in the top bar.
            AsyncImage(
                model = titleArt,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                alignment = Alignment.Center,
                onState = { if (it is AsyncImagePainter.State.Error) onTitleArtFailed() },
                modifier = Modifier.fillMaxWidth().height(34.dp),
            )
            // The Korean title (film.title; for an episode the show and its episode label) in
            // small subtle text right under the logo.
            val caption = listOfNotNull(
                title.takeIf { it.isNotBlank() },
                subtitle?.takeIf { it.isNotBlank() },
            ).joinToString(separator)
            if (caption.isNotEmpty()) {
                Text(
                    text = caption,
                    style = MaterialTheme.typography.bodySmall.copy(shadow = titleShadow),
                    color = OnVideo,
                    textAlign = textAlign,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                )
            }
        } else {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(shadow = titleShadow),
                color = Color.White,
                textAlign = textAlign,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            // Only the episode label stays; the engine / resolution line is gone (Custom 버전05).
            subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall.copy(shadow = titleShadow),
                    color = OnVideo,
                    textAlign = textAlign,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        matchLine?.invoke()
    }
}

/**
 * Custom 버전15: the live channel logo stands alone and large in the top bar — the bar is 64 dp
 * tall and the logo may use up to 260 dp of width (ContentScale.Fit), so a wide mark such as SBS is
 * drawn full-height instead of shrinking inside a small 1.55:1 plate. The white channel name is
 * shown only as the fallback when the logo has no usable URL or fails to load.
 */
private val TopBarLogoHeight = 64.dp
private val TopBarLogoMaxWidth = 260.dp

@Composable
private fun TopBarChannelLogo(url: String, title: String) {
    Box(
        Modifier
            .widthIn(max = TopBarLogoMaxWidth)
            .fillMaxWidth()
            .height(TopBarLogoHeight)
            .padding(vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        ChannelLogoImage(
            url = url,
            contentScale = ContentScale.Fit,
            fallback = {
                // Reached only when the logo URL cannot be loaded: the channel name in white.
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun TransportRow(
    player: PlaybackEngine,
    isLive: Boolean,
    onSkipLive: ((forward: Boolean) -> Unit)?,
    behindLive: Boolean,
    modifier: Modifier = Modifier,
    /** Step within the channel list; null hides the button (live only). */
    onChannelPrevious: (() -> Unit)? = null,
    onChannelNext: (() -> Unit)? = null,
) {
    val playing by player.isPlaying.collectAsStateWithLifecycle()
    val step by player.seekStepMs.collectAsStateWithLifecycle()
    // Whether there is an episode either side of this one. The engine answers "no" for a film and for
    // live, so the two buttons appear only where they mean something.
    val nav by player.nav.collectAsStateWithLifecycle()
    TransportCapsule(modifier) {
        // The phone used to reach the next episode only through the card that appears in the last
        // thirty seconds — so skipping the end credits meant leaving the player, finding the series
        // and picking the episode. The television has had both of these beside play all along.
        if (nav.hasPrev) {
            RoundControl(MobileIcons.SkipPrevious, R.string.settings_remote_button_previous) {
                player.previous()
            }
        }
        // Live: the previous/next channel of the same category at the capsule's outer ends, so a
        // thumb can zap without opening the channel list. Hidden with a single-channel list.
        if (isLive && onChannelPrevious != null) {
            RoundControl(MobileIcons.SkipPrevious, R.string.player_previous_channel_in_list) {
                onChannelPrevious()
            }
        }
        if (!isLive) {
            RoundControl(MobileIcons.FastRewind, R.string.player_skip_back) { player.seekBy(-step) }
        } else if (onSkipLive != null) {
            // Live, on a channel that can be rewound (catch-up, or its saved copy): the television's buttons.
            RoundControl(MobileIcons.FastRewind, R.string.player_skip_back) { onSkipLive(false) }
        }
        RoundControl(
            icon = if (playing) MobileIcons.Pause else MobileIcons.PlayArrow,
            labelRes = R.string.settings_remote_action_play_pause,
            size = 54.dp,
            onClick = { player.togglePlayPause() },
        )
        if (!isLive) {
            RoundControl(MobileIcons.FastForward, R.string.player_skip_forward) { player.seekBy(step) }
        } else if (onSkipLive != null && behindLive) {
            RoundControl(MobileIcons.FastForward, R.string.player_skip_forward) { onSkipLive(true) }
        }
        if (nav.hasNext) {
            RoundControl(MobileIcons.SkipNext, R.string.settings_remote_button_next) { player.next() }
        }
        if (isLive && onChannelNext != null) {
            RoundControl(MobileIcons.SkipNext, R.string.player_next_channel_in_list) { onChannelNext() }
        }
    }
}

@Composable
private fun RoundControl(
    icon: ImageVector,
    labelRes: Int,
    // Custom 버전05: 40 dp (was 48), so the centre transport pill is compact and sleek while still
    // comfortable to tap; the play button is 54 dp (was 68).
    // Custom 버전24: on a phone (LocalPhoneUi) these are 0.8× — 32 dp and 43 dp with a thinner glyph
    // — so the centre capsule is slimmer; the tablet keeps the 40 / 54 dp it had.
    size: Dp = 40.dp,
    onClick: () -> Unit,
) {
    val phone = LocalPhoneUi.current
    val side = if (phone) size * 0.8f else size
    val glyph = if (phone) side * 0.54f else side / 2
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(side).clip(SquircleShape(side / 2)),
    ) {
        Icon(icon, stringResource(labelRes), tint = Color.White, modifier = Modifier.size(glyph))
    }
}

/**
 * Position, duration and the scrubber, for anything with an end: a film, an episode, a replay.
 *
 * The bar is dragged either directly or by the screen-wide horizontal gesture, and both show the same
 * bubble in the same place — [gestureDeltaMs] is the gesture's running total, still unapplied.
 */
@Composable
private fun SeekBar(player: OwnTVPlayer, gestureDeltaMs: Long?) {
    val position by player.position.collectAsStateWithLifecycle()
    val duration by player.duration.collectAsStateWithLifecycle()
    val buffered by player.bufferedMs.collectAsStateWithLifecycle()
    if (duration <= 0) return
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val playedFraction = (position.toFloat() / duration).coerceIn(0f, 1f)
    val gestureFraction = gestureDeltaMs?.let {
        ((position + it).toFloat() / duration).coerceIn(0f, 1f)
    }
    val fraction = dragValue.takeIf { dragging } ?: gestureFraction ?: playedFraction
    val bufferedFraction = (buffered.toFloat() / duration).coerceIn(fraction, 1f)
    val targetMs = (fraction * duration).toLong()
    // Never the theme accent: over a picture the light theme's accent is a dark tone on a dark scene.
    val accent = LocalAccentOnVideo.current

    Row(verticalAlignment = Alignment.CenterVertically) {
        TimeCap(formatTimestamp(targetMs), Alignment.Start)
        MobileSeekBar(
            fraction = fraction,
            bufferedFraction = bufferedFraction,
            dragging = dragging || gestureDeltaMs != null,
            accent = accent,
            // While the value is moving, say where it will land and by how much.
            bubbleTargetMs = targetMs.takeIf { dragging || gestureDeltaMs != null },
            bubbleDeltaMs = gestureDeltaMs ?: (targetMs - position).takeIf { dragging },
            onSeekTo = { player.seekBy((it * duration).toLong() - player.position.value) },
            onDrag = { dragging = true; dragValue = it },
            onDragEnd = {
                dragging = false
                player.seekBy((dragValue * duration).toLong() - player.position.value)
            },
            modifier = Modifier.weight(1f).padding(horizontal = MobileDimens.GapSmall),
        )
        TimeCap(stringResource(R.string.player_time_remaining, formatTimestamp(duration - targetMs)), Alignment.End)
    }
}

/**
 * The live edge, and how far back from it the picture is.
 *
 * The timeline is programme-aware: it spans the last two hours up to now, marks where each programme
 * began, and names the one under the finger. A channel whose provider keeps no archive has nothing
 * to drag into, so it gets the badge alone rather than a bar that refuses to move.
 */
@Composable
private fun LiveBar(
    offsetSec: State<Int?>,
    archiveWindowSec: Int,
    programmes: List<LiveProgramme>,
    onScrubLive: (Int) -> Unit,
    gaps: () -> List<LongRange>,
) {
    val liveEdgeMs by rememberClockTick()
    // Read once here: this bar already ticks on its own clock, so the archive tick costs it
    // nothing extra, and nobody above has to hear about it.
    val offset = offsetSec.value
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (archiveWindowSec > 0) {
            MobileLiveTimeline(
                offsetSec = offset ?: 0,
                programmes = programmes,
                // Now, and it keeps being now. Read once per composition this stood still, so a
                // player left open drew its programme ticks against the moment the controls last
                // appeared rather than against the live edge.
                liveEdgeMs = liveEdgeMs,
                accent = LocalAccentOnVideo.current,
                onScrub = onScrubLive,
                modifier = Modifier.weight(1f).padding(end = MobileDimens.GapSmall),
                gaps = gaps,
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        LiveStateBadge(offset)
    }
}

/**
 * Custom 버전13: the player's bottom tools are just the large buttons, in this fixed order —
 * subtitles (CC), the audio track (drawn with the volume glyph), the aspect ratio, and exit (the
 * window-back glyph alone, no word). Every other control the bar used to carry (volume, brightness,
 * speed, favourite, engine, mini player, audio-only, sleep timer, info, catch-up, recording,
 * multiview, sources, previous channel, report) is gone from the bottom bar at the owner's request
 * ("플레이어 아래창 아이콘 몇개빼자 … 자막-오디오 트랙-화면비-나가기 순이야 아이콘 크기좀 키우고
 * 나가기는 아이콘만 쓰자"); the transport row, the seek bar and the times stay untouched. The buttons
 * sit evenly across the dock, which keeps the left list panel's startInset padding from the shell.
 * Custom 버전22: a `홈` house glyph joins at the far left — `홈 | 자막 | 오디오 | 화면비 | 나가기`
 * (five, same 48 dp box, 28 dp glyph and colour as the rest). It ends playback cleanly and wipes
 * the back stack to land straight on Home.
 */
@Composable
private fun ToolBar(
    onBack: () -> Unit,
    onHome: () -> Unit,
    onOpenSheet: (PlayerSheet) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Custom 버전22: 홈 — stop playback and go straight to the Home screen.
        PlayerBarButton(
            icon = MobileIcons.Home,
            label = stringResource(R.string.common_nav_home),
            onClick = onHome,
        )
        // Custom 버전20: the leftmost tool is a Korean `자막` text button (as on TV버전05) instead
        // of the [CC] glyph — the same 48 dp box, height and colour as the three beside it.
        PlayerBarButton(
            text = stringResource(R.string.player_tool_subtitles),
            label = stringResource(R.string.player_tool_subtitles),
            onClick = { onOpenSheet(PlayerSheet.SUBTITLES) },
        )
        PlayerBarButton(
            icon = MobileIcons.VolumeUp,
            label = stringResource(R.string.player_tool_audio),
            onClick = { onOpenSheet(PlayerSheet.AUDIO) },
        )
        PlayerBarButton(
            icon = MobileIcons.AspectRatio,
            label = stringResource(R.string.player_tool_aspect),
            onClick = { onOpenSheet(PlayerSheet.ASPECT) },
        )
        PlayerBarButton(
            icon = MobileIcons.WindowBack,
            label = stringResource(R.string.player_exit_label),
            onClick = onBack,
        )
    }
}

/** The engine chip's own name for ExoPlayer, as the player publishes it. */
private const val EXO = "EXO"

/** "Normal" at 1x, "1.5x" otherwise — the same wording the television uses. */
@Composable
internal fun formatSpeed(speed: Double): String {
    if (speed == 1.0) return stringResource(R.string.player_speed_normal_short)
    val locale = LocalConfiguration.current.locales[0]
    val number = remember(speed, locale) {
        NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 2
        }.format(speed)
    }
    return stringResource(R.string.player_speed, number)
}

/** 0:42 / 23:45 / 1:23:45 — the app's one duration format, the same one the television uses. */
@Composable
fun formatTimestamp(ms: Long): String {
    val totalSec = ms.coerceAtLeast(0L) / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) {
        stringResource(R.string.common_timestamp_hours, h, m, s)
    } else {
        stringResource(R.string.common_timestamp_minutes, m, s)
    }
}
