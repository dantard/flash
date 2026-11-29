package com.kneadingcat.flash

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.android.billingclient.api.ProductDetails
import com.google.android.material.button.MaterialButton
import java.util.Calendar

class AboutActivity : AppCompatActivity() {

    private lateinit var donations: DonationManager
    private lateinit var tipButtons: LinearLayout
    private lateinit var tvStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_about)

        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        toolbar.setNavigationOnClickListener { finish() }
        val appBar = findViewById<View>(R.id.appBarLayout)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.about_root)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(bottom = bars.bottom)
            appBar.updatePadding(top = bars.top)
            insets
        }

        findViewById<TextView>(R.id.tvVersion).text = getString(R.string.about_version, versionName())
        findViewById<TextView>(R.id.tvCopyright).text =
            getString(R.string.about_copyright, Calendar.getInstance().get(Calendar.YEAR))

        linkRow(R.id.rowWebsite, R.drawable.ic_language, getString(R.string.about_website), WEBSITE.removePrefix("https://"), WEBSITE)
        linkRow(R.id.rowSource, R.drawable.ic_code, getString(R.string.about_source), getString(R.string.about_source_sum), SOURCE)
        linkRow(R.id.rowPrivacy, R.drawable.ic_shield, getString(R.string.about_privacy), getString(R.string.about_privacy_sum), null)

        tipButtons = findViewById(R.id.tipButtons)
        tvStatus = findViewById(R.id.tvSupportStatus)
        donations = DonationManager(this) { render(it) }
        donations.start()
    }

    override fun onDestroy() {
        donations.end()
        super.onDestroy()
    }

    private fun render(state: DonationManager.State) {
        when (state) {
            DonationManager.State.Loading -> status(getString(R.string.support_loading))
            DonationManager.State.Unavailable -> { tipButtons.removeAllViews(); status(getString(R.string.support_unavailable)) }
            DonationManager.State.Pending -> status(getString(R.string.support_pending))
            DonationManager.State.Thanks -> status(getString(R.string.support_thanks))
            is DonationManager.State.Ready -> { showTips(state.products); status(null) }
        }
    }

    private fun status(text: String?) {
        tvStatus.text = text ?: ""
        tvStatus.visibility = if (text == null) View.GONE else View.VISIBLE
    }

    private fun showTips(products: List<ProductDetails>) {
        tipButtons.removeAllViews()
        val labels = listOf(R.string.tip_small, R.string.tip_medium, R.string.tip_large)
        products.forEachIndexed { i, p ->
            val price = p.oneTimePurchaseOfferDetails?.formattedPrice ?: ""
            val label = getString(labels.getOrElse(i) { R.string.tip_large })
            val button = MaterialButton(this).apply {
                text = getString(R.string.tip_button, label, price)
                setOnClickListener { donations.donate(p) }
            }
            tipButtons.addView(button, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun linkRow(id: Int, icon: Int, title: String, summary: String, url: String?) {
        val row = findViewById<View>(id)
        row.findViewById<ImageView>(R.id.rowIcon).setImageResource(icon)
        row.findViewById<TextView>(R.id.rowTitle).text = title
        row.findViewById<TextView>(R.id.rowSummary).text = summary
        if (url != null) row.setOnClickListener {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
        } else {
            row.isClickable = false
            row.background = null
        }
    }

    private fun versionName(): String = try {
        val info = packageManager.getPackageInfo(packageName, 0)
        @Suppress("DEPRECATION")
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
        "${info.versionName} ($code)"
    } catch (e: Exception) { "?" }

    companion object {
        private const val WEBSITE = "https://kneadingcat.com"
        private const val SOURCE = "https://github.com/dantard/flash"
    }
}
