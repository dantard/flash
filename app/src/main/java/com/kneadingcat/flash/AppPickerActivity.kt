package com.kneadingcat.flash

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.core.widget.doAfterTextChanged
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.AppBarLayout

class AppPickerActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_app_picker)

        val root = findViewById<ViewGroup>(R.id.picker_root)
        val appBarLayout = findViewById<AppBarLayout>(R.id.appBarLayout)
        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        toolbar.setNavigationOnClickListener { finish() }

        val rv = findViewById<RecyclerView>(R.id.rvAppList)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(
                bottom = systemBars.bottom
            )
            appBarLayout.updatePadding(top = systemBars.top)
            insets
        }

        val progress = findViewById<View>(R.id.progress)
        val noResults = findViewById<View>(R.id.tvNoResults)
        val etSearch = findViewById<EditText>(R.id.etSearch)

        val adapter = AppAdapter(emptyList()) { selectedApp ->
            val resultIntent = Intent()
            resultIntent.putExtra("PACKAGE_NAME", selectedApp.packageName)
            setResult(Activity.RESULT_OK, resultIntent)
            finish()
        }
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter

        fun applyFilter() {
            // Name or package, ignoring case and accents ("ajustes" finds "Ajustes", "whats" finds WhatsApp).
            val q = FilterMatcher.normalize(etSearch.text.toString().trim())
            val shown = if (q.isEmpty()) allApps else allApps.filter {
                FilterMatcher.normalize(it.name).contains(q) || it.packageName.lowercase().contains(q)
            }
            adapter.submit(shown)
            rv.scrollToPosition(0)
            noResults.visibility = if (shown.isEmpty() && allApps.isNotEmpty()) View.VISIBLE else View.GONE
        }
        etSearch.doAfterTextChanged { applyFilter() }

        // Loading labels and icons of every app takes a moment: do it off the main thread.
        Thread {
            val apps = getInstalledApps()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                allApps = apps
                progress.visibility = View.GONE
                applyFilter()
            }
        }.start()
    }

    private var allApps: List<AppInfo> = emptyList()

    private fun getInstalledApps(): List<AppInfo> {
        // Launcher apps are visible thanks to the <queries> entry in the manifest,
        // so QUERY_ALL_PACKAGES isn't needed.
        val pm = packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcherIntent, 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != packageName }
            .map { AppInfo(it.loadLabel(pm).toString(), it.packageName, it.loadIcon(pm)) }
            .sortedBy { it.name.lowercase() }
    }
}
