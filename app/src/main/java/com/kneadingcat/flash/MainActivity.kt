package com.kneadingcat.flash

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
import android.Manifest
import android.os.Build
import androidx.core.content.ContextCompat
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
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton

class MainActivity : AppCompatActivity() {

    private lateinit var adapter: FlashConfigAdapter
    private val configs = mutableListOf<FlashConfig>()
    private lateinit var header: StatusHeaderAdapter
    private lateinit var toolbar: com.google.android.material.appbar.MaterialToolbar
    private lateinit var collapsingToolbar: com.google.android.material.appbar.CollapsingToolbarLayout
    private lateinit var fabAdd: ExtendedFloatingActionButton

    /** Back leaves selection mode first. */
    private val selectionBack = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { adapter.clearSelection() }
    }
    private val testManager by lazy { FlashManager(this) }

    private var promptShownThisSession = false

    private val startConfigEditor = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            loadConfigs()
        }
    }

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        // Android 13+: without this permission Flash can't post any notification.
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this,
                Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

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
            openConfigEditor(config.id)
        }, { config -> testAlert(config) }, { count -> onSelectionChanged(count) })
        header = StatusHeaderAdapter(findViewById(R.id.statusCard)) { enabled ->
            AlertState.setPaused(this, !enabled)
            refreshHeader()
        }

        toolbar = findViewById(R.id.toolbar)
        collapsingToolbar = findViewById(R.id.collapsingToolbar)
        this.fabAdd = fabAdd
        toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_settings -> { startActivity(Intent(this, SettingsActivity::class.java)); true }
                R.id.action_about -> { startActivity(Intent(this, AboutActivity::class.java)); true }
                R.id.action_from_notifications -> { startActivity(Intent(this, NotificationsToAlertsActivity::class.java)); true }
                R.id.action_history -> { adapter.selectedConfigs.firstOrNull()?.let { openHistory(it) }; true }
                R.id.action_delete -> { confirmDelete(adapter.selectedConfigs); true }
                else -> false
            }
        }
        toolbar.setNavigationOnClickListener { adapter.clearSelection() }
        onBackPressedDispatcher.addCallback(this, selectionBack)
        updateToolbar(0)
        rvConfigs.adapter = ConcatAdapter(header, adapter)

        // Person first: the editor opens on "Who", then the apps.
        fabAdd.setOnClickListener { openConfigEditor(null) }

        loadConfigs()
    }

    override fun onResume() {
        super.onResume()
        adapter.setFields(CardFields.from(this)) // settings may have changed it
        loadConfigs() // alerts may have been made elsewhere, e.g. from the notifications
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
        if (Permissions.hasNotificationAccess(this)) {
            // Make sure the listener is actually bound (it can be dropped after updates / kills).
            NotificationListenerService.requestRebind(ComponentName(this, FlashNotificationService::class.java))
        }
        if (promptShownThisSession) return

        if (!Permissions.hasNotificationAccess(this)) {
            promptShownThisSession = true
            showNotificationPermissionDialog()
        } else if (!Permissions.isBatteryUnrestricted(this)) {
            promptShownThisSession = true
            showBatteryOptimizationDialog()
        }
    }

    @SuppressLint("BatteryLife")
    private fun showBatteryOptimizationDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.battery_title)
            .setMessage(R.string.battery_msg)
            .setPositiveButton(R.string.allow) { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                } catch (e: Exception) {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
            .setNegativeButton(R.string.not_now, null)
            .show()
    }

    private fun showNotificationPermissionDialog() {
        MaterialAlertDialogBuilder(this)
            .setIcon(R.drawable.ic_notifications)
            .setTitle(R.string.notif_access_title)
            .setMessage(R.string.notif_access_msg)
            .setPositiveButton(R.string.open_settings) { _, _ ->
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            .setNegativeButton(R.string.not_now, null)
            .show()
    }

    private fun Int.dpToPx(): Int = (this * resources.displayMetrics.density).toInt()

    private fun loadConfigs() {
        val prefs = getSharedPreferences("FlashPrefs", Context.MODE_PRIVATE)
        val configIds = prefs.getStringSet("config_ids", emptySet()) ?: emptySet()
        val pm = packageManager

        configs.clear()
        for (id in configIds) {
            // Uninstalled apps drop out; an alert whose apps are all gone is hidden.
            fun installed(packages: List<String>) = packages.mapNotNull { pkg ->
                try {
                    val appInfo = pm.getApplicationInfo(pkg, 0)
                    AlertApp(pkg, appInfo.loadLabel(pm).toString(), appInfo.loadIcon(pm))
                } catch (e: PackageManager.NameNotFoundException) { null }
            }.sortedBy { it.name.lowercase() }
            val apps = installed(FlashConfig.packages(prefs, id))
            val callApps = installed(FlashConfig.callPackages(prefs, id))
            if (apps.isEmpty() && callApps.isEmpty()) continue
            val filterText = prefs.getString("${id}_filter", "") ?: ""
            val fromFilter = prefs.getString("${id}_from", "") ?: ""
            val pattern = prefs.getString("${id}_pattern", "200,200") ?: "200,200"
            val startTime = prefs.getString("${id}_start_time", "00:00") ?: "00:00"
            val endTime = prefs.getString("${id}_end_time", "23:59") ?: "23:59"
            val isEnabled = prefs.getBoolean("${id}_enabled", true)
            val useFlash = prefs.getBoolean("${id}_use_flash", true)
            val useVibration = prefs.getBoolean("${id}_use_vibration", false)
            val useSound = prefs.getBoolean("${id}_use_sound", false)
            val toneHz = prefs.getInt("${id}_tone_hz", FlashManager.DEFAULT_TONE_HZ)
            val repeatMinutes = prefs.getInt("${id}_repeat_min", 0)
            val soundUri = prefs.getString("${id}_sound_uri", "") ?: ""
            val speakName = prefs.getBoolean("${id}_speak_name", false)

            configs.add(FlashConfig(id, apps, callApps, pattern, filterText, fromFilter, startTime, endTime, isEnabled, useFlash, useVibration, useSound, toneHz, repeatMinutes, soundUri, speakName,
                prefs.getString("${id}_nickname", "") ?: "",
                prefs.getBoolean("${id}_read_message", false),
                prefs.getBoolean("${id}_light_screen", false)))
        }
        // By person; "anyone" alerts after, ordered by their first app.
        configs.sortWith(compareBy<FlashConfig> { it.nickname.isEmpty() && it.senders.isEmpty() }
            .thenBy { FilterMatcher.normalize(it.nickname.ifEmpty { it.senders.firstOrNull() ?: (it.apps + it.callApps).firstOrNull()?.name ?: "" }) })
        adapter.updateData(configs)
        refreshHeader()
    }

    private fun refreshHeader() {
        adapter.setPaused(AlertState.isPaused(this))
        header.update(AlertState.isPaused(this), AlertState.conditionsSummary(this), configs.size, configs.count { it.isEnabled })
    }

    /** Plays the config's full alert now (flash, vibration, beep), ignoring pause and filters. */
    private fun testAlert(config: FlashConfig) {
        if (!config.useFlash && !config.useVibration && !config.useSound) {
            Snackbar.make(findViewById(R.id.main_root), getString(R.string.no_output_test), Snackbar.LENGTH_SHORT).show()
            return
        }
        testManager.playPattern(config.pattern, config.useFlash, config.useVibration, config.useSound, config.toneHz, config.soundUri,
            if (config.speakName) config.sampleName else null)
    }

    override fun onStop() {
        super.onStop()
        testManager.stop()
    }

    override fun onDestroy() {
        testManager.release()
        super.onDestroy()
    }

    private fun onSelectionChanged(count: Int) {
        selectionBack.isEnabled = count > 0
        updateToolbar(count)
    }

    /**
     * Normal: app name, settings and about. Selecting: close button, "N selected", and
     * History (one card only) and Delete.
     */
    private fun updateToolbar(count: Int) {
        toolbar.menu.clear()
        if (count == 0) {
            toolbar.inflateMenu(R.menu.menu_main)
            toolbar.navigationIcon = null
            collapsingToolbar.title = getString(R.string.app_name)
            fabAdd.show()
        } else {
            toolbar.inflateMenu(R.menu.menu_selection)
            toolbar.menu.findItem(R.id.action_history)?.isVisible = count == 1
            toolbar.setNavigationIcon(R.drawable.ic_close)
            toolbar.setNavigationContentDescription(R.string.selection_cancel)
            collapsingToolbar.title = resources.getQuantityString(R.plurals.selected_count, count, count)
            fabAdd.hide()
        }
    }

    private fun openHistory(config: FlashConfig) {
        startActivity(Intent(this, HistoryActivity::class.java)
            .putExtra(HistoryActivity.EXTRA_CONFIG_ID, config.id)
            .putExtra(HistoryActivity.EXTRA_APP_NAME, displayName(config)))
        adapter.clearSelection()
    }

    private fun confirmDelete(toDelete: List<FlashConfig>) {
        if (toDelete.isEmpty()) return
        val title = if (toDelete.size == 1) getString(R.string.delete_alert_title, displayName(toDelete[0]))
                    else resources.getQuantityString(R.plurals.delete_alerts_title, toDelete.size, toDelete.size)
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(if (toDelete.size == 1) R.string.delete_alert_msg else R.string.delete_alerts_msg)
            .setPositiveButton(R.string.action_delete) { _, _ ->
                toDelete.forEach { deleteConfig(it.id) }
                adapter.clearSelection()
                loadConfigs()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun deleteConfig(id: String) {
        val prefs = getSharedPreferences("FlashPrefs", Context.MODE_PRIVATE)
        val ids = prefs.getStringSet("config_ids", emptySet())?.toMutableSet() ?: mutableSetOf()
        ids.remove(id)
        prefs.edit().apply {
            putStringSet("config_ids", ids)
            listOf("package", "packages", "call_packages", "call_repeat", "group_msgs", "read_message", "light_screen", "nickname", "filter", "from", "pattern", "start_time", "end_time", "enabled",
                "use_flash", "use_vibration", "use_sound", "tone_hz", "sound_uri", "speak_name",
                "screen_off_only", "repeat_min").forEach { remove("${id}_$it") }
            apply()
        }
        AlertHistory.clear(this, id)
    }

    private fun saveEnabledState(configId: String, isEnabled: Boolean) {
        val prefs = getSharedPreferences("FlashPrefs", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("${configId}_enabled", isEnabled).apply()
    }

    /** Who the alert is for ("Mom, Dad"), or "Anyone" plus the apps. */
    private fun displayName(config: FlashConfig): String = FlashConfigAdapter.title(this, config)

    private fun openConfigEditor(configId: String?) {
        val intent = Intent(this, ConfigEditorActivity::class.java)
        intent.putExtra("CONFIG_ID", configId)
        startConfigEditor.launch(intent)
    }
}
