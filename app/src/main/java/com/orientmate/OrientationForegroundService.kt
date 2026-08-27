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
    private var activeMismatchLocked: Int? = null
    private var activeMismatchPhysical: Int? = null
    private var bubbleHiddenForCurrentMismatch = false
    private var spinAnimator: ObjectAnimator? = null
    private var breathingAnimator: AnimatorSet? = null

    private val hideBubbleRunnable = Runnable {
        bubbleHiddenForCurrentMismatch = true
        detachBubble()
    }

    private val mismatchPoller = object : Runnable {
        override fun run() {
            refreshMismatchSafely()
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
                refreshMismatchSafely()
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

    private fun refreshMismatchSafely() {
        try {
            refreshMismatch()
        } catch (_: RuntimeException) {
            // A transient WindowManager/configuration error must not kill the
            // foreground service or stop the polling loop permanently.
            activeMismatchLocked = null
            activeMismatchPhysical = null
            bubbleHiddenForCurrentMismatch = false
            detachBubble()
        }
    }

    private fun buildBubble() {
        val size = dp(48)
        bubble = FrameLayout(this).apply {
            background = getDrawable(R.drawable.bubble_background)
            foreground = getDrawable(R.drawable.bubble_ripple)
            elevation = dp(10).toFloat()
            contentDescription = getString(R.string.bubble_content_description)
            isClickable = true
            setOnClickListener { rotateToPhysicalOrientation() }
        }
        arrow = ImageView(this).apply {
            setImageResource(R.drawable.ic_rotate_arrow)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(8), dp(8), dp(8), dp(8))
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
            x = dp(16)
            y = dp(104)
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
            activeMismatchLocked = null
            activeMismatchPhysical = null
            bubbleHiddenForCurrentMismatch = false
            detachBubble()
            return
        }

        val mismatchChanged =
            activeMismatchLocked != lockedDegrees ||
                activeMismatchPhysical != physicalDegrees
        if (mismatchChanged) {
            activeMismatchLocked = lockedDegrees
            activeMismatchPhysical = physicalDegrees
            bubbleHiddenForCurrentMismatch = false
            attachBubble()
            animateArrow(lockedDegrees, physicalDegrees)
            scheduleBubbleHide()
        } else if (!bubbleAttached && !bubbleHiddenForCurrentMismatch) {
            // Rotation can temporarily detach an overlay during a
            // configuration change. Retry it without re-showing a timed-out
            // bubble for the same unchanged mismatch.
            if (attachBubble()) scheduleBubbleHide()
        }
    }

    private fun attachBubble(): Boolean {
        if (bubbleAttached) return true
        if (bubble.parent != null) {
            bubbleAttached = true
            return true
        }
        try {
            windowManager.addView(bubble, windowParams)
            bubbleAttached = true
            return true
        } catch (_: WindowManager.BadTokenException) {
            // The special permission may have been revoked while the service ran.
            bubbleAttached = false
        } catch (_: SecurityException) {
            bubbleAttached = false
        } catch (_: IllegalArgumentException) {
            // A configuration change can finish adding the view before the
            // window manager reports it. Reuse it if it is already attached.
            bubbleAttached = bubble.parent != null
        } catch (_: RuntimeException) {
            bubbleAttached = bubble.parent != null
        }
        return bubbleAttached
    }

    private fun scheduleBubbleHide() {
        mainHandler.removeCallbacks(hideBubbleRunnable)
        mainHandler.postDelayed(hideBubbleRunnable, BUBBLE_VISIBLE_MS)
    }

    private fun detachBubble() {
        mainHandler.removeCallbacks(hideBubbleRunnable)
        cancelBubbleAnimations()
        bubble.scaleX = 1f
        bubble.scaleY = 1f
        if (!bubbleAttached) return
        try {
            // removeView() is asynchronous. Immediate removal prevents a
            // fast sequence of rotations from racing the next addView().
            windowManager.removeViewImmediate(bubble)
        } catch (_: IllegalArgumentException) {
            // The system already removed the overlay during a configuration change.
        } catch (_: RuntimeException) {
            // Keep the service alive if WindowManager is briefly unavailable.
        }
        bubbleAttached = false
    }

    private fun cancelBubbleAnimations() {
        val runningSpin = spinAnimator
        spinAnimator = null
        runningSpin?.cancel()

        val runningBreathing = breathingAnimator
        breathingAnimator = null
        runningBreathing?.cancel()

        bubble.animate().cancel()
        arrow.animate().cancel()
    }

    /**
     * Spin Animation:
     * The arrow takes the shortest angular path from the locked screen angle
     * to the physical device angle in 300 ms, then breathes at 1.15x so the
     * suggested action remains noticeable without being distracting.
     */
    private fun animateArrow(lockedDegrees: Int, physicalDegrees: Int) {
        cancelBubbleAnimations()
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
                if (bubbleAttached && spinAnimator === spin) {
                    spinAnimator = null
                    startBreathing()
                }
            }
        })
        spinAnimator = spin
        spin.start()
    }

    private fun startBreathing() {
        val scaleX = ObjectAnimator.ofFloat(bubble, View.SCALE_X, 1f, 1.15f, 1f)
        val scaleY = ObjectAnimator.ofFloat(bubble, View.SCALE_Y, 1f, 1.15f, 1f)
        val breathing = AnimatorSet()
        breathing.playTogether(scaleX, scaleY)
        breathing.duration = BREATH_DURATION_MS
        breathing.startDelay = BREATH_START_DELAY_MS
        breathing.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (bubbleAttached && breathingAnimator === breathing) {
                    breathingAnimator = null
                    startBreathing()
                }
            }
        })
        breathingAnimator = breathing
        breathing.start()
    }

    private fun rotateToPhysicalOrientation() {
        val targetDegrees = physicalDegrees
        bubbleHiddenForCurrentMismatch = true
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

        val rotation = OrientationMath.degreesToSurfaceRotation(degrees)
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
        private const val BUBBLE_VISIBLE_MS = 5_000L
    }
}