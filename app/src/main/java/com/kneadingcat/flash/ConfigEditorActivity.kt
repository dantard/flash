package com.kneadingcat.flash

import android.app.Activity
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.animation.ValueAnimator
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.media.RingtoneManager
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.textfield.TextInputLayout
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.ViewGroup
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.view.View
import android.widget.ArrayAdapter
import androidx.appcompat.widget.ListPopupWindow
import android.widget.Toast
import android.view.animation.LinearInterpolator
import com.google.android.material.color.MaterialColors
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.snackbar.Snackbar
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import java.util.UUID

class ConfigEditorActivity : AppCompatActivity() {

    private var configId: String? = null
    /** Packages whose messages trigger this alert; empty = no messages. */
    private val apps = mutableListOf<String>()
    /** Packages whose incoming calls trigger this alert; empty = no calls. */
    private val callApps = mutableListOf<String>()
    private lateinit var appChips: ChipGroup
    private lateinit var tvAppsHelper: TextView
    private lateinit var callAppChips: ChipGroup
    private lateinit var tvCallAppsHelper: TextView
    private lateinit var btnPhonePermission: Button
    private lateinit var cbCallRepeat: CompoundButton
    private lateinit var cbGroupMessages: CompoundButton
    private lateinit var cbReadMessage: CompoundButton
    private lateinit var cbLightScreen: CompoundButton
    /** Asked once per editor session, when the phone app is added to Calls. */
    private var phonePermissionAsked = false

    private val requestPhoneState = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) FlashNotificationService.instance?.startCallStateListener()
        else Snackbar.make(callAppChips, getString(R.string.phone_permission_denied), Snackbar.LENGTH_LONG).show()
        updatePhonePermission()
    }
    private var startTime = "00:00"
    private var endTime = "23:59"

    private lateinit var etNickname: EditText
    private lateinit var etFilter: EditText
    private lateinit var etFrom: EditText

    /**
     * System contact picker: the user picks one contact and we get read access to just that row,
     * so no READ_CONTACTS permission is needed. Groups and other names are typed by hand.
     */
    private val pickContact = registerForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        if (uri != null) addFromName(contactName(uri))
    }
    private lateinit var patternSelector: View
    private lateinit var selectedPatternRow: View
    private var accentColor = 0
    private lateinit var btnPreview: View
    private var selectedPattern: PatternPreset = PatternPresets.all[0]
    /** Choices in the pattern popup: the presets, plus this config's own pattern if it isn't one. */
    private var patternChoices: List<PatternPreset> = PatternPresets.all
    private lateinit var previewManager: FlashManager
    private var previewAnimator: ValueAnimator? = null
    private lateinit var cbFlash: CompoundButton
    private lateinit var cbVibration: CompoundButton
    private lateinit var cbSound: CompoundButton
    private lateinit var sliderTone: Slider
    private lateinit var tvToneHz: TextView
    private lateinit var toneContainer: View
    private lateinit var acRepeat: MaterialAutoCompleteTextView
    private lateinit var btnExactAlarm: View
    private var repeatMinutes = 0
    /** Notification tone to play instead of the beep; empty = beep. */
    private var soundUri = ""
    private var lastPickedUri = ""
    /** Sound = say the sender's name instead of the beep or tone. */
    private var speakName = false
    private lateinit var soundTypeGroup: MaterialButtonToggleGroup
    private lateinit var beepRow: View
    private lateinit var btnChooseSound: Button
    private lateinit var tvToneNote: View
    private lateinit var patternLabel: View
    private lateinit var patternSection: View

    private val pickSound = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) {
            if (soundUri.isEmpty()) soundTypeGroup.check(R.id.btnSoundBeep) // cancelled with nothing chosen
            return@registerForActivityResult
        }
        @Suppress("DEPRECATION")
        val uri = result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        if (uri == null) { soundTypeGroup.check(R.id.btnSoundBeep); return@registerForActivityResult }
        soundUri = uri.toString()
        lastPickedUri = soundUri
        updateSoundUi()
        previewManager.playPattern(selectedPattern.pattern, false, false, true, sliderTone.value.toInt(), soundUri)
    }
    private var initialState = ""

    private val pickApps = appPicker { apps }
    private val pickCallApps = appPicker { callApps }

    /** Picker whose result replaces the list [target] returns. */
    private fun appPicker(target: () -> MutableList<String>) =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
            val chosen = result.data?.getStringArrayExtra(AppPickerActivity.EXTRA_PACKAGES) ?: return@registerForActivityResult
            target().apply { clear(); addAll(chosen) }
            renderAppChips()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_config_editor)

        val root = findViewById<ViewGroup>(R.id.editor_root)
        val appBar = findViewById<View>(R.id.appBarLayout)
        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }
        // Don't silently drop edits on back: ask to save or discard.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (hasUnsavedChanges()) confirmDiscard() else finish()
            }
        })

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(
                bottom = systemBars.bottom
            )
            appBar.updatePadding(top = systemBars.top)
            insets
        }

        configId = intent.getStringExtra("CONFIG_ID")
        appChips = findViewById(R.id.appChips)
        tvAppsHelper = findViewById(R.id.tvAppsHelper)
        callAppChips = findViewById(R.id.callAppChips)
        tvCallAppsHelper = findViewById(R.id.tvCallAppsHelper)
        btnPhonePermission = findViewById(R.id.btnPhonePermission)
        cbCallRepeat = findViewById(R.id.cbCallRepeat)
        cbGroupMessages = findViewById(R.id.cbGroupMessages)
        cbReadMessage = findViewById(R.id.cbReadMessage)
        cbLightScreen = findViewById(R.id.cbLightScreen)
        btnPhonePermission.setOnClickListener { askPhonePermission(fromButton = true) }
        etNickname = findViewById(R.id.etNickname)
        etFilter = findViewById(R.id.etFilter)
        etFrom = findViewById(R.id.etFrom)
        findViewById<TextInputLayout>(R.id.tilFrom).setEndIconOnClickListener {
            try { pickContact.launch(null) } catch (e: Exception) {
                Snackbar.make(etFrom, getString(R.string.no_contacts_app), Snackbar.LENGTH_SHORT).show()
            }
        }
        patternSelector = findViewById(R.id.patternSelector)
        selectedPatternRow = findViewById(R.id.selectedPatternRow)
        btnPreview = findViewById(R.id.btnPreview)
        previewManager = FlashManager(this)
        cbFlash = findViewById(R.id.cbFlash)
        cbVibration = findViewById(R.id.cbVibration)
        cbSound = findViewById(R.id.cbSound)
        sliderTone = findViewById(R.id.sliderTone)
        tvToneHz = findViewById(R.id.tvToneHz)
        toneContainer = findViewById(R.id.toneContainer)
        soundTypeGroup = findViewById(R.id.soundTypeGroup)
        beepRow = findViewById(R.id.beepRow)
        btnChooseSound = findViewById(R.id.btnChooseSound)
        tvToneNote = findViewById(R.id.tvToneNote)
        patternLabel = findViewById(R.id.patternLabel)
        patternSection = findViewById(R.id.patternSection)
        acRepeat = findViewById(R.id.acRepeat)
        btnExactAlarm = findViewById(R.id.btnExactAlarm)
        
        val btnStart = findViewById<Button>(R.id.btnStartTime)
        val btnEnd = findViewById<Button>(R.id.btnEndTime)

        val prefs = getSharedPreferences("FlashPrefs", Context.MODE_PRIVATE)
        if (configId != null) {
            // Uninstalled apps are dropped from the list.
            apps.addAll(FlashConfig.packages(prefs, configId!!).filter { appLabel(it) != null })
            callApps.addAll(FlashConfig.callPackages(prefs, configId!!).filter { appLabel(it) != null })
            cbCallRepeat.isChecked = prefs.getBoolean("${configId}_call_repeat", true)
            cbGroupMessages.isChecked = prefs.getBoolean("${configId}_group_msgs", true)
            cbReadMessage.isChecked = prefs.getBoolean("${configId}_read_message", false)
            cbLightScreen.isChecked = prefs.getBoolean("${configId}_light_screen", false)
            etNickname.setText(prefs.getString("${configId}_nickname", ""))
            etFilter.setText(prefs.getString("${configId}_filter", ""))
            etFrom.setText(prefs.getString("${configId}_from", ""))
            val stored = prefs.getString("${configId}_pattern", null)
            val preset = PatternPresets.findByPattern(stored)
            val timings = PatternPresets.parse(stored)
            selectedPattern = when {
                preset != null -> preset
                timings.isNotEmpty() -> PatternPreset(R.string.pattern_custom, timings).also {
                    // Keep an older hand-typed pattern selectable instead of overwriting it.
                    patternChoices = listOf(it) + PatternPresets.all
                }
                else -> PatternPresets.all[0]
            }
            startTime = prefs.getString("${configId}_start_time", "00:00") ?: "00:00"
            endTime = prefs.getString("${configId}_end_time", "23:59") ?: "23:59"
            cbFlash.isChecked = prefs.getBoolean("${configId}_use_flash", true)
            cbVibration.isChecked = prefs.getBoolean("${configId}_use_vibration", false)
            cbSound.isChecked = prefs.getBoolean("${configId}_use_sound", false)
            setToneHz(prefs.getInt("${configId}_tone_hz", FlashManager.DEFAULT_TONE_HZ))
            repeatMinutes = prefs.getInt("${configId}_repeat_min", 0)
            soundUri = prefs.getString("${configId}_sound_uri", "") ?: ""
            lastPickedUri = soundUri
            speakName = prefs.getBoolean("${configId}_speak_name", false)
        } else {
            // Opened from the notifications: the app and the senders are already there.
            intent.getStringArrayExtra(NotificationsToAlertsActivity.EXTRA_PACKAGES)
                ?.let { apps.addAll(it.filter { p -> appLabel(p) != null }) }
            etFrom.setText(intent.getStringExtra(NotificationsToAlertsActivity.EXTRA_FROM).orEmpty())
            cbFlash.isChecked = true
            cbVibration.isChecked = false
            cbSound.isChecked = false
        }

        renderAppChips()
        buildPatternSelector()
        setupToneSlider()
        setupSoundType()
        setupRepeat()
        setupLightScreen()

        if (configId == null) supportActionBar?.title = getString(R.string.editor_title_new)
        btnStart.text = getString(R.string.time_from, startTime)
        btnEnd.text = getString(R.string.time_to, endTime)
        initialState = currentState()

        btnStart.setOnClickListener {
            showTimePicker(startTime) { time ->
                startTime = time
                btnStart.text = getString(R.string.time_from, startTime)
            }
        }

        btnEnd.setOnClickListener {
            showTimePicker(endTime) { time ->
                endTime = time
                btnEnd.text = getString(R.string.time_to, endTime)
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_config_editor, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_save -> {
                saveConfig()
                true
            }

            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun appLabel(pkg: String): String? = try {
        packageManager.getApplicationInfo(pkg, 0).loadLabel(packageManager).toString()
    } catch (e: PackageManager.NameNotFoundException) { null }

    private fun renderAppChips() {
        renderAppChips(appChips, apps, pickApps, R.string.picker_title)
        tvAppsHelper.setText(if (apps.isEmpty()) R.string.apps_helper_none else R.string.apps_helper)
        cbReadMessage.visibility = if (apps.isEmpty()) View.GONE else View.VISIBLE
        renderAppChips(callAppChips, callApps, pickCallApps, R.string.picker_title_calls)
        tvCallAppsHelper.setText(if (callApps.isEmpty()) R.string.call_apps_helper_none else R.string.call_apps_helper)
        cbCallRepeat.visibility = if (callApps.isEmpty()) View.GONE else View.VISIBLE
        updatePhonePermission()
        // Ask as soon as the phone app is added (once), rather than leaving a silent gap.
        if (needsPhonePermission() && !phonePermissionAsked) askPhonePermission(fromButton = false)
    }

    private fun needsPhonePermission(): Boolean =
        !Permissions.hasPhoneState(this) && Permissions.phoneAppPackage(this)?.let { it in callApps } == true

    private fun updatePhonePermission() {
        if (::btnPhonePermission.isInitialized)
            btnPhonePermission.visibility = if (needsPhonePermission()) View.VISIBLE else View.GONE
    }

    /** Asks for the phone-state permission; once Android stops showing the prompt, the button opens app settings. */
    private fun askPhonePermission(fromButton: Boolean) {
        val canPrompt = !phonePermissionAsked ||
            shouldShowRequestPermissionRationale(android.Manifest.permission.READ_PHONE_STATE)
        phonePermissionAsked = true
        if (canPrompt) requestPhoneState.launch(android.Manifest.permission.READ_PHONE_STATE)
        else if (fromButton) startActivity(Permissions.appSettingsIntent(this))
    }

    /** One chip per chosen app (tap the x to remove it), then "Add apps". */
    private fun renderAppChips(
        group: ChipGroup, list: MutableList<String>,
        picker: androidx.activity.result.ActivityResultLauncher<Intent>, pickerTitle: Int
    ) {
        group.removeAllViews()
        val pm = packageManager
        list.sortBy { (appLabel(it) ?: it).lowercase() }
        for (pkg in list.toList()) {
            val info = try { pm.getApplicationInfo(pkg, 0) } catch (e: PackageManager.NameNotFoundException) { continue }
            group.addView(Chip(this).apply {
                setEnsureMinTouchTargetSize(false)
                text = info.loadLabel(pm)
                chipIcon = info.loadIcon(pm)
                isChipIconVisible = true
                isCloseIconVisible = true
                closeIconContentDescription = getString(R.string.remove_app, text)
                setOnCloseIconClickListener {
                    list.remove(pkg)
                    renderAppChips()
                }
            })
        }
        group.addView(Chip(this).apply {
            setEnsureMinTouchTargetSize(false)
            text = getString(if (list.isEmpty()) R.string.choose_apps else R.string.add_apps)
            setChipIconResource(R.drawable.ic_add)
            isChipIconVisible = true
            setOnClickListener {
                picker.launch(Intent(this@ConfigEditorActivity, AppPickerActivity::class.java)
                    .putExtra(AppPickerActivity.EXTRA_PACKAGES, list.toTypedArray())
                    .putExtra(AppPickerActivity.EXTRA_TITLE, getString(pickerTitle)))
            }
        })
    }

    private fun contactName(uri: Uri): String? = try {
        contentResolver.query(uri, arrayOf(ContactsContract.Contacts.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (e: Exception) { null }

    /** Appends a picked name to the comma-separated list, skipping duplicates. */
    private fun addFromName(name: String?) {
        if (name.isNullOrBlank()) return
        val names = etFrom.text.toString().split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (names.any { FilterMatcher.normalize(it) == FilterMatcher.normalize(name) }) return
        etFrom.setText((names + name).joinToString(", "))
        etFrom.setSelection(etFrom.text.length)
    }

    /** Everything the user can edit, to detect unsaved changes. */
    private fun currentState(): String = listOf(
        etNickname.text.toString(), apps.joinToString(","), callApps.joinToString(","), cbCallRepeat.isChecked, cbGroupMessages.isChecked, cbReadMessage.isChecked, cbLightScreen.isChecked, etFilter.text.toString(), etFrom.text.toString(), selectedPattern.pattern, startTime, endTime,
        cbFlash.isChecked, cbVibration.isChecked, cbSound.isChecked, sliderTone.value.toInt(), soundUri,
        speakName, repeatMinutes
    ).joinToString("|")

    // A new alert is not stored until saved, so always ask.
    private fun hasUnsavedChanges() = configId == null || currentState() != initialState

    private fun setupLightScreen() {
        cbLightScreen.setOnCheckedChangeListener { _, checked ->
            val allowed = ScreenBlink.canLight(this) &&
                androidx.core.app.NotificationManagerCompat.from(this).areNotificationsEnabled()
            if (checked && !allowed) {
                Snackbar.make(cbLightScreen, R.string.light_screen_not_allowed, Snackbar.LENGTH_LONG)
                    .setAction(R.string.label_settings) { startActivity(Intent(this, SettingsActivity::class.java)) }
                    .show()
            }
        }
    }

    private fun confirmDiscard() {
        MaterialAlertDialogBuilder(this)
            .setTitle(if (configId == null) R.string.save_new_title else R.string.save_changes_title)
            .setMessage(if (configId == null) R.string.save_new_msg else R.string.save_changes_msg)
            .setPositiveButton(R.string.action_save) { _, _ -> saveConfig() }
            .setNegativeButton(R.string.discard) { _, _ -> finish() }
            .setNeutralButton(R.string.keep_editing, null)
            .show()
    }

    private fun saveConfig() {
        // Without apps nothing can trigger the alert.
        if (apps.isEmpty() && callApps.isEmpty()) {
            Snackbar.make(appChips, getString(R.string.need_an_app), Snackbar.LENGTH_LONG).show()
            return
        }
        val prefs = getSharedPreferences("FlashPrefs", Context.MODE_PRIVATE)
        val filter = etFilter.text.toString()
        val pattern = selectedPattern.pattern
        
        val id = configId ?: UUID.randomUUID().toString()
        
        val configIds = prefs.getStringSet("config_ids", mutableSetOf())?.toMutableSet() ?: mutableSetOf()
        configIds.add(id)

        prefs.edit().apply {
            putStringSet("config_ids", configIds)
            putString("${id}_packages", apps.joinToString(","))
            remove("${id}_package") // single-app key from older versions
            putString("${id}_call_packages", callApps.joinToString(","))
            putBoolean("${id}_call_repeat", cbCallRepeat.isChecked)
            putBoolean("${id}_group_msgs", cbGroupMessages.isChecked)
            putBoolean("${id}_read_message", cbReadMessage.isChecked)
            putBoolean("${id}_light_screen", cbLightScreen.isChecked)
            putString("${id}_nickname", etNickname.text.toString().trim())
            putString("${id}_filter", filter)
            putString("${id}_from", etFrom.text.toString().trim())
            putString("${id}_pattern", pattern)
            putString("${id}_start_time", startTime)
            putString("${id}_end_time", endTime)
            putBoolean("${id}_use_flash", cbFlash.isChecked)
            putBoolean("${id}_use_vibration", cbVibration.isChecked)
            putBoolean("${id}_use_sound", cbSound.isChecked)
            putInt("${id}_tone_hz", sliderTone.value.toInt())
            putString("${id}_sound_uri", soundUri)
            putBoolean("${id}_speak_name", speakName)
            remove("${id}_screen_off_only") // now a global setting
            putInt("${id}_repeat_min", repeatMinutes)
            if (configId == null) {
                putBoolean("${id}_enabled", true)
            }
            apply()
        }
        setResult(Activity.RESULT_OK)
        finish()
    }

    private fun repeatLabel(minutes: Int) = when (minutes) {
        0 -> getString(R.string.repeat_off)
        1 -> getString(R.string.repeat_every_minute)
        else -> getString(R.string.repeat_every_minutes, minutes)
    }

    private fun setupRepeat() {
        val options = FlashNotificationService.REPEAT_OPTIONS
        if (repeatMinutes !in options) repeatMinutes = 0
        acRepeat.setSimpleItems(options.map { repeatLabel(it) }.toTypedArray())
        acRepeat.setText(repeatLabel(repeatMinutes), false)
        acRepeat.setOnItemClickListener { _, _, position, _ ->
            repeatMinutes = options[position]
            updateExactAlarmHint()
        }
        btnExactAlarm.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
            }
        }
        updateExactAlarmHint()
    }

    /** Without exact-alarm access repeats still happen, but Android may delay them by minutes. */
    private fun updateExactAlarmHint() {
        btnExactAlarm.visibility =
            if (repeatMinutes > 0 && !FlashNotificationService.canScheduleExactAlarms(this)) View.VISIBLE else View.GONE
    }

    override fun onResume() {
        super.onResume()
        if (::btnExactAlarm.isInitialized) updateExactAlarmHint()
        updatePhonePermission() // may have been granted in app settings
        if (Permissions.hasPhoneState(this)) FlashNotificationService.instance?.startCallStateListener()
    }

    private fun setToneHz(hz: Int) {
        val v = hz.coerceIn(FlashManager.MIN_TONE_HZ, FlashManager.MAX_TONE_HZ)
        // Snap to the slider's 50 Hz steps, otherwise Slider throws.
        sliderTone.value = (Math.round(v / 50f) * 50).toFloat()
        tvToneHz.text = "${sliderTone.value.toInt()} Hz"
    }

    private fun setupSoundType() {
        soundTypeGroup.check(when {
            speakName -> R.id.btnSoundName
            soundUri.isEmpty() -> R.id.btnSoundBeep
            else -> R.id.btnSoundTone
        })
        soundTypeGroup.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            when (id) {
                R.id.btnSoundBeep -> {
                    speakName = false
                    soundUri = ""
                    updateSoundUi()
                }
                R.id.btnSoundName -> {
                    speakName = true
                    soundUri = ""
                    updateSoundUi()
                    // Let the user hear it straight away.
                    previewManager.playPattern(selectedPattern.pattern, false, false, true, speakText = sampleName())
                }
                else -> {
                    speakName = false
                    // Reuse the last tone picked in this session, otherwise ask for one.
                    if (soundUri.isEmpty() && lastPickedUri.isNotEmpty()) soundUri = lastPickedUri
                    if (soundUri.isEmpty()) launchSoundPicker() else updateSoundUi()
                }
            }
        }
        btnChooseSound.setOnClickListener { launchSoundPicker() }
        updateSoundUi()
    }

    /** Name said in previews: the first sender in "From", else the first app's name. */
    private fun sampleName(): String =
        FlashConfig.splitNames(etFrom.text.toString()).firstOrNull()
            ?: (apps + callApps).firstNotNullOfOrNull { appLabel(it) } ?: getString(R.string.app_name)

    private fun launchSoundPicker() {
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, getString(R.string.alert_sound_title))
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                (soundUri.ifEmpty { lastPickedUri }).takeIf { it.isNotEmpty() }?.let { Uri.parse(it) })
        try { pickSound.launch(intent) } catch (e: Exception) {
            Snackbar.make(btnChooseSound, getString(R.string.no_sound_picker), Snackbar.LENGTH_SHORT).show()
            soundTypeGroup.check(R.id.btnSoundBeep)
        }
    }

    /** Hide the pattern when nothing uses it (only a tone selected). */
    private fun updatePatternVisibility() {
        val used = cbFlash.isChecked || cbVibration.isChecked || (cbSound.isChecked && soundUri.isEmpty() && !speakName)
        val v = if (used) View.VISIBLE else View.GONE
        patternLabel.visibility = v
        patternSection.visibility = v
    }

    private fun updateSoundUi() {
        updatePatternVisibility()
        val tone = !speakName && soundUri.isNotEmpty()
        beepRow.visibility = if (!tone && !speakName) View.VISIBLE else View.GONE
        btnChooseSound.visibility = if (tone) View.VISIBLE else View.GONE
        tvToneNote.visibility = if (tone || speakName) View.VISIBLE else View.GONE
        (tvToneNote as TextView).setText(if (speakName) R.string.speak_name_note else R.string.tone_note)
        if (tone) {
            val title = try {
                RingtoneManager.getRingtone(this, Uri.parse(soundUri))?.getTitle(this)
            } catch (e: Exception) { null } ?: getString(R.string.sound_generic)
            btnChooseSound.text = title
        }
    }

    private fun setupToneSlider() {
        toneContainer.visibility = if (cbSound.isChecked) View.VISIBLE else View.GONE
        cbSound.setOnCheckedChangeListener { _, checked ->
            toneContainer.visibility = if (checked) View.VISIBLE else View.GONE
            updatePatternVisibility()
        }
        cbFlash.setOnCheckedChangeListener { _, _ -> updatePatternVisibility() }
        cbVibration.setOnCheckedChangeListener { _, _ -> updatePatternVisibility() }
        tvToneHz.text = "${sliderTone.value.toInt()} Hz"
        sliderTone.addOnChangeListener { _, value, _ -> tvToneHz.text = "${value.toInt()} Hz" }
        // On release, beep the selected pattern (sound only) at the new frequency.
        sliderTone.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) {
                previewManager.playPattern(selectedPattern.pattern, false, false, true, slider.value.toInt())
            }
        })
    }

    private fun bindPatternRow(row: View, preset: PatternPreset) {
        row.findViewById<TextView>(R.id.tvPatternName).text = preset.name(this)
        row.findViewById<PatternView>(R.id.patternView).apply {
            timings = preset.timings
            scaleMs = PatternPresets.maxTotalMs
            color = accentColor
            progress = -1f
        }
    }

    private fun buildPatternSelector() {
        accentColor = MaterialColors.getColor(patternSelector, androidx.appcompat.R.attr.colorPrimary)
        bindPatternRow(selectedPatternRow, selectedPattern)
        patternSelector.setOnClickListener { showPatternPopup() }
        btnPreview.setOnClickListener { previewPattern() }
    }

    private fun showPatternPopup() {
        val presets = patternChoices
        val density = resources.displayMetrics.density
        val popup = ListPopupWindow(this)
        popup.anchorView = patternSelector
        popup.width = patternSelector.width
        popup.height = (260 * density).toInt()
        popup.isModal = true
        popup.setAdapter(object : ArrayAdapter<PatternPreset>(this, R.layout.item_pattern_row, presets) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = convertView ?: LayoutInflater.from(context).inflate(R.layout.item_pattern_row, parent, false)
                bindPatternRow(row, presets[position])
                row.setBackgroundColor(
                    if (presets[position] == selectedPattern) (accentColor and 0x00FFFFFF) or 0x22000000
                    else android.graphics.Color.TRANSPARENT
                )
                return row
            }
        })
        popup.setOnItemClickListener { _, _, position, _ ->
            selectedPattern = presets[position]
            bindPatternRow(selectedPatternRow, selectedPattern)
            popup.dismiss()
            previewPattern()
        }
        popup.show()
        popup.listView?.setSelection((presets.indexOf(selectedPattern) - 2).coerceAtLeast(0))
    }

    /** Plays the selected pattern with the checked outputs and animates a playhead over it. */
    private fun previewPattern() {
        previewAnimator?.cancel()
        val preset = selectedPattern
        previewManager.playPattern(preset.pattern, cbFlash.isChecked, cbVibration.isChecked, cbSound.isChecked, sliderTone.value.toInt(), soundUri,
            if (speakName) sampleName() else null)

        val view = selectedPatternRow.findViewById<PatternView>(R.id.patternView)
        previewAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = preset.totalMs
            interpolator = LinearInterpolator()
            addUpdateListener { view.progress = it.animatedValue as Float }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) { view.progress = -1f }
            })
            start()
        }
    }

    override fun onStop() {
        super.onStop()
        previewAnimator?.cancel()
        previewManager.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        previewManager.release()
    }

    private fun showTimePicker(currentTime: String, onTimeSelected: (String) -> Unit) {
        val parts = currentTime.split(":")
        // System picker: set the time by tapping, no typing.
        TimePickerDialog(this, { _, h, m ->
            onTimeSelected(String.format("%02d:%02d", h, m))
        }, parts[0].toInt(), parts[1].toInt(), true).show()
    }
}
