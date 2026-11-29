package ws.pomelo.flash

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService

/** Global on/off for all alerts, shared by the main screen and the quick-settings tile. */
object AlertState {
    private const val PREFS = "FlashPrefs"
    private const val KEY_PAUSED = "paused"
    private const val KEY_SCREEN_OFF_ONLY = "screen_off_only"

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
