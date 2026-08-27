package com.orientmate

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {
    private lateinit var overlayStatus: TextView
    private lateinit var batteryStatus: TextView
    private lateinit var notificationStatus: TextView
    private lateinit var serviceStatus: TextView
    private lateinit var startButton: MaterialButton

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            updatePermissionStates()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
                .getBoolean(SETUP_COMPLETE, false)
        ) {
            startServiceAndClose()
            return
        }

        setContentView(R.layout.activity_setup)
        overlayStatus = findViewById(R.id.overlayStatus)
        batteryStatus = findViewById(R.id.batteryStatus)
        notificationStatus = findViewById(R.id.notificationStatus)
        serviceStatus = findViewById(R.id.serviceStatus)
        startButton = findViewById(R.id.startButton)

        findViewById<View>(R.id.overlayAction).setOnClickListener {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                data = Uri.parse("package:$packageName")
            })
        }
        findViewById<View>(R.id.batteryAction).setOnClickListener {
            openBatteryOptimizationSettings()
        }
        findViewById<View>(R.id.notificationAction).setOnClickListener {
            requestNotificationPermission()
        }
        startButton.setOnClickListener {
            if (allPermissionsReady()) {
                getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
                    .edit()
                    .putBoolean(SETUP_COMPLETE, true)
                    .apply()
                startServiceAndClose()
            } else {
                updatePermissionStates()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::startButton.isInitialized) updatePermissionStates()
    }

    private fun updatePermissionStates() {
        val overlayGranted = Settings.canDrawOverlays(this)
        val batteryGranted = isIgnoringBatteryOptimizations()
        val notificationGranted = notificationPermissionGranted()

        updateStatus(overlayStatus, overlayGranted)
        updateStatus(batteryStatus, batteryGranted)
        updateStatus(notificationStatus, notificationGranted)
        updateStatus(serviceStatus, true)

        startButton.isEnabled = overlayGranted && batteryGranted && notificationGranted
    }

    private fun updateStatus(status: TextView, granted: Boolean) {
        status.text = getString(if (granted) R.string.permission_ready else R.string.permission_needed)
        status.setBackgroundResource(
            if (granted) R.drawable.status_granted else R.drawable.status_needed
        )
        status.setTextColor(
            ContextCompat.getColor(
                this,
                if (granted) R.color.status_granted_text else R.color.status_needed_text
            )
        )
    }

    private fun allPermissionsReady(): Boolean =
        Settings.canDrawOverlays(this) &&
            isIgnoringBatteryOptimizations() &&
            notificationPermissionGranted()

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            powerManager.isIgnoringBatteryOptimizations(packageName)
    }

    private fun notificationPermissionGranted(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun openBatteryOptimizationSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || isIgnoringBatteryOptimizations()) return
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            })
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun startServiceAndClose() {
        ContextCompat.startForegroundService(
            this,
            Intent(this, OrientationForegroundService::class.java)
        )
        setVisible(false)
        finishAndRemoveTask()
    }

    companion object {
        internal const val PREFERENCES_NAME = "orientmate_preferences"
        internal const val SETUP_COMPLETE = "setup_complete"
    }
}