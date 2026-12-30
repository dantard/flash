package com.kneadingcat.flash

import android.app.Notification
import android.content.Intent
import android.os.Bundle
import android.service.notification.StatusBarNotification
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox

/**
 * Lists the notifications open now, to turn the ticked ones into alerts: one per app, opened in
 * the alert editor already filled in, one after another. Cancelling an editor stops the rest.
 */
class NotificationsToAlertsActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_PACKAGES = "PRESET_PACKAGES"
        const val EXTRA_FROM = "PRESET_FROM"
    }

    private class Row(val notification: OpenNotification, val app: String, val text: String)

    private val rows = mutableListOf<Row>()
    private val chosen = LinkedHashSet<OpenNotification>()
    private val queue = ArrayDeque<AlertPlan>()
    private lateinit var list: RecyclerView
    private lateinit var empty: TextView
    private lateinit var toolbar: MaterialToolbar
    private lateinit var create: MaterialButton

    private val editor = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) openNext() else { queue.clear(); updateMenu() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_notifications_to_alerts)
        toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        toolbar.setNavigationOnClickListener { finish() }

        val root = findViewById<ViewGroup>(R.id.notifications_root)
        val appBar = findViewById<AppBarLayout>(R.id.appBarLayout)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(bottom = bars.bottom)
            appBar.updatePadding(top = bars.top)
            insets
        }

        list = findViewById(R.id.rvNotifications)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = Adapter()
        empty = findViewById(R.id.tvNotificationsEmpty)
        create = findViewById(R.id.btnCreateAlerts)
        create.setOnClickListener { createAlerts() }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    /** Reads the open notifications again; the ones already ticked stay ticked. */
    private fun load() {
        val service = FlashNotificationService.instance
        rows.clear()
        if (service != null) {
            val open = service.activeNotifications.orEmpty().filter { usable(it) }
            rows += open.map { sbn ->
                val n = sbn.notification
                Row(
                    OpenNotification(sbn.packageName, n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()),
                    appLabel(sbn.packageName),
                    n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
                )
            }.filter { it.notification.title.isNotBlank() }
                .distinctBy { it.notification }
                .sortedBy { it.app.lowercase() }
        }
        list.adapter?.notifyDataSetChanged()
        empty.text = getString(if (service == null) R.string.from_notifications_no_access else R.string.from_notifications_empty)
        empty.visibility = if (rows.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
        updateMenu()
    }

    /** Not Flash's own, not ongoing (calls, music, downloads) and not a group's summary. */
    private fun usable(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification
        return sbn.packageName != packageName &&
            !sbn.isOngoing &&
            n.category != Notification.CATEGORY_CALL &&
            (n.flags and Notification.FLAG_GROUP_SUMMARY) == 0
    }

    private fun appLabel(pkg: String): String = try {
        packageManager.getApplicationInfo(pkg, 0).loadLabel(packageManager).toString()
    } catch (e: Exception) { pkg }

    private fun updateMenu() {
        create.isEnabled = chosen.isNotEmpty() && queue.isEmpty()
        create.text = if (chosen.isEmpty()) getString(R.string.from_notifications_create)
        else getString(R.string.from_notifications_create_count, chosen.size)
    }

    private fun createAlerts() {
        queue.clear()
        queue.addAll(NotificationPlan.plan(chosen.toList()))
        if (queue.isEmpty()) return
        openNext()
    }

    private fun openNext() {
        val next = queue.removeFirstOrNull() ?: run { finish(); return }
        editor.launch(
            Intent(this, ConfigEditorActivity::class.java)
                .putExtra(EXTRA_PACKAGES, arrayOf(next.pkg))
                .putExtra(EXTRA_FROM, next.senders.joinToString(", "))
        )
        updateMenu()
    }

    private inner class Adapter : RecyclerView.Adapter<Adapter.Holder>() {
        inner class Holder(val box: MaterialCheckBox) : RecyclerView.ViewHolder(box)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val box = MaterialCheckBox(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                val pad = (16 * resources.displayMetrics.density).toInt()
                setPadding(pad, pad / 2, pad, pad / 2)
                maxLines = 3
            }
            return Holder(box)
        }

        override fun getItemCount() = rows.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val row = rows[position]
            holder.box.setOnCheckedChangeListener(null)
            holder.box.text = listOf(row.app + " · " + row.notification.title, row.text)
                .filter { it.isNotBlank() }.joinToString("\n")
            holder.box.isChecked = row.notification in chosen
            holder.box.setOnCheckedChangeListener { _, on ->
                if (on) chosen += row.notification else chosen -= row.notification
                updateMenu()
            }
        }
    }
}
