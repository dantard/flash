package com.kneadingcat.flash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.kneadingcat.flash.NewMessageTracker.Message

class NewMessageTrackerTest {

    private val key = "0|com.whatsapp|1|chat|10001"

    @Test
    fun sameTextTwiceIsTwoNewMessages() {
        val t = NewMessageTracker()
        val m1 = Message(1000, "hhh")
        val m2 = Message(2000, "hhh")
        assertEquals("hhh", t.newContent(key, listOf(m1), "hhh", "a"))
        assertEquals("hhh", t.newContent(key, listOf(m1, m2), "hhh", "a"))
    }

    @Test
    fun oldMessagesDoNotMatchAgain() {
        val t = NewMessageTracker()
        val h1 = Message(1000, "hhh")
        val h2 = Message(2000, "hhh")
        val x = Message(3000, "xxx")
        t.newContent(key, listOf(h1), "", "")
        t.newContent(key, listOf(h1, h2), "", "")
        // Notification now holds hhh, hhh, xxx: only xxx is new
        assertEquals("xxx", t.newContent(key, listOf(h1, h2, x), "", ""))
    }

    @Test
    fun repostWithoutNewMessageIsIgnored() {
        val t = NewMessageTracker()
        val msgs = listOf(Message(1000, "hello"))
        t.newContent(key, msgs, "", "")
        assertNull(t.newContent(key, msgs, "", ""))
    }

    @Test
    fun firstSightingOnlyCountsLatestMessage() {
        val t = NewMessageTracker()
        val msgs = listOf(Message(1000, "hhh"), Message(2000, "xxx"))
        assertEquals("xxx", t.newContent(key, msgs, "", ""))
    }

    @Test
    fun severalNewMessagesAtOnceAreAllIncluded() {
        val t = NewMessageTracker()
        t.newContent(key, listOf(Message(1000, "a")), "", "")
        val result = t.newContent(key, listOf(Message(1000, "a"), Message(3000, "c"), Message(2000, "b")), "", "")
        assertEquals("b c", result)
    }

    @Test
    fun forgetStartsOver() {
        val t = NewMessageTracker()
        val msgs = listOf(Message(1000, "hhh"))
        t.newContent(key, msgs, "", "")
        t.forget(key)
        assertEquals("hhh", t.newContent(key, msgs, "", ""))
    }

    @Test
    fun newMessagesKeepSenders() {
        val t = NewMessageTracker()
        t.newMessages(key, listOf(Message(1000, "a", "Ana")), "", "")
        val fresh = t.newMessages(key, listOf(Message(1000, "a", "Ana"), Message(2000, "b", "Luis")), "", "")
        assertEquals(listOf("Luis"), fresh?.map { it.sender })
    }

    @Test
    fun fallbackUsesIdentity() {
        val t = NewMessageTracker()
        assertEquals("hi", t.newContent(key, emptyList(), "hi", "hi|100"))
        assertNull(t.newContent(key, emptyList(), "hi", "hi|100"))
        // same text, new post time: a new message
        assertEquals("hi", t.newContent(key, emptyList(), "hi", "hi|200"))
    }
}
