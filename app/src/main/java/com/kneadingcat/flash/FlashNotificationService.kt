package com.kneadingcat.flash

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.*

class FlashNotificationService : NotificationListenerService() {
    private lateinit var flashManager: FlashManager
    private lateinit var faceDownDetector: FaceDownDetector
    private lateinit var alarmManager: AlarmManager
    private lateinit var powerManager: PowerManager
    private lateinit var keyguardManager: KeyguardManager

    /** Tells new messages apart from re-posts of ones already seen. */
    private val messageTracker = NewMessageTracker()
    /** Last time each config triggered an alert, to collapse bursts. */
    private val lastAlertAt = HashMap<String, Long>()
    /** Pending "repeat until seen" alerts, by notification key. */
    private val repeats = HashMap<String, Repeat>()

    private class Repeat(val config: FlashConfigData, val name: String, var count: Int = 0)

    /** When the screen last turned on (elapsedRealtime). */
    @Volatile private var screenOnAt = 0L

    /**
     * Unlocking the phone counts as having seen the notifications: stop all repeats.
     * Also tracks when the screen turns on, see [isScreenInUse].
     */
    private val userPresentReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> screenOnAt = SystemClock.elapsedRealtime()
                Intent.ACTION_USER_PRESENT -> {
                    if (repeats.isNotEmpty()) Log.d(TAG, "User present: cancelling ${repeats.size} repeat(s)")
                    cancelAllRepeats()
                }
            }
        }
    }

    /**
     * Screen on, and not just because this notification woke it: many phones (Samsung included)
     * light the screen when a notification arrives, so by the time we check it's already on.
     */
    private fun isScreenInUse(): Boolean =
        powerManager.isInteractive && SystemClock.elapsedRealtime() - screenOnAt > SCREEN_WAKE_GRACE_MS

    override fun onCreate() {
        super.onCreate()
        instance = this
        flashManager = FlashManager(this)
        faceDownDetector = FaceDownDetector(this)
        alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        ContextCompat.registerReceiver(
            this, userPresentReceiver,
            IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(Intent.ACTION_SCREEN_ON) },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        startCallStateListener()
    }

    override fun onDestroy() {
        stopCallStateListener()
        stopCallFlash("service destroyed")
        cancelAllRepeats()
        try { unregisterReceiver(userPresentReceiver) } catch (e: Exception) {}
        flashManager.release()
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        // The system (or aggressive battery management) unbound us: ask to be bound again.
        Log.w(TAG, "Listener disconnected, requesting rebind")
        requestRebind(ComponentName(this, FlashNotificationService::class.java))
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.key == ringingCallKey) stopCallFlash("call notification removed")
        messageTracker.forget(sbn.key)
        cancelRepeat(sbn.key)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg == packageName) return
        if (AlertState.isPaused(this)) return
        val n = sbn.notification

        // Incoming calls: their notification is "ongoing", so handle them before the filter below.
        if (n.category == Notification.CATEGORY_CALL) {
            handleCallNotification(sbn)
            return
        }

        // Group summaries ("3 new messages") accompany the real notification: skip them.
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        // Ongoing ones (music, calls in progress, downloads) are not new messages.
        if (sbn.isOngoing) return
        val prefs = getSharedPreferences("FlashPrefs", Context.MODE_PRIVATE)
        val configIds = prefs.getStringSet("config_ids", emptySet()) ?: emptySet()

        // Work out what is new in this notification (chat apps re-post all unread messages).
        val extras = n.extras
        // Titles are often styled (SpannableString), so read them as CharSequence, not String.
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() ?: ""
        @Suppress("DEPRECATION")
        val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            ?.mapNotNull { b ->
                val bundle = b as? android.os.Bundle ?: return@mapNotNull null
                val msg = bundle.getCharSequence("text")?.toString() ?: return@mapNotNull null
                @Suppress("DEPRECATION")
                val sender = bundle.getCharSequence("sender")?.toString()
                    ?: (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                        (bundle.getParcelable("sender_person") as? android.app.Person)?.name?.toString() else null)
                    ?: ""
                NewMessageTracker.Message(bundle.getLong("time"), msg, sender)
            } ?: emptyList()
        val fallback = if (bigText.isNotEmpty()) bigText else text
        val fresh = messageTracker.newMessages(sbn.key, messages, fallback, "$title|$fallback|${n.`when`}")
            ?: return // re-post / update without a new message
        // Message filter: the new message(s) only (plus the title, as before).
        val fullContent = "$title " + fresh.joinToString(" ") { it.text }
        // "From" filter: chat/group name, notification title and the senders of the new messages.
        val conversation = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString() ?: ""
        // Group name as people say it: WhatsApp's "test (4 mensajes)" becomes "test".
        val group = groupName(conversation)
        val isGroupChat = extras.getBoolean(EXTRA_IS_GROUP_CONVERSATION, false) || group.isNotEmpty()
        val senderContent = (listOf(title, conversation) + fresh.map { it.sender }).joinToString(" | ")

        val packageConfigs = configIds
            .filter { id ->
                prefs.getBoolean("${id}_enabled", true) &&
                    pkg in FlashConfig.packages(prefs, id)
            }
            .map { FlashConfigData.load(prefs, it) }
            // "Include messages in groups" off: this alert is for private chats only.
            .filter { it.groupMessages || !isGroupChat }
        if (packageConfigs.isEmpty()) return

        // Most specific match wins; a config with no filter is the fallback.
        val config = FilterMatcher.best(packageConfigs, fullContent, senderContent, { it.filter }, { it.from }) ?: return

        if (!isCurrentTimeInRange(config.start, config.end)) return
        if (AlertState.isScreenOffOnly(this) && isScreenInUse()) {
            Log.d(TAG, "Screen is on: skipping alert for $pkg")
            return
        }
        if (AlertState.isDndOnly(this) && !AlertState.isDndOn(this)) {
            Log.d(TAG, "Do Not Disturb is off: skipping alert for $pkg")
            return
        }

        // Log what triggered this config (also messages folded into a debounced burst).
        val postedAt = System.currentTimeMillis()
        AlertHistory.add(this, config.id, fresh.map { m ->
            val sender = m.sender.ifEmpty { title }
            val who = if (group.isNotEmpty() && !group.equals(sender, ignoreCase = true))
                "$group · $sender" else sender
            AlertHistory.Entry(if (m.time > 0) m.time else postedAt, who, m.text)
        })

        // Silent config (no flash, vibration, sound or reading): only logged above.
        if (!config.useFlash && !config.useVibration && !config.useSound && !config.readMessage) return
        // A ringing call's alert has priority (a message would cut its loop).
        if (ringingCallKey != null) return

        val now = SystemClock.elapsedRealtime()
        // Per config, so an "xxx" right after an "hhh" in the same app still alerts.
        if (now - (lastAlertAt[config.id] ?: 0L) < DEBOUNCE_MS) {
            Log.d(TAG, "Debounced alert for ${config.id}")
            return
        }
        lastAlertAt[config.id] = now
        // Name to say (spoken-name sound): who sent the latest new message, else the title.
        // In a group: "Ana in Family".
        val sender = fresh.lastOrNull()?.sender?.ifEmpty { null }
        val name = when {
            sender != null && group.isNotEmpty() && !group.equals(sender, ignoreCase = true) ->
                getString(R.string.speak_in_group, sender, group)
            sender != null -> sender
            else -> title.ifEmpty { appLabel(pkg) }
        }
        // Read aloud after the alert: the new message(s), not older ones re-posted with them.
        // Who sent it goes first, unless the sound already said the name.
        val readText = if (config.readMessage)
            fresh.joinToString(". ") { it.text.trim() }.take(MAX_READ_CHARS).ifBlank { null }
                ?.let { if (config.useSound && config.speakName) it else getString(R.string.read_with_name, name, it) }
        else null
        playIfPositionAllows(config, name, readText)

        if (config.repeatMinutes > 0) {
            repeats[sbn.key] = Repeat(config, name)
            scheduleRepeat(sbn.key, config.repeatMinutes)
        }
    }

    /** Paused from the app or the tile: stop what's playing and drop pending repeats. */
    fun onPaused() {
        stopCallFlash("paused")
        cancelAllRepeats()
        flashManager.stop()
    }

    /**
     * With "only when face down" on, read the orientation now (sensor on for a moment, then off)
     * and alert only if the phone is lying screen-down. Otherwise alert straight away.
     */
    private fun playIfPositionAllows(c: FlashConfigData, name: String, readText: String? = null) {
        if (!AlertState.isFaceDownOnly(this) && !c.useFlash) return play(c, name, readText)
        // Face up with the flash on: the screen flashes instead of the light, through a short notification.
        faceDownDetector.check { faceDown, faceUp ->
            if (AlertState.isFaceDownOnly(this) && !faceDown) { Log.d(TAG, "Not face down: skipping alert"); return@check }
            play(c, name, readText, screenFlash = faceUp && c.useFlash)
        }
    }

    /** [screenFlash]: the screen blinks (see ScreenBlink) and the light stays off. */
    private fun play(c: FlashConfigData, name: String, readText: String? = null, screenFlash: Boolean = false) {
        if (screenFlash) ScreenBlink.fire(this)
        flashManager.playPattern(c.pattern, c.useFlash && !screenFlash, c.useVibration, c.useSound, c.toneHz, c.soundUri,
            if (c.speakName) name else null, readText)
    }

    /**
     * A chat's group name without what apps add to it: direction marks and a trailing message
     * count ("test (4 mensajes)", "Family (2 messages)").
     */
    private fun groupName(conversation: String): String =
        conversation.replace(BIDI_MARKS, "").replace(MESSAGE_COUNT, "").trim()

    private fun appLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) { "" }

    // ---- Incoming calls -----------------------------------------------------------------------

    private var ringingCallKey: String? = null
    /** Alert playing for the ringing call, and the caller's name (for the spoken-name sound). */
    private var ringingConfig: FlashConfigData? = null
    private var ringingName = ""
    private var ringingIsPhoneCall = false
    private var callFlashStartedAt = 0L
    private val callHandler = android.os.Handler(android.os.Looper.getMainLooper())

    /**
     * Ringing vs. in progress: Android 12+ call-style notifications say so explicitly
     * (EXTRA_CALL_TYPE: 1 = incoming). Otherwise a ringing call has a full-screen intent and no
     * running call timer.
     */
    private fun isRinging(n: Notification): Boolean {
        val type = n.extras.getInt(EXTRA_CALL_TYPE, -1)
        if (type != -1) return type == CALL_TYPE_INCOMING
        val hasTimer = n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        return n.fullScreenIntent != null && !hasTimer
    }

    // ---- Ordinary phone calls --------------------------------------------------------------
    // Their notification can't be trusted to say whether the call is ringing (Samsung's in-call
    // screen says "ongoing" while it rings, and looks different over the home screen or an app),
    // so the phone's call state decides. Needs READ_PHONE_STATE; the caller's name still comes
    // from the notification.

    private var phoneCallState = TelephonyManager.CALL_STATE_IDLE
    /** TelephonyCallback (Android 12+) or PhoneStateListener; null when not listening. */
    private var callStateListener: Any? = null

    /** Starts following the call state if the permission is granted (also called after it is). */
    fun startCallStateListener() {
        if (callStateListener != null || !Permissions.hasPhoneState(this)) return
        val tm = getSystemService(TELEPHONY_SERVICE) as? TelephonyManager ?: return
        try {
            callStateListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) = onPhoneCallState(state)
                }
                tm.registerTelephonyCallback(mainExecutor, cb)
                cb
            } else {
                @Suppress("DEPRECATION")
                val l = object : PhoneStateListener() {
                    @Deprecated("Deprecated in Java")
                    override fun onCallStateChanged(state: Int, phoneNumber: String?) = onPhoneCallState(state)
                }
                @Suppress("DEPRECATION")
                tm.listen(l, PhoneStateListener.LISTEN_CALL_STATE)
                l
            }
            Log.d(TAG, "Following the phone call state")
        } catch (e: SecurityException) {
            Log.w(TAG, "No permission for the phone call state", e)
        }
    }

    private fun stopCallStateListener() {
        val tm = getSystemService(TELEPHONY_SERVICE) as? TelephonyManager ?: return
        when (val l = callStateListener) {
            is TelephonyCallback -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) tm.unregisterTelephonyCallback(l)
            is PhoneStateListener -> @Suppress("DEPRECATION") tm.listen(l, PhoneStateListener.LISTEN_NONE)
        }
        callStateListener = null
    }

    private fun onPhoneCallState(state: Int) {
        phoneCallState = state
        Log.d(TAG, "Phone call state: $state")
        if (state == TelephonyManager.CALL_STATE_RINGING) {
            if (AlertState.isPaused(this)) return
            // The call's notification may already be posted (or arrives later: onNotificationPosted).
            val sbn = try {
                activeNotifications?.firstOrNull {
                    it.notification.category == Notification.CATEGORY_CALL && isPhoneCallPackage(it.packageName)
                }
            } catch (e: Exception) { null }
            sbn?.let { handleCallNotification(it) }
        } else if (ringingIsPhoneCall) {
            stopCallFlash(if (state == TelephonyManager.CALL_STATE_OFFHOOK) "phone call answered" else "phone call ended")
        }
    }

    /** The phone app or the hidden screen that announces its calls. */
    private fun isPhoneCallPackage(pkg: String) = pkg in IN_CALL_UI_PACKAGES || pkg == Permissions.phoneAppPackage(this)

    /**
     * With the permission: the phone's call state. Without it: the audio mode, which is RINGTONE
     * while a phone call rings, but not when the ringer is silenced (Do Not Disturb, silent).
     */
    private fun isPhoneRinging(): Boolean =
        if (callStateListener != null) phoneCallState == TelephonyManager.CALL_STATE_RINGING
        else (getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager).mode ==
            android.media.AudioManager.MODE_RINGTONE

    private fun handleCallNotification(sbn: StatusBarNotification) {
        val phoneCall = isPhoneCallPackage(sbn.packageName)
        val ringing = if (phoneCall) isPhoneRinging() else isRinging(sbn.notification)
        Log.d(TAG, "Call notification from ${sbn.packageName}: ringing=$ringing" +
            (if (phoneCall) " (phone, state=$phoneCallState, listening=${callStateListener != null})" else ""))
        if (!ringing) {
            // Answered (now an in-progress call) or otherwise changed.
            if (sbn.key == ringingCallKey) stopCallFlash("call answered")
            return
        }
        if (ringingCallKey == sbn.key) return
        val pkg = callAppFor(sbn.packageName)

        // Which alert lists this app under "Calls" and matches the caller? The caller's name is in
        // the title on most phones, in the text on some (Samsung), so look at both.
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val conversation = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString() ?: ""
        val prefs = getSharedPreferences("FlashPrefs", Context.MODE_PRIVATE)
        val candidates = (prefs.getStringSet("config_ids", emptySet()) ?: emptySet())
            .filter { prefs.getBoolean("${it}_enabled", true) && pkg in FlashConfig.callPackages(prefs, it) }
            .map { FlashConfigData.load(prefs, it) }
        // Calls have no message: only "Who" counts.
        val config = FilterMatcher.best(candidates, "", "$title | $text | $conversation", { "" }, { it.from }) ?: return
        if (!isCurrentTimeInRange(config.start, config.end)) return

        val caller = title.ifEmpty { appLabel(pkg) }
        AlertHistory.add(this, config.id, listOf(
            AlertHistory.Entry(System.currentTimeMillis(), caller, getString(R.string.history_call, appLabel(pkg)))))
        if (!config.useFlash && !config.useVibration && !config.useSound) return

        Log.d(TAG, "Incoming call from $pkg: alert ${config.id}")
        flashManager.stop() // a message alert may be playing
        ringingCallKey = sbn.key
        ringingConfig = config
        ringingName = caller
        ringingIsPhoneCall = phoneCall
        callFlashStartedAt = SystemClock.elapsedRealtime()
        // Face down is checked once, when the call starts.
        if (AlertState.isFaceDownOnly(this)) {
            faceDownDetector.check { faceDown, _ ->
                if (faceDown) callFlashLoop(sbn.key) else { Log.d(TAG, "Not face down: no call alert"); stopCallFlash("not face down") }
            }
        } else callFlashLoop(sbn.key)
    }

    /**
     * Phone calls are often announced by a hidden in-call screen rather than the phone app the
     * user picked (Samsung: com.samsung.android.incallui), so count those as the default dialer.
     */
    private fun callAppFor(pkg: String): String {
        if (pkg !in IN_CALL_UI_PACKAGES) return pkg
        return try {
            (getSystemService(Context.TELECOM_SERVICE) as android.telecom.TelecomManager).defaultDialerPackage ?: pkg
        } catch (e: Exception) { pkg }
    }

    /**
     * Plays the alert's "Alert with" round after round until the call is answered, declined or
     * missed (max [CALL_FLASH_MAX_MS]). Each round starts when the previous one has finished,
     * so a tone or the spoken name is never cut.
     */
    private fun callFlashLoop(key: String) {
        val c = ringingConfig
        if (ringingCallKey != key || c == null) return
        // A phone call that was answered may not update its notification: check the call state too.
        if (ringingIsPhoneCall && !isPhoneRinging()) {
            stopCallFlash("phone stopped ringing")
            return
        }
        if (AlertState.isPaused(this) ||
            SystemClock.elapsedRealtime() - callFlashStartedAt > CALL_FLASH_MAX_MS) {
            stopCallFlash("paused or time limit")
            return
        }
        flashManager.playPattern(c.pattern, c.useFlash, c.useVibration, c.useSound, c.toneHz, c.soundUri,
            if (c.speakName) ringingName else null) {
            // Played once: still "ringing", so answering or hanging up stops it cleanly.
            if (c.callRepeat) callHandler.postDelayed({ callFlashLoop(key) }, CALL_ROUND_GAP_MS)
        }
    }

    private fun stopCallFlash(reason: String) {
        if (ringingCallKey == null) return
        Log.d(TAG, "Call flash stopped: $reason")
        ringingCallKey = null
        ringingConfig = null
        callHandler.removeCallbacksAndMessages(null)
        flashManager.stop()
    }

    // ---- Repeat until seen ------------------------------------------------------------------

    /** Called by [RepeatAlarmReceiver]. */
    fun onRepeatAlarm(key: String) {
        val repeat = repeats[key] ?: return
        val c = repeat.config
        if (AlertState.isPaused(this)) { cancelRepeat(key); return }

        // Stop if the notification is gone (missed removal callback) or the user is using the phone.
        val stillActive = try { activeNotifications?.any { it.key == key } ?: false } catch (e: Exception) { true }
        val inUse = powerManager.isInteractive && !keyguardManager.isKeyguardLocked
        if (!stillActive || inUse || !isCurrentTimeInRange(c.start, c.end)) {
            Log.d(TAG, "Repeat stopped for $key (active=$stillActive, inUse=$inUse)")
            cancelRepeat(key)
            return
        }

        // Screen on but locked (e.g. lit by another notification): skip this round if required.
        if (!(AlertState.isScreenOffOnly(this) && isScreenInUse()) &&
            !(AlertState.isDndOnly(this) && !AlertState.isDndOn(this))) playIfPositionAllows(c, repeat.name)

        repeat.count++
        if (repeat.count < MAX_REPEATS) scheduleRepeat(key, c.repeatMinutes)
        else repeats.remove(key)
    }

    private fun repeatIntent(key: String): PendingIntent {
        val intent = Intent(this, RepeatAlarmReceiver::class.java)
            .setData(Uri.parse("flashrepeat://alert/" + Uri.encode(key))) // unique per key
            .putExtra(RepeatAlarmReceiver.EXTRA_KEY, key)
        return PendingIntent.getBroadcast(
            this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun scheduleRepeat(key: String, minutes: Int) {
        val at = SystemClock.elapsedRealtime() + minutes * 60_000L
        val pi = repeatIntent(key)
        // Exact alarms fire on time even in Doze; without permission fall back to inexact ones.
        if (canScheduleExactAlarms(this)) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi)
        }
    }

    private fun cancelRepeat(key: String) {
        if (repeats.remove(key) != null) alarmManager.cancel(repeatIntent(key))
    }

    private fun cancelAllRepeats() {
        repeats.keys.toList().forEach { cancelRepeat(it) }
    }

    // ---- Helpers ----------------------------------------------------------------------------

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
        val from: String,
        val pattern: String,
        val start: String,
        val end: String,
        val useFlash: Boolean,
        val useVibration: Boolean,
        val useSound: Boolean,
        val toneHz: Int,
        val soundUri: String,
        val speakName: Boolean,
        val repeatMinutes: Int,
        /** Calls: repeat "Alert with" while ringing (else play once). */
        val callRepeat: Boolean,
        /** Messages written in a group count (else only private chats). */
        val groupMessages: Boolean,
        /** Read the new message(s) aloud after the alert. */
        val readMessage: Boolean
    ) {
        companion object {
            fun load(prefs: android.content.SharedPreferences, id: String) = FlashConfigData(
                id = id,
                filter = prefs.getString("${id}_filter", "") ?: "",
                from = prefs.getString("${id}_from", "") ?: "",
                pattern = prefs.getString("${id}_pattern", "200,200") ?: "200,200",
                start = prefs.getString("${id}_start_time", "00:00") ?: "00:00",
                end = prefs.getString("${id}_end_time", "23:59") ?: "23:59",
                useFlash = prefs.getBoolean("${id}_use_flash", true),
                useVibration = prefs.getBoolean("${id}_use_vibration", false),
                useSound = prefs.getBoolean("${id}_use_sound", false),
                toneHz = prefs.getInt("${id}_tone_hz", FlashManager.DEFAULT_TONE_HZ),
                soundUri = prefs.getString("${id}_sound_uri", "") ?: "",
                speakName = prefs.getBoolean("${id}_speak_name", false),
                repeatMinutes = prefs.getInt("${id}_repeat_min", 0),
                callRepeat = prefs.getBoolean("${id}_call_repeat", true),
                groupMessages = prefs.getBoolean("${id}_group_msgs", true),
                readMessage = prefs.getBoolean("${id}_read_message", false)
            )
        }
    }

    companion object {
        private const val TAG = "FlashNotification"
        private const val DEBOUNCE_MS = 1000L
        private const val SCREEN_WAKE_GRACE_MS = 3000L
        const val MAX_REPEATS = 10
        private const val CALL_FLASH_MAX_MS = 60_000L
        // Notification.EXTRA_CALL_TYPE / CallStyle.CALL_TYPE_INCOMING (API 31), as literals for older SDKs.
        private const val EXTRA_CALL_TYPE = "android.callType"
        private const val CALL_TYPE_INCOMING = 1
        // Notification.EXTRA_IS_GROUP_CONVERSATION (API 28), as a literal for older SDKs.
        private const val EXTRA_IS_GROUP_CONVERSATION = "android.isGroupConversation"
        private const val CALL_ROUND_GAP_MS = 300L
        /** Longest text read aloud (a long message is cut). */
        private const val MAX_READ_CHARS = 400
        private val BIDI_MARKS = Regex("[\u200E\u200F\u202A-\u202E\u2066-\u2069]")
        private val MESSAGE_COUNT = Regex("\\s*\\(\\d+\\s+\\p{L}+\\)\\s*$")
        /** Packages that post the ringing notification for ordinary phone calls on behalf of the dialer. */
        private val IN_CALL_UI_PACKAGES = setOf(
            "com.samsung.android.incallui", "com.android.incallui", "com.android.server.telecom", "com.android.phone"
        )
        /** Pattern of the alert created from the old "flash on incoming calls" setting. */
        val CALL_PATTERN = PatternPreset(R.string.pattern_alarm, listOf(300, 150, 300, 150, 300, 600))

        /** Repeat interval choices in minutes (0 = off). */
        val REPEAT_OPTIONS = listOf(0, 1, 2, 5, 10, 15)

        @Volatile var instance: FlashNotificationService? = null
            private set

        fun canScheduleExactAlarms(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
    }
}

/** Fires a pending "repeat until seen" alert. */
class RepeatAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra(EXTRA_KEY) ?: return
        FlashNotificationService.instance?.onRepeatAlarm(key)
    }

    companion object {
        const val EXTRA_KEY = "key"
    }
}
