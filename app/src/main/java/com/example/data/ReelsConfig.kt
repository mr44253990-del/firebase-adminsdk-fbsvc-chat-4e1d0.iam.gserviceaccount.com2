package com.example.data

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Global Reels settings (v6.9), stored at Firestore `app_config/reels`:
 *  - blurEnabled: blurred fill behind landscape/letterboxed reels
 *    (off = plain black bars) for every user.
 *  - expiryDays: default lifetime for imported reels (10 days default,
 *    0 = never expire).
 *
 * The Worker reads the same doc (default expiry + embed blur), the app
 * listens live so an admin change applies without an app update.
 */
object ReelsConfig {
    data class Config(
        val blurEnabled: Boolean = true,
        val expiryDays: Int = 10
    )

    private val _state = MutableStateFlow(Config())
    val state: StateFlow<Config> = _state.asStateFlow()

    @Volatile
    private var started = false

    /** Idempotent: safe to call from every Reels/Admin entry point. */
    fun start() {
        if (started) return
        started = true
        runCatching {
            FirebaseFirestore.getInstance()
                .collection("app_config")
                .document("reels")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot == null || !snapshot.exists()) return@addSnapshotListener
                    val blur = snapshot.getBoolean("blurEnabled")
                        ?: snapshot.getBoolean("blur")
                        ?: true
                    val days = (snapshot.get("expiryDays") as? Number)?.toInt() ?: 10
                    _state.value = Config(
                        blurEnabled = blur,
                        expiryDays = days.coerceIn(0, 365)
                    )
                }
        }.onFailure { started = false }
    }

    /** Admin save: merge-set so other keys in the doc survive. */
    fun save(blurEnabled: Boolean, expiryDays: Int) {
        val next = Config(blurEnabled, expiryDays.coerceIn(0, 365))
        _state.value = next // optimistic; listener confirms
        runCatching {
            FirebaseFirestore.getInstance()
                .collection("app_config")
                .document("reels")
                .set(
                    mapOf(
                        "blurEnabled" to next.blurEnabled,
                        "expiryDays" to next.expiryDays.toLong()
                    ),
                    SetOptions.merge()
                )
        }
    }
}
