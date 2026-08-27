package com.orientmate

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val setupComplete = context
            .getSharedPreferences(MainActivity.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getBoolean(MainActivity.SETUP_COMPLETE, false)
        if (!setupComplete) return

        ContextCompat.startForegroundService(
            context,
            Intent(context, OrientationForegroundService::class.java)
        )
    }
}