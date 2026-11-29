package com.kneadingcat.flash

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Messages that triggered each alert config, newest first. Stored on the phone only, one small
 * JSON file per config, capped at [MAX_ENTRIES].
 */
object AlertHistory {

    data class Entry(val time: Long, val sender: String, val text: String)

    private const val MAX_ENTRIES = 200
    private val lock = Any()

    private fun file(context: Context, configId: String) =
        File(File(context.filesDir, "history").apply { mkdirs() }, "$configId.json")

    fun load(context: Context, configId: String): List<Entry> = synchronized(lock) {
        val f = file(context, configId)
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Entry(o.optLong("t"), o.optString("s"), o.optString("m"))
            }
        } catch (e: Exception) { emptyList() }
    }

    fun count(context: Context, configId: String) = load(context, configId).size

    /** Adds [entries] (in arrival order) on top of the history. */
    fun add(context: Context, configId: String, entries: List<Entry>) {
        if (entries.isEmpty()) return
        synchronized(lock) {
            val all = (entries.reversed() + load(context, configId)).take(MAX_ENTRIES)
            val arr = JSONArray()
            all.forEach { arr.put(JSONObject().put("t", it.time).put("s", it.sender).put("m", it.text)) }
            try { file(context, configId).writeText(arr.toString()) } catch (e: Exception) {}
        }
    }

    fun clear(context: Context, configId: String) {
        synchronized(lock) { file(context, configId).delete() }
    }
}
