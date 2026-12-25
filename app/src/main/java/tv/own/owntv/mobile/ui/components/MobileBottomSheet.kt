package tv.own.owntv.mobile.ui.components

import tv.own.owntv.mobile.ui.nav.windowWidthDp
import tv.own.owntv.mobile.ui.nav.windowHeightDp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.mobile.ui.stage.LocalPhoneUi
import tv.own.owntv.mobile.ui.theme.MobileDimens

/**
 * Custom 버전19: the tallest a list inside the sheet may be, when the sheet itself sets a cap
 * (the phone's half-size subtitle/audio sheet). Null on every ordinary sheet.
 */
val LocalSheetListMax = staticCompositionLocalOf<Dp?> { null }

/** A sheet's list may take at most half the screen: the buttons under it have to stay reachable. */
@Composable
fun sheetListHeight(): Dp {
    LocalSheetListMax.current?.let { return it }
    val width = windowWidthDp()
    val height = windowHeightDp()
    // Half the screen is right in portrait, where the sheet shares the screen with what is behind it.
    // In landscape a phone is only ~400dp tall, so half of it was barely one row — a picker that
    // showed its search field and nothing else. Landscape gets most of the height, because in
    // landscape there is nothing useful to see behind the sheet anyway.
    val fraction = if (height < width) 0.78f else 0.5f
    return (height * fraction).dp
}

/**
 * Custom 버전19: the list height inside the bottom-left floating category panel.
 *
 * On a tablet it is the 버전16 value (62% of the height minus the header/search). On a phone the
 * panel runs from just below the status bar down to just above the bottom navigation bar, so the
 * list gets everything in between — the tighter phone rows (LocalStageTight) then show many more
 * categories than the three fixed entries.
 */
@Composable
fun floatingPanelListHeight(): Dp {
    val h = windowHeightDp()
    val w = windowWidthDp()
    if (!LocalPhoneUi.current) return (h * 0.62f).dp - 100.dp
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // The compact bottom bar on a phone is 38 dp high (StageNavBar / StageWideNavBar), with the
    // shell's 6 dp bottom margin (never less than the gesture inset) and a 4 dp gap above the bar.
    val clearance = 38.dp + maxOf(6.dp, nav) + 4.dp + 4.dp
    val panelMax = (h.dp - top - clearance - 4.dp).coerceAtLeast(140.dp)
    // Handle + header + search in the tight phone panel take about 74 dp.
    return (panelMax - 74.dp).coerceAtLeast(72.dp)
}

/**
 * A sheet body that is allowed to be taller than the sheet it is in.
 *
 * [MobileBottomSheet] hands its content to a plain column with no ceiling, and a column that runs out
 * of room gives its *last* children no height at all — so whatever sits below a list (a search row, a
 * timing nudge, the sixth aspect ratio) silently vanished rather than pushing the sheet taller. The
 * player is where it bit, because the player is always landscape and a phone on its side is barely
 * 400 dp tall.
 *
 * The cap is [sheetListHeight], the one the rest of the app already uses, and the host's nested
 * scroll hands the drag back to the sheet once this has scrolled to its own top.
 */
@Composable
fun SheetScroll(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .heightIn(max = sheetListHeight())
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(MobileDimens.SheetGap),
        content = content,
    )
}

/**
 * The bottom sheet every long-press menu and picker in this app uses.
 *
 * It replaces the TV app's centred popups: a sheet rises into the bottom third of the screen, where
 * a thumb already is, and the system back gesture or a tap outside dismisses it.
 *
 * Calling this does not draw anything here — it hands the sheet to [MobileSheetHost], which draws it
 * at the top of the app's own window. That is what lets it frost the same wallpaper the rest of the
 * app frosts; a separate dialog window cannot.
 *
 * It is drawn as a Stage sheet (`.ph .sheet`): edge to edge, Stage glass, the content laid out with the
 * Stage parts (StageSheetHeader, StageGroupLabel, StageMenuItem). [title] only names the pane for a
 * screen reader; the sheet's own header is a StageSheetHeader in [content].
 *
 * [centered] presents the same sheet as a centred panel instead of a bottom sheet (used by the
 * category browsers); drag-to-dismiss, scrim tap and back all work the same way.
 */
@Composable
fun MobileBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    centered: Boolean = false,
    /** Custom 버전15: a compact panel floating at the bottom-left (the category browsers). */
    floatingLeft: Boolean = false,
    /**
     * Custom 버전19: on a phone, draw this sheet about half the screen (half the width and at most
     * half the height) with compact rows, so the video stays visible around it — used by the
     * subtitle and audio pickers. A tablet keeps the full sheet.
     */
    phoneHalf: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val host = checkNotNull(LocalSheetHost.current) {
        "MobileBottomSheet needs a MobileSheetHost above it"
    }
    val entry = remember { SheetEntry(onDismissRequest, modifier, title, content, centered, floatingLeft, phoneHalf) }
    // The caller recomposes with new lambdas and a new title on every frame it feels like; the entry
    // is the same open sheet throughout, so it is updated in place rather than replaced.
    SideEffect {
        entry.onDismissRequest = onDismissRequest
        entry.modifier = modifier
        entry.title = title
        entry.content = content
        entry.centered = centered
        entry.floatingLeft = floatingLeft
        entry.phoneHalf = phoneHalf
    }
    DisposableEffect(host) {
        host.entries.add(entry)
        onDispose { host.entries.remove(entry) }
    }
}
