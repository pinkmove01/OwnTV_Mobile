package tv.own.owntv.mobile.ui.shell

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.stage.StageRadii
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageGlass

/*
 * Custom 버전14: the top-right cluster's single YouTube button, at the owner's request
 * ("앱서랍아이콘을 유튜브 이미지만 넣어 누르면 유튜브 연결돼게 ... 브라우저유튜브말고 깔려있는 유튜브로 바로가는걸로").
 *
 * One tap jumps straight into an installed YouTube app: the app drawer sheet (버전12·13) is no
 * longer opened and there is no browser (m.youtube.com) fallback — when no YouTube app is
 * installed a short toast says so. The manifest's <queries> MAIN/LAUNCHER intent is what lets
 * Android 11+ package visibility see these apps.
 */

/** Custom 버전14: the YouTube apps probed in order; the first installed one is launched. */
private val YouTubeQuickPackages = listOf(
    "com.google.android.youtube",
    "app.revanced.android.youtube",
    "com.vanced.android.youtube",
    "app.morphe.android.youtube",
    "com.google.android.youtube.tv",
    "com.google.android.apps.youtube.kids",
)

/** Custom 버전14: starts the first installed YouTube app, or says none is installed. Never a browser. */
fun launchInstalledYouTube(context: Context) {
    val pm = context.packageManager
    for (pkg in YouTubeQuickPackages) {
        val intent = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()
            ?: runCatching { pm.getLeanbackLaunchIntentForPackage(pkg) }.getOrNull()
            ?: continue
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isSuccess) return
    }
    Toast.makeText(context, context.getString(R.string.youtube_app_unavailable), Toast.LENGTH_SHORT).show()
}

/** The YouTube brand red of the play mark. */
private val YouTubeRed = Color(0xFFFF0000)

/**
 * Custom 버전14: the 36 dp glass pill of the top cluster holding only the YouTube mark — a red
 * rounded rectangle with the white play triangle, drawn here so no drawable asset is needed.
 * Same size, shape, glass and pressed fill as [tv.own.owntv.mobile.ui.stage.StagePill].
 */
@Composable
fun YouTubeQuickPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = stageAccent
    val shape = RoundedCornerShape(StageRadii.Pill)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val description = stringResource(R.string.app_launcher_youtube)
    Box(
        modifier
            .size(36.dp)
            .then(if (pressed) Modifier.clip(shape).background(accent.accent) else Modifier.stageGlass(shape))
            .clip(shape)
            .clickable(interaction, indication = null, role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(width = 21.dp, height = 15.dp)) {
            val radius = size.height * 0.27f
            drawRoundRect(
                color = YouTubeRed,
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = CornerRadius(radius, radius),
            )
            val play = Path().apply {
                moveTo(size.width * 0.40f, size.height * 0.27f)
                lineTo(size.width * 0.68f, size.height * 0.50f)
                lineTo(size.width * 0.40f, size.height * 0.73f)
                close()
            }
            drawPath(play, Color.White)
        }
    }
}
