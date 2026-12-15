package com.example.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * One visual language for the chat top bars (v6.5): the call buttons and the overflow
 * button are the same flat glass — a scheme-tinted translucent fill with a hairline
 * border — instead of glossy gradient orbs next to a flat overflow icon. The 1:1 and
 * group bars share these pieces so avatar, tints and menu style match.
 *
 * [tint] is the bar's content colour (chat-theme aware); pass the scheme onSurface
 * when no chat theme overrides the bar.
 */
@Composable
fun ChatCallPill(onVideo: () -> Unit, onAudio: () -> Unit, modifier: Modifier = Modifier, tint: Color? = null) {
    val scheme = MaterialTheme.colorScheme
    val iconTint = tint ?: scheme.onSurface
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(scheme.surfaceVariant.copy(alpha = .45f))
            .border(1.dp, scheme.outlineVariant.copy(alpha = .55f), RoundedCornerShape(50))
            .padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(0.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlassBarButton(label = "Video call", onClick = onVideo) {
            Icon(Icons.Default.Videocam, null, tint = iconTint, modifier = Modifier.size(19.dp))
        }
        Box(Modifier.width(1.dp).height(18.dp).background(scheme.outlineVariant.copy(alpha = .6f)))
        GlassBarButton(label = "Audio call", onClick = onAudio) {
            Icon(Icons.Default.Call, null, tint = iconTint, modifier = Modifier.size(17.dp))
        }
    }
}

/** Overflow button in the same glass circle as the call pill, with its menu. */
@Composable
fun ChatTopBarOverflow(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    contentDescription: String,
    tint: Color? = null,
    menu: @Composable ColumnScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Box {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(scheme.surfaceVariant.copy(alpha = .45f))
                .border(1.dp, scheme.outlineVariant.copy(alpha = .55f), CircleShape)
                .clickable { onExpandedChange(true) }
                .semantics { this.contentDescription = contentDescription },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.MoreVert, null, tint = tint ?: scheme.onSurface, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            shape = RoundedCornerShape(18.dp),
            containerColor = scheme.surfaceContainerHigh
        ) { menu() }
    }
}

/** Menu row with icon, label and a one-line subtitle (shared by both chat bars). */
@Composable
fun ChatTopBarMenuItem(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    ChatTopBarMenuItem(title, subtitle, onClick) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
                .background(scheme.primaryContainer.copy(alpha = .65f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = scheme.primary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun ChatTopBarMenuItem(title: String, subtitle: String, onClick: () -> Unit, leading: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    DropdownMenuItem(
        text = {
            Column {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(subtitle, fontSize = 11.5.sp, color = scheme.onSurfaceVariant)
            }
        },
        leadingIcon = leading,
        onClick = onClick
    )
}

@Composable
private fun GlassBarButton(label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) .9f else 1f,
        spring(dampingRatio = .6f, stiffness = 600f),
        label = "bar_btn_scale"
    )
    Box(
        Modifier
            .size(36.dp)
            .scale(scale)
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) { content() }
}

/**
 * Static colour-orb glyph for the "Chat theme" menu row. Decorative only — the menu
 * row owns the click (the old version nested a clickable orb inside the row and spun
 * it forever, ignoring reduce-motion).
 */
@Composable
fun ChatThemeOrb(accent: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(34.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(22.dp)) {
            val r = size.minDimension / 2
            drawCircle(
                Brush.sweepGradient(
                    listOf(
                        Color(0xFFFF5F6D), Color(0xFFFFC371), Color(0xFF38EF7D),
                        Color(0xFF56CCF2), Color(0xFFB06AB3), Color(0xFFFF5F6D)
                    )
                ),
                r
            )
            drawCircle(Color.White.copy(alpha = .9f), r * .46f)
            drawCircle(accent, r * .30f)
        }
    }
}

/** Hairline divider sized for the chat top-bar menus. */
@Composable
fun ChatTopBarMenuDivider() {
    HorizontalDivider(
        Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f)
    )
    Spacer(Modifier.height(2.dp))
}
