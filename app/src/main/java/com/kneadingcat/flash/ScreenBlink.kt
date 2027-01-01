package com.kneadingcat.flash

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/**
 * If the screen is off, shows for a moment who the alert is from, by opening [ScreenBlinkActivity] with a
 * full-screen notification. A wake lock would be simpler, but Samsung refuses it to apps while
 * Do Not Disturb is on.
 */
object ScreenBlink {
    private const val CHANNEL = "screen_wake"
    private const val ID = 7703
    private const val TIMEOUT_MS = 4000L

    /** Android 14+ asks the user to allow full-screen notifications. */
    fun canLight(context: Context): Boolean = Build.VERSION.SDK_INT < 34 ||
        context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    /** With the screen already on nothing is shown: someone may be using the phone. */
    fun fire(context: Context, pkg: String, name: String) {
        if (context.getSystemService(PowerManager::class.java).isInteractive) return
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled() || !canLight(context)) return
        if (Build.VERSION.SDK_INT >= 26) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.wake_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                }
            )
        }
        val screen = PendingIntent.getActivity(context, ID,
            Intent(context, ScreenBlinkActivity::class.java)
                .putExtra(ScreenBlinkActivity.EXTRA_PACKAGE, pkg)
                .putExtra(ScreenBlinkActivity.EXTRA_NAME, name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // An alarm, to get through Do Not Disturb, and not setSilent(): either way the system would
        // drop the full-screen part. The channel already has no sound.
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile_bolt)
            .setContentTitle(context.getString(R.string.app_name))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setFullScreenIntent(screen, true)
            .setTimeoutAfter(TIMEOUT_MS)
            .setAutoCancel(true)
            .build()
        manager.cancel(ID)
        try {
            manager.notify(ID, n)
        } catch (e: SecurityException) {
            // Not allowed to notify: the light still flashes.
        }
    }

    /** Takes the notification away once the screen is lit. */
    fun clear(context: Context) = NotificationManagerCompat.from(context).cancel(ID)
}
