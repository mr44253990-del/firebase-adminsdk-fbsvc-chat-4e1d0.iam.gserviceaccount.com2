package com.example.call

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Local mic colour (cyan) vs remote voice colour (call accent) — used by ring + legend. */
val LocalVoiceColor = Color(0xFF39C8FF)

/**
 * Animated caller avatar for 1:1 calls (coded, no emoji/assets):
 *  - "calling"/"ringing": sonar ripples + rotating comet arc + orbiting satellites.
 *  - "connected": the equalizer ring, glow and avatar scale follow the *real* voice
 *    amplitude (v7.2): outer bars = the other person's voice, inner ring = your mic.
 *    Loud speech makes a tall bright ring; silence settles to a calm thin ring.
 *  - anything else (connecting/reconnecting): a dashed spinner ring.
 *
 * Reduce-motion removes every infinite transition; the level ring still updates
 * (it is information, not decoration) but without pulsing or scaling.
 */
@Composable
fun CallAvatarAura(
    image: String,
    name: String,
    accent: Color,
    status: String,
    muted: Boolean = false,
    levels: CallAudioLevels = CallAudioLevels(),
    reduceMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val spin: Float
    val wave: Float
    val breathe: Float
    if (reduceMotion) {
        spin = 0f; wave = 0f; breathe = 1f
    } else {
        val t = rememberInfiniteTransition(label = "aura")
        val spinAnim by t.animateFloat(0f, 360f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "spin")
        val waveAnim by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "wave")
        val breatheAnim by t.animateFloat(.97f, 1.04f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "breathe")
        spin = spinAnim; wave = waveAnim; breathe = breatheAnim
    }
    // Interpolate between the ~8 stats samples/s so the ring moves smoothly.
    val remote by animateFloatAsState(levels.remote, tween(140, easing = LinearEasing), label = "remote_level")
    val local by animateFloatAsState(if (muted) 0f else levels.local, tween(140, easing = LinearEasing), label = "local_level")
    val ringing = status == "calling" || status == "ringing"
    val connected = status == "connected"
    Box(modifier.size(230.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(230.dp)) {
            val c = center
            val avatarR = 69.dp.toPx()
            when {
                ringing -> {
                    repeat(3) { k ->
                        val p = if (reduceMotion) (k + 1) / 4f else (wave + k / 3f) % 1f
                        drawCircle(accent.copy(alpha = (1f - p) * .45f), radius = avatarR + (size.minDimension / 2 - avatarR) * p, center = c, style = Stroke(width = 2.dp.toPx() * (1.4f - p)))
                    }
                    rotate(spin, c) {
                        val r = avatarR + 12.dp.toPx()
                        drawArc(
                            Brush.sweepGradient(listOf(Color.Transparent, accent.copy(alpha = .2f), accent, Color.White), center = c),
                            startAngle = 0f, sweepAngle = 300f, useCenter = false,
                            topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2),
                            style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                    if (!reduceMotion) repeat(3) { k ->
                        val a = Math.toRadians((spin * 1.4 + k * 120.0) % 360.0)
                        val r = avatarR + 26.dp.toPx()
                        drawCircle(if (k == 0) Color.White else accent, radius = (4 - k).dp.toPx(), center = Offset(c.x + (r * cos(a)).toFloat(), c.y + (r * sin(a)).toFloat()))
                    }
                }
                connected -> {
                    // Glow grows and brightens with the other person's voice.
                    val glowR = avatarR * (1.35f + .55f * remote) * if (reduceMotion) 1f else breathe
                    drawCircle(
                        Brush.radialGradient(listOf(accent.copy(alpha = .14f + .38f * remote), Color.Transparent), center = c, radius = glowR),
                        radius = glowR, center = c
                    )
                    // Inner ring = your own mic level (cyan). Silent/muted = hairline.
                    drawCircle(
                        LocalVoiceColor.copy(alpha = .18f + .72f * local),
                        radius = avatarR + 5.dp.toPx() + 4.dp.toPx() * local, center = c,
                        style = Stroke(width = 1.5.dp.toPx() + 3.5.dp.toPx() * local)
                    )
                    // Outer equalizer = remote voice. Bar shape keeps a gentle wave so it
                    // still looks alive at low volume, but height is driven by amplitude:
                    // silence ≈ 4dp stubs, loud speech ≈ full 30dp bars.
                    val bars = 44
                    for (i in 0 until bars) {
                        val ang = 2 * PI * i / bars - PI / 2
                        val shape = (.45f + .55f * ((sin(ang * 3 + wave * 2 * PI) * sin(ang * 5 - wave * 4 * PI) + 1) / 2).toFloat())
                        val amp = (0.10f + 0.90f * remote) * shape
                        val r0 = avatarR + 12.dp.toPx()
                        val r1 = r0 + 3.dp.toPx() + 27.dp.toPx() * amp
                        drawLine(
                            accent.copy(alpha = .30f + .70f * amp),
                            Offset(c.x + (r0 * cos(ang)).toFloat(), c.y + (r0 * sin(ang)).toFloat()),
                            Offset(c.x + (r1 * cos(ang)).toFloat(), c.y + (r1 * sin(ang)).toFloat()),
                            strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round
                        )
                    }
                    // Speaking halo: a soft ring that only appears while they talk.
                    if (remote > CallAudioLevels.SPEAKING_THRESHOLD) {
                        drawCircle(
                            accent.copy(alpha = .35f * remote),
                            radius = avatarR + 16.dp.toPx() + 22.dp.toPx() * remote, center = c,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }
                else -> rotate(spin * 1.5f, c) {
                    val r = avatarR + 12.dp.toPx()
                    for (i in 0 until 12) drawArc(
                        accent.copy(alpha = .25f + .75f * i / 12f), startAngle = i * 30f, sweepAngle = 16f, useCenter = false,
                        topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2), style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
        }
        AsyncImage(
            model = image.ifBlank { null }, contentDescription = name,
            error = painterResource(R.drawable.img_app_logo), contentScale = ContentScale.Crop,
            modifier = Modifier.size(138.dp)
                .scale(if (connected && !reduceMotion) 1f + .035f * remote else 1f)
                .clip(CircleShape)
                .border(3.dp, Brush.sweepGradient(listOf(accent, Color.White.copy(alpha = .9f), accent)), CircleShape)
        )
    }
}

/**
 * Rolling real-amplitude waveform under the call status (v7.2): each bar is one
 * measured voice sample (whoever is louder), newest on the right — like a voice
 * note being recorded live. Legend dots show whose voice is active right now.
 */
@Composable
fun VoiceLevelWaveform(
    levels: CallAudioLevels,
    muted: Boolean,
    remoteName: String,
    accent: Color,
    reduceMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val history = remember { mutableStateListOf<Float>() }
    val currentLevels = androidx.compose.runtime.rememberUpdatedState(levels)
    // Timer-driven (not keyed on levels) so silence still scrolls the waveform flat
    // instead of freezing the last loud bars on screen.
    LaunchedEffect(Unit) {
        while (true) {
            history.add(currentLevels.value.dominant)
            while (history.size > 36) history.removeAt(0)
            kotlinx.coroutines.delay(140)
        }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.width(216.dp).height(34.dp)) {
            val bars = 36
            val slot = size.width / bars
            val midY = size.height / 2
            for (i in 0 until bars) {
                val level = history.getOrNull(i - (bars - history.size)) ?: 0f
                val h = 3.dp.toPx() + (size.height - 4.dp.toPx()) * level
                val x = slot * i + slot / 2
                drawLine(
                    accent.copy(alpha = .35f + .65f * level),
                    Offset(x, midY - h / 2), Offset(x, midY + h / 2),
                    strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            VoiceLegendDot(LocalVoiceColor, active = !muted && levels.localSpeaking, label = if (muted) "You · muted" else "You")
            Spacer(Modifier.width(14.dp))
            VoiceLegendDot(accent, active = levels.remoteSpeaking, label = remoteName.ifBlank { "Them" })
        }
    }
}

@Composable
private fun VoiceLegendDot(color: Color, active: Boolean, label: String) {
    Row(
        Modifier.clip(CircleShape).background(Color.White.copy(alpha = if (active) .16f else .06f))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(if (active) 8.dp else 6.dp).clip(CircleShape).background(color.copy(alpha = if (active) 1f else .45f)))
        Spacer(Modifier.width(6.dp))
        Text(
            label, color = Color.White.copy(alpha = if (active) .95f else .6f),
            fontSize = 11.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1
        )
    }
}
