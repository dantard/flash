package com.kneadingcat.flash

import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** The app's icon and who an alert is from, on black, even locked, for a couple of seconds. */
class ScreenBlinkActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var wasLocked = false
    private var resumed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        wasLocked = isLocked()
        fillScreen()
        coverNotifications()
        ScreenBlink.clear(this)
        handler.postDelayed({ close() }, CLOSE_MS)
    }

    /** Black up to the edges, with no system bars. */
    private fun fillScreen() {
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        setContentView(content())
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun content(): View {
        val view = layoutInflater.inflate(R.layout.activity_screen_blink, null)
        view.findViewById<TextView>(R.id.blinkName).text = intent.getStringExtra(EXTRA_NAME)
        val icon = view.findViewById<ImageView>(R.id.blinkIcon)
        try {
            icon.setImageDrawable(packageManager.getApplicationIcon(intent.getStringExtra(EXTRA_PACKAGE).orEmpty()))
        } catch (e: PackageManager.NameNotFoundException) {
            icon.setImageResource(R.mipmap.ic_launcher)
        }
        return view
    }

    /** The same again above everything, so notifications popping up don't show over it. */
    @SuppressLint("ClickableViewAccessibility")
    private fun coverNotifications() {
        val view = content()
        view.setOnTouchListener { _, _ -> finish(); true }
        ScreenOffService.cover(view)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    /** Needing a PIN or fingerprint; the lock screen itself comes and goes while the phone is waking. */
    private fun isLocked() = getSystemService(KeyguardManager::class.java).isDeviceLocked

    /** Turns the screen off again, unless the phone has been unlocked or something else is in front. */
    private fun close() {
        val untouched = resumed && isLocked() == wasLocked
        if (untouched && ScreenOffService.screenOff()) handler.postDelayed({ finish() }, OFF_MS) else finish()
    }

    /**
     * Someone is using the phone: get out of the way and leave the screen on.
     * (Not onUserInteraction: the system also calls it by itself while opening this.)
     */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        finish()
        return true
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        ScreenOffService.uncover()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PACKAGE = "package"
        const val EXTRA_NAME = "name"
        private const val CLOSE_MS = 2200L
        /** Closing once it's off, so the lock screen doesn't show for a moment. */
        private const val OFF_MS = 600L
    }
}
