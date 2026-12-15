package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Starred (favourite) audio tracks, kept on the device only (v7.0).
 *
 * Stored as a JSON list of [AudioTrack] in SharedPreferences, newest star first.
 * Compose UI can simply `collectAsState()` on [tracks] (or [starredTracks]) and call
 * [toggle] from a star button; [isStarred] is the quick check for a single row.
 * Call [load] once with any Context (e.g. when the audio sheet opens) so the flow is
 * populated and the context-less [toggle]/[remove] overloads have somewhere to save.
 */
object StarredAudioStore {
    private const val PREFS = "convo_starred_audio"
    private const val KEY = "tracks_json"
    private const val MAX = 500

    private val _tracks = MutableStateFlow<List<AudioTrack>>(emptyList())

    /** Starred tracks, newest first. */
    val tracks: StateFlow<List<AudioTrack>> = _tracks

    /** Alias of [tracks] for call sites that read better with the longer name. */
    val starredTracks: StateFlow<List<AudioTrack>> = _tracks

    @Volatile
    private var appContext: Context? = null

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Reads the saved list into [tracks] and remembers the app context. Safe to call repeatedly. */
    @Synchronized
    fun load(context: Context): List<AudioTrack> {
        appContext = context.applicationContext
        val list = runCatching {
            val arr = JSONArray(prefs(context).getString(KEY, "[]") ?: "[]")
            List(arr.length()) { i -> arr.optJSONObject(i) }.filterNotNull().mapNotNull { o ->
                val track = AudioTrack(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    artist = o.optString("artist"),
                    url = o.optString("url"),
                    artwork = o.optString("artwork"),
                    source = o.optString("source"),
                    durationSec = o.optInt("durationSec")
                )
                track.takeIf { it.url.isNotBlank() && (it.id.isNotBlank() || it.title.isNotBlank()) }
            }.distinctBy { keyOf(it) }
        }.getOrDefault(emptyList())
        _tracks.value = list
        return list
    }

    /** True when this track (matched by id, falling back to stream url) is starred. */
    fun isStarred(track: AudioTrack): Boolean = _tracks.value.any { keyOf(it) == keyOf(track) }

    fun isStarred(id: String): Boolean =
        id.isNotBlank() && _tracks.value.any { it.id == id || it.url == id }

    /**
     * Stars the track if it is not starred yet, un-stars it if it is.
     * Returns the new state: true = now starred, false = now un-starred (or invalid track).
     */
    @Synchronized
    fun toggle(context: Context, track: AudioTrack): Boolean {
        if (track.url.isBlank() || (track.id.isBlank() && track.title.isBlank())) return false
        appContext = context.applicationContext
        val current = _tracks.value.ifEmpty { load(context) }
        val starred = current.any { keyOf(it) == keyOf(track) }
        val next = if (starred) {
            current.filter { keyOf(it) != keyOf(track) }
        } else {
            (listOf(track) + current).take(MAX)
        }
        save(context, next)
        return !starred
    }

    /** Context-less [toggle]; needs [load] (or any context overload) to have run first. */
    fun toggle(track: AudioTrack): Boolean {
        val context = appContext ?: return isStarred(track)
        return toggle(context, track)
    }

    @Synchronized
    fun remove(context: Context, track: AudioTrack) {
        appContext = context.applicationContext
        save(context, _tracks.value.filter { keyOf(it) != keyOf(track) })
    }

    /** Context-less [remove]; needs [load] (or any context overload) to have run first. */
    fun remove(track: AudioTrack) {
        appContext?.let { remove(it, track) }
    }

    @Synchronized
    fun clear(context: Context) {
        appContext = context.applicationContext
        save(context, emptyList())
    }

    /** Identity of a track across catalogues: its prefixed id, else its stream address. */
    private fun keyOf(track: AudioTrack): String = track.id.ifBlank { track.url }

    @Synchronized
    private fun save(context: Context, list: List<AudioTrack>) {
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(
                JSONObject()
                    .put("id", t.id).put("title", t.title).put("artist", t.artist)
                    .put("url", t.url).put("artwork", t.artwork).put("source", t.source)
                    .put("durationSec", t.durationSec)
            )
        }
        runCatching { prefs(context).edit().putString(KEY, arr.toString()).apply() }
        _tracks.value = list
    }
}
