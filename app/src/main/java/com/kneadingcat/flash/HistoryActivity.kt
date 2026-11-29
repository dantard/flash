package com.kneadingcat.flash

import android.os.Bundle
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar

/** Messages that triggered one alert config, newest first, with "delete all". */
class HistoryActivity : AppCompatActivity() {

    private lateinit var configId: String
    private val adapter = HistoryAdapter()
    private lateinit var emptyState: View
    private lateinit var list: RecyclerView

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)
        configId = intent.getStringExtra(EXTRA_CONFIG_ID) ?: return finish()

        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.subtitle = intent.getStringExtra(EXTRA_APP_NAME)
        toolbar.setNavigationOnClickListener { finish() }

        val appBar = findViewById<View>(R.id.appBarLayout)
        list = findViewById(R.id.rvHistory)
        emptyState = findViewById(R.id.emptyState)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.history_root)) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            appBar.updatePadding(top = bars.top)
            list.updatePadding(bottom = bars.bottom + (24 * resources.displayMetrics.density).toInt())
            insets
        }
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        adapter.submit(AlertHistory.load(this, configId))
        emptyState.visibility = if (adapter.itemCount == 0) View.VISIBLE else View.GONE
        invalidateOptionsMenu()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_history, menu)
        menu.findItem(R.id.action_clear_history)?.isVisible = adapter.itemCount > 0
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId != R.id.action_clear_history) return super.onOptionsItemSelected(item)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.history_clear_title)
            .setMessage(R.string.history_clear_msg)
            .setPositiveButton(R.string.history_clear) { _, _ ->
                AlertHistory.clear(this, configId)
                reload()
                Snackbar.make(list, R.string.history_cleared, Snackbar.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        return true
    }

    private class HistoryAdapter : RecyclerView.Adapter<HistoryAdapter.VH>() {
        private var items: List<AlertHistory.Entry> = emptyList()

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val sender: TextView = v.findViewById(R.id.tvSender)
            val time: TextView = v.findViewById(R.id.tvTime)
            val message: TextView = v.findViewById(R.id.tvMessage)
        }

        @android.annotation.SuppressLint("NotifyDataSetChanged")
        fun submit(list: List<AlertHistory.Entry>) { items = list; notifyDataSetChanged() }

        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_history, parent, false))

        override fun onBindViewHolder(holder: VH, position: Int) {
            val e = items[position]
            val ctx = holder.itemView.context
            holder.sender.text = e.sender
            holder.time.text = DateUtils.formatDateTime(ctx, e.time,
                if (DateUtils.isToday(e.time)) DateUtils.FORMAT_SHOW_TIME
                else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)
            holder.message.text = e.text
        }
    }

    companion object {
        const val EXTRA_CONFIG_ID = "CONFIG_ID"
        const val EXTRA_APP_NAME = "APP_NAME"
    }
}
