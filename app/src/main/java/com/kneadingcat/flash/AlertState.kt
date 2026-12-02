package com.kneadingcat.flash

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService

/** Global on/off for all alerts, shared by the main screen and the quick-settings tile. */
object AlertState {
    private const val PREFS = "FlashPrefs"
    private const val KEY_PAUSED = "paused"
    private const val KEY_SCREEN_OFF_ONLY = "screen_off_only"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Torch brightness, 10..100 % of the maximum level (Android 13+ with a dimmable flash). */
    fun torchStrengthPct(context: Context): Int = prefs(context).getInt("torch_strength_pct", 100)
    fun setTorchStrengthPct(context: Context, v: Int) = prefs(context).edit().putInt("torch_strength_pct", v).apply()

    /** When on, the beep plays at [beepVolumePct] of the alarm stream's range, whatever the alarm volume. */
    fun isBeepVolumeCustom(context: Context): Boolean = prefs(context).getBoolean("beep_volume_custom", false)
    fun setBeepVolumeCustom(context: Context, v: Boolean) = prefs(context).edit().putBoolean("beep_volume_custom", v).apply()
    fun beepVolumePct(context: Context): Int = prefs(context).getInt("beep_volume_pct", 80)
    fun setBeepVolumePct(context: Context, v: Int) = prefs(context).edit().putInt("beep_volume_pct", v).apply()

    /** Main list shows only each alert's name and switch (see [CardFields]). */
    fun isCompactList(context: Context): Boolean = prefs(context).getBoolean("compact_list", false)
    fun setCompactList(context: Context, v: Boolean) = prefs(context).edit().putBoolean("compact_list", v).apply()

    /** Alert only when the phone lies face down (checked only when a notification arrives). */
    fun isFaceDownOnly(context: Context): Boolean = prefs(context).getBoolean("face_down_only", false)
    fun setFaceDownOnly(context: Context, v: Boolean) = prefs(context).edit().putBoolean("face_down_only", v).apply()

    /** Alert only while Do Not Disturb is on. */
    fun isDndOnly(context: Context): Boolean = prefs(context).getBoolean("dnd_only", false)
    fun setDndOnly(context: Context, v: Boolean) = prefs(context).edit().putBoolean("dnd_only", v).apply()

    /** Do Not Disturb (any mode: priority only, alarms only, total silence) is on now. */
    fun isDndOn(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val filter = nm.currentInterruptionFilter
        return filter != android.app.NotificationManager.INTERRUPTION_FILTER_ALL &&
            filter != android.app.NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    /** Apps commonly used for calls, offered when turning the old call setting into an alert. */
    private val KNOWN_CALL_APPS = listOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.thoughtcrime.securesms",
        "com.facebook.orca", "com.viber.voip", "com.skype.raider", "com.google.android.apps.tachyon"
    )

    /**
     * The old global "flash on incoming calls" switch becomes an alert: anyone, calls from the
     * phone app and the installed call apps, flash only, with the old call pattern. Runs once.
     */
    fun migrateCallFlash(context: Context) {
        val p = prefs(context)
        if (!p.contains("call_flash")) return
        val wasOn = p.getBoolean("call_flash", false)
        val edit = p.edit().remove("call_flash")
        if (wasOn) {
            val pm = context.packageManager
            val dialer = try {
                (context.getSystemService(Context.TELECOM_SERVICE) as android.telecom.TelecomManager).defaultDialerPackage
            } catch (e: Exception) { null }
            val apps = (listOfNotNull(dialer) + KNOWN_CALL_APPS).distinct().filter {
                try { pm.getApplicationInfo(it, 0); true } catch (e: Exception) { false }
            }
            if (apps.isNotEmpty()) {
                val id = java.util.UUID.randomUUID().toString()
                val ids = (p.getStringSet("config_ids", emptySet()) ?: emptySet()) + id
                edit.putStringSet("config_ids", ids)
                    .putString("${id}_packages", "")
                    .putString("${id}_call_packages", apps.joinToString(","))
                    .putString("${id}_pattern", FlashNotificationService.CALL_PATTERN.pattern)
                    .putBoolean("${id}_use_flash", true)
                    .putBoolean("${id}_enabled", true)
            }
        }
        edit.apply()
    }

    /** Short description of the global conditions, for the status card. */
    fun conditionsSummary(context: Context): String = listOfNotNull(
        if (isScreenOffOnly(context)) context.getString(R.string.cond_screen_off) else null,
        if (isDndOnly(context)) context.getString(R.string.cond_dnd) else null,
        if (isFaceDownOnly(context)) context.getString(R.string.cond_face_down) else null
    ).joinToString(" · ")

    /** Alert only when the phone isn't being used (applies to every app). */
    fun isScreenOffOnly(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SCREEN_OFF_ONLY, false)

    fun setScreenOffOnly(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_SCREEN_OFF_ONLY, value).apply()
    }

    fun isPaused(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_PAUSED, false)

    fun setPaused(context: Context, paused: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_PAUSED, paused).apply()
        if (paused) FlashNotificationService.instance?.onPaused()
        // Refresh the tile if it's in the user's quick settings.
        try {
            TileService.requestListeningState(context, ComponentName(context, PauseTileService::class.java))
        } catch (e: Exception) { }
    }
}
