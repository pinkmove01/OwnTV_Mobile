package tv.own.owntv.mobile.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.stageShadow

/**
 * Custom 버전07: the title's own 2:3 portrait poster on the detail page — rounded corners, a soft
 * shadow and a faint glass rim. [modifier] fixes its width; the height follows the 2:3 shape.
 *
 * A title without a poster address, or whose picture fails to load, draws nothing at all, so the
 * page never shows an empty frame where the poster would be.
 */
@Composable
internal fun DetailPoster(
    posterUrl: String?,
    title: String,
    modifier: Modifier = Modifier,
) {
    val url = posterUrl?.takeIf { it.isNotBlank() } ?: return
    var failed by remember(url) { mutableStateOf(false) }
    if (failed) return
    val palette = LocalStagePalette.current
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .aspectRatio(2f / 3f)
            .stageShadow(palette.shadow.copy(alpha = if (palette.isLight) 0.18f else 0.5f), 22.dp, 10.dp, shape)
            .clip(shape)
            .background(palette.cardSolid),
    ) {
        AsyncImage(
            model = url,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            onState = { state -> if (state is AsyncImagePainter.State.Error) failed = true },
            modifier = Modifier
                .fillMaxSize()
                .border(1.dp, palette.ink.copy(alpha = 0.18f), shape),
        )
    }
}
