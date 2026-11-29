package ws.pomelo.flash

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
    private lateinit var packageName: String
    private var startTime = "00:00"
    private var endTime = "23:59"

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
        packageName = intent.getStringExtra("PACKAGE_NAME") ?: return finish()
        
        val ivIcon = findViewById<ImageView>(R.id.ivAppIcon)
        val tvName = findViewById<TextView>(R.id.tvAppName)
        val tvPackage = findViewById<TextView>(R.id.tvPackageName)
        etFilter = findViewById(R.id.etFilter)
        etFrom = findViewById(R.id.etFrom)
        findViewById<TextInputLayout>(R.id.tilFrom).setEndIconOnClickListener {
            try { pickContact.launch(null) } catch (e: Exception) {
                Snackbar.make(etFrom, "No contacts app available: type the name instead", Snackbar.LENGTH_SHORT).show()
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

        val pm = packageManager
        try {
            val appInfo = pm.getApplicationInfo(packageName, 0)
            ivIcon.setImageDrawable(appInfo.loadIcon(pm))
            tvName.text = appInfo.loadLabel(pm).toString()
            tvPackage.text = packageName
        } catch (e: PackageManager.NameNotFoundException) {
            finish()
        }

        val prefs = getSharedPreferences("FlashPrefs", Context.MODE_PRIVATE)
        if (configId != null) {
            etFilter.setText(prefs.getString("${configId}_filter", ""))
            etFrom.setText(prefs.getString("${configId}_from", ""))
            val stored = prefs.getString("${configId}_pattern", null)
            val preset = PatternPresets.findByPattern(stored)
            val timings = PatternPresets.parse(stored)
            selectedPattern = when {
                preset != null -> preset
                timings.isNotEmpty() -> PatternPreset("Custom", timings).also {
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
        } else {
            cbFlash.isChecked = true
            cbVibration.isChecked = false
            cbSound.isChecked = false
        }

        buildPatternSelector()
        setupToneSlider()
        setupSoundType()
        setupRepeat()

        if (configId == null) supportActionBar?.title = "New alert"
        btnStart.text = "From $startTime"
        btnEnd.text = "To $endTime"
        initialState = currentState()

        btnStart.setOnClickListener {
            showTimePicker(startTime) { time ->
                startTime = time
                btnStart.text = "From $startTime"
            }
        }

        btnEnd.setOnClickListener {
            showTimePicker(endTime) { time ->
                endTime = time
                btnEnd.text = "To $endTime"
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_config_editor, menu)
        menu.findItem(R.id.action_delete)?.isVisible = configId != null
        menu.findItem(R.id.action_duplicate)?.isVisible = configId != null
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_save -> {
                saveConfig()
                true
            }
            R.id.action_delete -> {
                deleteConfig()
                true
            }
            R.id.action_duplicate -> {
                duplicateConfig()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    /**
     * Turns this screen into a new, unsaved alert pre-filled with the current values.
     * The original stays as it was last saved; saving creates the copy.
     */
    private fun duplicateConfig() {
        configId = null
        supportActionBar?.title = "Copy of alert"
        invalidateOptionsMenu()
        Snackbar.make(findViewById(R.id.editor_root), "Editing a copy: change what you need and save", Snackbar.LENGTH_LONG).show()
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
        etFilter.text.toString(), etFrom.text.toString(), selectedPattern.pattern, startTime, endTime,
        cbFlash.isChecked, cbVibration.isChecked, cbSound.isChecked, sliderTone.value.toInt(), soundUri,
        repeatMinutes
    ).joinToString("|")

    // A new alert is not stored until saved, so always ask.
    private fun hasUnsavedChanges() = configId == null || currentState() != initialState

    private fun confirmDiscard() {
        MaterialAlertDialogBuilder(this)
            .setTitle(if (configId == null) "Save this alert?" else "Save changes?")
            .setMessage(if (configId == null) "The new alert hasn't been saved yet." else "You have changes that haven't been saved.")
            .setPositiveButton("Save") { _, _ -> saveConfig() }
            .setNegativeButton("Discard") { _, _ -> finish() }
            .setNeutralButton("Keep editing", null)
            .show()
    }

    private fun saveConfig() {
        if (!cbFlash.isChecked && !cbVibration.isChecked && !cbSound.isChecked) {
            Snackbar.make(findViewById(R.id.editor_root), "Turn on at least one of flash, vibration or beep", Snackbar.LENGTH_SHORT).show()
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
            putString("${id}_package", packageName)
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

    private fun deleteConfig() {
        if (configId == null) return finish()
        
        val prefs = getSharedPreferences("FlashPrefs", Context.MODE_PRIVATE)
        val configIds = prefs.getStringSet("config_ids", mutableSetOf())?.toMutableSet() ?: mutableSetOf()
        configIds.remove(configId)
        
        prefs.edit().apply {
            putStringSet("config_ids", configIds)
            remove("${configId}_package")
            remove("${configId}_filter")
            remove("${configId}_from")
            remove("${configId}_pattern")
            remove("${configId}_start_time")
            remove("${configId}_end_time")
            remove("${configId}_enabled")
            remove("${configId}_use_flash")
            remove("${configId}_use_vibration")
            remove("${configId}_use_sound")
            remove("${configId}_tone_hz")
            remove("${configId}_sound_uri")
            remove("${configId}_screen_off_only")
            remove("${configId}_repeat_min")
            apply()
        }
        setResult(Activity.RESULT_OK)
        finish()
    }

    private fun repeatLabel(minutes: Int) = when (minutes) {
        0 -> "Off"
        1 -> "Every minute"
        else -> "Every $minutes minutes"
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
    }

    private fun setToneHz(hz: Int) {
        val v = hz.coerceIn(FlashManager.MIN_TONE_HZ, FlashManager.MAX_TONE_HZ)
        // Snap to the slider's 50 Hz steps, otherwise Slider throws.
        sliderTone.value = (Math.round(v / 50f) * 50).toFloat()
        tvToneHz.text = "${sliderTone.value.toInt()} Hz"
    }

    private fun setupSoundType() {
        soundTypeGroup.check(if (soundUri.isEmpty()) R.id.btnSoundBeep else R.id.btnSoundTone)
        soundTypeGroup.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            if (id == R.id.btnSoundBeep) {
                soundUri = ""
                updateSoundUi()
            } else if (soundUri.isEmpty()) {
                // Reuse the last tone picked in this session, otherwise ask for one.
                if (lastPickedUri.isNotEmpty()) { soundUri = lastPickedUri; updateSoundUi() } else launchSoundPicker()
            }
        }
        btnChooseSound.setOnClickListener { launchSoundPicker() }
        updateSoundUi()
    }

    private fun launchSoundPicker() {
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Alert sound")
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                (soundUri.ifEmpty { lastPickedUri }).takeIf { it.isNotEmpty() }?.let { Uri.parse(it) })
        try { pickSound.launch(intent) } catch (e: Exception) {
            Snackbar.make(btnChooseSound, "No sound picker available on this phone", Snackbar.LENGTH_SHORT).show()
            soundTypeGroup.check(R.id.btnSoundBeep)
        }
    }

    /** Hide the pattern when nothing uses it (only a tone selected). */
    private fun updatePatternVisibility() {
        val used = cbFlash.isChecked || cbVibration.isChecked || (cbSound.isChecked && soundUri.isEmpty())
        val v = if (used) View.VISIBLE else View.GONE
        patternLabel.visibility = v
        patternSection.visibility = v
    }

    private fun updateSoundUi() {
        updatePatternVisibility()
        val tone = soundUri.isNotEmpty()
        beepRow.visibility = if (tone) View.GONE else View.VISIBLE
        btnChooseSound.visibility = if (tone) View.VISIBLE else View.GONE
        tvToneNote.visibility = if (tone) View.VISIBLE else View.GONE
        if (tone) {
            val title = try {
                RingtoneManager.getRingtone(this, Uri.parse(soundUri))?.getTitle(this)
            } catch (e: Exception) { null } ?: "Sound"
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
        row.findViewById<TextView>(R.id.tvPatternName).text = preset.name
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
        previewManager.playPattern(preset.pattern, cbFlash.isChecked, cbVibration.isChecked, cbSound.isChecked, sliderTone.value.toInt(), soundUri)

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
