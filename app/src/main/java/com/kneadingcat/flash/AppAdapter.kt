package com.kneadingcat.flash

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/** App list with a checkbox per row; [selected] holds the checked package names. */
class AppAdapter(
    private var apps: List<AppInfo>,
    val selected: MutableSet<String>,
    private val onSelectionChanged: () -> Unit
) : RecyclerView.Adapter<AppAdapter.AppViewHolder>() {

    @android.annotation.SuppressLint("NotifyDataSetChanged")
    fun submit(newApps: List<AppInfo>) {
        apps = newApps
        notifyDataSetChanged()
    }

    class AppViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.appIcon)
        val name: TextView = view.findViewById(R.id.appName)
        val pkg: TextView = view.findViewById(R.id.appPackage)
        val check: CheckBox = view.findViewById(R.id.appCheck)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        return AppViewHolder(view)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        val app = apps[position]
        holder.name.text = app.name
        holder.pkg.text = app.packageName
        holder.icon.setImageDrawable(app.icon)
        holder.check.isChecked = app.packageName in selected
        holder.itemView.setOnClickListener {
            if (!selected.remove(app.packageName)) selected.add(app.packageName)
            holder.check.isChecked = app.packageName in selected
            onSelectionChanged()
        }
    }

    override fun getItemCount() = apps.size
}
