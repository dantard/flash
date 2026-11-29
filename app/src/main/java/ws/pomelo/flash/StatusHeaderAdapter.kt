package ws.pomelo.flash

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

/** First row of the main list: the global on/off status card, plus the list label / empty state. */
class StatusHeaderAdapter(
    private val onToggle: (enabled: Boolean) -> Unit,
    private val onScreenOffOnly: (Boolean) -> Unit
) : RecyclerView.Adapter<StatusHeaderAdapter.VH>() {

    private var paused = false
    private var screenOffOnly = false
    private var appCount = 0
    private var activeCount = 0

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val card: MaterialCardView = view.findViewById(R.id.statusCard)
        val iconBg: View = view.findViewById(R.id.statusIconBg)
        val icon: ImageView = view.findViewById(R.id.statusIcon)
        val title: TextView = view.findViewById(R.id.statusTitle)
        val subtitle: TextView = view.findViewById(R.id.statusSubtitle)
        val switch: MaterialSwitch = view.findViewById(R.id.statusSwitch)
        val screenOff: MaterialSwitch = view.findViewById(R.id.swScreenOffOnly)
        val listLabel: View = view.findViewById(R.id.listLabel)
        val emptyState: View = view.findViewById(R.id.emptyState)
    }

    fun update(paused: Boolean, screenOffOnly: Boolean, appCount: Int, activeCount: Int) {
        this.paused = paused
        this.screenOffOnly = screenOffOnly
        this.appCount = appCount
        this.activeCount = activeCount
        notifyItemChanged(0)
    }

    override fun getItemCount() = 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_status_header, parent, false))

    override fun onBindViewHolder(h: VH, position: Int) {
        val v = h.itemView
        fun color(attr: Int) = MaterialColors.getColor(v, attr)

        val cardBg: Int; val onCard: Int; val circle: Int; val onCircle: Int
        if (paused) {
            cardBg = color(M.attr.colorSurfaceContainerHighest); onCard = color(M.attr.colorOnSurface)
            circle = color(M.attr.colorOutlineVariant); onCircle = color(M.attr.colorOnSurfaceVariant)
        } else {
            cardBg = color(M.attr.colorPrimaryContainer); onCard = color(M.attr.colorOnPrimaryContainer)
            circle = color(androidx.appcompat.R.attr.colorPrimary); onCircle = color(M.attr.colorOnPrimary)
        }
        h.card.setCardBackgroundColor(cardBg)
        h.iconBg.backgroundTintList = ColorStateList.valueOf(circle)
        h.icon.setImageResource(if (paused) R.drawable.ic_pause else R.drawable.ic_bolt)
        h.icon.imageTintList = ColorStateList.valueOf(onCircle)
        h.title.setTextColor(onCard)
        h.subtitle.setTextColor(onCard)
        h.subtitle.alpha = 0.8f

        h.title.text = if (paused) "Alerts paused" else "Alerts on"
        h.subtitle.text = when {
            paused -> "Nothing will flash, vibrate or beep"
            appCount == 0 -> "Add an app to get started"
            activeCount == 1 -> "Watching 1 app"
            else -> "Watching $activeCount of $appCount apps"
        }

        h.switch.setOnCheckedChangeListener(null)
        h.switch.isChecked = !paused
        h.switch.setOnCheckedChangeListener { _, checked -> onToggle(checked) }
        h.card.setOnClickListener { h.switch.toggle() }

        h.screenOff.setOnCheckedChangeListener(null)
        h.screenOff.isChecked = screenOffOnly
        h.screenOff.setOnCheckedChangeListener { _, checked ->
            screenOffOnly = checked
            onScreenOffOnly(checked)
        }

        h.listLabel.visibility = if (appCount > 0) View.VISIBLE else View.GONE
        h.emptyState.visibility = if (appCount == 0) View.VISIBLE else View.GONE
    }
}
