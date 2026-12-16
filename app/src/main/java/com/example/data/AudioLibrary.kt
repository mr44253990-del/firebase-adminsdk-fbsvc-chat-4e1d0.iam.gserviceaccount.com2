package com.example.data

import android.media.AudioAttributes
import android.media.MediaPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** One playable item from the audio library (a song preview, a full track or a radio station). */
data class AudioTrack(
    val id: String = "",
    val title: String = "",
    val artist: String = "",
    val url: String = "",
    val artwork: String = "",
    /** "audius" | "itunes" | "radio" | "deezer" | "openverse" | "jamendo" | "freesound" | "archive" | "wikimedia" | "fma" | "musopen" | "netlabels" */
    val source: String = "",
    val durationSec: Int = 0
)

/**
 * Audio library (v5.3, expanded v7.0). Free catalogues, switched on and configured by the admin:
 *  - Audius        — full tracks from independent artists (needs only an app name)
 *  - iTunes Search — 30-second previews of commercial songs (no key)
 *  - Radio Browser — live radio stations from around the world (no key)
 *  - Deezer        — 30-second previews (no key)   - Openverse — openly licensed audio (no key)
 *  - Jamendo / Freesound — full tracks / sounds, need the free key the admin enters
 *  - Internet Archive — Creative Commons audio, full files (no key, v7.0)
 *  - Wikimedia Commons — freely licensed audio files (no key, v7.0)
 *  - Free Music Archive — its CC catalogue as mirrored in the Internet Archive
 *    `freemusicarchive` collection (no key, v7.2; the FMA site API needs a key)
 *  - Musopen — public-domain / CC classical recordings held on the Internet
 *    Archive (no key, v7.2; musopen.org itself has no public API)
 *  - Netlabels — Creative Commons netlabel releases in the Internet Archive
 *    `netlabels` collection (no key, v7.2)
 * Checked and NOT added (v7.2): ccMixter's keyless JSON API works, but its
 * audio files answer 403 to direct requests, so tracks would not play;
 * Pixabay Music and Bensound have no official audio API to build on.
 * Bangla/Hindi first (v7.0): empty-query trending is biased to Bangla/Hindi per catalogue and
 * [searchAll] boosts Bangla/Hindi-looking tracks. Nothing is uploaded: a post or story only
 * stores the stream address and the track details.
 */
object AudioLibraryApi {
    // Tight timeouts (v7.2): one slow catalogue must not hold the whole list.
    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }
    private val radioHosts = listOf("https://de1.api.radio-browser.info", "https://nl1.api.radio-browser.info", "https://at1.api.radio-browser.info")

    private fun get(url: String): String? = runCatching {
        http.newCall(Request.Builder().url(url).header("User-Agent", "ConvoChat/7.0 (Android)").header("Accept", "application/json").build()).execute().use { response ->
            if (response.isSuccessful) response.body?.string() else null
        }
    }.getOrNull()

    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")

    suspend fun search(source: String, query: String, config: FlagshipConfig): List<AudioTrack> = withContext(Dispatchers.IO) {
        when (source) {
            "audius" -> audius(query.trim(), config)
            "itunes" -> itunes(query.trim(), config)
            "radio" -> radio(query.trim())
            "deezer" -> deezer(query.trim())
            "openverse" -> openverse(query.trim())
            "jamendo" -> jamendo(query.trim(), config)
            "freesound" -> freesound(query.trim(), config)
            "archive" -> archive(query.trim())
            "wikimedia" -> wikimedia(query.trim())
            "fma" -> archiveCollection("fma", "collection:freemusicarchive", query.trim())
            "musopen" -> archiveCollection(
                "musopen",
                "(creator:musopen OR subject:musopen OR title:musopen)",
                query.trim(),
                licenseClause = "(licenseurl:*creativecommons* OR licenseurl:*publicdomain*)"
            )
            "netlabels" -> archiveCollection("netlabels", "collection:netlabels", query.trim())
            else -> emptyList()
        }
    }

    /**
     * Every enabled catalogue at once, interleaved so each service gets its share of the list,
     * then re-ranked (stable) so Bangla/Hindi tracks and query matches float to the top (v7.0).
     * Mood/genre words are expanded to English tags for the tag-friendly catalogues only;
     * iTunes/Deezer/Radio keep the user's own words, where extra tags would narrow to nothing.
     */
    suspend fun searchAll(sources: List<String>, query: String, config: FlagshipConfig): List<AudioTrack> =
        searchAllProgressive(sources, query, config) { }

    /**
     * [searchAll] with progressive results (v7.2): every catalogue is fetched in
     * parallel with its own timeout, and [onProgress] receives the merged,
     * re-ranked list each time one more catalogue lands — fast catalogues paint
     * first instead of waiting for the slowest. The final list is returned.
     */
    suspend fun searchAllProgressive(
        sources: List<String>,
        query: String,
        config: FlagshipConfig,
        onProgress: (List<AudioTrack>) -> Unit
    ): List<AudioTrack> = kotlinx.coroutines.coroutineScope {
        val expanded = expandQuery(query)
        val landed = java.util.Collections.synchronizedList(ArrayList<List<AudioTrack>>())
        val jobs = sources.map { s ->
            async {
                val q = if (s in tagFriendlySources) expanded else query
                val list = kotlinx.coroutines.withTimeoutOrNull(PER_SOURCE_TIMEOUT_MS) {
                    // v7.3: never swallow CancellationException — a cancelled
                    // older search used to finish later and empty the list.
                    try { search(s, q, config) }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { emptyList() }
                }.orEmpty().take(12)
                if (list.isNotEmpty()) {
                    val snapshot = synchronized(landed) { landed.add(list); ArrayList(landed) }
                    runCatching { onProgress(mergeRanked(snapshot, query)) }
                }
                list
            }
        }
        val lists = jobs.map { it.await() }
        mergeRanked(lists, query)
    }

    /** Per-catalogue cap inside the mixed list; a slower catalogue is simply left out. */
    private const val PER_SOURCE_TIMEOUT_MS = 12_000L

    /** Interleave catalogues so each gets its share, dedupe, then Bangla/Hindi + match ranking. */
    private fun mergeRanked(lists: List<List<AudioTrack>>, query: String): List<AudioTrack> {
        val out = ArrayList<AudioTrack>()
        val longest = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until longest) lists.forEach { list -> list.getOrNull(i)?.let(out::add) }
        return out.distinctBy { it.id }.sortedByDescending { rankScore(it, query) }
    }

    /** Catalogues whose search understands mood/genre tags well enough for [expandQuery]. */
    private val tagFriendlySources = setOf("openverse", "jamendo", "freesound", "audius")

    /** Mood/genre words (English + Bengali) -> extra English tags appended to the query. */
    private val moodTags: List<Pair<List<String>, String>> = listOf(
        listOf("sad", "দুঃখ", "বিষণ্ণ", "কষ্টের") to "melancholic emotional",
        listOf("happy", "খুশি", "আনন্দ", "মজার") to "upbeat cheerful",
        listOf("romantic", "রোমান্টিক", "ভালোবাসা", "প্রেম") to "love romantic",
        listOf("party", "পার্টি", "নাচ") to "dance edm",
        listOf("lofi", "lo-fi", "লোফাই") to "chill beats",
        listOf("islamic", "ইসলামিক", "নাশিদ", "nasheed", "গজল") to "nasheed islamic",
        listOf("sufi", "সুফি") to "sufi devotional",
        listOf("rabindra", "রবীন্দ্র") to "rabindra sangeet bengali",
        listOf("nazrul", "নজরুল") to "nazrul geeti bengali",
        listOf("baul", "বাউল") to "baul bengali folk",
        listOf("folk", "লোকগান", "লোক") to "folk acoustic",
        listOf("workout", "gym", "জিম") to "energetic motivation",
        listOf("sleep", "ঘুম") to "ambient relaxing",
        listOf("study", "focus", "পড়া") to "instrumental ambient",
        listOf("rain", "বৃষ্টি") to "rain ambient",
        listOf("wedding", "বিয়ে", "বিয়ের") to "wedding celebration",
        listOf("birthday", "জন্মদিন") to "birthday celebration"
    )

    /** "sad গান" -> "sad গান melancholic emotional". Idempotent: tags already present are not repeated. */
    internal fun expandQuery(query: String): String {
        val q = query.trim()
        if (q.isBlank()) return q
        val lower = q.lowercase()
        val extra = moodTags.flatMap { (keys, tags) ->
            // English keys match whole words only ("sadhana" is not "sad"); Bengali keys match
            // as substrings so suffixed forms like দুঃখের / ভালোবাসার still hit.
            val hit = keys.any { key ->
                if (key.all { it.code < 128 }) Regex("\\b${Regex.escape(key)}\\b").containsMatchIn(lower)
                else lower.contains(key)
            }
            if (hit) tags.split(' ') else emptyList()
        }.filter { it !in lower }.distinct()
        return if (extra.isEmpty()) q else q + " " + extra.joinToString(" ")
    }

    private val bnHiKeywords = listOf(
        "bangla", "bengali", "hindi", "বাংলা", "হিন্দি",
        "bollywood", "rabindra", "nazrul", "baul", "coke studio bangla"
    )
    private val rankStopwords = setOf("song", "songs", "music", "gan", "gaan", "গান", "the", "and", "for")

    /** Bangla/Hindi priority + query-term match. Higher = earlier in [searchAll]. */
    private fun rankScore(track: AudioTrack, query: String): Int {
        val title = track.title.lowercase()
        val artist = track.artist.lowercase()
        var score = 0
        if (bnHiKeywords.any { it in title || it in artist }) score += 50
        // Bengali script (U+0980–U+09FF) / Devanagari (U+0900–U+097F) in the metadata.
        if (track.title.any { it in '\u0980'..'\u09FF' } || track.artist.any { it in '\u0980'..'\u09FF' }) score += 60
        if (track.title.any { it in '\u0900'..'\u097F' } || track.artist.any { it in '\u0900'..'\u097F' }) score += 50
        query.lowercase().split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 3 && it !in rankStopwords }.distinct()
            .forEach { term ->
                if (term in title) score += 30
                if (term in artist) score += 20
            }
        return score
    }

    /**
     * Deezer: 30-second previews of a very large commercial catalogue (no key).
     * Empty query = Bangla search interleaved with the global chart (Bangla/Hindi priority, v7.0);
     * "bangla gaan" is used because a bare "bangla" search returns mostly "Bangarang"/"Bangles".
     */
    private fun deezer(query: String): List<AudioTrack> {
        if (query.isBlank()) {
            val bangla = deezerTracks("https://api.deezer.com/search?q=${enc("bangla gaan")}&limit=30")
            val chart = deezerTracks("https://api.deezer.com/chart/0/tracks?limit=30")
            val out = ArrayList<AudioTrack>()
            for (i in 0 until maxOf(bangla.size, chart.size)) {
                bangla.getOrNull(i)?.let(out::add); chart.getOrNull(i)?.let(out::add)
            }
            return out.distinctBy { it.id }
        }
        return deezerTracks("https://api.deezer.com/search?q=${enc(query)}&limit=30")
    }

    private fun deezerTracks(url: String): List<AudioTrack> {
        val data = get(url)?.let { runCatching { JSONObject(it).optJSONArray("data") }.getOrNull() } ?: return emptyList()
        return List(data.length()) { i ->
            val t = data.getJSONObject(i)
            AudioTrack(
                id = "deezer_" + t.optLong("id"), title = t.optString("title"), artist = t.optJSONObject("artist")?.optString("name").orEmpty(),
                url = t.optString("preview"), artwork = t.optJSONObject("album")?.optString("cover_medium").orEmpty(), source = "deezer", durationSec = 30
            )
        }.filter { it.url.startsWith("http") && it.title.isNotBlank() }
    }

    /** Openverse: openly licensed music and sounds (Freesound, Jamendo, Wikimedia…), no key. */
    private fun openverse(query: String): List<AudioTrack> {
        val results = get("https://api.openverse.org/v1/audio/?q=${enc(expandQuery(query).ifBlank { "bangla music" })}&page_size=20")
            ?.let { runCatching { JSONObject(it).optJSONArray("results") }.getOrNull() } ?: return emptyList()
        return List(results.length()) { i ->
            val t = results.getJSONObject(i)
            AudioTrack(
                id = "openverse_" + t.optString("id"), title = t.optString("title"), artist = t.optString("creator"),
                url = t.optString("url"), artwork = t.optString("thumbnail").takeIf { it.startsWith("http") }.orEmpty(), source = "openverse",
                durationSec = (t.optLong("duration") / 1000L).toInt()
            )
        }.filter { it.url.startsWith("https://") && it.title.isNotBlank() }
    }

    /** Freesound: sound effects, loops and music clips. Needs the free API key the admin enters. */
    private fun freesound(query: String, config: FlagshipConfig): List<AudioTrack> {
        val key = config.audioFreesoundKey.trim()
        if (key.isBlank()) return emptyList()
        val results = get("https://freesound.org/apiv2/search/text/?query=${enc(query.ifBlank { "music loop" })}&fields=id,name,username,previews,duration,images&page_size=25&token=${enc(key)}")
            ?.let { runCatching { JSONObject(it).optJSONArray("results") }.getOrNull() } ?: return emptyList()
        return List(results.length()) { i ->
            val t = results.getJSONObject(i)
            AudioTrack(
                id = "freesound_" + t.optLong("id"), title = t.optString("name"), artist = t.optString("username"),
                url = t.optJSONObject("previews")?.optString("preview-hq-mp3").orEmpty(),
                artwork = t.optJSONObject("images")?.optString("waveform_m").orEmpty(), source = "freesound", durationSec = t.optDouble("duration", 0.0).toInt()
            )
        }.filter { it.url.startsWith("http") && it.title.isNotBlank() }
    }

    /** Jamendo: full tracks by independent artists. Needs the free client id the admin enters. */
    private fun jamendo(query: String, config: FlagshipConfig): List<AudioTrack> {
        val id = config.audioJamendoClientId.trim()
        if (id.isBlank()) return emptyList()
        // Empty query: Bangla-biased first, weekly-popularity chart as the fallback (v7.0).
        if (query.isBlank()) {
            val bangla = jamendoTracks(id, "&search=${enc("bangla")}")
            if (bangla.isNotEmpty()) return bangla
            return jamendoTracks(id, "&order=popularity_week")
        }
        return jamendoTracks(id, "&search=${enc(expandQuery(query))}")
    }

    private fun jamendoTracks(clientId: String, search: String): List<AudioTrack> {
        val results = get("https://api.jamendo.com/v3.0/tracks/?client_id=${enc(clientId)}&format=json&limit=30&audioformat=mp32$search")
            ?.let { runCatching { JSONObject(it).optJSONArray("results") }.getOrNull() } ?: return emptyList()
        return List(results.length()) { i ->
            val t = results.getJSONObject(i)
            AudioTrack(
                id = "jamendo_" + t.optString("id"), title = t.optString("name"), artist = t.optString("artist_name"),
                url = t.optString("audio"), artwork = t.optString("image"), source = "jamendo", durationSec = t.optInt("duration")
            )
        }.filter { it.url.startsWith("http") && it.title.isNotBlank() }
    }

    /** Audius: empty query = global trending (its catalogue has little Bangla/Hindi to bias to). */
    private fun audius(query: String, config: FlagshipConfig): List<AudioTrack> {
        val host = config.audioAudiusHost.trim().trimEnd('/').ifBlank { "https://discoveryprovider.audius.co" }
        val app = enc(config.audioAudiusAppName.ifBlank { "ConvoChat" })
        val url = if (query.isBlank()) "$host/v1/tracks/trending?app_name=$app&limit=30" else "$host/v1/tracks/search?query=${enc(query)}&app_name=$app&limit=30"
        val data = get(url)?.let { runCatching { JSONObject(it).optJSONArray("data") }.getOrNull() } ?: return emptyList()
        return List(data.length()) { i ->
            val t = data.getJSONObject(i)
            val id = t.optString("id")
            AudioTrack(
                id = "audius_$id", title = t.optString("title"), artist = t.optJSONObject("user")?.optString("name").orEmpty(),
                url = "$host/v1/tracks/$id/stream?app_name=$app",
                artwork = t.optJSONObject("artwork")?.let { a -> a.optString("150x150").ifBlank { a.optString("480x480") } }.orEmpty(),
                source = "audius", durationSec = t.optInt("duration")
            )
        }.filter { it.title.isNotBlank() && it.id != "audius_" }
    }

    private fun itunes(query: String, config: FlagshipConfig): List<AudioTrack> {
        val country = config.audioItunesCountry.trim().uppercase().takeIf { it.length == 2 } ?: "BD"
        // Empty query = Bangla trending (v7.0). Note: the BD storefront currently returns no
        // songs at all (verified 2026-12-15), so an empty result retries IN, then US.
        val term = query.ifBlank { "bangla song" }
        for (store in listOf(country, "IN", "US").distinct()) {
            val tracks = itunesTracks(term, store)
            if (tracks.isNotEmpty()) return tracks
        }
        return emptyList()
    }

    private fun itunesTracks(term: String, country: String): List<AudioTrack> {
        val results = get("https://itunes.apple.com/search?term=${enc(term)}&media=music&entity=song&limit=30&country=$country")
            ?.let { runCatching { JSONObject(it).optJSONArray("results") }.getOrNull() } ?: return emptyList()
        return List(results.length()) { i ->
            val t = results.getJSONObject(i)
            AudioTrack(
                id = "itunes_" + t.optLong("trackId"), title = t.optString("trackName"), artist = t.optString("artistName"),
                url = t.optString("previewUrl"), artwork = t.optString("artworkUrl100"), source = "itunes", durationSec = 30
            )
        }.filter { it.url.startsWith("http") && it.title.isNotBlank() }
    }

    /**
     * Internet Archive (v7.0, no key): Creative Commons audio only
     * (`mediatype:audio AND licenseurl:*creativecommons*` — verified against the live API;
     * a bare `licenseurl:creativecommons` matches nothing). Empty query = Bangla/Bengali/Hindi
     * trending, most-downloaded first. Each hit needs a second `metadata/{id}` call to find a
     * playable mp3/ogg file, so candidates are capped and resolved in parallel; failures and
     * items without a playable file are skipped. At most ~10 tracks are returned.
     */
    private suspend fun archive(query: String): List<AudioTrack> {
        val trending = query.isBlank()
        val terms = if (trending) {
            // Song/music-shaped only: a plain bangla/hindi search is topped by hours-long
            // lectures and recitations, not music (verified against the live API).
            "((title:(bangla OR bengali) AND (title:(song OR music OR gaan) OR subject:(music OR songs))) OR title:(hindi song))"
        } else {
            archiveSearchTerms(query) ?: return emptyList()
        }
        return archiveQuery("archive", terms, sortByDownloads = trending, rows = 20, take = 10)
    }

    /**
     * One named Internet Archive collection as its own catalogue (v7.2, no key):
     * Free Music Archive (`collection:freemusicarchive`, ~8k CC tracks), Musopen's
     * public-domain/CC classical recordings, and CC netlabel releases
     * (`collection:netlabels`). Same licence filter and playable-file resolution
     * as [archive]; empty query = most-downloaded in the collection. Fewer
     * candidates than [archive] because three of these run inside "All".
     */
    private suspend fun archiveCollection(
        source: String,
        collectionClause: String,
        query: String,
        licenseClause: String = "licenseurl:*creativecommons*"
    ): List<AudioTrack> {
        val terms = if (query.isBlank()) {
            collectionClause
        } else {
            val cleaned = archiveSearchTerms(query) ?: return emptyList()
            "$collectionClause AND $cleaned"
        }
        return archiveQuery(source, terms, sortByDownloads = query.isBlank(), rows = 14, take = 8, licenseClause = licenseClause)
    }

    /** User words as a Lucene group, syntax stripped (Bengali script kept); null when nothing usable remains. */
    private fun archiveSearchTerms(query: String): String? {
        val cleaned = query.replace(Regex("[+\\-!(){}\\[\\]^\"~*?:\\\\/]"), " ").trim()
        return if (cleaned.isBlank()) null else "($cleaned)"
    }

    /** Shared Archive advancedsearch + parallel playable-file resolution for [archive]/[archiveCollection]. */
    private suspend fun archiveQuery(
        source: String,
        terms: String,
        sortByDownloads: Boolean,
        rows: Int,
        take: Int,
        licenseClause: String = "licenseurl:*creativecommons*"
    ): List<AudioTrack> {
        val q = "$terms AND mediatype:audio AND $licenseClause"
        val sort = if (sortByDownloads) "&sort%5B%5D=${enc("downloads desc")}" else ""
        val url = "https://archive.org/advancedsearch.php?q=${enc(q)}" +
            "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator&fl%5B%5D=downloads" +
            "$sort&rows=$rows&page=1&output=json"
        val docs = get(url)?.let {
            runCatching { JSONObject(it).optJSONObject("response")?.optJSONArray("docs") }.getOrNull()
        } ?: return emptyList()
        val candidates = List(docs.length()) { i -> docs.optJSONObject(i) }.filterNotNull()
            .filter { it.optString("identifier").isNotBlank() }
        return kotlinx.coroutines.coroutineScope {
            // v7.3: resolve only a few more candidates than we keep — four
            // archive.org catalogues each firing 14-20 metadata calls at once
            // saturated the IO pool and rate-limited every source to empty.
            candidates.take(take + 4).map { doc ->
                async {
                    try { archiveTrack(doc, source) }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { null }
                }
            }.map { it.await() }.filterNotNull().take(take)
        }
    }

    /** One Archive item -> playable track, or null when it has no mp3/ogg file. */
    private fun archiveTrack(doc: JSONObject, source: String): AudioTrack? {
        val identifier = doc.optString("identifier")
        val files = get("https://archive.org/metadata/${enc(identifier)}")
            ?.let { runCatching { JSONObject(it).optJSONArray("files") }.getOrNull() } ?: return null
        val names = List(files.length()) { i -> files.optJSONObject(i) }.filterNotNull()
            .map { it.optString("name") to it }
            .filter { (name, _) -> name.isNotBlank() }
        // Prefer mp3 (best MediaPlayer support), then ogg/oga; first file by name within a type.
        val picked = names.filter { it.first.lowercase().endsWith(".mp3") }.minByOrNull { it.first.lowercase() }
            ?: names.filter { it.first.lowercase().let { n -> n.endsWith(".ogg") || n.endsWith(".oga") } }
                .minByOrNull { it.first.lowercase() }
            ?: return null
        val (fileName, file) = picked
        fun textField(key: String): String = when (val v = doc.opt(key)) {
            is JSONArray -> List(v.length()) { v.optString(it) }.filter { it.isNotBlank() }.joinToString(", ")
            else -> doc.optString(key)
        }
        return AudioTrack(
            id = "${source}_$identifier",
            title = textField("title").ifBlank { identifier.replace('_', ' ') },
            artist = textField("creator").ifBlank {
                when (source) {
                    "fma" -> "Free Music Archive"
                    "musopen" -> "Musopen"
                    "netlabels" -> "Netlabels"
                    else -> "Internet Archive"
                }
            },
            url = "https://archive.org/download/${android.net.Uri.encode(identifier)}/" +
                android.net.Uri.encode(fileName, "/"),
            artwork = "https://archive.org/services/img/${android.net.Uri.encode(identifier)}",
            source = source,
            durationSec = parseArchiveLength(file.optString("length"))
        )
    }

    /** Archive file length is seconds ("57.85") or "m:ss" / "h:mm:ss" depending on the item. */
    private fun parseArchiveLength(raw: String): Int {
        val value = raw.trim()
        if (value.isBlank()) return 0
        value.toDoubleOrNull()?.let { return it.toInt() }
        val parts = value.split(':').map { it.trim().toIntOrNull() ?: return 0 }
        return parts.fold(0) { acc, part -> acc * 60 + part }
    }

    /**
     * Wikimedia Commons (v7.0, no key): freely licensed audio files via the MediaWiki API
     * generator search. Empty query = "bangla song". Only audio mimes are kept — note .oga/.opus
     * report as `application/ogg`, so that counts as audio; MIDI is dropped (MediaPlayer cannot
     * play it) and sub-10-second pronunciation clips are skipped. `utm_*` tracking parameters
     * Commons appends to file URLs are stripped so stored links stay clean and stable.
     */
    private fun wikimedia(query: String): List<AudioTrack> {
        val term = query.ifBlank { "bangla song" }
        val url = "https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2" +
            "&generator=search&gsrsearch=${enc("filetype:audio $term")}&gsrnamespace=6&gsrlimit=25" +
            "&prop=imageinfo&iiprop=${enc("url|mime|size")}&iiurlwidth=200"
        val pages = get(url)?.let {
            runCatching { JSONObject(it).optJSONObject("query")?.optJSONArray("pages") }.getOrNull()
        } ?: return emptyList()
        return List(pages.length()) { i -> pages.optJSONObject(i) }.filterNotNull()
            .sortedBy { it.optInt("index", Int.MAX_VALUE) }
            .mapNotNull { page ->
                val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: return@mapNotNull null
                val mime = info.optString("mime").lowercase()
                val isAudio = (mime.startsWith("audio/") && mime != "audio/midi") || mime == "application/ogg"
                val duration = info.optDouble("duration", 0.0)
                val fileUrl = stripUtm(info.optString("url"))
                if (!isAudio || !fileUrl.startsWith("https://")) return@mapNotNull null
                if (duration > 0.0 && duration < 10.0) return@mapNotNull null
                val thumb = stripUtm(info.optString("thumburl"))
                AudioTrack(
                    id = "wikimedia_" + page.optLong("pageid"),
                    title = page.optString("title").removePrefix("File:")
                        .substringBeforeLast('.').replace('_', ' ').trim()
                        .ifBlank { "Wikimedia Commons audio" },
                    artist = "Wikimedia Commons",
                    url = fileUrl,
                    // Audio thumbnails are usually a generic file-type icon; don't show those.
                    artwork = if ("fileicon" in thumb) "" else thumb,
                    source = "wikimedia",
                    durationSec = duration.toInt()
                )
            }
    }

    /** Removes `utm_*` query parameters, keeping any other parameters intact. */
    private fun stripUtm(url: String): String {
        val base = url.substringBefore('?')
        val query = url.substringAfter('?', "")
        if (query.isBlank()) return base
        val kept = query.split('&').filter { it.isNotBlank() && !it.substringBefore('=').startsWith("utm_") }
        return if (kept.isEmpty()) base else base + "?" + kept.joinToString("&")
    }

    private fun radio(query: String): List<AudioTrack> {
        val path = if (query.isBlank()) "/json/stations/search?limit=30&hidebroken=true&order=clickcount&reverse=true&countrycode=BD"
        else "/json/stations/search?name=${enc(query)}&limit=30&hidebroken=true&order=clickcount&reverse=true"
        for (host in radioHosts) {
            val body = get(host + path) ?: continue
            val array = runCatching { JSONArray(body) }.getOrNull() ?: continue
            val list = List(array.length()) { i ->
                val s = array.getJSONObject(i)
                AudioTrack(
                    id = "radio_" + s.optString("stationuuid"), title = s.optString("name").trim(),
                    artist = listOf(s.optString("country"), s.optString("tags").split(',').take(2).joinToString(", ")).filter { it.isNotBlank() }.joinToString(" · "),
                    url = s.optString("url_resolved").ifBlank { s.optString("url") }, artwork = s.optString("favicon"), source = "radio"
                )
            }.filter { it.url.startsWith("https://") && it.title.isNotBlank() }
            if (list.isNotEmpty() || query.isNotBlank()) return list
        }
        return emptyList()
    }

    /** Quick health check for the admin page: number of results per catalogue. */
    suspend fun test(config: FlagshipConfig): Map<String, Int> = withContext(Dispatchers.IO) {
        buildMap {
            put("Audius", audius("love", config).size); put("iTunes", itunes("love", config).size); put("Radio Browser", radio("bbc").size)
            put("Deezer", deezer("love").size); put("Openverse", openverse("piano").size)
            put("Internet Archive", archive("bangla song").size); put("Wikimedia Commons", wikimedia("bangla song").size)
            put("Free Music Archive", archiveCollection("fma", "collection:freemusicarchive", "piano").size)
            put("Musopen", archiveCollection("musopen", "(creator:musopen OR subject:musopen OR title:musopen)", "chopin", licenseClause = "(licenseurl:*creativecommons* OR licenseurl:*publicdomain*)").size)
            put("Netlabels", archiveCollection("netlabels", "collection:netlabels", "ambient").size)
            if (config.audioJamendoClientId.isNotBlank()) put("Jamendo", jamendo("love", config).size)
            if (config.audioFreesoundKey.isNotBlank()) put("Freesound", freesound("piano", config).size)
        }
    }
}

/** One shared streaming player so only a single preview / post track / story song plays at a time. */
object AudioStreamPlayer {
    private var player: MediaPlayer? = null
    private val _playingUrl = MutableStateFlow("")
    /** Address of the stream that is playing or loading right now ("" = nothing). */
    val playingUrl: StateFlow<String> = _playingUrl
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading

    /** Tracks the user paused by hand are not auto-started again while scrolling the feed. */
    private val stoppedByUser = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())
    fun userStopped(url: String): Boolean = url in stoppedByUser

    fun toggle(url: String) { if (_playingUrl.value == url) stop(byUser = true) else { stoppedByUser.remove(url); play(url) } }

    fun play(url: String) {
        stop()
        if (!url.startsWith("http")) return
        _playingUrl.value = url; _loading.value = true
        runCatching {
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                setDataSource(url)
                setOnPreparedListener { if (_playingUrl.value == url) { _loading.value = false; it.start() } }
                setOnCompletionListener { if (_playingUrl.value == url) stop() }
                setOnErrorListener { _, _, _ -> if (_playingUrl.value == url) stop(); true }
                prepareAsync()
            }
        }.onFailure { stop() }
    }

    fun stop(byUser: Boolean = false) {
        if (byUser && _playingUrl.value.isNotBlank()) stoppedByUser.add(_playingUrl.value)
        runCatching { player?.reset(); player?.release() }
        player = null; _playingUrl.value = ""; _loading.value = false
    }
}
