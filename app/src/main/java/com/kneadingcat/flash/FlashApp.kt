package com.kneadingcat.flash

import android.app.Application
import com.google.android.material.color.DynamicColors

class FlashApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Material You: take colours from the wallpaper on Android 12+.
        DynamicColors.applyToActivitiesIfAvailable(this)
        AlertState.migrateCallFlash(this)
    }
}
