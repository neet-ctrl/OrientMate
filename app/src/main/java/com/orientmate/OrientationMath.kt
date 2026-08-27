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
        // OrientationEventListener reports the phone's landscape angles in the
        // opposite direction from Surface rotation on portrait-native devices.
        Surface.ROTATION_90 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        Surface.ROTATION_180 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
        Surface.ROTATION_270 -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    fun screenOrientationToDegrees(orientation: Int): Int = when (orientation) {
        ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE -> 90
        ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT -> 180
        ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE -> 270
        else -> 0
    }

    fun degreesToScreenOrientation(degrees: Int): Int = when (degrees) {
        90 -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        180 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
        270 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    fun degreesToSurfaceRotation(degrees: Int): Int = when (degrees) {
        // Keep this in the same coordinate system as displayRotationToScreenOrientation.
        90 -> Surface.ROTATION_270
        180 -> Surface.ROTATION_180
        270 -> Surface.ROTATION_90
        else -> Surface.ROTATION_0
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