package com.example.ui

import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.AudioCache
import com.example.data.AudioLibraryApi
import com.example.data.AudioStreamPlayer
import com.example.data.AudioTrack
import com.example.data.FlagshipConfig
import com.example.data.StarredAudioStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun sourceLabel(source: String) = when (source) {
    "all" -> "All"; "starred" -> "⭐ Starred"; "audius" -> "Audius"; "itunes" -> "iTunes"; "radio" -> "Radio"; "deezer" -> "Deezer"
    "openverse" -> "Open music"; "archive" -> "Archive"; "wikimedia" -> "Wikimedia"; "jamendo" -> "Jamendo"; "freesound" -> "Freesound"
    "fma" -> "Free Music"; "musopen" -> "Musopen"; "netlabels" -> "Netlabels"; else -> "Audio"
}
private fun sourceColors(source: String) = when (source) {
    "starred" -> listOf(Color(0xFFFFB300), Color(0xFFFF6F00))
    "audius" -> listOf(Color(0xFFCC0FE0), Color(0xFF7E1BCC))
    "itunes" -> listOf(Color(0xFFFF5E62), Color(0xFFFF2D55))
    "radio" -> listOf(Color(0xFF00B4DB), Color(0xFF0083B0))
    "deezer" -> listOf(Color(0xFFA238FF), Color(0xFF6A11CB))
    "openverse" -> listOf(Color(0xFFFFB03A), Color(0xFFFF6F3C))
    "archive" -> listOf(Color(0xFFD97706), Color(0xFF78350F))
    "wikimedia" -> listOf(Color(0xFF006699), Color(0xFF339966))
    "fma" -> listOf(Color(0xFF0EA5A4), Color(0xFF0F766E))
    "musopen" -> listOf(Color(0xFFB45309), Color(0xFF7C2D12))
    "netlabels" -> listOf(Color(0xFF64748B), Color(0xFF334155))
    "jamendo" -> listOf(Color(0xFF19C37D), Color(0xFF0E8F5A))
    "freesound" -> listOf(Color(0xFF3AA0FF), Color(0xFF1463E6))
    else -> listOf(Color(0xFF8B7BFF), Color(0xFF36D8E6))
}
private fun sourceIcon(source: String) = when (source) {
    "all" -> Icons.Default.AllInclusive; "starred" -> Icons.Default.Star; "radio" -> Icons.Default.Radio
    "itunes", "deezer" -> Icons.Default.MusicNote; "openverse" -> Icons.Default.Public
    "archive" -> Icons.Default.Archive; "wikimedia" -> Icons.Default.MenuBook
    "fma" -> Icons.Default.LibraryMusic; "musopen" -> Icons.Default.Piano; "netlabels" -> Icons.Default.DiscFull
    else -> Icons.Default.GraphicEq
}

/** One-line licence / preview note shown under the search box for the open tab. */
private fun licenseNote(source: String, catalogueCount: Int) = when (source) {
    "all" -> "Results from $catalogueCount catalogues mixed together · iTunes/Deezer are 30s previews, the rest are full/open tracks"
    "starred" -> "⭐ Your starred tracks, saved on this device — tap Use to attach one"
    "itunes" -> "30-second previews from the iTunes catalogue (not full songs)"
    "deezer" -> "30-second previews from the Deezer catalogue (not full songs)"
    "radio" -> "Live stations from Radio Browser — they keep playing until stopped"
    "openverse" -> "Openly licensed music and sounds (CC / public domain; attribution may apply)"
    "archive" -> "Internet Archive — public-domain & Creative Commons recordings; check each item's licence"
    "wikimedia" -> "Wikimedia Commons — freely licensed audio (CC / public domain; attribution may apply)"
    "fma" -> "Free Music Archive — Creative Commons tracks (attribution may apply)"
    "musopen" -> "Musopen — public-domain & Creative Commons classical recordings"
    "netlabels" -> "Netlabels — Creative Commons label releases via Internet Archive"
    "jamendo" -> "Full tracks from independent artists on Jamendo (Creative Commons)"
    "freesound" -> "Sounds and clips from Freesound (Creative Commons; attribution may apply)"
    else -> "Full tracks from independent artists on Audius"
}

/** Mood / genre shortcuts shown over the trending list; tapping one searches it. */
private val moodChips = listOf(
    "❤️ Romantic" to "romantic song", "😢 Sad" to "sad song", "😊 Happy" to "happy song", "🎉 Party" to "party song",
    "🎧 Lofi" to "lofi", "🕌 Islamic" to "islamic nasheed", "🇧🇩 Bangla" to "bangla song", "🇮🇳 Hindi" to "hindi song",
    "বাংলা" to "বাংলা গান", "হিন্দি" to "हिन्दी गाना"
)

/** Catalogues the admin has switched on (empty when the audio library is off). */
fun enabledAudioSources(config: FlagshipConfig): List<String> = if (!config.audioLibraryEnabled) emptyList() else buildList {
    if (config.audioAudiusEnabled) add("audius")
    if (config.audioItunesEnabled) add("itunes")
    if (config.audioDeezerEnabled) add("deezer")
    if (config.audioRadioEnabled) add("radio")
    if (config.audioOpenverseEnabled) add("openverse")
    if (config.audioArchiveEnabled) add("archive")
    if (config.audioWikimediaEnabled) add("wikimedia")
    if (config.audioJamendoEnabled && config.audioJamendoClientId.isNotBlank()) add("jamendo")
    if (config.audioFreesoundEnabled && config.audioFreesoundKey.isNotBlank()) add("freesound")
    // v7.2 keyless catalogues. No admin toggle fields exist for these yet, so
    // they follow the master switch only (noted on the admin page).
    add("fma"); add("musopen"); add("netlabels")
}

/** One equaliser bar: full-height layout, scaled in the draw layer only. */
@Composable
private fun EqualizerBar(color: Color, scale: Float) {
    Box(
        Modifier.width(3.dp).fillMaxHeight()
            .graphicsLayer { scaleY = scale; transformOrigin = TransformOrigin(.5f, 1f) }
            .clip(RoundedCornerShape(2.dp)).background(color)
    )
}

/** Animated equaliser bars shown while a track is playing. */
@Composable
fun EqualizerBars(color: Color, playing: Boolean, modifier: Modifier = Modifier) {
    val reduceMotion = rememberReduceMotion()
    Row(modifier.height(18.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        if (reduceMotion || !playing) {
            // Static bars: no infinite transition instantiated under reduce-motion.
            listOf(.45f, .8f, .55f, .7f).forEach { scale ->
                EqualizerBar(color, if (playing) scale else .3f)
            }
        } else {
            val motion = rememberInfiniteTransition(label = "eq")
            listOf(520, 380, 640, 450).forEach { duration ->
                val h by motion.animateFloat(.25f, 1f, infiniteRepeatable(tween(duration, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bar")
                EqualizerBar(color, h)
            }
        }
    }
}

/**
 * Audio library picker: one tab per catalogue the admin enabled, search with trending results
 * when the box is empty, tap a row to preview it and "Use" to attach it.
 */
@Composable
fun AudioLibrarySheet(config: FlagshipConfig, onPick: (AudioTrack) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val realSources = remember(config) { enabledAudioSources(config) }
    // "All" searches every enabled catalogue together; "⭐ Starred" (saved on device) sits right after it.
    val sources = remember(realSources) { if (realSources.isEmpty()) emptyList() else listOf("all", "starred") + realSources }
    val starred by StarredAudioStore.tracks.collectAsState()
    LaunchedEffect(Unit) { StarredAudioStore.load(context) }
    var source by remember(sources) { mutableStateOf(sources.firstOrNull().orEmpty()) }
    var query by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    // Cache-first (v7.2): cached lists paint instantly; [refreshing] is the
    // quiet background update, [showingCache] labels a saved (maybe offline) list.
    var refreshing by remember { mutableStateOf(false) }
    var showingCache by remember { mutableStateOf(false) }
    // v7.3: Retry re-runs the fetch; lastPlaying keeps the now-playing bar
    // alive even if the list refreshes underneath it.
    var reloadNonce by remember { mutableIntStateOf(0) }
    var lastPlaying by remember { mutableStateOf<AudioTrack?>(null) }
    val playing by AudioStreamPlayer.playingUrl.collectAsState()
    val loading by AudioStreamPlayer.loading.collectAsState()
    // Starred is local: filtering it never touches the network, and starring a
    // track no longer retriggers a catalogue reload (it used to, via this effect).
    LaunchedEffect(source, submitted, starred) {
        if (source != "starred") return@LaunchedEffect
        busy = false; refreshing = false; showingCache = false
        results = starred.filter {
            submitted.isBlank() || it.title.contains(submitted, ignoreCase = true) || it.artist.contains(submitted, ignoreCase = true)
        }
        failed = results.isEmpty()
    }
    // Cache-first catalogue loading: instant cached list, silent background
    // refresh, progressive paint as each catalogue lands, offline keeps cache.
    LaunchedEffect(source, submitted, reloadNonce) {
        if (source.isBlank() || source == "starred") return@LaunchedEffect
        val forSource = source
        val forQuery = submitted
        // Clear any stale empty state immediately (v7.3) so a previous
        // "Nothing found" never lingers over a new search.
        failed = false
        val cacheKey = AudioCache.key(forSource, forQuery, realSources.joinToString(","))
        val cached = AudioCache.get(context, cacheKey)
        if (cached != null && cached.tracks.isNotEmpty()) {
            results = cached.tracks; busy = false; failed = false; showingCache = true
            if (cached.isFresh()) { refreshing = false; return@LaunchedEffect }
        } else {
            busy = true; failed = false; showingCache = false
        }
        refreshing = cached != null
        // v7.3 root-cause fix: runCatching swallowed CancellationException,
        // so a cancelled older search (typing/tab switch) finished seconds
        // later and overwrote newer results with empty + "Nothing found"
        // while a song was playing. Rethrow cancellation, and guard every
        // final write with the generation that started this fetch.
        val found = try {
            if (forSource == "all") {
                AudioLibraryApi.searchAllProgressive(realSources, forQuery, config) { partial ->
                    // Progressive paint, but never over a newer tab/query.
                    if (partial.isNotEmpty() && source == forSource && submitted == forQuery) {
                        results = partial; busy = false; failed = false
                    }
                }
            } else {
                kotlinx.coroutines.withTimeoutOrNull(15_000) {
                    AudioLibraryApi.search(forSource, forQuery, config)
                }.orEmpty()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        if (source != forSource || submitted != forQuery) return@LaunchedEffect
        refreshing = false
        when {
            found.isNotEmpty() -> {
                results = found; busy = false; failed = false; showingCache = false
                AudioCache.put(context, cacheKey, found)
            }
            results.isNotEmpty() -> {
                // Progressive/cached results already on screen: one hiccup
                // must never replace them with a fake empty state.
                busy = false; failed = false; showingCache = cached != null
            }
            cached == null || cached.tracks.isEmpty() -> {
                results = emptyList(); busy = false; failed = true; showingCache = false
            }
            // else: refresh came back empty (offline / catalogue hiccup) —
            // the cached list stays on screen, labelled as saved results.
        }
    }
    // Search as you type (after a short pause).
    LaunchedEffect(query) { delay(650); if (query.trim() != submitted) submitted = query.trim() }
    DisposableEffect(Unit) { onDispose { AudioStreamPlayer.stop() } }
    // Reduce motion: still disc, no infinite transition instantiated at all.
    val reduceMotion = rememberReduceMotion()
    val spin: Float
    if (reduceMotion) {
        spin = 0f
    } else {
        val spinAnim by rememberInfiniteTransition(label = "disc").animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "spin")
        spin = spinAnim
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(.95f).fillMaxHeight(.88f), shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 8.dp) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().background(Brush.linearGradient(sourceColors(source) + Color(0xFF1B1548)))) {
                    // Soft decorative discs behind the gradient header.
                    Box(Modifier.align(Alignment.CenterEnd).offset(x = 30.dp, y = (-26).dp).size(110.dp).clip(CircleShape).background(Color.White.copy(alpha = .12f)))
                    Box(Modifier.align(Alignment.CenterEnd).offset(x = (-70).dp, y = 34.dp).size(64.dp).clip(CircleShape).background(Color.White.copy(alpha = .08f)))
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(46.dp).graphicsLayer { rotationZ = if (playing.isNotBlank()) spin else 0f }.clip(CircleShape).background(Color.Black.copy(alpha = .35f)).border(2.dp, Color.White.copy(alpha = .6f), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Album, null, tint = Color.White)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Audio library", color = Color.White, fontWeight = FontWeight.Black, fontSize = 19.sp)
                            Text(
                                if (source == "starred") "${starred.size} starred track${if (starred.size == 1) "" else "s"} on this device"
                                else "Songs, open music, archive recordings and live radio",
                                color = Color.White.copy(alpha = .85f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = Color.White) }
                    }
                }
                if (sources.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.LibraryMusic, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "The audio library is turned off by the admin.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    return@Column
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sources.forEach { s ->
                        val on = s == source
                        Row(
                            Modifier.clip(CircleShape)
                                .background(if (on) Brush.horizontalGradient(sourceColors(s)) else Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.surfaceVariant)))
                                .clickable { if (!on) { AudioStreamPlayer.stop(); source = s } }
                                .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(sourceIcon(s), null, tint = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(sourceLabel(s) + if (s == "starred" && starred.isNotEmpty()) " (${starred.size})" else "", color = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
                // Floating glass search (dynamic colour, no backdrop blur).
                Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).dynamicLiquidGlass(CircleShape)) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it.take(60) }, singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent
                    ),
                    placeholder = { Text(when (source) { "all" -> "Search every catalogue at once"; "starred" -> "Search your starred tracks"; "radio" -> "Search stations (empty = popular in Bangladesh)"; "itunes", "deezer" -> "Search songs or artists"; "openverse", "wikimedia" -> "Search free music and sounds"; "archive" -> "Search archive recordings"; else -> "Search (empty = trending)" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = { if (query.isNotBlank()) IconButton(onClick = { query = ""; submitted = "" }) { Icon(Icons.Default.Close, "Clear") } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { submitted = query.trim() }),
                    shape = CircleShape, modifier = Modifier.fillMaxWidth()
                )
                }
                // Quiet cache/refresh status: never a spinner over a usable list.
                if (refreshing || showingCache) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (refreshing) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(7.dp))
                        } else {
                            Icon(Icons.Default.CloudOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(7.dp))
                        }
                        Text(
                            if (refreshing) "Saved results · updating in the background…" else "Saved results — you may be offline",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(licenseNote(source, realSources.size), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // Empty search = discovery: Bangladesh trending header + mood/genre shortcuts.
                if (query.isBlank() && source != "starred") {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.TrendingUp, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("🇧🇩 Trending in Bangladesh", fontWeight = FontWeight.Black, fontSize = 14.5.sp)
                    }
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        moodChips.forEach { (label, search) ->
                            Row(
                                Modifier.clip(CircleShape).background(Brush.horizontalGradient(sourceColors(source).map { it.copy(alpha = .16f) }))
                                    .border(1.dp, sourceColors(source).first().copy(alpha = .45f), CircleShape)
                                    .clickable { query = search; submitted = search }
                                    .heightIn(min = 48.dp).padding(horizontal = 13.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) { Text(label, fontWeight = FontWeight.Bold, fontSize = 12.5.sp) }
                        }
                    }
                }
                when {
                    busy -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    failed -> Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(if (source == "starred") Icons.Default.StarBorder else Icons.Default.SearchOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
                            Spacer(Modifier.height(10.dp))
                            Text(
                                if (source == "starred") "No starred tracks yet. Tap the ☆ on any track to save it here."
                                else "Nothing found. Try other words, or check the connection.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            if (source == "starred") {
                                Spacer(Modifier.height(14.dp))
                                OutlinedButton(onClick = { source = "all" }, shape = CircleShape) { Text("Browse all catalogues") }
                            } else {
                                Spacer(Modifier.height(14.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { reloadNonce++ }, shape = CircleShape) {
                                        Icon(Icons.Default.Refresh, null, Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Retry • আবার চেষ্টা")
                                    }
                                    if (query.isNotBlank()) {
                                        OutlinedButton(onClick = { query = ""; submitted = "" }, shape = CircleShape) { Text("Clear search") }
                                    }
                                }
                            }
                        }
                    }
                    else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(results, key = { it.id }) { track ->
                            val isPlaying = playing == track.url
                            val isStarred = StarredAudioStore.isStarred(track)
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                                    .background(if (isPlaying) MaterialTheme.colorScheme.primaryContainer.copy(alpha = .55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .35f))
                                    .border(1.dp, if (isPlaying) MaterialTheme.colorScheme.primary.copy(alpha = .5f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = .4f), RoundedCornerShape(20.dp))
                                    .clickable { AudioStreamPlayer.toggle(track.url) }.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.size(50.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(sourceColors(track.source))), contentAlignment = Alignment.Center) {
                                    Icon(sourceIcon(track.source), null, tint = Color.White)
                                    if (track.artwork.startsWith("http")) AsyncImage(
                                        model = ImageRequest.Builder(context).data(track.artwork).size(160).crossfade(false).build(),
                                        contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()
                                    )
                                    if (isPlaying) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .45f)), contentAlignment = Alignment.Center) {
                                        if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White) else EqualizerBars(Color.White, true)
                                    } else {
                                        // The whole row toggles preview; this is the play affordance.
                                        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .18f)), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.PlayArrow, "Preview", tint = Color.White, modifier = Modifier.size(24.dp))
                                        }
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(track.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        (if (source == "all" || source == "starred") sourceLabel(track.source) + " · " else "") + track.artist.ifBlank { sourceLabel(track.source) } + if (track.durationSec > 0 && track.source != "radio") "  ·  %d:%02d".format(track.durationSec / 60, track.durationSec % 60) else "",
                                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = {
                                    val nowStarred = StarredAudioStore.toggle(context, track)
                                    Toast.makeText(context, if (nowStarred) "⭐ Starred: ${track.title}" else "Removed from starred", Toast.LENGTH_SHORT).show()
                                }, modifier = Modifier.size(48.dp)) {
                                    Icon(
                                        if (isStarred) Icons.Default.Star else Icons.Default.StarBorder,
                                        if (isStarred) "Unstar" else "Star this track",
                                        tint = if (isStarred) Color(0xFFFFB300) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Button(
                                    onClick = { AudioStreamPlayer.stop(); onPick(track); Toast.makeText(context, "Added: ${track.title}", Toast.LENGTH_SHORT).show(); onDismiss() },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp), shape = CircleShape
                                ) { Text("Use", fontWeight = FontWeight.Bold) }
                            }
                        }
                    }
                }
                // Floating glass now-playing bar (second glass surface; list stays flat).
                val foundPlaying = results.firstOrNull { it.url == playing } ?: starred.firstOrNull { it.url == playing }
                if (foundPlaying != null) lastPlaying = foundPlaying
                val nowPlaying = foundPlaying ?: lastPlaying?.takeIf { it.url == playing }
                if (playing.isNotBlank() && nowPlaying != null) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                            .dynamicLiquidGlass(RoundedCornerShape(24.dp)).padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else EqualizerBars(MaterialTheme.colorScheme.primary, true)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(nowPlaying.title, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOf(nowPlaying.artist, sourceLabel(nowPlaying.source)).filter { it.isNotBlank() }.joinToString("  ·  "),
                                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { AudioStreamPlayer.stop(byUser = true) }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.StopCircle, "Stop", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                        }
                        Button(
                            onClick = { AudioStreamPlayer.stop(); onPick(nowPlaying); Toast.makeText(context, "Added: ${nowPlaying.title}", Toast.LENGTH_SHORT).show(); onDismiss() },
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp), shape = CircleShape
                        ) { Text("Use", fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}

/** Compact player card for an attached track (composer preview, feed posts, story viewer). */
@Composable
fun AudioTrackChip(title: String, artist: String, artwork: String, url: String, source: String, modifier: Modifier = Modifier, light: Boolean = false, onRemove: (() -> Unit)? = null) {
    val playing by AudioStreamPlayer.playingUrl.collectAsState()
    val loading by AudioStreamPlayer.loading.collectAsState()
    val isPlaying = playing == url
    // Reduce motion: still disc, no infinite transition instantiated at all.
    val reduceMotion = rememberReduceMotion()
    val spin: Float
    if (reduceMotion) {
        spin = 0f
    } else {
        val spinAnim by rememberInfiniteTransition(label = "chip_disc").animateFloat(0f, 360f, infiniteRepeatable(tween(5000, easing = LinearEasing)), label = "spin")
        spin = spinAnim
    }
    val ink = if (light) Color.White else MaterialTheme.colorScheme.onSurface
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Brush.horizontalGradient(sourceColors(source).map { it.copy(alpha = if (light) .55f else .18f) }))
            .border(1.dp, sourceColors(source).first().copy(alpha = .5f), RoundedCornerShape(20.dp))
            .clickable { AudioStreamPlayer.toggle(url) }.padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(46.dp).graphicsLayer { rotationZ = if (isPlaying && !loading) spin else 0f }.clip(CircleShape).background(Brush.linearGradient(sourceColors(source))), contentAlignment = Alignment.Center) {
            Icon(sourceIcon(source), null, tint = Color.White)
            if (artwork.startsWith("http")) AsyncImage(artwork, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize().clip(CircleShape))
            Box(Modifier.size(10.dp).clip(CircleShape).background(Color.Black.copy(alpha = .6f)))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title.ifBlank { "Audio" }, color = ink, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(artist, sourceLabel(source)).filter { it.isNotBlank() }.joinToString("  ·  "), color = ink.copy(alpha = .7f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (isPlaying) { if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else EqualizerBars(sourceColors(source).first(), true); Spacer(Modifier.width(8.dp)) }
        Icon(if (isPlaying) Icons.Default.PauseCircle else Icons.Default.PlayCircle, if (isPlaying) "Stop" else "Play", tint = if (light) Color.White else MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
        if (onRemove != null) IconButton(onClick = { AudioStreamPlayer.stop(); onRemove() }, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.Close, "Remove", tint = ink.copy(alpha = .8f), modifier = Modifier.size(18.dp)) }
    }
}

/** Admin page: master switch, catalogues, identity settings, save and a live test. */
@Composable
fun AdminAudioLibraryPanel(viewModel: ChatViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val config by viewModel.flagshipConfig.collectAsState()
    var enabled by remember(config.updatedAt) { mutableStateOf(config.audioLibraryEnabled) }
    var audius by remember(config.updatedAt) { mutableStateOf(config.audioAudiusEnabled) }
    var itunes by remember(config.updatedAt) { mutableStateOf(config.audioItunesEnabled) }
    var radio by remember(config.updatedAt) { mutableStateOf(config.audioRadioEnabled) }
    var appName by remember(config.updatedAt) { mutableStateOf(config.audioAudiusAppName) }
    var host by remember(config.updatedAt) { mutableStateOf(config.audioAudiusHost) }
    var country by remember(config.updatedAt) { mutableStateOf(config.audioItunesCountry) }
    var deezer by remember(config.updatedAt) { mutableStateOf(config.audioDeezerEnabled) }
    var openverse by remember(config.updatedAt) { mutableStateOf(config.audioOpenverseEnabled) }
    var jamendo by remember(config.updatedAt) { mutableStateOf(config.audioJamendoEnabled) }
    var jamendoId by remember(config.updatedAt) { mutableStateOf(config.audioJamendoClientId) }
    var freesound by remember(config.updatedAt) { mutableStateOf(config.audioFreesoundEnabled) }
    var freesoundKey by remember(config.updatedAt) { mutableStateOf(config.audioFreesoundKey) }
    var archive by remember(config.updatedAt) { mutableStateOf(config.audioArchiveEnabled) }
    var wikimedia by remember(config.updatedAt) { mutableStateOf(config.audioWikimediaEnabled) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf("") }
    var showPreview by remember { mutableStateOf(false) }
    var cacheInfo by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val (count, bytes) = AudioCache.stats(context)
        cacheInfo = "$count saved lists · ${bytes / 1024} KB on this device"
    }
    fun draft() = config.copy(
        audioLibraryEnabled = enabled, audioAudiusEnabled = audius, audioItunesEnabled = itunes, audioRadioEnabled = radio,
        audioAudiusAppName = appName.trim().ifBlank { "ConvoChat" }, audioAudiusHost = host.trim().ifBlank { "https://discoveryprovider.audius.co" },
        audioItunesCountry = country.trim().uppercase().take(2).ifBlank { "US" },
        audioDeezerEnabled = deezer, audioOpenverseEnabled = openverse, audioJamendoEnabled = jamendo, audioJamendoClientId = jamendoId.trim(),
        audioFreesoundEnabled = freesound, audioFreesoundKey = freesoundKey.trim(),
        audioArchiveEnabled = archive, audioWikimediaEnabled = wikimedia
    )
    if (showPreview) AudioLibrarySheet(draft().copy(audioLibraryEnabled = true), onPick = {}, onDismiss = { showPreview = false })
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(Brush.horizontalGradient(if (enabled) listOf(Color(0xFF7E1BCC), Color(0xFFFF2D55), Color(0xFF0083B0)) else listOf(Color(0xFF475569), Color(0xFF334155))))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.LibraryMusic, null, tint = Color.White, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Audio library", color = Color.White, fontWeight = FontWeight.Black, fontSize = 17.sp)
                Text(if (enabled) "ON — music is available in posts and stories for everyone" else "OFF — hidden from every user", color = Color.White.copy(alpha = .88f), fontSize = 12.sp)
            }
            // Master switch: ON turns every catalogue on, OFF turns every catalogue off.
            Switch(checked = enabled, onCheckedChange = { on -> enabled = on; audius = on; itunes = on; radio = on; deezer = on; openverse = on; archive = on; wikimedia = on; jamendo = on; freesound = on })
        }
        Text("Catalogues (all follow the master switch)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
        listOf(
            Triple("Audius", "Full tracks by independent artists · needs only an app name", "audius"),
            Triple("iTunes Search", "30-second previews of commercial songs · no key", "itunes"),
            Triple("Radio Browser", "Live radio stations worldwide · no key", "radio"),
            Triple("Deezer", "30-second previews, very large catalogue · no key", "deezer"),
            Triple("Openverse", "Free, openly licensed music and sounds · no key", "openverse"),
            Triple("Internet Archive", "Public-domain & CC recordings · no key", "archive"),
            Triple("Wikimedia Commons", "Freely licensed audio (CC / public domain) · no key", "wikimedia"),
            Triple("Jamendo", "Full indie tracks · needs the free client id below", "jamendo"),
            Triple("Freesound", "Sound effects, loops and clips · needs the free API key below", "freesound")
        ).forEach { (title, sub, key) ->
            val value = when (key) { "audius" -> audius; "itunes" -> itunes; "deezer" -> deezer; "openverse" -> openverse; "archive" -> archive; "wikimedia" -> wikimedia; "jamendo" -> jamendo; "freesound" -> freesound; else -> radio }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .5f)).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(Brush.linearGradient(sourceColors(key))), contentAlignment = Alignment.Center) { Icon(sourceIcon(key), null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.Bold, fontSize = 13.5.sp); Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Switch(checked = value && enabled, enabled = enabled, onCheckedChange = { when (key) { "audius" -> audius = it; "itunes" -> itunes = it; "deezer" -> deezer = it; "openverse" -> openverse = it; "archive" -> archive = it; "wikimedia" -> wikimedia = it; "jamendo" -> jamendo = it; "freesound" -> freesound = it; else -> radio = it } })
            }
        }
        Text("Always on with the master switch (no key, no toggle yet)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
        listOf(
            Triple("Free Music Archive", "Creative Commons tracks via Internet Archive · no key", "fma"),
            Triple("Musopen", "Public-domain & CC classical recordings · no key", "musopen"),
            Triple("Netlabels", "Creative Commons label releases via Internet Archive · no key", "netlabels")
        ).forEach { (title, sub, key) ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .5f)).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(Brush.linearGradient(sourceColors(key))), contentAlignment = Alignment.Center) { Icon(sourceIcon(key), null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.Bold, fontSize = 13.5.sp); Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Icon(Icons.Default.CheckCircle, "Always on", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .5f)).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Cached, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Result cache", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                Text(cacheInfo.ifBlank { "Saved lists open instantly and work offline" }, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(
                onClick = {
                    scope.launch {
                        AudioCache.clear(context)
                        cacheInfo = "0 saved lists · 0 KB on this device"
                        Toast.makeText(context, "Audio cache cleared", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp), shape = CircleShape
            ) { Text("Clear") }
        }
        Text("API configuration", fontWeight = FontWeight.Bold, fontSize = 13.sp)
        OutlinedTextField(appName, { appName = it.take(40) }, label = { Text("Audius app name") }, supportingText = { Text("Sent as app_name with every Audius request.") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(host, { host = it.take(120) }, label = { Text("Audius API host") }, supportingText = { Text("Default: https://discoveryprovider.audius.co") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(country, { country = it.filter(Char::isLetter).take(2).uppercase() }, label = { Text("iTunes Store country (2 letters)") }, supportingText = { Text("US, GB, IN, BD … decides which songs are found.") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(jamendoId, { jamendoId = it.trim().take(60) }, label = { Text("Jamendo client id (optional)") }, supportingText = { Text("Free at devportal.jamendo.com. Leave empty to hide Jamendo.") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(freesoundKey, { freesoundKey = it.trim().take(80) }, label = { Text("Freesound API key (optional)") }, supportingText = { Text("Free at freesound.org/apiv2/apply. Leave empty to hide Freesound.") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val d = draft()
                viewModel.updateFlagshipFields(mapOf(
                    "audioLibraryEnabled" to d.audioLibraryEnabled, "audioAudiusEnabled" to d.audioAudiusEnabled, "audioItunesEnabled" to d.audioItunesEnabled,
                    "audioRadioEnabled" to d.audioRadioEnabled, "audioAudiusAppName" to d.audioAudiusAppName, "audioAudiusHost" to d.audioAudiusHost, "audioItunesCountry" to d.audioItunesCountry,
                    "audioDeezerEnabled" to d.audioDeezerEnabled, "audioOpenverseEnabled" to d.audioOpenverseEnabled, "audioJamendoEnabled" to d.audioJamendoEnabled, "audioJamendoClientId" to d.audioJamendoClientId,
                    "audioFreesoundEnabled" to d.audioFreesoundEnabled, "audioFreesoundKey" to d.audioFreesoundKey,
                    "audioArchiveEnabled" to d.audioArchiveEnabled, "audioWikimediaEnabled" to d.audioWikimediaEnabled
                )) { ok -> Toast.makeText(context, if (ok) (if (d.audioLibraryEnabled) "Saved — audio library is ON for everyone" else "Saved — audio library is OFF for everyone") else "Could not save", Toast.LENGTH_LONG).show() }
            }, modifier = Modifier.weight(1f), shape = CircleShape) { Icon(Icons.Default.Save, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Save") }
            OutlinedButton(enabled = !testing, onClick = {
                testing = true; testResult = ""
                scope.launch {
                    val counts = runCatching { AudioLibraryApi.test(draft()) }.getOrDefault(emptyMap())
                    testResult = if (counts.isEmpty()) "Test failed — no connection?" else counts.entries.joinToString("\n") { (name, n) -> (if (n > 0) "✅ " else "❌ ") + "$name: $n results" }
                    testing = false
                }
            }, modifier = Modifier.weight(1f), shape = CircleShape) { if (testing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Test APIs") }
        }
        OutlinedButton(onClick = { showPreview = true }, modifier = Modifier.fillMaxWidth(), shape = CircleShape) { Icon(Icons.Default.Headphones, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Preview the library") }
        if (testResult.isNotBlank()) Text(testResult, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .5f)).padding(12.dp))
        Text("Jamendo and Freesound need a free key that you paste above and save; the other services need no key. Keys are stored in the app configuration, which signed-in users can read — use only free, low-risk keys here. Tracks are streamed from the provider; only the track details are stored with a post or story.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
