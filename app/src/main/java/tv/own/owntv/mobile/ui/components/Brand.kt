package tv.own.owntv.mobile.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import tv.own.owntv.core.brand.AppIcon
import tv.own.owntv.core.brand.AppIconSwitcher
import tv.own.owntv.mobile.R

/**
 * The icon the launcher shows right now. Kept for callers that still ask for it (the icon picker
 * sheet respects the chosen colour); the in-app mark itself is now the single pickle-TV drawing.
 */
@Composable
fun rememberAppliedIcon(): AppIcon {
    val context = LocalContext.current
    return remember(context) { AppIconSwitcher.applied(context) }
}

/**
 * Custom build (버전23): the app mark — the mint retro TV with the 연탄이 `ㅌ` face, from
 * `downloads/pickle-tv-icon-2.png` (drawable `pickle_tv_icon`). Drawn for every size the old
 * [AppIcon] vector marks served (About, profile gate, setup wizard), so the home-screen icon and
 * every in-app logo are one design. [icon] and [followAccent] stay in the signature for existing
 * callers; the picture already carries its own mint colour.
 */
@Composable
fun BrandMark(icon: AppIcon, size: Dp, modifier: Modifier = Modifier, followAccent: Boolean = true) {
    Image(
        painter = painterResource(R.drawable.pickle_tv_icon),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.size(size),
    )
}

/**
 * The in-app title wordmark: custom build (버전23) replaces core's lowercase "own"+"tv" vectors with
 * the Korean title **피클티비** — `피클` in cream (the page's text colour on a light page) and `티비`
 * in the mint accent, mirroring the old two-tone wordmark. The size follows [width] (4 Korean glyphs
 * wide), so the 80 dp wizard, 110 dp profile gate and 150 dp About placements all scale together.
 */
@Composable
fun Wordmark(width: Dp, modifier: Modifier = Modifier) {
    val palette = tv.own.owntv.mobile.ui.stage.LocalStagePalette.current
    val lead = if (palette.isLight) palette.text else WordmarkCream
    val tail = tv.own.owntv.mobile.ui.stage.stageAccent.accent
    val fontSize = width.value * 0.232f
    val title = buildAnnotatedString {
        withStyle(SpanStyle(color = lead)) { append(stringResource(R.string.brand_wordmark_lead)) }
        withStyle(SpanStyle(color = tail)) { append(stringResource(R.string.brand_wordmark_tail)) }
    }
    Box(modifier.width(width), contentAlignment = Alignment.CenterStart) {
        Text(
            text = title,
            style = androidx.compose.ui.text.TextStyle(
                fontSize = fontSize.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.03f).em,
                lineHeight = (fontSize * 1.08f).sp,
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}

private val WordmarkCream = Color(0xFFFFF6EE)
