package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/** Device-local reel seen history: a reel shown once does not repeat until the pool reshuffles. */
object ReelSeenStore {
    private const val PREFS = "convo_reel_seen"
    private const val KEY = "seen_ids"
    private const val MAX = 3000

    fun seenIds(context: Context): Set<String> = runCatching {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]")
        val arr = JSONArray(raw)
        (0 until arr.length()).map { arr.getString(it) }.toSet()
    }.getOrDefault(emptySet())

    fun markSeen(context: Context, id: String) {
        if (id.isBlank()) return
        val next = (listOf(id) + seenIds(context).filter { it != id }).take(MAX)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, JSONArray(next).toString()).apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}

data class OfflineReelItem(
    val id: String,
    val title: String,
    val creator: String,
    val thumbnailUrl: String,
    val sourceUrl: String,
    val localPath: String,
    val bytes: Long,
    val downloadedAt: Long,
    val seenOffline: Boolean = false,
    /** Original Convo creator uid, so the Following feed works offline too. */
    val senderId: String = ""
) {
    fun toPost(): Post = Post(
        id = id, senderId = senderId, senderName = creator.ifBlank { "Convo" }, text = title, title = title,
        videoUrl = localPath, thumbnailUrl = thumbnailUrl, imageUrl = thumbnailUrl,
        timestamp = downloadedAt, isReel = true, tags = listOf("offline")
    )
}

data class OfflineProgress(
    val downloading: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val currentTitle: String = "",
    val message: String = "",
    val failed: Int = 0,
    val lastError: String = ""
)

/**
 * Offline pack for NATIVE Convo reels only (user/admin uploaded media).
 * TikTok/YouTube/Vimeo/Dailymotion embeds are never downloaded or re-hosted.
 */
object OfflineReels {
    private const val PREFS = "convo_offline_reels"
    const val MAX_TOTAL_BYTES = 2L * 1024 * 1024 * 1024
    const val WORK_NAME = "convo_offline_reels_download"

    private val _items = MutableStateFlow<List<OfflineReelItem>>(emptyList())
    val items: StateFlow<List<OfflineReelItem>> = _items
    private val _progress = MutableStateFlow(OfflineProgress())
    val progress: StateFlow<OfflineProgress> = _progress

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun limit(context: Context): Int = prefs(context).getInt("limit", 100)
    fun setLimit(context: Context, value: Int) =
        prefs(context).edit().putInt("limit", value.coerceIn(10, 500)).apply()
    fun wifiOnly(context: Context): Boolean = prefs(context).getBoolean("wifi_only", true)
    fun setWifiOnly(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean("wifi_only", value).apply()
    fun autoRefill(context: Context): Boolean = prefs(context).getBoolean("auto_refill", true)
    fun setAutoRefill(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean("auto_refill", value).apply()
    fun everEnabled(context: Context): Boolean = prefs(context).getBoolean("ever_enabled", false)

    fun dir(context: Context): File = File(context.filesDir, "offline_reels").apply { mkdirs() }
    private fun indexFile(context: Context) = File(dir(context), "index.json")
    private fun candidatesFile(context: Context) = File(dir(context), "candidates.json")

    @Synchronized
    fun load(context: Context): List<OfflineReelItem> {
        val list = runCatching {
            val arr = JSONArray(indexFile(context).takeIf { it.exists() }?.readText() ?: "[]")
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val path = o.optString("localPath")
                if (path.isBlank() || !File(path).exists()) null else OfflineReelItem(
                    id = o.optString("id"), title = o.optString("title"),
                    creator = o.optString("creator"), thumbnailUrl = o.optString("thumbnailUrl"),
                    sourceUrl = o.optString("sourceUrl"), localPath = path,
                    bytes = o.optLong("bytes"), downloadedAt = o.optLong("downloadedAt"),
                    seenOffline = o.optBoolean("seenOffline"),
                    senderId = o.optString("senderId")
                )
            }
        }.getOrDefault(emptyList())
        _items.value = list
        return list
    }

    @Synchronized
    private fun save(context: Context, list: List<OfflineReelItem>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(JSONObject()
                .put("id", item.id).put("title", item.title).put("creator", item.creator)
                .put("thumbnailUrl", item.thumbnailUrl).put("sourceUrl", item.sourceUrl)
                .put("localPath", item.localPath).put("bytes", item.bytes)
                .put("downloadedAt", item.downloadedAt).put("seenOffline", item.seenOffline).put("senderId", item.senderId))
        }
        runCatching { indexFile(context).writeText(arr.toString()) }
        _items.value = list
    }

    fun totalBytes(context: Context): Long = load(context).sumOf { it.bytes }

    fun isOnline(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(false)

    /** Native reels only: has its own video file and is not an imported embed. */
    fun isDownloadable(post: Post): Boolean =
        (post.isReel || post.r2ObjectKeys.isNotEmpty()) &&
            post.videoUrl.startsWith("https://") &&
            post.provider.lowercase() !in setOf("tiktok", "youtube", "vimeo", "dailymotion") &&
            !post.isEmbedReel && (post.expiresAt <= 0L || post.expiresAt > System.currentTimeMillis())

    /** Why a reel cannot be downloaded, in plain words (empty = it can). */
    fun downloadBlockReason(post: Post): String = when {
        post.isEmbedReel || post.provider.lowercase() in setOf("tiktok", "youtube", "vimeo", "dailymotion") ->
            "${post.providerName.ifBlank { "TikTok/YouTube" }} ভিডিও তাদের নিয়মে download করা যায় না — শুধু Convo-র নিজের reel download হবে।"
        post.videoUrl.isBlank() -> "এই reel-এর ভিডিও ফাইল নেই, download হবে না।"
        !post.videoUrl.startsWith("https://") -> "এটা ইতিমধ্যে ফোনেই আছে (offline)।"
        post.expiresAt in 1..System.currentTimeMillis() -> "এই reel-এর মেয়াদ শেষ হয়ে গেছে।"
        else -> ""
    }

    fun isDownloaded(context: Context, id: String): Boolean = load(context).any { it.id == id }

    /** Explicit tap on one reel: download just it, on any connection, right away. */
    fun downloadOne(context: Context, post: Post): String {
        val reason = downloadBlockReason(post)
        if (reason.isNotBlank()) return reason
        if (isDownloaded(context, post.id)) return "ইতিমধ্যে download করা আছে • Already downloaded"
        if (load(context).size >= limit(context)) return "Offline limit পূর্ণ (${limit(context)}) — Offline videos থেকে limit বাড়ান বা পুরোনো মুছুন।"
        if (totalBytes(context) >= MAX_TOTAL_BYTES) return "Storage limit (2 GB) শেষ — Offline videos থেকে কিছু মুছুন।"
        val merged = (readCandidates(context).filter { it.optString("id") != post.id } + JSONObject()
            .put("id", post.id).put("title", post.title.ifBlank { post.text }.take(200))
            .put("creator", post.senderName).put("senderId", post.senderId).put("thumbnailUrl", post.thumbnailUrl.ifBlank { post.imageUrl })
            .put("sourceUrl", post.videoUrl))
        val arr = JSONArray(); merged.forEach { arr.put(it) }
        runCatching { candidatesFile(context).writeText(arr.toString()) }
        _progress.value = OfflineProgress(downloading = true, done = load(context).size,
            total = load(context).size + merged.size,
            currentTitle = post.title.ifBlank { post.text }, message = "Downloading…")
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<OfflineReelsWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, java.util.concurrent.TimeUnit.SECONDS)
                .build()
        )
        return "Download শুরু হয়েছে • Offline videos-এ পাবেন"
    }

    /**
     * Queue native reels for background download up to the chosen limit.
     * Candidates are persisted so WorkManager can continue after the app closes.
     */
    fun enqueue(context: Context, posts: List<Post>) {
        val existing = load(context)
        val room = (limit(context) - existing.size).coerceAtLeast(0)
        if (room == 0) {
            _progress.value = OfflineProgress(done = existing.size, total = limit(context),
                message = "Limit full • লিমিট পূর্ণ")
            return
        }
        val have = existing.map { it.id }.toSet()
        val seen = ReelSeenStore.seenIds(context)
        val pool = posts.filter { isDownloadable(it) && it.id !in have }
        val candidates = (pool.filter { it.id !in seen }.shuffled() +
            pool.filter { it.id in seen }.shuffled()).take(room)
        if (candidates.isEmpty()) {
            _progress.value = OfflineProgress(done = existing.size, total = limit(context),
                message = "No native Convo reels to download yet • ডাউনলোড করার মতো নিজের reel নেই")
            return
        }
        val arr = JSONArray()
        // Merge with anything already queued (e.g. a manual download) so a
        // pack refill can never clobber an in-flight single download.
        val queuedIds = candidates.map { it.id }.toSet()
        readCandidates(context).filter { it.optString("id") !in queuedIds && it.optString("id") !in have }
            .forEach { arr.put(it) }
        candidates.forEach { post ->
            arr.put(JSONObject()
                .put("id", post.id).put("title", post.title.ifBlank { post.text }.take(200))
                .put("creator", post.senderName).put("senderId", post.senderId).put("thumbnailUrl", post.thumbnailUrl.ifBlank { post.imageUrl })
                .put("sourceUrl", post.videoUrl))
        }
        runCatching { candidatesFile(context).writeText(arr.toString()) }
        prefs(context).edit().putBoolean("ever_enabled", true).apply()
        _progress.value = OfflineProgress(downloading = true, done = existing.size,
            total = existing.size + candidates.size,
            message = if (wifiOnly(context)) "Wi-Fi only চালু — Wi-Fi পেলেই download হবে (mobile data-তে অপেক্ষা করবে)"
                      else "Downloading in background…")
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly(context)) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<OfflineReelsWorker>().setConstraints(constraints).setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, java.util.concurrent.TimeUnit.SECONDS).build()
        )
    }

    fun pause(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        _progress.value = _progress.value.copy(downloading = false, message = "Paused • থামানো হয়েছে")
    }

    fun delete(context: Context, id: String) {
        val list = load(context)
        list.firstOrNull { it.id == id }?.let { runCatching { File(it.localPath).delete() } }
        save(context, list.filter { it.id != id })
    }

    fun deleteAll(context: Context) {
        pause(context)
        load(context).forEach { runCatching { File(it.localPath).delete() } }
        runCatching { candidatesFile(context).delete() }
        save(context, emptyList())
        _progress.value = OfflineProgress(message = "Offline videos removed")
    }

    fun markSeenOffline(context: Context, id: String) {
        val list = load(context)
        if (list.any { it.id == id && !it.seenOffline }) {
            save(context, list.map { if (it.id == id) it.copy(seenOffline = true) else it })
        }
    }

    /** Back online: drop watched offline copies and refill with fresh native reels. */
    fun syncRefill(context: Context, posts: List<Post>) {
        if (!everEnabled(context) || !autoRefill(context) || !isOnline(context)) return
        if (_progress.value.downloading) return
        val now = System.currentTimeMillis()
        if (now - prefs(context).getLong("last_refill", 0L) < 10 * 60 * 1000L) return
        prefs(context).edit().putLong("last_refill", now).apply()
        val list = load(context)
        val kept = list.filter { !it.seenOffline }
        if (kept.size != list.size) {
            list.filter { it.seenOffline }.forEach { runCatching { File(it.localPath).delete() } }
            save(context, kept)
        }
        if (kept.size < limit(context)) enqueue(context, posts)
    }

    internal fun readCandidates(context: Context): List<JSONObject> = runCatching {
        val arr = JSONArray(candidatesFile(context).takeIf { it.exists() }?.readText() ?: "[]")
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }.getOrDefault(emptyList())

    internal fun setProgress(progress: OfflineProgress) { _progress.value = progress }
    internal fun addItem(context: Context, item: OfflineReelItem) {
        save(context, (load(context).filter { it.id != item.id } + item))
    }
}

class OfflineReelsWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        val candidates = OfflineReels.readCandidates(context)
        val client = OkHttpClient.Builder()
            .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        var done = OfflineReels.load(context).size
        var failedCount = 0
        val failedCandidates = mutableListOf<org.json.JSONObject>()
        val total = done + candidates.size
        for (candidate in candidates) {
            if (isStopped) return@withContext Result.success()
            val id = candidate.optString("id")
            val url = candidate.optString("sourceUrl")
            if (id.isBlank() || !url.startsWith("https://")) continue
            if (OfflineReels.load(context).any { it.id == id }) continue
            if (OfflineReels.load(context).size >= OfflineReels.limit(context)) break
            if (OfflineReels.totalBytes(context) >= OfflineReels.MAX_TOTAL_BYTES) {
                OfflineReels.setProgress(OfflineProgress(done = done, total = total,
                    message = "Storage limit (2 GB) reached • জায়গার লিমিট শেষ"))
                return@withContext Result.success()
            }
            OfflineReels.setProgress(OfflineProgress(
                downloading = true, done = done, total = total,
                currentTitle = candidate.optString("title"), message = "Downloading…"))
            val safeId = id.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val target = File(OfflineReels.dir(context), "$safeId.mp4")
            val part = File(OfflineReels.dir(context), "$safeId.part")
            var attempt = 0
            var ok = false
            var lastError = ""

            while (attempt < 3 && !ok && !isStopped) {
                attempt++
                val result = runCatching {
                    val builder = Request.Builder().url(url)
                    if (part.exists() && part.length() > 0) {
                        builder.header("Range", "bytes=${part.length()}-")
                    }
                    client.newCall(builder.build()).execute().use { response ->
                        if (!response.isSuccessful && response.code != 206) error("HTTP ${response.code}")
                        val body = response.body ?: error("Empty body")
                        val append = response.code == 206 && part.exists()
                        java.io.FileOutputStream(part, append).use { out ->
                            body.byteStream().use { input -> input.copyTo(out, 64 * 1024) }
                        }
                    }
                    if (part.length() < 10_000) error("File too small")
                    // Reject HTML/XML error pages saved as .mp4: real MP4/MOV
                    // has an ftyp box at offset 4.
                    val head = ByteArray(12)
                    java.io.FileInputStream(part).use { it.read(head) }
                    val brand = String(head, 4, 4, Charsets.US_ASCII)
                    if (brand != "ftyp" && brand != "moov" && brand != "mdat" && brand != "free")
                        error("Not a video file (server returned ${brand.trim()})")
                    if (target.exists()) target.delete()
                    check(part.renameTo(target)) { "Rename failed" }
                    true
                }
                ok = result.getOrDefault(false)
                if (!ok) {
                    lastError = result.exceptionOrNull()?.message ?: "unknown error"
                    // Stale partial file (server says range invalid): start clean.
                    if (lastError.contains("416")) runCatching { part.delete() }
                }
            }
            if (ok) {
                done++
                exportToGallery(context, target, candidate.optString("title"))
                OfflineReels.addItem(context, OfflineReelItem(
                    id = id, title = candidate.optString("title"),
                    creator = candidate.optString("creator"),
                    thumbnailUrl = candidate.optString("thumbnailUrl"),
                    sourceUrl = url, localPath = target.absolutePath,
                    bytes = target.length(), downloadedAt = System.currentTimeMillis(),
                    senderId = candidate.optString("senderId")
                ))
            }
            if (!ok) { failedCount++; failedCandidates.add(candidate) }
            OfflineReels.setProgress(OfflineProgress(
                downloading = true, done = done, total = total,
                currentTitle = candidate.optString("title"),
                failed = failedCount, lastError = if (ok) "" else lastError,
                message = if (ok) "Downloading…" else "একটা ভিডিও fail হয়েছে: $lastError"))
        }
        // Keep failed candidates so Retry can pick them up; clear on success.
        runCatching {
            val f = java.io.File(OfflineReels.dir(context), "candidates.json")
            if (failedCandidates.isEmpty()) f.delete() else {
                val arr = JSONArray(); failedCandidates.forEach { arr.put(it) }
                f.writeText(arr.toString())
            }
        }
        OfflineReels.setProgress(OfflineProgress(
            downloading = false, done = OfflineReels.load(context).size,
            total = OfflineReels.limit(context), failed = failedCount,
            message = if (failedCount > 0) "শেষ হয়েছে — $failedCount-টা fail, Retry চাপুন"
                      else "Done • শেষ হয়েছে"))
        if (failedCount > 0 && runAttemptCount < 2) Result.retry() else Result.success()
    }
}

/** Copy a finished offline reel into Movies/Convo so Download is visible in Gallery (API 29+, no permission). */
private fun exportToGallery(context: Context, file: File, title: String) {
    if (android.os.Build.VERSION.SDK_INT < 29) return
    runCatching {
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Video.Media.DISPLAY_NAME,
                "Convo-" + file.nameWithoutExtension + ".mp4")
            put(android.provider.MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(android.provider.MediaStore.Video.Media.RELATIVE_PATH, "Movies/Convo")
            if (title.isNotBlank()) put(android.provider.MediaStore.Video.Media.TITLE, title)
        }
        val uri = context.contentResolver.insert(
            android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return
        context.contentResolver.openOutputStream(uri)?.use { out ->
            file.inputStream().use { it.copyTo(out, 64 * 1024) }
        }
    }
}

/**
 * On-device For You ranking signals (v7.2). Everything stays on the phone:
 * watch time / completion / rewatch / quick-skip per reel, plus decayed
 * creator and tag affinity learned from those watches and from explicit
 * actions (save, share, comment, follow, not-interested). Double-tap heart
 * is visual only and is deliberately never recorded here.
 *
 * Ranking = creator affinity + tag affinity + freshness + mild popularity
 * + unseen bonus - repeat penalty + small seeded jitter, then a greedy
 * diversity pass so the same creator/provider does not run back-to-back.
 * The caller freezes the resulting order for the session; new reels are
 * appended, never inserted, so the feed never jumps under the user.
 */
object ReelSignalStore {
    private const val PREFS = "convo_reel_signals"
    private const val HALF_LIFE_DAYS = 7.0
    private const val MAX_REEL_STATS = 800

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun creatorKey(post: Post): String = when {
        post.senderId.isNotBlank() -> "u:" + post.senderId
        post.authorName.isNotBlank() -> "a:" + post.authorName.lowercase().trim()
        post.provider.isNotBlank() -> "p:" + post.provider.lowercase()
        else -> "n:" + post.senderName.lowercase().trim()
    }

    private fun tagKeys(post: Post): List<String> =
        (post.tags + listOf(post.category, post.provider))
            .map { it.lowercase().trim().removePrefix("#") }
            .filter { it.isNotBlank() }.distinct().take(8)

    private fun readMap(context: Context, key: String): MutableMap<String, Double> =
        runCatching {
            val obj = JSONObject(prefs(context).getString(key, "{}") ?: "{}")
            val out = mutableMapOf<String, Double>()
            obj.keys().forEach { k -> out[k] = obj.optDouble(k, 0.0) }
            out
        }.getOrDefault(mutableMapOf())

    private fun writeMap(context: Context, key: String, map: Map<String, Double>) {
        val obj = JSONObject()
        map.entries.filter { kotlin.math.abs(it.value) >= 0.01 }
            .sortedByDescending { kotlin.math.abs(it.value) }.take(300)
            .forEach { obj.put(it.key, it.value) }
        prefs(context).edit().putString(key, obj.toString()).apply()
    }

    /** Apply time decay once per load so old taste fades (7-day half-life). */
    @Synchronized
    private fun decayed(context: Context, key: String): MutableMap<String, Double> {
        val map = readMap(context, key)
        val now = System.currentTimeMillis()
        val last = prefs(context).getLong("decay_ts_$key", 0L)
        if (last > 0L && now > last) {
            val days = (now - last) / 86_400_000.0
            if (days >= 0.25) {
                val factor = Math.pow(0.5, days / HALF_LIFE_DAYS)
                map.keys.toList().forEach { k -> map[k] = (map[k] ?: 0.0) * factor }
                writeMap(context, key, map)
                prefs(context).edit().putLong("decay_ts_$key", now).apply()
            }
        } else if (last == 0L) {
            prefs(context).edit().putLong("decay_ts_$key", now).apply()
        }
        return map
    }

    private data class ReelStat(
        var watches: Int = 0, var watchMs: Long = 0L,
        var completions: Int = 0, var skips: Int = 0, var lastTs: Long = 0L
    )

    private fun readStats(context: Context): MutableMap<String, ReelStat> = runCatching {
        val obj = JSONObject(prefs(context).getString("reel_stats", "{}") ?: "{}")
        val out = mutableMapOf<String, ReelStat>()
        obj.keys().forEach { id ->
            val a = obj.optJSONArray(id) ?: return@forEach
            out[id] = ReelStat(
                watches = a.optInt(0), watchMs = a.optLong(1),
                completions = a.optInt(2), skips = a.optInt(3), lastTs = a.optLong(4)
            )
        }
        out
    }.getOrDefault(mutableMapOf())

    private fun writeStats(context: Context, stats: Map<String, ReelStat>) {
        val obj = JSONObject()
        stats.entries.sortedByDescending { it.value.lastTs }.take(MAX_REEL_STATS)
            .forEach { (id, st) ->
                obj.put(id, JSONArray()
                    .put(st.watches).put(st.watchMs).put(st.completions)
                    .put(st.skips).put(st.lastTs))
            }
        prefs(context).edit().putString("reel_stats", obj.toString()).apply()
    }

    private fun bumpAffinity(context: Context, post: Post, weight: Double) {
        if (weight == 0.0) return
        val creators = decayed(context, "creator_aff")
        val ck = creatorKey(post)
        creators[ck] = ((creators[ck] ?: 0.0) + weight).coerceIn(-3.0, 5.0)
        writeMap(context, "creator_aff", creators)
        val tags = decayed(context, "tag_aff")
        tagKeys(post).forEach { t ->
            tags[t] = ((tags[t] ?: 0.0) + weight * 0.6).coerceIn(-2.0, 4.0)
        }
        writeMap(context, "tag_aff", tags)
    }

    /**
     * One finished viewing (user swiped away or left the feed).
     * Quick skip (<2.5s, not completed) is a negative signal; longer watch,
     * completion and rewatch are increasingly positive.
     */
    @Synchronized
    fun recordWatch(
        context: Context, post: Post, watchMs: Long,
        completed: Boolean, rewatch: Boolean
    ) {
        if (post.id.isBlank() || watchMs < 400L) return
        val stats = readStats(context)
        val st = stats.getOrPut(post.id) { ReelStat() }
        st.watches += 1
        st.watchMs += watchMs
        if (completed) st.completions += 1
        val skipped = !completed && watchMs < 2_500L
        if (skipped) st.skips += 1
        st.lastTs = System.currentTimeMillis()
        writeStats(context, stats)
        val weight = when {
            skipped -> -0.6
            completed && watchMs >= 6_000L -> 1.4
            completed -> 1.0
            watchMs >= 15_000L -> 0.9
            watchMs >= 6_000L -> 0.5
            else -> 0.15
        } + if (rewatch && !skipped) 0.7 else 0.0
        bumpAffinity(context, post, weight)
    }

    /** Explicit action: save/share/comment/follow (+) or not-interested (-). */
    @Synchronized
    fun recordInteraction(context: Context, post: Post, weight: Double) {
        if (post.id.isBlank()) return
        bumpAffinity(context, post, weight.coerceIn(-2.5, 2.5))
    }

    @Synchronized
    fun reset(context: Context) {
        prefs(context).edit().clear().apply()
    }

    /**
     * Rank [posts] for a fresh For You session. [seenIds] keeps the
     * no-repeat rule: unseen reels get a strong bonus and already-watched
     * ones sink, but affinity can still surface a loved creator again
     * after the unseen pool. Deterministic for a given [seed].
     */
    @Synchronized
    fun rank(
        context: Context, posts: List<Post>, seed: Long, seenIds: Set<String>
    ): List<Post> {
        if (posts.size <= 1) return posts
        val creators = decayed(context, "creator_aff")
        val tags = decayed(context, "tag_aff")
        val stats = readStats(context)
        val now = System.currentTimeMillis()
        fun score(post: Post): Double {
            val creatorAff = creators[creatorKey(post)] ?: 0.0
            val tagList = tagKeys(post)
            val tagAff = if (tagList.isEmpty()) 0.0
                else tagList.sumOf { tags[it] ?: 0.0 } / tagList.size
            val ageDays = if (post.timestamp > 0L)
                ((now - post.timestamp).coerceAtLeast(0L)) / 86_400_000.0 else 30.0
            val freshness = 1.2 * Math.exp(-ageDays / 10.0)
            val popularity = (0.25 * kotlin.math.log10(
                1.0 + post.reactions.size + 2.0 * post.comments.size + post.viewsCount / 50.0
            )).coerceAtMost(0.8)
            val st = stats[post.id]
            val repeatPenalty = if (st == null) 0.0
                else minOf(st.watches, 5) * 0.3 + minOf(st.skips, 3) * 0.25
            val seenTerm = if (post.id in seenIds) -1.5 else 2.0
            // Small seeded jitter: equal reels shuffle, strong signals win.
            val jitter = (kotlin.math.abs(
                (post.id.hashCode().toLong() * 31L + seed) % 1000L
            ) / 1000.0) * 0.6
            return creatorAff * 1.4 + tagAff * 0.9 + freshness + popularity +
                seenTerm - repeatPenalty + jitter
        }
        val remaining = posts.map { it to score(it) }.toMutableList()
        val out = mutableListOf<Post>()
        while (remaining.isNotEmpty()) {
            val prev = out.lastOrNull()
            val recentCreators = out.takeLast(3).map { creatorKey(it) }.toSet()
            val best = remaining.maxByOrNull { (post, base) ->
                var adjusted = base
                if (prev != null && creatorKey(post) == creatorKey(prev)) adjusted -= 0.9
                else if (creatorKey(post) in recentCreators) adjusted -= 0.45
                if (prev != null && post.provider.isNotBlank() &&
                    post.provider.equals(prev.provider, ignoreCase = true)
                ) adjusted -= 0.35
                adjusted
            } ?: break
            remaining.remove(best)
            out.add(best.first)
        }
        return out
    }
}
