package tv.own.owntv.mobile.ui.shell

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.StageRadii
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageClickable
import tv.own.owntv.mobile.ui.stage.stageGlass
import java.util.concurrent.ConcurrentHashMap

/*
 * Custom 버전15: the top quick-launch slots, at the owner's request
 * ("그냥 저길 누르면 어플선택하게 만들어줘 5칸정도더 만들어서 선택한 이미지만 나오게하고 누르면 해당어플
 *  실행되게 설정에서+ 칸만 만들면 되는거 아닌가?").
 *
 * Replaces the single hardcoded YouTube mark of 버전14. Up to [MaxQuickSlots] chosen apps sit in
 * the cluster, each drawn as ONLY its real launcher icon inside the same glass chip.
 * Custom 버전18: the launcher icon fills its chip at 32 dp — the same diameter as the 32 dp
 * lightning (⚡) avatar at the right end of the cluster — so the YouTube icon etc. match it in
 * size (both at normal and compact widths).
 * Custom 버전26: the cluster moved to the TOP-LEFT (the avatar is now a white gear).
 * A tap launches the app straight away; a long press opens the slot manager ([QuickLaunchSheet]).
 * While fewer than five are chosen a `+` chip sits right beside them and opens the app picker for
 * the next empty slot. The ordered package list lives in SharedPreferences and is shared by the
 * cluster, the sheet and the Settings row through [QuickLaunchStore].
 */

/** Custom 버전15: where the ordered quick-launch packages are kept. Empty until the user picks. */
private const val QuickLaunchPrefsName = "owntv_quick_launch"
private const val QuickLaunchSlotsKey = "slot_packages_v15"

/** Custom 버전15: how many app slots the cluster can hold (`5칸`). */
internal const val MaxQuickSlots = 5

/**
 * Custom 버전15: the ordered quick-launch package list, shared by every reader so a change in the
 * manager sheet (or Settings) redraws the top cluster at once. Persisted as a newline-joined string
 * so the slot order is kept (the old v12 StringSet had no order).
 */
object QuickLaunchStore {
    var slots: List<String> by mutableStateOf(emptyList())
        private set

    private var loaded = false

    /** Reads the saved list once per process. Cheap after the first call. */
    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val raw = prefs(context).getString(QuickLaunchSlotsKey, null)
        slots = decode(raw)
    }

    /** Saves [next] (blanks dropped, duplicates and extras beyond five dropped) and notifies readers. */
    fun update(context: Context, next: List<String>) {
        val clean = next.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MaxQuickSlots)
        loaded = true
        slots = clean
        prefs(context).edit().putString(QuickLaunchSlotsKey, clean.joinToString("\n")).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(QuickLaunchPrefsName, Context.MODE_PRIVATE)

    private fun decode(raw: String?): List<String> =
        raw?.split('\n')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?.take(MaxQuickSlots)
            ?: emptyList()
}

/** The current quick-launch slots; recomposes whenever the sheet or Settings changes them. */
@Composable
fun rememberQuickSlots(): List<String> {
    val context = LocalContext.current
    QuickLaunchStore.ensureLoaded(context)
    return QuickLaunchStore.slots
}

/**
 * Custom 버전15: starts an app by package with a normal (or Android TV leanback) launch intent. A
 * package that is gone — uninstalled since it was picked — says so with a Korean toast instead.
 */
fun launchQuickApp(context: Context, pkg: String) {
    val pm = context.packageManager
    val intent = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()
        ?: runCatching { pm.getLeanbackLaunchIntentForPackage(pkg) }.getOrNull()
    if (intent != null) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isSuccess) return
    }
    Toast.makeText(context, context.getString(R.string.app_quicklaunch_missing_toast), Toast.LENGTH_SHORT).show()
}

/** The app's label as the launcher shows it, or null when the package is not installed. */
internal fun loadAppLabel(context: Context, pkg: String): String? = runCatching {
    val pm = context.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString().takeIf { it.isNotBlank() }
}.getOrNull()

@Composable
internal fun rememberAppLabel(pkg: String): String? {
    val context = LocalContext.current
    return remember(pkg) { loadAppLabel(context, pkg) }
}

// Launcher icons are small bitmaps; a process-wide cache keeps scrolling and recomposition from
// decoding the same icon again.
private val QuickIconCache = ConcurrentHashMap<String, ImageBitmap>()

private fun quickIconKey(pkg: String, sizeDp: Float): String = pkg + "@" + sizeDp

private fun loadQuickIconBitmap(context: Context, pkg: String, sizeDp: Float): ImageBitmap? {
    val key = quickIconKey(pkg, sizeDp)
    QuickIconCache[key]?.let { return it }
    val density = context.resources.displayMetrics.density
    val px = (sizeDp * density).toInt().coerceAtLeast(48)
    val icon = runCatching {
        context.packageManager.getApplicationIcon(pkg).toBitmap(px, px).asImageBitmap()
    }.getOrNull()
    if (icon != null) QuickIconCache[key] = icon
    return icon
}

/** The app's real launcher icon, loaded off the main thread; null while loading or when gone. */
@Composable
internal fun rememberQuickIcon(pkg: String, sizeDp: Float): ImageBitmap? {
    val context = LocalContext.current
    var icon by remember(pkg) { mutableStateOf(QuickIconCache[quickIconKey(pkg, sizeDp)]) }
    LaunchedEffect(pkg) {
        if (icon == null) icon = withContext(Dispatchers.IO) { loadQuickIconBitmap(context, pkg, sizeDp) }
    }
    return icon
}

/**
 * Custom 버전15: the row of chosen app chips followed by a `+` chip while there is room left for
 * another app. [onAdd] receives the next empty slot index; [onEdit] opens the slot manager.
 */
@Composable
fun QuickLaunchSlots(
    onAdd: (Int) -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val context = LocalContext.current
    val slots = rememberQuickSlots()
    val chipSize = if (compact) 32.dp else 36.dp
    // Custom 버전18: the app icon itself is 32 dp, matching the 32 dp ⚡ profile avatar beside it.
    val iconSize = 32.dp
    val spacing = if (compact) 4.dp else 5.dp
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        slots.forEach { pkg ->
            val label = rememberAppLabel(pkg) ?: pkg
            QuickLaunchIconChip(
                pkg = pkg,
                description = label,
                chipSize = chipSize,
                iconSize = iconSize,
                onLaunch = { launchQuickApp(context, pkg) },
                onLongPress = onEdit,
            )
        }
        if (slots.size < MaxQuickSlots) {
            QuickLaunchAddChip(
                chipSize = chipSize,
                iconSize = if (compact) 20.dp else 24.dp,
                onClick = { onAdd(slots.size) },
            )
        }
    }
}

/** One chosen app: a glass chip holding only its real launcher icon. Tap launches, hold edits. */
@Composable
private fun QuickLaunchIconChip(
    pkg: String,
    description: String,
    chipSize: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp,
    onLaunch: () -> Unit,
    onLongPress: () -> Unit,
) {
    val accent = stageAccent
    val palette = LocalStagePalette.current
    val shape = RoundedCornerShape(StageRadii.Pill)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val icon = rememberQuickIcon(pkg, 32f)
    Box(
        Modifier
            .size(chipSize)
            .then(if (pressed) Modifier.clip(shape).background(accent.accent) else Modifier.stageGlass(shape))
            .clip(shape)
            .stageClickable(interaction, onLaunch, onLongPress)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(iconSize).clip(RoundedCornerShape(8.dp)),
            )
        } else {
            StageIcon(MobileIcons.Apps, if (chipSize == 32.dp) 20.dp else 24.dp, if (pressed) accent.onAccent else palette.text)
        }
    }
}

/** The `+` chip: opens the app picker for the next empty slot. */
@Composable
private fun QuickLaunchAddChip(
    chipSize: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    val accent = stageAccent
    val palette = LocalStagePalette.current
    val shape = RoundedCornerShape(StageRadii.Pill)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val description = stringResource(R.string.app_quicklaunch_add)
    Box(
        Modifier
            .size(chipSize)
            .then(if (pressed) Modifier.clip(shape).background(accent.accent) else Modifier.stageGlass(shape))
            .clip(shape)
            .clickable(interaction, indication = null, role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        StageIcon(MobileIcons.Add, iconSize, if (pressed) accent.onAccent else palette.text)
    }
}
