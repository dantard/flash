package ws.pomelo.flash

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import android.provider.Settings
import android.view.ViewGroup
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.view.View
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton

class MainActivity : AppCompatActivity() {

    private lateinit var adapter: FlashConfigAdapter
    private val configs = mutableListOf<FlashConfig>()
    private lateinit var header: StatusHeaderAdapter

    private var promptShownThisSession = false

    private val startAppPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val packageName = result.data?.getStringExtra("PACKAGE_NAME")
            if (packageName != null) {
                openConfigEditor(packageName, null)
            }
        }
    }

    private val startConfigEditor = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            loadConfigs()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val root = findViewById<ViewGroup>(R.id.main_root)
        val rvConfigs = findViewById<RecyclerView>(R.id.rvConfigs)
        val fabAdd = findViewById<ExtendedFloatingActionButton>(R.id.fabAdd)

        val appBar = findViewById<AppBarLayout>(R.id.appBarLayout)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            appBar.updatePadding(top = systemBars.top)
            rvConfigs.updatePadding(
                bottom = systemBars.bottom + 96.dpToPx(),
                left = systemBars.left,
                right = systemBars.right
            )
            fabAdd.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = systemBars.bottom + 16.dpToPx()
                rightMargin = systemBars.right + 16.dpToPx()
            }
            insets
        }

        // Extended FAB collapses to an icon while scrolling down.
        rvConfigs.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0) fabAdd.shrink() else if (dy < 0) fabAdd.extend()
            }
        })

        rvConfigs.layoutManager = LinearLayoutManager(this)
        
        adapter = FlashConfigAdapter(configs, { config, isEnabled ->
            config.isEnabled = isEnabled
            saveEnabledState(config.id, isEnabled)
            refreshHeader()
        }, { config ->
            openConfigEditor(config.packageName, config.id)
        })
        header = StatusHeaderAdapter(
            onToggle = { enabled ->
                AlertState.setPaused(this, !enabled)
                refreshHeader()
            },
            onScreenOffOnly = { AlertState.setScreenOffOnly(this, it) }
        )
        rvConfigs.adapter = ConcatAdapter(header, adapter)

        fabAdd.setOnClickListener {
            val intent = Intent(this, AppPickerActivity::class.java)
            startAppPicker.launch(intent)
        }

        loadConfigs()
    }

    override fun onResume() {
        super.onResume()
        refreshHeader() // the tile may have changed it
        checkSetup()
    }

    /**
     * 1. Notification access is required for anything to work.
     * 2. Battery optimisation (very aggressive on Samsung) kills the listener in the background,
     *    so ask to be exempted.
     * One prompt per session, so returning from Settings doesn't nag.
     */
    private fun checkSetup() {
        if (isNotificationServiceEnabled()) {
            // Make sure the listener is actually bound (it can be dropped after updates / kills).
            NotificationListenerService.requestRebind(ComponentName(this, FlashNotificationService::class.java))
        }
        if (promptShownThisSession) return

        if (!isNotificationServiceEnabled()) {
            promptShownThisSession = true
            showNotificationPermissionDialog()
        } else if (!isIgnoringBatteryOptimizations()) {
            promptShownThisSession = true
            showBatteryOptimizationDialog()
        }
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    @SuppressLint("BatteryLife")
    private fun showBatteryOptimizationDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Keep alerts working")
            .setMessage("Android may stop this app in the background to save battery, and alerts will silently stop. Allow it to run unrestricted?")
            .setPositiveButton("Allow") { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                } catch (e: Exception) {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
            .setNegativeButton("Not now", null)
            .show()
    }

    private fun isNotificationServiceEnabled(): Boolean {
        val pkgName = packageName
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        if (flat != null && flat.isNotEmpty()) {
            val names = flat.split(":")
            for (name in names) {
                val cn = ComponentName.unflattenFromString(name)
                if (cn != null && cn.packageName == pkgName) {
                    return true
                }
            }
        }
        return false
    }

    private fun showNotificationPermissionDialog() {
        MaterialAlertDialogBuilder(this)
            .setIcon(R.drawable.ic_notifications)
            .setTitle("Allow notification access")
            .setMessage("To notify when you receive a message, this app needs access to your notifications. Please enable it in the next screen.")
            .setPositiveButton("Open settings") { _, _ ->
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            .setNegativeButton("Not now", null)
            .show()
    }

    private fun Int.dpToPx(): Int = (this * resources.displayMetrics.density).toInt()

    private fun loadConfigs() {
        val prefs = getSharedPreferences("FlashPrefs", Context.MODE_PRIVATE)
        val configIds = prefs.getStringSet("config_ids", emptySet()) ?: emptySet()
        val pm = packageManager

        configs.clear()
        for (id in configIds) {
            val pkg = prefs.getString("${id}_package", null) ?: continue
            try {
                val appInfo = pm.getApplicationInfo(pkg, 0)
                val name = appInfo.loadLabel(pm).toString()
                val icon = appInfo.loadIcon(pm)
                val filterText = prefs.getString("${id}_filter", "") ?: ""
                val pattern = prefs.getString("${id}_pattern", "200,200") ?: "200,200"
                val startTime = prefs.getString("${id}_start_time", "00:00") ?: "00:00"
                val endTime = prefs.getString("${id}_end_time", "23:59") ?: "23:59"
                val isEnabled = prefs.getBoolean("${id}_enabled", true)
                val useFlash = prefs.getBoolean("${id}_use_flash", true)
                val useVibration = prefs.getBoolean("${id}_use_vibration", false)
                val useSound = prefs.getBoolean("${id}_use_sound", false)
                val toneHz = prefs.getInt("${id}_tone_hz", FlashManager.DEFAULT_TONE_HZ)
                val repeatMinutes = prefs.getInt("${id}_repeat_min", 0)

                configs.add(FlashConfig(id, pkg, name, icon, pattern, filterText, startTime, endTime, isEnabled, useFlash, useVibration, useSound, toneHz, repeatMinutes))
            } catch (e: PackageManager.NameNotFoundException) {
                // App uninstalled
            }
        }
        configs.sortBy { it.appName.lowercase() }
        adapter.updateData(configs)
        refreshHeader()
    }

    private fun refreshHeader() {
        header.update(AlertState.isPaused(this), AlertState.isScreenOffOnly(this), configs.size, configs.count { it.isEnabled })
    }

    private fun saveEnabledState(configId: String, isEnabled: Boolean) {
        val prefs = getSharedPreferences("FlashPrefs", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("${configId}_enabled", isEnabled).apply()
    }

    private fun openConfigEditor(packageName: String, configId: String?) {
        val intent = Intent(this, ConfigEditorActivity::class.java)
        intent.putExtra("PACKAGE_NAME", packageName)
        intent.putExtra("CONFIG_ID", configId)
        startConfigEditor.launch(intent)
    }
}
