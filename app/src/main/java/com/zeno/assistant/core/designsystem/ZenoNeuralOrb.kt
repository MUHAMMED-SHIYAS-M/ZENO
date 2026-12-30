package com.zeno.assistant.core.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zeno.assistant.core.common.ZenoOrbState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private data class NeuralNode(
    val x: Float,
    val y: Float,
    val z: Float,
    val size: Float,
    val seed: Float,
    val glow: Float
)

private data class AmbientDot(
    val phase: Float,
    val incl: Float,
    val layer: Float,
    val dirSign: Float,
    val size: Float
)

private data class NeuralGeometry(
    val nodes: List<NeuralNode>,
    val edges: List<Pair<Int, Int>>,
    val ambient: List<AmbientDot>
)

private fun buildNeuralGeometry(): NeuralGeometry {
    val rng = Random(42)
    val count = 290
    val goldenAngle = PI * (3.0 - sqrt(5.0))
    val nodes = ArrayList<NeuralNode>(count)

    for (i in 0 until count) {
        val yBase = 1f - (i.toFloat() / (count - 1).toFloat()) * 2f
        val theta = goldenAngle * i + (rng.nextFloat() - 0.5) * 0.08
        val y = (yBase + (rng.nextFloat() - 0.5f) * 0.04f).coerceIn(-0.995f, 0.995f)
        val rY = sqrt((1f - y * y).coerceAtLeast(0f))
        val x = (cos(theta) * rY).toFloat()
        val z = (sin(theta) * rY).toFloat()

        nodes.add(
            NeuralNode(
                x = x,
                y = y,
                z = z,
                size = 2.0f + rng.nextFloat() * 2.4f,
                seed = rng.nextFloat(),
                glow = 0.65f + rng.nextFloat() * 0.35f
            )
        )
    }

    // Connect nearby Fibonacci neighbors to form organic neural filaments
    val edges = ArrayList<Pair<Int, Int>>(count * 2)
    val maxDistSq = 0.145f
    for (i in nodes.indices) {
        val a = nodes[i]
        var links = 0
        for (j in i + 1 until nodes.size) {
            if (links >= 2) break
            val b = nodes[j]
            val dx = a.x - b.x
            val dy = a.y - b.y
            val dz = a.z - b.z
            val d2 = dx * dx + dy * dy + dz * dz
            if (d2 in 0.008f..maxDistSq) {
                edges.add(i to j)
                links++
            }
        }
    }

    val ambient = List(64) {
        AmbientDot(
            phase = rng.nextFloat() * (2f * PI.toFloat()),
            incl = (rng.nextFloat() - 0.5f) * PI.toFloat(),
            layer = rng.nextFloat(),
            dirSign = if (it % 2 == 0) 1f else -1f,
            size = 1.6f + rng.nextFloat() * 2.4f
        )
    }

    return NeuralGeometry(nodes, edges, ambient)
}

/**
 * Spectral latitude gradient inspired by the ZENO Stitch Glowing AI Orb:
 * Upper: Electric Cyan / Blue / Violet
 * Middle: Deep Purple / Magenta / Pink
 * Lower: Vibrant Red / Orange / Gold
 */
private fun spectralColor(y: Float, x: Float, seed: Float, time: Float): Color {
    val lat = (y * 1.08f + sin(x * 3.2f + time * 0.6f) * 0.09f + (seed - 0.5f) * 0.14f)
        .coerceIn(-1f, 1f)

    val cyan = Color(0xFF22D3EE)
    val blue = Color(0xFF38BDF8)
    val violet = Color(0xFF8B5CF6)
    val purple = Color(0xFF9333EA)
    val magenta = Color(0xFFEC4899)
    val pink = Color(0xFFF472B6)
    val red = Color(0xFFEF4444)
    val orange = Color(0xFFF97316)
    val gold = Color(0xFFFACC15)

    val upper = lerp(
        violet,
        lerp(blue, cyan, smoothstep(0.35f, 0.95f, lat)),
        smoothstep(0.15f, 0.65f, lat)
    )
    val mid = lerp(
        magenta,
        lerp(purple, pink, 0.5f + 0.5f * sin(seed * 12f + time * 0.5f)),
        0.5f
    )
    val lower = lerp(
        red,
        lerp(orange, gold, smoothstep(-0.35f, -0.95f, lat)),
        smoothstep(-0.15f, -0.65f, lat)
    )

    val blended = lerp(mid, upper, smoothstep(0.05f, 0.45f, lat))
    return lerp(blended, lower, smoothstep(-0.05f, -0.45f, lat))
}

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Bulletproof native Jetpack Compose 3D Neural Glowing AI Orb.
 *
 * Unlike WebView/WebGL inside translucent overlay activities (which can render blank on Samsung One UI),
 * this renders immediately on frame 1 at 60–120 FPS over ANY window or lock screen.
 */
@Composable
fun ZenoNeuralOrb(
    state: ZenoOrbState,
    audioLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 240.dp
) {
    val geometry = remember { buildNeuralGeometry() }
    var time by remember { mutableFloatStateOf(0f) }

    val smoothAmp by animateFloatAsState(
        targetValue = audioLevel.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 75),
        label = "zeno_amp"
    )

    val isIdle = state == ZenoOrbState.IDLE || state == ZenoOrbState.OFFLINE || state == ZenoOrbState.ERROR
    val isListening = state == ZenoOrbState.LISTENING
    val isThinking = state == ZenoOrbState.THINKING || state == ZenoOrbState.EXECUTING
    val isSpeaking = state == ZenoOrbState.SPEAKING

    val wIdle by animateFloatAsState(if (isIdle) 1f else 0f, tween(450), label = "w_idle")
    val wListen by animateFloatAsState(if (isListening) 1f else 0f, tween(450), label = "w_listen")
    val wThink by animateFloatAsState(if (isThinking) 1f else 0f, tween(450), label = "w_think")
    val wSpeak by animateFloatAsState(if (isSpeaking) 1f else 0f, tween(450), label = "w_speak")

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lastNanos != 0L) {
                    val dt = ((nanos - lastNanos) / 1_000_000_000f).coerceAtMost(0.05f)
                    time += dt
                }
                lastNanos = nanos
            }
        }
    }

    // Pre-allocated projected coordinate arrays so zero GC churn per frame
    val px = remember(geometry) { FloatArray(geometry.nodes.size) }
    val py = remember(geometry) { FloatArray(geometry.nodes.size) }
    val pz = remember(geometry) { FloatArray(geometry.nodes.size) }
    val ry = remember(geometry) { FloatArray(geometry.nodes.size) }
    val rx = remember(geometry) { FloatArray(geometry.nodes.size) }

    Box(
        modifier = modifier
            .size(size)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val baseRadius = this.size.minDimension * 0.34f

            // Synthetic organic syllable envelope while speaking if external amp is quiet
            val synthSpeak = if (isSpeaking && smoothAmp < 0.08f) {
                val syl = (sin(time * 8.2f).coerceAtLeast(0f) * 0.45f) +
                    (sin(time * 13.7f + 1.1f).coerceAtLeast(0f) * 0.30f) +
                    (cos(time * 4.3f).coerceAtLeast(0f) * 0.25f)
                (syl * (0.6f + 0.4f * sin(time * 1.9f))).coerceIn(0f, 1f)
            } else {
                smoothAmp
            }

            // Soft luminous multi-band outer aura (ensures unmistakable visibility immediately)
            val auraScale = 1.68f + wListen * 0.16f + synthSpeak * wSpeak * 0.22f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x5538BDF8),
                        Color(0x389048F0),
                        Color(0x18EC4899),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = baseRadius * auraScale
                ),
                radius = baseRadius * auraScale,
                center = Offset(cx, cy)
            )

            // Dark translucent core sphere giving crisp 3D depth over bright apps
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xD902040A),
                        Color(0xB8040814),
                        Color(0x00000000)
                    ),
                    center = Offset(cx, cy),
                    radius = baseRadius * 1.06f
                ),
                radius = baseRadius * 1.06f,
                center = Offset(cx, cy)
            )

            // Continuous orbital rotation (accelerates smoothly while Thinking)
            val spinY = time * (0.22f + wThink * 0.62f + wSpeak * 0.20f + wListen * 0.14f)
            val spinX = sin(time * 0.18f) * 0.22f
            val cosY = cos(spinY)
            val sinY = sin(spinY)
            val cosX = cos(spinX)
            val sinX = sin(spinX)

            val waveStrength = 0.030f + wListen * (0.022f + synthSpeak * 0.06f) +
                wThink * 0.036f + wSpeak * (0.032f + synthSpeak * 0.085f)
            val breath = sin(time * 1.25f) * 0.022f * wIdle
            val speakExpand = synthSpeak * 0.12f * wSpeak

            // Project 3D Fibonacci neural points
            for (i in geometry.nodes.indices) {
                val n = geometry.nodes[i]
                // Rotate around Y
                val x1 = n.x * cosY + n.z * sinY
                val z1 = -n.x * sinY + n.z * cosY
                // Rotate around X
                val y2 = n.y * cosX - z1 * sinX
                val z2 = n.y * sinX + z1 * cosX

                val w1 = sin(x1 * 4.8f + time * 1.35f) * cos(y2 * 4.2f - time * 1.05f)
                val w2 = sin(z2 * 6.5f - time * 1.75f + y2 * 3.1f)
                val listenWave = sin(y2 * 12f - time * 4.8f) * (0.018f + synthSpeak * 0.025f) * wListen
                val r = (0.94f + breath + speakExpand + (w1 * 0.62f + w2 * 0.38f) * waveStrength + listenWave)

                val x3 = x1 * r
                val y3 = y2 * r
                val z3 = z2 * r

                val depth = 1f / (2.35f - z3 * 0.72f)
                px[i] = cx + x3 * baseRadius * depth * 2.25f
                py[i] = cy + y3 * baseRadius * depth * 2.25f
                pz[i] = z3
                rx[i] = x3
                ry[i] = y3
            }

            // 1. Draw glowing interconnected neural filaments
            val lineAlphaBoost = 0.28f + wListen * 0.16f + wThink * 0.22f + wSpeak * (0.16f + synthSpeak * 0.3f)
            for ((a, b) in geometry.edges) {
                val avgZ = (pz[a] + pz[b]) * 0.5f
                val frontMask = smoothstep(-0.55f, 0.72f, avgZ).pow(1.35f)
                if (frontMask < 0.06f) continue
                val col = spectralColor((ry[a] + ry[b]) * 0.5f, rx[a], geometry.nodes[a].seed, time)
                val pulse = 0.65f + 0.35f * sin(time * (1.8f + wThink * 3.0f) + geometry.nodes[a].seed * 25f)
                drawLine(
                    color = col.copy(alpha = (frontMask * pulse * lineAlphaBoost).coerceIn(0f, 0.9f)),
                    start = Offset(px[a], py[a]),
                    end = Offset(px[b], py[b]),
                    strokeWidth = 1.1.dp.toPx(),
                    blendMode = BlendMode.Plus
                )
            }

            // 2. Draw glowing neural nodes (crisp core + soft bloom halo)
            val nodeBoost = 1.05f + wListen * (0.32f + synthSpeak * 0.45f) + wThink * 0.26f + wSpeak * (0.28f + synthSpeak * 0.7f)
            for (i in geometry.nodes.indices) {
                val z = pz[i]
                val frontMask = smoothstep(-0.72f, 0.72f, z)
                val rimBoost = (1f - abs(z)).coerceIn(0f, 1f).pow(2.2f) * 0.55f
                val n = geometry.nodes[i]
                val twinkle = 0.78f + 0.22f * sin(time * 2.6f + n.seed * 31.4f)
                val alpha = ((frontMask.pow(1.25f) * 0.92f + rimBoost) * twinkle * n.glow * nodeBoost)
                    .coerceIn(0f, 1f)
                if (alpha < 0.06f) continue

                val col = spectralColor(ry[i], rx[i], n.seed, time)
                val pos = Offset(px[i], py[i])
                val radiusPx = (n.size + synthSpeak * (wSpeak + wListen) * 1.4f) * (0.72f + frontMask * 0.5f) * density * 0.6f

                // Neon halo
                drawCircle(
                    color = col.copy(alpha = (alpha * 0.36f).coerceIn(0f, 1f)),
                    radius = radiusPx * 2.7f,
                    center = pos,
                    blendMode = BlendMode.Plus
                )
                // Bright glowing core
                drawCircle(
                    color = lerp(col, Color.White, 0.45f).copy(alpha = alpha),
                    radius = radiusPx,
                    center = pos,
                    blendMode = BlendMode.Plus
                )
            }

            // 3. Draw floating ambient boundary particles
            for (d in geometry.ambient) {
                val speed = (0.14f + d.layer * 0.2f) * (1f + wThink * 1.8f + wSpeak * (0.5f + synthSpeak))
                val theta = d.phase + time * speed * d.dirSign
                val orbitR = 1.02f + d.layer * 0.28f + sin(time * 0.9f + d.phase * 3f) * 0.03f + wListen * 0.06f
                val x3 = cos(theta) * cos(d.incl) * orbitR
                val y3 = sin(d.incl) * orbitR
                val z3 = sin(theta) * cos(d.incl) * orbitR
                val depth = 1f / (2.35f - z3 * 0.72f)
                val sx = cx + x3 * baseRadius * depth * 2.25f
                val sy = cy + y3 * baseRadius * depth * 2.25f
                val zFade = smoothstep(-0.7f, 0.6f, z3) * 0.7f + 0.3f
                val twinkle = 0.55f + 0.45f * sin(time * 2.4f + d.phase * 7f)
                val col = spectralColor(y3, x3, d.layer, time)
                val a = (zFade * twinkle * (0.55f + wListen * 0.25f + wSpeak * synthSpeak * 0.35f)).coerceIn(0f, 1f)
                drawCircle(
                    color = col.copy(alpha = a * 0.45f),
                    radius = d.size * 2.2f * depth * density,
                    center = Offset(sx, sy),
                    blendMode = BlendMode.Plus
                )
                drawCircle(
                    color = lerp(col, Color.White, 0.5f).copy(alpha = a),
                    radius = d.size * 0.85f * depth * density,
                    center = Offset(sx, sy),
                    blendMode = BlendMode.Plus
                )
            }
        }
    }
}
