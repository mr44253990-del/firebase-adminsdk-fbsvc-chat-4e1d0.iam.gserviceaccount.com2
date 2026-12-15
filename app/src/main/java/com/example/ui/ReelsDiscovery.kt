package com.example.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.OfflineReels
import com.example.data.Post
import com.example.data.isEmbedReel

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> "%.1f GB".format(bytes / 1073741824.0)
    bytes >= 1024L * 1024 -> "%.0f MB".format(bytes / 1048576.0)
    bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

/** Offline native reels: choose a limit, background download, progress, storage guard. */
@Composable
fun OfflineVideosScreen(
    posts: List<Post>,
    onClose: () -> Unit,
    onPlayOffline: (Post) -> Unit
) {
    val context = LocalContext.current
    val items by OfflineReels.items.collectAsState()
    val progress by OfflineReels.progress.collectAsState()
    var limit by remember { mutableIntStateOf(OfflineReels.limit(context)) }
    var wifiOnly by remember { mutableStateOf(OfflineReels.wifiOnly(context)) }
    var autoRefill by remember { mutableStateOf(OfflineReels.autoRefill(context)) }
    LaunchedEffect(Unit) { OfflineReels.load(context) }
    val nativeCount = remember(posts) { posts.count { OfflineReels.isDownloadable(it) } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text("Offline videos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Text("অফলাইন ভিডিও • internet ছাড়াই চলবে", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .55f))) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "${items.size} / $limit downloaded • ${formatBytes(items.sumOf { it.bytes })}",
                    fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleMedium
                )
                if (progress.downloading || progress.total > 0) {
                    LinearProgressIndicator(
                        progress = { if (progress.total <= 0) 0f else progress.done.toFloat() / progress.total },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)
                    )
                    Text(
                        listOf(progress.message, progress.currentTitle).filter { it.isNotBlank() }.joinToString(" • "),
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2
                    )
                }
                Text("কয়টা ভিডিও রাখবেন?", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(50, 100, 200, 400, 500).forEach { value ->
                        FilterChip(
                            selected = limit == value,
                            onClick = { limit = value; OfflineReels.setLimit(context, value) },
                            label = { Text("$value") }
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Wi-Fi only", fontWeight = FontWeight.SemiBold)
                        Text("শুধু Wi-Fi-তে download হবে", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = wifiOnly, onCheckedChange = { wifiOnly = it; OfflineReels.setWifiOnly(context, it) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Auto refill", fontWeight = FontWeight.SemiBold)
                        Text("Online ফিরলে দেখা ভিডিও বদলে নতুন আসবে", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = autoRefill, onCheckedChange = { autoRefill = it; OfflineReels.setAutoRefill(context, it) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            OfflineReels.enqueue(context, posts)
                            val p = OfflineReels.progress.value
                            Toast.makeText(context, p.message.ifBlank { "Background download শুরু হয়েছে" }, Toast.LENGTH_LONG).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text("Download • ডাউনলোড")
                    }
                    if (progress.downloading) {
                        OutlinedButton(onClick = { OfflineReels.pause(context) }) {
                            Icon(Icons.Default.Pause, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Pause")
                        }
                    }
                }
                if (progress.failed > 0 && !progress.downloading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("⚠️ ${progress.failed}-টা fail হয়েছে" +
                            if (progress.lastError.isNotBlank()) " (${progress.lastError})" else "",
                            color = MaterialTheme.colorScheme.error, fontSize = 12.sp,
                            modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { OfflineReels.enqueue(context, posts) }) { Text("Retry") }
                    }
                }
                if (wifiOnly) {
                    Text("ℹ️ Wi-Fi only চালু আছে — mobile data-তে download অপেক্ষা করবে। এখনই চাইলে Wi-Fi only বন্ধ করুন, অথবা reel-এর Download বাটন চাপুন (সেটা mobile data-তেও চলবে)।",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    "শুধু Convo-র নিজের (native) reel download হবে। TikTok/YouTube ভিডিও তাদের নিয়ম অনুযায়ী download করা যায় না, তাই সেগুলো offline list-এ থাকবে না। সর্বোচ্চ 2 GB জায়গা ব্যবহার হবে। এখন $nativeCount-টা native reel পাওয়া যাচ্ছে।",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        if (items.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(72.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = .55f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.VideoLibrary, null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "এখনো offline ভিডিও নেই",
                        fontWeight = FontWeight.Bold, fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Download চাপলেই background-এ আসবে",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp, textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(items.sortedByDescending { it.downloadedAt }, key = { it.id }) { item ->
                    Card(shape = RoundedCornerShape(18.dp)) {
                        Row(
                            Modifier.fillMaxWidth().clickable { onPlayOffline(item.toPost()) }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box {
                                AsyncImage(
                                    item.thumbnailUrl.ifBlank { null }, item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(width = 54.dp, height = 72.dp).clip(RoundedCornerShape(12.dp))
                                        .background(Color.Black)
                                )
                                Icon(Icons.Default.PlayArrow, null, tint = Color.White,
                                    modifier = Modifier.align(Alignment.Center).size(26.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.title.ifBlank { "Convo reel" }, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("${item.creator} • ${formatBytes(item.bytes)}" + if (item.seenOffline) " • দেখা হয়েছে" else "",
                                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { OfflineReels.delete(context, item.id) }) {
                                Icon(Icons.Default.Delete, "Delete offline video")
                            }
                        }
                    }
                }
                item {
                    OutlinedButton(
                        onClick = { OfflineReels.deleteAll(context) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("সব offline ভিডিও মুছুন") }
                }
            }
        }
    }
}

/** Dedicated reels search: ranked results, thumbnail grid, load more. */
@Composable
fun ReelsSearchScreen(
    posts: List<Post>,
    onClose: () -> Unit,
    onOpenReel: (Post) -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var visibleCount by remember { mutableIntStateOf(30) }
    val reels = remember(posts) {
        posts.filter {
            (it.isReel || it.r2ObjectKeys.isNotEmpty()) &&
                (it.videoUrl.isNotBlank() || it.isEmbedReel) &&
                (it.expiresAt <= 0L || it.expiresAt > System.currentTimeMillis())
        }
    }
    val results = remember(query, reels) {
        if (query.isBlank()) {
            reels.sortedByDescending { it.reactions.size + it.comments.size + it.viewsCount / 10 }
        } else {
            SmartSearch.rankReels(SmartSearch.parse(query), reels)
        }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it; visibleCount = 30 },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Reels খুঁজুন • #tag • creator • title") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear") }
                },
                singleLine = true, shape = CircleShape
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (query.isBlank()) "জনপ্রিয় reels" else "${results.size}টা reel পাওয়া গেছে",
            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp
        )
        Spacer(Modifier.height(8.dp))
        if (results.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(72.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.SearchOff, null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "কোনো reel পাওয়া যায়নি",
                        fontWeight = FontWeight.Bold, fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "অন্য শব্দ দিয়ে চেষ্টা করুন",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp, textAlign = TextAlign.Center
                    )
                    if (query.isNotBlank()) {
                        Spacer(Modifier.height(14.dp))
                        OutlinedButton(onClick = { query = "" }, shape = CircleShape) {
                            Text("সার্চ মুছুন • Clear search")
                        }
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(results.take(visibleCount), key = { it.id }) { post ->
                    Box(
                        Modifier.aspectRatio(0.62f).clip(RoundedCornerShape(14.dp)).background(Color.Black)
                            .clickable { SmartSearch.remember(context, query); onOpenReel(post) }
                    ) {
                        AsyncImage(
                            post.thumbnailUrl.ifBlank { post.imageUrl }.ifBlank { null }, post.title,
                            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                        )
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .72f)))))
                        Icon(Icons.Default.PlayArrow, null, tint = Color.White,
                            modifier = Modifier.align(Alignment.Center).size(30.dp))
                        Column(Modifier.align(Alignment.BottomStart).padding(7.dp)) {
                            Text(
                                post.title.ifBlank { post.text }.ifBlank { post.senderName },
                                color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                maxLines = 2, overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                listOf(post.authorName, post.providerName).filter { it.isNotBlank() }
                                    .joinToString(" • ").ifBlank { post.senderName },
                                color = Color.White.copy(alpha = .8f), fontSize = 10.sp, maxLines = 1
                            )
                        }
                    }
                }
                if (results.size > visibleCount) {
                    item {
                        Button(onClick = { visibleCount += 30 }, modifier = Modifier.fillMaxWidth()) {
                            Text("আরও দেখাও • Load more")
                        }
                    }
                }
            }
        }
    }
}
