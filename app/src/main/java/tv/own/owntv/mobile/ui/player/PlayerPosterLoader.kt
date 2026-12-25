package tv.own.owntv.mobile.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import tv.own.owntv.mobile.ui.stage.LocalPhoneUi

/** How long a film's or episode's poster stays over the picture as playback begins
 *  (Custom 버전03; Custom 버전04 raised it from 2 s to 3 s). */
internal const val POSTER_HOLD_MS = 3_000L

/** The soft fade from the poster into the picture. */
internal const val POSTER_FADE_MS = 420

/**
 * The loading poster: the film's or show's poster centred in a framed card over a darkened, blurred
 * copy of itself, with a spinner underneath, shown while a film or episode starts playing.
 *
 * Custom 버전03/04/05/19 built this up from a small card to 70 % of the viewport; Custom 버전22 put
 * it in the band right above the centre transport capsule, which on a short phone held sideways left
 * only a sliver of room (about 50 dp up, the poster was the tiny pill-shaped card).
 *
 * **Custom 버전24** — the owner's direction: the loading poster is the **same big 2:3 card as the
 * left list's preview poster** (the BAD DAY card, sharing its width rule), with a clean 12 dp
 * rounded corner instead of a pill, and it sits **dead centre on the `||` capsule** — covering the
 * capsule is fine while loading. [PlayerScreen] draws it after [PlayerControls] so it is on top of
 * the capsule; when the hold ends it fades out (posterShowing = false) and the pause button is right
 * there again. The spinner never sits behind the poster: it goes just **below** the poster when the
 * band between the top dock and the bottom seek dock has room (lifting the poster off dead centre
 * a little if that is what makes the room), and beside the poster's right edge when the phone is
 * too short for that (e.g. a tall title logo pushing the top dock down).
 *
 * Drawn only while [posterUrl] is a real address — a title without one goes straight to the picture.
 */
@Composable
internal fun PlayerPosterLoader(
    posterUrl: String,
    title: String,
    /** The room the left list panel takes (its width plus its margin); the poster centres in what
     *  is left — the same area the transport capsule is centred in. */
    startInset: Dp = 0.dp,
    /** The measured chrome (top dock bottom, bottom dock top), px in the player's root box.
     *  Null / 0 = not measured yet, which falls back to the screen's own edges. */
    layoutMetrics: PlayerLayoutMetrics? = null,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.background(Color(0xFF07090B))) {
        val density = LocalDensity.current
        val phone = LocalPhoneUi.current
        val portrait = maxHeight >= maxWidth
        val heightPx = constraints.maxHeight
        // The top dock's bottom edge and the bottom dock's top edge, from the real laid-out chrome.
        val topDockBottom = layoutMetrics?.topDockBottomPx?.takeIf { it in 1..heightPx }
            ?.let { with(density) { it.toDp() } } ?: 0.dp
        val bottomDockTop = layoutMetrics?.bottomDockTopPx?.takeIf { it in 1..heightPx }
            ?.let { with(density) { it.toDp() } } ?: maxHeight
        val margin = 4.dp
        val bandTop = topDockBottom + margin
        val bandBottom = bottomDockTop - margin
        val band = (bandBottom - bandTop).coerceAtLeast(0.dp)

        // Custom 버전24: the same width rule as PlayerScreen's SidePreviewCard — the loading poster
        // and the left list's preview poster are one size (92–96 dp wide on a phone held sideways,
        // 2:3 tall; 120–190 dp wide on a tablet).
        val sidePanelWidth = minOf((maxWidth.value * 0.28f).coerceIn(240f, 280f), maxWidth.value * 0.55f).dp
        val preferredWidth = if (phone) {
            if (!portrait) (sidePanelWidth * 0.36f).coerceIn(84.dp, 96.dp)
            else (sidePanelWidth * 0.46f).coerceIn(90.dp, 132.dp)
        } else {
            (sidePanelWidth * 0.62f).coerceIn(120.dp, 190.dp)
        }
        val preferredHeight = preferredWidth * 1.5f
        // Never taller than the band between the two docks (a tall title logo shrinks the band).
        val posterHeight = if (band > 0.dp) minOf(preferredHeight, band) else preferredHeight
        val posterWidth = posterHeight * 2f / 3f

        val spinnerSize = if (phone) 20.dp else 24.dp
        val spinnerGap = if (phone) 8.dp else 10.dp
        val needBelow = spinnerGap + spinnerSize

        // Dead centre — where the `||` capsule is — when that fits the band; otherwise the nearest
        // position inside it. If the spinner would not fit under that position but lifting the
        // poster a little makes room, lift it (still covering the capsule, which is shorter than
        // the poster).
        val centredTop = maxHeight / 2 - posterHeight / 2
        val relaxedTop = if (band > 0.dp) {
            centredTop.coerceIn(bandTop, (bandBottom - posterHeight).coerceAtLeast(bandTop))
        } else {
            centredTop
        }
        val liftedTop = bandBottom - posterHeight - needBelow
        val posterTop = when {
            band <= 0.dp -> relaxedTop
            bandBottom - (relaxedTop + posterHeight) >= needBelow -> relaxedTop
            liftedTop >= bandTop -> liftedTop
            else -> relaxedTop
        }
        val spinnerBelow = band <= 0.dp || bandBottom - (posterTop + posterHeight) >= needBelow
        // Custom 버전24: a clean rounded rectangle, 12 dp — not a pill (20 dp on the old small card
        // rounded the short sides into a capsule).
        val shape = RoundedCornerShape(12.dp)

        // Soft dark backdrop from the poster itself.
        AsyncImage(
            model = posterUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().blur(28.dp),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.62f), Color.Black.copy(alpha = 0.82f)),
                    ),
                ),
        )
        // The same area the transport capsule centres in: the screen minus the side panel's room.
        Box(Modifier.fillMaxSize().padding(start = startInset)) {
            if (spinnerBelow) {
                Column(
                    modifier = Modifier.align(Alignment.TopCenter).offset(y = posterTop),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    PosterCard(posterUrl, title, posterWidth, posterHeight, shape)
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.padding(top = spinnerGap).size(spinnerSize),
                    )
                }
            } else {
                // Poster centred on the capsule; the spinner beside its right edge, clear of the
                // poster itself (never tucked behind it).
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = posterTop)
                        .width(posterWidth)
                        .height(posterHeight),
                ) {
                    PosterCard(posterUrl, title, posterWidth, posterHeight, shape)
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .offset(x = spinnerGap + spinnerSize)
                            .size(spinnerSize),
                    )
                }
            }
        }
    }
}

@Composable
private fun PosterCard(
    posterUrl: String,
    title: String,
    width: Dp,
    height: Dp,
    shape: RoundedCornerShape,
) {
    Box(
        Modifier
            .width(width)
            .height(height)
            .clip(shape)
            .background(Color(0xFF14181B))
            .border(1.dp, Color.White.copy(alpha = 0.22f), shape),
    ) {
        AsyncImage(
            model = posterUrl,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(shape),
        )
    }
}
