package tv.own.owntv.mobile.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.ChannelLogoImage
import tv.own.owntv.mobile.ui.screens.library.VodPlayback
import tv.own.owntv.mobile.ui.screens.library.VodTuner
import tv.own.owntv.mobile.ui.screens.live.LiveTuner
import tv.own.owntv.mobile.ui.stage.stageFx
import tv.own.owntv.mobile.ui.stage.stageText
import tv.own.owntv.mobile.ui.theme.LocalAccentOnVideo

/**
 * Custom 버전13: an episode row's title often repeats the show's year, which the panel's header
 * already carries (`신의 구슬 (2026) 에피소드`) — drop a trailing year in parentheses from each row
 * (`신의 구슬 (2026)` → `신의 구슬`).
 */
private val TrailingYear = Regex("""\s*\((?:19|20)\d{2}\)\s*$""")

private fun String.withoutTrailingYear(): String = replace(TrailingYear, "").trim()

/**
 * Custom 버전06: the list that slides in on the left of the picture when it is tapped.
 *
 * Live TV lists the other channels of the folder (the same list Channel +/- steps through); an
 * episode lists the show's other episodes, season by season; a film lists the other films of its
 * category. The item playing carries the quiet pink–purple focus rim, and tapping another row
 * switches straight to it. Purely a viewer of the tuners: the playing state stays theirs.
 *
 * Custom 버전15: a two-tap list for films and episodes (a tap on another row only moves the mint
 * text + pink–purple rim highlight onto it — the video that was playing keeps playing; a second tap
 * on the highlighted row then switches to it; tapping the row that is already playing does nothing).
 * Live TV keeps the owner's preferred single-tap switch. The highlight starts on the playing item
 * every time the panel opens.
 */
@Composable
internal fun PlayerSideListPanel(
    channel: ChannelEntity?,
    film: VodPlayback?,
    liveChannels: List<ChannelEntity>,
    modifier: Modifier = Modifier,
    onTouch: (Boolean) -> Unit = {},
    onInteraction: () -> Unit = {},
    /** Custom 버전15: the poster preview for the highlighted (not yet playing) film/episode. */
    onPreview: (SidePreview?) -> Unit = {},
    tuner: LiveTuner = koinInject(),
    vodTuner: VodTuner = koinInject(),
) {
    val scope = rememberCoroutineScope()
    // Closing the side list also takes its poster preview away.
    DisposableEffect(Unit) { onDispose { onPreview(null) } }
    // Custom 버전15: the category header is its own pill above the list pane, with a small gap.
    Column(
        modifier
            // Every pointer event inside the panel — down, drag, up — counts as use: the shell's
            // 3-second auto-hide timer restarts on it and holds still while the finger is down.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.isEmpty()) continue
                        val down = event.changes.any { it.pressed }
                        onTouch(down)
                        onInteraction()
                    }
                }
            },
    ) {
        when {
            channel != null -> LiveSideBody(channel, liveChannels, tuner, scope)
            film != null && film.mediaType == MediaType.EPISODE -> EpisodeSideBody(film, vodTuner, scope, onInteraction, onPreview)
            film != null && film.mediaType == MediaType.MOVIE -> MovieSideBody(film, vodTuner, scope, onInteraction, onPreview)
        }
    }
}

/**
 * Custom 버전15: the header pill on top and, under a small gap, the scrolling list pane. The pane keeps
 * the colourless glass of the player's chrome (a little more solid so rows read over a bright scene).
 */
@Composable
private fun SidePanel(
    title: String,
    subtitle: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        SideHeaderPill(title, subtitle)
        Spacer(Modifier.height(8.dp))
        val shape = RoundedCornerShape(20.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(shape)
                .playerSidePane(shape)
                // Taps on the panel's empty space stay in the panel instead of reaching the picture,
                // where they would toggle the controls (and the panel with them) off.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(vertical = 8.dp),
            content = content,
        )
    }
}

/**
 * Custom 버전15: the floating category header pill — warm yellow, larger and centred, over the
 * player's glass with a thin yellow rim so it reads clearly over bright scenes.
 */
@Composable
private fun SideHeaderPill(title: String, subtitle: String? = null) {
    val headerColor = Color(0xFFFFD54F)
    val shape = RoundedCornerShape(999.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(shape)
            .playerSidePane(shape)
            .border(1.dp, headerColor.copy(alpha = 0.45f), shape)
            .padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            title,
            style = stageText(17.5f, 800).copy(textAlign = TextAlign.Center),
            color = headerColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        subtitle?.let {
            Text(
                it,
                style = stageText(14.5f, 700),
                color = headerColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

/**
 * Custom 버전15: the poster preview for the film or episode the first tap highlighted in the side
 * list. Tapping the card starts that item — the same as the second tap on its row.
 */
internal data class SidePreview(
    val kind: MediaType,
    val itemId: Long,
    val posterUrl: String?,
    val title: String,
)

/** The floating 2:3 poster card shown beside the side list, in the player's glass with a crisp rim. */
@Composable
internal fun SidePreviewCard(
    preview: SidePreview,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    val posterShape = RoundedCornerShape(13.dp)
    Box(
        modifier
            .clip(shape)
            .playerSidePane(shape)
            .border(1.dp, Color.White.copy(alpha = 0.30f), shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onPlay)
            .padding(5.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (!preview.posterUrl.isNullOrBlank()) {
            AsyncImage(
                model = preview.posterUrl,
                contentDescription = preview.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(posterShape),
            )
        } else {
            // No poster URL: a neat fallback card with the title's first letters, never a broken box.
            Box(
                Modifier.fillMaxSize().clip(posterShape).background(Color.White.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    preview.title.take(2),
                    style = stageText(22f, 800),
                    color = Color(0xFF6FF8E4),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** One row of the panel: the playing item carries the quiet pink–purple rim, the rest are quiet. */
@Composable
private fun SideRow(
    selected: Boolean,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(12.dp))
            // Custom 버전09: only the quiet pink–purple rim marks the playing / selected line
            // (the white wash and the mint bar are gone; the inside is left unfilled).
            .then(if (selected) Modifier.stageFx(12.dp) else Modifier)
            .clickable(interaction, indication = null, onClick = onClick)
            .heightIn(min = 46.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
private fun SideEmpty(text: String) {
    Box(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 24.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = stageText(13f, 500),
            color = Color.White.copy(alpha = 0.64f),
            textAlign = TextAlign.Center,
        )
    }
}

// ------------------------------------------------------------------------------------------------
// Live TV: the other channels of the same folder (the live tuner's siblings list).
// ------------------------------------------------------------------------------------------------

@Composable
private fun LiveSideBody(
    channel: ChannelEntity,
    channels: List<ChannelEntity>,
    tuner: LiveTuner,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    val now by produceState(emptyMap<Long, XtEpgEntry>(), channels) {
        value = runCatching { tuner.nowProgrammes(channels) }.getOrDefault(emptyMap())
    }
    if (channels.isEmpty()) {
        SidePanel(title = stringResource(R.string.content_channel_overlay_title)) {
            SideEmpty(stringResource(R.string.content_no_channels_here))
        }
        return
    }
    SidePanel(
        title = stringResource(R.string.content_channel_overlay_title),
        subtitle = channels.size.takeIf { it > 0 }?.toString(),
    ) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(channels, key = { it.id }) { ch ->
            // Custom 버전15: live TV keeps single-tap switching (the owner prefers it: "실시간은
            // 한번누르면 대기 하고 한번더 누르면플레이 하지마 이건 지금이 좋아").
            val selected = ch.id == channel.id
            val parsed = remember(ch.name) { ProviderTags.parse(ch.name) }
            SideRow(selected = selected, onClick = { if (!selected) scope.launch { tuner.switchTo(ch) } }) {
                // Custom 버전13: the playing / selected row is mint from number to title (was white).
                val accent = LocalAccentOnVideo.current
                ch.number?.takeIf { it > 0 }?.let { n ->
                    Text(
                        n.toString(),
                        style = stageText(11.5f, 600).copy(textAlign = TextAlign.End, fontFeatureSettings = "tnum"),
                        color = if (selected) accent else Color.White.copy(alpha = 0.55f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(26.dp),
                    )
                }
                Box(
                    Modifier.size(40.dp, 30.dp).clip(RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    ChannelLogoImage(
                        url = ch.displayLogoUrl,
                        fallback = {
                            // Custom 버전09: no green plate behind the logo — a channel with a logo
                            // shows the logo alone on the panel; only the letter fallback gets a faint
                            // neutral tile of its own.
                            Box(
                                Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.10f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    parsed.name.take(2),
                                    style = stageText(9f, 800),
                                    color = Color(0xFF6FF8E4),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        parsed.name,
                        style = stageText(13f, if (selected) 800 else 600),
                        color = if (selected) accent else OnVideo,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    now[ch.id]?.let { prog ->
                        Text(
                            prog.title,
                            style = stageText(11f, 400),
                            color = if (selected) accent else Color.White.copy(alpha = 0.56f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
    }
}

// ------------------------------------------------------------------------------------------------
// Series: the show's episodes, by season (the episode playing is the anchor season).
// ------------------------------------------------------------------------------------------------

@Composable
private fun EpisodeSideBody(
    film: VodPlayback,
    vodTuner: VodTuner,
    scope: kotlinx.coroutines.CoroutineScope,
    onInteraction: () -> Unit,
    onPreview: (SidePreview?) -> Unit,
) {
    val seriesId = film.seriesId
    val state by produceState<Pair<Boolean, VodTuner.SideShow?>>(false to null, seriesId) {
        value = true to (if (seriesId == null) null else runCatching { vodTuner.sideShow(seriesId) }.getOrNull())
    }
    if (!state.first) {
        SidePanel(title = film.title) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
            }
        }
        return
    }
    val show = state.second
    val playingId = film.itemId
    val currentSeason = show?.episodes?.firstOrNull { it.id == playingId }?.seasonNumber
    var pickedSeason by remember(seriesId) { mutableStateOf<Int?>(null) }
    // Custom 버전15: the row the highlight sits on; starts at the playing episode.
    var highlightedId by remember(film.itemId) { mutableStateOf(film.itemId) }
    if (show == null || show.episodes.isEmpty()) {
        SidePanel(title = film.title) {
            SideEmpty(stringResource(R.string.player_side_episodes_empty))
        }
        return
    }
    val seasons = remember(show.episodes) {
        show.episodes.map { it.seasonNumber }.distinct().sorted().sortedBy { it == 0 }
    }
    val activeSeason = pickedSeason?.takeIf { it in seasons } ?: currentSeason ?: seasons.firstOrNull()
    val listed = remember(show.episodes, activeSeason) { show.episodes.filter { it.seasonNumber == activeSeason } }
    SidePanel(title = show.name, subtitle = stringResource(R.string.content_episodes)) {
    Column(Modifier.fillMaxSize()) {
    if (seasons.size > 1) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            seasons.forEach { number ->
                val on = number == activeSeason
                val accent = LocalAccentOnVideo.current
                val interaction = remember { MutableInteractionSource() }
                val label = if (number == 0) stringResource(R.string.content_season_specials)
                else stringResource(R.string.content_season, number)
                Text(
                    label,
                    style = stageText(11.5f, if (on) 800 else 600),
                    color = if (on) accent else Color.White.copy(alpha = 0.66f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (on) accent.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.08f))
                        .clickable(interaction, indication = null) { pickedSeason = number; onPreview(null) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize().padding(top = 4.dp)) {
        items(listed, key = { it.id }) { ep ->
            // Custom 버전15: the highlight may sit on another episode than the one playing.
            val selected = ep.id == highlightedId
            val rowTitle = ep.name.withoutTrailingYear().ifBlank {
                stringResource(R.string.content_season_episode, ep.seasonNumber, ep.episodeNumber)
            }
            SideRow(selected = selected, onClick = {
                if (ep.id == highlightedId) {
                    if (ep.id != playingId) {
                        onPreview(null)
                        scope.launch {
                            onInteraction()
                            vodTuner.playEpisode(ep.id)
                        }
                    }
                } else {
                    highlightedId = ep.id
                    onPreview(
                        if (ep.id == playingId) null
                        else SidePreview(MediaType.EPISODE, ep.id, ep.imageUrl ?: show.posterUrl, rowTitle),
                    )
                }
            }) {
                // Custom 버전13: `1회`, `2회`… and the playing / selected row is mint from the
                // number through the title; the repeated `(2026)` is dropped from the row title.
                val accent = LocalAccentOnVideo.current
                Text(
                    ep.episodeNumber.toString() + stringResource(R.string.player_side_episode_suffix),
                    style = stageText(11.5f, 700).copy(textAlign = TextAlign.End, fontFeatureSettings = "tnum"),
                    color = if (selected) accent else Color.White.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(34.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        rowTitle,
                        style = stageText(13f, if (selected) 800 else 600),
                        color = if (selected) accent else OnVideo,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    }
    }
}

// ------------------------------------------------------------------------------------------------
// Film: the other films of the same category (the library's own order and visibility rules).
// ------------------------------------------------------------------------------------------------

@Composable
private fun MovieSideBody(
    film: VodPlayback,
    vodTuner: VodTuner,
    scope: kotlinx.coroutines.CoroutineScope,
    onInteraction: () -> Unit,
    onPreview: (SidePreview?) -> Unit,
) {
    val loaded by produceState<Pair<String?, List<MovieEntity>>?>(null, film.itemId, film.categoryId) {
        value = runCatching { vodTuner.sideMovies(film.categoryId) }.getOrNull()
    }
    if (loaded == null) {
        SidePanel(title = film.title) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
            }
        }
        return
    }
    val categoryName = loaded?.first
    val movies = loaded?.second.orEmpty()
    val headerTitle = categoryName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.player_side_movies_title)
    if (movies.isEmpty()) {
        SidePanel(title = headerTitle) {
            SideEmpty(stringResource(R.string.content_no_movies_here))
        }
        return
    }
    // Custom 버전15: the film the highlight sits on; starts at the playing one.
    var highlightedId by remember(film.itemId) { mutableStateOf(film.itemId) }
    SidePanel(title = headerTitle, subtitle = movies.size.takeIf { it > 0 }?.toString()) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(movies, key = { it.id }) { movie ->
            // Custom 버전15: the highlight may sit on another film than the one playing.
            val selected = movie.id == highlightedId
            SideRow(selected = selected, onClick = {
                if (movie.id == highlightedId) {
                    if (movie.id != film.itemId) {
                        onPreview(null)
                        scope.launch {
                            onInteraction()
                            vodTuner.playMovie(movie.id)
                        }
                    }
                } else {
                    highlightedId = movie.id
                    onPreview(
                        if (movie.id == film.itemId) null
                        else SidePreview(MediaType.MOVIE, movie.id, movie.posterUrl, movie.name),
                    )
                }
            }) {
                // Custom 버전13: the playing / selected film is mint from title through year.
                val accent = LocalAccentOnVideo.current
                Column(Modifier.weight(1f)) {
                    Text(
                        movie.name,
                        style = stageText(13f, if (selected) 800 else 600),
                        color = if (selected) accent else OnVideo,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    movie.year?.let { y ->
                        Text(
                            y.toString(),
                            style = stageText(11f, 400),
                            color = if (selected) accent else Color.White.copy(alpha = 0.56f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
    }
}
