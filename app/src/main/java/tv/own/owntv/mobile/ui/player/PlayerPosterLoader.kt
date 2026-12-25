package tv.own.owntv.mobile.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
 * Drawn only while [posterUrl] is a real address — a title without one goes straight to the picture.
 */
@Composable
internal fun PlayerPosterLoader(
    posterUrl: String,
    title: String,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier.background(Color(0xFF07090B)),
        contentAlignment = Alignment.Center,
    ) {
        // Read from the BoxWithConstraintsScope here: inside the Column it is out of reach.
        // Custom 버전05: about 70 % of the screen tall (up to ~72 %), and never wider than half the
        // screen, keeping the poster's 2:3 shape so it grows much larger on wide screens.
        // Custom 버전19: on a phone the poster is much smaller and sits just above the centre so it
        // never reaches the transport buttons, the bottom bar or the top dock.
        val phone = LocalPhoneUi.current
        val portrait = maxHeight >= maxWidth
        val posterHeight = if (phone) {
            if (portrait) minOf(maxHeight * 0.28f, maxWidth * 0.40f * 3f / 2f)
            else minOf(maxHeight * 0.34f, maxWidth * 0.40f * 3f / 2f)
        } else {
            minOf(maxHeight * 0.70f, maxWidth * 0.50f * 3f / 2f)
        }
        val posterWidth = posterHeight * 2f / 3f
        val shiftUp = if (phone) -(maxHeight * (if (portrait) 0.19f else 0.04f)) else 0.dp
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
        Column(
            modifier = Modifier.offset(y = shiftUp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val shape = RoundedCornerShape(20.dp)
            Box(
                Modifier
                    .width(posterWidth)
                    .height(posterHeight)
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
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.5.dp,
                modifier = Modifier.padding(top = 10.dp).size(24.dp),
            )
        }
    }
}
