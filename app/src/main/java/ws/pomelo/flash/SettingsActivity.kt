package ws.pomelo.flash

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

class SettingsActivity : AppCompatActivity() {

    private lateinit var rowScreenOff: View
    private lateinit var rowNotif: View
    private lateinit var rowBattery: View
    private lateinit var rowExact: View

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
        setRow(rowScreenOff, R.drawable.ic_screen_off, "Only when screen is off",
            "Don't alert while you're using the phone")
        val sw = rowScreenOff.findViewById<MaterialSwitch>(R.id.rowSwitch)
        sw.visibility = View.VISIBLE
        sw.isChecked = AlertState.isScreenOffOnly(this)
        sw.setOnCheckedChangeListener { _, checked -> AlertState.setScreenOffOnly(this, checked) }
        rowScreenOff.setOnClickListener { sw.toggle() }

        rowNotif.setOnClickListener { open(Permissions.notificationAccessIntent()) }
        rowBattery.setOnClickListener {
            open(Permissions.batteryIntent(this), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        rowExact.setOnClickListener { Permissions.exactAlarmIntent(this)?.let { open(it) } }
    }

    override fun onResume() {
        super.onResume()
        // Statuses may have changed in system settings.
        setPermissionRow(rowNotif, R.drawable.ic_notifications, "Notification access",
            Permissions.hasNotificationAccess(this),
            "Allowed", "Required: alerts can't work without it")
        setPermissionRow(rowBattery, R.drawable.ic_battery, "Unrestricted battery",
            Permissions.isBatteryUnrestricted(this),
            "Alerts keep working in the background", "Android may stop alerts to save battery")
        setPermissionRow(rowExact, R.drawable.ic_repeat, "Exact alarms",
            Permissions.canScheduleExactAlarms(this),
            "Repeats arrive on time", "Repeats may arrive minutes late")
    }

    private fun setRow(row: View, icon: Int, title: String, summary: String) {
        row.findViewById<ImageView>(R.id.rowIcon).setImageResource(icon)
        row.findViewById<TextView>(R.id.rowTitle).text = title
        row.findViewById<TextView>(R.id.rowSummary).text = summary
    }

    private fun setPermissionRow(row: View, icon: Int, title: String, granted: Boolean, ok: String, missing: String) {
        setRow(row, icon, title, if (granted) ok else "$missing · Tap to allow")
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
