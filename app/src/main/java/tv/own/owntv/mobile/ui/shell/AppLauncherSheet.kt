package tv.own.owntv.mobile.ui.shell

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import tv.own.owntv.mobile.ui.stage.StageButtonStyle
import tv.own.owntv.mobile.ui.stage.StageChevron
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.StageRowValue
import tv.own.owntv.mobile.ui.stage.StageSearchField
import tv.own.owntv.mobile.ui.stage.StageSettingRow
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageText
import java.text.Collator

/*
 * Custom 버전15: the five-slot quick-launch manager, shared by the top cluster (the `+` chip opens
 * the picker straight away; a long press on any app chip opens this manager) and by
 * Settings → 화면 구성 → 빠른 실행 앱.
 *
 * The manager lists slots 1–5: a filled slot shows the app's real launcher icon and name with 변경 /
 * 삭제 buttons, an empty slot is a `+` row that opens the picker. The picker lists every launchable
 * app on the device (MAIN/LAUNCHER and LEANBACK_LAUNCHER queries, plus a direct probe of popular
 * streaming apps in case a build's package visibility misses them — see AndroidManifest.xml), sorted
 * by label, with a search field. Selecting an app saves the ordered list to [QuickLaunchStore].
 */

/** The streaming / music apps probed directly as well, in case queryIntentActivities misses them. */
private val ProbePackages = listOf(
    "com.google.android.youtube",
    "app.revanced.android.youtube",
    "com.vanced.android.youtube",
    "app.morphe.android.youtube",
    "io.gh.reisxd.tizentube.cobalt",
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
 * Both a phone's LAUNCHER activities and a TV app's LEANBACK_LAUNCHER ones are asked for.
 */
private fun loadLauncherApps(context: Context): List<LauncherApp> {
    val pm = context.packageManager
    val density = context.resources.displayMetrics.density
    val iconPx = (48f * density).toInt().coerceAtLeast(48)
    val seen = HashSet<String>()
    val apps = ArrayList<LauncherApp>()
    val categories = listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER)
    for (category in categories) {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
        val resolved = runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
        for (info in resolved) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == context.packageName) continue
            if (!seen.add(pkg)) continue
            val label = runCatching { info.loadLabel(pm).toString() }.getOrNull()?.takeIf { it.isNotBlank() } ?: pkg
            val icon = runCatching { info.loadIcon(pm).toBitmap(iconPx, iconPx).asImageBitmap() }.getOrNull()
            apps.add(LauncherApp(pkg, label, icon))
        }
    }
    // Direct probe for the apps the picker leads with: an installed app has a launch intent even
    // when the query above did not list it.
    for (pkg in ProbePackages) {
        if (pkg == context.packageName || pkg in seen) continue
        val launchable = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull() != null ||
            runCatching { pm.getLeanbackLaunchIntentForPackage(pkg) }.getOrNull() != null
        if (!launchable) continue
        val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: continue
        val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrNull()?.takeIf { it.isNotBlank() } ?: pkg
        val icon = runCatching { pm.getApplicationIcon(appInfo).toBitmap(iconPx, iconPx).asImageBitmap() }.getOrNull()
        seen.add(pkg)
        apps.add(LauncherApp(pkg, label, icon))
    }
    val collator = Collator.getInstance()
    apps.sortWith(Comparator { a, b -> collator.compare(a.label, b.label) })
    return apps
}

/**
 * Custom 버전15: the 5-slot quick-launch manager.
 *
 * [initialPickSlot] opens straight onto the installed-app picker for that slot (the top bar's `+`
 * chip); null opens the slot manager (long-press on a top-bar app chip, or Settings). After picking
 * from the top bar the sheet closes; from the manager it comes back to the slot list.
 */
@Composable
fun QuickLaunchSheet(
    onDismiss: () -> Unit,
    initialPickSlot: Int? = null,
) {
    val context = LocalContext.current
    val palette = LocalStagePalette.current
    val accent = stageAccent
    val slots = rememberQuickSlots()
    val title = stringResource(R.string.app_quicklaunch_title)
    val subtitle = stringResource(R.string.app_quicklaunch_subtitle)
    val pickTitle = stringResource(R.string.app_quicklaunch_pick_title)
    val changeLabel = stringResource(R.string.app_quicklaunch_change)
    val removeLabel = stringResource(R.string.app_quicklaunch_remove)
    val missingLabel = stringResource(R.string.app_quicklaunch_missing_app)
    val missingHint = stringResource(R.string.app_quicklaunch_missing_hint)
    val noMatchLabel = stringResource(R.string.app_quicklaunch_no_match)
    val noAppsLabel = stringResource(R.string.app_quicklaunch_no_apps)
    val searchPlaceholder = stringResource(R.string.app_quicklaunch_search)
    val clearLabel = stringResource(R.string.common_clear)
    val duplicateLabel = stringResource(R.string.app_quicklaunch_duplicate)
    val hintLabel = stringResource(R.string.app_quicklaunch_hint)
    val backLabel = stringResource(R.string.app_quicklaunch_back)

    val fromBar = remember { initialPickSlot != null }
    var pickingSlot by remember { mutableStateOf(initialPickSlot?.takeIf { it in 0 until MaxQuickSlots }) }
    var apps by remember { mutableStateOf<List<LauncherApp>?>(null) }
    var query by remember { mutableStateOf("") }

    // Reading the package manager and rasterising icons takes a moment; never on the main thread.
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { runCatching { loadLauncherApps(context) }.getOrDefault(emptyList()) }
    }

    fun pick(slot: Int, pkg: String) {
        val current = QuickLaunchStore.slots
        val existing = current.indexOf(pkg)
        if (existing >= 0 && existing != slot) {
            Toast.makeText(context, duplicateLabel, Toast.LENGTH_SHORT).show()
            return
        }
        val next = current.toMutableList()
        if (slot in next.indices) {
            next[slot] = pkg
        } else {
            while (next.size < slot) next.add("")
            next.add(pkg)
        }
        QuickLaunchStore.update(context, next)
        query = ""
        if (fromBar) onDismiss() else pickingSlot = null
    }

    fun remove(slot: Int) {
        val next = QuickLaunchStore.slots.toMutableList()
        if (slot in next.indices) next.removeAt(slot)
        QuickLaunchStore.update(context, next)
    }

    val picking = pickingSlot
    MobileBottomSheet(
        onDismissRequest = onDismiss,
        title = if (picking != null) pickTitle else title,
    ) {
        if (picking != null) {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!fromBar) {
                    StageButton(
                        onClick = { pickingSlot = null; query = "" },
                        icon = MobileIcons.ArrowBack,
                        style = StageButtonStyle.PLAIN,
                        small = true,
                        modifier = Modifier.semantics { contentDescription = backLabel },
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(pickTitle, style = stageText(18f, 800), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        stringResource(R.string.app_quicklaunch_pick_subtitle, picking + 1),
                        style = stageText(12f, 500),
                        color = palette.muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
            }
            StageSearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = searchPlaceholder,
                onClear = { query = "" },
                clearLabel = clearLabel,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 10.dp),
            )
            val list = apps
            when {
                list == null -> Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), color = palette.muted, strokeWidth = 2.5.dp)
                }
                list.isEmpty() -> Text(
                    noAppsLabel,
                    style = stageText(13f, 500),
                    color = palette.muted,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp),
                )
                else -> {
                    val needle = query.trim()
                    val filtered = if (needle.isEmpty()) list else list.filter { it.label.contains(needle, ignoreCase = true) }
                    if (filtered.isEmpty()) {
                        Text(
                            noMatchLabel,
                            style = stageText(13f, 500),
                            color = palette.muted,
                            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp),
                        )
                    } else {
                        LazyColumn(Modifier.heightIn(max = sheetListHeight())) {
                            items(filtered, key = { it.pkg }) { app ->
                                val chosen = slots.getOrNull(picking) == app.pkg
                                StageSettingRow(
                                    title = app.label,
                                    onClick = { pick(picking, app.pkg) },
                                    leading = { AppIconImage(app.icon, 34.dp) },
                                    minHeight = 52.dp,
                                    current = chosen,
                                    trailing = {
                                        if (chosen) StageIcon(MobileIcons.Check, 20.dp, accent.accent)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = stageText(18f, 800), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        subtitle,
                        style = stageText(12f, 500),
                        color = palette.muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
            }
            LazyColumn(Modifier.heightIn(max = sheetListHeight())) {
                items(MaxQuickSlots) { index ->
                    val pkg = slots.getOrNull(index)
                    if (pkg == null) {
                        StageSettingRow(
                            title = stringResource(R.string.app_quicklaunch_slot_empty, index + 1),
                            onClick = { pickingSlot = index; query = "" },
                            leading = {
                                Box(
                                    Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(palette.controlFill),
                                    contentAlignment = Alignment.Center,
                                ) { StageIcon(MobileIcons.Add, 18.dp, palette.muted) }
                            },
                            minHeight = 52.dp,
                            trailing = { StageRowValue("", StageChevron.FORWARD) },
                        )
                    } else {
                        val label = rememberAppLabel(pkg)
                        val icon = rememberQuickIcon(pkg, 34f)
                        StageSettingRow(
                            title = label ?: missingLabel,
                            overline = stringResource(R.string.app_quicklaunch_slot_number, index + 1),
                            subtitle = if (label == null) missingHint else null,
                            onClick = { pickingSlot = index; query = "" },
                            leading = { AppIconImage(icon, 34.dp) },
                            minHeight = 56.dp,
                            trailing = {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    StageButton(
                                        onClick = { pickingSlot = index; query = "" },
                                        text = changeLabel,
                                        small = true,
                                    )
                                    StageButton(
                                        onClick = { remove(index) },
                                        text = removeLabel,
                                        small = true,
                                        style = StageButtonStyle.DANGER,
                                    )
                                }
                            },
                        )
                    }
                }
            }
            Text(
                hintLabel,
                style = stageText(11.5f, 500),
                color = palette.dim,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 4.dp),
            )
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
