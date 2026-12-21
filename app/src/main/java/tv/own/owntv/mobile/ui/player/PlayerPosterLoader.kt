package tv.own.owntv.mobile.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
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

/** How long a film's or episode's poster stays over the picture as playback begins (Custom 버전03). */
internal const val POSTER_HOLD_MS = 2_000L

/** The soft fade from the poster into the picture. */
internal const val POSTER_FADE_MS = 420

/**
 * The loading poster: the film's or show's poster centred in a framed card over a darkened, blurred
 * copy of itself, with a spinner underneath, shown while a film or episode starts playing.
 *
 * Custom 버전03. Drawn only while [posterUrl] is a real address — a title without one goes straight
 * to the picture.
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
        val posterWidth = (maxWidth * 0.22f).coerceIn(120.dp, 230.dp)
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
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val shape = RoundedCornerShape(16.dp)
            Box(
                Modifier
                    .width(posterWidth)
                    .aspectRatio(2f / 3f)
                    .clip(shape)
                    .background(Color(0xFF14181B))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), shape),
            ) {
                AsyncImage(
                    model = posterUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 3.dp,
                modifier = Modifier.padding(top = 18.dp).size(28.dp),
            )
        }
    }
}
