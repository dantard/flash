package com.kneadingcat.flash

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log

/**
 * One-shot "is the phone lying face down?" check.
 *
 * Nothing runs in the background: the sensor is switched on only when [check] is called (i.e. when
 * a notification arrives), a few readings are averaged, and it's switched off again — typically
 * within ~100 ms, never longer than [TIMEOUT_MS].
 *
 * Face down = gravity pointing out of the screen: z ≈ -9.8 m/s² when flat, screen to the table.
 */
class FaceDownDetector(context: Context) {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val handler = Handler(Looper.getMainLooper())

    // Gravity sensor filters out movement; fall back to the raw accelerometer.
    private val sensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    /**
     * Calls [onResult] on the main thread with the position: face down, or face up (screen to the sky,
     * see [FACE_UP_Z]). Without the sensor it reports face down, so alerts aren't blocked.
     */
    fun check(onResult: (faceDown: Boolean, faceUp: Boolean) -> Unit) {
        val s = sensor ?: return onResult(true, false)

        // Keep the CPU awake for the short measurement (alarm-triggered repeats may run while asleep).
        val wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FlashNotify::FaceDown")
        wakeLock.acquire(TIMEOUT_MS + 500)

        val zs = ArrayList<Float>(SAMPLES)
        var done = false

        lateinit var listener: SensorEventListener
        fun finish() {
            if (done) return
            done = true
            sensorManager.unregisterListener(listener)
            handler.removeCallbacksAndMessages(this)
            if (wakeLock.isHeld) wakeLock.release()
            // No readings in time: don't block the alert.
            val faceDown = zs.isEmpty() || zs.average() < FACE_DOWN_Z
            val faceUp = zs.isNotEmpty() && zs.average() > FACE_UP_Z
            Log.d(TAG, "z=${if (zs.isEmpty()) "n/a" else "%.1f".format(zs.average())} faceDown=$faceDown (${zs.size} samples)")
            onResult(faceDown, faceUp)
        }

        listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                zs.add(event.values[2])
                if (zs.size >= SAMPLES) finish()
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

        if (!sensorManager.registerListener(listener, s, SensorManager.SENSOR_DELAY_GAME, handler)) {
            if (wakeLock.isHeld) wakeLock.release()
            return onResult(true, false)
        }
        handler.postAtTime({ finish() }, this, android.os.SystemClock.uptimeMillis() + TIMEOUT_MS)
    }

    companion object {
        private const val TAG = "FaceDown"
        private const val SAMPLES = 5
        private const val TIMEOUT_MS = 500L
        /** About 45° or more past horizontal, screen down. */
        private const val FACE_DOWN_Z = -7f
        /** About 45° or more past horizontal, screen up. */
        private const val FACE_UP_Z = 7f
    }
}
