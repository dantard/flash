package com.kneadingcat.flash

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import android.content.res.ColorStateList
import android.media.RingtoneManager
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch

class FlashConfigAdapter(
    private var configs: List<FlashConfig>,
    private val onToggle: (FlashConfig, Boolean) -> Unit,
    private val onClick: (FlashConfig) -> Unit,
    private val onTest: (FlashConfig) -> Unit,
    private val onSelectionChanged: (count: Int) -> Unit
) : RecyclerView.Adapter<FlashConfigAdapter.ViewHolder>() {

    /** Ids of the cards selected with a long press (selection mode while not empty). */
    val selected = LinkedHashSet<String>()
    val selectedConfigs: List<FlashConfig> get() = configs.filter { it.id in selected }

    /** Which parts of each card are shown. */
    private var fields = CardFields.FULL

    @android.annotation.SuppressLint("NotifyDataSetChanged")
    fun setFields(value: CardFields) {
        if (fields == value) return
        fields = value
        notifyDataSetChanged()
    }

    /** Everything paused: cards are dimmed but stay fully usable. */
    private var paused = false

    @android.annotation.SuppressLint("NotifyDataSetChanged")
    fun setPaused(value: Boolean) {
        if (paused == value) return
        paused = value
        notifyDataSetChanged()
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivIcon: ImageView = view.findViewById(R.id.ivAppIcon)
        val headerText: View = view.findViewById(R.id.headerText)
        val details: View = view.findViewById(R.id.details)
        val tvName: TextView = view.findViewById(R.id.tvAppName)
        val tvFilter: TextView = view.findViewById(R.id.tvFilter)
        val rowMsgApps: View = view.findViewById(R.id.rowMsgApps)
        val msgAppIcons: android.widget.LinearLayout = view.findViewById(R.id.msgAppIcons)
        val tvMsgApps: TextView = view.findViewById(R.id.tvMsgApps)
        val rowCallApps: View = view.findViewById(R.id.rowCallApps)
        val rowAppIconsLine: View = view.findViewById(R.id.rowAppIconsLine)
        val rowSummaryLine: View = view.findViewById(R.id.rowSummaryLine)
        val lineFilterGroup: View = view.findViewById(R.id.lineFilterGroup)
        val lineFilterText: TextView = view.findViewById(R.id.lineFilterText)
        val lineOutputIcons: android.widget.LinearLayout = view.findViewById(R.id.lineOutputIcons)
        val lineTimeGroup: View = view.findViewById(R.id.lineTimeGroup)
        val lineTimeText: TextView = view.findViewById(R.id.lineTimeText)
        val lineMsgGroup: View = view.findViewById(R.id.lineMsgGroup)
        val lineMsgIcons: android.widget.LinearLayout = view.findViewById(R.id.lineMsgIcons)
        val lineCallGroup: View = view.findViewById(R.id.lineCallGroup)
        val lineCallIcons: android.widget.LinearLayout = view.findViewById(R.id.lineCallIcons)
        val callAppIcons: android.widget.LinearLayout = view.findViewById(R.id.callAppIcons)
        val tvCallApps: TextView = view.findViewById(R.id.tvCallApps)
        val rowFilter: View = view.findViewById(R.id.rowFilter)
        val filtersBlock: View = view.findViewById(R.id.filtersBlock)
        val tvPattern: TextView = view.findViewById(R.id.tvPattern)
        val patternView: PatternView = view.findViewById(R.id.patternView)
        val patternRow: View = view.findViewById(R.id.patternRow)
        val chipGroup: ChipGroup = view.findViewById(R.id.chipGroup)
        val switchEnabled: MaterialSwitch = view.findViewById(R.id.switchEnabled)
        val btnTest: View = view.findViewById(R.id.btnTest)
        val card = view as com.google.android.material.card.MaterialCardView
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_flash_config, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val config = configs[position]
        holder.ivIcon.setImageDrawable(leadingIcon(holder.itemView, config))
        // Who first, then in which apps.
        holder.tvName.text = title(holder.itemView.context, config)
        bindApps(holder.rowMsgApps, holder.msgAppIcons, holder.tvMsgApps, config.apps)
        bindApps(holder.rowCallApps, holder.callAppIcons, holder.tvCallApps, config.callApps)
        val strong = MaterialColors.getColor(holder.itemView, com.google.android.material.R.attr.colorOnSurface)
        val words = FlashConfig.splitNames(config.filterText)
        holder.tvFilter.text = words.joinToString(holder.itemView.context.getString(R.string.or_joiner)) { "“$it”" }
        holder.tvFilter.setTextColor(strong)
        holder.rowFilter.visibility = if (words.isEmpty()) View.GONE else View.VISIBLE
        holder.filtersBlock.visibility = if (words.isEmpty()) View.GONE else View.VISIBLE

        holder.patternRow.visibility = if (config.usesPattern) View.VISIBLE else View.GONE
        // Close the gaps left by hidden rows.
        val d = holder.itemView.resources.displayMetrics.density
        val hasFilters = words.isNotEmpty()
        (holder.details.layoutParams as ViewGroup.MarginLayoutParams).topMargin = ((if (hasFilters) 12 else 8) * d).toInt()
        (holder.chipGroup.layoutParams as ViewGroup.MarginLayoutParams).topMargin = ((if (config.usesPattern) 10 else 0) * d).toInt()
        holder.tvPattern.text = PatternPresets.nameFor(holder.itemView.context, config.pattern)
        val timings = PatternPresets.parse(config.pattern)
        holder.patternView.apply {
            this.timings = timings
            scaleMs = maxOf(PatternPresets.maxTotalMs, timings.sum())
            color = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary)
        }

        val ctx = holder.itemView.context
        holder.chipGroup.removeAllViews()
        fun chip(text: String, icon: Int) = holder.chipGroup.addView(makeChip(holder.chipGroup, text, icon))
        // No output at all: the alert only logs its messages.
        if (!config.useFlash && !config.useVibration && !config.useSound && !config.readMessage && !config.lightScreen)
            chip(ctx.getString(R.string.chip_silent), R.drawable.ic_history)
        if (config.useFlash) chip(ctx.getString(R.string.flash), R.drawable.ic_flash)
        if (config.useVibration) chip(ctx.getString(R.string.chip_vibrate), R.drawable.ic_vibration)
        if (config.useSound) chip(
            if (config.speakName) ctx.getString(R.string.chip_speak_name)
            else if (config.soundUri.isEmpty()) ctx.getString(R.string.chip_beep, config.toneHz) else soundTitle(ctx, config.soundUri),
            R.drawable.ic_volume
        )
        if (config.readMessage && config.apps.isNotEmpty()) chip(ctx.getString(R.string.chip_read_message), R.drawable.ic_voice)
        if (config.lightScreen && config.apps.isNotEmpty()) chip(ctx.getString(R.string.chip_light_screen), R.drawable.ic_light_screen)
        // Active hours only when limited; all day is the default and goes unsaid.
        if (!(config.startTime == "00:00" && config.endTime == "23:59"))
            chip("${config.startTime}–${config.endTime}", R.drawable.ic_schedule)
        if (config.repeatMinutes > 0) chip(if (config.repeatMinutes == 1) ctx.getString(R.string.chip_every_min) else ctx.getString(R.string.chip_every_n_min, config.repeatMinutes), R.drawable.ic_repeat)

        setDimmed(holder, !config.isEnabled)

        // Remove listener before setting state to avoid triggering onToggle
        holder.switchEnabled.setOnCheckedChangeListener(null)
        holder.switchEnabled.isChecked = config.isEnabled
        holder.switchEnabled.setOnCheckedChangeListener { _, isChecked ->
            setDimmed(holder, !isChecked)
            onToggle(config, isChecked)
        }

        holder.itemView.setOnClickListener {
            if (selected.isEmpty()) onClick(config) else toggleSelection(holder, config)
        }
        holder.itemView.setOnLongClickListener { toggleSelection(holder, config); true }
        holder.btnTest.setOnClickListener { onTest(config) }
        applyFields(holder)
        if (fields.appIconsLine) bindAppIconsLine(holder, config)
        if (fields.summaryLine) bindSummaryLine(holder, config)
        bindSelection(holder, config)
        holder.itemView.alpha = if (paused) PAUSED_ALPHA else 1f
    }

    /** Hides what [fields] turns off (after binding, which may have shown it). */
    private fun applyFields(holder: ViewHolder) {
        fun hide(v: View, show: Boolean) { if (!show) v.visibility = View.GONE }
        hide(holder.rowMsgApps, fields.apps)
        hide(holder.rowCallApps, fields.apps)
        hide(holder.filtersBlock, fields.filter)
        holder.details.visibility = if (fields.details) View.VISIBLE else View.GONE
        holder.btnTest.visibility = if (fields.testButton) View.VISIBLE else View.GONE
        holder.rowAppIconsLine.visibility = if (fields.appIconsLine) View.VISIBLE else View.GONE
        holder.tvName.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, fields.titleSp)
        holder.rowSummaryLine.visibility = if (fields.summaryLine) View.VISIBLE else View.GONE
        val d = holder.itemView.resources.displayMetrics.density
        (holder.headerText.layoutParams as ViewGroup.MarginLayoutParams).marginStart =
            ((if (fields.icon) 16 else 0) * d).toInt()
    }

    private fun toggleSelection(holder: ViewHolder, config: FlashConfig) {
        if (!selected.remove(config.id)) selected.add(config.id)
        // Entering or leaving selection mode changes every card (switches, test buttons).
        if (selected.size <= 1) notifyDataSetChanged() else bindSelection(holder, config)
        onSelectionChanged(selected.size)
    }

    fun clearSelection() {
        if (selected.isEmpty()) return
        selected.clear()
        notifyDataSetChanged()
        onSelectionChanged(0)
    }

    /** Selected: a primary outline, and a check in place of the app icon. */
    private fun bindSelection(holder: ViewHolder, config: FlashConfig) {
        val isSelected = config.id in selected
        val card = holder.card
        // Without the icon the check still appears while selected.
        holder.ivIcon.visibility = if (fields.icon || isSelected) View.VISIBLE else View.GONE
        val d = card.resources.displayMetrics.density
        if (isSelected) {
            card.strokeColor = MaterialColors.getColor(card, androidx.appcompat.R.attr.colorPrimary)
            card.strokeWidth = (2 * d).toInt()
            holder.ivIcon.setImageResource(R.drawable.ic_check_circle)
            holder.ivIcon.imageTintList = ColorStateList.valueOf(card.strokeColor)
            holder.ivIcon.alpha = 1f
        } else {
            card.strokeWidth = 0
            holder.ivIcon.imageTintList = null
            holder.ivIcon.setImageDrawable(leadingIcon(holder.itemView, config))
        }
        // While selecting, taps select: the switch and test button are inactive.
        val idle = selected.isEmpty()
        holder.switchEnabled.isEnabled = idle
        holder.btnTest.isEnabled = idle
    }

    /** A person's initial; an "anyone" alert shows its (first) app instead. */
    private fun leadingIcon(view: View, config: FlashConfig): android.graphics.drawable.Drawable? {
        val who = config.nickname.ifEmpty { null } ?: config.senders.firstOrNull()
            ?: return (config.apps + config.callApps).firstOrNull()?.icon
        return LetterAvatar(who,
            MaterialColors.getColor(view, com.google.android.material.R.attr.colorPrimaryContainer),
            MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnPrimaryContainer))
    }

    /** Compact line: bell + message app icons, phone + call app icons; each half hidden if empty. */
    private fun bindAppIconsLine(holder: ViewHolder, config: FlashConfig) {
        fun fill(group: View, icons: android.widget.LinearLayout, apps: List<AlertApp>) {
            group.visibility = if (apps.isEmpty()) View.GONE else View.VISIBLE
            addIcons(icons, apps, MAX_LINE_ICONS)
        }
        fill(holder.lineMsgGroup, holder.lineMsgIcons, config.apps)
        fill(holder.lineCallGroup, holder.lineCallIcons, config.callApps)
        holder.rowAppIconsLine.contentDescription = (config.apps + config.callApps).joinToString(", ") { it.name }
    }

    /** Compact line: 🔍 words, icons of what the alert does, 🕒 hours (only if not all day). */
    private fun bindSummaryLine(holder: ViewHolder, config: FlashConfig) {
        val ctx = holder.itemView.context
        val words = FlashConfig.splitNames(config.filterText)
        holder.lineFilterGroup.visibility = if (words.isEmpty()) View.GONE else View.VISIBLE
        holder.lineFilterText.text = words.joinToString(", ")

        // Same icons as the full card's chips, with their names for screen readers.
        val outputs = mutableListOf<Pair<Int, String>>()
        if (config.useFlash) outputs += R.drawable.ic_flash to ctx.getString(R.string.flash)
        if (config.useVibration) outputs += R.drawable.ic_vibration to ctx.getString(R.string.chip_vibrate)
        if (config.useSound) outputs += when {
            config.speakName -> R.drawable.ic_voice to ctx.getString(R.string.chip_speak_name)
            config.soundUri.isNotEmpty() -> R.drawable.ic_music_note to soundTitle(ctx, config.soundUri)
            else -> R.drawable.ic_beep to ctx.getString(R.string.chip_beep, config.toneHz)
        }
        if (config.readMessage && config.apps.isNotEmpty()) outputs += R.drawable.ic_voice to ctx.getString(R.string.chip_read_message)
        if (config.lightScreen && config.apps.isNotEmpty()) outputs += R.drawable.ic_light_screen to ctx.getString(R.string.chip_light_screen)
        if (outputs.isEmpty()) outputs += R.drawable.ic_history to ctx.getString(R.string.chip_silent)
        holder.lineOutputIcons.removeAllViews()
        val d = ctx.resources.displayMetrics.density
        val tint = ColorStateList.valueOf(MaterialColors.getColor(holder.itemView, com.google.android.material.R.attr.colorOnSurfaceVariant))
        for ((icon, label) in outputs.distinctBy { it.first }) {
            holder.lineOutputIcons.addView(ImageView(ctx).apply {
                setImageResource(icon)
                imageTintList = tint
                contentDescription = label
                layoutParams = android.widget.LinearLayout.LayoutParams((16 * d).toInt(), (16 * d).toInt())
                    .apply { marginEnd = (6 * d).toInt() }
            })
        }

        val allDay = config.startTime == "00:00" && config.endTime == "23:59"
        holder.lineTimeGroup.visibility = if (allDay) View.GONE else View.VISIBLE
        holder.lineTimeText.text = "${config.startTime}–${config.endTime}"
    }

    private fun addIcons(icons: android.widget.LinearLayout, apps: List<AlertApp>, max: Int) {
        icons.removeAllViews()
        val ctx = icons.context
        val d = ctx.resources.displayMetrics.density
        for (app in apps.take(max)) {
            icons.addView(ImageView(ctx).apply {
                setImageDrawable(app.icon)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                layoutParams = android.widget.LinearLayout.LayoutParams((16 * d).toInt(), (16 * d).toInt())
                    .apply { marginEnd = (4 * d).toInt() }
            })
        }
    }

    /** One row (messages or calls): up to [MAX_APP_ICONS] small icons and the names; hidden if none. */
    private fun bindApps(row: View, icons: android.widget.LinearLayout, names: TextView, apps: List<AlertApp>) {
        row.visibility = if (apps.isEmpty()) View.GONE else View.VISIBLE
        addIcons(icons, apps, MAX_APP_ICONS)
        names.text = apps.joinToString(", ") { it.name }
    }

    private val soundTitles = HashMap<String, String>()

    /** Display name of a notification tone (cached: the lookup reads media metadata). */
    private fun soundTitle(context: android.content.Context, uri: String): String = soundTitles.getOrPut(uri) {
        try {
            RingtoneManager.getRingtone(context, android.net.Uri.parse(uri))?.getTitle(context) ?: context.getString(R.string.sound_generic)
        } catch (e: Exception) { context.getString(R.string.sound_generic) }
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
        holder.filtersBlock.alpha = alpha
        holder.details.alpha = alpha
    }

    override fun getItemCount() = configs.size

    fun updateData(newConfigs: List<FlashConfig>) {
        configs = newConfigs
        selected.retainAll(newConfigs.map { it.id }.toSet())
        notifyDataSetChanged()
    }

    companion object {
        private const val PAUSED_ALPHA = 0.5f
        private const val MAX_APP_ICONS = 4
        private const val MAX_LINE_ICONS = 6

        /** The nickname, else who the alert is for ("Mom, Dad"), else "Anyone". */
        fun title(context: android.content.Context, config: FlashConfig): String =
            config.nickname.ifEmpty { config.senders.joinToString(", ").ifEmpty { context.getString(R.string.anyone) } }
    }
}
