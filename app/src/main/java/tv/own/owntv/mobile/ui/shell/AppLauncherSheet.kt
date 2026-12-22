package tv.own.owntv.mobile.ui.shell

import android.content.Context
import android.content.Intent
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

/** The streaming / music apps picked automatically the first time, in this order. */
private val PopularPackages = listOf(
    "com.google.android.youtube",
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

/** Every launchable app on the device except this one, sorted by label. Runs off the main thread. */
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
    val collator = Collator.getInstance()
    apps.sortWith(java.util.Comparator { a, b -> collator.compare(a.label, b.label) })
    return apps
}

/** First-open default: the installed popular apps in priority order, else the first five of all. */
private fun defaultSelection(apps: List<LauncherApp>): List<String> {
    val installed = apps.mapTo(HashSet()) { it.pkg }
    val popular = PopularPackages.filter { it in installed }.take(MaxApps)
    return if (popular.isNotEmpty()) popular else apps.take(MaxApps).map { it.pkg }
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
        selected = if (saved != null) list.map { it.pkg }.filter { it in saved } else defaultSelection(list)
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
        val intent = runCatching { context.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull()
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
