package com.example.data

import androidx.compose.runtime.Immutable

// @Immutable on the four hot list models: every field is a val and updates always
// replace the whole object (copy() / fresh Firestore parse). Collection fields are
// treated as read-only everywhere (no in-place add/remove/put on a model's list or
// map), so Compose may safely skip rows whose model compares equal.
@Immutable
data class User(
    val uid: String = "",
    val name: String = "",
    val dob: String = "",
    val username: String = "",
    val fcmToken: String = "",
    val profileImageUrl: String = "",
    val isOnline: Boolean = false,
    val lastActive: Long = 0L,
    val onlineUntil: Long = 0L,
    val offlineSince: Long = 0L,
    val blockedUsers: List<String> = emptyList(),
    val createdAt: Long = 0L,
    val friends: List<String> = emptyList(),
    val bio: String = "",
    val coverImageUrl: String = "",
    val followers: List<String> = emptyList(),
    val following: List<String> = emptyList(),
    /** Additive server-backed net follower growth counter. */
    val followerGrowth: Long = 0L,
    val role: String = "user",
    val isPremium: Boolean = false,
    val premiumPlan: String = "",
    val premiumUntil: Long = 0L,
    val premiumApprovedAt: Long = 0L,
    val premiumTrialClaimed: Boolean = false,
    val premiumSource: String = "",
    val coverScale: Float = 1f,
    val coverOffsetY: Float = 0f,
    val profileHidden: Boolean = false,
    val awayReplyEnabled: Boolean = false,
    val awayReplyText: String = "",
    val awayReplyUntil: Long = 0L,
    val activeProfileType: String = "Personal",
    val profileVisibility: String = "everyone",
    val pronouns: String = "",
    val professionalTitle: String = "",
    val publicContactEmail: String = "",
    val socialLinks: Map<String, String> = emptyMap(),
    /** "sub_admin" when the admin delegated access; only the admin can change these three. */
    val staffRole: String = "",
    val staffPermissions: List<String> = emptyList(),
    val staffTitle: String = "",
    val mfaEnabled: Boolean = false,
    /** Convo build the user last opened (written by the app on every launch). */
    val appVersion: String = "",
    val appVersionCode: Long = 0L,
    val appVersionAt: Long = 0L,
    val deviceModel: String = "",
    val androidVersion: String = "",
    /** One-way hash of the verified phone number (E.164 digits), used only for contact discovery. */
    val phoneHash: String = ""
)

data class MessageEditRecord(
    val text: String = "",
    val editedAt: Long = 0L,
    val editedBy: String = ""
)

@Immutable
data class Message(
    val messageId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val senderUsername: String = "",
    val text: String = "",
    val timestamp: Long = 0L,
    val edited: Boolean = false,
    val replyToId: String? = null,
    val replyToText: String? = null,
    val replyToSenderName: String? = null,
    val imageUrl: String? = null,
    val voiceUrl: String? = null,
    val voiceDurationSec: Int? = null,
    val remoteVoiceUrl: String? = null,
    val fileUrl: String? = null,
    val remoteFileUrl: String? = null,
    val fileName: String? = null,
    val fileMimeType: String? = null,
    val fileSize: Long? = null,
    val seenByRecipient: Boolean = false,
    val deliveredToRecipient: Boolean = false,
    /** Epoch millis after which the message should be hidden/removed; 0 means persistent. */
    val expiresAt: Long = 0L,
    val editHistory: List<MessageEditRecord> = emptyList(),
    val reactions: Map<String, String> = emptyMap(),
    /** True when the body lives in the admin-enabled Cloudflare D1 store (RTDB carries text = ""). */
    val cloudText: Boolean = false
)

data class Story(
    val id: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val senderProfilePic: String = "",
    val imageUrl: String = "",
    val videoUrl: String = "",
    val text: String = "",
    val timestamp: Long = 0L,
    val reactions: Map<String, String> = emptyMap(), // userId to reaction symbol (like, love, etc)
    val comments: List<StoryComment> = emptyList(),
    val viewers: List<String> = emptyList(),
    val viewCounts: Map<String, Int> = emptyMap(),
    val spotlightUntil: Long = 0L,
    /** Music from the audio library that plays while the story is open. */
    val audioUrl: String = "",
    val audioTitle: String = "",
    val audioArtist: String = ""
)

data class StoryComment(
    val commentId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val text: String = "",
    val timestamp: Long = 0L
)

@Immutable
data class Post(
    val id: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val senderProfilePic: String = "",
    val text: String = "",
    val imageUrl: String = "",
    val audioUrl: String = "",
    val videoUrl: String = "",
    val timestamp: Long = 0L,
    val reactions: Map<String, String> = emptyMap(), // userId -> reaction type
    val comments: List<PostComment> = emptyList(),
    val viewsCount: Int = 0,
    val isPrivate: Boolean = false,
    val title: String = "",
    val tags: List<String> = emptyList(),
    val taggedUserIds: List<String> = emptyList(),
    val feeling: String = "",
    val backgroundStyle: String = "glass",
    val textAnimation: String = "none",
    val r2ObjectKeys: List<String> = emptyList(),
    val isReel: Boolean = false,
    val expiresAt: Long = 0L,
    val imageUrls: List<String> = emptyList(),
    val mediaReactions: Map<String, Map<String, String>> = emptyMap(),
    /** Original imported URL (canonical provider page) for attribution / open-original. */
    val sourceUrl: String = "",
    /**
     * Legacy field from the disabled v4 importer. Raw provider HTML is NEVER stored or
     * rendered any more (v6.5); the parser always leaves this blank. Kept only so old
     * cached/serialized posts still decode.
     */
    val embedHtml: String = "",
    val providerName: String = "",
    val thumbnailUrl: String = "",
    val isAdminReel: Boolean = false,
    /** Link-import identity (v6.5): youtube | tiktok | vimeo | dailymotion. */
    val provider: String = "",
    val providerVideoId: String = "",
    /** Embed intrinsic size from oEmbed (0 = unknown); drives aspect/blur layout (v6.9). */
    val embedWidth: Int = 0,
    val embedHeight: Int = 0,
    /** Allowlisted embed URL built from provider+id (see [ReelLinks.embedUrl]); never raw HTML. */
    val embedUrl: String = "",
    /** Original creator on the provider (attribution), e.g. "@someone" / channel name. */
    val authorName: String = "",
    val authorUrl: String = "",
    /** Import category/tag chosen by the admin ("" for native posts). */
    val category: String = "",
    /** Uid that submitted the link for approval ("" for direct admin imports). */
    val submittedBy: String = "",
    /** Admin library imports stay in Reels unless explicitly published everywhere. */
    val postEverywhere: Boolean = true,
    /** Created by the Auto AI post scheduler (Supabase edge function). */
    val autoGenerated: Boolean = false,
    val autoPostType: String = "",
    /** Track details when [audioUrl] comes from the audio library. */
    val audioTitle: String = "",
    val audioArtist: String = "",
    val audioArtwork: String = "",
    val audioSource: String = "",
    /** Lowercase search tokens (title/tags/creator/category) for reels search (v6.6). */
    val searchKeywords: List<String> = emptyList()
)

data class PostComment(
    val commentId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val text: String = "",
    val timestamp: Long = 0L,
    val reactions: Map<String, String> = emptyMap(),
    val replyToId: String = "",
    val replyToName: String = ""
)

@Immutable
data class Group(
    val id: String = "",
    val name: String = "",
    val profileUrl: String = "",
    val members: List<String> = emptyList(),
    val createdAt: Long = 0L,
    val lastMessage: String = "",
    val createdBy: String = "",
    /** Live group call pointer: every member sees a "Join" bar while this room is active. */
    val activeCallRoomId: String = "",
    val activeCallHostId: String = "",
    val activeCallHostName: String = "",
    val activeCallVideo: Boolean = false,
    val activeCallStartedAt: Long = 0L,
    /** Smart group tools (v5.0). */
    val pinnedMessage: String = "",
    val pinnedBy: String = "",
    val description: String = "",
    val admins: List<String> = emptyList(),
    val onlyAdminsCanPost: Boolean = false,
    val slowModeSeconds: Int = 0,
    /** Poll votes: messageId → (uid → chosen option index). */
    val pollVotes: Map<String, Map<String, Long>> = emptyMap()
)

/** What the group chat needs to draw the live "Join call" bar. */
data class ActiveGroupCallInfo(
    val roomId: String = "",
    val hostId: String = "",
    val hostName: String = "",
    val video: Boolean = false,
    val startedAt: Long = 0L,
    val participantCount: Int = 0
)

data class GroupMessage(
    val messageId: String = "",
    val groupId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val text: String = "",
    val timestamp: Long = 0L,
    val imageUrl: String? = null,
    val voiceUrl: String? = null,
    val voiceDurationSec: Int? = null,
    val replyToId: String? = null,
    val replyToText: String? = null,
    val replyToSenderName: String? = null,
    /** Epoch millis after which the group message should be hidden/removed; 0 means persistent. */
    val expiresAt: Long = 0L
)

/**
 * Link-import canonicalization + embed allowlist (v6.5), shared by the admin importer,
 * the share hub and the Reels player. Mirrored in cloudflare-worker.js — keep the two
 * in sync. Only provider + video id are ever stored; the embed URL is rebuilt here
 * from the allowlist, so a tampered Firestore doc cannot point the WebView elsewhere.
 */
object ReelLinks {
    data class Parsed(
        val provider: String,
        /** "" only for TikTok short links (vm./vt.) that still need server-side resolving. */
        val videoId: String,
        val canonicalUrl: String,
        /** "@handle" when the URL itself carries it (TikTok), else "". */
        val authorHandle: String = ""
    ) {
        val docId: String get() = if (videoId.isBlank()) "" else "reel_${provider}_$videoId"
        val providerLabel: String get() = label(provider)
    }

    fun label(provider: String): String = when (provider.lowercase()) {
        "youtube" -> "YouTube"
        "tiktok" -> "TikTok"
        "vimeo" -> "Vimeo"
        "dailymotion" -> "Dailymotion"
        else -> provider.replaceFirstChar { it.uppercase() }
    }

    private val urlRegex = Regex("""https?://[^\s<>"')\]]+""")

    /** Every http(s) URL inside shared/pasted text, trailing punctuation trimmed. */
    fun extractUrls(text: String): List<String> =
        urlRegex.findAll(text).map { it.value.trimEnd('.', ',', ';', ':', '!', '?') }.distinct().toList()

    /** First importable (YouTube/TikTok/Vimeo/Dailymotion) link in [text], if any. */
    fun firstImportable(text: String): Parsed? =
        extractUrls(text).firstNotNullOfOrNull { parse(it) }

    fun parse(raw: String): Parsed? {
        val value = raw.trim().trimEnd('.', ',', ';', ')', ']', '>')
        val uri = runCatching { java.net.URI(value) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", true) && !uri.scheme.equals("http", true)) return null
        val host = uri.host?.lowercase(java.util.Locale.US)?.removePrefix("www.") ?: return null
        val parts = uri.path.orEmpty().trim('/').split('/').filter { it.isNotBlank() }
        fun query(name: String): String? = uri.rawQuery.orEmpty().split('&')
            .firstOrNull { it.startsWith("$name=") }?.substringAfter('=')
            ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
        return when {
            host == "youtu.be" -> parts.firstOrNull()?.takeIf(::isYoutubeId)
                ?.let { Parsed("youtube", it, "https://www.youtube.com/watch?v=$it") }
            host == "youtube.com" || host.endsWith(".youtube.com") ||
                host == "youtube-nocookie.com" || host.endsWith(".youtube-nocookie.com") -> {
                val id = when (parts.firstOrNull()) {
                    "shorts", "embed", "live", "v" -> parts.getOrNull(1)
                    else -> query("v")
                }?.takeIf(::isYoutubeId) ?: return null
                Parsed("youtube", id, "https://www.youtube.com/watch?v=$id")
            }
            host == "tiktok.com" || host.endsWith(".tiktok.com") -> {
                val handle = parts.firstOrNull()?.takeIf { it.startsWith("@") }.orEmpty()
                val id = when {
                    parts.size >= 3 && handle.isNotBlank() && parts[1] == "video" -> parts[2]
                    parts.firstOrNull() == "v" -> parts.getOrNull(1)?.substringBefore('.')
                    parts.firstOrNull() == "embed" -> parts.getOrNull(1)
                    parts.size >= 3 && parts[0] == "player" && parts[1] == "v1" -> parts[2]
                    else -> null
                }?.takeIf { it.matches(Regex("\\d{5,25}")) }
                when {
                    id != null -> Parsed(
                        "tiktok", id,
                        if (handle.isNotBlank()) "https://www.tiktok.com/$handle/video/$id"
                        else "https://www.tiktok.com/video/$id",
                        handle
                    )
                    // vm./vt. short links carry no id; the Worker resolves the redirect
                    // (client fallback asks TikTok oEmbed, which echoes the id back).
                    host.startsWith("vm.") || host.startsWith("vt.") ||
                        (parts.size == 1 && !parts[0].startsWith("@")) ->
                        Parsed("tiktok", "", "https://$host${uri.path.orEmpty()}")
                    else -> null
                }
            }
            host == "vimeo.com" || host.endsWith(".vimeo.com") -> {
                val id = (if (parts.firstOrNull() == "video") parts.getOrNull(1) else parts.firstOrNull())
                    ?.takeIf { it.matches(Regex("\\d{4,15}")) } ?: return null
                Parsed("vimeo", id, "https://vimeo.com/$id")
            }
            host == "dailymotion.com" || host.endsWith(".dailymotion.com") || host == "dai.ly" -> {
                val rawId = when {
                    host == "dai.ly" -> parts.firstOrNull()
                    parts.firstOrNull() == "video" -> parts.getOrNull(1)
                    // Embed URLs (…/embed/video/<id>) must parse back too: the
                    // player derives provider+id from the embed URL it is given.
                    parts.size >= 3 && parts[0] == "embed" && parts[1] == "video" -> parts[2]
                    else -> null
                }
                val id = rawId?.substringBefore('_')?.takeIf { it.matches(Regex("[A-Za-z0-9]{4,15}")) }
                    ?: return null
                Parsed("dailymotion", id, "https://www.dailymotion.com/video/$id")
            }
            else -> null
        }
    }

    private fun isYoutubeId(id: String): Boolean = id.matches(Regex("[A-Za-z0-9_-]{6,20}"))

    /** The ONLY embed URLs the Reels WebView may load. "" for unknown provider/id. */
    fun embedUrl(provider: String, videoId: String, muted: Boolean = true): String {
        if (videoId.isBlank() || !videoId.matches(Regex("[A-Za-z0-9_-]{1,30}"))) return ""
        val mute = if (muted) 1 else 0
        return when (provider.lowercase()) {
            // origin must match the base URL the iframe wrapper is loaded with
            // (ReelEmbedPlayer.EMBED_ORIGIN); without a Referer/origin YouTube
            // blocks playback with Error 153 "player configuration error".
            "youtube" -> "https://www.youtube-nocookie.com/embed/$videoId" +
                "?autoplay=1&mute=$mute&playsinline=1&rel=0&enablejsapi=1&loop=1&playlist=$videoId&controls=1&modestbranding=1&iv_load_policy=3&fs=0" +
                "&origin=https%3A%2F%2Fconvo-chat-companion.mr4425390.workers.dev"
            "tiktok" -> "https://www.tiktok.com/player/v1/$videoId" +
                "?embed_from=oembed&autoplay=1&muted=$mute&controls=1&progress_bar=1&play_button=1" +
                "&volume_control=1&fullscreen_button=0&timestamp=0&description=1&music_info=1&rel=0&native_context_menu=0"
            // api=1 / api=postMessage opt in to the player postMessage API so
            // the embed page can report ready/playing/error to the app bridge.
            "vimeo" -> "https://player.vimeo.com/video/$videoId?autoplay=1&muted=$mute&playsinline=1&loop=1&api=1&controls=1&title=0&byline=0&portrait=0&dnt=1"
            "dailymotion" -> "https://www.dailymotion.com/embed/video/$videoId?autoplay=1&mute=$mute&playsinline=1&api=postMessage&queue-enable=false&sharing-enable=false"
            else -> ""
        }
    }

    /** Search tokens for a reel: title/text/tags/creator/category/provider words. */
    fun searchKeywords(vararg fields: String, tags: List<String> = emptyList()): List<String> =
        (fields.flatMap { it.lowercase().split(Regex("[^\\p{L}\\p{N}@#_-]+")) } +
            tags.map { it.lowercase().trim('#') })
            .map { it.trim('@', '#') }.filter { it.length in 2..40 }.distinct().take(60)

    /** Hosts the embed WebView may navigate to (player + its own subresources/pages). */
    fun isAllowedEmbedHost(host: String?): Boolean {
        val h = host?.lowercase(java.util.Locale.US) ?: return false
        return h == "youtube-nocookie.com" || h.endsWith(".youtube-nocookie.com") ||
            h == "youtube.com" || h.endsWith(".youtube.com") ||
            h == "tiktok.com" || h.endsWith(".tiktok.com") ||
            h == "vimeo.com" || h.endsWith(".vimeo.com") ||
            h == "dailymotion.com" || h.endsWith(".dailymotion.com")
    }

    /** oEmbed endpoint for metadata; the response HTML is never stored or rendered. */
    fun oEmbedUrl(parsed: Parsed): String {
        val encoded = java.net.URLEncoder.encode(parsed.canonicalUrl, "UTF-8")
        return when (parsed.provider) {
            "youtube" -> "https://www.youtube.com/oembed?url=$encoded&format=json"
            "tiktok" -> "https://www.tiktok.com/oembed?url=$encoded"
            "vimeo" -> "https://vimeo.com/api/oembed.json?url=$encoded"
            "dailymotion" -> "https://www.dailymotion.com/services/oembed?url=$encoded&format=json"
            else -> ""
        }
    }
}

/** Playable embed URL for an imported post, rebuilt from the allowlist (never stored HTML). */
fun Post.embedPlaybackUrl(muted: Boolean = true): String =
    ReelLinks.embedUrl(provider, providerVideoId, muted)
        .ifBlank {
            // Docs written before provider/id existed: only trust embedUrl if it parses
            // back to an allowlisted provider+id.
            ReelLinks.parse(embedUrl)?.let { ReelLinks.embedUrl(it.provider, it.videoId, muted) }.orEmpty()
        }

val Post.isEmbedReel: Boolean get() = embedPlaybackUrl().isNotBlank()
