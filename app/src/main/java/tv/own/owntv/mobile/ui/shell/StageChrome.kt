package tv.own.owntv.mobile.ui.shell

import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import tv.own.owntv.mobile.ui.stage.StageEyebrow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.nav.MobileDestination
import tv.own.owntv.mobile.ui.profiles.ProfileAvatar
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.LocalPhoneUi
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.StageRadii
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageGlass
import tv.own.owntv.mobile.ui.stage.stageBottomBarRim
import tv.own.owntv.mobile.ui.stage.stageClickable
import tv.own.owntv.mobile.ui.stage.stageShadow
import tv.own.owntv.mobile.ui.stage.stageText

/**
 * How far the header and the bottom chrome have slid away. The header always rides the scroll (the
 * title lives on the page and leaves with it; back on the way up); the bottom chrome only when the user
 * has Hide while scrolling on. Read in the layout phase, so sliding never recomposes a screen.
 */
@Stable
class ShellChromeState {
    /** 0 = header fully shown … -[headerHeight] = gone. */
    var headerOffset by mutableFloatStateOf(0f)
    var headerHeight by mutableFloatStateOf(0f)

    /** 0 = bottom chrome fully shown … [bottomHeight] = gone. */
    var bottomOffset by mutableFloatStateOf(0f)
    var bottomHeight by mutableFloatStateOf(0f)
    var hideBottomOnScroll = true

    fun reset() {
        headerOffset = 0f
        bottomOffset = 0f
    }

    /**
     * The header's travel is consumed, because the content's top moves with it and would otherwise travel
     * twice; the bottom chrome's is not, since the content's bottom edge moving does not move the list.
     */
    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            val dy = available.y
            val header = (headerOffset + dy).coerceIn(-headerHeight, 0f)
            val consumed = header - headerOffset
            headerOffset = header
            if (hideBottomOnScroll) bottomOffset = (bottomOffset - dy).coerceIn(0f, bottomHeight)
            return Offset(0f, consumed)
        }
    }
}

/**
 * What Home hands the shell. Its backdrop belongs to the page, not to the list, so it is drawn behind
 * the header and the status bar (`.bdrop`); once the hero has scrolled away the header carries its eyebrow
 * and title instead; and the Resume pill sits in the cluster while the hero is in view.
 */
@Stable
class HomeChrome {
    var backdropUrl by mutableStateOf<String?>(null)
    var backdropHeight by mutableStateOf(470.dp)

    /** Where the picture is cropped (`object-position`): Home 62% / 30%, a movie page 70% / 30%. */
    var backdropAlignment by mutableStateOf(BiasAlignment(0.24f, -0.4f))

    /** 1 = the full picture … 0 = gone; read in the draw phase only. */
    var backdropAlpha by mutableFloatStateOf(1f)
    var heading by mutableStateOf<HomeHeading?>(null)
    var resume by mutableStateOf<HomeResume?>(null)
}

data class HomeHeading(val eyebrow: String, val title: String)

data class HomeResume(val name: String, val onClick: () -> Unit)

val LocalHomeChrome = staticCompositionLocalOf<HomeChrome?> { null }

/**
 * A title page (a film, a show) lends the shell its backdrop the same way Home does. Its own
 * holder, not Home's: on the way back the two pages are briefly both alive, and one clearing the other's
 * picture would leave Home without its own.
 */
val LocalTitleChrome = staticCompositionLocalOf<HomeChrome?> { null }

/**
 * A place's own crumb (Live TV's "‹ **Sky Cinema** · 9 channels"): the [accent] part, the muted [rest] after a dot,
 * and what a tap opens (the categories). Set by the place while it is on screen.
 */
data class PageCrumb(
    val accent: String?,
    val rest: String?,
    val chevron: Boolean = true,
    val owner: Any? = null,
    /** A line the page styles itself, drawn instead of accent · rest (Downloads: "USB drive · **57.6 GB free** of 57.7 GB"). */
    val styled: androidx.compose.ui.text.AnnotatedString? = null,
    /** The back stack entry of the page that set it ([ProvidePageCrumb] fills it in). */
    val entryId: String? = null,
    /**
     * Custom 버전08: something drawn right after the accent inside the crumb line itself — the
     * Live TV header's 라디오 tab, so it sits flush against the category word (`‹ 모든 채널 · 라디오`)
     * and takes its own taps. Unlike [trailing] it lives in the crumb row's spacing.
     */
    val afterAccent: (@Composable () -> Unit)? = null,
    /**
     * Custom 버전06: something drawn beside the crumb on the same line — the Live TV header's Radio
     * tab — outside the crumb's own tap target, so it takes its own taps (opening the category sheet
     * stays the crumb's job). Kept before [onClick] so the trailing-lambda call sites still name the
     * tap action.
     */
    val trailing: (@Composable () -> Unit)? = null,
    val onClick: () -> Unit,
)

/**
 * Lend the shell [crumb] while this place is on screen. Leaving clears it only if it is still this place's: during
 * a tab switch the next place sets its own crumb before this one is disposed, and clearing that left Live TV
 * without a crumb after Movies.
 */
@Composable
fun ProvidePageCrumb(crumb: (owner: Any) -> PageCrumb) {
    val holder = LocalPageCrumb.current
    val owner = remember { Any() }
    // A place being left keeps its crumb until it is disposed, after the next page is already on screen;
    // the entry is what lets the shell show it on its own page only (Home showed Live TV's, then jumped).
    val entryId = (androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner.current as? androidx.navigation.NavBackStackEntry)?.id
    androidx.compose.runtime.SideEffect { holder.value = crumb(owner).copy(entryId = entryId) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (holder.value?.owner === owner) holder.value = null } }
}

val LocalPageCrumb = staticCompositionLocalOf<MutableState<PageCrumb?>> { mutableStateOf(null) }

/**
 * Custom 버전06: what a category page lends the bottom bar's back button (↶): whether it is inside a
 * sub-category (so there is a step back), and what that step does. The bar falls back to Back /
 * Home when [canGoUp] is false or no page has set one.
 */
data class BackUp(val owner: Any, val canGoUp: Boolean, val onUp: () -> Unit)

val LocalBackUp = staticCompositionLocalOf<MutableState<BackUp?>> { mutableStateOf(null) }

/**
 * Custom 버전06: tell the shell what the bottom bar's back button does inside this page. Call it
 * wherever the page's selection is known; leaving the composition takes the action away again.
 */
@Composable
fun ProvideBackUp(canGoUp: Boolean, onUp: () -> Unit) {
    val holder = LocalBackUp.current
    val owner = remember { Any() }
    val latestCan by rememberUpdatedState(canGoUp)
    val latestOnUp by rememberUpdatedState(onUp)
    SideEffect { holder.value = BackUp(owner, latestCan, latestOnUp) }
    DisposableEffect(owner) { onDispose { if (holder.value?.owner === owner) holder.value = null } }
}

/** Where the shell hears that a page is drawn ([ReportShownPage]); its header follows that page. */
val LocalShownEntry = staticCompositionLocalOf<(androidx.navigation.NavBackStackEntry, Boolean) -> Unit> { { _, _ -> } }

/**
 * Tell the shell [entry]'s page is drawn — once, when it arrives, so a page leaving never claims the header back —
 * and that it is gone, when it leaves the screen.
 */
@Composable
fun ReportShownPage(entry: androidx.navigation.NavBackStackEntry) {
    val report = LocalShownEntry.current
    androidx.compose.runtime.DisposableEffect(entry.id) {
        report(entry, true)
        onDispose { report(entry, false) }
    }
}

/**
 * `.bdrop`: the picture across the top, cropped at 62% / 30%, dissolving into the page from 45% up (light
 * fades earlier: 0 → 28% at 38% → 100% at 78%), with the 55% → 0 page wash over its top 30%.
 */
@Composable
fun HomeBackdrop(chrome: HomeChrome) {
    val url = chrome.backdropUrl ?: return
    val palette = LocalStagePalette.current
    val mask = if (palette.isLight) {
        Brush.verticalGradient(0f to Color.Black, 0.22f to Color.Black, 0.62f to Color.Black.copy(alpha = 0.28f), 1f to Color.Transparent)
    } else {
        Brush.verticalGradient(0f to Color.Black, 0.55f to Color.Black, 1f to Color.Transparent)
    }
    val wash = Brush.verticalGradient(0f to palette.wash.copy(alpha = 0.55f), 0.3f to palette.wash.copy(alpha = 0f))
    Box(
        Modifier
            .fillMaxWidth()
            .height(chrome.backdropHeight)
            .graphicsLayer {
                alpha = chrome.backdropAlpha
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                drawRect(mask, blendMode = BlendMode.DstIn)
                drawRect(wash)
            },
    ) {
        AsyncImage(url, contentDescription = null, contentScale = ContentScale.Crop, alignment = chrome.backdropAlignment, modifier = Modifier.fillMaxSize())
    }
}

/** Home's heading in the header: the eyebrow, then the title in 22 / 800. */
@Composable
private fun HomeHeadingText(heading: HomeHeading) {
    Column {
        StageEyebrow(heading.eyebrow)
        Text(
            heading.title,
            style = stageText(22f, 800, lineHeight = 1.2f),
            color = LocalStagePalette.current.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/**
 * Custom 버전05: the bottom bar and the player chrome share one neutral, colorless translucent glass
 * — a quiet black tint with a crisp white hairline rim, no lavender — so the page or the picture
 * shows through while white glyphs stay crisp.
 */
internal val GlassFill = Color.Black.copy(alpha = 0.24f)
internal val GlassRim = Color.White.copy(alpha = 0.16f)
internal val GlassActiveTile = Color.White.copy(alpha = 0.16f)
internal val GlassInk = Color.White.copy(alpha = 0.82f)
internal val GlassInkActive = Color.White

/** A colorless translucent glass pane: the same fill and rim the player's dock uses (버전05). */
private fun Modifier.glassBar(shape: Shape): Modifier =
    this
        .clip(shape)
        .background(GlassFill, shape)
        .border(1.dp, GlassRim, shape)

/**
 * The bottom bar (`.ph .nav`): a floating colorless translucent glass capsule, 42 dp (37 icons only),
 * its items 34 dp on a 12 dp radius. Custom 버전05: even slimmer than 버전04, Home at the far left
 * and Search at the far right (where More used to be); the middle tabs keep their Korean labels. The
 * current place is white on a soft-white tile with a 4 dp dot under it. A tap on the current place
 * sends its list to the top, as does a long press on any place.
 */
@Composable
fun StageNavBar(
    destinations: List<MobileDestination>,
    current: MobileDestination?,
    labels: Boolean,
    onSearch: () -> Unit,
    onClick: (MobileDestination) -> Unit,
    onLongClick: (MobileDestination) -> Unit,
    modifier: Modifier = Modifier,
    /** Custom 버전08/11: the 🔙 `뒤로` back button — since 버전11 right of 파일, before Search. */
    onBack: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(StageRadii.BottomBar)
    val searchLabel = stringResource(R.string.common_nav_search)
    val backLabel = stringResource(R.string.nav_back_label)
    // Custom 버전19: a phone's slim bar is a little shorter and its glyphs smaller.
    val phone = LocalPhoneUi.current
    Row(
        modifier
            .fillMaxWidth()
            .height(if (labels) (if (phone) 38.dp else 42.dp) else (if (phone) 34.dp else 37.dp))
            .glassBar(shape)
            // Custom 버전20: the whole pill's outer rim is a soft white glass rim (was lime green).
            .stageBottomBarRim(StageRadii.BottomBar)
            .padding(horizontal = if (phone) 2.dp else 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        destinations.forEach { destination ->
            val on = destination == current
            val label = stringResource(destination.barLabelRes)
            // Custom 버전20: every place carries its label when labels are on — Home (🏠) included
            // (홈), so the left end matches 실시간 TV / 영화 / 시리즈 / 파일 / 뒤로.
            val showLabel = labels
            val interaction = remember { MutableInteractionSource() }
            // Each place takes an equal share of the bar (64 dp in English) so a longer word —
            // "Startseite", "Programmführer" — has the room there is before it has to shrink.
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(if (labels) (if (phone) 30.dp else 34.dp) else (if (phone) 26.dp else 30.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .then(if (on) Modifier.background(GlassActiveTile) else Modifier)
                        // Custom 버전20: the 버전19 Home-only mint rim is reverted — no per-tab rim;
                        // only the whole pill's soft white glass rim remains.
                        // Custom 버전11: the selected tab keeps only its clean grey pill fill and white
                        // ink — no coloured rim on individual tabs (the rim is on the whole pill now).
                        .stageClickable(interaction, { onClick(destination) }, { onLongClick(destination) }, Role.Tab)
                        .semantics {
                            selected = on
                            if (!showLabel) contentDescription = label
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
                ) {
                    val tint = if (on) GlassInkActive else GlassInk
                    StageIcon(destination.icon, if (phone) 16.dp else 18.dp, tint)
                    if (showLabel) {
                        // Any language, any text size: a two-word label may take a second line, and a label
                        // still too wide shrinks (to 7 sp) before it would cut a word (German at 130%).
                        BasicText(
                            label,
                            style = stageText(if (phone) 8.5f else 9f, 700, lineHeight = 1f).copy(color = tint, textAlign = TextAlign.Center),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = TextAutoSize.StepBased(minFontSize = if (phone) 6.5.sp else 7.sp, maxFontSize = if (phone) 8.5.sp else 9.sp, stepSize = 0.25.sp),
                            modifier = Modifier.padding(horizontal = 1.dp),
                        )
                    }
                }
                // `.it.on::after`: 4 dp, 1 dp above the bottom edge, glowing.
                if (on) {
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 1.dp)
                            .stageShadow(GlassInkActive, 6.dp, shape = CircleShape)
                            .size(4.dp)
                            .background(GlassInkActive, CircleShape),
                    )
                }
            }
        }
        // Custom 버전11: [🔙 뒤로] moved from the far left to just right of [파일], still in the same
        // weighted cell as the tabs, right before the search glyph.
        if (onBack != null) {
            NavBackItem(label = backLabel, labels = labels, onBack = onBack)
        }
        // 🔍 moved from the far left to the far right, where More (더보기) used to be.
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            val interaction = remember { MutableInteractionSource() }
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(if (labels) (if (phone) 30.dp else 34.dp) else (if (phone) 26.dp else 30.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .stageClickable(interaction, onSearch, null, Role.Button)
                    .semantics { if (!labels) contentDescription = searchLabel },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
            ) {
                StageIcon(MobileIcons.Search, if (phone) 16.dp else 18.dp, GlassInk)
                // Custom 버전20: 검색 label under the 🔍 so the right end matches the labelled tabs.
                if (labels) {
                    BasicText(
                        searchLabel,
                        style = stageText(if (phone) 8.5f else 9f, 700, lineHeight = 1f).copy(color = GlassInk, textAlign = TextAlign.Center),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(minFontSize = if (phone) 6.5.sp else 7.sp, maxFontSize = if (phone) 8.5.sp else 9.sp, stepSize = 0.25.sp),
                        modifier = Modifier.padding(horizontal = 1.dp),
                    )
                }
            }
        }
    }
}

/**
 * The wide bottom bar (a tablet, or a phone held sideways): a slim colorless translucent glass capsule
 * spanning the width of the screen along the bottom (Custom 버전05: more compact than 버전04). Home (🏠)
 * sits at the far left and Search (🔍) at the far right, both icon-only; the places in between carry
 * their short label beside the icon so passengers can find them. The current place sits on a soft-white
 * tile with white glyphs, the same highlight as the phone's bar.
 *
 * [compact] (a phone held sideways): Custom 버전20 — on a phone each place carries its short Korean
 * label under the icon (홈 · 실시간 TV · 영화 · 시리즈 · 파일 · 뒤로 · 검색); a non-phone narrow
 * split-screen falls back to the icon-only bar so nothing is cramped. Each labelled item takes room
 * in proportion to its word's length, so "실시간 TV" is not squeezed into the same cell as "영화".
 */
@Composable
fun StageWideNavBar(
    destinations: List<MobileDestination>,
    current: MobileDestination?,
    compact: Boolean,
    onSearch: () -> Unit,
    onClick: (MobileDestination) -> Unit,
    onLongClick: (MobileDestination) -> Unit,
    modifier: Modifier = Modifier,
    /** Custom 버전08/11: the 🔙 `뒤로` back button — since 버전11 right of 파일, before Search. */
    onBack: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(StageRadii.BottomBar)
    val searchLabel = stringResource(R.string.common_nav_search)
    val backLabel = stringResource(R.string.nav_back_label)
    // Custom 버전19: on a phone the wide bar is a little shorter and its glyphs slightly smaller.
    val phone = LocalPhoneUi.current
    // Custom 버전20: on a phone held sideways (the compact wide bar) every item carries its short
    // Korean label under the icon — 홈 · 실시간 TV · 영화 · 시리즈 · 파일 · 뒤로 · 검색. A tablet
    // keeps its labelled (beside the icon) or icon-only layout unchanged.
    val stacked = compact && phone
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(if (compact) (if (phone) 40.dp else 42.dp) else (if (phone) 44.dp else 48.dp))
            .glassBar(shape)
            // Custom 버전20: the whole pill's outer rim is a soft white glass rim (was lime green).
            .stageBottomBarRim(StageRadii.BottomBar),
    ) {
        // A label beside every icon needs a tablet's width; compact and narrow windows keep icons only
        // (except a phone held sideways, whose stacked label fits under every glyph).
        val labelled = !compact && maxWidth >= 720.dp
        val roomy = labelled && maxWidth >= 1000.dp
        val iconSize = when {
            stacked -> 15.dp
            compact -> if (phone) 16.dp else 18.dp
            roomy -> 20.dp
            labelled -> 18.dp
            else -> 19.dp
        }
        val itemHeight = when {
            stacked -> 32.dp
            compact -> if (phone) 28.dp else 32.dp
            roomy -> 38.dp
            labelled -> 34.dp
            else -> 32.dp
        }
        val iconOnlyWidth = when {
            compact -> if (phone) 34.dp else 36.dp
            labelled -> 40.dp
            else -> 38.dp
        }
        val labelSize = if (roomy) 11.5f else if (stacked) 8.5f else 10f
        val gap = when {
            roomy -> 4.dp
            labelled -> 3.dp
            else -> 0.dp
        }
        val itemPad = when {
            roomy -> 8.dp
            labelled -> 5.dp
            else -> 0.dp
        }
        Row(
            Modifier
                .fillMaxSize()
                .padding(horizontal = if (roomy) 8.dp else if (phone) 3.dp else 4.dp),
            horizontalArrangement = Arrangement.spacedBy(if (roomy) 3.dp else if (phone) 1.5.dp else 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            destinations.forEach { destination ->
                val label = stringResource(destination.labelRes)
                // Custom 버전20: on the phone's sideways bar (stacked) even 🏠 keeps its 홈 label;
                // on a tablet 🏠 stays icon-only and every other place keeps its label beside the icon.
                val withLabel = if (stacked) true else labelled && destination != MobileDestination.HOME
                WideNavItem(
                    icon = destination.navIcon,
                    label = label,
                    on = destination == current,
                    labelled = withLabel,
                    stacked = stacked,
                    iconSize = iconSize,
                    labelSize = labelSize,
                    itemHeight = itemHeight,
                    gap = gap,
                    horizontalPadding = itemPad,
                    modifier = when {
                        stacked -> Modifier.weight(1f)
                        withLabel -> Modifier.weight((label.length + 4).toFloat())
                        labelled -> Modifier.width(iconOnlyWidth)
                        else -> Modifier.weight(1f)
                    },
                    onTap = { onClick(destination) },
                    onLongClick = { onLongClick(destination) },
                )
            }
            // Custom 버전11: [🔙 뒤로] sits just right of [파일], before the search glyph. A labelled
            // bar gives it the same weighted cell as the two-letter tabs beside it; an icon-only bar
            // gives it the same equal share as every place.
            if (onBack != null) {
                WideNavItem(
                    icon = MobileIcons.WindowBack,
                    label = backLabel,
                    on = false,
                    labelled = if (stacked) true else labelled,
                    stacked = stacked,
                    iconSize = iconSize,
                    labelSize = labelSize,
                    itemHeight = itemHeight,
                    gap = gap,
                    horizontalPadding = itemPad,
                    modifier = if (stacked) Modifier.weight(1f) else if (labelled) Modifier.weight((backLabel.length + 4).toFloat()) else Modifier.weight(1f),
                    onTap = onBack,
                    role = Role.Button,
                )
            }
            // 🔍 at the far right (Custom 버전04: was at the far left).
            WideNavItem(
                icon = MobileIcons.Search,
                label = searchLabel,
                on = false,
                labelled = stacked,
                stacked = stacked,
                iconSize = iconSize,
                labelSize = labelSize,
                itemHeight = itemHeight,
                gap = gap,
                horizontalPadding = itemPad,
                modifier = if (stacked) Modifier.weight(1f) else if (labelled) Modifier.width(iconOnlyWidth) else Modifier.weight(1f),
                onTap = onSearch,
                role = Role.Button,
            )
        }
    }
}

@Composable
private fun WideNavItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    on: Boolean,
    labelled: Boolean,
    iconSize: Dp,
    labelSize: Float,
    itemHeight: Dp,
    gap: Dp,
    horizontalPadding: Dp,
    /** Custom 버전20: a phone held sideways — the label sits under the icon in every cell. */
    stacked: Boolean = false,
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    role: Role = Role.Tab,
) {
    val interaction = remember { MutableInteractionSource() }
    val tint = if (on) GlassInkActive else GlassInk
    val cell = modifier
        .height(itemHeight)
        .clip(RoundedCornerShape(12.dp))
        .then(if (on) Modifier.background(GlassActiveTile) else Modifier)
        // Custom 버전20: no per-tab rim (the 버전19 Home-only mint rim is reverted); only the whole
        // pill's soft white glass rim remains.
        // Custom 버전11: the selected tab keeps only its clean grey pill fill and white ink.
        .stageClickable(interaction, onTap, onLongClick, role)
        .semantics {
            selected = on
            if (!labelled) contentDescription = label
        }
        .padding(horizontal = horizontalPadding)
    val glyph: @Composable () -> Unit = {
        StageIcon(icon, iconSize, tint)
        if (labelled) {
            BasicText(
                label,
                style = stageText(labelSize, 700, lineHeight = if (stacked) 1f else 1.05f)
                    .copy(color = tint, textAlign = if (stacked) TextAlign.Center else TextAlign.Start),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = if (stacked) 6.5.sp else 8.sp,
                    maxFontSize = labelSize.sp,
                    stepSize = 0.25.sp,
                ),
                modifier = if (stacked) Modifier.padding(horizontal = 1.dp) else Modifier,
            )
        }
    }
    if (stacked) {
        Column(
            cell,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
        ) { glyph() }
    } else {
        Row(
            cell,
            horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) { glyph() }
    }
}

/** More is the four tiles (`more`); everything else keeps its own icon. */
private val MobileDestination.navIcon
    get() = if (this == MobileDestination.MORE) MobileIcons.Tiles else icon

/**
 * Custom 버전28: the largest a page's header title may be. On the real tablet photo the `영화` title
 * (34 sp) towered over the 36 dp top-left icon cluster and sat lower than it; at 22 sp bold on the
 * cluster's centre line the title matches the height of the icon buttons beside it.
 */
internal const val HEADER_TITLE_MAX_SP = 22f

/**
 * The page header (`.hdr`): the page's own title with the top-right [cluster] beside it, and
 * under it the crumb — "‹ where you came from" on a pushed page, which goes back when tapped (the
 * title names the page, the crumb says where from). Home has no title, only its [heading] once scrolled;
 * a detail page has only the crumb. A title page ([backPill]: a film, a show) has neither — only the
 * cluster over its own backdrop, and the page names itself below. Custom 버전10: the round `<` back pill
 * that used to sit at the top-left of a title page is gone — the bottom bar's [창+화살표 뒤로] button
 * already goes back.
 *
 * Custom 버전28: the title is vertically centred on the icon cluster's centre line
 * ([Alignment.CenterVertically], line height 1.0, no font padding) and capped at
 * [HEADER_TITLE_MAX_SP] (22 sp), so `영화` / `드라마·예능` / `실시간 TV` line up with the
 * `• · YouTube · 카카오내비 · N · +` chips instead of standing over them.
 */
@Composable
fun StagePageHeader(
    title: String?,
    backLabel: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    heading: HomeHeading? = null,
    crumb: PageCrumb? = null,
    backPill: Boolean = false,
    titleSize: Float = 28f,
    inlineCrumb: Boolean = false,
    cluster: @Composable () -> Unit,
) {
    val palette = LocalStagePalette.current
    // Custom 버전19: a phone's page header sits closer to the edges.
    val phone = LocalPhoneUi.current
    // Custom 버전28: capped to the icon cluster's visual height (see HEADER_TITLE_MAX_SP).
    val headerTitleSize = titleSize.coerceAtMost(HEADER_TITLE_MAX_SP)
    if (backPill) {
        // Custom 버전10: the round `<` back pill at the top-left of a film's or show's detail page is
        // removed (the bottom bar's [창+화살표 뒤로] button already goes back). Only the cluster stays
        // — the page's content still sits at its own offset below (ART_TOP / CRUMB_TOP), so nothing
        // moves up under the status bar.
        // Custom 버전26: the cluster moved to the TOP-LEFT (under the status-bar clock) so the
        // top-right corner stays completely free for the Mini HUD overlay.
        Box(modifier.fillMaxWidth().padding(start = if (phone) 12.dp else 16.dp, end = if (phone) 12.dp else 16.dp)) {
            Box(Modifier.align(Alignment.TopStart).padding(top = if (phone) 8.dp else 12.dp)) { cluster() }
        }
        return
    }
    Column(modifier.fillMaxWidth().padding(start = if (phone) 12.dp else 16.dp, end = if (phone) 12.dp else 16.dp, top = if (phone) 8.dp else 12.dp)) {
        Row(
            // Custom 버전28: the title sits on the icon cluster's centre line on every page
            // (was Alignment.Top for a place page, which left `영화` hanging below the chips).
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Custom 버전26: the shortcut + Settings cluster moved from the top-right to the
            // TOP-LEFT, so the whole top-right corner belongs to the Mini HUD overlay. It comes
            // first and keeps its own width; the title beside it shrinks rather than being cut.
            cluster()
            // A title too long for the rest ("Programmübersicht" at a large font) shrinks rather
            // than being cut. Home's scrolled heading shares the row. A pushed page's way back
            // ("‹ More") sits ABOVE its title (`header(…, { back })`); a place's own crumb sits below.
            Column(Modifier.weight(1f)) {
                if (backLabel != null) {
                    val interaction = remember { MutableInteractionSource() }
                    Row(
                        Modifier
                            .padding(bottom = 4.dp)
                            .stageClickable(interaction, onBack, null)
                            .semantics { contentDescription = backLabel },
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StageIcon(MobileIcons.ArrowBack, 13.dp, palette.muted)
                        // `.crumb` is muted 500; only a bold part (a category) takes the accent.
                        Text(backLabel, style = stageText(13f, 500), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (heading != null) {
                    HomeHeadingText(heading)
                } else if (title != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BasicText(
                            title,
                            style = stageText(headerTitleSize, 800, (-0.6f / 28f).em, lineHeight = 1f).copy(
                                color = palette.text,
                                // Custom 버전28: no extra top/bottom font padding — the glyph box is
                                // centred exactly on the cluster's centre line.
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = headerTitleSize.sp, stepSize = 0.5.sp),
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (inlineCrumb && crumb != null) PageCrumbRow(crumb, Modifier.weight(1f, fill = false))
                    }
                }
            }
        }
        if (crumb != null && !(inlineCrumb && title != null && heading == null)) PageCrumbRow(crumb, Modifier.padding(top = 5.dp))
    }
}

/** The crumb line (`.crumb`): ‹, the accent part, then the muted rest — under the title, or beside it sideways. */
@Composable
private fun PageCrumbRow(crumb: PageCrumb, modifier: Modifier = Modifier) {
    val palette = LocalStagePalette.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val styled = crumb.styled
        Row(
            // The crumb yields to [trailing] (Live TV's Radio chip) when the name is long.
            Modifier.weight(1f, fill = false).stageClickable(interaction, crumb.onClick, null),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The TV Guide's crumb has none: it is a place, not a way back.
            if (crumb.chevron) StageIcon(MobileIcons.ArrowBack, 13.dp, palette.muted)
            if (styled != null) {
                Text(styled, style = stageText(13f, 500), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                val accent = crumb.accent
                if (!accent.isNullOrEmpty()) {
                    Text(
                        accent, style = stageText(13f, 700), color = stageAccent.accent,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                    )
                }
                // Custom 버전08: the page's own inline tab right after the accent (Live TV's 라디오).
                crumb.afterAccent?.invoke()
                crumb.rest?.let { Text(stringResource(R.string.content_epg_bits_separator).trimStart() + it, style = stageText(13f, 500), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        // Custom 버전06: a page's own control beside the crumb (Live TV's Radio tab).
        crumb.trailing?.invoke()
    }
}

/**
 * Custom 버전08: the bottom bar's back button — the window-back glyph ([MobileIcons.WindowBack])
 * with the short `뒤로` word, in the same weighted cell and layout as the slim bar's places so its
 * icon size, word size, spacing and vertical centre line up with the neighbouring tabs. Icon only
 * when the bar's labels are off.
 */
@Composable
private fun RowScope.NavBackItem(
    label: String,
    labels: Boolean,
    onBack: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val phone = LocalPhoneUi.current
    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .fillMaxWidth()
                .height(if (labels) (if (phone) 30.dp else 34.dp) else (if (phone) 26.dp else 30.dp))
                .clip(RoundedCornerShape(12.dp))
                .stageClickable(interaction, onBack, null, Role.Button)
                .semantics { if (!labels) contentDescription = label },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
        ) {
            StageIcon(MobileIcons.WindowBack, if (phone) 16.dp else 18.dp, GlassInk)
            if (labels) {
                BasicText(
                    label,
                    style = stageText(if (phone) 8.5f else 9f, 700, lineHeight = 1f).copy(color = GlassInk, textAlign = TextAlign.Center),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = if (phone) 6.5.sp else 7.sp, maxFontSize = if (phone) 8.5.sp else 9.sp, stepSize = 0.25.sp),
                    modifier = Modifier.padding(horizontal = 1.dp),
                )
            }
        }
    }
}

/**
 * The top-LEFT cluster (`.cl`), Custom 버전27: a tiny stealth mint dot (`•`) at the FAR LEFT, then
 * the quick-launch shortcut icons (`YouTube · 카카오내비 · N · +`) — the cluster stays in the
 * top-left so the corner stays completely free for the Mini HUD overlay. Custom 버전26 removed the
 * Cast button (화면공유) and the orange ⚡ profile tile; Custom 버전27 replaced the white gear with
 * the hidden dot: a short tap does nothing and only a ~1.5 s hold opens More → Settings.
 *
 * [leading] holds the quick-launch chips (and the `+` chip); [trailing] holds Home's Resume pill
 * while its hero is in view (it gives up width first, so the dot never leaves the screen).
 */
@Composable
fun ShellCluster(
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    leading: @Composable RowScope.() -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        // Custom 버전27: `•` · YouTube · 카카오내비 · N · `+` — the hidden dot comes FIRST.
        HiddenSettingsDot(onLongPress = onSettings)
        leading()
        trailing()
    }
}

/**
 * Custom 버전27: how long the hidden dot must be held before the Settings/More menu opens (1.5 s).
 * A shorter tap does nothing — passengers cannot open settings by accident.
 */
internal const val HIDDEN_SETTINGS_HOLD_MS = 1_500L

/** Custom 버전27: the stealth dot's visible diameter — a tiny mint point (7 dp). */
private val HiddenDotSize = 7.dp

/** Custom 버전27: subtle mint (#4ADE80 at ~80 %) that reads on both the dark and light header. */
private val HiddenDotColor = Color(0xCC4ADE80)

/**
 * Custom 버전27: the stealth Settings button the owner chose — "4번 — 아주 작은 민트/흰 점 (기사님만
 * 아는 숨은 버튼)". It replaces the white gear and sits at the FAR LEFT of the top-left cluster.
 *
 * Only a ~1.5 s hold (with the usual long-press haptic tick) opens the same More/Settings menu the
 * gear/avatar used to open; a short tap does nothing at all. The dot itself is 7 dp, but its
 * transparent touch target is a full 36 dp so the driver can press it reliably while passengers
 * never notice it.
 */
@Composable
private fun HiddenSettingsDot(onLongPress: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val description = stringResource(R.string.common_nav_more)
    val latestOnLongPress by rememberUpdatedState(onLongPress)
    Box(
        Modifier
            .size(36.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val releasedEarly = awaitReleasedBefore(HIDDEN_SETTINGS_HOLD_MS, down.id)
                    if (!releasedEarly) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        latestOnLongPress()
                        // Swallow the rest of the hold so lifting the finger does nothing more.
                        waitForUpOrCancellation()
                    }
                }
            }
            .semantics {
                contentDescription = description
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(HiddenDotSize)
                .clip(CircleShape)
                .background(HiddenDotColor),
        )
    }
}

/**
 * Waits up to [timeoutMs] while the pointer [pointerId] stays down. Returns true when the finger
 * lifted (or the gesture was cancelled) before the timeout, false when the full hold elapsed with
 * the finger still down.
 */
private suspend fun AwaitPointerEventScope.awaitReleasedBefore(timeoutMs: Long, pointerId: PointerId): Boolean {
    val released = withTimeoutOrNull(timeoutMs) {
        var stillDown = true
        while (stillDown) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == pointerId }
            stillDown = change?.pressed == true
        }
        true
    }
    return released == true
}

/**
 * `.av`: the profile as a 32 dp circle — its own picture (the drawn tile or a photo), or with none its
 * initial on a warm gradient. A tap opens More. More's profile card draws it at 44 dp and the
 * profile chooser at 104, neither with a tap of its own; the initial is 0.41 of the circle.
 */
@Composable
internal fun ShellAvatar(profile: ProfileEntity?, onClick: (() -> Unit)?, diameter: androidx.compose.ui.unit.Dp = 32.dp) {
    val interaction = remember { MutableInteractionSource() }
    val more = stringResource(R.string.common_nav_more)
    val modifier = Modifier
        .size(diameter)
        .clip(CircleShape)
        .then(if (onClick != null) Modifier.stageClickable(interaction, onClick, null).semantics { contentDescription = more } else Modifier)
    if (profile != null && (profile.avatarId >= 0 || !profile.avatarPath.isNullOrBlank())) {
        ProfileAvatar(profile.avatarId, modifier, profile.avatarPath.orEmpty())
    } else {
        Box(
            modifier.drawBehind {
                drawRect(Brush.linearGradient(listOf(Color(0xFFFFB35C), Color(0xFFFF5F7A)), Offset.Zero, Offset(size.width, size.height)))
            },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                profile?.name?.firstOrNull()?.uppercase().orEmpty(),
                style = stageText(if (diameter == 32.dp) 14f else diameter.value * 0.41f, 800, lineHeight = 1f),
                color = Color(0xFF2A0D12),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
