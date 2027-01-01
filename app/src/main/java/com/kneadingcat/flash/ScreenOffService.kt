package com.kneadingcat.flash

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

/**
 * Helps [ScreenBlinkActivity] with what only this kind of service may do: turn the screen off again
 * (the same as pressing the power button, so the fingerprint still unlocks) and cover the
 * notifications that pop up. It receives no events and can't read the screen.
 */
class ScreenOffService : AccessibilityService() {
    override fun onServiceConnected() { running = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        if (running === this) running = null
        removeCover()
        super.onDestroy()
    }

    private var cover: View? = null

    private fun addCover(view: View) {
        removeCover()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE
        )
        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= 30) params.fitInsetsTypes = 0
        try {
            getSystemService(WindowManager::class.java).addView(view, params)
            cover = view
        } catch (e: RuntimeException) {
            // Without it the activity shows the same, only with notifications over it.
        }
    }

    private fun removeCover() {
        cover?.let { getSystemService(WindowManager::class.java).removeViewImmediate(it) }
        cover = null
    }

    companion object {
        private var running: ScreenOffService? = null

        /** Shows [view] over everything, notifications included, until [uncover]. */
        fun cover(view: View) { running?.addCover(view) }
        fun uncover() { running?.removeCover() }

        fun screenOff(): Boolean =
            Build.VERSION.SDK_INT >= 28 && running?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true

        fun isEnabled(context: Context): Boolean {
            val me = ComponentName(context, ScreenOffService::class.java)
            return Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
