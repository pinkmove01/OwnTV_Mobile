package tv.own.owntv.mobile.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.hud.MiniHudAodActivity
import tv.own.owntv.mobile.hud.MiniHudContract
import tv.own.owntv.mobile.hud.MiniHudNetwork
import tv.own.owntv.mobile.hud.MiniHudOverlayService
import tv.own.owntv.mobile.hud.MiniHudStore
import tv.own.owntv.mobile.ui.components.MobileBottomSheet
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageChevron
import tv.own.owntv.mobile.ui.stage.StageMenuItem
import tv.own.owntv.mobile.ui.stage.StageRowValue
import tv.own.owntv.mobile.ui.stage.StageSettingRow
import tv.own.owntv.mobile.ui.stage.StageTextRow
import tv.own.owntv.mobile.ui.stage.stageText

/**
 * Custom 버전25: Settings › App › 미니 HUD. The always-on top-right overlay for the backseat taxi
 * tablet: the on/off switch (sending the user to the `다른 앱 위에 표시` permission screen first when
 * it is missing and re-checking on return), the idle-clock toggle and the optional server address
 * (blank = auto-detect the Wi-Fi gateway, the 공폰 hotspot).
 */
@Composable
fun SettingsHudPage(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember { MiniHudStore.get(context) }
    val enabled by store.enabled.collectAsStateWithLifecycle()
    val hideIdle by store.hideIdleClock.collectAsStateWithLifecycle()
    val serverHost by store.serverHost.collectAsStateWithLifecycle()
    val aodAuto by store.aodAutoMinutes.collectAsStateWithLifecycle()
    var showAodSheet by remember { mutableStateOf(false) }
    var granted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var awaitingPermission by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
            val nowGranted = Settings.canDrawOverlays(context)
            granted = nowGranted
            if (awaitingPermission) {
                awaitingPermission = false
                // Back from the permission screen: start straight away when it was granted.
                if (nowGranted) {
                    store.setEnabled(true)
                    MiniHudOverlayService.start(context)
                }
            }
            if (!nowGranted && store.enabled.value) {
                store.setEnabled(false)
                MiniHudOverlayService.stop(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val autoGateway by produceState<String?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { MiniHudNetwork.detectGateway(context) }
    }

    SettingsStagePage(modifier) {
        item(key = "note") { PageNote(stringResource(R.string.settings_hud_description)) }
        // Custom 버전28: the fullscreen black AOD navi screen, and the optional idle auto switch.
        item(key = "aod") {
            StageSettingRow(
                title = stringResource(R.string.settings_hud_aod_button),
                subtitle = stringResource(R.string.settings_hud_aod_button_line),
                icon = MobileIcons.Bedtime,
                onClick = {
                    runCatching { context.startActivity(Intent(context, MiniHudAodActivity::class.java)) }
                },
            )
        }
        item(key = "aod_auto") {
            StageSettingRow(
                title = stringResource(R.string.settings_hud_aod_auto),
                subtitle = stringResource(R.string.settings_hud_aod_auto_line),
                icon = MobileIcons.Schedule,
                onClick = { showAodSheet = true },
            ) { StageRowValue(aodAutoLabel(aodAuto), StageChevron.DOWN) }
        }
        item(key = "always") {
            SettingItemRow(
                switchItem(
                    "mini_hud_always", MobileIcons.Now,
                    stringResource(R.string.settings_hud_always),
                    stringResource(R.string.settings_hud_always_line),
                    enabled,
                ) { next ->
                    if (!next) {
                        store.setEnabled(false)
                        MiniHudOverlayService.stop(context)
                    } else if (Settings.canDrawOverlays(context)) {
                        granted = true
                        store.setEnabled(true)
                        MiniHudOverlayService.start(context)
                    } else {
                        awaitingPermission = true
                        openOverlayPermission(context)
                    }
                },
                {}, null,
            )
        }
        item(key = "hide_idle") {
            SettingItemRow(
                switchItem(
                    "mini_hud_hide_idle", MobileIcons.VisibilityOff,
                    stringResource(R.string.settings_hud_hide_idle),
                    stringResource(R.string.settings_hud_hide_idle_line),
                    hideIdle,
                ) { store.setHideIdleClock(it) },
                {}, null,
            )
        }
        item(key = "server") {
            StageTextRow(
                MobileIcons.Wifi,
                stringResource(R.string.settings_hud_server),
                serverHost,
                { value -> store.setServerHost(value) },
                placeholder = stringResource(R.string.settings_hud_server_hint),
            )
        }
        item(key = "auto") {
            PageNote(
                when {
                    serverHost.isNotBlank() -> stringResource(R.string.settings_hud_server_custom, serverHost)
                    autoGateway != null -> stringResource(R.string.settings_hud_server_auto, autoGateway.orEmpty())
                    else -> stringResource(R.string.settings_hud_server_auto_none)
                },
            )
        }
        if (!granted) {
            item(key = "permission") {
                Text(
                    stringResource(R.string.settings_hud_permission_missing),
                    style = stageText(11.5f, 600),
                    color = LocalStagePalette.current.danger,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
    }

    // Custom 버전28–29: 꺼짐 / 1분 / 2분 / 3분 / 5분 for the auto AOD switch.
    if (showAodSheet) {
        MobileBottomSheet(
            onDismissRequest = { showAodSheet = false },
            title = stringResource(R.string.settings_hud_aod_auto),
        ) {
            MiniHudContract.AOD_AUTO_MINUTE_CHOICES.forEach { minutes ->
                StageMenuItem(
                    label = aodAutoLabel(minutes),
                    onClick = {
                        store.setAodAutoMinutes(minutes)
                        showAodSheet = false
                    },
                    checked = aodAuto == minutes,
                )
            }
        }
    }
}

/** `꺼짐`, `1분`, `2분`, `3분`, `5분` — the label of one 자동 AOD 전환 choice. */
@Composable
private fun aodAutoLabel(minutes: Int): String =
    if (minutes <= 0) stringResource(R.string.settings_hud_aod_auto_off)
    else stringResource(R.string.settings_hud_aod_auto_minutes, minutes)

/** Opens this app's `다른 앱 위에 표시` (SYSTEM_ALERT_WINDOW) screen, with a fallback to app details. */
private fun openOverlayPermission(context: Context) {
    val perApp = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse(PACKAGE_URI + context.packageName))
    val opened = runCatching { context.startActivity(perApp) }.isSuccess ||
        runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)) }.isSuccess
    if (!opened) {
        runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse(PACKAGE_URI + context.packageName))) }
    }
}

private const val PACKAGE_URI = "package:"
