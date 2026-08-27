package com.orientmate

import android.content.pm.ActivityInfo
import android.view.Surface
import kotlin.math.abs

internal object OrientationMath {
    fun snapPhysicalDegrees(degrees: Int): Int = when {
        degrees < 45 || degrees >= 315 -> 0
        degrees < 135 -> 90
        degrees < 225 -> 180
        else -> 270
    }

    fun displayRotationToScreenOrientation(rotation: Int): Int = when (rotation) {
        Surface.ROTATION_90 -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        Surface.ROTATION_180 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
        Surface.ROTATION_270 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    fun screenOrientationToDegrees(orientation: Int): Int = when (orientation) {
        ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE -> 90
        ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT -> 180
        ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE -> 270
        else -> 0
    }

    fun shortestDelta(from: Int, to: Int): Float {
        var delta = (to - from) % 360
        if (delta > 180) delta -= 360
        if (delta < -180) delta += 360
        return delta.toFloat()
    }

    fun isMismatch(lockedDegrees: Int, physicalDegrees: Int): Boolean =
        abs(lockedDegrees - physicalDegrees) % 360 != 0
}