package com.example.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Cache-first store for audio-library result lists (v7.2).
 *
 * The picker used to hit the network on every open and every tab flip, so it
 * showed a spinner each time. Now every result list (trending per catalogue,
 * the mixed "All" list, and each search query) is kept in memory and in one
 * small JSON file in internal storage:
 *
 *  - reopening shows the cached list instantly (no skeleton), then a silent
 *    background refresh replaces it when fresh results arrive;
 *  - offline, the cached list simply stays on screen;
 *  - a list refreshed in the last [FRESH_MS] is served without a refresh, so
 *    flipping tabs or reopening the sheet does not hammer the catalogues.
 *
 * Caps keep it tiny on a HOT 40-class phone: at most [MAX_ENTRIES] lists,
 * at most [MAX_BYTES] on disk, entries older than [MAX_AGE_MS] are dropped,
 * and the oldest lists go first when a cap is hit. Only track metadata
 * (title/artist/stream address) is stored — never audio bytes, never keys.
 */
object AudioCache {
    /** A cached list younger than this is shown as-is, no background refresh. */
    const val FRESH_MS = 5 * 60 * 1000L
    private const val MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000L
    private const val MAX_ENTRIES = 80
    private const val MAX_BYTES = 1_500_000
    private const val MAX_TRACKS_PER_ENTRY = 120
    private const val FILE_NAME = "audio_library_cache.json"

    data class Entry(val tracks: List<AudioTrack>, val savedAtMs: Long) {
        fun ageMs(nowMs: Long = System.currentTimeMillis()): Long = (nowMs - savedAtMs).coerceAtLeast(0)
        fun isFresh(nowMs: Long = System.currentTimeMillis()): Boolean = ageMs(nowMs) < FRESH_MS
    }

    private val lock = Any()
    // Access-ordered so eviction drops the least recently used lists first.
    private val memory = object : LinkedHashMap<String, Entry>(32, 0.75f, true) {}
    @Volatile private var loadedFromDisk = false

    /**
     * Stable cache key for one picker view. [sourcesFingerprint] is the enabled
     * catalogue list, so toggling a catalogue in admin does not serve a stale
     * mix; the query is normalised so "Bangla  Song" and "bangla song" share.
     */
    fun key(source: String, query: String, sourcesFingerprint: String): String {
        val q = query.trim().lowercase().replace(Regex("\\s+"), " ")
        return "$source|$sourcesFingerprint|$q"
    }

    /** Cached list for [key], or null. Memory first, then the disk file (loaded once). */
    suspend fun get(context: Context, key: String): Entry? = withContext(Dispatchers.IO) {
        synchronized(lock) { memory[key] }?.let { return@withContext it }
        ensureLoaded(context)
        synchronized(lock) { memory[key] }
    }

    /** Stores [tracks] under [key] in memory and on disk (pruned to the caps). */
    suspend fun put(context: Context, key: String, tracks: List<AudioTrack>) {
        if (tracks.isEmpty()) return
        val entry = Entry(tracks.take(MAX_TRACKS_PER_ENTRY), System.currentTimeMillis())
        withContext(Dispatchers.IO) {
            ensureLoaded(context)
            synchronized(lock) {
                memory[key] = entry
                pruneLocked()
            }
            persist(context)
        }
    }

    /** Drops every cached list (admin "clear cache"). Starred tracks are separate and untouched. */
    suspend fun clear(context: Context) = withContext(Dispatchers.IO) {
        synchronized(lock) { memory.clear() }
        loadedFromDisk = true
        runCatching { File(context.filesDir, FILE_NAME).delete() }
        Unit
    }

    /** Number of cached lists + approximate disk size, for the admin page. */
    suspend fun stats(context: Context): Pair<Int, Long> = withContext(Dispatchers.IO) {
        ensureLoaded(context)
        val count = synchronized(lock) { memory.size }
        count to runCatching { File(context.filesDir, FILE_NAME).length() }.getOrDefault(0L)
    }

    private fun ensureLoaded(context: Context) {
        if (loadedFromDisk) return
        synchronized(lock) {
            if (loadedFromDisk) return
            loadedFromDisk = true
            val file = File(context.filesDir, FILE_NAME)
            val text = runCatching { if (file.exists() && file.length() <= MAX_BYTES * 2L) file.readText() else "" }
                .getOrDefault("")
            if (text.isBlank()) return
            val root = runCatching { JSONObject(text) }.getOrNull() ?: return
            val now = System.currentTimeMillis()
            val entries = root.optJSONArray("entries") ?: return
            for (i in 0 until entries.length()) {
                val e = entries.optJSONObject(i) ?: continue
                val k = e.optString("key")
                val savedAt = e.optLong("savedAt")
                if (k.isBlank() || now - savedAt > MAX_AGE_MS) continue
                val arr = e.optJSONArray("tracks") ?: continue
                val tracks = List(arr.length()) { j -> trackFromJson(arr.optJSONObject(j)) }.filterNotNull()
                if (tracks.isNotEmpty()) memory[k] = Entry(tracks, savedAt)
            }
            pruneLocked()
        }
    }

    /** Caller holds [lock]. Drops expired, then least-recently-used, until inside the caps. */
    private fun pruneLocked() {
        val now = System.currentTimeMillis()
        val expired = memory.entries.filter { now - it.value.savedAtMs > MAX_AGE_MS }.map { it.key }
        expired.forEach { memory.remove(it) }
        while (memory.size > MAX_ENTRIES) {
            val eldest = memory.keys.firstOrNull() ?: break
            memory.remove(eldest)
        }
    }

    private fun persist(context: Context) {
        // Serialise a snapshot under the lock, write outside it.
        val snapshot = synchronized(lock) { memory.entries.map { it.key to it.value } }
        var json = encode(snapshot)
        // Byte cap: shed oldest lists until the file fits (metadata is small,
        // so this only bites after many distinct searches).
        var trimmed = snapshot
        while (json.length > MAX_BYTES && trimmed.size > 1) {
            trimmed = trimmed.drop(1)
            json = encode(trimmed)
        }
        if (trimmed.size != snapshot.size) {
            synchronized(lock) {
                val keep = trimmed.map { it.first }.toSet()
                memory.keys.retainAll(keep)
            }
        }
        runCatching {
            val file = File(context.filesDir, FILE_NAME)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(json)
            if (!tmp.renameTo(file)) {
                file.writeText(json)
                tmp.delete()
            }
        }
    }

    private fun encode(entries: List<Pair<String, Entry>>): String {
        val arr = JSONArray()
        entries.forEach { (k, entry) ->
            val tracks = JSONArray()
            entry.tracks.forEach { t ->
                tracks.put(
                    JSONObject()
                        .put("id", t.id).put("title", t.title).put("artist", t.artist)
                        .put("url", t.url).put("artwork", t.artwork).put("source", t.source)
                        .put("durationSec", t.durationSec)
                )
            }
            arr.put(JSONObject().put("key", k).put("savedAt", entry.savedAtMs).put("tracks", tracks))
        }
        return JSONObject().put("v", 1).put("entries", arr).toString()
    }

    private fun trackFromJson(o: JSONObject?): AudioTrack? {
        if (o == null) return null
        val track = AudioTrack(
            id = o.optString("id"), title = o.optString("title"), artist = o.optString("artist"),
            url = o.optString("url"), artwork = o.optString("artwork"), source = o.optString("source"),
            durationSec = o.optInt("durationSec")
        )
        return track.takeIf { it.id.isNotBlank() && it.title.isNotBlank() && it.url.startsWith("http") }
    }
}
