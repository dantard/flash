package com.kneadingcat.flash

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.R as M
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch

/**
 * The global on/off status card, pinned above the list in [card], plus the first row of the
 * list: its label, or the empty state.
 */
class StatusHeaderAdapter(
    private val card: MaterialCardView,
    private val onToggle: (enabled: Boolean) -> Unit
) : RecyclerView.Adapter<StatusHeaderAdapter.VH>() {

    private var paused = false
    private var conditions = ""
    private var appCount = 0
    private var activeCount = 0

    private val iconBg: View = card.findViewById(R.id.statusIconBg)
    private val icon: ImageView = card.findViewById(R.id.statusIcon)
    private val title: TextView = card.findViewById(R.id.statusTitle)
    private val subtitle: TextView = card.findViewById(R.id.statusSubtitle)
    private val switch: MaterialSwitch = card.findViewById(R.id.statusSwitch)

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val listLabel: View = view.findViewById(R.id.listLabel)
        val emptyState: View = view.findViewById(R.id.emptyState)
    }

    fun update(paused: Boolean, conditions: String, appCount: Int, activeCount: Int) {
        this.paused = paused
        this.conditions = conditions
        this.appCount = appCount
        this.activeCount = activeCount
        bindCard()
        notifyItemChanged(0)
    }

    override fun getItemCount() = 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_status_header, parent, false))

    override fun onBindViewHolder(h: VH, position: Int) {
        h.listLabel.visibility = if (appCount > 0) View.VISIBLE else View.GONE
        h.emptyState.visibility = if (appCount == 0) View.VISIBLE else View.GONE
    }

    private fun bindCard() {
        val v = card
        fun color(attr: Int) = MaterialColors.getColor(v, attr)

        val cardBg: Int; val onCard: Int; val circle: Int; val onCircle: Int
        if (paused) {
            cardBg = color(M.attr.colorSurfaceContainerHighest); onCard = color(M.attr.colorOnSurface)
            circle = color(M.attr.colorOutlineVariant); onCircle = color(M.attr.colorOnSurfaceVariant)
        } else {
            cardBg = color(M.attr.colorPrimaryContainer); onCard = color(M.attr.colorOnPrimaryContainer)
            circle = color(androidx.appcompat.R.attr.colorPrimary); onCircle = color(M.attr.colorOnPrimary)
        }
        card.setCardBackgroundColor(cardBg)
        iconBg.backgroundTintList = ColorStateList.valueOf(circle)
        icon.setImageResource(if (paused) R.drawable.ic_pause else R.drawable.ic_bolt)
        icon.imageTintList = ColorStateList.valueOf(onCircle)
        title.setTextColor(onCard)
        subtitle.setTextColor(onCard)
        subtitle.alpha = 0.8f

        val ctx = v.context
        title.text = ctx.getString(if (paused) R.string.status_paused else R.string.status_on)
        subtitle.text = when {
            paused -> ctx.getString(R.string.status_tap_resume)
            appCount == 0 -> ctx.getString(R.string.status_add_first)
            activeCount == 1 -> ctx.getString(R.string.status_watching_one)
            else -> ctx.getString(R.string.status_watching, activeCount, appCount)
        } + if (!paused && conditions.isNotEmpty()) " · $conditions" else ""

        switch.setOnCheckedChangeListener(null)
        switch.isChecked = !paused
        switch.setOnCheckedChangeListener { _, checked -> onToggle(checked) }
        card.setOnClickListener { switch.toggle() }
    }
}
