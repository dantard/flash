package com.kneadingcat.flash

import android.content.Context
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.*
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Plays a pattern (ON, OFF, ON, ... in ms) on flash, vibration and sound, keeping all three in step.
 *
 * Sound and vibration are each prepared up front as a single waveform covering the whole pattern
 * and started together; the torch is switched against absolute times from the same start instant.
 * This avoids the drift you get from starting a separate beep/vibration on every ON segment.
 *
 * Sound and vibration use the ALARM usage so they get through Do Not Disturb (alarms are allowed
 * in DND by default).
 */
class FlashManager(private val context: Context) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager

    @Suppress("DEPRECATION")
    private val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        vibratorManager.defaultVibrator
    } else {
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /** Max torch strength level (Android 13+); 1 means the flash can't be dimmed. */
    val maxTorchLevel: Int by lazy {
        val id = cameraId
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || id == null) 1
        else try {
            cameraManager.getCameraCharacteristics(id)
                .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
        } catch (e: Exception) { 1 }
    }
    val isTorchDimmable: Boolean get() = maxTorchLevel > 1
    @Volatile private var torchLevel = 0 // level for the current run; 0 = default

    private val alarmAudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private var cameraId: String? = try {
        // Prefer a camera that actually has a flash unit (usually the back one).
        cameraManager.cameraIdList.firstOrNull { id ->
            cameraManager.getCameraCharacteristics(id)
                .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    } catch (e: Exception) { null }

    // Torch state as reported by the system, so we never override someone else's use of it.
    @Volatile private var torchOn = false
    @Volatile private var torchAvailable = true          // false while another app holds the camera
    @Volatile private var lastOwnTorchChange = 0L        // when we last switched it ourselves
    @Volatile private var currentRunUsesFlash = false

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, enabled: Boolean) {
            if (id == cameraId) { torchOn = enabled; torchAvailable = true }
        }
        override fun onTorchModeUnavailable(id: String) {
            if (id == cameraId) torchAvailable = false
        }
    }

    init {
        try {
            cameraManager.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper()))
        } catch (e: Exception) {
            Log.e(TAG, "Cannot register torch callback", e)
        }
    }

    // ---- Text to speech (says the sender's name), created on first use ----

    private var tts: TextToSpeech? = null
    private var ttsReady: CompletableDeferred<Boolean>? = null
    private val utteranceDone = HashMap<String, CompletableDeferred<Unit>>()

    /** The engine, once initialised (null if there is none or it failed). */
    private suspend fun ttsEngine(): TextToSpeech? {
        val ready = synchronized(this) {
            ttsReady ?: CompletableDeferred<Boolean>().also { deferred ->
                ttsReady = deferred
                tts = TextToSpeech(context.applicationContext) { status ->
                    deferred.complete(status == TextToSpeech.SUCCESS)
                }
            }
        }
        val ok = withTimeoutOrNull(TTS_INIT_TIMEOUT_MS) { ready.await() } ?: false
        val engine = tts ?: return null
        if (!ok) return null
        engine.setAudioAttributes(alarmAudioAttributes) // alarm usage: heard in DND
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {}
            override fun onDone(id: String) { synchronized(utteranceDone) { utteranceDone.remove(id) }?.complete(Unit) }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String) { synchronized(utteranceDone) { utteranceDone.remove(id) }?.complete(Unit) }
        })
        return engine
    }

    /** Says [text] and waits until it has been spoken (max [maxMs]). */
    private suspend fun speak(text: String, maxMs: Long = MAX_TONE_MS) {
        val engine = ttsEngine() ?: run { Log.w(TAG, "No text-to-speech engine"); return }
        val id = "flash-" + SystemClock.elapsedRealtime()
        val done = CompletableDeferred<Unit>()
        synchronized(utteranceDone) { utteranceDone[id] = done }
        try {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
            withTimeoutOrNull(maxMs) { done.await() }
        } finally {
            synchronized(utteranceDone) { utteranceDone.remove(id) }
            if (!done.isCompleted) try { engine.stop() } catch (e: Exception) {}
        }
    }

    private val job = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.Default + job)
    private var activeJob: Job? = null

    fun playPattern(
        pattern: String,
        useFlash: Boolean,
        useVibration: Boolean,
        useSound: Boolean,
        toneHz: Int = DEFAULT_TONE_HZ,
        soundUri: String? = null,
        speakText: String? = null,
        /** Read aloud once the alert has finished (the message itself), whatever the outputs. */
        readAfter: String? = null,
        /** Called (on a background thread) when the round finishes on its own; not when stopped or superseded. */
        onDone: (() -> Unit)? = null
    ) {
        Log.d(TAG, "playPattern: $pattern, flash=$useFlash, vib=$useVibration, sound=$useSound, tone=${toneHz}Hz, uri=$soundUri")
        val timings = pattern.split(",").mapNotNull { it.trim().toLongOrNull() }.filter { it > 0 }
        if (timings.isEmpty()) return
        val totalMs = timings.sum().coerceAtMost(MAX_PATTERN_MS)

        synchronized(this) {
            val previous = activeJob
            val interrupting = previous?.isActive == true
            // Leave the torch alone if the camera is in use or the user switched the torch on.
            // When interrupting our own pattern the torch may be on because of us, so keep that decision.
            val flashAllowed = useFlash && cameraId != null &&
                if (interrupting) currentRunUsesFlash else torchAvailable && !isTorchOnByOthers()
            if (useFlash && !flashAllowed) Log.d(TAG, "Torch busy (camera in use or torch on): skipping flash")
            currentRunUsesFlash = flashAllowed
            val id = if (flashAllowed) cameraId else null

            previous?.cancel()
            activeJob = scope.launch {
                // Let the previous run clean up (torch off, vibration cancel) before we start,
                // otherwise its cleanup could cut into this run.
                previous?.join()
                val wakeLock = try {
                    powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FlashNotify::Lock")
                } catch (e: Exception) { null }
                var track: AudioTrack? = null
                var player: MediaPlayer? = null
                var vibrating = false
                var savedAlarmVolume: Int? = null

                try {
                    wakeLock?.acquire(totalMs + MAX_TONE_MS + 5000 + (if (readAfter != null) MAX_READ_MS else 0))

                    // Prepare everything before starting, so the start is simultaneous.
                    // Sound: a notification tone (plays once, can't follow the pattern) or the beep.
                    // Or the sender's name, spoken (also doesn't follow the pattern).
                    val say = speakText?.takeIf { useSound && it.isNotBlank() }
                    if (say == null && useSound && !soundUri.isNullOrEmpty()) player = buildPlayer(soundUri)
                    if (say == null && useSound && player == null) track = buildTrack(timings, totalMs, toneHz.toDouble())
                    torchLevel = if (isTorchDimmable)
                        (AlertState.torchStrengthPct(context) * maxTorchLevel / 100f).roundToInt().coerceIn(1, maxTorchLevel)
                    else 0
                    // Own sound volume: temporarily set the alarm stream, restored in finally.
                    if ((track != null || player != null || say != null || readAfter != null) && AlertState.isBeepVolumeCustom(context)) {
                        try {
                            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                            val target = (AlertState.beepVolumePct(context) * max / 100f).roundToInt().coerceIn(1, max)
                            savedAlarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
                            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, target, 0)
                        } catch (e: Exception) {
                            Log.e(TAG, "Cannot set sound volume", e)
                            savedAlarmVolume = null
                        }
                    }
                    val vibWave = if (useVibration) buildVibration(timings) else null

                    val start = SystemClock.elapsedRealtime()
                    track?.play()
                    player?.start()
                    vibWave?.let { vibrate(it); vibrating = true }
                    val speech = say?.let { launch { speak(it) } }

                    // Torch: switch at absolute offsets from start (no cumulative drift).
                    var offset = 0L
                    for ((i, ms) in timings.withIndex()) {
                        if (offset >= totalMs) break
                        if (id != null) setTorch(id, i % 2 == 0)
                        offset += ms
                        val wait = start + offset - SystemClock.elapsedRealtime()
                        if (wait > 0) delay(wait)
                    }
                    if (id != null) setTorch(id, false)

                    // Let the audio finish before releasing: the pattern, or the whole tone (max 10 s).
                    val soundMs = player?.duration?.toLong()?.coerceIn(0, MAX_TONE_MS) ?: 0L
                    val remaining = start + maxOf(totalMs, soundMs) + 50 - SystemClock.elapsedRealtime()
                    if (remaining > 0) delay(remaining)
                    speech?.join()
                    readAfter?.takeIf { it.isNotBlank() }?.let { speak(it, MAX_READ_MS) }
                    onDone?.invoke()
                } catch (e: CancellationException) {
                    // superseded by a newer pattern
                } catch (e: Exception) {
                    Log.e(TAG, "Error playing pattern", e)
                } finally {
                    if (id != null) setTorch(id, false)
                    track?.let {
                        try { it.stop() } catch (e: Exception) {}
                        it.release()
                    }
                    player?.let {
                        try { it.stop() } catch (e: Exception) {}
                        it.release()
                    }
                    savedAlarmVolume?.let {
                        try { audioManager.setStreamVolume(AudioManager.STREAM_ALARM, it, 0) } catch (e: Exception) {}
                    }
                    if (vibrating) try { vibrator.cancel() } catch (e: Exception) {}
                    if (wakeLock?.isHeld == true) {
                        try { wakeLock.release() } catch (e: Exception) {}
                    }
                }
            }
        }
    }

    fun stop() {
        synchronized(this) { activeJob?.cancel() }
    }

    fun release() {
        job.cancel()
        try { tts?.shutdown() } catch (e: Exception) {}
        try { cameraManager.unregisterTorchCallback(torchCallback) } catch (e: Exception) {}
    }

    /** Torch is on and it wasn't us (our own changes are reported back with a small delay). */
    private fun isTorchOnByOthers(): Boolean =
        torchOn && SystemClock.elapsedRealtime() - lastOwnTorchChange > 1000

    private fun setTorch(id: String, on: Boolean) {
        lastOwnTorchChange = SystemClock.elapsedRealtime()
        try {
            val level = torchLevel
            if (on && level > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                cameraManager.turnOnTorchWithStrengthLevel(id, level)
            } else {
                cameraManager.setTorchMode(id, on)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Torch error", e)
        }
    }

    /** Waveform as OFF, ON, OFF, ON... (a 0 ms OFF first), or null if there's no vibrator. */
    private fun buildVibration(timings: List<Long>): LongArray? {
        if (!vibrator.hasVibrator()) return null
        val wave = LongArray(timings.size + 1)
        timings.forEachIndexed { i, ms -> wave[i + 1] = ms }
        return wave
    }

    @Suppress("DEPRECATION")
    private fun vibrate(wave: LongArray) {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> vibrator.vibrate(
                VibrationEffect.createWaveform(wave, -1),
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
                vibrator.vibrate(VibrationEffect.createWaveform(wave, -1), alarmAudioAttributes)
            else -> vibrator.vibrate(wave, -1, alarmAudioAttributes) // Android 7.x
        }
    }

    /** A notification tone on the alarm stream (so it plays in DND). Null if it can't be loaded. */
    private fun buildPlayer(uri: String): MediaPlayer? = try {
        MediaPlayer().apply {
            setAudioAttributes(alarmAudioAttributes)
            setDataSource(context, Uri.parse(uri))
            prepare()
        }
    } catch (e: Exception) {
        Log.e(TAG, "Cannot load sound $uri, falling back to beep", e)
        null
    }

    /** One static AudioTrack holding the whole pattern: tone during ON, silence during OFF. */
    private fun buildTrack(timings: List<Long>, totalMs: Long, toneHz: Double): AudioTrack? = try {
        val numSamples = (SAMPLE_RATE * totalMs / 1000).toInt().coerceAtLeast(1)
        val buffer = ShortArray(numSamples)
        val fade = SAMPLE_RATE * 4 / 1000 // 4 ms ramps avoid clicks
        var pos = 0
        for ((i, ms) in timings.withIndex()) {
            val len = (SAMPLE_RATE * ms / 1000).toInt()
            if (i % 2 == 0) {
                val f = minOf(fade, len / 2)
                for (j in 0 until len) {
                    val idx = pos + j
                    if (idx >= numSamples) break
                    val env = when {
                        f == 0 -> 1.0
                        j < f -> j.toDouble() / f
                        j >= len - f -> (len - 1 - j).toDouble() / f
                        else -> 1.0
                    }
                    buffer[idx] = (sin(2 * PI * toneHz * idx / SAMPLE_RATE) * env * AMPLITUDE).toInt().toShort()
                }
            }
            pos += len
            if (pos >= numSamples) break
        }

        AudioTrack.Builder()
            .setAudioAttributes(alarmAudioAttributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(numSamples * 2)
            .build()
            .also { it.write(buffer, 0, numSamples) }
    } catch (e: Exception) {
        Log.e(TAG, "Sound error", e)
        null
    }

    companion object {
        private const val TAG = "FlashManager"
        private const val SAMPLE_RATE = 44100
        const val DEFAULT_TONE_HZ = 1000
        const val MIN_TONE_HZ = 200
        const val MAX_TONE_HZ = 4000
        private const val AMPLITUDE = Short.MAX_VALUE * 0.8
        private const val MAX_PATTERN_MS = 25_000L
        private const val MAX_TONE_MS = 10_000L
        /** Longest message read aloud. */
        const val MAX_READ_MS = 60_000L
        private const val TTS_INIT_TIMEOUT_MS = 3_000L
    }
}
