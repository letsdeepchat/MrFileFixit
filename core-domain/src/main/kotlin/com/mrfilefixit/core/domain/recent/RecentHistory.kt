package com.mrfilefixit.core.domain.recent

import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** The result of adding an entry: the new list (newest first) and the entries whose private copies must go. */
data class HistoryUpdate(val entries: List<RecentEntry>, val evicted: List<RecentEntry>)

/** Pure rules for the Recent Changes list, kept apart from storage so they are unit tested. */
object RecentHistory {
    /**
     * Puts [entry] first. An older entry for the same job output ([RecentEntry.sourceKey]) is replaced, keeping where
     * it was saved when the new action is a share. Then the list is cut to [maxEntries], and private copies are
     * dropped oldest-first while they add up to more than [maxCachedBytes] (the entries stay, without a copy).
     */
    fun add(
        current: List<RecentEntry>,
        entry: RecentEntry,
        maxEntries: Int = RecentPolicy.MAX_ENTRIES,
        maxCachedBytes: Long = RecentPolicy.MAX_CACHED_BYTES,
    ): HistoryUpdate {
        val previous = current.firstOrNull { entry.sourceKey.isNotEmpty() && it.sourceKey == entry.sourceKey }
        val merged = if (previous != null && entry.savedUri == null) {
            entry.copy(savedUri = previous.savedUri, folderLabel = previous.folderLabel)
        } else {
            entry
        }
        val others = current.filter { it !== previous }
        val evicted = mutableListOf<RecentEntry>()
        // The replaced entry's private copy is stored under its own id, so it always goes.
        if (previous != null) evicted += previous
        val all = listOf(merged) + others
        evicted += all.drop(maxEntries)
        val kept = all.take(maxEntries).toMutableList()
        var bytes = 0L
        for (i in kept.indices) {
            val e = kept[i]
            if (e.cachedName == null) continue
            bytes += e.sizeBytes
            if (bytes > maxCachedBytes) {
                evicted += e
                kept[i] = e.copy(cachedName = null)
                bytes -= e.sizeBytes
            }
        }
        return HistoryUpdate(kept, evicted)
    }
}

/** JSON form of the Recent Changes index stored on the phone. Unreadable text gives an empty list, never an error. */
object RecentJson {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val serializer = ListSerializer(RecentEntry.serializer())

    fun encode(entries: List<RecentEntry>): String = json.encodeToString(serializer, entries)

    fun decode(text: String): List<RecentEntry> = try {
        json.decodeFromString(serializer, text)
    } catch (_: SerializationException) {
        emptyList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }
}
