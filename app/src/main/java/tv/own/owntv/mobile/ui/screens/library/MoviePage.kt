package tv.own.owntv.mobile.ui.screens.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.metadata.HeadlineTitle
import tv.own.owntv.core.metadata.MetadataCast
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.TrailerKeys
import tv.own.owntv.core.trending.ProviderVariantParser
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.components.jsonList
import tv.own.owntv.mobile.ui.player.rememberResumeGate
import tv.own.owntv.mobile.ui.screens.home.durationText
import tv.own.owntv.mobile.ui.screens.home.formatRating
import tv.own.owntv.mobile.ui.screens.home.formatYear
import tv.own.owntv.mobile.ui.nav.windowHeightDp
import tv.own.owntv.mobile.ui.nav.windowWidthDp
import tv.own.owntv.mobile.ui.shell.LocalTitleChrome
import tv.own.owntv.mobile.ui.stage.LocalPhoneUi
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageButton
import tv.own.owntv.mobile.ui.stage.StageButtonStyle
import tv.own.owntv.mobile.ui.stage.StageCastRow
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.StageLabel
import tv.own.owntv.mobile.ui.stage.StagePoster
import tv.own.owntv.mobile.ui.stage.StageTag
import tv.own.owntv.mobile.ui.stage.StageTitleArt
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageText

/**
 * The movie page: the backdrop across the top (lent to the shell, behind the ‹ pill and the cluster),
 * the TMDB title art — or the title — at 230 dp, "Movies · **category**", the meta line (year · genres ·
 * length · ★ rating, then the quality tags), the plot, Play · Trailer · ⋯, Favourite · versions (Custom
 * 버전11: no Download button), the cast, and "More in <category>" — four more of its posters.
 *
 * Play goes through the Resume playback setting, so a part-watched film offers Resume or Start over; ⋯ is
 * the grid's own options menu; versions searches for the title, as Home's "All versions" does.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MoviePage(
    vm: DetailViewModel,
    onPlay: () -> Unit,
    onOpenItem: (LibraryTab, Long) -> Unit,
    onOpenSearch: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val movie by vm.movie.collectAsStateWithLifecycle()
    val page by vm.titlePage.collectAsStateWithLifecycle()
    val favorite by vm.isFavorite.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val film = movie
    val meta = page.meta
    // Custom 버전19: phone-responsive layout (a tablet keeps every 버전18 size).
    val phone = LocalPhoneUi.current
    val landscape = windowWidthDp() > windowHeightDp()
    // Custom 버전20: a phone held sideways is only ~330 dp tall with the UI zoom — compress the page
    // so title art, plot, the Play button and the poster all sit above the bottom bar at rest.
    val phoneLandscape = phone && landscape
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // The backdrop is the page's, drawn by the shell behind the header and the status bar (`.bdrop` 420).
    val titleChrome = LocalTitleChrome.current
    DisposableEffect(titleChrome) { onDispose { titleChrome?.backdropUrl = null } }
    SideEffect {
        titleChrome?.backdropUrl = film?.let { MetadataImages.backdrop(meta?.backdropPath, size = "w1280") ?: it.backdropUrl ?: it.posterUrl }
        titleChrome?.backdropHeight = 420.dp
        titleChrome?.backdropAlignment = BiasAlignment(0.4f, -0.4f)
    }
    film ?: return

    // The title art is placed from the top of the screen, as drawn, whatever the status bar and header take.
    // Custom 버전21: on a phone held sideways the shell overlays the title page's floating cluster on
    // the content instead of reserving its height above it, so the estimate before the first layout
    // must not add that 48 dp back (the page would otherwise jump down a frame after opening).
    val overlayHeader = phoneLandscape && windowHeightDp() < 600
    val estimatedTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + if (overlayHeader) 0.dp else 48.dp
    var contentTop by remember { mutableStateOf<Dp?>(null) }
    // Custom 버전19: on a phone the content starts higher (150 dp upright, 92 dp sideways) so the
    // poster and the episode list fit above the bottom bar instead of being cut off.
    // Custom 버전20: sideways it starts right at the content top (68 dp), level with the header's
    // bottom, giving the Play button the room it was clipped out of.
    val artTop = when {
        !phone -> ART_TOP
        landscape -> PHONE_ART_TOP_LANDSCAPE
        else -> PHONE_ART_TOP_PORTRAIT
    }
    val topGap = (artTop - (contentTop ?: estimatedTop)).coerceAtLeast(0.dp)
    val scroll = rememberScrollState()
    // The picture fades as the page scrolls up, so the cast never sits over it — straight to the draw phase.
    val fadePx = with(density) { 360.dp.toPx() }
    LaunchedEffect(titleChrome, scroll) {
        snapshotFlow { 1f - scroll.value / fadePx }.collect { titleChrome?.backdropAlpha = it.coerceIn(0f, 1f) }
    }

    // ⋯ is the grid's own menu: the library's view model, pinned to All (there is no folder to move in here).
    val library: LibraryViewModel = koinViewModel()
    DisposableEffect(library) {
        library.select(LibraryTab.MOVIES)
        library.lock(LiveKey.All)
        onDispose { library.unlock() }
    }
    // Collected for the page's whole life: it keeps the library's profile and playlists read, so the menu's
    // actions find them the moment it opens (and it names the film's category in the menu's header).
    val categories by library.categories.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }
    val resumeGate = rememberResumeGate()

    val title = HeadlineTitle.of(film.name)
    val tmdbWins = page.tmdbWins
    val plot = listOf(meta?.overview, film.plot).let { if (tmdbWins) it else it.reversed() }.firstOrNull { !it.isNullOrBlank() }
    val rating = listOf(meta?.rating, film.rating).let { if (tmdbWins) it else it.reversed() }.firstOrNull { it != null && it > 0 }
    val trailer = TrailerKeys.split(meta?.trailerKey).firstOrNull()
    val cast = remember(meta?.castJson) { MetadataCast.parse(meta?.castJson) }

    BoxWithConstraints(modifier.fillMaxSize()) {
    // Custom 버전20: the real viewport height in the composition's dp (UI zoom included) — the
    // poster's 2:3 height is fitted to it so the whole poster stays above the bottom bar.
    val viewportHeight = maxHeight
    Column(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (scroll.value == 0) contentTop = with(density) { coords.positionInWindow().y.toDp() }
            }
            .verticalScroll(scroll)
            .padding(
                start = if (phone) 14.dp else 18.dp,
                end = if (phone) 14.dp else 18.dp,
                top = topGap,
                bottom = if (phone) 16.dp else 22.dp,
            ),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= WIDE_ACTIONS_DP
            // Custom 버전07: the title's own portrait poster — TMDB's where there is one (first when
            // TMDB wins, else the provider's first, as the details sheet picks it), and the
            // provider's poster otherwise.
            val providerPoster = film.posterUrl?.takeIf { it.isNotBlank() }
            val tmdbPoster = MetadataImages.poster(meta?.posterPath)
            val posterUrl = if (tmdbWins) tmdbPoster ?: providerPoster else providerPoster ?: tmdbPoster
            val actions: @Composable (Modifier) -> Unit = { modifier ->
                MovieActions(
                    vm = vm,
                    film = film,
                    title = title,
                    favorite = favorite,
                    trailer = trailer,
                    positionMs = progress?.takeIf { it.durationMs > 1L }?.positionMs ?: 0L,
                    resumeGate = resumeGate,
                    onPlay = onPlay,
                    onOpenSearch = onOpenSearch,
                    onMenu = { menuOpen = true },
                    compact = phoneLandscape,
                    modifier = modifier,
                )
            }
            if (wide && posterUrl != null) {
                // On a tablet the poster fills the right side that the half-width buttons and the
                // left-aligned text leave free, beside the title, plot and buttons.
                // Custom 버전19: on a phone held sideways the same row is used, but the poster is
                // sized so its whole 2:3 card fits above the bottom bar.
                // Custom 버전20: sideways the fit is measured against the actual viewport height.
                val posterWidth = if (phone) {
                    if (landscape) {
                        val room = (viewportHeight - topGap - 8.dp).coerceAtLeast(90.dp)
                        (room / 1.5f * 0.92f).coerceIn(70.dp, 132.dp)
                    } else {
                        val barReserve = 38.dp + maxOf(6.dp, navBottom) + 6.dp + 14.dp
                        val room = (windowHeightDp().dp - artTop - barReserve).coerceAtLeast(120.dp)
                        (room / 1.5f * 0.92f).coerceIn(84.dp, 130.dp)
                    }
                } else {
                    (maxWidth * 0.27f).coerceIn(200.dp, 300.dp)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (phone) 14.dp else 24.dp)) {
                    Column(Modifier.weight(1f)) {
                        MovieHeading(film = film, page = page, title = title, rating = rating?.let(::formatRating), plot = plot, compact = phoneLandscape)
                        actions(Modifier.fillMaxWidth(if (phone) 1f else 0.72f))
                    }
                    DetailPoster(posterUrl = posterUrl, title = title, modifier = Modifier.width(posterWidth))
                }
            } else {
                // Custom 버전19: the narrow layout is a real Column now. Header, buttons and poster
                // were direct children of the BoxWithConstraints (a Box), so on a phone they stacked
                // on top of each other — the poster covered the title and the Play button.
                // On a phone upright the poster is much smaller (about 30% of the width) and sits
                // centred below the buttons.
                val narrowPosterWidth = if (phone) {
                    (maxWidth * 0.30f).coerceIn(96.dp, 132.dp)
                } else {
                    (maxWidth * 0.44f).coerceIn(110.dp, 190.dp)
                }
                Column(Modifier.fillMaxWidth()) {
                    MovieHeading(film = film, page = page, title = title, rating = rating?.let(::formatRating), plot = plot, compact = phoneLandscape)
                    // Custom 버전03: on a wide (tablet) screen Play / Trailer / ⋯ and Favourite /
                    // versions take only half the page's width, aligned with the title on the left.
                    actions(Modifier.fillMaxWidth(if (wide && !phone) 0.5f else 1f))
                    if (posterUrl != null) {
                        // A phone (a narrow portrait window): the poster sits centred under the buttons.
                        Box(Modifier.fillMaxWidth().padding(top = if (phone) 12.dp else 16.dp), contentAlignment = Alignment.Center) {
                            DetailPoster(
                                posterUrl = posterUrl,
                                title = title,
                                modifier = Modifier.width(narrowPosterWidth),
                            )
                        }
                    }
                }
            }
        }
        if (cast.isNotEmpty()) {
            StageLabel(stringResource(R.string.content_media_cast), Modifier.padding(top = 22.dp, bottom = 10.dp))
            StageCastRow(cast)
        }
        if (page.more.isNotEmpty()) {
            StageLabel(stringResource(R.string.content_vod_more_in, page.categoryName.orEmpty()), Modifier.padding(top = 22.dp, bottom = 10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                page.more.forEach { other ->
                    StagePoster(
                        imageUrl = other.posterUrl,
                        title = other.name,
                        rating = other.rating?.takeIf { it > 0 }?.let(::formatRating),
                        onClick = { onOpenItem(LibraryTab.MOVIES, other.id) },
                        modifier = Modifier.weight(1f),
                    )
                }
                // A short category still lays its posters out at a quarter of the row each.
                repeat(MORE_COLUMNS - page.more.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
    }

    if (menuOpen) {
        VodMenu(
            item = VodItem(
                id = film.id,
                name = film.name,
                posterUrl = film.posterUrl,
                year = film.year,
                rating = film.rating,
                sourceId = film.sourceId,
                categoryId = film.categoryId,
                durationSecs = film.durationSecs,
            ),
            tab = LibraryTab.MOVIES,
            selected = LiveKey.All,
            isFavorite = favorite,
            originName = "",
            categories = categories,
            vm = library,
            onDismiss = { menuOpen = false },
        )
    }
}

/**
 * Custom 버전07: the movie page's text block — the title art or title, "Movies · category", the meta
 * line and the plot. It sits in the left column beside the poster on a tablet.
 */
@Composable
private fun MovieHeading(
    film: MovieEntity,
    page: DetailViewModel.TitlePage,
    title: String,
    rating: String?,
    plot: String?,
    /** Custom 버전20: phone sideways — smaller title art, tighter spacing, 2-line plot. */
    compact: Boolean = false,
) {
    val palette = LocalStagePalette.current
    val meta = page.meta
    val phone = LocalPhoneUi.current
    var logoFailed by remember(meta?.logoPath) { mutableStateOf(false) }
    val logo = MetadataImages.logo(meta?.logoPath)?.takeIf { !logoFailed }
    if (logo != null) {
        StageTitleArt(
            url = logo,
            contentDescription = title,
            onFailed = { logoFailed = true },
            modifier = Modifier.fillMaxWidth(0.85f).height(if (compact) 36.dp else if (phone) 64.dp else 84.dp),
        )
    } else {
        Text(
            title,
            style = stageText(if (compact) 26f else 36f, 800, (-1f / 36f).em, lineHeight = 1.02f),
            color = palette.text,
            maxLines = if (compact) 1 else 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
    // "Movies · Disney+ Kids Movies" (`.crumb`): where it sits, the category in the accent.
    Text(
        buildAnnotatedString {
            append(stringResource(R.string.common_nav_movies))
            page.categoryName?.let {
                append(stringResource(R.string.content_epg_bits_separator))
                withStyle(SpanStyle(color = stageAccent.accent, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)) { append(it) }
            }
        },
        style = stageText(13f, 500),
        color = palette.muted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
    MovieMeta(
        parts = listOfNotNull(
            (film.year ?: meta?.year)?.takeIf { it > 0 }?.let(::formatYear),
            jsonList(meta?.genresJson).take(3).takeIf { it.isNotEmpty() }?.joinToString(stringResource(R.string.content_epg_bits_separator)),
            film.durationSecs?.takeIf { it >= 60 }?.let { durationText(it / 60L) },
        ),
        rating = rating,
        tags = ProviderVariantParser.displaySignals(film.name).let { listOfNotNull(it.quality.label) + it.capabilities },
        size = if (compact) 12f else 13f,
    )
    plot?.let {
        Text(
            it,
            style = stageText(13f, 500, lineHeight = 1.5f),
            color = palette.body,
            maxLines = if (compact) 2 else Int.MAX_VALUE,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = if (compact) 4.dp else 10.dp),
        )
    }
}

/**
 * Custom 버전07: Play · Trailer · ⋯ then Favourite · versions, width set by [modifier].
 * Custom 버전11: the Download button is gone — Custom uses no VOD downloads.
 */
@Composable
private fun MovieActions(
    vm: DetailViewModel,
    film: MovieEntity,
    title: String,
    favorite: Boolean,
    trailer: String?,
    positionMs: Long,
    resumeGate: (positionMs: Long, play: (Long) -> Unit) -> Unit,
    onPlay: () -> Unit,
    onOpenSearch: (String) -> Unit,
    onMenu: () -> Unit,
    /** Custom 버전20: phone sideways — tighter top padding so both button rows fit above the bar. */
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Column(modifier) {
        Row(Modifier.padding(top = if (compact) 6.dp else 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StageButton(
                onClick = { resumeGate(positionMs) { vm.play(it, onPlay) } },
                text = stringResource(R.string.content_play),
                icon = MobileIcons.PlayArrow,
                style = StageButtonStyle.PRIMARY,
                modifier = Modifier.weight(1f),
            )
            trailer?.let { key ->
                StageButton(onClick = { context.playTrailer(key) }, text = stringResource(R.string.home_trending_trailer), icon = MobileIcons.PlayCircle)
            }
            val more = stringResource(R.string.content_key_options)
            StageButton(onClick = onMenu, icon = MobileIcons.MoreHoriz, modifier = Modifier.semantics { contentDescription = more })
        }
        Row(Modifier.padding(top = if (compact) 4.dp else 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StageButton(
                onClick = vm::toggleFavorite,
                text = stringResource(R.string.content_favorite),
                icon = if (favorite) MobileIcons.Favorite else MobileIcons.FavoriteBorder,
                modifier = Modifier.weight(1f),
            )
            val versions = stringResource(R.string.home_trending_all_versions)
            StageButton(
                onClick = { onOpenSearch(film.canonicalTitle.ifBlank { title }) },
                icon = MobileIcons.Layers,
                modifier = Modifier.semantics { contentDescription = versions },
            )
        }
    }
}

/**
 * The meta line (`metaLine`): the parts with faint dots between, then ★ and the rating in gold, then the tags.
 * 13 on the movie page, 12.5 on the series page.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MovieMeta(parts: List<String>, rating: String?, tags: List<String>, size: Float = 13f) {
    val muted = LocalStagePalette.current.muted
    val style = stageText(size, 600)
    val dot = stringResource(R.string.content_epg_bits_separator).trim()
    @Composable
    fun Dot() = Text(dot, style = style, color = muted.copy(alpha = 0.5f))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        parts.forEachIndexed { i, part ->
            if (i > 0) Dot()
            Text(part, style = style, color = muted)
        }
        rating?.let {
            if (parts.isNotEmpty()) Dot()
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                StageIcon(MobileIcons.Star, size.dp, RatingGold)
                Text(it, style = style, color = RatingGold)
            }
        }
        tags.forEach { StageTag(it) }
    }
}

/**
 * Where the title art starts, from the top of the screen (`top: 230px` of the frame).
 * Custom 버전03: raised slightly (230 → 204) to sit just under the larger back pill.
 */
private val ART_TOP = 204.dp

/** Custom 버전19: where the phone page content starts — upright and sideways. */
private val PHONE_ART_TOP_PORTRAIT = 150.dp

/** Custom 버전20: sideways it starts at the content top (was 92 dp, which pushed Play under the bar). */
private val PHONE_ART_TOP_LANDSCAPE = 68.dp

/** Custom 버전03: from this width the action buttons take half the page (a tablet / wide window). */
private val WIDE_ACTIONS_DP = 600.dp

/** "More in …" is one row of four posters. */
private const val MORE_COLUMNS = 4

/** The rating's gold, `#ffcc4d`. */
private val RatingGold = Color(0xFFFFCC4D)
