package ws.pomelo.flash

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch

class FlashConfigAdapter(
    private var configs: List<FlashConfig>,
    private val onToggle: (FlashConfig, Boolean) -> Unit,
    private val onClick: (FlashConfig) -> Unit
) : RecyclerView.Adapter<FlashConfigAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivIcon: ImageView = view.findViewById(R.id.ivAppIcon)
        val headerText: View = view.findViewById(R.id.headerText)
        val details: View = view.findViewById(R.id.details)
        val tvName: TextView = view.findViewById(R.id.tvAppName)
        val tvFilter: TextView = view.findViewById(R.id.tvFilter)
        val tvPattern: TextView = view.findViewById(R.id.tvPattern)
        val patternView: PatternView = view.findViewById(R.id.patternView)
        val ivFlash: View = view.findViewById(R.id.ivFlash)
        val ivVibration: View = view.findViewById(R.id.ivVibration)
        val ivSound: View = view.findViewById(R.id.ivSound)
        val tvTone: TextView = view.findViewById(R.id.tvTone)
        val tvInterval: TextView = view.findViewById(R.id.tvInterval)
        val tvConditions: TextView = view.findViewById(R.id.tvConditions)
        val switchEnabled: MaterialSwitch = view.findViewById(R.id.switchEnabled)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_flash_config, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val config = configs[position]
        holder.ivIcon.setImageDrawable(config.icon)
        holder.tvName.text = config.appName
        holder.tvFilter.text = if (config.filterText.isEmpty()) "All messages"
            else "Containing “${config.filterText}”"

        holder.tvPattern.text = PatternPresets.nameFor(config.pattern)
        val timings = PatternPresets.parse(config.pattern)
        holder.patternView.apply {
            this.timings = timings
            scaleMs = maxOf(PatternPresets.maxTotalMs, timings.sum())
            color = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary)
        }

        holder.ivFlash.visibility = if (config.useFlash) View.VISIBLE else View.GONE
        holder.ivVibration.visibility = if (config.useVibration) View.VISIBLE else View.GONE
        holder.ivSound.visibility = if (config.useSound) View.VISIBLE else View.GONE
        holder.tvTone.text = if (config.useSound) "${config.toneHz} Hz" else ""

        holder.tvInterval.text = if (config.startTime == "00:00" && config.endTime == "23:59") "All day"
            else "${config.startTime} – ${config.endTime}"

        val conditions = buildList {
            if (config.repeatMinutes > 0) add(if (config.repeatMinutes == 1) "Repeats every minute" else "Repeats every ${config.repeatMinutes} min")
            if (config.screenOffOnly) add("Screen off only")
        }
        holder.tvConditions.text = conditions.joinToString(" · ")
        holder.tvConditions.visibility = if (conditions.isEmpty()) View.GONE else View.VISIBLE

        setDimmed(holder, !config.isEnabled)

        // Remove listener before setting state to avoid triggering onToggle
        holder.switchEnabled.setOnCheckedChangeListener(null)
        holder.switchEnabled.isChecked = config.isEnabled
        holder.switchEnabled.setOnCheckedChangeListener { _, isChecked ->
            setDimmed(holder, !isChecked)
            onToggle(config, isChecked)
        }

        holder.itemView.setOnClickListener { onClick(config) }
    }

    private fun setDimmed(holder: ViewHolder, dimmed: Boolean) {
        val alpha = if (dimmed) 0.45f else 1f
        holder.ivIcon.alpha = alpha
        holder.headerText.alpha = alpha
        holder.details.alpha = alpha
    }

    override fun getItemCount() = configs.size

    fun updateData(newConfigs: List<FlashConfig>) {
        configs = newConfigs
        notifyDataSetChanged()
    }
}
