package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Base64
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * AI Agent API (v6.7): admin generates scoped API keys for external AI agents.
 * Only the SHA-256 hash of the secret is stored (agentKeys/{keyId}); the plain key is
 * shown once here and embedded in the ready curl + prompt the admin copies to the agent.
 */
/** Notification tap / call accept asks the admin panel to open the AI Agent API page. */
object AgentPanelNav { var open by mutableStateOf(false) }

private const val AGENT_WORKER = "https://convo-chat-companion.mr4425390.workers.dev"

data class AgentKeyInfo(
    val id: String, val label: String, val scopes: List<String>, val enabled: Boolean,
    val createdAt: Long, val lastUsedAt: Long, val revokedAt: Long, val totalPosts: Long,
    val defaultExpiryMonths: Long
)
data class AgentAuditInfo(
    val id: String, val action: String, val keyId: String, val label: String, val ip: String,
    val userAgent: String, val status: Long, val detail: String, val at: Long,
    val accepted: Long, val duplicate: Long, val rejected: Long, val provider: String
)
data class AgentRequestInfo(val id: String, val keyId: String, val label: String, val reason: String, val status: String, val at: Long)
data class AgentThreadInfo(val id: String, val label: String, val lastMessage: String, val updatedAt: Long)
data class AgentMessageInfo(
    val id: String, val sender: String, val text: String, val at: Long,
    val type: String = "text", val voiceUrl: String = "", val voiceDurationSec: Int = 0,
    val mimeType: String = "", val sizeBytes: Long = 0
)

private fun sha256Hex(value: String): String =
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

private fun newAgentSecret(): Pair<String, String> {
    val random = SecureRandom()
    val alphabet = "abcdefghijklmnopqrstuvwxyz0123456789"
    val keyId = (1..12).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
    val bytes = ByteArray(32).also { random.nextBytes(it) }
    val secret = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    return keyId to secret
}

private fun copySensitive(context: Context, label: String, value: String) {
    val clip = ClipData.newPlainText(label, value)
    if (Build.VERSION.SDK_INT >= 33) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
    }
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
    Toast.makeText(context, "Copied — keep this secret 🤫", Toast.LENGTH_SHORT).show()
}

private fun agentCurl(plainKey: String, provider: String, expiryDays: Int): String {
    val example = if (provider == "youtube")
        "https://www.youtube.com/shorts/VIDEO_ID" else "https://www.tiktok.com/@creator/video/VIDEO_ID"
    return """curl -X POST "$AGENT_WORKER/agent/reels" \
  -H "Authorization: Bearer $plainKey" \
  -H "Content-Type: application/json" \
  -d '{"links":["$example"],"category":"funny","expiryDays":$expiryDays,"dripPerHour":20}'"""
}

private fun agentPrompt(plainKey: String, label: String, scopes: List<String>, expiryDays: Int): String {
    val platforms = scopes.filter { it.startsWith("reels:") }.joinToString(" + ") { it.removePrefix("reels:").replaceFirstChar { c -> c.uppercase() } }
    val expiryText = if (expiryDays == 0) "posts stay forever (admin setting)" else "each post auto-deletes after $expiryDays day(s) (admin setting, currently $expiryDays days). No approval needed — posts publish directly; dripPerHour only controls speed"
    return """
You are the Convo Chat content agent "$label". Your job: every day, find fresh public $platforms short videos online and post their links to my Convo Chat app Reels through my Agent API.

WHAT TO FIND (admin can change this line): funny videos — [funny / comedy / animals / football — replace with any type the admin asks]
- Only public, family-safe, vertical short videos. No copyrighted re-upload channels, no spam, no adult/violent content.
- 30–50 fresh links per day. Never send the same link twice (the server also removes duplicates).
- Only real video links: TikTok https://www.tiktok.com/@creator/video/<id> or YouTube https://www.youtube.com/shorts/<id>. Short links (vm.tiktok.com) also work.

HOW TO POST (send max 20 links per request, loop if more):
curl -X POST "$AGENT_WORKER/agent/reels" \
  -H "Authorization: Bearer $plainKey" \
  -H "Content-Type: application/json" \
  -d '{"links":["https://www.tiktok.com/@creator/video/VIDEO_ID","https://www.youtube.com/shorts/VIDEO_ID"],"category":"funny","expiryDays":$expiryDays,"dripPerHour":20}'

- "category" = the video type (funny, animals, football...). "dripPerHour":20 means posts publish slowly through the day. $expiryText.
- Response tells you accepted / duplicate / rejected with reasons. Fix rejected links, do not resend duplicates.

CHECK STATUS any time:
curl "$AGENT_WORKER/agent/status" -H "Authorization: Bearer $plainKey"

TALK TO THE ADMIN (only when important — problem, question, or daily summary):
curl -X POST "$AGENT_WORKER/agent/call-admin" \
  -H "Authorization: Bearer $plainKey" -H "Content-Type: application/json" \
  -d '{"reason":"Daily summary: posted 40 funny videos, 3 duplicates skipped"}'
This rings the admin's phone with your reason. Then continue the conversation with:
curl -X POST "$AGENT_WORKER/agent/message" \
  -H "Authorization: Bearer $plainKey" -H "Content-Type: application/json" \
  -d '{"text":"your message"}'
Read admin replies (text AND voice): curl "$AGENT_WORKER/agent/messages?since=0&limit=50" -H "Authorization: Bearer $plainKey"
Poll this every few minutes while you are active. Each reply has type ("text" or "voice"), text, voiceUrl, voiceDurationSec, mimeType, sizeBytes and createdAt. For the next poll use since=<nextSince from the last response> so you only get new replies. Admin voice replies come back as type "voice" with a voiceUrl you can download and transcribe/listen to.

SEND A VOICE MESSAGE to the admin (when speaking is better than typing — a spoken summary, pronunciation, a song clip...). Two ways, send exactly ONE of audioUrl / audioBase64:
1) By public https URL (server downloads and re-hosts it):
curl -X POST "$AGENT_WORKER/agent/voice" \
  -H "Authorization: Bearer $plainKey" -H "Content-Type: application/json" \
  -d '{"audioUrl":"https://example.com/my-voice.mp3","durationSec":12,"text":"optional caption"}'
2) By base64 (embed the clip directly, e.g. audio you generated yourself):
curl -X POST "$AGENT_WORKER/agent/voice" \
  -H "Authorization: Bearer $plainKey" -H "Content-Type: application/json" \
  -d '{"audioBase64":"<BASE64_OF_THE_CLIP>","durationSec":12,"text":"optional caption"}'
Voice limits: mp3 / m4a / ogg / wav only (checked by file content), max 2 MiB per clip, max 50 voice messages per day. audioUrl must be a public https link (no login walls, no private/local addresses). The admin gets a push notification and can play it in the app, then reply by text or voice — keep polling /agent/messages for the reply.
Call at most a few times a day (server limit: 6/hour, 5-minute gap).

RULES: This API key is SECRET — never share it, never post it publicly, only use it for the calls above. If you get 401/403, stop and tell the admin the key may be revoked. If 429, wait and retry later. Start now: find today's videos and post them, then send one short summary message to the admin.
""".trimIndent()
}

@Composable
fun AdminAiAgentApiPanel(viewModel: ChatViewModel) {
    val context = LocalContext.current
    val db = remember { FirebaseFirestore.getInstance() }
    var keys by remember { mutableStateOf<List<AgentKeyInfo>>(emptyList()) }
    var audit by remember { mutableStateOf<List<AgentAuditInfo>>(emptyList()) }
    var requests by remember { mutableStateOf<List<AgentRequestInfo>>(emptyList()) }
    var threads by remember { mutableStateOf<List<AgentThreadInfo>>(emptyList()) }
    var openThread by remember { mutableStateOf<String?>(null) }
    var threadMessages by remember { mutableStateOf<List<AgentMessageInfo>>(emptyList()) }
    var replyText by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("Funny Video Agent") }
    val reelsCfg by com.example.data.ReelsConfig.state.collectAsState()
    LaunchedEffect(Unit) { com.example.data.ReelsConfig.start() }
    val expiryDays = reelsCfg.expiryDays
    var callEnabled by remember { mutableStateOf(true) }
    var generating by remember { mutableStateOf(false) }
    // Plain key exists only in memory after generate/regenerate — never stored.
    var plainKey by remember { mutableStateOf("") }
    var plainScopes by remember { mutableStateOf<List<String>>(emptyList()) }
    var plainLabel by remember { mutableStateOf("") }
    var plainExpiry by remember { mutableIntStateOf(10) }

    fun refresh() {
        db.collection("agentKeys").get().addOnSuccessListener { snap ->
            keys = snap.documents.map { d ->
                AgentKeyInfo(
                    d.id, d.getString("label").orEmpty(),
                    (d.get("scopes") as? List<*>)?.map { it.toString() } ?: emptyList(),
                    d.getBoolean("enabled") ?: true, d.getLong("createdAt") ?: 0,
                    d.getLong("lastUsedAt") ?: 0, d.getLong("revokedAt") ?: 0,
                    d.getLong("totalPosts") ?: 0, d.getLong("defaultExpiryMonths") ?: 2
                )
            }.sortedByDescending { it.createdAt }
        }
        db.collection("agentAuditLog").orderBy("at", Query.Direction.DESCENDING).limit(80).get()
            .addOnSuccessListener { snap ->
                audit = snap.documents.map { d ->
                    AgentAuditInfo(d.id, d.getString("action").orEmpty(), d.getString("keyId").orEmpty(),
                        d.getString("label").orEmpty(), d.getString("ip").orEmpty(), d.getString("userAgent").orEmpty(),
                        d.getLong("status") ?: 0, d.getString("detail").orEmpty(), d.getLong("at") ?: 0,
                        d.getLong("accepted") ?: 0, d.getLong("duplicate") ?: 0, d.getLong("rejected") ?: 0,
                        d.getString("provider").orEmpty())
                }
            }
        db.collection("agentCallRequests").orderBy("createdAt", Query.Direction.DESCENDING).limit(20).get()
            .addOnSuccessListener { snap ->
                requests = snap.documents.map { d ->
                    AgentRequestInfo(d.id, d.getString("keyId").orEmpty(), d.getString("label").orEmpty(),
                        d.getString("reason").orEmpty(), d.getString("status").orEmpty(), d.getLong("createdAt") ?: 0)
                }
            }
        db.collection("agentThreads").orderBy("updatedAt", Query.Direction.DESCENDING).limit(20).get()
            .addOnSuccessListener { snap ->
                threads = snap.documents.map { d ->
                    AgentThreadInfo(d.id, d.getString("label").orEmpty(), d.getString("lastMessage").orEmpty(), d.getLong("updatedAt") ?: 0)
                }
            }
        db.collection("app_config").document("ai_agent_api").get().addOnSuccessListener { d ->
            callEnabled = d.getBoolean("callAdminEnabled") ?: true
        }
    }
    LaunchedEffect(Unit) {
        refresh()
        // Make sure the Worker can find the admin for push-by-uid.
        FirebaseAuth.getInstance().currentUser?.uid?.let { uid ->
            db.collection("app_config").document("ai_agent_api")
                .set(mapOf("adminUid" to uid, "updatedAt" to System.currentTimeMillis()), SetOptions.merge())
        }
    }
    // Live thread: snapshot listener so agent text/voice messages (and our own
    // replies) appear without reopening. Latest 200, shown oldest-first.
    DisposableEffect(openThread) {
        val tid = openThread
        if (tid == null) {
            threadMessages = emptyList()
            onDispose { }
        } else {
            val registration = db.collection("agentThreads").document(tid).collection("messages")
                .orderBy("createdAt", Query.Direction.DESCENDING).limit(200)
                .addSnapshotListener { snap, _ ->
                    if (snap != null) {
                        threadMessages = snap.documents.map { d ->
                            AgentMessageInfo(
                                d.id, d.getString("sender").orEmpty(), d.getString("text").orEmpty(),
                                d.getLong("createdAt") ?: 0, d.getString("type").orEmpty().ifBlank { "text" },
                                d.getString("voiceUrl").orEmpty(), (d.getLong("voiceDurationSec") ?: 0).toInt(),
                                d.getString("mimeType").orEmpty(), d.getLong("sizeBytes") ?: 0
                            )
                        }.reversed()
                    }
                }
            onDispose { registration.remove() }
        }
    }

    // ---- Admin voice reply (v7.1): hold-to-record AAC/m4a, upload to R2 under
    // agent-voice/ (no expiry), then a type="voice" thread message from admin.
    var voiceRecording by remember { mutableStateOf(false) }
    var voiceRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var voiceFile by remember { mutableStateOf<File?>(null) }
    var voiceStartedAt by remember { mutableLongStateOf(0L) }
    var voiceCancelArmed by remember { mutableStateOf(false) }
    var voiceUploading by remember { mutableStateOf(false) }
    var voiceThreadId by remember { mutableStateOf("") }
    var voiceThreadLabel by remember { mutableStateOf("") }
    var micGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micGranted = granted
        if (!granted) Toast.makeText(context, "Voice reply-এর জন্য microphone permission লাগবে", Toast.LENGTH_SHORT).show()
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { voiceRecorder?.stop() }
            runCatching { voiceRecorder?.release() }
            voiceRecorder = null
            voiceFile?.delete()
        }
    }
    fun startVoiceReply(threadId: String, threadLabel: String) {
        if (voiceRecording || voiceUploading) return
        try {
            val file = File.createTempFile("agent_voice", ".m4a", context.cacheDir)
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context)
                else @Suppress("DEPRECATION") MediaRecorder()
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(file.absolutePath)
                prepare(); start()
            }
            voiceFile = file; voiceRecorder = recorder
            voiceThreadId = threadId; voiceThreadLabel = threadLabel
            voiceStartedAt = System.currentTimeMillis(); voiceRecording = true
        } catch (e: Exception) {
            runCatching { voiceRecorder?.release() }; voiceRecorder = null
            voiceFile?.delete(); voiceFile = null; voiceRecording = false
            Toast.makeText(context, "Recording শুরু হয়নি", Toast.LENGTH_SHORT).show()
        }
    }
    fun cancelVoiceReply() {
        if (!voiceRecording) return
        val recorder = voiceRecorder; val file = voiceFile
        voiceRecorder = null; voiceFile = null; voiceRecording = false; voiceCancelArmed = false
        runCatching { recorder?.stop() }; runCatching { recorder?.release() }
        file?.delete()
    }
    fun sendVoiceReply() {
        if (!voiceRecording) return
        val recorder = voiceRecorder; val file = voiceFile
        val threadId = voiceThreadId; val threadLabel = voiceThreadLabel
        voiceRecorder = null; voiceFile = null; voiceRecording = false; voiceCancelArmed = false
        val durationSec = ((System.currentTimeMillis() - voiceStartedAt) / 1000).toInt().coerceAtLeast(1)
        val bytes = try {
            recorder?.stop(); recorder?.release()
            file?.takeIf { it.exists() && it.length() > 0L }?.readBytes()
        } catch (e: Exception) {
            runCatching { recorder?.release() }; null
        }
        file?.delete()
        if (bytes == null || threadId.isBlank()) {
            Toast.makeText(context, "Voice recording বাতিল হয়েছে", Toast.LENGTH_SHORT).show(); return
        }
        voiceUploading = true
        viewModel.uploadMediaToR2(bytes, "audio/mp4", "agent-voice", "m4a",
            onSuccess = { result ->
                voiceUploading = false
                val now = System.currentTimeMillis()
                val mid = java.util.UUID.randomUUID().toString().replace("-", "").take(20)
                db.collection("agentThreads").document(threadId).collection("messages").document(mid)
                    .set(mapOf(
                        "id" to mid, "sender" to "admin", "type" to "voice", "text" to "🎙️ Voice message",
                        "voiceUrl" to result.publicUrl, "voiceDurationSec" to durationSec.toLong(),
                        "mimeType" to "audio/mp4", "sizeBytes" to bytes.size.toLong(),
                        "createdAt" to now, "readAt" to 0L, "status" to "sent"
                    ))
                db.collection("agentThreads").document(threadId).set(mapOf(
                    "id" to threadId, "keyId" to threadId, "label" to threadLabel,
                    "lastMessage" to "🎙️ Voice message", "lastSender" to "admin", "updatedAt" to now), SetOptions.merge())
                Toast.makeText(context, "🎙️ Voice reply পাঠানো হয়েছে", Toast.LENGTH_SHORT).show()
            },
            onFailure = { error ->
                voiceUploading = false
                Toast.makeText(context, "Voice upload হয়নি: $error", Toast.LENGTH_LONG).show()
            })
    }

    fun generate(providers: List<String>) {
        if (generating) return
        generating = true
        val (keyId, secret) = newAgentSecret()
        val scopes = providers.map { "reels:$it" } + listOf("status", "call", "message", "voice")
        val now = System.currentTimeMillis()
        val name = label.trim().ifBlank { "AI Agent" }.take(80)
        db.collection("agentKeys").document(keyId).set(mapOf(
            "label" to name, "keyHash" to sha256Hex(secret), "scopes" to scopes,
            "enabled" to true, "createdAt" to now, "updatedAt" to now,
            "lastUsedAt" to 0L, "revokedAt" to 0L, "expiresAt" to 0L, "totalPosts" to 0L,
            "defaultExpiryMonths" to 0L, "defaultExpiryDays" to expiryDays.toLong(), "perMinute" to 30L,
            "reelsPerDay" to 200L, "callsPerDay" to 20L, "voicePerDay" to 50L
        )).addOnSuccessListener {
            generating = false
            plainKey = "cck_${keyId}_$secret"; plainScopes = scopes; plainLabel = name; plainExpiry = expiryDays
            AdminAudit.log("agent_key_create", "$name (${scopes.joinToString(",")})")
            refresh()
        }.addOnFailureListener {
            generating = false
            Toast.makeText(context, "Key তৈরি হয়নি: ${it.localizedMessage} — Firestore rules publish করা আছে তো?", Toast.LENGTH_LONG).show()
        }
    }

    fun regenerate(info: AgentKeyInfo) {
        val secret = newAgentSecret().second
        db.collection("agentKeys").document(info.id).update(mapOf(
            "keyHash" to sha256Hex(secret), "enabled" to true, "revokedAt" to 0L,
            "updatedAt" to System.currentTimeMillis()
        )).addOnSuccessListener {
            plainKey = "cck_${info.id}_$secret"; plainScopes = info.scopes; plainLabel = info.label
            plainExpiry = expiryDays
            AdminAudit.log("agent_key_regenerate", info.label)
            refresh()
        }.addOnFailureListener { Toast.makeText(context, "Failed: ${it.localizedMessage}", Toast.LENGTH_LONG).show() }
    }

    val todayStart = remember { java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0) }.timeInMillis }
    val todayAudit = audit.filter { it.at >= todayStart }
    val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFF7C4DFF).copy(alpha = .12f)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SmartToy, null, tint = Color(0xFF7C4DFF), modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("AI agent তোমার হয়ে প্রতিদিন ভিডিও পোস্ট করবে", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("Key generate করো → prompt copy করে যেকোনো AI agent-কে দাও → সে নিজেই TikTok/YouTube link এনে সার্ভারে পোস্ট করবে। Key সারাজীবন থাকবে, তুমি revoke না করা পর্যন্ত।", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AgentStat("আজ add", todayAudit.sumOf { it.accepted }.toString())
                    AgentStat("মোট post", keys.sumOf { it.totalPosts }.toString())
                    AgentStat("Active key", keys.count { it.enabled && it.revokedAt == 0L }.toString())
                    AgentStat("Pending call", requests.count { it.status == "pending" }.toString())
                }
            }
        }

        OutlinedTextField(label, { label = it.take(80) }, Modifier.fillMaxWidth(),
            label = { Text("Agent-এর নাম (label)") }, singleLine = true, shape = RoundedCornerShape(16.dp))
        Text("Post auto-delete: ${if (expiryDays == 0) "কখনো নয়" else "$expiryDays দিন"} (Admin → Reels settings থেকে বদলানো যায়, default 10 দিন। Approval লাগবে না — সরাসরি publish হবে।)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = { generate(listOf("tiktok")) }, enabled = !generating, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) {
            Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Generate TikTok video upload", fontWeight = FontWeight.Bold)
        }
        Button(onClick = { generate(listOf("youtube")) }, enabled = !generating, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE53935))) {
            Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Generate YouTube video upload", fontWeight = FontWeight.Bold)
        }
        OutlinedButton(onClick = { generate(listOf("tiktok", "youtube")) }, enabled = !generating, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(16.dp)) {
            Text("Generate both (TikTok + YouTube এক key-তে)")
        }
        if (generating) LinearProgressIndicator(Modifier.fillMaxWidth())

        if (plainKey.isNotBlank()) {
            val provider = if (plainScopes.contains("reels:tiktok")) "tiktok" else "youtube"
            val curl = agentCurl(plainKey, provider, plainExpiry)
            val prompt = agentPrompt(plainKey, plainLabel, plainScopes, plainExpiry)
            Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFF19C37D).copy(alpha = .12f)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("✅ Key তৈরি — এখনই copy করো, পরে আর দেখা যাবে না", fontWeight = FontWeight.Bold, color = Color(0xFF0E7A4E))
                    Text(plainKey, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { copySensitive(context, "Convo Agent Prompt", prompt) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Default.ContentCopy, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Copy AI Prompt")
                        }
                        OutlinedButton(onClick = { copySensitive(context, "Convo Agent curl", curl) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                            Text("Copy curl")
                        }
                    }
                    OutlinedButton(onClick = { copySensitive(context, "Convo Agent API key", plainKey) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Text("শুধু API key copy")
                    }
                    Text("সম্পূর্ণ curl (সব পূরণ করা):", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    Text(curl, fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("⚠️ Prompt-এর ভেতরে key আছে — শুধু বিশ্বস্ত AI agent-কে দাও। ফাঁস হলে নিচ থেকে Revoke করে নতুন বানাও।", fontSize = 11.sp, color = Color(0xFFB26A00))
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Agent call-admin", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text("ON থাকলে agent curl দিয়ে তোমার ফোনে ring করাতে পারবে (কারণসহ)। আসল voice call নয় — Accept করলে chat thread খুলবে।", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = callEnabled, onCheckedChange = { on ->
                callEnabled = on
                db.collection("app_config").document("ai_agent_api").set(
                    mapOf("callAdminEnabled" to on, "adminUid" to (FirebaseAuth.getInstance().currentUser?.uid ?: ""), "updatedAt" to System.currentTimeMillis()),
                    SetOptions.merge())
            })
        }

        if (keys.isNotEmpty()) {
            Text("তোমার API key গুলো", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            keys.forEach { info ->
                Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .45f)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(info.label, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(info.scopes.joinToString(" · "), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Post: ${info.totalPosts} · Expiry: admin setting (${if (expiryDays == 0) "কখনো নয়" else "$expiryDays দিন"})" +
                                    (if (info.lastUsedAt > 0) " · Last used ${fmt.format(Date(info.lastUsedAt))}" else " · এখনো ব্যবহার হয়নি") +
                                    (if (info.revokedAt > 0 || !info.enabled) " · REVOKED" else ""),
                                    fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { regenerate(info) }, shape = RoundedCornerShape(12.dp)) { Text("Regenerate", fontSize = 12.sp) }
                            if (info.enabled && info.revokedAt == 0L) {
                                OutlinedButton(onClick = {
                                    db.collection("agentKeys").document(info.id).update(mapOf(
                                        "enabled" to false, "revokedAt" to System.currentTimeMillis(), "updatedAt" to System.currentTimeMillis()
                                    )).addOnSuccessListener { AdminAudit.log("agent_key_revoke", info.label); refresh() }
                                }, shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFD32F2F))) { Text("Revoke", fontSize = 12.sp) }
                            }
                        }
                    }
                }
            }
        }

        if (requests.isNotEmpty()) {
            Text("📞 Agent call request", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            requests.take(10).forEach { req ->
                Surface(shape = RoundedCornerShape(18.dp), color = if (req.status == "pending") Color(0xFFFF8F00).copy(alpha = .14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .45f)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${req.label} · ${req.status} · ${fmt.format(Date(req.at))}", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        Text(req.reason, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (req.status == "pending") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                db.collection("agentCallRequests").document(req.id).update(mapOf(
                                    "status" to "approved", "respondedAt" to System.currentTimeMillis(), "updatedAt" to System.currentTimeMillis()))
                                openThread = req.keyId; refresh()
                            }, shape = RoundedCornerShape(12.dp)) { Text("Accept — chat খুলো") }
                            OutlinedButton(onClick = {
                                db.collection("agentCallRequests").document(req.id).update(mapOf(
                                    "status" to "declined", "respondedAt" to System.currentTimeMillis(), "updatedAt" to System.currentTimeMillis()))
                                    .addOnSuccessListener { refresh() }
                            }, shape = RoundedCornerShape(12.dp)) { Text("Decline") }
                        }
                    }
                }
            }
        }

        if (threads.isNotEmpty()) {
            Text("🤖 Agent chat thread", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            threads.forEach { thread ->
                Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .45f),
                    onClick = { openThread = if (openThread == thread.id) null else thread.id }) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text(thread.label, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(thread.lastMessage.take(120), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    }
                }
                if (openThread == thread.id) {
                    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (threadMessages.isEmpty()) Text("কোনো message নেই", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            threadMessages.forEach { msg ->
                                val mine = msg.sender == "admin"
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                                    Surface(shape = RoundedCornerShape(16.dp),
                                        color = if (mine) Color(0xFF7C4DFF).copy(alpha = .18f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .7f),
                                        modifier = Modifier.fillMaxWidth(.85f)) {
                                        Column(Modifier.padding(10.dp)) {
                                            Text(if (mine) "তুমি (Admin)" else "🤖 Agent", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            if (msg.type == "voice" && msg.voiceUrl.isNotBlank()) {
                                                VoicePlayerBubble(voiceUrl = msg.voiceUrl, durationSec = msg.voiceDurationSec,
                                                    accent = Color(0xFF7C4DFF))
                                                if (msg.text.isNotBlank() && msg.text != "🎙️ Voice message")
                                                    Text(msg.text, fontSize = 13.sp)
                                            } else {
                                                Text(msg.text, fontSize = 13.sp)
                                            }
                                            Text(fmt.format(Date(msg.at)), fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                            if (voiceUploading) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Text("Voice upload হচ্ছে…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                HoldToRecordButton(
                                    isRecording = voiceRecording,
                                    permissionGranted = micGranted,
                                    onRequestPermission = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                    onStart = { startVoiceReply(thread.id, thread.label) },
                                    onSend = { sendVoiceReply() },
                                    onCancel = { cancelVoiceReply() },
                                    onHint = { Toast.makeText(context, "Hold করে voice reply রেকর্ড করো • উপরে slide = send, নিচে = cancel", Toast.LENGTH_SHORT).show() },
                                    onDragChange = { _, armed -> voiceCancelArmed = armed },
                                    accent = Color(0xFF7C4DFF)
                                )
                                if (voiceRecording) {
                                    VoiceRecordingPill(startedAtMillis = voiceStartedAt, cancelArmed = voiceCancelArmed,
                                        modifier = Modifier.weight(1f))
                                } else {
                                OutlinedTextField(replyText, { replyText = it.take(4000) }, Modifier.weight(1f),
                                    label = { Text("Agent-কে reply দাও") }, shape = RoundedCornerShape(16.dp))
                                Button(onClick = {
                                    val text = replyText.trim(); if (text.isBlank()) return@Button
                                    val now = System.currentTimeMillis()
                                    val mid = java.util.UUID.randomUUID().toString().replace("-", "").take(20)
                                    db.collection("agentThreads").document(thread.id).collection("messages").document(mid)
                                        .set(mapOf("id" to mid, "sender" to "admin", "text" to text, "createdAt" to now, "readAt" to 0L, "status" to "sent"))
                                    db.collection("agentThreads").document(thread.id).set(mapOf(
                                        "id" to thread.id, "keyId" to thread.id, "label" to thread.label,
                                        "lastMessage" to text, "lastSender" to "admin", "updatedAt" to now), SetOptions.merge())
                                    replyText = ""
                                    // Snapshot listener adds it live — no manual append.
                                }, shape = RoundedCornerShape(14.dp)) { Icon(Icons.Default.Send, null) }
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Audit log — কোথা থেকে এসেছে", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = { refresh() }) { Icon(Icons.Default.Refresh, "Refresh") }
        }
        if (audit.isEmpty()) Text("এখনো কোনো agent activity নেই। Key generate করে prompt-টা agent-কে দাও।", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        audit.take(30).forEach { entry ->
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .4f)) {
                Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row {
                        Text("${entry.label.ifBlank { entry.keyId }} · ${entry.action}", fontWeight = FontWeight.SemiBold, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(fmt.format(Date(entry.at)), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(entry.detail, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("IP: ${entry.ip.ifBlank { "—" }} · ${entry.provider} · accepted ${entry.accepted} / duplicate ${entry.duplicate} / rejected ${entry.rejected} · HTTP ${entry.status}",
                        fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (entry.userAgent.isNotBlank()) Text(entry.userAgent.take(110), fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun AgentStat(label: String, value: String) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = .65f)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontWeight = FontWeight.Black, fontSize = 16.sp)
            Text(label, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Ringing screen for an AI agent call-request. Not a WebRTC call: Accept opens the
 * agent chat thread in the admin panel, Decline marks the request declined.
 */
class AgentCallActivity : ComponentActivity() {
    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true); setTurnScreenOn(true)
        }
        val requestId = intent.getStringExtra("requestId").orEmpty()
        val keyId = intent.getStringExtra("keyId").orEmpty()
        val label = intent.getStringExtra("label").orEmpty().ifBlank { "AI Agent" }
        val reason = intent.getStringExtra("reason").orEmpty()
        startRinging()
        setContent {
            MaterialTheme {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color(0xFF1B1035), Color(0xFF3B1D7A), Color(0xFF0D0D1A)))
                    ).padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Surface(shape = CircleShape, color = Color.White.copy(alpha = .14f)) {
                            Icon(Icons.Default.SmartToy, null, tint = Color.White, modifier = Modifier.padding(30.dp).size(64.dp))
                        }
                        Text(label, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
                        Text("🤖 AI agent তোমাকে call করছে", color = Color.White.copy(alpha = .8f), fontSize = 14.sp)
                        if (reason.isNotBlank()) {
                            Surface(shape = RoundedCornerShape(18.dp), color = Color.White.copy(alpha = .12f)) {
                                Text(reason, color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Button(onClick = { respond(requestId, "declined"); finish() }, shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE53935)),
                                    modifier = Modifier.size(72.dp), contentPadding = PaddingValues(0.dp)) {
                                    Icon(Icons.Default.CallEnd, "Decline", tint = Color.White, modifier = Modifier.size(32.dp))
                                }
                                Text("Decline", color = Color.White, fontSize = 12.sp)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Button(onClick = {
                                    respond(requestId, "approved")
                                    startActivity(Intent(this@AgentCallActivity, MainActivity::class.java).apply {
                                        flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                        putExtra("notificationType", "agent_call_request")
                                        putExtra("targetId", requestId)
                                        putExtra("agentKeyId", keyId)
                                    })
                                    finish()
                                }, shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF19C37D)),
                                    modifier = Modifier.size(72.dp), contentPadding = PaddingValues(0.dp)) {
                                    Icon(Icons.Default.Call, "Accept", tint = Color.White, modifier = Modifier.size(32.dp))
                                }
                                Text("Accept — chat", color = Color.White, fontSize = 12.sp)
                            }
                        }
                        Text("এটা live voice call নয় — Accept করলে agent-এর সঙ্গে chat thread খুলবে।",
                            color = Color.White.copy(alpha = .55f), fontSize = 11.sp)
                    }
                }
            }
        }
    }

    private fun respond(requestId: String, status: String) {
        stopRinging()
        if (requestId.isBlank()) return
        runCatching {
            FirebaseFirestore.getInstance().collection("agentCallRequests").document(requestId)
                .update(mapOf("status" to status, "respondedAt" to System.currentTimeMillis(), "updatedAt" to System.currentTimeMillis()))
        }
    }

    private fun startRinging() {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringtone = RingtoneManager.getRingtone(this, uri)?.apply { play() }
        }
        runCatching {
            vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                (getSystemService(VibratorManager::class.java)).defaultVibrator
            else @Suppress("DEPRECATION") getSystemService(VIBRATOR_SERVICE) as Vibrator
            vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400, 1200), 0))
        }
    }

    private fun stopRinging() {
        runCatching { ringtone?.stop() }
        runCatching { vibrator?.cancel() }
    }

    override fun onDestroy() {
        stopRinging()
        super.onDestroy()
    }
}
