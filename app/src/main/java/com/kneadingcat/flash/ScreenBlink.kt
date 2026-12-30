package com.kneadingcat.flash

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/**
 * Makes the system blink the screen: it does so for notifications of the apps chosen in
 * Settings > Notifications > "Flash notification" (Samsung). Flash posts a silent one and takes
 * it back straight away, so nothing stays on the screen.
 */
object ScreenBlink {
    private const val CHANNEL = "screen_blink"
    private const val ID = 7702
    private const val SHOWN_MS = 500L
    private val handler = Handler(Looper.getMainLooper())

    fun fire(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= 26) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.blink_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                }
            )
        }
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile_bolt)
            .setContentTitle(context.getString(R.string.app_name))
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(ID, n)
        } catch (e: SecurityException) {
            return
        }
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ manager.cancel(ID) }, SHOWN_MS)
    }
}
