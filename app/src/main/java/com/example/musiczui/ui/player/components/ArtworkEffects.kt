package com.example.musiczui.ui.player.components

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.example.musiczui.ui.theme.ArtworkEffect
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

private const val TWO_PI = 6.2831855f
private const val SAMPLE_COUNT = 64
private const val PARTICLE_COUNT = 52
private const val DUST_COUNT = 14

/** Cachea el contorno redondeado y el Brush radial para evitar asignaciones por frame. */
private class RingGeometry {
    private var w = -1f
    private var h = -1f
    private var r = -1f
    val path = Path()
    val blobPath = Path()
    val measure = PathMeasure()
    var length = 0f
    val samplePos = FloatArray(SAMPLE_COUNT * 2)
    val sampleNormal = FloatArray(SAMPLE_COUNT * 2)
    val dispX = FloatArray(SAMPLE_COUNT)
    val dispY = FloatArray(SAMPLE_COUNT)

    private var brushW = -1f
    private var brushH = -1f
    private var brushColorA = Color.Unspecified
    private var brushColorB = Color.Unspecified
    var glowBrush: Brush? = null
        private set

    fun ensure(width: Float, height: Float, radius: Float) {
        if (width == w && height == h && radius == r) return
        w = width
        h = height
        r = radius
        path.rewind()
        path.addRoundRect(RoundRect(0f, 0f, width, height, CornerRadius(radius, radius)))
        measure.setPath(path, false)
        length = measure.length
        val cx = width / 2f
        val cy = height / 2f
        for (i in 0 until SAMPLE_COUNT) {
            val d = length * i / SAMPLE_COUNT
            val p = measure.getPosition(d)
            val t = measure.getTangent(d)
            var nx = t.y
            var ny = -t.x
            if (nx * (p.x - cx) + ny * (p.y - cy) < 0f) {
                nx = -nx
                ny = -ny
            }
            samplePos[2 * i] = p.x
            samplePos[2 * i + 1] = p.y
            sampleNormal[2 * i] = nx
            sampleNormal[2 * i + 1] = ny
        }
    }

    fun getOrCreateGlowBrush(width: Float, height: Float, inner: Color, mid: Color): Brush {
        val existing = glowBrush
        if (existing != null && width == brushW && height == brushH && inner == brushColorA && mid == brushColorB) {
            return existing
        }
        brushW = width
        brushH = height
        brushColorA = inner
        brushColorB = mid
        val created = Brush.radialGradient(
            colorStops = arrayOf(
                0f to inner,
                0.58f to mid,
                1f to Color.Transparent
            ),
            center = Offset(width / 2f, height / 2f),
            radius = (width / 2f) * 1.56f
        )
        glowBrush = created
        return created
    }

    /** Construye un Path cerrado suave mediante Bézier cuadráticas a partir de dispX/dispY. */
    fun buildClosedSmoothPath() {
        blobPath.rewind()
        val last = SAMPLE_COUNT - 1
        val startMidX = (dispX[last] + dispX[0]) * 0.5f
        val startMidY = (dispY[last] + dispY[0]) * 0.5f
        blobPath.moveTo(startMidX, startMidY)
        for (i in 0 until SAMPLE_COUNT) {
            val next = (i + 1) % SAMPLE_COUNT
            val midX = (dispX[i] + dispX[next]) * 0.5f
            val midY = (dispY[i] + dispY[next]) * 0.5f
            blobPath.quadraticTo(dispX[i], dispY[i], midX, midY)
        }
        blobPath.close()
    }
}

private class ParticleSeeds {
    private val rnd = Random(42)
    val angle = FloatArray(PARTICLE_COUNT) { rnd.nextFloat() * TWO_PI }
    val phase = FloatArray(PARTICLE_COUNT) { rnd.nextFloat() }
    val speed = FloatArray(PARTICLE_COUNT) { 0.08f + rnd.nextFloat() * 0.14f }
    val size = FloatArray(PARTICLE_COUNT) { 1.1f + rnd.nextFloat() * rnd.nextFloat() * 3.8f }
    val swayAmp = FloatArray(PARTICLE_COUNT) { 0.02f + rnd.nextFloat() * 0.08f }
    val swayFreq = FloatArray(PARTICLE_COUNT) { 0.4f + rnd.nextFloat() * 1.1f }
    val brightness = FloatArray(PARTICLE_COUNT) { 0.55f + rnd.nextFloat() * 0.45f }
    val colorMix = FloatArray(PARTICLE_COUNT) { rnd.nextFloat() }

    val dustAngle = FloatArray(DUST_COUNT) { rnd.nextFloat() * TWO_PI }
    val dustPhase = FloatArray(DUST_COUNT) { rnd.nextFloat() }
    val dustSpeed = FloatArray(DUST_COUNT) { 0.05f + rnd.nextFloat() * 0.08f }
    val dustSize = FloatArray(DUST_COUNT) { 1.0f + rnd.nextFloat() * 2.2f }
}

/**
 * Capa de efectos detrás de la carátula cuadrada redondeada. Limitada a ~40 FPS mientras suena
 * la música; al pausar se desvanece suavemente en 1 s y apaga el bucle (0% CPU).
 */
@Composable
fun ArtworkEffectLayer(
    effect: ArtworkEffect,
    isPlaying: Boolean,
    audioLevelProvider: () -> Float,
    color: Color,
    accent: Color,
    modifier: Modifier = Modifier
) {
    if (effect == ArtworkEffect.NONE) return

    val fade by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 1000, easing = LinearOutSlowInEasing),
        label = "artworkEffectFade"
    )
    val clock = remember { mutableFloatStateOf(0f) }
    val level = remember { mutableFloatStateOf(0f) }
    val geometry = remember { RingGeometry() }
    val seeds = remember { ParticleSeeds() }
    val active = isPlaying || fade > 0.004f

    LaunchedEffect(effect, active) {
        if (!active) return@LaunchedEffect
        var lastTickNs = System.nanoTime()
        while (true) {
            delay(25L)
            withFrameNanos { now ->
                val dt = ((now - lastTickNs) / 1_000_000_000f).coerceIn(0f, 0.08f)
                lastTickNs = now
                clock.floatValue += dt
                val target = audioLevelProvider().coerceIn(0f, 1f)
                val cur = level.floatValue
                level.floatValue = cur + (target - cur) * (if (target > cur) 0.38f else 0.11f)
            }
        }
    }

    val tint = lerp(color, Color.White, 0.30f)
    val accentTint = lerp(accent, Color.White, 0.24f)
    val mistTint = lerp(color, accent, 0.5f).let { lerp(it, Color.White, 0.52f) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer()
            .drawBehind {
                val a = fade
                if (a <= 0.004f) return@drawBehind
                val t = clock.floatValue
                val lv = level.floatValue
                val radiusPx = 26.dp.toPx()
                when (effect) {
                    ArtworkEffect.AURA -> drawHuaweiFluidWaves(t, lv, a, tint, accentTint, mistTint, geometry, seeds, radiusPx)
                    ArtworkEffect.CLOUDS -> drawCloudWaves(t, lv, a, tint, accentTint, mistTint, geometry, radiusPx)
                    ArtworkEffect.PARTICLES -> drawRadialParticles(t, lv, a, tint, accentTint, geometry, seeds)
                    ArtworkEffect.PULSES -> drawPulseAura(t, lv, a, tint, geometry, radiusPx)
                    ArtworkEffect.NONE -> Unit
                }
            }
    )
}

/**
 * Efecto estilo Huawei Music adaptado a carátula cuadrada redondeada:
 * 3 siluetas orgánicas traslúcidas superpuestas que giran y respiran formando pétalos fluidos
 * alrededor de los 4 lados, más motas discretas en el halo exterior.
 */
private fun DrawScope.drawHuaweiFluidWaves(
    t: Float,
    level: Float,
    alpha: Float,
    color: Color,
    accent: Color,
    mist: Color,
    geo: RingGeometry,
    seeds: ParticleSeeds,
    radiusPx: Float
) {
    geo.ensure(size.width, size.height, radiusPx)
    val cx = size.width / 2f
    val cy = size.height / 2f
    val half = size.width / 2f
    val density = 1.dp.toPx()
    val pulse = 0.72f + 0.68f * level

    val bgBrush = geo.getOrCreateGlowBrush(
        size.width,
        size.height,
        inner = color.copy(alpha = 0.30f),
        mid = color.copy(alpha = 0.14f)
    )
    drawCircle(
        brush = bgBrush,
        radius = half * (1.38f + 0.14f * level),
        center = Offset(cx, cy),
        alpha = alpha
    )

    for (layer in 0 until 3) {
        val rotSpeed = when (layer) {
            0 -> 0.48f
            1 -> -0.36f
            else -> 0.25f
        }
        val phaseShift = layer * 2.094f
        val baseOut = (when (layer) {
            0 -> 10f
            1 -> 12.5f
            else -> 8.5f
        }) * density
        val waveAmp = (when (layer) {
            0 -> 11.5f
            1 -> 10.0f
            else -> 13.5f
        }) * density * pulse

        for (i in 0 until SAMPLE_COUNT) {
            val u = (i.toFloat() / SAMPLE_COUNT) * TWO_PI
            val w1 = sin(u * 2f + t * rotSpeed * 1.4f + phaseShift)
            val w2 = cos(u * 3f - t * rotSpeed * 1.1f + phaseShift * 0.7f)
            val w3 = sin(u * 4f + t * (0.55f + 0.15f * layer))
            val disp = (baseOut + waveAmp * (0.48f * w1 + 0.34f * w2 + 0.18f * w3)).coerceAtLeast(-2f * density)

            val px = geo.samplePos[2 * i]
            val py = geo.samplePos[2 * i + 1]
            val nx = geo.sampleNormal[2 * i]
            val ny = geo.sampleNormal[2 * i + 1]
            geo.dispX[i] = px + nx * disp
            geo.dispY[i] = py + ny * disp
        }
        geo.buildClosedSmoothPath()

        val layerColor = when (layer) {
            0 -> color.copy(alpha = 0.38f * alpha)
            1 -> accent.copy(alpha = 0.30f * alpha)
            else -> mist.copy(alpha = 0.22f * alpha)
        }
        drawPath(path = geo.blobPath, color = layerColor)
    }

    for (i in 0 until DUST_COUNT) {
        val prog = (t * seeds.dustSpeed[i] + seeds.dustPhase[i]) % 1f
        val ang = seeds.dustAngle[i] + sin(t * 0.7f + i) * 0.12f
        val dx = cos(ang)
        val dy = sin(ang)
        val edge = max(abs(dx), abs(dy)).coerceAtLeast(0.001f)
        val r0 = half * 1.03f
        val travel = half * (0.04f + prog * (0.28f + 0.10f * level))
        val px = cx + (dx / edge) * r0 + dx * travel
        val py = cy + (dy / edge) * r0 + dy * travel
        val dotAlpha = sin(PI.toFloat() * prog) * 0.42f * alpha
        val dotR = seeds.dustSize[i] * density
        drawCircle(color = mist.copy(alpha = dotAlpha * 0.35f), radius = dotR * 2.4f, center = Offset(px, py))
        drawCircle(color = mist.copy(alpha = dotAlpha), radius = dotR, center = Offset(px, py))
    }
}

/**
 * Olas y nubes suaves recorriendo los 4 bordes de la carátula.
 * Reemplaza el Stroke ancho costoso por 3 capas rellenas suaves para bajo uso de GPU.
 */
private fun DrawScope.drawCloudWaves(
    t: Float,
    level: Float,
    alpha: Float,
    color: Color,
    accent: Color,
    mist: Color,
    geo: RingGeometry,
    radiusPx: Float
) {
    geo.ensure(size.width, size.height, radiusPx)
    val density = 1.dp.toPx()
    val drive = 0.60f + 0.90f * level

    for (layer in 0 until 3) {
        val dir = if (layer % 2 == 0) 1f else -1f
        val baseOut = (when (layer) {
            0 -> 13f
            1 -> 8f
            else -> 3.5f
        }) * density
        val amp = (when (layer) {
            0 -> 19f
            1 -> 15f
            else -> 11f
        }) * density * drive

        for (i in 0 until SAMPLE_COUNT) {
            val u = (i.toFloat() / SAMPLE_COUNT) * TWO_PI
            val w1 = 0.5f + 0.5f * sin(u * 4f + t * 0.95f * dir + layer * 1.6f)
            val w2 = 0.5f + 0.5f * sin(u * 7f - t * 1.35f * dir + layer * 0.9f)
            val w3 = 0.5f + 0.5f * cos(u * 11f + t * 1.90f * dir)
            val w4 = sin(u * 3f - t * 0.55f * dir)
            val wave = (0.38f * w1 + 0.32f * w2 + 0.18f * w3 + 0.12f * (0.5f + 0.5f * w4))
            val disp = baseOut + amp * wave

            val px = geo.samplePos[2 * i]
            val py = geo.samplePos[2 * i + 1]
            val nx = geo.sampleNormal[2 * i]
            val ny = geo.sampleNormal[2 * i + 1]
            geo.dispX[i] = px + nx * disp
            geo.dispY[i] = py + ny * disp
        }
        geo.buildClosedSmoothPath()

        when (layer) {
            0 -> drawPath(path = geo.blobPath, color = mist.copy(alpha = 0.16f * alpha))
            1 -> drawPath(path = geo.blobPath, color = color.copy(alpha = 0.26f * alpha))
            else -> {
                drawPath(path = geo.blobPath, color = accent.copy(alpha = 0.34f * alpha))
                drawPath(
                    path = geo.blobPath,
                    color = Color.White.copy(alpha = 0.32f * alpha),
                    style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
    }
}

/**
 * Lluvia de partículas / bokeh saliendo en 360° desde el centro de la carátula.
 * Optimizada a 2 capas por partícula + Brush central cacheado + 40 FPS.
 */
private fun DrawScope.drawRadialParticles(
    t: Float,
    level: Float,
    alpha: Float,
    color: Color,
    accent: Color,
    geo: RingGeometry,
    seeds: ParticleSeeds
) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val half = size.width / 2f
    val density = 1.dp.toPx()
    val maxReach = size.width * 1.55f

    val coreBrush = geo.getOrCreateGlowBrush(
        size.width,
        size.height,
        inner = color.copy(alpha = 0.34f),
        mid = accent.copy(alpha = 0.16f)
    )
    drawCircle(
        brush = coreBrush,
        radius = half * (1.42f + 0.24f * level),
        center = Offset(cx, cy),
        alpha = alpha
    )

    for (i in 0 until PARTICLE_COUNT) {
        val prog = (t * seeds.speed[i] + seeds.phase[i]) % 1f
        val eased = prog * (0.45f + 0.55f * prog)
        val radialDist = maxReach * (0.15f + 0.85f * eased)
        val ang = seeds.angle[i] + sin(t * seeds.swayFreq[i] + seeds.phase[i] * TWO_PI) * seeds.swayAmp[i]
        val x = cx + cos(ang) * radialDist
        val y = cy + sin(ang) * radialDist - prog * 18f * density

        val lifeAlpha = when {
            prog < 0.14f -> prog / 0.14f
            prog > 0.72f -> (1f - prog) / 0.28f
            else -> 1f
        }.coerceIn(0f, 1f)
        val twinkle = 0.75f + 0.25f * sin(t * 3.2f + i * 1.7f)
        val a = lifeAlpha * twinkle * seeds.brightness[i] * alpha
        if (a <= 0.01f) continue

        val baseR = seeds.size[i] * density * (0.72f + 0.45f * prog) * (1f + 0.22f * level)
        val tintColor = when {
            seeds.colorMix[i] < 0.45f -> Color.White
            seeds.colorMix[i] < 0.75f -> lerp(color, Color.White, 0.55f)
            else -> lerp(accent, Color.White, 0.50f)
        }
        val pos = Offset(x, y)

        drawCircle(color = tintColor.copy(alpha = a * 0.20f), radius = baseR * 3.1f, center = pos)
        drawCircle(color = Color.White.copy(alpha = a * 0.90f), radius = baseR, center = pos)
    }
}

/** Aura pulsante con ondas redondeadas que se expanden al ritmo de la música. */
private fun DrawScope.drawPulseAura(
    t: Float,
    level: Float,
    alpha: Float,
    color: Color,
    geo: RingGeometry,
    radiusPx: Float
) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val half = size.width / 2f
    val pulse = 0.5f + 0.5f * sin(t * 1.7f)
    val glowR = half * (1.46f + 0.08f * pulse + 0.28f * level)
    val glowBrush = geo.getOrCreateGlowBrush(
        size.width,
        size.height,
        inner = color.copy(alpha = 0.52f),
        mid = color.copy(alpha = 0.34f)
    )
    drawCircle(
        brush = glowBrush,
        radius = glowR,
        center = Offset(cx, cy),
        alpha = alpha
    )
    for (k in 0..1) {
        val phase = ((t / 2.6f) + k * 0.5f) % 1f
        val scale = 1.02f + phase * 0.26f * (1f + level * 0.6f)
        val fadeOut = 1f - phase
        val ringAlpha = fadeOut * fadeOut * 0.55f * alpha
        val w = size.width * scale
        val h = size.height * scale
        drawRoundRect(
            color = color.copy(alpha = ringAlpha),
            topLeft = Offset(cx - w / 2f, cy - h / 2f),
            size = Size(w, h),
            cornerRadius = CornerRadius(radiusPx * scale),
            style = Stroke(width = 1.2.dp.toPx() + 2.dp.toPx() * fadeOut)
        )
    }
}
