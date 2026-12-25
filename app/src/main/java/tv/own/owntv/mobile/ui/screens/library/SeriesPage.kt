package tv.own.owntv.mobile.ui.screens.library

import androidx.compose.ui.platform.LocalResources
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.core.content.EpisodeOrder
import tv.own.owntv.core.content.EpisodeTitles
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.metadata.HeadlineTitle
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.trending.ProviderVariantParser
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.ContentMenuSheet
import tv.own.owntv.mobile.ui.components.MobileBottomSheet
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.components.TheIntroDbCheckRequests
import tv.own.owntv.core.menu.CHECK_THEINTRODB_ACTION
import tv.own.owntv.mobile.ui.components.SheetAction
import tv.own.owntv.mobile.ui.components.TmdbDetailsSheet
import tv.own.owntv.mobile.ui.components.episodeDetails
import tv.own.owntv.mobile.ui.components.jsonList
import tv.own.owntv.mobile.ui.components.rememberAirDateLabel
import tv.own.owntv.mobile.ui.player.rememberResumeGate
import tv.own.owntv.mobile.ui.screens.home.durationText
import tv.own.owntv.mobile.ui.screens.home.formatRating
import tv.own.owntv.mobile.ui.screens.home.formatYear
import tv.own.owntv.mobile.ui.nav.windowHeightDp
import tv.own.owntv.mobile.ui.nav.windowWidthDp
import tv.own.owntv.mobile.ui.shell.LocalTitleChrome
import tv.own.owntv.mobile.ui.stage.LocalPhoneUi
import tv.own.owntv.mobile.ui.stage.StageTitleArt
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageButton
import tv.own.owntv.mobile.ui.stage.StageButtonStyle
import tv.own.owntv.mobile.ui.stage.StageChoiceRow
import tv.own.owntv.mobile.ui.stage.StageGroupLabel
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.StageRow
import tv.own.owntv.mobile.ui.stage.StageSegmented
import tv.own.owntv.mobile.ui.stage.StageSettingRow
import tv.own.owntv.mobile.ui.stage.StageSheetHeader
import tv.own.owntv.mobile.ui.stage.StageStill
import tv.own.owntv.mobile.ui.stage.StageSwitch
import tv.own.owntv.mobile.ui.stage.StageTool
import tv.own.owntv.mobile.ui.stage.drawOuterRing
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageClickable
import tv.own.owntv.mobile.ui.stage.stageText
import java.text.NumberFormat

/**
 * The series page: the backdrop across the top (lent to the shell), "Series · **category**",
 * the 36 / 800 title, the meta line (year · genres · N seasons · ★ rating, then the quality tags), two lines
 * of plot, Resume S1 · E3 · 12 min left · ♥ · ⋯ (Custom 버전11: no Download button), the season tabs with their episode counts
 * (Specials after the numbered seasons), Grid | List and the order tool, then the episodes — rows with a
 * still, "3. Title", "date · length · Watched / time left" and the plot, or stills two a row.
 *
 * A tap plays an episode through the Resume playback setting; a hold opens its options. The main button
 * already says what it does (Resume at the saved place, or Play from the start), so it does not ask again.
 * Titles are the provider's without the show-and-code prefix, TMDB's where that leaves nothing (or first,
 * in TMDB-first mode), as on the TV.
 */
@Composable
internal fun SeriesPage(
    vm: DetailViewModel,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val show by vm.show.collectAsStateWithLifecycle()
    val page by vm.titlePage.collectAsStateWithLifecycle()
    val episodes by vm.episodes.collectAsStateWithLifecycle()
    val seasons by vm.seasons.collectAsStateWithLifecycle()
    val season by vm.season.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val episodesFailure by vm.episodesFailure.collectAsStateWithLifecycle()
    val favorite by vm.isFavorite.collectAsStateWithLifecycle()
    val episodeProgress by vm.episodeProgress.collectAsStateWithLifecycle()
    val completedIds by vm.completedIds.collectAsStateWithLifecycle()
    val seasonMeta by vm.seasonMeta.collectAsStateWithLifecycle()
    val nextUpId by vm.nextUpId.collectAsStateWithLifecycle()
    val hideWatched by vm.hideWatched.collectAsStateWithLifecycle()
    val order by vm.order.collectAsStateWithLifecycle()
    val viewMode by vm.episodeViewMode.collectAsStateWithLifecycle()
    val palette = LocalStagePalette.current
    val density = LocalDensity.current
    val meta = page.meta
    // Custom 버전19: phone-responsive layout (a tablet keeps every 버전18 size).
    val phone = LocalPhoneUi.current
    val landscape = windowWidthDp() > windowHeightDp()
    // Custom 버전20: a phone held sideways is only ~330 dp tall with the UI zoom — compress the
    // header so logo, plot, the Play button and the poster all sit above the bottom bar at rest.
    val phoneLandscape = phone && landscape
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // The backdrop is the page's, drawn by the shell behind the header and the status bar (`.bdrop` 380).
    val titleChrome = LocalTitleChrome.current
    DisposableEffect(titleChrome) { onDispose { titleChrome?.backdropUrl = null } }
    SideEffect {
        titleChrome?.backdropUrl = show?.let { MetadataImages.backdrop(meta?.backdropPath, size = "w1280") ?: it.backdropUrl ?: it.posterUrl }
        titleChrome?.backdropHeight = 380.dp
        titleChrome?.backdropAlignment = BiasAlignment(0.4f, -0.6f)
    }
    val series = show ?: return

    val estimatedTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 48.dp
    var contentTop by remember { mutableStateOf<Dp?>(null) }
    // Custom 버전19: on a phone the page starts higher (126 dp upright, 80 dp sideways).
    // Custom 버전20: sideways it starts at the content top (68 dp, was 80).
    val artTop = when {
        !phone -> CRUMB_TOP
        landscape -> PHONE_CRUMB_TOP_LANDSCAPE
        else -> PHONE_CRUMB_TOP_PORTRAIT
    }
    val topGap = (artTop - (contentTop ?: estimatedTop)).coerceAtLeast(0.dp)
    val listState = rememberLazyListState()
    // The picture fades as the page scrolls up, so the episodes never sit over it.
    val fadePx = with(density) { 320.dp.toPx() }
    LaunchedEffect(titleChrome, listState) {
        snapshotFlow {
            if (listState.firstVisibleItemIndex > 0) 0f else 1f - listState.firstVisibleItemScrollOffset / fadePx
        }.collect { titleChrome?.backdropAlpha = it.coerceIn(0f, 1f) }
    }

    // ⋯ is the grid's own series menu: the library's view model, pinned to All (nothing to move in here).
    val library: LibraryViewModel = koinViewModel()
    DisposableEffect(library) {
        library.select(LibraryTab.SERIES)
        library.lock(LiveKey.All)
        onDispose { library.unlock() }
    }
    val categories by library.categories.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }
    var orderOpen by remember { mutableStateOf(false) }
    var optionsFor by remember { mutableStateOf<EpisodeEntity?>(null) }
    val resumeGate = rememberResumeGate()

    val activeSeason = season ?: seasons.firstOrNull()
    val seasonEpisodes = remember(episodes, activeSeason, order) {
        episodes.filter { it.seasonNumber == activeSeason }
            .sortedBy { it.episodeNumber }
            .let { if (order.episodesDescending) it.reversed() else it }
    }
    val shown = remember(seasonEpisodes, hideWatched, completedIds) {
        if (hideWatched) seasonEpisodes.filterNot { it.id in completedIds } else seasonEpisodes
    }
    val counts = remember(episodes) { episodes.groupingBy { it.seasonNumber }.eachCount() }
    // What the main button plays: the next-up episode (resumed when started), else the first one.
    val target = remember(episodes, nextUpId) {
        nextUpId?.let { id -> episodes.firstOrNull { it.id == id } } ?: episodes.minWithOrNull(EpisodeOrder.episodes)
    }
    val targetProgress = target?.let { episodeProgress[it.id] }
        ?.takeIf { it.positionMs > 0 && it.durationMs > 0 && target.id !in completedIds }
    // Custom 버전15: two-tap play on the episode list — the first tap moves the purple→pink rim
    // highlight to that episode only (nothing plays yet); a second tap on the highlighted row plays
    // it. Until the user picks another row the highlight rests on the next-up episode, as before.
    var selectedEpisodeId by remember(series.id, activeSeason) { mutableStateOf<Long?>(null) }
    val highlightedEpisodeId = selectedEpisodeId ?: target?.id

    val resources = LocalResources.current
    // The provider's show name often carries its own prefix ("4K-NF - Minerva Academy (2026) (IT)") while the
    // episodes repeat only the plain name ("Minerva Academy - S01E01 - …"), so the plain one is stripped too.
    val plainShow = remember(series.name) { TitleNormalizer.normalize(series.name).query }
    val titleOf: (EpisodeEntity, MetadataCacheEntity?) -> String = { ep, epMeta ->
        val tmdb = epMeta?.title?.takeIf { it.isNotBlank() }
        val own = EpisodeTitles.clean(ep.name, series.name)?.let { EpisodeTitles.clean(it, plainShow) }
        (if (page.tmdbWins) tmdb ?: own else own ?: tmdb) ?: resources.getString(R.string.player_episode_number, ep.episodeNumber)
    }
    val secondsLeft: (EpisodeEntity) -> Long? = { ep ->
        episodeProgress[ep.id]?.takeIf { it.positionMs > 0 && it.durationMs > 0 && ep.id !in completedIds }
            ?.let { ((it.durationMs - it.positionMs) / 1000).coerceAtLeast(60) }
    }
    // Without the provider's length, the one playback learned. "Mark as watched" replaces that progress with a
    // 1 ms marker, which read as "0 min", so the marker is skipped and the learned length kept while open.
    val learnedSecs = remember(series.id) { HashMap<Long, Long>() }
    val durationSecs: (EpisodeEntity) -> Long? = { ep ->
        ep.durationSecs?.takeIf { it > 0 }?.toLong()
            ?: episodeProgress[ep.id]?.durationMs?.takeIf { it >= 60_000 }?.let { it / 1000 }?.also { learnedSecs[ep.id] = it }
            ?: learnedSecs[ep.id]
    }
    val progressOf: (EpisodeEntity) -> Float? = { ep ->
        episodeProgress[ep.id]?.takeIf { it.positionMs > 0 && it.durationMs > 1 && ep.id !in completedIds }
            ?.let { it.positionMs.toFloat() / it.durationMs }
    }
    val play: (EpisodeEntity) -> Unit = { ep ->
        resumeGate(episodeProgress[ep.id]?.positionMs ?: 0L) { vm.playEpisode(ep.id, it, onPlay) }
    }
    val grid = viewMode == SettingsRepository.VodViewMode.GRID

    BoxWithConstraints(modifier.fillMaxSize()) {
    // Custom 버전20: the real viewport height in the composition's dp (UI zoom included) — the
    // poster's 2:3 height is fitted to it so the whole poster stays above the bottom bar.
    val viewportHeight = maxHeight
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) {
                    contentTop = with(density) { coords.positionInWindow().y.toDp() }
                }
            },
    ) {
        item(key = "header", contentType = "header") {
            Column(Modifier.padding(start = if (phone) 14.dp else 18.dp, end = if (phone) 14.dp else 18.dp, top = topGap)) {
                // Custom 버전10: the header is drawn once inside the branch below (beside the poster
                // when wide, above the buttons otherwise). The extra call that used to sit here drew
                // every series' title twice on every detail page (Favorites, dramas, variety, all).
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val wide = maxWidth >= WIDE_EPISODES_DP
                    // Custom 버전07: the show's own portrait poster, picked as the details sheet picks it.
                    val providerPoster = series.posterUrl?.takeIf { it.isNotBlank() }
                    val tmdbPoster = MetadataImages.poster(meta?.posterPath)
                    val posterUrl = if (page.tmdbWins) tmdbPoster ?: providerPoster else providerPoster ?: tmdbPoster
                    val actionBar: @Composable (Modifier) -> Unit = { actionModifier ->
                        SeriesActionBar(
                            vm = vm,
                            target = target,
                            resumePositionMs = targetProgress?.positionMs,
                            targetSecondsLeft = target?.let(secondsLeft),
                            favorite = favorite,
                            onMenu = { menuOpen = true },
                            onPlay = onPlay,
                            compact = phoneLandscape,
                            modifier = actionModifier,
                        )
                    }
                    val seasonBar: @Composable () -> Unit = {
                        SeasonBar(
                            seasons = seasons,
                            counts = counts,
                            selected = activeSeason,
                            onSelect = vm::selectSeason,
                            grid = grid,
                            onView = vm::setEpisodeViewMode,
                            orderOpen = orderOpen,
                            onOrder = { orderOpen = true },
                            compact = phoneLandscape,
                        )
                    }
                    if (wide && posterUrl != null) {
                        // On a tablet the poster fills the right side that the half-width buttons and
                        // episode rows leave free, beside the header, buttons and season tabs.
                        // Custom 버전15: the poster no longer takes part in the row's height — as the
                        // tallest child it used to push the episode list a whole poster-height below
                        // the season tab, leaving a large empty gap. Now the episodes follow the
                        // season tab directly while the poster continues beside them on the right.
                        // Custom 버전19: on a phone held sideways the poster is much smaller so its
                        // whole 2:3 card fits above the bottom bar.
                        val posterWidth = if (phone) {
                            if (landscape) {
                                // Custom 버전21: the page starts at the status bar (the shell's cluster
                                // header overlays it), so cap the sideways poster a little so it ends
                                // above the season tab's first episode like the target screen.
                                val room = (viewportHeight - topGap - 8.dp).coerceAtLeast(90.dp)
                                (room / 1.5f * 0.90f).coerceIn(70.dp, 120.dp)
                            } else {
                                val barReserve = 38.dp + maxOf(6.dp, navBottom) + 6.dp + 14.dp
                                val room = (windowHeightDp().dp - artTop - barReserve).coerceAtLeast(120.dp)
                                (room / 1.5f * 0.82f).coerceIn(80.dp, 124.dp)
                            }
                        } else {
                            (maxWidth * 0.24f).coerceIn(190.dp, 300.dp)
                        }
                        Box(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(end = posterWidth + if (phone) 14.dp else 24.dp)) {
                                SeriesHeader(series, page, seasons, compact = phoneLandscape)
                                actionBar(Modifier.fillMaxWidth(if (phone) 1f else 0.72f))
                                seasonBar()
                            }
                            DetailPoster(
                                posterUrl = posterUrl,
                                title = series.name,
                                modifier = Modifier.align(Alignment.TopEnd).width(posterWidth),
                            )
                        }
                    } else {
                        // Custom 버전19: a real Column — header, buttons, poster and season tabs were
                        // direct children of the BoxWithConstraints (a Box) and overlapped on a phone.
                        // On a phone upright the poster is smaller and sits centred under the buttons.
                        val narrowPosterWidth = if (phone) {
                            (maxWidth * 0.30f).coerceIn(96.dp, 132.dp)
                        } else {
                            (maxWidth * 0.44f).coerceIn(110.dp, 190.dp)
                        }
                        Column(Modifier.fillMaxWidth()) {
                            SeriesHeader(series, page, seasons, compact = phoneLandscape)
                            // Custom 버전03: on a wide screen the Play / Favourite / Download / ⋯ row takes half
                            // the page's width, aligned left with the title (was full width across the tablet).
                            actionBar(Modifier.fillMaxWidth(if (wide && !phone) 0.5f else 1f))
                            if (posterUrl != null) {
                                // A phone (a narrow portrait window): the poster sits centred under the buttons.
                                Box(Modifier.fillMaxWidth().padding(top = if (phone) 10.dp else 14.dp), contentAlignment = Alignment.Center) {
                                    DetailPoster(
                                        posterUrl = posterUrl,
                                        title = series.name,
                                        modifier = Modifier.width(narrowPosterWidth),
                                    )
                                }
                            }
                            seasonBar()
                        }
                    }
                }
                if (loading && episodes.isEmpty()) {
                    // A provider hands its episodes over on open: the spinner until the first ones arrive.
                    Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = stageAccent.accent, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                    }
                } else if (shown.isEmpty()) {
                    // Only a show with nothing stored can carry a failure; "hide watched" emptying a season cannot.
                    val failure = episodesFailure?.takeIf { episodes.isEmpty() }
                    Text(
                        if (failure != null) stringResource(R.string.content_episodes_load_failed, failure)
                        else stringResource(R.string.content_no_episodes),
                        style = stageText(13f, 500), color = palette.muted, modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            }
        }
        if (grid) {
            items(shown.chunked(2), key = { row -> "g_" + row.first().id }, contentType = { "grid" }) { row ->
                Row(
                    Modifier.padding(start = if (phone) 14.dp else 18.dp, end = if (phone) 14.dp else 18.dp, top = 12.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    row.forEach { ep ->
                        val epMeta = seasonMeta[ep.id]
                        val highlighted = ep.id == highlightedEpisodeId
                        EpisodeTile(
                            ep = ep,
                            title = titleOf(ep, epMeta),
                            line = episodeLine(rememberAirDateLabel(ep, epMeta), durationSecs(ep), secondsLeft(ep), watched = false),
                            still = episodeStillUrl(ep, epMeta, series),
                            watched = ep.id in completedIds,
                            progress = progressOf(ep),
                            current = highlighted,
                            onClick = {
                                if (highlighted) play(ep) else selectedEpisodeId = ep.id
                            },
                            onLongClick = { optionsFor = ep },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else {
            item(key = "list_top") { Spacer(Modifier.height(if (phoneLandscape) 4.dp else 8.dp)) }
            items(shown, key = { it.id }, contentType = { "row" }) { ep ->
                val epMeta = seasonMeta[ep.id]
                val watched = ep.id in completedIds
                val highlighted = ep.id == highlightedEpisodeId
                // Custom 버전04: on a wide (tablet) screen the episode list rows take half the
                // page's width, left-aligned with the resume button above (was full width).
                // Custom 버전19: a phone held sideways is wide but is still a phone — its rows stay
                // full width so title, time line and plot are never cut off.
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val wide = maxWidth >= WIDE_EPISODES_DP && !phone
                    Box(Modifier.padding(horizontal = if (wide) 18.dp else if (phone) 8.dp else 12.dp)) {
                        EpisodeRow(
                            number = episodeNumber(ep.episodeNumber),
                            title = titleOf(ep, epMeta),
                            line = episodeLine(rememberAirDateLabel(ep, epMeta), durationSecs(ep), secondsLeft(ep), watched),
                            plot = (if (page.tmdbWins) epMeta?.overview ?: ep.plot else ep.plot ?: epMeta?.overview)?.takeIf { it.isNotBlank() },
                            still = episodeStillUrl(ep, epMeta, series),
                            watched = watched,
                            progress = progressOf(ep),
                            current = highlighted,
                            onClick = {
                                if (highlighted) play(ep) else selectedEpisodeId = ep.id
                            },
                            onLongClick = { optionsFor = ep },
                            modifier = if (wide) Modifier.fillMaxWidth(0.5f) else Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        item(key = "bottom") { Spacer(Modifier.height(22.dp)) }
    }
    }

    if (menuOpen) {
        VodMenu(
            item = VodItem(
                id = series.id,
                name = series.name,
                posterUrl = series.posterUrl,
                year = series.year,
                rating = series.rating,
                sourceId = series.sourceId,
                categoryId = series.categoryId,
            ),
            tab = LibraryTab.SERIES,
            selected = LiveKey.All,
            isFavorite = favorite,
            originName = "",
            categories = categories,
            vm = library,
            onDismiss = { menuOpen = false },
        )
    }
    if (orderOpen) {
        EpisodeOrderSheet(
            order = order,
            hideWatched = hideWatched,
            onHideWatched = { vm.setHideWatched(!hideWatched) },
            onChange = vm::setOrder,
            onDismiss = { orderOpen = false },
        )
    }
    optionsFor?.let { ep ->
        val epMeta = seasonMeta[ep.id]
        EpisodeOptions(
            episode = ep,
            title = stringResource(R.string.content_episode_numbered, episodeNumber(ep.episodeNumber), titleOf(ep, epMeta)),
            subtitle = HeadlineTitle.of(series.name) + stringResource(R.string.content_epg_bits_separator) +
                if (ep.seasonNumber == 0) stringResource(R.string.content_season_specials) else stringResource(R.string.content_season, ep.seasonNumber),
            still = episodeStillUrl(ep, epMeta, series),
            watched = ep.id in completedIds,
            vm = vm,
            onPlay = onPlay,
            onDismiss = { optionsFor = null },
        )
    }
}

/** Crumb, title, meta line and plot — the part of the header above the buttons. */
@Composable
private fun SeriesHeader(series: SeriesEntity, page: DetailViewModel.TitlePage, seasons: List<Int>, compact: Boolean = false) {
    val palette = LocalStagePalette.current
    val meta = page.meta
    val tmdbWins = page.tmdbWins
    val phone = LocalPhoneUi.current
    // "Series · Crunchyroll" (`.crumb`): where it sits, the category in the accent.
    // Custom 버전21: on a phone held sideways the crumb is left out — the screen is only ~330 dp
    // tall and every dp above the title pushes the first episode card under the bottom bar.
    if (!compact) {
        Text(
            buildAnnotatedString {
                append(stringResource(R.string.common_nav_series))
                page.categoryName?.let {
                    append(stringResource(R.string.content_epg_bits_separator))
                    withStyle(SpanStyle(color = stageAccent.accent, fontWeight = FontWeight.Bold)) { append(it) }
                }
            },
            style = stageText(13f, 500),
            color = palette.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    // The show's title art where it has one, as on the movie page; the name when it has none or it fails.
    var logoFailed by remember(meta?.logoPath) { mutableStateOf(false) }
    val logo = MetadataImages.logo(meta?.logoPath)?.takeIf { !logoFailed }
    if (logo != null) {
        StageTitleArt(
            url = logo,
            contentDescription = series.name,
            onFailed = { logoFailed = true },
            modifier = Modifier.padding(top = if (compact) 4.dp else 6.dp).fillMaxWidth(0.85f).height(if (compact) 40.dp else if (phone) 64.dp else 84.dp),
        )
    } else {
        Text(
            HeadlineTitle.of(series.name),
            style = stageText(if (compact) 26f else 36f, 800, (-1f / 36f).em, lineHeight = 1.02f),
            color = palette.text,
            maxLines = if (compact) 1 else 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = if (compact) 4.dp else 6.dp),
        )
    }
    // Specials are not counted as a season, as on Home and the TV.
    val numbered = seasons.count { it > 0 }
    // Custom 버전21: sideways phone — a little tighter under the logo, plot and meta.
    Box(Modifier.padding(top = if (compact) 3.dp else 8.dp)) {
        MovieMeta(
            parts = listOfNotNull(
                (series.year ?: meta?.year)?.takeIf { it > 0 }?.let(::formatYear),
                jsonList(meta?.genresJson).take(3).takeIf { it.isNotEmpty() }?.joinToString(stringResource(R.string.content_epg_bits_separator)),
                numbered.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.home_trending_seasons, it, it) },
            ),
            rating = listOf(meta?.rating, series.rating).let { if (tmdbWins) it else it.reversed() }
                .firstOrNull { it != null && it > 0 }?.let(::formatRating),
            tags = ProviderVariantParser.displaySignals(series.name).let { listOfNotNull(it.quality.label) + it.capabilities },
            size = 12.5f,
        )
    }
    listOf(meta?.overview, series.plot).let { if (tmdbWins) it else it.reversed() }.firstOrNull { !it.isNullOrBlank() }?.let {
        Text(
            it,
            style = stageText(12.5f, 500, lineHeight = 1.5f),
            color = palette.body,
            maxLines = if (compact) 1 else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = if (compact) 3.dp else 8.dp),
        )
    }
}

/**
 * Custom 버전07: the series page's action row — Play / Resume, Favourite and ⋯ — width set by
 * [modifier] (75 % beside the poster on a tablet, half otherwise).
 * Custom 버전11: the season Download button is gone — Custom uses no VOD downloads.
 */
@Composable
private fun SeriesActionBar(
    vm: DetailViewModel,
    target: EpisodeEntity?,
    resumePositionMs: Long?,
    targetSecondsLeft: Long?,
    favorite: Boolean,
    onMenu: () -> Unit,
    onPlay: () -> Unit,
    /** Custom 버전20: phone sideways — tighter top padding so the bar fits above the bottom bar. */
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.padding(top = if (compact) 6.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (target != null) {
            val code = stringResource(R.string.content_season_episode, target.seasonNumber, target.episodeNumber)
            StageButton(
                onClick = { vm.playEpisode(target.id, resumePositionMs ?: 0L, onPlay) },
                text = stringResource(if (resumePositionMs != null) R.string.content_resume_episode else R.string.content_play_episode, code),
                trailing = targetSecondsLeft?.let {
                    stringResource(R.string.content_epg_bits_separator).trimStart() + stringResource(R.string.home_time_left, durationText(it / 60))
                },
                icon = MobileIcons.PlayArrow,
                style = StageButtonStyle.PRIMARY,
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        val favourite = stringResource(if (favorite) R.string.content_remove_favourite else R.string.content_add_favourite)
        StageButton(
            onClick = vm::toggleFavorite,
            icon = if (favorite) MobileIcons.Favorite else MobileIcons.FavoriteBorder,
            modifier = Modifier.semantics { contentDescription = favourite },
        )
        val more = stringResource(R.string.content_key_options)
        StageButton(onClick = onMenu, icon = MobileIcons.MoreHoriz, modifier = Modifier.semantics { contentDescription = more })
    }
}

/**
 * The season tabs (13 / 800 and the 3 dp accent line under the chosen one, 13 / 700 muted otherwise, the
 * episode count 11 dim after each), then Grid | List and the order tool, over a 1 dp line.
 */
@Composable
private fun SeasonBar(
    seasons: List<Int>,
    counts: Map<Int, Int>,
    selected: Int?,
    onSelect: (Int) -> Unit,
    grid: Boolean,
    onView: (SettingsRepository.VodViewMode) -> Unit,
    orderOpen: Boolean,
    onOrder: () -> Unit,
    /** Custom 버전20: phone sideways — less space above the season tabs. */
    compact: Boolean = false,
) {
    val palette = LocalStagePalette.current
    val accent = stageAccent.accent
    Box(
        Modifier
            .padding(top = if (compact) 6.dp else 20.dp)
            .fillMaxWidth()
            .drawWithContent {
                drawContent()
                drawRect(palette.ink.copy(alpha = 0.1f), topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - 1.dp.toPx()), size = size.copy(height = 1.dp.toPx()))
            },
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                seasons.forEach { number ->
                    val on = number == selected
                    val interaction = remember { MutableInteractionSource() }
                    Column(
                        Modifier
                            .stageClickable(interaction, { onSelect(number) }, null, Role.Tab)
                            .width(androidx.compose.foundation.layout.IntrinsicSize.Max),
                    ) {
                        Text(
                            buildAnnotatedString {
                                append(if (number == 0) stringResource(R.string.content_season_specials) else stringResource(R.string.content_season, number))
                                counts[number]?.let {
                                    append(" ")
                                    withStyle(SpanStyle(color = palette.dim, fontSize = stageText(11f, 700).fontSize)) { append(NumberFormat.getIntegerInstance().format(it)) }
                                }
                            },
                            style = stageText(13f, if (on) 800 else 700),
                            color = if (on) palette.text else palette.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                        Box(Modifier.fillMaxWidth().height(3.dp).background(if (on) accent else Color.Transparent))
                    }
                }
            }
            Row(
                Modifier.padding(start = 8.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StageSegmented(
                    options = listOf(stringResource(R.string.settings_view_grid), stringResource(R.string.settings_view_list)),
                    selected = if (grid) 0 else 1,
                    onSelect = { onView(if (it == 0) SettingsRepository.VodViewMode.GRID else SettingsRepository.VodViewMode.LIST) },
                    icons = listOf(MobileIcons.GridView, MobileIcons.FormatListBulleted),
                    iconOnly = true,
                )
                StageTool(
                    onClick = onOrder,
                    icon = MobileIcons.Sort,
                    on = orderOpen,
                    contentDescription = stringResource(R.string.content_episode_order),
                )
            }
        }
    }
}

/**
 * Custom 버전19: `.chrow` on a phone — 86 high with a 100 dp still, tighter padding and spacing.
 * A tablet keeps 98 / 120 dp.
 */
@Composable
private fun EpisodeRow(
    number: String,
    title: String,
    line: String,
    plot: String?,
    still: String?,
    watched: Boolean,
    progress: Float?,
    current: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStagePalette.current
    val phone = LocalPhoneUi.current
    StageRow(
        modifier = modifier,
        onClick = onClick,
        onLongClick = onLongClick,
        current = current,
        height = if (phone) 86.dp else 98.dp,
        gap = if (phone) 9.dp else 11.dp,
    ) {
        Column(Modifier.fillMaxSize().padding(top = if (phone) 8.dp else 10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(if (phone) 9.dp else 11.dp)) {
                StageStill(still, Modifier.width(if (phone) 100.dp else 120.dp), progress = progress, radius = 10.dp, dimmed = watched)
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.content_episode_numbered, number, title),
                        style = stageText(13.5f, 700),
                        color = palette.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(line, style = stageText(12f, 500), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
                    plot?.let {
                        Text(it, style = stageText(11f, 500), color = palette.dim, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
                    }
                }
            }
        }
    }
}

/** A grid still: the number tag top left, ✓ top right when watched, the 2 dp focus ring on the current one. */
@Composable
private fun EpisodeTile(
    ep: EpisodeEntity,
    title: String,
    line: String,
    still: String?,
    watched: Boolean,
    progress: Float?,
    current: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStagePalette.current
    val focus = stageAccent.focus
    val interaction = remember { MutableInteractionSource() }
    Column(modifier.stageClickable(interaction, onClick, onLongClick)) {
        StageStill(
            still,
            if (current) Modifier.drawWithContent { drawContent(); drawOuterRing(focus, 2.dp.toPx(), 12.dp.toPx()) } else Modifier,
            progress = progress,
            dimmed = watched,
        ) {
            Text(
                episodeNumber(ep.episodeNumber),
                style = stageText(9.5f, 800, 0.05.em),
                color = Color.White,
                modifier = Modifier
                    .padding(6.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xD9080C0E))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            )
            if (watched) StageIcon(MobileIcons.Check, 16.dp, Color.White, Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        Text(title, style = stageText(12.5f, 700), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(line, style = stageText(10.5f, 500), color = palette.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** "Jan 21, 2024 · 24 min · 12 min left", or "… · Watched" in the list: only the parts that are known. */
@Composable
private fun episodeLine(aired: String?, durationSecs: Long?, secondsLeft: Long?, watched: Boolean): String = listOfNotNull(
    aired,
    durationSecs?.takeIf { it >= 60 }?.let { durationText(it / 60) },
    secondsLeft?.let { stringResource(R.string.home_time_left, durationText(it / 60)) },
    if (watched) stringResource(R.string.content_episode_watched) else null,
).joinToString(stringResource(R.string.content_epg_bits_separator))

/**
 * Seasons and episodes each oldest or newest first, and Hide watched — Custom 버전22: ONE global
 * choice for every series ([EpisodeOrderStore]), which is why the hint says 모든 시리즈에 공통 적용됩니다.
 */
@Composable
private fun EpisodeOrderSheet(
    order: DetailViewModel.SeriesOrder,
    hideWatched: Boolean,
    onHideWatched: () -> Unit,
    onChange: (seasonsDescending: Boolean, episodesDescending: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val title = stringResource(R.string.content_episode_order)
    val choices = listOf(stringResource(R.string.content_oldest_first), stringResource(R.string.content_newest_first))
    MobileBottomSheet(onDismissRequest = onDismiss, title = title) {
        StageSheetHeader(title = title, subtitle = stringResource(R.string.content_episode_order_hint))
        StageGroupLabel(stringResource(R.string.content_seasons))
        StageChoiceRow(choices, if (order.seasonsDescending) 1 else 0, { onChange(it == 1, order.episodesDescending) })
        StageGroupLabel(stringResource(R.string.content_episodes))
        StageChoiceRow(choices, if (order.episodesDescending) 1 else 0, { onChange(order.seasonsDescending, it == 1) })
        StageGroupLabel(stringResource(R.string.content_menu_group_show))
        StageSettingRow(
            title = stringResource(R.string.content_hide_watched_episodes),
            icon = MobileIcons.VisibilityOff,
            onClick = onHideWatched,
            role = Role.Switch,
            minHeight = 48.dp,
        ) { StageSwitch(hideWatched) }
    }
}

/** Which follow-up the episode sheet handed off to. Only ever one at a time. */
private enum class EpisodeDialog { DETAILS, SUBTITLES }

/**
 * WATCH (Play from start, Play in external player), LIBRARY (Download, Mark as
 * watched), DETAILS (Episode details, Update details, Delete OpenSubtitles subtitles) — in the order of
 * Settings › Long-press menus, the keys the TV's. Details without a TMDB match and Delete subtitles with
 * none downloaded stay in their place, dimmed. The still and "3. Title" / "Show · Season 1" on top.
 */
@Composable
private fun EpisodeOptions(
    episode: EpisodeEntity,
    title: String,
    subtitle: String,
    still: String?,
    watched: Boolean,
    vm: DetailViewModel,
    onPlay: () -> Unit,
    onDismiss: () -> Unit,
) {
    val mode by vm.metadataMode.collectAsStateWithLifecycle()
    val show by vm.show.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sheetOpen by remember { mutableStateOf(true) }
    var dialog by remember { mutableStateOf<EpisodeDialog?>(null) }
    LaunchedEffect(sheetOpen, dialog) { if (!sheetOpen && dialog == null) onDismiss() }

    var meta by remember { mutableStateOf<MetadataCacheEntity?>(null) }
    LaunchedEffect(episode.id) { if (mode.enrich) meta = vm.episodeMeta(episode) }
    var hasSubtitles by remember { mutableStateOf(false) }
    LaunchedEffect(episode.id) { hasSubtitles = vm.downloadedSubtitles(episode).isNotEmpty() }

    if (sheetOpen) {
        val actions = buildList {
            add(SheetAction("play_start", stringResource(R.string.content_play_from_start), MobileIcons.PlayOutline, group = GROUP_WATCH) {
                vm.playEpisode(episode.id, 0L, onPlay)
            })
            if (!tv.own.owntv.core.jellyfin.isJellyfinCatalogItem(episode.streamUrl)) add(SheetAction("play_external", stringResource(R.string.content_play_external_short), MobileIcons.OpenInNew, group = GROUP_WATCH) {
                vm.playExternal(episode) {}
            })
            add(
                SheetAction(
                    key = "mark_watched",
                    label = stringResource(if (watched) R.string.content_mark_unwatched else R.string.content_mark_watched),
                    icon = MobileIcons.Check,
                    group = GROUP_LIBRARY,
                    onClick = { vm.setEpisodeWatched(episode, !watched) },
                ),
            )
            add(
                SheetAction(
                    key = "tmdb_details",
                    label = stringResource(R.string.content_episode_details),
                    icon = MobileIcons.Info,
                    group = GROUP_DETAILS,
                    enabled = mode.enrich && meta != null,
                    onClick = { dialog = EpisodeDialog.DETAILS },
                ),
            )
            if (mode.enrich) {
                add(
                    SheetAction(
                        key = "refetch_tmdb",
                        label = stringResource(R.string.content_refetch_tmdb),
                        icon = MobileIcons.Refresh,
                        group = GROUP_DETAILS,
                        onClick = {
                            Toast.makeText(context, R.string.content_researching_tmdb, Toast.LENGTH_SHORT).show()
                            scope.launch {
                                vm.clearEpisodeMeta(episode)
                                meta = vm.episodeMeta(episode)
                            }
                        },
                    ),
                )
            }
            add(
                SheetAction(
                    key = CHECK_THEINTRODB_ACTION,
                    label = stringResource(R.string.content_check_theintrodb),
                    icon = MobileIcons.SkipNext,
                    group = GROUP_DETAILS,
                    enabled = show != null,
                    onClick = { show?.let { TheIntroDbCheckRequests.series(it, episode) } },
                ),
            )
            add(
                SheetAction(
                    key = "delete_subtitles",
                    label = stringResource(R.string.content_delete_subtitles),
                    icon = MobileIcons.Subtitles,
                    group = GROUP_DETAILS,
                    enabled = hasSubtitles,
                    onClick = { dialog = EpisodeDialog.SUBTITLES },
                ),
            )
        }
        ContentMenuSheet(
            menu = ContentMenu.EPISODE,
            title = title,
            actions = actions,
            onDismiss = { sheetOpen = false },
            groupLabels = mapOf(
                GROUP_WATCH to stringResource(R.string.content_menu_group_watch),
                GROUP_LIBRARY to stringResource(R.string.content_menu_group_library),
                GROUP_DETAILS to stringResource(R.string.content_menu_group_details),
            ),
            subtitle = subtitle,
            leading = {
                AsyncImage(
                    still,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(72.dp, 40.dp).clip(RoundedCornerShape(7.dp)).background(LocalStagePalette.current.cardSolid),
                )
            },
        )
    }

    when (dialog) {
        EpisodeDialog.DETAILS -> TmdbDetailsSheet(
            details = episodeDetails(episode, meta, mode.tmdbWins),
            onDismiss = { dialog = null },
        )
        EpisodeDialog.SUBTITLES -> DeleteSubtitlesSheet(
            load = { vm.downloadedSubtitles(episode).map { it.cacheId to (it.languageName ?: it.fileName) } },
            onDelete = { cacheId -> vm.deleteSubtitle(cacheId) },
            onDismiss = { dialog = null },
        )
        null -> Unit
    }
}

/**
 * An episode's picture: TMDB's still, else the provider's own picture of the episode, else the show's
 * backdrop (16:9 like the still), else its poster — the TV's chain. The show's art only stands in for a
 * missing still.
 */
private fun episodeStillUrl(ep: EpisodeEntity, meta: MetadataCacheEntity?, series: SeriesEntity): String? =
    MetadataImages.backdrop(meta?.backdropPath, size = "w300")
        ?: ep.imageUrl?.takeIf { it.isNotBlank() }
        ?: series.backdropUrl?.takeIf { it.isNotBlank() } ?: series.posterUrl?.takeIf { it.isNotBlank() }

/** An episode number as a plain figure in the user's digits, never grouped ("1000", not "1,000"). */
private fun episodeNumber(n: Int): String = NumberFormat.getIntegerInstance().apply { isGroupingUsed = false }.format(n)

/**
 * Where the crumb starts, from the top of the screen. Custom 버전15: 200 → 96 dp, so the header and
 * the episode list are pulled up and the first episodes show without scrolling on a tablet.
 */
private val CRUMB_TOP = 96.dp

/** Custom 버전19: where the phone series page starts — upright and sideways. */
private val PHONE_CRUMB_TOP_PORTRAIT = 126.dp

/**
 * Custom 버전20: sideways it starts at the content top (was 80 dp).
 * Custom 버전21: sideways the shell lets a title page start at the status bar itself (its floating
 * top-right cluster overlays the page), so no extra top offset is needed here.
 */
private val PHONE_CRUMB_TOP_LANDSCAPE = 0.dp

/** Custom 버전04: from this width the episode list rows take half the page (a tablet / wide window). */
private val WIDE_EPISODES_DP = 600.dp

private const val GROUP_WATCH = 0
private const val GROUP_LIBRARY = 1
private const val GROUP_DETAILS = 3
