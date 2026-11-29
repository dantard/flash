package ws.pomelo.flash

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import android.content.res.ColorStateList
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch

class FlashConfigAdapter(
    private var configs: List<FlashConfig>,
    private val onToggle: (FlashConfig, Boolean) -> Unit,
    private val onClick: (FlashConfig) -> Unit,
    private val onTest: (FlashConfig) -> Unit
) : RecyclerView.Adapter<FlashConfigAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivIcon: ImageView = view.findViewById(R.id.ivAppIcon)
        val headerText: View = view.findViewById(R.id.headerText)
        val details: View = view.findViewById(R.id.details)
        val tvName: TextView = view.findViewById(R.id.tvAppName)
        val tvFilter: TextView = view.findViewById(R.id.tvFilter)
        val tvFrom: TextView = view.findViewById(R.id.tvFrom)
        val tvPattern: TextView = view.findViewById(R.id.tvPattern)
        val patternView: PatternView = view.findViewById(R.id.patternView)
        val chipGroup: ChipGroup = view.findViewById(R.id.chipGroup)
        val switchEnabled: MaterialSwitch = view.findViewById(R.id.switchEnabled)
        val btnTest: View = view.findViewById(R.id.btnTest)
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
        // Who and what: set values in full colour, "any" placeholders dimmed.
        val strong = MaterialColors.getColor(holder.itemView, com.google.android.material.R.attr.colorOnSurface)
        val weak = MaterialColors.getColor(holder.itemView, com.google.android.material.R.attr.colorOnSurfaceVariant)
        fun items(s: String) = s.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val from = items(config.fromFilter)
        val words = items(config.filterText)
        holder.tvFrom.text = if (from.isEmpty()) "Anyone" else from.joinToString(", ")
        holder.tvFrom.setTextColor(if (from.isEmpty()) weak else strong)
        holder.tvFilter.text = if (words.isEmpty()) "Any message" else words.joinToString(" or ") { "“$it”" }
        holder.tvFilter.setTextColor(if (words.isEmpty()) weak else strong)

        holder.tvPattern.text = PatternPresets.nameFor(config.pattern)
        val timings = PatternPresets.parse(config.pattern)
        holder.patternView.apply {
            this.timings = timings
            scaleMs = maxOf(PatternPresets.maxTotalMs, timings.sum())
            color = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary)
        }

        holder.chipGroup.removeAllViews()
        fun chip(text: String, icon: Int) = holder.chipGroup.addView(makeChip(holder.chipGroup, text, icon))
        if (config.useFlash) chip("Flash", R.drawable.ic_flash)
        if (config.useVibration) chip("Vibrate", R.drawable.ic_vibration)
        if (config.useSound) chip("${config.toneHz} Hz", R.drawable.ic_volume)
        chip(
            if (config.startTime == "00:00" && config.endTime == "23:59") "All day"
            else "${config.startTime}–${config.endTime}",
            R.drawable.ic_schedule
        )
        if (config.repeatMinutes > 0) chip(if (config.repeatMinutes == 1) "Every min" else "Every ${config.repeatMinutes} min", R.drawable.ic_repeat)

        setDimmed(holder, !config.isEnabled)

        // Remove listener before setting state to avoid triggering onToggle
        holder.switchEnabled.setOnCheckedChangeListener(null)
        holder.switchEnabled.isChecked = config.isEnabled
        holder.switchEnabled.setOnCheckedChangeListener { _, isChecked ->
            setDimmed(holder, !isChecked)
            onToggle(config, isChecked)
        }

        holder.itemView.setOnClickListener { onClick(config) }
        holder.btnTest.setOnClickListener { onTest(config) }
    }

    /** Small, non-interactive tonal chip; taps fall through to the card. */
    private fun makeChip(parent: ViewGroup, text: String, icon: Int): Chip {
        val ctx = parent.context
        val d = ctx.resources.displayMetrics.density
        val bg = MaterialColors.getColor(parent, com.google.android.material.R.attr.colorSecondaryContainer)
        val fg = MaterialColors.getColor(parent, com.google.android.material.R.attr.colorOnSecondaryContainer)
        return Chip(ctx).apply {
            this.text = text
            setChipIconResource(icon)
            chipIconSize = 16 * d
            chipIconTint = ColorStateList.valueOf(fg)
            chipBackgroundColor = ColorStateList.valueOf(bg)
            chipStrokeWidth = 0f
            setTextColor(fg)
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelMedium)
            chipMinHeight = 28 * d
            setEnsureMinTouchTargetSize(false)
            isClickable = false
            isFocusable = false
            isCheckable = false
            shapeAppearanceModel = shapeAppearanceModel.withCornerSize(14 * d)
        }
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
