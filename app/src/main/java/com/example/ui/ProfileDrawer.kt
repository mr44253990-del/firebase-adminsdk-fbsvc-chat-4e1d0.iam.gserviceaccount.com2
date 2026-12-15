package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.User
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * v6.5 profile slide drawer: the old avatar-tap dropdown menu, reborn as a right-side
 * glass panel that slides over the whole Scaffold (top and bottom bars included).
 *
 * Motion: one [Animatable] fraction (0 = off-screen right, 1 = open) driven by a
 * spring (damping 0.8, MediumLow) and by horizontal drag with velocity/fraction snap.
 * Reduce-motion collapses the slide to a short fade. The scrim is a plain dim layer —
 * backdrop blur via the coach-tour graphics layer was rejected here because it would
 * re-record the entire Scaffold (playing feed/reel video included) every frame while
 * the drawer is open, which is exactly the mid-range-phone cost the design skill bans.
 */
@Composable
fun ProfileDrawerHost(
    visible: Boolean,
    onDismiss: () -> Unit,
    user: User?,
    isAdmin: Boolean,
    isStaff: Boolean,
    notificationBadge: Int,
    unreadMessages: Int,
    darkMode: Boolean,
    onDarkModeChange: (Boolean) -> Unit,
    onSearch: () -> Unit,
    onNotifications: () -> Unit,
    onAvatar: () -> Unit,
    onPremium: () -> Unit,
    onMessages: () -> Unit,
    onGroups: () -> Unit,
    onMyProfile: () -> Unit,
    onProfileSettings: () -> Unit,
    onDiscover: () -> Unit,
    onPermissions: () -> Unit,
    onSmartHub: () -> Unit,
    onAiStudio: () -> Unit,
    onWhatsNew: () -> Unit,
    onAdminAnalytics: () -> Unit,
    onAdminCenter: () -> Unit,
    onSignOut: () -> Unit
) {
    val reduceMotion = rememberReduceMotion()
    val fraction = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val panelWidth = minOf(360.dp, (LocalConfiguration.current.screenWidthDp * 0.82f).dp)
    val panelWidthPx = with(LocalDensity.current) { panelWidth.toPx() }

    LaunchedEffect(visible, reduceMotion) {
        val target = if (visible) 1f else 0f
        if (fraction.value == target) return@LaunchedEffect
        if (reduceMotion) fraction.animateTo(target, tween(160))
        else fraction.animateTo(target, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
    }
    if (!visible && fraction.value <= 0.001f) return
    BackHandler(enabled = visible) { onDismiss() }

    val scheme = MaterialTheme.colorScheme
    val dragState = rememberDraggableState { delta ->
        scope.launch { fraction.snapTo((fraction.value - delta / panelWidthPx).coerceIn(0f, 1f)) }
    }
    val settle: (Float) -> Unit = { velocity ->
        // Fling right, or let go past the halfway point, and the drawer closes;
        // anything else springs back open.
        if (velocity > 900f || (velocity > -300f && fraction.value < 0.55f)) onDismiss()
        else scope.launch {
            if (reduceMotion) fraction.animateTo(1f, tween(160))
            else fraction.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
        }
    }

    Box(Modifier.fillMaxSize()) {
        // Scrim over everything (bars included); tap closes.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = fraction.value }
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .semantics { contentDescription = "Close menu" }
        )
        // Panel
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .width(panelWidth)
                .fillMaxHeight()
                .graphicsLayer {
                    alpha = if (reduceMotion) fraction.value else 1f
                    translationX = if (reduceMotion) 0f else (1f - fraction.value) * panelWidthPx
                }
                .clip(RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            scheme.surface.copy(alpha = 0.97f),
                            scheme.surfaceContainerLow.copy(alpha = 0.97f),
                            scheme.surface.copy(alpha = 0.98f)
                        )
                    )
                )
                .border(
                    1.dp,
                    Brush.verticalGradient(
                        listOf(scheme.primary.copy(alpha = .45f), scheme.tertiary.copy(alpha = .25f), Color.Transparent)
                    ),
                    RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)
                )
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    onDragStopped = { velocity -> settle(velocity) }
                )
        ) {
            // Wave / gradient wash along the bottom, behind the scrolling content.
            Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(150.dp)) {
                val w = size.width
                val h = size.height
                fun wave(yBase: Float, amp: Float, color: Color) {
                    val path = Path().apply {
                        moveTo(0f, h)
                        lineTo(0f, yBase)
                        cubicTo(w * .30f, yBase - amp, w * .55f, yBase + amp, w, yBase - amp * .4f)
                        lineTo(w, h)
                        close()
                    }
                    drawPath(path, color)
                }
                wave(h * .45f, 34f, scheme.tertiary.copy(alpha = .13f))
                wave(h * .62f, 26f, scheme.primary.copy(alpha = .16f))
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DrawerHeader(
                    user = user,
                    showShield = isAdmin || isStaff,
                    isStaff = isStaff,
                    notificationBadge = notificationBadge,
                    onSearch = { onDismiss(); onSearch() },
                    onShield = { onDismiss(); onAdminCenter() },
                    onNotifications = { onDismiss(); onNotifications() },
                    onAvatar = { onDismiss(); onAvatar() }
                )
                PremiumCard(user = user) { onDismiss(); onPremium() }

                DrawerRow(Icons.Outlined.Search, listOf(Color(0xFF2E7DFF), Color(0xFF1E5FE0)), tr("Search people and media"), chevron = false) {
                    onDismiss(); onSearch()
                }
                DrawerRow(
                    Icons.Outlined.ChatBubbleOutline, listOf(Color(0xFF5B5BE8), Color(0xFF3D3DD1)),
                    tr("Messages"), badge = unreadMessages
                ) { onDismiss(); onMessages() }
                DrawerRow(Icons.Outlined.Groups, listOf(Color(0xFF7C4DFF), Color(0xFF5E35B1)), tr("Groups")) {
                    onDismiss(); onGroups()
                }
                if (user != null) {
                    DrawerRow(Icons.Outlined.AccountCircle, listOf(Color(0xFF6A5AE0), Color(0xFF4C3BCF)), tr("My profile")) {
                        onDismiss(); onMyProfile()
                    }
                }
                DrawerRow(Icons.Outlined.Settings, listOf(Color(0xFF4F46E5), Color(0xFF3730A3)), tr("Profile & settings")) {
                    onDismiss(); onProfileSettings()
                }
                DrawerRow(Icons.Outlined.Explore, listOf(Color(0xFF1E88E5), Color(0xFF1565C0)), tr("Discover people")) {
                    onDismiss(); onDiscover()
                }
                DrawerRow(Icons.Outlined.Shield, listOf(Color(0xFF6C5CE7), Color(0xFF14A3B8)), tr("Permission manager")) {
                    onDismiss(); onPermissions()
                }
                DrawerRow(Icons.Outlined.TravelExplore, listOf(Color(0xFF19C37D), Color(0xFF14A3B8)), tr("Smart Hub  •  search everything")) {
                    onDismiss(); onSmartHub()
                }
                DrawerRow(Icons.Outlined.AutoAwesome, listOf(Color(0xFF8B7BFF), Color(0xFF36D8E6)), tr("AI Studio  •  rewrite, translate, captions…")) {
                    onDismiss(); onAiStudio()
                }
                DrawerRow(Icons.Outlined.NewReleases, listOf(Color(0xFFFF6FB5), Color(0xFF8B7BFF)), tr("What's new in this update")) {
                    onDismiss(); onWhatsNew()
                }
                if (isAdmin) {
                    DrawerRow(Icons.Outlined.Analytics, listOf(Color(0xFF14B8A6), Color(0xFF0E9384)), tr("Admin analytics dashboard"), chevron = false) {
                        onDismiss(); onAdminAnalytics()
                    }
                    DrawerRow(Icons.Outlined.AdminPanelSettings, listOf(Color(0xFF0EA5A4), Color(0xFF0B8078)), tr("Admin control center")) {
                        onDismiss(); onAdminCenter()
                    }
                }

                Spacer(Modifier.height(4.dp))
                DarkAndLanguageCard(darkMode = darkMode, onDarkModeChange = onDarkModeChange)
                DrawerRow(Icons.Outlined.Logout, listOf(Color(0xFFE11D48), Color(0xFF9F1239)), tr("Sign out"), danger = true) {
                    onDismiss(); onSignOut()
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    HorizontalDivider(Modifier.weight(1f), color = scheme.outlineVariant.copy(alpha = .5f))
                    Text("💙", fontSize = 12.sp, modifier = Modifier.padding(horizontal = 8.dp))
                    HorizontalDivider(Modifier.weight(1f), color = scheme.outlineVariant.copy(alpha = .5f))
                }
                Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "Convo Chat v" + com.example.BuildConfig.VERSION_NAME,
                        fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = scheme.onSurface
                    )
                    Text("Made with ❤️ by Rakib", fontSize = 10.5.sp, color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun DrawerHeader(
    user: User?,
    showShield: Boolean,
    isStaff: Boolean,
    notificationBadge: Int,
    onSearch: () -> Unit,
    onShield: () -> Unit,
    onNotifications: () -> Unit,
    onAvatar: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Image(
            painterResource(R.drawable.img_app_logo),
            contentDescription = "Convo Chat",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(36.dp).clip(CircleShape)
        )
        Spacer(Modifier.width(9.dp))
        Text(
            "Convo",
            style = TextStyle(
                brush = Brush.linearGradient(listOf(scheme.primary, scheme.tertiary)),
                fontSize = 21.sp,
                fontWeight = FontWeight.ExtraBold
            ),
            maxLines = 1
        )
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onSearch, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Outlined.Search, contentDescription = tr("Search people and media"))
        }
        if (showShield) {
            IconButton(onClick = onShield, modifier = Modifier.size(40.dp)) {
                Icon(
                    if (isStaff) Icons.Outlined.Shield else Icons.Outlined.AdminPanelSettings,
                    contentDescription = if (isStaff) "Staff panel" else "Admin tools",
                    tint = scheme.primary
                )
            }
        }
        BadgedBox(
            badge = {
                if (notificationBadge > 0) Badge { Text(notificationBadge.coerceAtMost(99).toString()) }
            }
        ) {
            IconButton(onClick = onNotifications, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Outlined.Notifications, contentDescription = tr("Notifications"))
            }
        }
        IconButton(onClick = onAvatar, modifier = Modifier.size(40.dp)) {
            AsyncImage(
                model = user?.profileImageUrl?.ifBlank { null },
                contentDescription = tr("My profile"),
                error = painterResource(R.drawable.img_app_logo),
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(34.dp).clip(CircleShape)
                    .border(2.dp, scheme.primary.copy(alpha = .65f), CircleShape)
            )
        }
    }
    if (user != null && user.name.isNotBlank()) {
        Text(
            user.name,
            fontWeight = FontWeight.Bold, fontSize = 15.sp, color = scheme.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp, top = 2.dp)
        )
        if (user.username.isNotBlank()) {
            Text(
                "@" + user.username,
                fontSize = 12.sp, color = scheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 2.dp)
            )
        }
    }
}

@Composable
private fun PremiumCard(user: User?, onPremium: () -> Unit) {
    val appLanguage by AppLanguage.code.collectAsState()
    val premiumNow = user?.isPremium == true &&
        (user.premiumPlan.equals("lifetime", true) || user.premiumUntil > System.currentTimeMillis())
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF241B2E), Color(0xFF3A2B14))))
            .border(1.4.dp, Brush.linearGradient(listOf(Color(0xFFFFD766), Color(0xFFFFB300))), RoundedCornerShape(20.dp))
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(52.dp).clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color(0xFFFFD766), Color(0xFFF59E0B)))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.WorkspacePremium, null, tint = Color(0xFF3A2B00), modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Convo Chat Premium", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                Text(
                    when {
                        premiumNow && user?.premiumPlan.equals("lifetime", true) ->
                            if (appLanguage == "bn") "প্রিমিয়াম সক্রিয় • লাইফটাইম" else "Premium active • Lifetime"
                        premiumNow -> {
                            val until = SimpleDateFormat("d MMM yyyy", Locale.ENGLISH).format(Date(user!!.premiumUntil))
                            val plan = user.premiumPlan.ifBlank { "Premium" }
                            if (appLanguage == "bn") "প্রিমিয়াম সক্রিয় • $plan • $until পর্যন্ত"
                            else "Premium active • $plan • until $until"
                        }
                        appLanguage == "bn" -> "আরও ফিচার আনলক করুন"
                        else -> "Unlock more features"
                    },
                    color = Color(0xFFB7A6E8), fontSize = 11.5.sp, fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(9.dp))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Brush.linearGradient(listOf(Color(0xFFFFD766), Color(0xFFFFB300))))
                        .clickable(onClick = onPremium)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        when {
                            premiumNow -> if (appLanguage == "bn") "ম্যানেজ করুন" else "Manage Premium"
                            appLanguage == "bn" -> "প্রিমিয়াম নিন"
                            else -> "Go Premium"
                        },
                        color = Color(0xFF3A2B00), fontWeight = FontWeight.ExtraBold, fontSize = 12.5.sp
                    )
                    Icon(Icons.Filled.KeyboardArrowRight, null, tint = Color(0xFF3A2B00), modifier = Modifier.size(15.dp))
                }
            }
        }
    }
}

@Composable
private fun DarkAndLanguageCard(darkMode: Boolean, onDarkModeChange: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val appLanguage by AppLanguage.code.collectAsState()
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(scheme.surfaceVariant.copy(alpha = .45f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(11.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF3B3B98), Color(0xFF1B1B3A)))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.DarkMode, null, tint = Color(0xFFFFD766), modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(tr("Dark mode"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = scheme.onSurface)
            Switch(checked = darkMode, onCheckedChange = onDarkModeChange)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(11.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF0EA5A4), Color(0xFF2563EB)))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Translate, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(tr("Language"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = scheme.onSurface)
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(scheme.surface.copy(alpha = .7f)).padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                listOf("en" to "EN", "bn" to "বাংলা").forEach { (code, label) ->
                    val selected = appLanguage == code
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (selected) Brush.linearGradient(listOf(scheme.primary, scheme.tertiary))
                                else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                            )
                            .clickable { AppLanguage.set(context, code) }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                            .semantics { contentDescription = if (code == "bn") "বাংলা" else "English" },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerRow(
    icon: ImageVector,
    gradient: List<Color>,
    label: String,
    chevron: Boolean = true,
    danger: Boolean = false,
    badge: Int = 0,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(
                if (danger) Brush.linearGradient(listOf(Color(0xFFE11D48).copy(alpha = .16f), Color(0xFF9F1239).copy(alpha = .16f)))
                else Brush.linearGradient(listOf(scheme.surfaceVariant.copy(alpha = .50f), scheme.surfaceVariant.copy(alpha = .32f)))
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(Brush.linearGradient(gradient)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            modifier = Modifier.weight(1f),
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = if (danger) scheme.error else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (badge > 0) {
            Badge { Text(badge.coerceAtMost(99).toString()) }
            Spacer(Modifier.width(6.dp))
        }
        if (chevron) {
            Icon(Icons.Filled.KeyboardArrowRight, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

/** Light app themes (Theme.kt); everything else named is a dark look. */
private val LIGHT_THEME_NAMES = setOf(
    "light", "aurora light", "frosted light", "milk liquid glass", "dream pink",
    "sky light", "mint light", "peach light", "lavender light", "sand light",
    "anime sky", "rose light", "teal light", "mono light", "arctic light",
    "lemonade light", "paper light"
)

/** Is the app currently showing a dark look, across both theme layers? */
fun drawerDarkModeActive(newDesign: Boolean, themeName: String, systemDark: Boolean): Boolean {
    if (newDesign) return true
    val mode = themeName.lowercase().trim()
    return when {
        mode in LIGHT_THEME_NAMES -> false
        mode in setOf("", "default", "smart", "dynamic") -> systemDark
        else -> true
    }
}
