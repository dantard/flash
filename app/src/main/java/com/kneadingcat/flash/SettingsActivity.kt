package com.kneadingcat.flash

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider

class SettingsActivity : AppCompatActivity() {

    private lateinit var rowScreenOff: View
    private lateinit var rowNotif: View
    private lateinit var rowBattery: View
    private lateinit var rowExact: View
    private val previewManager by lazy { FlashManager(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        toolbar.setNavigationOnClickListener { finish() }

        val appBar = findViewById<View>(R.id.appBarLayout)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.settings_root)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(bottom = bars.bottom)
            appBar.updatePadding(top = bars.top)
            insets
        }

        rowScreenOff = findViewById(R.id.rowScreenOff)
        rowNotif = findViewById(R.id.rowNotifAccess)
        rowBattery = findViewById(R.id.rowBattery)
        rowExact = findViewById(R.id.rowExactAlarm)

        // Screen-off switch row
        setRow(rowScreenOff, R.drawable.ic_screen_off, getString(R.string.set_screen_off),
            getString(R.string.set_screen_off_sum))
        val sw = rowScreenOff.findViewById<MaterialSwitch>(R.id.rowSwitch)
        sw.visibility = View.VISIBLE
        sw.isChecked = AlertState.isScreenOffOnly(this)
        sw.setOnCheckedChangeListener { _, checked -> AlertState.setScreenOffOnly(this, checked) }
        rowScreenOff.setOnClickListener { sw.toggle() }

        // Do Not Disturb only
        val rowDnd = findViewById<View>(R.id.rowDndOnly)
        setRow(rowDnd, R.drawable.ic_dnd, getString(R.string.set_dnd_only), getString(R.string.set_dnd_only_sum))
        val swDnd = rowDnd.findViewById<MaterialSwitch>(R.id.rowSwitch)
        swDnd.visibility = View.VISIBLE
        swDnd.isChecked = AlertState.isDndOnly(this)
        swDnd.setOnCheckedChangeListener { _, checked -> AlertState.setDndOnly(this, checked) }
        rowDnd.setOnClickListener { swDnd.toggle() }

        // Face-down switch row
        val rowFaceDown = findViewById<View>(R.id.rowFaceDown)
        setRow(rowFaceDown, R.drawable.ic_face_down, getString(R.string.set_face_down),
            getString(R.string.set_face_down_sum))
        val swFace = rowFaceDown.findViewById<MaterialSwitch>(R.id.rowSwitch)
        swFace.visibility = View.VISIBLE
        swFace.isChecked = AlertState.isFaceDownOnly(this)
        swFace.setOnCheckedChangeListener { _, checked -> AlertState.setFaceDownOnly(this, checked) }
        rowFaceDown.setOnClickListener { swFace.toggle() }

        // List: compact cards
        val rowCompact = findViewById<View>(R.id.rowCompactList)
        setRow(rowCompact, R.drawable.ic_view_agenda, getString(R.string.set_compact_list), getString(R.string.set_compact_list_sum))
        val swCompact = rowCompact.findViewById<MaterialSwitch>(R.id.rowSwitch)
        swCompact.visibility = View.VISIBLE
        swCompact.isChecked = AlertState.isCompactList(this)
        swCompact.setOnCheckedChangeListener { _, checked -> AlertState.setCompactList(this, checked) }
        rowCompact.setOnClickListener { swCompact.toggle() }

        setupFlashAndSound()

        rowNotif.setOnClickListener { open(Permissions.notificationAccessIntent()) }
        rowBattery.setOnClickListener {
            open(Permissions.batteryIntent(this), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        rowExact.setOnClickListener { Permissions.exactAlarmIntent(this)?.let { open(it) } }
    }

    override fun onResume() {
        super.onResume()
        // Statuses may have changed in system settings.
        setPermissionRow(rowNotif, R.drawable.ic_notifications, getString(R.string.perm_notif),
            Permissions.hasNotificationAccess(this),
            getString(R.string.perm_notif_ok), getString(R.string.perm_notif_missing))
        setPermissionRow(rowBattery, R.drawable.ic_battery, getString(R.string.perm_battery),
            Permissions.isBatteryUnrestricted(this),
            getString(R.string.perm_battery_ok), getString(R.string.perm_battery_missing))
        setPermissionRow(rowExact, R.drawable.ic_repeat, getString(R.string.perm_exact),
            Permissions.canScheduleExactAlarms(this),
            getString(R.string.perm_exact_ok), getString(R.string.perm_exact_missing))
    }

    private fun setupFlashAndSound() {
        // Torch brightness
        val rowTorch = findViewById<View>(R.id.rowTorch)
        val torchRow = findViewById<View>(R.id.torchSliderRow)
        val sliderTorch = findViewById<Slider>(R.id.sliderTorch)
        val tvTorch = findViewById<TextView>(R.id.tvTorchPct)
        val dimmable = previewManager.isTorchDimmable
        setRow(rowTorch, R.drawable.ic_flash, getString(R.string.set_torch),
            if (dimmable) getString(R.string.set_torch_sum)
            else getString(R.string.set_torch_unsupported))
        torchRow.visibility = if (dimmable) View.VISIBLE else View.GONE
        sliderTorch.value = snap(AlertState.torchStrengthPct(this), 10, 10f, 100f)
        tvTorch.text = "${sliderTorch.value.toInt()}%"
        sliderTorch.addOnChangeListener { _, v, _ -> tvTorch.text = "${v.toInt()}%" }
        sliderTorch.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) {
                AlertState.setTorchStrengthPct(this@SettingsActivity, slider.value.toInt())
                previewManager.playPattern("500", true, false, false)
            }
        })

        // Sound volume (beep and tones)
        val rowBeep = findViewById<View>(R.id.rowBeepVolume)
        val beepRow = findViewById<View>(R.id.beepSliderRow)
        val sliderBeep = findViewById<Slider>(R.id.sliderBeep)
        val tvBeep = findViewById<TextView>(R.id.tvBeepPct)
        setRow(rowBeep, R.drawable.ic_volume, getString(R.string.set_volume),
            getString(R.string.set_volume_sum))
        val sw = rowBeep.findViewById<MaterialSwitch>(R.id.rowSwitch)
        sw.visibility = View.VISIBLE
        sw.isChecked = AlertState.isBeepVolumeCustom(this)
        beepRow.visibility = if (sw.isChecked) View.VISIBLE else View.GONE
        sw.setOnCheckedChangeListener { _, checked ->
            AlertState.setBeepVolumeCustom(this, checked)
            beepRow.visibility = if (checked) View.VISIBLE else View.GONE
        }
        rowBeep.setOnClickListener { sw.toggle() }
        sliderBeep.value = snap(AlertState.beepVolumePct(this), 5, 5f, 100f)
        tvBeep.text = "${sliderBeep.value.toInt()}%"
        sliderBeep.addOnChangeListener { _, v, _ -> tvBeep.text = "${v.toInt()}%" }
        sliderBeep.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) {
                AlertState.setBeepVolumePct(this@SettingsActivity, slider.value.toInt())
                previewManager.playPattern("300", false, false, true)
            }
        })
    }

    /** Slider values must sit on a step, or Slider throws. */
    private fun snap(v: Int, step: Int, min: Float, max: Float): Float =
        (Math.round(v / step.toFloat()) * step).toFloat().coerceIn(min, max)

    override fun onStop() {
        super.onStop()
        previewManager.stop()
    }

    override fun onDestroy() {
        previewManager.release()
        super.onDestroy()
    }

    private fun setRow(row: View, icon: Int, title: String, summary: String) {
        row.findViewById<ImageView>(R.id.rowIcon).setImageResource(icon)
        row.findViewById<TextView>(R.id.rowTitle).text = title
        row.findViewById<TextView>(R.id.rowSummary).text = summary
    }

    private fun setPermissionRow(row: View, icon: Int, title: String, granted: Boolean, ok: String, missing: String) {
        setRow(row, icon, title, if (granted) ok else getString(R.string.tap_to_allow, missing))
        val status = row.findViewById<ImageView>(R.id.rowStatus)
        status.visibility = View.VISIBLE
        status.setImageResource(if (granted) R.drawable.ic_check_circle else R.drawable.ic_error)
        val color = MaterialColors.getColor(row,
            if (granted) androidx.appcompat.R.attr.colorPrimary else androidx.appcompat.R.attr.colorError)
        status.imageTintList = ColorStateList.valueOf(color)
        row.isClickable = true
    }

    private fun open(intent: Intent, fallback: Intent? = null) {
        try { startActivity(intent) } catch (e: Exception) {
            fallback?.let { try { startActivity(it) } catch (_: Exception) {} }
        }
    }
}
