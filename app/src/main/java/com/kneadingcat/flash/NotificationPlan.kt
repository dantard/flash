package com.kneadingcat.flash

/** A notification that was open: its app and the title, which is the sender or the group. */
data class OpenNotification(val pkg: String, val title: String)

/** The alert to create for one app: the senders it's for. */
data class AlertPlan(val pkg: String, val senders: List<String>)

object NotificationPlan {
    /** One alert per app, with the senders of its chosen notifications, in the order they were listed. */
    fun plan(chosen: List<OpenNotification>): List<AlertPlan> =
        chosen.map { it.copy(title = it.title.trim()) }
            .filter { it.title.isNotEmpty() }
            .distinct()
            .groupBy { it.pkg }
            .map { (pkg, items) ->
                AlertPlan(pkg, items.map { it.title }.distinctBy { FilterMatcher.normalize(it) })
            }
}
