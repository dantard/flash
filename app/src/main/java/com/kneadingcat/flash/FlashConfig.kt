package com.kneadingcat.flash

import android.content.SharedPreferences
import android.graphics.drawable.Drawable
import java.util.UUID

/** One app an alert applies to. */
data class AlertApp(val packageName: String, val name: String, val icon: Drawable?)

data class FlashConfig(
    val id: String = UUID.randomUUID().toString(),
    /** Apps this alert listens to; empty = any app. */
    val apps: List<AlertApp>,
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
    var soundUri: String = "",
    /** Sound = say the sender's name (text to speech) instead of the beep or tone. */
    var speakName: Boolean = false
) {
    /** The pattern drives flash, vibration and the beep; a tone or the spoken name ignores it. */
    val usesPattern: Boolean get() = useFlash || useVibration || (useSound && soundUri.isEmpty() && !speakName)

    val senders: List<String> get() = splitNames(fromFilter)

    /** Name said when testing: the first sender in "From", else the first app's name. */
    val sampleName: String get() = senders.firstOrNull() ?: apps.firstOrNull()?.name ?: ""

    companion object {
        fun splitNames(s: String): List<String> = s.split(",").map { it.trim() }.filter { it.isNotEmpty() }

        /**
         * Packages an alert applies to (empty = any app). Alerts saved before multi-app support
         * have a single "_package" key, read here as a one-app set.
         */
        fun packages(prefs: SharedPreferences, id: String): List<String> {
            val multi = prefs.getString("${id}_packages", null)
            if (multi != null) return splitNames(multi)
            return listOfNotNull(prefs.getString("${id}_package", null)?.takeIf { it.isNotEmpty() })
        }
    }
}
