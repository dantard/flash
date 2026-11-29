package com.kneadingcat.flash

/**
 * Works out what is actually *new* in a notification.
 *
 * Chat apps (WhatsApp, Telegram...) keep one notification per conversation and re-post it with
 * all unread messages each time a message arrives. Matching filters against the whole thing makes
 * an old message trigger again, and comparing visible text treats two identical messages as one.
 *
 * - Messaging-style notifications: each message has a timestamp; only messages newer than the
 *   last one seen for that notification key are new. The first time a key is seen, only the
 *   latest message counts (older ones were already there).
 * - Other notifications: new when the (text, post time) pair changes.
 */
class NewMessageTracker(private val maxKeys: Int = 500) {

    data class Message(val time: Long, val text: String, val sender: String = "")

    private val lastMessageTime = HashMap<String, Long>()
    private val lastFallbackId = HashMap<String, String>()

    /**
     * @param messages messages of a messaging-style notification (any order), may be empty
     * @param fallbackText text to use when there are no messages
     * @param fallbackId identity of the fallback content (e.g. text + post time)
     * @return the new text to match filters against, or null if nothing is new
     */
    fun newContent(key: String, messages: List<Message>, fallbackText: String, fallbackId: String): String? =
        newMessages(key, messages, fallbackText, fallbackId)?.joinToString(" ") { it.text }

    /** Like [newContent] but returns the new messages themselves (oldest first), with their senders. */
    fun newMessages(key: String, messages: List<Message>, fallbackText: String, fallbackId: String): List<Message>? {
        if (lastMessageTime.size > maxKeys) lastMessageTime.clear()
        if (lastFallbackId.size > maxKeys) lastFallbackId.clear()

        if (messages.isNotEmpty()) {
            val newest = messages.maxOf { it.time }
            val since = lastMessageTime[key]
            val fresh = if (since == null) messages.filter { it.time == newest }
                        else messages.filter { it.time > since }
            lastMessageTime[key] = maxOf(newest, since ?: Long.MIN_VALUE)
            if (fresh.isEmpty()) return null
            return fresh.sortedBy { it.time }
        }

        if (lastFallbackId[key] == fallbackId) return null
        lastFallbackId[key] = fallbackId
        return listOf(Message(0, fallbackText))
    }

    fun forget(key: String) {
        lastMessageTime.remove(key)
        lastFallbackId.remove(key)
    }
}
