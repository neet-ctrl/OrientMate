package com.orientmate

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            intent.action != ACTION_SERVICE_WATCHDOG &&
            intent.action != ACTION_SERVICE_RESTART
        ) {
            return
        }

        val setupComplete = context
            .getSharedPreferences(MainActivity.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getBoolean(MainActivity.SETUP_COMPLETE, false)
        if (!setupComplete) return

        try {
            ContextCompat.startForegroundService(
                context,
                Intent(context, OrientationForegroundService::class.java)
            )
        } catch (_: RuntimeException) {
            // Android may temporarily block a background FGS start from an
            // alarm. The next watchdog alarm or lifecycle event retries it.
        }
    }

    companion object {
        const val ACTION_SERVICE_WATCHDOG =
            "com.orientmate.action.SERVICE_WATCHDOG"
        const val ACTION_SERVICE_RESTART =
            "com.orientmate.action.SERVICE_RESTART"
    }
}