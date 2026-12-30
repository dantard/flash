package com.kneadingcat.flash

import android.app.Notification
import android.content.Intent
import android.os.Bundle
import android.service.notification.StatusBarNotification
import android.view.ViewGroup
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
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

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
        inner class Holder(val card: MaterialCardView) : RecyclerView.ViewHolder(card) {
            val icon: ImageView = card.findViewWithTag("icon")
            val app: TextView = card.findViewWithTag("app")
            val sender: TextView = card.findViewWithTag("sender")
            val text: TextView = card.findViewWithTag("text")
            val box: MaterialCheckBox = card.findViewWithTag("box")
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val ctx = parent.context
            val dp = ctx.resources.displayMetrics.density
            fun px(v: Int) = (v * dp).toInt()
            val card = MaterialCardView(ctx).apply {
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(px(12), px(4), px(12), px(4))
                }
                isCheckable = true
                isClickable = true
                isFocusable = true
                radius = px(16).toFloat()
                strokeWidth = px(1)
                cardElevation = 0f
            }
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(px(12), px(12), px(8), px(12))
            }
            val icon = ImageView(ctx).apply {
                tag = "icon"
                layoutParams = LinearLayout.LayoutParams(px(44), px(44))
            }
            val texts = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(12) }
            }
            fun line(tagName: String, size: Float, bold: Boolean, max: Int) = TextView(ctx).apply {
                tag = tagName
                textSize = size
                maxLines = max
                ellipsize = android.text.TextUtils.TruncateAt.END
                if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            val app = line("app", 12f, false, 1)
            val sender = line("sender", 16f, true, 1)
            val text = line("text", 13f, false, 2)
            app.setTextColor(MaterialColors.getColor(card, androidx.appcompat.R.attr.colorPrimary))
            text.setTextColor(MaterialColors.getColor(card, com.google.android.material.R.attr.colorOnSurfaceVariant))
            texts.addView(app); texts.addView(sender); texts.addView(text)
            // Shows the state only: the whole card is what's tapped.
            val box = MaterialCheckBox(ctx).apply {
                tag = "box"
                isClickable = false
                isFocusable = false
            }
            row.addView(icon); row.addView(texts); row.addView(box)
            card.addView(row)
            return Holder(card)
        }

        override fun getItemCount() = rows.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val row = rows[position]
            val pm = packageManager
            holder.icon.setImageDrawable(try { pm.getApplicationIcon(row.notification.pkg) } catch (e: Exception) { null })
            holder.app.text = row.app
            holder.sender.text = row.notification.title
            holder.text.text = row.text
            holder.text.visibility = if (row.text.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
            val checked = row.notification in chosen
            holder.card.setOnClickListener(null)
            holder.card.isChecked = checked
            holder.box.isChecked = checked
            holder.card.setOnClickListener {
                val on = !(row.notification in chosen)
                if (on) chosen += row.notification else chosen -= row.notification
                holder.card.isChecked = on
                holder.box.isChecked = on
                updateMenu()
            }
        }
    }
}
