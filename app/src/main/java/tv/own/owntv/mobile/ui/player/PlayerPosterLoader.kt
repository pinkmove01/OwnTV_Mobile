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
 * Custom 버전03. Custom 버전04: the poster card is about half the screen (52 % of the viewport's
 * height, keeping the poster's 2:3 shape) instead of the small card it used to be. Custom 버전05:
 * the poster is noticeably larger (70 % of the viewport's height, up to ~72 %, and never wider
 * than half the viewport) with a compact spinner tucked right below it, so on a wide landscape
 * tablet it visually fills about half the screen.
 *
 * Custom 버전22: the centre of the screen belongs to the play/pause (`||`) transport capsule — it
 * stays at the screen's horizontal and vertical centre. The poster no longer sits on that centre
 * (where it drifted left of the capsule, over its `|<` button, when the left list was open): it is
 * centred horizontally in the same area as the capsule ([startInset] clear of the side panel) and
 * placed **right above** the capsule, inside the band between the top dock's bottom and the
 * capsule's top, sized to fit that band. The spinner never overlaps the poster or the capsule: it
 * sits under the poster where the band has room, and beside it on a short phone held sideways.
 *
 * Drawn only while [posterUrl] is a real address — a title without one goes straight to the picture.
 */
@Composable
internal fun PlayerPosterLoader(
    posterUrl: String,
    title: String,
    /** Custom 버전22: the room the left list panel takes (its width plus its margin); the poster
     *  centres in what is left — the same area the transport capsule is centred in. */
    startInset: Dp = 0.dp,
    /** Custom 버전22: the measured chrome (top dock bottom, transport capsule top), px in the
     *  player's root box. Null / 0 = not measured yet, which falls back to the screen centre. */
    layoutMetrics: PlayerLayoutMetrics? = null,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.background(Color(0xFF07090B))) {
        val density = LocalDensity.current
        val phone = LocalPhoneUi.current
        val portrait = maxHeight >= maxWidth
        val heightPx = constraints.maxHeight
        // The top dock's bottom edge and the centre capsule's top edge, from the real laid-out
        // chrome. Unmeasured (first frame): no dock to clear, and the capsule sits at the centre
        // of the viewport, 64 dp tall (54 dp play button + 5 dp capsule padding each side).
        val topDockBottom = layoutMetrics?.topDockBottomPx?.takeIf { it in 1..heightPx }
            ?.let { with(density) { it.toDp() } } ?: 0.dp
        val capsuleTop = layoutMetrics?.capsuleTopPx?.takeIf { it in 1..heightPx }
            ?.let { with(density) { it.toDp() } } ?: (maxHeight / 2 - 32.dp)
        val gap = if (phone) 6.dp else 8.dp
        val spinnerSize = if (phone) 20.dp else 24.dp
        val spinnerGap = if (phone) 6.dp else 8.dp
        // The band between the top dock and the centre capsule: the poster and spinner live in it,
        // never over either one.
        val band = (capsuleTop - topDockBottom - gap * 2).coerceAtLeast(0.dp)
        // Custom 버전05/19: phone poster is smaller (28 % upright, 34 % sideways; never wider than
        // 40 % of the screen); tablet keeps the 70 % / half-width ceiling.
        val preferredHeight = if (phone) {
            if (portrait) minOf(maxHeight * 0.28f, maxWidth * 0.40f * 3f / 2f)
            else minOf(maxHeight * 0.34f, maxWidth * 0.40f * 3f / 2f)
        } else {
            minOf(maxHeight * 0.70f, maxWidth * 0.50f * 3f / 2f)
        }
        // Stacked when the spinner fits under the preferred poster; on a phone held sideways the
        // band is only ~50 dp, so the spinner sits beside the poster and the poster takes the band.
        val stacked = preferredHeight + spinnerGap + spinnerSize <= band
        val posterHeight = if (stacked) minOf(preferredHeight, band - spinnerGap - spinnerSize) else minOf(preferredHeight, band)
        val posterWidth = posterHeight * 2f / 3f
        val blockHeight = if (stacked) posterHeight + spinnerGap + spinnerSize else posterHeight
        // Right above the capsule: the block's bottom is `gap` above the capsule's top edge.
        val blockTop = (capsuleTop - gap - blockHeight).coerceAtLeast(topDockBottom + gap)
        val shape = RoundedCornerShape(20.dp)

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
            if (stacked) {
                Column(
                    modifier = Modifier.align(Alignment.TopCenter).offset(y = blockTop),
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
                // Poster dead centre horizontally; the spinner beside it, clear of the poster's edge.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = blockTop)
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
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
