package com.kneadingcat.flash

import android.content.Context

/**
 * What each alert card in the list shows. The name and the on/off switch are always there.
 * Today one setting (compact list) turns all the optional parts off; each flag can become
 * its own setting later.
 */
data class CardFields(
    /** Letter avatar or app icon. */
    val icon: Boolean = true,
    /** Rows of message and call apps, with names. */
    val apps: Boolean = true,
    /** One line with only the icons: messages, then calls. */
    val appIconsLine: Boolean = false,
    /** "Only messages containing" words. */
    val filter: Boolean = true,
    /** One line: filter words, what the alert does as icons, and hours if limited. */
    val summaryLine: Boolean = false,
    /** Pattern and the output / hours / repeat chips. */
    val details: Boolean = true,
    /** The play (test) button. */
    val testButton: Boolean = true,
    /** Size of the name (apodo), in sp. */
    val titleSp: Float = 16f
) {
    companion object {
        val FULL = CardFields()
        val COMPACT = CardFields(icon = false, apps = false, appIconsLine = true, filter = false, summaryLine = true, details = false, testButton = false,
            titleSp = 19f)

        fun from(context: Context) = if (AlertState.isCompactList(context)) COMPACT else FULL
    }
}
