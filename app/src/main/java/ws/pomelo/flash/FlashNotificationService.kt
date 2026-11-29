package ws.pomelo.flash

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.*

class FlashNotificationService : NotificationListenerService() {
    private lateinit var flashManager: FlashManager

    /** Last content seen per notification key, to ignore re-posts/updates of the same message. */
    private val seenContent = HashMap<String, String>()
    /** Last time each package triggered an alert, to collapse bursts (e.g. message + summary). */
    private val lastAlertAt = HashMap<String, Long>()

    override fun onCreate() {
        super.onCreate()
        flashManager = FlashManager(this)
    }

    override fun onDestroy() {
        flashManager.release()
        super.onDestroy()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        // The system (or aggressive battery management) unbound us: ask to be bound again.
        Log.w(TAG, "Listener disconnected, requesting rebind")
        requestRebind(ComponentName(this, FlashNotificationService::class.java))
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        seenContent.remove(sbn.key)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg == packageName) return
        val n = sbn.notification
        // Group summaries ("3 new messages") accompany the real notification: skip them.
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        // Ongoing ones (music, calls in progress, downloads) are not new messages.
        if (sbn.isOngoing) return
        val prefs = getSharedPreferences("FlashPrefs", Context.MODE_PRIVATE)
        val configIds = prefs.getStringSet("config_ids", emptySet()) ?: emptySet()

        // Get notification content for filtering
        val extras = sbn.notification.extras
        // Titles are often styled (SpannableString), so read them as CharSequence, not String.
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() ?: ""
        // Grouped chats keep the individual messages in EXTRA_TEXT_LINES / EXTRA_MESSAGES.
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString(" ") ?: ""
        @Suppress("DEPRECATION")
        val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            ?.mapNotNull { (it as? android.os.Bundle)?.getCharSequence("text")?.toString() }
            ?.joinToString(" ") ?: ""
        val fullContent = "$title $text $bigText $lines $messages".lowercase()

        // Same notification re-posted with the same content (updates, re-sorts): not a new message.
        val contentKey = "$title|$text"
        if (seenContent[sbn.key] == contentKey) return
        if (seenContent.size > 500) seenContent.clear()
        seenContent[sbn.key] = contentKey

        val packageConfigs = mutableListOf<FlashConfigData>()

        for (id in configIds) {
            val configPackage = prefs.getString("${id}_package", "")
            if (configPackage == pkg && prefs.getBoolean("${id}_enabled", true)) {
                packageConfigs.add(FlashConfigData(
                    id = id,
                    filter = prefs.getString("${id}_filter", "")?.lowercase() ?: "",
                    pattern = prefs.getString("${id}_pattern", "200,200") ?: "200,200",
                    start = prefs.getString("${id}_start_time", "00:00") ?: "00:00",
                    end = prefs.getString("${id}_end_time", "23:59") ?: "23:59",
                    useFlash = prefs.getBoolean("${id}_use_flash", true),
                    useVibration = prefs.getBoolean("${id}_use_vibration", false),
                    useSound = prefs.getBoolean("${id}_use_sound", false),
                    toneHz = prefs.getInt("${id}_tone_hz", FlashManager.DEFAULT_TONE_HZ)
                ))
            }
        }

        if (packageConfigs.isEmpty()) return

        // 1. Try to find a specific filter match
        // 2. Fallback to the "empty" filter (Any) if no specific match found
        val matchedConfig = packageConfigs.filter { it.filter.isNotEmpty() }
            .find { fullContent.contains(it.filter) }
            ?: packageConfigs.find { it.filter.isEmpty() }

        matchedConfig?.let {
            if (isCurrentTimeInRange(it.start, it.end)) {
                val now = SystemClock.elapsedRealtime()
                if (now - (lastAlertAt[pkg] ?: 0L) < DEBOUNCE_MS) {
                    Log.d(TAG, "Debounced alert for $pkg")
                    return
                }
                lastAlertAt[pkg] = now
                flashManager.playPattern(it.pattern, it.useFlash, it.useVibration, it.useSound, it.toneHz)
            }
        }
    }

    private fun isCurrentTimeInRange(start: String, end: String): Boolean {
        val now = Calendar.getInstance()
        val currentMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val startMin = timeToMinutes(start)
        val endMin = timeToMinutes(end)

        return if (startMin <= endMin) {
            currentMinutes in startMin..endMin
        } else {
            // Overlap midnight (e.g., 22:00 to 07:00)
            currentMinutes >= startMin || currentMinutes <= endMin
        }
    }

    private fun timeToMinutes(time: String): Int {
        val parts = time.split(":")
        if (parts.size < 2) return 0
        return (parts[0].toIntOrNull() ?: 0) * 60 + (parts[1].toIntOrNull() ?: 0)
    }

    private data class FlashConfigData(
        val id: String,
        val filter: String,
        val pattern: String,
        val start: String,
        val end: String,
        val useFlash: Boolean,
        val useVibration: Boolean,
        val useSound: Boolean,
        val toneHz: Int
    )

    companion object {
        private const val TAG = "FlashNotification"
        private const val DEBOUNCE_MS = 3000L
    }
}
