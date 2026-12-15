package com.example.ui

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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.example.data.User
import com.example.data.AudioStreamPlayer

private const val NOTE_LIFE_MS = 24L * 60 * 60 * 1000

private fun noteTimeLeft(updatedAt: Long, now: Long): String {
    val left = (updatedAt + NOTE_LIFE_MS - now).coerceAtLeast(0L)
    val hours = left / 3_600_000L
    return if (hours >= 1) "${hours}h left" else "${(left / 60_000L).coerceAtLeast(1)}m left"
}

/** Colour pair picked from the note text, so every note gets its own mood. */
private fun noteColors(seed: String): List<Color> {
    val palettes = listOf(
        listOf(Color(0xFF8B7BFF), Color(0xFF36D8E6)), listOf(Color(0xFFFF6FB5), Color(0xFFFFB03A)), listOf(Color(0xFF19C37D), Color(0xFF36D8E6)),
        listOf(Color(0xFFFF8A3D), Color(0xFFFF4D7E)), listOf(Color(0xFF3AA0FF), Color(0xFFB07CFF)), listOf(Color(0xFF2DD4BF), Color(0xFF8B7BFF))
    )
    return palettes[(seed.hashCode() and 0x7fffffff) % palettes.size]
}

/** Handle written into the note for a mention: "@username " (falls back to the name, spaceless). */
private fun mentionHandle(user: User): String =
    "@" + user.username.trim().removePrefix("@").ifBlank { user.name.replace(" ", "") }.ifBlank { "friend" } + " "

/** The unfinished "@word" at the very end of the draft, or null when not mentioning. */
private fun trailingMention(draft: String): MatchResult? =
    Regex("""(?:^|\s)(@[\p{L}\p{N}_.-]*)$""").find(draft)

/** Note text with every @mention picked out in a soft white pill. */
private fun highlightedNote(text: String) = buildAnnotatedString {
    var last = 0
    Regex("""@[\p{L}\p{N}_.-]+""").findAll(text).forEach { match ->
        append(text.substring(last, match.range.first))
        withStyle(SpanStyle(fontWeight = FontWeight.Black, background = Color.White.copy(alpha = .28f))) { append(match.value) }
        last = match.range.last + 1
    }
    append(text.substring(last))
}

/**
 * Friends-only, expiring notes (v5.2 redesign): each note floats as a thought bubble above the
 * person's picture inside a glowing mood ring, with the time left. Note text is never copied
 * into the broadly readable user profile.
 */
@Composable
fun NotesStrip(
    me: User?, myNote: UserNote?, friends: List<Pair<User, UserNote>>,
    online: List<User> = emptyList(),
    audioConfig: com.example.data.FlagshipConfig? = null,
    /** Extra people the @mention picker may offer; friends + online are always included. */
    mentionUsers: List<User> = emptyList(),
    onOpenChat: (User) -> Unit = {},
    onReply: (User, String) -> Unit = { _, _ -> },
    onPublishWithSound: ((String, com.example.data.AudioTrack?) -> Unit)? = null,
    onPublish: (String) -> Unit
) {
    val now = System.currentTimeMillis()
    val active = remember(friends, now / 60_000L) { friends.filter { it.second.text.isNotBlank() && it.second.updatedAt >= now - NOTE_LIFE_MS }.distinctBy { it.first.uid }.sortedByDescending { it.second.updatedAt } }
    var editor by remember { mutableStateOf(false) }
    var draft by remember(myNote?.text) { mutableStateOf(myNote?.text.orEmpty()) }
    var viewed by remember { mutableStateOf<Pair<User, UserNote>?>(null) }
    // People who are online but have no note: shown after the notes, same size, no bubble.
    val onlineOnly = remember(online, active) { val noted = active.map { it.first.uid }.toSet(); online.filter { it.uid !in noted && it.uid != me?.uid }.take(30) }
    var sound by remember(myNote?.audioUrl) { mutableStateOf(myNote?.takeIf { it.audioUrl.isNotBlank() }?.let { com.example.data.AudioTrack(id = it.audioUrl, title = it.audioTitle, artist = it.audioArtist, url = it.audioUrl) }) }
    var pickSound by remember { mutableStateOf(false) }
    if (pickSound && audioConfig != null) AudioLibrarySheet(audioConfig, onPick = { sound = it; pickSound = false }, onDismiss = { pickSound = false })
    // @mention candidates: anyone the caller passed, plus friends and who is online (never me).
    val mentionCandidates = remember(mentionUsers, friends, online, me?.uid) {
        (mentionUsers + friends.map { it.first } + online)
            .filter { it.uid.isNotBlank() && it.uid != me?.uid && it.name.isNotBlank() }
            .distinctBy { it.uid }
    }
    val playingUrl by AudioStreamPlayer.playingUrl.collectAsState()
    val audioReady = audioConfig != null && onPublishWithSound != null && enabledAudioSources(audioConfig).isNotEmpty()
    val myNoteLive = myNote?.takeIf { it.text.isNotBlank() && it.updatedAt >= now - NOTE_LIFE_MS }
    val motion = rememberInfiniteTransition(label = "notes")
    val spin by motion.animateFloat(0f, 360f, infiniteRepeatable(tween(7000, easing = LinearEasing)), label = "ring")
    val bob by motion.animateFloat(-2f, 2f, infiniteRepeatable(tween(1900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")

    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "my_note") {
            NoteBubbleItem(
                name = if (myNoteLive != null) "Your note" else "Add note", image = me?.profileImageUrl.orEmpty(), initial = me?.name?.take(1)?.uppercase().orEmpty().ifBlank { "+" },
                note = myNoteLive?.text ?: "Share a thought…", colors = if (myNoteLive != null) noteColors(myNoteLive.text) else listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary),
                live = myNoteLive != null, spin = spin, bob = bob, showAdd = myNoteLive == null,
                hasMusic = !myNoteLive?.audioUrl.isNullOrBlank()
            ) { draft = myNote?.text.orEmpty(); editor = true }
        }
        items(active, key = { it.first.uid }) { (user, note) ->
            NoteBubbleItem(
                name = user.name.substringBefore(' ').ifBlank { "Friend" }, image = user.profileImageUrl, initial = user.name.take(1).uppercase(),
                note = note.text, colors = noteColors(note.text), live = true, spin = spin, bob = bob, showAdd = false, online = user.isOnline,
                hasMusic = note.audioUrl.isNotBlank()
            ) { viewed = user to note }
        }
        items(onlineOnly, key = { "on_" + it.uid }) { user ->
            NoteBubbleItem(
                name = user.name.substringBefore(' ').ifBlank { "Friend" }, image = user.profileImageUrl, initial = user.name.take(1).uppercase(),
                note = "", colors = listOf(Color(0xFF2EE86F), Color(0xFF36D8E6)), live = false, spin = spin, bob = bob, showAdd = false, online = true, bubble = false
            ) { onOpenChat(user) }
        }
    }

    if (editor) Dialog(onDismissRequest = { editor = false }) {
        Surface(shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 8.dp) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(Brush.linearGradient(noteColors(draft.ifBlank { "note" }))), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.AlternateEmail, null, tint = Color.White, modifier = Modifier.size(19.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Your 24-hour note", fontWeight = FontWeight.Black, fontSize = 18.sp)
                        Text("Mention a friend with @ · add a sound 🎵", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                // Gradient thought-bubble preview; mentions and the picked sound show live.
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(noteColors(draft.ifBlank { "note" })))
                        .border(1.dp, Color.White.copy(alpha = .35f), RoundedCornerShape(24.dp)).padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (draft.isBlank()) Text("Your note preview", color = Color.White.copy(alpha = .85f), fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.Center)
                    else Text(highlightedNote(draft), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.Center)
                    sound?.let { picked ->
                        Row(
                            Modifier.clip(CircleShape).background(Color.Black.copy(alpha = .25f)).border(1.dp, Color.White.copy(alpha = .4f), CircleShape)
                                .clickable { AudioStreamPlayer.toggle(picked.url) }.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(Icons.Default.MusicNote, null, tint = Color.White, modifier = Modifier.size(15.dp))
                            Text(picked.title.ifBlank { "Sound" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 150.dp))
                            EqualizerBars(Color.White, playing = playingUrl == picked.url)
                        }
                    }
                }
                OutlinedTextField(
                    draft, { draft = it.take(80) }, label = { Text("Visible only to your friends") },
                    supportingText = { Text("${draft.length}/80") }, minLines = 2, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                    trailingIcon = {
                        IconButton(onClick = {
                            // Drop an "@" at the end; the friend picker below takes it from there.
                            if (trailingMention(draft) == null && draft.length < 80) draft = (draft + if (draft.isEmpty() || draft.endsWith(" ")) "@" else " @").take(80)
                        }) { Icon(Icons.Default.AlternateEmail, "Mention a friend", tint = MaterialTheme.colorScheme.primary) }
                    }
                )
                // @mention picker: appears while typing "@…" (or after tapping the @ button).
                trailingMention(draft)?.let { token ->
                    val typed = token.groupValues[1].removePrefix("@")
                    val matches = mentionCandidates.filter {
                        typed.isBlank() || it.name.contains(typed, ignoreCase = true) || it.username.contains(typed, ignoreCase = true)
                    }.take(12)
                    if (matches.isEmpty()) Text(
                        if (mentionCandidates.isEmpty()) "No friends to mention yet — add friends first." else "No friend matches “@$typed”.",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    ) else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        matches.forEach { friend ->
                            AssistChip(
                                onClick = {
                                    val start = token.range.first + if (draft.getOrNull(token.range.first) == '@') 0 else 1
                                    draft = (draft.substring(0, start) + mentionHandle(friend)).take(80)
                                },
                                leadingIcon = {
                                    Box(Modifier.size(22.dp).clip(CircleShape).background(Brush.linearGradient(noteColors(friend.name))), contentAlignment = Alignment.Center) {
                                        Text(friend.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Black, fontSize = 11.sp)
                                        if (friend.profileImageUrl.isNotBlank()) AsyncImage(friend.profileImageUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize().clip(CircleShape))
                                    }
                                },
                                label = { Text(friend.name.substringBefore(' ') + if (friend.username.isNotBlank()) "  @${friend.username.removePrefix("@")}" else "", fontSize = 12.sp) }
                            )
                        }
                    }
                }
                // Mentions already in the draft, as removable chips.
                Regex("""@[\p{L}\p{N}_.-]+""").findAll(draft).map { it.value }.distinct().toList().takeIf { it.isNotEmpty() }?.let { mentions ->
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        mentions.forEach { mention ->
                            InputChip(
                                selected = true, onClick = { draft = draft.replace(mention, "").replace(Regex(" {2,}"), " ").trimStart() },
                                label = { Text(mention, fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                                trailingIcon = { Icon(Icons.Default.Close, "Remove mention", modifier = Modifier.size(14.dp)) }
                            )
                        }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("😊 Feeling good", "😴 Sleepy", "📚 Studying", "🎧 Listening to music", "🍕 Hungry", "💼 Busy at work", "🏏 Watching the match", "✈️ Travelling", "🤒 Not well").forEach { mood ->
                        AssistChip(onClick = { draft = mood }, label = { Text(mood, fontSize = 12.sp) })
                    }
                }
                if (audioReady) {
                    val picked = sound
                    if (picked != null) AudioTrackChip(picked.title, picked.artist, picked.artwork, picked.url, picked.source, onRemove = { AudioStreamPlayer.stop(); sound = null })
                    else OutlinedButton(onClick = { pickSound = true }, shape = CircleShape, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.MusicNote, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Add a sound to this note")
                    }
                } else {
                    // Library off / not wired by the caller: say so instead of hiding the feature.
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .5f)).padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        Text("Music for notes is turned off right now.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!myNote?.text.isNullOrBlank()) TextButton(onClick = { AudioStreamPlayer.stop(); onPublish(""); editor = false }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { AudioStreamPlayer.stop(); editor = false }) { Text("Cancel") }
                    Button(enabled = draft.isNotBlank(), onClick = {
                        AudioStreamPlayer.stop()
                        if (onPublishWithSound != null) onPublishWithSound(draft.trim(), sound) else onPublish(draft.trim())
                        editor = false
                    }, shape = CircleShape) { Text("Share for 24h") }
                }
            }
        }
    }
    viewed?.let { (user, note) ->
        Dialog(onDismissRequest = { AudioStreamPlayer.stop(); viewed = null }) {
            Column(
                Modifier.clip(RoundedCornerShape(32.dp)).background(Brush.linearGradient(noteColors(note.text))).padding(22.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(Color.White.copy(alpha = .25f)).border(2.dp, Color.White.copy(alpha = .8f), CircleShape), contentAlignment = Alignment.Center) {
                    Text(user.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Black, fontSize = 26.sp)
                    if (user.profileImageUrl.isNotBlank()) AsyncImage(user.profileImageUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize().clip(CircleShape))
                }
                Text(user.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(highlightedNote(note.text), color = Color.White, fontWeight = FontWeight.Black, fontSize = 22.sp, lineHeight = 28.sp, textAlign = TextAlign.Center)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Schedule, null, tint = Color.White.copy(alpha = .8f), modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(relativeTimeLabel(note.updatedAt) + "  ·  " + noteTimeLeft(note.updatedAt, System.currentTimeMillis()), color = Color.White.copy(alpha = .85f), fontSize = 12.sp)
                }
                if (note.audioUrl.isNotBlank()) AudioTrackChip(note.audioTitle.ifBlank { "Sound" }, note.audioArtist, "", note.audioUrl, "", light = true)
                // React or reply: both arrive in your chat with this person, quoting the note.
                var reacted by remember(note.updatedAt) { mutableStateOf("") }
                var reply by remember(note.updatedAt) { mutableStateOf("") }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("❤️", "😂", "😢", "🔥", "👍", "🥰", "😍", "🤣").forEach { emoji ->
                        Box(
                            Modifier.size(40.dp).graphicsLayer { val s = if (reacted == emoji) 1.25f else 1f; scaleX = s; scaleY = s }
                                .clip(CircleShape).background(Color.White.copy(alpha = if (reacted == emoji) .38f else .18f))
                                .clickable(enabled = reacted.isBlank()) { reacted = emoji; onReply(user, "$emoji  Reacted to your note: “${note.text.take(60)}”") },
                            contentAlignment = Alignment.Center
                        ) { Text(emoji, fontSize = 19.sp) }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().clip(CircleShape).background(Color.Black.copy(alpha = .22f)).border(1.dp, Color.White.copy(alpha = .35f), CircleShape).padding(start = 14.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = reply, onValueChange = { reply = it.take(300) }, singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                        modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                        decorationBox = { inner -> Box { if (reply.isEmpty()) Text("Reply to ${user.name.substringBefore(' ')}…", color = Color.White.copy(alpha = .7f), fontSize = 14.sp); inner() } }
                    )
                    IconButton(enabled = reply.isNotBlank(), onClick = {
                        onReply(user, "↩︎ Your note “${note.text.take(60)}”\n${reply.trim()}"); reply = ""; AudioStreamPlayer.stop(); viewed = null
                    }) { Icon(Icons.AutoMirrored.Filled.Send, "Send reply", tint = Color.White.copy(alpha = if (reply.isNotBlank()) 1f else .4f)) }
                }
                Row {
                    TextButton(onClick = { AudioStreamPlayer.stop(); viewed = null; onOpenChat(user) }) { Text("Open chat", color = Color.White, fontWeight = FontWeight.Bold) }
                    TextButton(onClick = { AudioStreamPlayer.stop(); viewed = null }) { Text("Close", color = Color.White, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun NoteBubbleItem(
    name: String, image: String, initial: String, note: String, colors: List<Color>, live: Boolean,
    spin: Float, bob: Float, showAdd: Boolean, online: Boolean = false, bubble: Boolean = true, hasMusic: Boolean = false, onClick: () -> Unit
) {
    Column(Modifier.width(86.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        // People without a note keep the same height so every picture lines up.
        if (!bubble) Spacer(Modifier.height(36.dp)) else Box(
            Modifier.graphicsLayer { translationY = bob * density }
                .clip(RoundedCornerShape(16.dp))
                .background(if (live) Brush.linearGradient(colors) else Brush.linearGradient(listOf(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.surfaceVariant)))
                .border(1.dp, if (live) Color.White.copy(alpha = .4f) else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                .padding(horizontal = 8.dp, vertical = 5.dp).widthIn(min = 44.dp, max = 86.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (hasMusic) Icon(Icons.Default.MusicNote, null, tint = Color.White, modifier = Modifier.size(11.dp))
                Text(note, color = if (live) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, lineHeight = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
        if (bubble) Row(Modifier.padding(start = 10.dp).align(Alignment.Start)) {
            Box(Modifier.padding(top = 1.dp).size(6.dp).clip(CircleShape).background(if (live) colors.first() else MaterialTheme.colorScheme.surfaceVariant))
            Box(Modifier.padding(top = 5.dp, start = 1.dp).size(3.dp).clip(CircleShape).background(if (live) colors.first() else MaterialTheme.colorScheme.surfaceVariant))
        }
        Box(Modifier.size(60.dp), contentAlignment = Alignment.Center) {
            if (live || !bubble) Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = spin }.clip(CircleShape).background(Brush.sweepGradient(colors + colors.first())))
            Box(Modifier.size(54.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
                Box(Modifier.size(50.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Text(initial, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    if (image.isNotBlank()) AsyncImage(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize().clip(CircleShape))
                }
            }
            if (showAdd) Box(Modifier.align(Alignment.BottomEnd).size(20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).border(2.dp, MaterialTheme.colorScheme.background, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Add, null, tint = Color.White, modifier = Modifier.size(13.dp))
            } else if (online) Box(Modifier.align(Alignment.BottomEnd).size(14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background).padding(2.dp)) {
                Box(Modifier.fillMaxSize().clip(CircleShape).background(Color(0xFF2EE86F)))
            }
            if (hasMusic) Box(
                Modifier.align(Alignment.BottomStart).size(20.dp).clip(CircleShape).background(Brush.linearGradient(colors))
                    .border(2.dp, MaterialTheme.colorScheme.background, CircleShape),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.MusicNote, "Note has a sound", tint = Color.White, modifier = Modifier.size(11.dp)) }
        }
        Spacer(Modifier.height(3.dp))
        Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
