package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TextButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.ReelLinks
import com.example.data.ReelsConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Admin Reels Library (v6.5): paste/import YouTube + TikTok (+Vimeo/Dailymotion)
 * links, drip-publish them through the Worker queue, and approve user submissions.
 * Embed-only — nothing is downloaded or re-hosted.
 *
 * NOTE: no verticalScroll here; the Admin page already scrolls (nested scroll fix).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminReelsImportScreen(viewModel: ChatViewModel, onClose: () -> Unit = {}, embedded: Boolean = false) {
    val context = LocalContext.current
    val importState by viewModel.adminReelImportState.collectAsState()
    var links by remember { mutableStateOf("") }
    var postEverywhere by remember { mutableStateOf(false) }
    var dripPerHour by remember { mutableFloatStateOf(0f) }
    var category by remember { mutableStateOf("") }
    var showHelp by remember { mutableStateOf(false) }
    var queueFilter by remember { mutableStateOf("queued") }
    // Import expiry in DAYS (v6.9); null = follow the global config default.
    var expiryDaysChoice by remember { mutableStateOf<Int?>(null) }
    val reelsConfig by ReelsConfig.state.collectAsState()
    val expiryDays = expiryDaysChoice ?: reelsConfig.expiryDays
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.loadReelQueue(); ReelsConfig.start() }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val content = stream.readBytes().decodeToString()
                require(content.length <= 2_000_000) { "TXT file must be 2 MB or smaller" }
                links = content
            }
        }.onFailure { links = "# Could not read file: ${it.localizedMessage ?: "unknown error"}" }
    }
    val sample = """# One link per line — YouTube / TikTok / Vimeo / Dailymotion
https://www.youtube.com/shorts/TwkpeQZvIHE
https://www.youtube.com/watch?v=VIDEO_ID
https://www.tiktok.com/@user/video/7234567890123456789
https://vm.tiktok.com/ZMabc123/
# Blank lines and lines beginning with # are ignored
""".trimIndent()
    val detected = remember(links) {
        links.lineSequence().flatMap { ReelLinks.extractUrls(it).asSequence() }.distinct().count()
    }
    val pendingCount = importState.queue.count { it.status == "pending_review" }
    val queuedCount = importState.queue.count { it.status == "queued" }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Header — gradient glass hero so the library is unmissable in Admin.
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF6C4DFF), Color(0xFFFF2C83), Color(0xFFFF7A18))))
                .padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = Color.White.copy(alpha = .22f)) {
                    Icon(Icons.Default.SmartDisplay, null, tint = Color.White, modifier = Modifier.padding(11.dp).size(26.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Admin Reels Library", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                    Text(
                        "YouTube + TikTok লিংক import করুন — embed হিসেবে Reels-এ যাবে, download/re-host হবে না।",
                        color = Color.White.copy(alpha = .88f), fontSize = 12.sp
                    )
                    Text(
                        "$pendingCount pending review • $queuedCount queued",
                        color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold
                    )
                }
                if (!embedded) {
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Close", tint = Color.White) }
                }
            }
        }

        // Global Reels config (v6.9): applies to সব user, live via Firestore.
        GlassCard {
            Text("Reels settings • সবার জন্য", fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ঝাপসা fill (blur)", fontWeight = FontWeight.Bold)
                    Text(
                        if (reelsConfig.blurEnabled) "Landscape ভিডিওর পাশে ঝাপসা background"
                        else "Off — পাশে কালো bar (black bars)",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = reelsConfig.blurEnabled,
                    onCheckedChange = { ReelsConfig.save(it, reelsConfig.expiryDays) }
                )
            }
            Spacer(Modifier.height(10.dp))
            Text("Default expiry • নতুন import কতদিন থাকবে", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(
                "সময় শেষ হলে auto মুছে যাবে। 0 = কখনো নয়।",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 3, 7, 10, 15, 30, 60).forEach { days ->
                    FilterChip(
                        selected = reelsConfig.expiryDays == days,
                        onClick = { ReelsConfig.save(reelsConfig.blurEnabled, days) },
                        label = { Text(if (days == 0) "Never" else "$days দিন", fontSize = 11.sp) }
                    )
                }
            }
        }

        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CloudUpload, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Up to 500 links per import • একবারে ৫০০ লিংক", fontWeight = FontWeight.Bold)
                    Text(
                        "Duplicates are skipped automatically and re-import never wipes likes/comments/views. " +
                            "Short TikTok links (vm./vt.) are resolved on the server.",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        OutlinedTextField(
            value = links,
            onValueChange = { links = it.take(2_000_000) },
            modifier = Modifier.fillMaxWidth().height(190.dp),
            label = { Text("Links / লিংক (one per line)") },
            placeholder = { Text("https://www.tiktok.com/@user/video/…\nhttps://www.youtube.com/shorts/…") },
            supportingText = { Text("$detected link(s) detected") },
            minLines = 6,
            shape = RoundedCornerShape(20.dp)
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            FilledTonalButton(onClick = { filePicker.launch(arrayOf("text/plain", "text/*")) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.CloudUpload, null); Spacer(Modifier.width(6.dp)); Text("Choose .txt")
            }
            OutlinedButton(onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Convo Reels TXT format", sample))
                Toast.makeText(context, "Demo format copied", Toast.LENGTH_SHORT).show()
            }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.ContentCopy, null); Spacer(Modifier.width(6.dp)); Text("Copy demo")
            }
        }

        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Post Everywhere", fontWeight = FontWeight.Bold)
                    Text(
                        if (postEverywhere) "Home feed-এও দেখাবে" else "শুধু Reels library-তে থাকবে (default)",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = postEverywhere, onCheckedChange = { postEverywhere = it })
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Timer, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (dripPerHour < 1f) "Drip: publish immediately • এখনই publish"
                        else "Drip: ${dripPerHour.toInt()} per hour • ঘণ্টায় ${dripPerHour.toInt()}টি",
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Queued items publish automatically (Worker cron trigger লাগবে). 0 = এখনই।",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Slider(
                value = dripPerHour, onValueChange = { dripPerHour = it },
                valueRange = 0f..60f, steps = 59, modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = category, onValueChange = { category = it.take(40) },
                label = { Text("Category / tag (optional)") },
                placeholder = { Text("funny, islamic, tech…") },
                singleLine = true, shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Text("Expiry • এই import কতদিন থাকবে", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(
                "Default উপরের settings থেকে (${reelsConfig.expiryDays} দিন)। " +
                    "সময় শেষ হলে server থেকে auto মুছে যাবে।" +
                    "",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 3, 7, 10, 15, 30, 60).forEach { days ->
                    FilterChip(
                        selected = expiryDays == days,
                        onClick = { expiryDaysChoice = days },
                        label = { Text(if (days == 0) "Never • কখনো নয়" else "$days দিন", fontSize = 11.sp) }
                    )
                }
            }
        }

        Button(
            onClick = { viewModel.importAdminReelsFromText(links, postEverywhere, dripPerHour.toInt(), category, expiryDays = expiryDays) },
            enabled = !importState.importing && detected > 0,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(18.dp)
        ) {
            if (importState.importing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Icon(Icons.Outlined.Link, null)
            Spacer(Modifier.width(8.dp))
            Text(if (importState.importing) "Importing…" else "Import links to Reels • Import করুন", fontWeight = FontWeight.Bold)
        }

        AnimatedVisibility(
            visible = importState.message.isNotBlank(),
            enter = slideInVertically() + fadeIn()
        ) {
            GlassCard {
                if (importState.pathUsed.isNotBlank()) {
                    Surface(shape = RoundedCornerShape(99.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            importState.pathUsed,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Text(importState.message, fontWeight = FontWeight.SemiBold)
                if (importState.importing) {
                    Spacer(Modifier.height(8.dp))
                    val total = detected.coerceAtLeast(1)
                    LinearProgressIndicator(
                        progress = { (importState.processed.toFloat() / total).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Published ${importState.imported} • Queued ${importState.queued} • " +
                        "Duplicate ${importState.skipped} • Invalid ${importState.failed}",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (importState.results.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    importState.results.take(60).forEach { result ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            StatusDot(result.status)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    result.title.ifBlank { result.url },
                                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    listOf(result.status, result.provider, result.reason)
                                        .filter { it.isNotBlank() }.joinToString(" • "),
                                    fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (importState.results.size > 60) {
                        Text("…and ${importState.results.size - 60} more", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // ---- Queue + user submissions -------------------------------------------------
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Queue & submissions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                Text("User-দের পাঠানো লিংক approve করুন, queued item এখনই publish করুন।", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { viewModel.loadReelQueue() }) {
                if (importState.queueLoading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Outlined.Refresh, "Refresh queue")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                "pending_review" to "Pending ($pendingCount)",
                "queued" to "Queued ($queuedCount)",
                "published" to "Published",
                "rejected" to "Rejected"
            ).forEach { (key, label) ->
                FilterChip(
                    selected = queueFilter == key,
                    onClick = { queueFilter = key },
                    label = { Text(label, fontSize = 11.sp) }
                )
            }
        }
        val visibleQueue = importState.queue.filter { it.status == queueFilter }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                selectedIds = if (selectedIds.containsAll(visibleQueue.map { it.id })) emptySet()
                else visibleQueue.map { it.id }.toSet()
            }) { Text(if (visibleQueue.isNotEmpty() && selectedIds.containsAll(visibleQueue.map { it.id })) "Clear selection" else "Select all visible", fontSize = 12.sp) }
            if (selectedIds.isNotEmpty()) {
                Button(
                    onClick = { confirmDelete = true },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete ${selectedIds.size} • মুছুন", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            }
        }
        if (confirmDelete) {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text("${selectedIds.size}টি লিংক মুছবেন?") },
                text = { Text("Published reel, তার like/comment সব মুছে যাবে। পরে একই লিংক আবার import করা যাবে।") },
                confirmButton = {
                    TextButton(onClick = {
                        val items = importState.queue.filter { it.id in selectedIds }
                        selectedIds = emptySet(); confirmDelete = false
                        viewModel.deleteReelQueueItems(items)
                    }) { Text("Delete • মুছুন", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) }
                },
                dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
            )
        }
        if (visibleQueue.isEmpty()) {
            GlassCard {
                Text(
                    when (queueFilter) {
                        "pending_review" -> "No user submissions waiting. Users can submit from Reels or by sharing a link to Convo."
                        "queued" -> "Nothing queued. Import with a drip rate to schedule publishing."
                        else -> "Nothing here yet."
                    },
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            visibleQueue.take(80).forEach { item ->
                ReelQueueCard(
                    item = item,
                    selected = item.id in selectedIds,
                    onToggleSelect = {
                        selectedIds = if (item.id in selectedIds) selectedIds - item.id else selectedIds + item.id
                    },
                    onPublish = { viewModel.publishReelQueueItem(item, expiryDays = expiryDays) },
                    onReject = { viewModel.rejectReelQueueItem(item) },
                    onDelete = { viewModel.deleteReelQueueItems(listOf(item)) }
                )
            }
        }

        OutlinedButton(onClick = { showHelp = !showHelp }, modifier = Modifier.fillMaxWidth()) {
            Text(if (showHelp) "Hide TXT format" else "Show TXT format")
        }
        AnimatedVisibility(showHelp) {
            GlassCard {
                Text(sample, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun GlassCard(content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f)
        ),
        modifier = Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f), RoundedCornerShape(24.dp))
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun StatusDot(status: String) {
    val color = when (status) {
        "published" -> Color(0xFF22C55E)
        "queued" -> Color(0xFFF59E0B)
        "duplicate" -> Color(0xFF38BDF8)
        else -> Color(0xFFEF4444)
    }
    Box(Modifier.size(9.dp).clip(CircleShape).background(color))
}

@Composable
private fun ReelQueueCard(
    item: ReelQueueItem,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onPublish: () -> Unit,
    onReject: () -> Unit,
    onDelete: () -> Unit = {}
) {
    val timeFormat = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = selected, onCheckedChange = { onToggleSelect() })
            Box(
                Modifier.size(54.dp, 72.dp).clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF241B4D), Color(0xFF7A1030)))),
                contentAlignment = Alignment.Center
            ) {
                if (item.thumbnailUrl.isNotBlank()) {
                    AsyncImage(
                        model = item.thumbnailUrl, contentDescription = item.title,
                        contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()
                    )
                } else {
                    Icon(Icons.Default.PlayArrow, null, tint = Color.White)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title.ifBlank { item.sourceUrl }, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(
                        item.providerName.ifBlank { ReelLinks.label(item.provider) },
                        item.authorName,
                        item.category
                    ).filter { it.isNotBlank() }.joinToString(" • "),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    when {
                        item.status == "pending_review" && item.submittedByName.isNotBlank() ->
                            "Submitted by ${item.submittedByName}"
                        item.status == "queued" && item.publishAt > 0 ->
                            "Publishes ${timeFormat.format(Date(item.publishAt))}"
                        item.status == "published" && item.publishedAt > 0 ->
                            "Published ${timeFormat.format(Date(item.publishedAt))}"
                        else -> item.sourceUrl
                    },
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (item.expiresAfterDays > 0) "Expiry: publish-এর ${item.expiresAfterDays} দিন পর auto delete"
                    else "Expiry: never • কখনো মুছবে না",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (item.status == "pending_review" || item.status == "queued" || item.status == "rejected") {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = onPublish, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Default.Check, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        when (item.status) {
                            "pending_review" -> "Approve & publish"
                            "queued" -> "Publish now"
                            else -> "Publish anyway"
                        },
                        fontSize = 12.sp
                    )
                }
                if (item.status != "rejected") {
                    OutlinedButton(onClick = onReject, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Default.Close, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Reject", fontSize = 12.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onDelete, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Text("Delete link • লিংক মুছুন", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
        }
    }
}
