package com.kneadingcat.flash

import android.graphics.drawable.Drawable
import java.util.UUID

data class FlashConfig(
    val id: String = UUID.randomUUID().toString(),
    val packageName: String,
    val appName: String,
    val icon: Drawable?,
    var pattern: String,
    var filterText: String = "",
    var fromFilter: String = "",
    var startTime: String, // e.g., "22:00"
    var endTime: String,   // e.g., "07:00"
    var isEnabled: Boolean,
    var useFlash: Boolean = true,
    var useVibration: Boolean = false,
    var useSound: Boolean = false,
    var toneHz: Int = FlashManager.DEFAULT_TONE_HZ,
    var repeatMinutes: Int = 0,
    var soundUri: String = ""
) {
    /** The pattern drives flash, vibration and the beep; a tone alone plays once and ignores it. */
    val usesPattern: Boolean get() = useFlash || useVibration || (useSound && soundUri.isEmpty())
}
