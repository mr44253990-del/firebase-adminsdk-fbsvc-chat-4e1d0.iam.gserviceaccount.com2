package com.example.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.AppDatabase
import com.example.data.CachedMessage
import com.example.data.Message
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Device-local scheduled message queue. The alarm only wakes the app; the receiver
 * writes the same RTDB Message shape used by ChatViewModel. No secrets are stored.
 */
object ScheduledMessageManager {
    private const val PREFS = "scheduled_messages_v1"
    private const val IDS = "ids"
    private const val PREFIX = "message_"

    fun schedule(
        context: Context,
        senderId: String,
        senderName: String,
        senderUsername: String,
        recipientUid: String,
        chatId: String,
        text: String,
        triggerAt: Long,
        expiresAt: Long = 0L
    ): String {
        val id = UUID.randomUUID().toString()
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ids = prefs.getStringSet(IDS, emptySet()).orEmpty().toMutableSet().apply { add(id) }
        prefs.edit()
            .putStringSet(IDS, ids)
            .putString(PREFIX + id + "_senderId", senderId)
            .putString(PREFIX + id + "_senderName", senderName)
            .putString(PREFIX + id + "_senderUsername", senderUsername)
            .putString(PREFIX + id + "_recipientUid", recipientUid)
            .putString(PREFIX + id + "_chatId", chatId)
            .putString(PREFIX + id + "_text", text.trim().take(10000))
            .putLong(PREFIX + id + "_triggerAt", triggerAt)
            .putLong(PREFIX + id + "_expiresAt", expiresAt)
            .apply()

        arm(context, id, triggerAt)
        return id
    }

    /** (Re)arm the wake-up alarm for one queued message. */
    internal fun arm(context: Context, id: String, triggerAt: Long) {
        val intent = Intent(context, ScheduledMessageReceiver::class.java).apply {
            action = ScheduledMessageReceiver.ACTION_SEND_SCHEDULED
            putExtra(ScheduledMessageReceiver.EXTRA_ID, id)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarm = context.getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        } else {
            alarm.set(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        }
    }

    /**
     * v6.2: alarms do not survive a reboot, so re-arm every queued message on boot
     * and on app start. Anything already due while the phone was off fires shortly
     * after boot instead of being silently lost.
     */
    fun rescheduleAll(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ids = prefs.getStringSet(IDS, emptySet()).orEmpty()
        val now = System.currentTimeMillis()
        ids.forEach { id ->
            val triggerAt = prefs.getLong(PREFIX + id + "_triggerAt", 0L)
            if (triggerAt > 0L) arm(context, id, if (triggerAt <= now) now + 15_000L else triggerAt)
        }
    }

    /** Count a failed send attempt; returns the new attempt number. */
    internal fun bumpAttempts(context: Context, id: String): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val next = prefs.getInt(PREFIX + id + "_attempts", 0) + 1
        prefs.edit().putInt(PREFIX + id + "_attempts", next).apply()
        return next
    }

    fun cancel(context: Context, id: String) {
        val intent = Intent(context, ScheduledMessageReceiver::class.java).apply {
            action = ScheduledMessageReceiver.ACTION_SEND_SCHEDULED
            putExtra(ScheduledMessageReceiver.EXTRA_ID, id)
        }
        context.getSystemService(AlarmManager::class.java).cancel(
            PendingIntent.getBroadcast(
                context,
                id.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        remove(context, id)
    }

    internal fun remove(context: Context, id: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ids = prefs.getStringSet(IDS, emptySet()).orEmpty().toMutableSet().apply { remove(id) }
        prefs.edit().putStringSet(IDS, ids)
            .remove(PREFIX + id + "_senderId")
            .remove(PREFIX + id + "_senderName")
            .remove(PREFIX + id + "_senderUsername")
            .remove(PREFIX + id + "_recipientUid")
            .remove(PREFIX + id + "_chatId")
            .remove(PREFIX + id + "_text")
            .remove(PREFIX + id + "_triggerAt")
            .remove(PREFIX + id + "_expiresAt")
            .remove(PREFIX + id + "_attempts")
            .apply()
    }

    internal fun read(context: Context, id: String): Map<String, Any> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return mapOf(
            "senderId" to (prefs.getString(PREFIX + id + "_senderId", "") ?: ""),
            "senderName" to (prefs.getString(PREFIX + id + "_senderName", "") ?: ""),
            "senderUsername" to (prefs.getString(PREFIX + id + "_senderUsername", "") ?: ""),
            "recipientUid" to (prefs.getString(PREFIX + id + "_recipientUid", "") ?: ""),
            "chatId" to (prefs.getString(PREFIX + id + "_chatId", "") ?: ""),
            "text" to (prefs.getString(PREFIX + id + "_text", "") ?: ""),
            "triggerAt" to prefs.getLong(PREFIX + id + "_triggerAt", 0L),
            "expiresAt" to prefs.getLong(PREFIX + id + "_expiresAt", 0L)
        )
    }
}

class ScheduledMessageReceiver : android.content.BroadcastReceiver() {
    companion object {
        const val ACTION_SEND_SCHEDULED = "com.ebchat.action.SEND_SCHEDULED_MESSAGE"
        const val EXTRA_ID = "scheduledMessageId"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_SEND_SCHEDULED) return
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        val pending = goAsync()
        val data = ScheduledMessageManager.read(context, id)
        val senderId = data["senderId"] as String
        val recipientUid = data["recipientUid"] as String
        val chatId = data["chatId"] as String
        val text = data["text"] as String
        if (senderId.isBlank() || recipientUid.isBlank() || chatId.isBlank() || text.isBlank()) {
            ScheduledMessageManager.remove(context, id)
            pending.finish()
            return
        }
        // v6.2: never send as a different account than the one that scheduled it.
        // If another account is signed in (or none), keep the message queued and
        // try again later instead of sending from the wrong identity or dropping it.
        val signedInUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
        if (signedInUid != senderId) {
            ScheduledMessageManager.arm(context, id, System.currentTimeMillis() + 30 * 60_000L)
            pending.finish()
            return
        }
        val message = mapOf(
            "messageId" to id,
            "senderId" to senderId,
            "senderName" to (data["senderName"] as String),
            "senderUsername" to (data["senderUsername"] as String),
            "text" to text,
            "timestamp" to System.currentTimeMillis(),
            "edited" to false,
            "deliveredToRecipient" to false,
            "seenByRecipient" to false,
            "expiresAt" to (data["expiresAt"] as Long)
        )
        val database = com.google.firebase.database.FirebaseDatabase.getInstance()
        val chatRef = database.getReference("chats").child(chatId)
        chatRef.child("members").updateChildren(mapOf(senderId to true, recipientUid to true))
        chatRef.child("messages").child(id).setValue(message).addOnCompleteListener {
            if (it.isSuccessful) {
                // Atomic increment: the old get-then-set lost counts under races.
                database.getReference("unread_counts").child(recipientUid).child(senderId)
                    .setValue(com.google.firebase.database.ServerValue.increment(1))
                database.getReference("notifications").child(recipientUid).setValue(
                    mapOf("senderId" to senderId, "senderName" to data["senderName"], "text" to text, "timestamp" to System.currentTimeMillis())
                )
                ScheduledMessageManager.remove(context, id)
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val cached = Message(
                            messageId = id,
                            senderId = senderId,
                            senderName = data["senderName"] as String,
                            senderUsername = data["senderUsername"] as String,
                            text = text,
                            timestamp = message["timestamp"] as Long,
                            expiresAt = data["expiresAt"] as Long
                        )
                        AppDatabase.getDatabase(context).cacheDao()
                            .insertMessage(CachedMessage.fromMessage(cached, chatId))
                    } catch (_: Exception) {
                    } finally {
                        pending.finish()
                    }
                }
            } else {
                // v6.2: a failed send used to delete the message silently. Keep it
                // queued and retry with back-off (5 tries), then give up.
                val attempts = ScheduledMessageManager.bumpAttempts(context, id)
                if (attempts >= 5) {
                    ScheduledMessageManager.remove(context, id)
                } else {
                    ScheduledMessageManager.arm(context, id, System.currentTimeMillis() + attempts * 5 * 60_000L)
                }
                pending.finish()
            }
        }
    }
}

fun Context.scheduleMessage(
    senderId: String,
    senderName: String,
    senderUsername: String,
    recipientUid: String,
    chatId: String,
    text: String,
    triggerAt: Long,
    expiresAt: Long = 0L
): String = ScheduledMessageManager.schedule(this, senderId, senderName, senderUsername, recipientUid, chatId, text, triggerAt, expiresAt)


/** Re-arms scheduled-message alarms after a reboot (alarms are cleared by Android). */
class ScheduledBootReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            ScheduledMessageManager.rescheduleAll(context)
        }
    }
}
