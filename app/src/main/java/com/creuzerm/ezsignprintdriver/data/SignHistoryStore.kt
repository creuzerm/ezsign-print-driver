package com.creuzerm.ezsignprintdriver.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

data class SignHistoryEntry(
    val id: String,
    val title: String,
    val summary: String,
    val timestampMs: Long,
    val pinned: Boolean,
    val modelId: String,
    val canvasIsPortrait: Boolean,
    val logicalWidth: Int,
    val logicalHeight: Int
)

class SignHistoryStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("ezsign_history", Context.MODE_PRIVATE)
    private val dir = File(context.filesDir, "ezsign_history").apply { mkdirs() }

    fun loadAll(): List<SignHistoryEntry> {
        val raw = prefs.getString("entries_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        SignHistoryEntry(
                            id = o.getString("id"),
                            title = o.getString("title"),
                            summary = o.getString("summary"),
                            timestampMs = o.getLong("timestampMs"),
                            pinned = o.optBoolean("pinned", false),
                            modelId = o.getString("modelId"),
                            canvasIsPortrait = o.getBoolean("canvasIsPortrait"),
                            logicalWidth = o.getInt("logicalWidth"),
                            logicalHeight = o.getInt("logicalHeight")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun record(
        entry: SignHistoryEntry,
        previewBitmap: Bitmap,
        logicalIndices: ByteArray
    ): List<SignHistoryEntry> {
        val thumbFile = File(dir, "${entry.id}.png")
        val binFile = File(dir, "${entry.id}.bin")

        runCatching {
            FileOutputStream(thumbFile).use { fos ->
                previewBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            binFile.writeBytes(logicalIndices)
        }

        val existing = loadAll().filterNot { it.id == entry.id }
        val combined = listOf(entry) + existing
        // Keep pinned + up to 20 unpinned recent entries
        val pinned = combined.filter { it.pinned }
        val unpinned = combined.filterNot { it.pinned }.take(20)
        val trimmed = (pinned + unpinned).sortedWith(compareByDescending<SignHistoryEntry> { it.pinned }.thenByDescending { it.timestampMs })

        // Clean up evicted files
        val keepIds = trimmed.map { it.id }.toSet()
        existing.filter { it.id !in keepIds }.forEach { evicted ->
            File(dir, "${evicted.id}.png").delete()
            File(dir, "${evicted.id}.bin").delete()
        }

        save(trimmed)
        return trimmed
    }

    fun togglePin(id: String): List<SignHistoryEntry> {
        val updated = loadAll().map {
            if (it.id == id) it.copy(pinned = !it.pinned) else it
        }.sortedWith(compareByDescending<SignHistoryEntry> { it.pinned }.thenByDescending { it.timestampMs })
        save(updated)
        return updated
    }

    fun delete(id: String): List<SignHistoryEntry> {
        File(dir, "$id.png").delete()
        File(dir, "$id.bin").delete()
        val updated = loadAll().filterNot { it.id == id }
        save(updated)
        return updated
    }

    fun loadIndices(id: String): ByteArray? {
        val file = File(dir, "$id.bin")
        return if (file.exists()) runCatching { file.readBytes() }.getOrNull() else null
    }

    fun loadThumbnail(id: String): Bitmap? {
        val file = File(dir, "$id.png")
        return if (file.exists()) runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() else null
    }

    private fun save(entries: List<SignHistoryEntry>) {
        val arr = JSONArray()
        for (e in entries) {
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("title", e.title)
                    put("summary", e.summary)
                    put("timestampMs", e.timestampMs)
                    put("pinned", e.pinned)
                    put("modelId", e.modelId)
                    put("canvasIsPortrait", e.canvasIsPortrait)
                    put("logicalWidth", e.logicalWidth)
                    put("logicalHeight", e.logicalHeight)
                }
            )
        }
        prefs.edit().putString("entries_json", arr.toString()).apply()
    }
}
