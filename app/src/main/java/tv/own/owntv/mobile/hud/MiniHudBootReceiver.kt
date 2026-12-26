package tv.own.owntv.mobile.hud

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Custom 버전25: keeps the always-on 미니 HUD coming back after the tablet reboots or 피클티비 is
 * updated, but only when the user left `미니 HUD 항상 표시` on and the overlay permission stands.
 * BOOT_COMPLETED is one of the broadcasts Android still lets start a foreground service.
 */
class MiniHudBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val store = MiniHudStore.get(context)
        if (store.enabled.value && Settings.canDrawOverlays(context)) {
            MiniHudOverlayService.start(context)
        }
    }
}
