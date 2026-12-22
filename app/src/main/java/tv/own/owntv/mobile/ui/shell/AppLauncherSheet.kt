package tv.own.owntv.mobile.ui.shell

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileBottomSheet
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.components.sheetListHeight
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageButton
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.StageSettingRow
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageClickable
import tv.own.owntv.mobile.ui.stage.stageText
import java.text.Collator

/*
 * Custom 버전12: the top cluster's Android app quick launcher, at the owner's request
 * ("여기근처 아이콘옆에 안드로이트 어플 불러올수없니? 유튜브,웨이브,등등 뭐 그런거" → "선택해서 자동으로 뜨게 5개쯤").
 *
 * A translucent bottom sheet showing up to five installed apps as their real launcher icon and name;
 * a tap starts that app. The selection lives in SharedPreferences (owntv_app_launcher) and is edited
 * with the 편집 / 완료 toggle at the top of the sheet. With nothing saved yet, the installed video
 * apps among [PopularPackages] are picked automatically, in that priority order, up to [MaxApps].
 *
 * The manifest's <queries> MAIN/LAUNCHER intent is what lets this list see every launchable app
 * from Android 11 on, without QUERY_ALL_PACKAGES.
 */

private const val PrefsName = "owntv_app_launcher"
private const val SelectedKey = "selected_packages"
private const val MaxApps = 5

/** Custom 버전13: remembers that the one-time YouTube pin for an existing saved selection ran. */
private const val YouTubePinnedKey = "youtube_pinned_v13"

/**
 * Custom 버전13: a synthetic entry for YouTube's mobile website, offered only when no YouTube app
 * is installed, so the drawer always has a YouTube shortcut. Never a real package name.
 */
private const val YouTubeWebPkg = "web.youtube.fallback"

/** Custom 버전13: the YouTube apps, in the order the drawer prefers them when several are installed. */
private val YouTubePackages = listOf(
    "com.google.android.youtube",
    "app.revanced.android.youtube",
    "com.vanced.android.youtube",
    "app.morphe.android.youtube",
    "org.schabi.newpipe",
    "com.google.android.youtube.tv",
)

/** The streaming / music apps picked automatically the first time, in this order. Custom 버전13:
 *  YouTube (and its common Android variants) lead the list, so YouTube is picked first whenever one
 *  is installed; with no YouTube app at all the [YouTubeWebPkg] shortcut takes its place. */
private val PopularPackages = listOf(
    "com.google.android.youtube",
    "app.revanced.android.youtube",
    "com.vanced.android.youtube",
    "app.morphe.android.youtube",
    "org.schabi.newpipe",
    "com.google.android.youtube.tv",
    "com.google.android.apps.youtube.kids",
    "kr.co.captv.pooqV2",
    "net.cj.cjhv.gs.tving",
    "com.netflix.mediaclient",
    "com.coupang.mobile.play",
    "com.disney.disneyplus",
    "com.frograms.wplay",
    "com.navercorp.game.android.community",
    "kr.co.nowcom.mobile.afreeca",
    "com.spotify.music",
    "com.iloen.melon",
)

/** One launchable app: its package, its launcher label and its rasterised launcher icon. */
private data class LauncherApp(val pkg: String, val label: String, val icon: ImageBitmap?)

/**
 * Every launchable app on the device except this one, sorted by label. Runs off the main thread.
 *
 * Custom 버전13: queryIntentActivities can miss an installed app on some Android 11+ builds, so the
 * popular packages are also probed one by one with getLaunchIntentForPackage; and when no YouTube
 * app is installed the synthetic [YouTubeWebPkg] shortcut is added so YouTube still shows up.
 */
private fun loadLauncherApps(context: Context): List<LauncherApp> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
    val density = context.resources.displayMetrics.density
    val iconPx = (48f * density).toInt().coerceAtLeast(48)
    val seen = HashSet<String>()
    val apps = ArrayList<LauncherApp>()
    for (info in resolved) {
        val pkg = info.activityInfo?.packageName ?: continue
        if (pkg == context.packageName) continue
        if (!seen.add(pkg)) continue
        val label = runCatching { info.loadLabel(pm).toString() }.getOrNull()?.takeIf { it.isNotBlank() } ?: pkg
        val icon = runCatching { info.loadIcon(pm).toBitmap(iconPx, iconPx).asImageBitmap() }.getOrNull()
        apps.add(LauncherApp(pkg, label, icon))
    }
    // Direct probe for the apps the drawer leads with (YouTube above all): an installed app has a
    // launch intent even when the query above did not list it.
    for (pkg in PopularPackages) {
        if (pkg in seen) continue
        val launchable = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull() != null ||
            runCatching { pm.getLeanbackLaunchIntentForPackage(pkg) }.getOrNull() != null
        if (!launchable) continue
        val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: continue
        val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrNull()?.takeIf { it.isNotBlank() } ?: pkg
        val icon = runCatching { pm.getApplicationIcon(appInfo).toBitmap(iconPx, iconPx).asImageBitmap() }.getOrNull()
        seen.add(pkg)
        apps.add(LauncherApp(pkg, label, icon))
    }
    // No YouTube app on the device: keep a YouTube shortcut (the red play mark) that opens the
    // mobile site in the browser.
    if (YouTubePackages.none { it in seen }) {
        apps.add(LauncherApp(YouTubeWebPkg, context.getString(R.string.app_launcher_youtube), youtubeWebIcon(iconPx)))
        seen.add(YouTubeWebPkg)
    }
    val collator = Collator.getInstance()
    apps.sortWith(java.util.Comparator { a, b -> collator.compare(a.label, b.label) })
    return apps
}

/** The best YouTube entry this device offers: an installed YouTube app first, else the web shortcut. */
private fun bestYouTubePkg(apps: List<LauncherApp>): String? {
    val present = apps.mapTo(HashSet()) { it.pkg }
    return YouTubePackages.firstOrNull { it in present } ?: YouTubeWebPkg.takeIf { it in present }
}

/** First-open default: the installed popular apps in priority order, else the first five of all. */
private fun defaultSelection(apps: List<LauncherApp>): List<String> {
    val installed = apps.mapTo(HashSet()) { it.pkg }
    val youtube = bestYouTubePkg(apps)
    val popular = PopularPackages.filter { it in installed }
    val ordered = if (youtube != null) listOf(youtube) + popular.filter { it != youtube } else popular
    val picked = ordered.take(MaxApps)
    return if (picked.isNotEmpty()) picked else apps.take(MaxApps).map { it.pkg }
}

/** Custom 버전13: the YouTube play mark drawn for the web shortcut (there is no app icon to load). */
private fun youtubeWebIcon(px: Int): ImageBitmap {
    val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.rgb(255, 0, 0)
    val radius = px * 0.24f
    canvas.drawRoundRect(px * 0.06f, px * 0.20f, px * 0.94f, px * 0.80f, radius, radius, paint)
    paint.color = android.graphics.Color.WHITE
    val play = Path().apply {
        moveTo(px * 0.42f, px * 0.34f)
        lineTo(px * 0.68f, px * 0.50f)
        lineTo(px * 0.42f, px * 0.66f)
        close()
    }
    canvas.drawPath(play, paint)
    return bitmap.asImageBitmap()
}

@Composable
fun AppLauncherSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE) }
    val palette = LocalStagePalette.current
    val accent = stageAccent
    val title = stringResource(R.string.app_launcher_title)
    val subtitle = stringResource(R.string.app_launcher_subtitle)
    val editLabel = stringResource(R.string.app_launcher_edit)
    val doneLabel = stringResource(R.string.app_launcher_done)
    val emptyLabel = stringResource(R.string.app_launcher_empty)
    val maxLabel = stringResource(R.string.app_launcher_max)
    val unavailableLabel = stringResource(R.string.app_launcher_unavailable)
    val noAppsLabel = stringResource(R.string.app_launcher_no_apps)

    var apps by remember { mutableStateOf<List<LauncherApp>?>(null) }
    var editing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<List<String>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }

    // Reading the package manager and rasterising icons takes a moment; never on the main thread.
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { runCatching { loadLauncherApps(context) }.getOrDefault(emptyList()) }
    }
    LaunchedEffect(apps) {
        val list = apps ?: return@LaunchedEffect
        if (loaded) return@LaunchedEffect
        loaded = true
        val saved = prefs.getStringSet(SelectedKey, null)
        val youtube = bestYouTubePkg(list)
        val pinned = prefs.getBoolean(YouTubePinnedKey, false)
        selected = if (saved != null) {
            val restored = list.map { it.pkg }.filter { it in saved }
            // Custom 버전13: a selection saved before this version had no YouTube row in the drawer;
            // pin the best YouTube entry once (first, up to [MaxApps]), and remember that we did so
            // the user can still remove it later with 편집.
            if (!pinned && youtube != null && youtube !in restored) {
                (listOf(youtube) + restored).take(MaxApps)
            } else {
                restored
            }
        } else {
            defaultSelection(list)
        }
        if (!pinned) prefs.edit().putBoolean(YouTubePinnedKey, true).apply()
    }

    fun toggle(pkg: String) {
        selected = if (pkg in selected) {
            selected - pkg
        } else if (selected.size >= MaxApps) {
            Toast.makeText(context, maxLabel, Toast.LENGTH_SHORT).show()
            selected
        } else {
            selected + pkg
        }
    }

    fun finishEditing() {
        prefs.edit().putStringSet(SelectedKey, LinkedHashSet(selected)).apply()
        editing = false
    }

    fun launch(pkg: String) {
        // Custom 버전13: the web YouTube shortcut (only present when no YouTube app is installed).
        if (pkg == YouTubeWebPkg) {
            val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://m.youtube.com"))
            web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val startedWeb = runCatching { context.startActivity(web) }.isSuccess
            if (startedWeb) onDismiss() else Toast.makeText(context, unavailableLabel, Toast.LENGTH_SHORT).show()
            return
        }
        val pm = context.packageManager
        val intent = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()
            ?: runCatching { pm.getLeanbackLaunchIntentForPackage(pkg) }.getOrNull()
        if (intent == null) {
            Toast.makeText(context, unavailableLabel, Toast.LENGTH_SHORT).show()
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val started = runCatching { context.startActivity(intent) }.isSuccess
        if (started) onDismiss() else Toast.makeText(context, unavailableLabel, Toast.LENGTH_SHORT).show()
    }

    MobileBottomSheet(onDismissRequest = onDismiss, title = title) {
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = stageText(18f, 800), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = stageText(12f, 500), color = palette.muted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
            }
            if (editing) {
                StageButton(onClick = { finishEditing() }, text = doneLabel, small = true)
            } else {
                StageButton(onClick = { editing = true }, text = editLabel, small = true, enabled = !apps.isNullOrEmpty())
            }
        }

        val list = apps
        when {
            list == null -> Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), color = palette.muted, strokeWidth = 2.5.dp)
            }
            editing -> {
                if (list.isEmpty()) {
                    Text(emptyLabel, style = stageText(13f, 500), color = palette.muted, modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp))
                } else {
                    LazyColumn(Modifier.heightIn(max = sheetListHeight())) {
                        items(list, key = { it.pkg }) { app ->
                            val on = app.pkg in selected
                            StageSettingRow(
                                title = app.label,
                                onClick = { toggle(app.pkg) },
                                leading = { AppIconImage(app.icon, 34.dp) },
                                minHeight = 52.dp,
                                current = on,
                                trailing = {
                                    if (on) {
                                        StageIcon(MobileIcons.Check, 20.dp, accent.accent)
                                    } else {
                                        Box(Modifier.size(20.dp).border(1.5.dp, palette.dim.copy(alpha = 0.7f), CircleShape))
                                    }
                                },
                            )
                        }
                    }
                    Text(
                        maxLabel,
                        style = stageText(11.5f, 500),
                        color = palette.dim,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 4.dp),
                    )
                }
            }
            else -> {
                val chosen = selected.mapNotNull { pkg -> list.firstOrNull { it.pkg == pkg } }
                if (list.isEmpty()) {
                    Text(noAppsLabel, style = stageText(13f, 500), color = palette.muted, modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp))
                } else if (chosen.isEmpty()) {
                    Text(emptyLabel, style = stageText(13f, 500), color = palette.muted, modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp))
                } else {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        chosen.forEach { app ->
                            val interaction = remember { MutableInteractionSource() }
                            val shape = RoundedCornerShape(16.dp)
                            Column(
                                Modifier
                                    .weight(1f)
                                    .heightIn(min = 116.dp)
                                    .clip(shape)
                                    .background(palette.controlFill, shape)
                                    .stageClickable(interaction, { launch(app.pkg) }, null)
                                    .padding(horizontal = 4.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                            ) {
                                AppIconImage(app.icon, 56.dp)
                                Text(
                                    app.label,
                                    style = stageText(12f, 700, lineHeight = 1.2f).copy(textAlign = TextAlign.Center),
                                    color = palette.text,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        repeat((MaxApps - chosen.size).coerceAtLeast(0)) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/** The app's own launcher icon, or a quiet placeholder square if it could not be loaded. */
@Composable
private fun AppIconImage(icon: ImageBitmap?, size: Dp) {
    val shape = RoundedCornerShape(size * 0.22f)
    if (icon != null) {
        Image(
            bitmap = icon,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(size).clip(shape),
        )
    } else {
        Box(Modifier.size(size).clip(shape).background(LocalStagePalette.current.controlFill))
    }
}
