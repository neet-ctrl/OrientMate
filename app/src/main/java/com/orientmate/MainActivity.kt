package com.orientmate

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {
    private lateinit var overlayStatus: TextView
    private lateinit var batteryStatus: TextView
    private lateinit var systemSettingsStatus: TextView
    private lateinit var notificationStatus: TextView
    private lateinit var serviceStatus: TextView
    private lateinit var startButton: MaterialButton
    private lateinit var sensorInfo: TextView
    private lateinit var physicalOrientationInfo: TextView
    private lateinit var displayOrientationInfo: TextView
    private lateinit var rotationModeInfo: TextView
    private lateinit var diagnosticHint: TextView

    private lateinit var sensorManager: SensorManager
    private lateinit var orientationListener: android.view.OrientationEventListener
    private val diagnosticHandler = Handler(Looper.getMainLooper())
    private var physicalDegrees: Int? = null

    private val diagnosticPoller = object : Runnable {
        override fun run() {
            updateDiagnostics()
            diagnosticHandler.postDelayed(this, DIAGNOSTIC_POLL_MS)
        }
    }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            updatePermissionStates()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val setupComplete = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
            .getBoolean(SETUP_COMPLETE, false)
        if (setupComplete && systemRotationControlGranted()) {
            startServiceAndClose()
            return
        }

        setContentView(R.layout.activity_setup)
        overlayStatus = findViewById(R.id.overlayStatus)
        batteryStatus = findViewById(R.id.batteryStatus)
        systemSettingsStatus = findViewById(R.id.systemSettingsStatus)
        notificationStatus = findViewById(R.id.notificationStatus)
        serviceStatus = findViewById(R.id.serviceStatus)
        startButton = findViewById(R.id.startButton)
        sensorInfo = findViewById(R.id.sensorInfo)
        physicalOrientationInfo = findViewById(R.id.physicalOrientationInfo)
        displayOrientationInfo = findViewById(R.id.displayOrientationInfo)
        rotationModeInfo = findViewById(R.id.rotationModeInfo)
        diagnosticHint = findViewById(R.id.diagnosticHint)

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        orientationListener = object : android.view.OrientationEventListener(
            this,
            SensorManager.SENSOR_DELAY_UI
        ) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                physicalDegrees = OrientationMath.snapPhysicalDegrees(orientation)
                updateDiagnostics()
            }
        }

        findViewById<View>(R.id.overlayAction).setOnClickListener {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                data = Uri.parse("package:$packageName")
            })
        }
        findViewById<View>(R.id.batteryAction).setOnClickListener {
            openBatteryOptimizationSettings()
        }
        findViewById<View>(R.id.systemSettingsAction).setOnClickListener {
            openSystemSettingsPermission()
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
        if (::startButton.isInitialized) {
            orientationListener.enable()
            diagnosticHandler.removeCallbacks(diagnosticPoller)
            diagnosticHandler.post(diagnosticPoller)
            updatePermissionStates()
            updateDiagnostics()
        }
    }

    override fun onPause() {
        diagnosticHandler.removeCallbacks(diagnosticPoller)
        if (::orientationListener.isInitialized) orientationListener.disable()
        super.onPause()
    }

    private fun updatePermissionStates() {
        val overlayGranted = Settings.canDrawOverlays(this)
        val batteryGranted = isIgnoringBatteryOptimizations()
        val systemSettingsGranted = systemRotationControlGranted()
        val notificationGranted = notificationPermissionGranted()

        updateStatus(overlayStatus, overlayGranted)
        updateStatus(batteryStatus, batteryGranted)
        updateStatus(systemSettingsStatus, systemSettingsGranted)
        updateStatus(notificationStatus, notificationGranted)
        updateStatus(serviceStatus, true)

        startButton.isEnabled =
            overlayGranted &&
                batteryGranted &&
                systemSettingsGranted &&
                notificationGranted &&
                hasOrientationSensor()
    }

    private fun currentOrientationSensor(): Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private fun hasOrientationSensor(): Boolean =
        ::orientationListener.isInitialized &&
            orientationListener.canDetectOrientation() &&
            currentOrientationSensor() != null

    private fun updateDiagnostics() {
        if (!::sensorInfo.isInitialized) return

        val sensor = currentOrientationSensor()
        val sensorAvailable = orientationListener.canDetectOrientation() && sensor != null
        sensorInfo.text = if (sensorAvailable) {
            getString(R.string.sensor_available, sensor?.name ?: getString(R.string.sensor_generic))
        } else {
            getString(R.string.sensor_unavailable)
        }
        sensorInfo.setTextColor(
            ContextCompat.getColor(
                this,
                if (sensorAvailable) R.color.status_granted_text else R.color.status_needed_text
            )
        )

        val windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val displayDegrees = OrientationMath.screenOrientationToDegrees(
            OrientationMath.displayRotationToScreenOrientation(
                windowManager.defaultDisplay.rotation
            )
        )
        physicalOrientationInfo.text = physicalDegrees?.let {
            getString(R.string.physical_orientation, it, orientationName(it))
        } ?: getString(R.string.physical_orientation_waiting)
        displayOrientationInfo.text =
            getString(R.string.display_orientation, displayDegrees, orientationName(displayDegrees))

        val autoRotateEnabled = isAutoRotateEnabled()
        rotationModeInfo.text = getString(
            if (autoRotateEnabled) R.string.rotation_mode_auto else R.string.rotation_mode_locked
        )
        diagnosticHint.text = when {
            !sensorAvailable -> getString(R.string.sensor_unavailable_hint)
            autoRotateEnabled -> getString(R.string.auto_rotate_hint)
            physicalDegrees == null -> getString(R.string.sensor_waiting_hint)
            physicalDegrees != displayDegrees -> getString(R.string.mismatch_detected_hint)
            else -> getString(R.string.orientation_in_sync_hint)
        }
    }

    private fun isAutoRotateEnabled(): Boolean = try {
        Settings.System.getInt(
            contentResolver,
            Settings.System.ACCELEROMETER_ROTATION,
            1
        ) == 1
    } catch (_: SecurityException) {
        true
    }

    private fun orientationName(degrees: Int): String = when (degrees) {
        90 -> getString(R.string.orientation_landscape)
        180 -> getString(R.string.orientation_reverse_portrait)
        270 -> getString(R.string.orientation_reverse_landscape)
        else -> getString(R.string.orientation_portrait)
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

    private fun systemRotationControlGranted(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.System.canWrite(this)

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

    private fun openSystemSettingsPermission() {
        if (systemRotationControlGranted()) return
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
            })
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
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
        private const val DIAGNOSTIC_POLL_MS = 500L
    }
}