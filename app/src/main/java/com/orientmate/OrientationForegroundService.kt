package com.orientmate

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.OrientationEventListener
import android.view.Surface
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.app.NotificationCompat
import com.google.android.material.animation.AnimationUtils

class OrientationForegroundService : Service() {
    private lateinit var windowManager: WindowManager
    private lateinit var displayManager: android.hardware.display.DisplayManager
    private lateinit var bubble: FrameLayout
    private lateinit var arrow: ImageView
    private lateinit var windowParams: WindowManager.LayoutParams
    private lateinit var orientationListener: OrientationEventListener

    private val mainHandler = Handler(Looper.getMainLooper())
    private var bubbleAttached = false
    private var physicalDegrees = 0
    private var lastAnimatedLocked: Int? = null
    private var lastAnimatedPhysical: Int? = null

    private val mismatchPoller = object : Runnable {
        override fun run() {
            refreshMismatch()
            mainHandler.postDelayed(this, MISMATCH_POLL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager
        buildBubble()

        orientationListener = object : OrientationEventListener(
            this,
            SensorManager.SENSOR_DELAY_GAME
        ) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                physicalDegrees = OrientationMath.snapPhysicalDegrees(orientation)
                refreshMismatch()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        orientationListener.enable()
        mainHandler.removeCallbacks(mismatchPoller)
        mainHandler.post(mismatchPoller)
        return START_STICKY
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(mismatchPoller)
        if (::orientationListener.isInitialized) orientationListener.disable()
        detachBubble()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildBubble() {
        val size = dp(60)
        bubble = FrameLayout(this).apply {
            background = getDrawable(R.drawable.bubble_background)
            elevation = dp(8).toFloat()
            contentDescription = getString(R.string.bubble_content_description)
            isClickable = true
            setOnClickListener { rotateToPhysicalOrientation() }
        }
        arrow = ImageView(this).apply {
            setImageResource(R.drawable.ic_rotate_arrow)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(14), dp(14), dp(14), dp(14))
            contentDescription = getString(R.string.bubble_content_description)
        }
        bubble.addView(
            arrow,
            FrameLayout.LayoutParams(size, size, Gravity.CENTER)
        )

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        windowParams = WindowManager.LayoutParams(
            size,
            size,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(18)
            y = dp(112)
        }
    }

    /**
     * Mismatch Logic:
     * The display rotation is the system's effective locked orientation for the
     * foreground app. It is mapped through ActivityInfo.SCREEN_ORIENTATION_*
     * constants, then compared with the quantized physical sensor orientation.
     * The bubble is deliberately not attached until these two values differ.
     */
    private fun refreshMismatch() {
        val display = displayManager.getDisplay(android.view.Display.DEFAULT_DISPLAY) ?: return
        val lockedOrientation = OrientationMath.displayRotationToScreenOrientation(display.rotation)
        val lockedDegrees = OrientationMath.screenOrientationToDegrees(lockedOrientation)
        val mismatch = OrientationMath.isMismatch(lockedDegrees, physicalDegrees)

        if (!mismatch) {
            lastAnimatedLocked = null
            lastAnimatedPhysical = null
            detachBubble()
            return
        }

        if (!bubbleAttached) attachBubble()
        if (lastAnimatedLocked != lockedDegrees || lastAnimatedPhysical != physicalDegrees) {
            animateArrow(lockedDegrees, physicalDegrees)
            lastAnimatedLocked = lockedDegrees
            lastAnimatedPhysical = physicalDegrees
        }
    }

    private fun attachBubble() {
        if (bubbleAttached) return
        try {
            windowManager.addView(bubble, windowParams)
            bubbleAttached = true
        } catch (_: WindowManager.BadTokenException) {
            // The special permission may have been revoked while the service ran.
            bubbleAttached = false
        } catch (_: SecurityException) {
            bubbleAttached = false
        }
    }

    private fun detachBubble() {
        if (!bubbleAttached) return
        bubble.animate().cancel()
        arrow.animate().cancel()
        bubble.scaleX = 1f
        bubble.scaleY = 1f
        try {
            windowManager.removeView(bubble)
        } catch (_: IllegalArgumentException) {
            // The system already removed the overlay during a configuration change.
        }
        bubbleAttached = false
    }

    /**
     * Spin Animation:
     * The arrow takes the shortest angular path from the locked screen angle
     * to the physical device angle in 300 ms, then breathes at 1.15x so the
     * suggested action remains noticeable without being distracting.
     */
    private fun animateArrow(lockedDegrees: Int, physicalDegrees: Int) {
        arrow.animate().cancel()
        bubble.animate().cancel()
        bubble.scaleX = 1f
        bubble.scaleY = 1f
        val endRotation = lockedDegrees + OrientationMath.shortestDelta(
            lockedDegrees,
            physicalDegrees
        )
        arrow.rotation = lockedDegrees.toFloat()

        val spin = ObjectAnimator.ofFloat(
            arrow,
            View.ROTATION,
            lockedDegrees.toFloat(),
            endRotation
        ).apply {
            duration = SPIN_DURATION_MS
            interpolator = AnimationUtils.FAST_OUT_SLOW_IN_INTERPOLATOR
        }
        spin.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (bubbleAttached) startBreathing()
            }
        })
        spin.start()
    }

    private fun startBreathing() {
        val scaleX = ObjectAnimator.ofFloat(bubble, View.SCALE_X, 1f, 1.15f, 1f)
        val scaleY = ObjectAnimator.ofFloat(bubble, View.SCALE_Y, 1f, 1.15f, 1f)
        AnimatorSet().apply {
            playTogether(scaleX, scaleY)
            duration = BREATH_DURATION_MS
            startDelay = BREATH_START_DELAY_MS
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (bubbleAttached) startBreathing()
                }
            })
            start()
        }
    }

    private fun rotateToPhysicalOrientation() {
        val targetDegrees = physicalDegrees
        detachBubble()
        applySystemRotation(targetDegrees)
        startActivity(
            Intent(this, TransparentRotateActivity::class.java)
                .putExtra(TransparentRotateActivity.EXTRA_DEGREES, targetDegrees)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        )
    }

    /**
     * A service cannot permanently change another app's requested orientation.
     * With the user's Modify system settings approval, update the same global
     * USER_ROTATION value used by Android's rotation lock quick setting. This
     * makes the rotation persist after the transparent helper activity exits.
     */
    private fun applySystemRotation(degrees: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            !Settings.System.canWrite(this)
        ) {
            return
        }

        val rotation = when (degrees) {
            90 -> Surface.ROTATION_90
            180 -> Surface.ROTATION_180
            270 -> Surface.ROTATION_270
            else -> Surface.ROTATION_0
        }
        try {
            Settings.System.putInt(contentResolver, Settings.System.USER_ROTATION, rotation)
        } catch (_: SecurityException) {
            // The user may have revoked Modify system settings after setup.
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_orientmate)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val NOTIFICATION_CHANNEL_ID = "orientmate_service"
        private const val NOTIFICATION_ID = 401
        private const val MISMATCH_POLL_MS = 400L
        private const val SPIN_DURATION_MS = 300L
        private const val BREATH_DURATION_MS = 1500L
        private const val BREATH_START_DELAY_MS = 100L
    }
}