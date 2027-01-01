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
    private lateinit var rowPostNotif: View
    private lateinit var rowTurnOn: View
    private lateinit var rowTurnOff: View
    private lateinit var rowBattery: View
    private lateinit var rowExact: View
    private lateinit var rowPermissions: View
    private lateinit var permissionRows: View
    private var permissionsOpen = false
    private var missingPermissions = 0
    private var lightsScreen = false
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
        rowPostNotif = findViewById(R.id.rowPostNotif)
        rowTurnOn = findViewById(R.id.rowTurnOn)
        rowTurnOff = findViewById(R.id.rowTurnOff)
        if (android.os.Build.VERSION.SDK_INT < 28) rowTurnOff.visibility = View.GONE
        if (android.os.Build.VERSION.SDK_INT < 34) rowTurnOn.visibility = View.GONE
        rowBattery = findViewById(R.id.rowBattery)
        rowExact = findViewById(R.id.rowExactAlarm)
        rowPermissions = findViewById(R.id.rowPermissions)
        permissionRows = findViewById(R.id.permissionRows)
        rowPermissions.findViewById<View>(R.id.rowArrow).visibility = View.VISIBLE
        rowPermissions.setOnClickListener { showPermissions(!permissionsOpen) }
        showPermissions(savedInstanceState?.getBoolean(KEY_PERMISSIONS_OPEN) == true)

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
        rowTurnOff.setOnClickListener { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        rowTurnOn.setOnClickListener {
            open(Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", android.net.Uri.parse("package:$packageName")),
                Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT"))
        }
        rowPostNotif.setOnClickListener {
            open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
        rowBattery.setOnClickListener {
            open(Permissions.batteryIntent(this), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        rowExact.setOnClickListener { Permissions.exactAlarmIntent(this)?.let { open(it) } }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissions()
    }

    private fun refreshPermissions() {
        // Statuses may have changed in system settings.
        missingPermissions = 0
        lightsScreen = FlashConfig.anyLightsScreen(this)
        setPermissionRow(rowNotif, R.drawable.ic_notifications, getString(R.string.perm_notif),
            Permissions.hasNotificationAccess(this),
            getString(R.string.perm_notif_ok), getString(R.string.perm_notif_missing))
        setPermissionRow(rowPostNotif, R.drawable.ic_notifications, getString(R.string.perm_post_notif),
            androidx.core.app.NotificationManagerCompat.from(this).areNotificationsEnabled(),
            getString(R.string.perm_post_notif_ok), getString(R.string.perm_post_notif_missing))
        setPermissionRow(rowTurnOn, R.drawable.ic_screen_off, getString(R.string.perm_turn_on),
            ScreenBlink.canLight(this),
            getString(R.string.perm_turn_on_ok), getString(R.string.perm_turn_on_missing))
        setPermissionRow(rowTurnOff, R.drawable.ic_screen_off, getString(R.string.perm_turn_off),
            ScreenOffService.isEnabled(this),
            getString(R.string.perm_turn_on_ok), getString(R.string.perm_turn_off_missing))
        setPermissionRow(rowBattery, R.drawable.ic_battery, getString(R.string.perm_battery),
            Permissions.isBatteryUnrestricted(this),
            getString(R.string.perm_battery_ok), getString(R.string.perm_battery_missing))
        setPermissionRow(rowExact, R.drawable.ic_repeat, getString(R.string.perm_exact),
            Permissions.canScheduleExactAlarms(this),
            getString(R.string.perm_exact_ok), getString(R.string.perm_exact_missing))
        setPermissionsHeader()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_PERMISSIONS_OPEN, permissionsOpen)
    }

    private fun showPermissions(open: Boolean) {
        permissionsOpen = open
        permissionRows.visibility = if (open) View.VISIBLE else View.GONE
        rowPermissions.findViewById<View>(R.id.rowArrow).rotation = if (open) 180f else 0f
        ViewCompat.setStateDescription(rowPermissions, getString(if (open) R.string.state_open else R.string.state_closed))
    }

    /** The folded list's header: an exclamation mark unless everything in it is allowed. */
    private fun setPermissionsHeader() {
        val missing = missingPermissions
        setRow(rowPermissions, R.drawable.ic_shield, getString(R.string.settings_permissions),
            if (missing == 0) getString(R.string.perms_all_ok)
            else resources.getQuantityString(R.plurals.perms_missing, missing, missing))
        val status = rowPermissions.findViewById<ImageView>(R.id.rowStatus)
        status.visibility = if (missing == 0) View.GONE else View.VISIBLE
        status.setImageResource(R.drawable.ic_error)
        status.imageTintList = ColorStateList.valueOf(
            MaterialColors.getColor(rowPermissions, androidx.appcompat.R.attr.colorError))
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
        // Those for lighting the screen only matter if some alert does it.
        val needed = row.visibility == View.VISIBLE &&
            (lightsScreen || row !in listOf(rowTurnOn, rowTurnOff, rowPostNotif))
        if (!granted && needed) missingPermissions++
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

    private companion object {
        const val KEY_PERMISSIONS_OPEN = "permissions_open"
    }
}
