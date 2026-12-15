package com.example.data

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

/**
 * v6.3 public/private profile split.
 *
 * `users/{uid}` stays the canonical, complete profile (Worker service account,
 * admin tools and old app versions read it), but the hardened rules make it
 * readable only by its owner and admin/staff. Everything other users may see
 * is mirrored to `publicProfiles/{uid}` — name, avatar, bio, badges, social
 * lists — with NO dob, fcmToken, phoneHash, blockedUsers, device info, MFA or
 * ban fields. The directory/search/peer reads use the public mirror.
 *
 * Rules additionally require the badge fields (role, isPremium, premiumPlan,
 * premiumUntil, staffRole, staffTitle) written here by the owner to match the
 * canonical `users` doc, so a client cannot fake a Premium/verified badge.
 */
object PublicProfile {
    const val COLLECTION = "publicProfiles"
    const val VERSION = 1L

    /** The exact public field set. Keep in sync with firestore.rules. */
    fun fields(user: User): Map<String, Any> = mapOf(
        "uid" to user.uid,
        "name" to user.name,
        "username" to user.username,
        "profileImageUrl" to user.profileImageUrl,
        "coverImageUrl" to user.coverImageUrl,
        "coverScale" to user.coverScale.toDouble(),
        "coverOffsetY" to user.coverOffsetY.toDouble(),
        "bio" to user.bio,
        "pronouns" to user.pronouns,
        "professionalTitle" to user.professionalTitle,
        "activeProfileType" to user.activeProfileType,
        "publicContactEmail" to user.publicContactEmail,
        "socialLinks" to user.socialLinks,
        "createdAt" to user.createdAt,
        "role" to user.role,
        "isPremium" to user.isPremium,
        "premiumPlan" to user.premiumPlan,
        "premiumUntil" to user.premiumUntil,
        "staffRole" to user.staffRole,
        "staffTitle" to user.staffTitle,
        "profileHidden" to user.profileHidden,
        "profileVisibility" to user.profileVisibility,
        "friends" to user.friends,
        "followers" to user.followers,
        "following" to user.following,
        "followerGrowth" to user.followerGrowth,
        // Away reply text is sent to anyone who messages the owner, and the
        // recipient-side check reads it — it is public by function.
        "awayReplyEnabled" to user.awayReplyEnabled,
        "awayReplyText" to user.awayReplyText,
        "awayReplyUntil" to user.awayReplyUntil,
        "publicProfileVersion" to VERSION,
        "updatedAt" to System.currentTimeMillis()
    )

    private var lastSyncKey: String = ""

    /** Idempotent mirror write; identical repeats within the process are skipped. */
    fun sync(user: User) {
        if (user.uid.isBlank()) return
        val map = fields(user)
        val key = user.uid + "|" + map.filterKeys { it != "updatedAt" }.hashCode()
        if (key == lastSyncKey) return
        lastSyncKey = key
        FirebaseFirestore.getInstance().collection(COLLECTION).document(user.uid)
            .set(map, SetOptions.merge())
            .addOnFailureListener { e ->
                // Old rules (before the admin publishes the new ones) have no
                // publicProfiles match, so this fails closed and harmlessly.
                Log.w("PUBLIC_PROFILE", "Mirror sync skipped: ${e.message}")
                if (lastSyncKey == key) lastSyncKey = ""
            }
        if (user.phoneHash.isNotBlank()) syncPhoneIndex(user.phoneHash, user.uid)
    }

    /** Mirror a partial admin/staff change (premium, role, name…) to the public doc. */
    fun syncFields(uid: String, fields: Map<String, Any>) {
        if (uid.isBlank() || fields.isEmpty()) return
        val publicKeys = setOf(
            "name", "username", "profileImageUrl", "coverImageUrl", "bio", "role",
            "isPremium", "premiumPlan", "premiumUntil", "staffRole", "staffTitle",
            "friends", "followers", "following", "followerGrowth"
        )
        val subset = fields.filterKeys { it in publicKeys }
        if (subset.isEmpty()) return
        FirebaseFirestore.getInstance().collection(COLLECTION).document(uid)
            .set(subset + ("updatedAt" to System.currentTimeMillis()), SetOptions.merge())
            .addOnFailureListener { e -> Log.w("PUBLIC_PROFILE", "Partial mirror skipped: ${e.message}") }
    }

    /**
     * Contact discovery index: `phone_index/{hash} -> {uid}`. Rules allow a
     * single-document get for signed-in users but no list/query, so the whole
     * user base's hashes can no longer be dumped with one whereIn query.
     */
    fun syncPhoneIndex(phoneHash: String, uid: String) {
        if (phoneHash.isBlank() || uid.isBlank()) return
        FirebaseFirestore.getInstance().collection("phone_index").document(phoneHash)
            .set(mapOf("uid" to uid, "updatedAt" to System.currentTimeMillis()), SetOptions.merge())
            .addOnFailureListener { e -> Log.w("PHONE_INDEX", "Index write skipped: ${e.message}") }
    }
}
