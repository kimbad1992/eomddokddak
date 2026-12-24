package com.liquidglass.timer.rear

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.view.Display

/**
 * Manages the secondary rear OLED display (e.g., Xiaomi 18 Pro Max 976x596 displayId=1)
 * using standard Android DisplayManager + ActivityOptions.setLaunchDisplayId APIs.
 */
object RearDisplayController {

    @Volatile
    private var activeRearActivityRef: RearTimerActivity? = null

    fun registerActivity(activity: RearTimerActivity) {
        activeRearActivityRef = activity
    }

    fun unregisterActivity(activity: RearTimerActivity) {
        if (activeRearActivityRef === activity) {
            activeRearActivityRef = null
        }
    }

    fun findRearDisplay(context: Context): Display? {
        val displayManager = context.getSystemService(DisplayManager::class.java) ?: return null
        val presentationDisplays = displayManager.getDisplays(
            DisplayManager.DISPLAY_CATEGORY_PRESENTATION
        )
        presentationDisplays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }?.let {
            return it
        }
        return displayManager.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
    }

    fun hasRearDisplay(context: Context): Boolean = findRearDisplay(context) != null

    fun launchOnRearDisplay(context: Context): Boolean {
        val rearDisplay = findRearDisplay(context) ?: return false
        return try {
            val intent = Intent(context, RearTimerActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
            }
            val options = ActivityOptions.makeBasic()
                .setLaunchDisplayId(rearDisplay.displayId)
                .toBundle()
            context.startActivity(intent, options)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun dismissRearDisplay(context: Context) {
        activeRearActivityRef?.finish()
    }
}
