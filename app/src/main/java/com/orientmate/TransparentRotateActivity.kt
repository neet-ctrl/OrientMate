package com.orientmate

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Window
import android.view.WindowManager

class TransparentRotateActivity : Activity() {
    private val finishHandler = Handler(Looper.getMainLooper())
    private val finishRunnable = Runnable { finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.setDimAmount(0f)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        )
        window.setLayout(1, 1)

        val degrees = intent.getIntExtra(EXTRA_DEGREES, 0)
        setRequestedOrientation(
            when (degrees) {
                90 -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                180 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
                270 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
                else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        )
        finishHandler.postDelayed(finishRunnable, FINISH_DELAY_MS)
    }

    override fun onDestroy() {
        finishHandler.removeCallbacks(finishRunnable)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_DEGREES = "physical_degrees"
        // Give Android enough time to apply the requested rotation before the
        // transparent fallback activity releases its temporary orientation.
        private const val FINISH_DELAY_MS = 350L
    }
}