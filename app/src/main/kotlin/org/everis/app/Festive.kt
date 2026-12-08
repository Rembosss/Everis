package org.everis.app

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/** Winter decor is offered all winter: from 1 December to the last day of February, by the device date. */
fun festiveSeason(date: LocalDate): Boolean = date.monthValue == 12 || date.monthValue <= 2

/** Seconds since the decor became visible (null while it must stay still) and its fade-in, 0..1. */
internal class FestiveDecor(val clock: State<Float>?, val snow: Boolean, val appear: State<Float>)

/** Null outside the season or when the user switched winter decor off. */
internal val LocalFestiveDecor = staticCompositionLocalOf<FestiveDecor?> { null }

@Composable
internal fun rememberFestiveSeason(): Boolean {
    val clock = rememberLiveInstant(60_000)
    val season by remember { derivedStateOf { festiveSeason(clock.value.atZone(ZoneId.systemDefault()).toLocalDate()) } }
    return season
}

/**
 * One shared ~30 fps clock for snow and lights; the frame clock pauses while the app is stopped.
 * Decor joins on the frame right after the first one (still under the splash exit), so it is
 * there immediately but never delays the first frame of the app.
 */
@Composable
internal fun rememberFestiveDecor(enabled: Boolean): FestiveDecor? {
    val season = rememberFestiveSeason()
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameMillis { }
        started = true
    }
    if (!enabled || !season || !started) return null
    val efficient = LocalPerformanceMode.current
    val animate = !efficient && ValueAnimator.areAnimatorsEnabled()
    val time = remember { mutableFloatStateOf(0f) }
    val appear = remember { mutableFloatStateOf(1f) }
    if (animate) LaunchedEffect(Unit) {
        val offset = (time.floatValue * 1000).toLong()
        val start = withFrameMillis { it } - offset
        while (true) {
            withFrameMillis { time.floatValue = (it - start) / 1000f }
            delay(30)
        }
    }
    return remember(animate) { FestiveDecor(if (animate) time else null, snow = animate, appear = appear) }
}

private class Flake(val x: Float, val y: Float, val radius: Float, val speed: Float, val sway: Float,
    val frequency: Float, val phase: Float, val alpha: Float)

private val flakes: List<Flake> = Random(20261201).let { random ->
    List(72) {
        val near = random.nextFloat() < .32f
        Flake(x = random.nextFloat(), y = random.nextFloat(),
            radius = if (near) 2.1f + random.nextFloat() * 1.3f else 1.1f + random.nextFloat() * .9f,
            speed = if (near) 30f + random.nextFloat() * 16f else 14f + random.nextFloat() * 12f,
            sway = 6f + random.nextFloat() * 14f, frequency = .25f + random.nextFloat() * .45f,
            phase = random.nextFloat() * 2f * PI.toFloat(),
            alpha = if (near) .7f + random.nextFloat() * .3f else .35f + random.nextFloat() * .3f)
    }
}

/** Where a background sits in the window; written on placement, read only while drawing. */
private class SnowOrigin { var offset = Offset.Zero }

/**
 * The screen background with winter snow on top of it (behind the content). Flakes live in
 * window coordinates, so nested screens with their own opaque background (Settings, Timetable,
 * the calendar list) all draw the same snowfall without seams, and snow stays put while pages
 * slide. Outside the season, with decor off or still motion, this is just [background].
 */
@Composable
internal fun Modifier.winterBackground(color: Color = MaterialTheme.colorScheme.background): Modifier {
    val base = this.background(color)
    val decor = LocalFestiveDecor.current ?: return base
    val clock = decor.clock ?: return base
    if (!decor.snow) return base
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < .5f
    val tint = if (dark) lerp(Color.White, scheme.primary, .16f) else lerp(scheme.primary, scheme.outlineVariant, .35f)
    val strength = if (dark) .6f else .34f
    val window = LocalWindowInfo.current.containerSize
    val origin = remember { SnowOrigin() }
    return base.onGloballyPositioned { origin.offset = it.positionInRoot() }.drawBehind {
        val t = clock.value
        val shown = decor.appear.value
        val unit = density
        val width = window.width.toFloat().takeIf { it > 0f } ?: size.width
        val height = window.height.toFloat().takeIf { it > 0f } ?: size.height
        // Density by window area: a phone shows ~40 flakes, a tablet does not become a blizzard.
        val count = (width * height / (unit * unit) / 9000f).toInt().coerceIn(18, flakes.size)
        val margin = 12f * unit
        val travel = height + margin * 2
        val left = origin.offset.x
        val top = origin.offset.y
        clipRect {
            for (index in 0 until count) {
                val flake = flakes[index]
                val radius = flake.radius * unit
                val y = ((flake.y * travel + flake.speed * unit * t) % travel) - margin - top
                if (y < -radius * 2 || y > size.height + radius * 2) continue
                val x = flake.x * width + sin(t * flake.frequency + flake.phase) * flake.sway * unit - left
                if (x < -radius * 2 || x > size.width + radius * 2) continue
                val color = tint.copy(alpha = strength * flake.alpha * shown)
                if (flake.radius > 2f) drawCircle(color.copy(alpha = color.alpha * .22f), radius * 2f, Offset(x, y))
                drawCircle(color, radius, Offset(x, y))
            }
        }
    }
}

/** Material tone-80 pastels for dark themes and tone-50 colours for light ones. */
private val darkBulbs = listOf(Color(0xFFF2B8B5), Color(0xFFF9DE8A), Color(0xFFA8DAB5), Color(0xFFA8C7FA), Color(0xFFD0BCFF))
private val lightBulbs = listOf(Color(0xFFDC362E), Color(0xFFB88A00), Color(0xFF4C8A3A), Color(0xFF1A73E8), Color(0xFF7F67BE))

private class Bulb(val position: Offset, val along: Float, val period: Float, val phase: Float)
private class GarlandShape(val wire: Path, val bulbs: List<Bulb>)

private fun quadratic(a: Offset, c: Offset, b: Offset, t: Float): Offset {
    val u = 1 - t
    return Offset(u * u * a.x + 2 * u * t * c.x + t * t * b.x, u * u * a.y + 2 * u * t * c.y + t * t * b.y)
}

/** The wire enters through the top edge, rests near the corner and leaves through the right edge above the totals row. */
private fun garlandShape(size: Size, compact: Boolean, density: Density): GarlandShape = with(density) {
    val w = size.width
    val segments = if (compact) listOf(Triple(Offset(w - 150.dp.toPx(), -3.dp.toPx()), Offset(w - 66.dp.toPx(), 30.dp.toPx()), Offset(w + 3.dp.toPx(), 16.dp.toPx())))
    else listOf(
        Triple(Offset(w - 176.dp.toPx(), -3.dp.toPx()), Offset(w - 92.dp.toPx(), 48.dp.toPx()), Offset(w - 11.dp.toPx(), 13.dp.toPx())),
        Triple(Offset(w - 11.dp.toPx(), 13.dp.toPx()), Offset(w - 30.dp.toPx(), 38.dp.toPx()), Offset(w + 3.dp.toPx(), 60.dp.toPx())))
    val wire = Path()
    val samples = ArrayList<Offset>()
    segments.forEachIndexed { index, (a, c, b) ->
        if (index == 0) wire.moveTo(a.x, a.y)
        wire.quadraticTo(c.x, c.y, b.x, b.y)
        for (step in 0..60) if (index == 0 || step > 0) samples += quadratic(a, c, b, step / 60f)
    }
    val lengths = FloatArray(samples.size)
    for (i in 1 until samples.size) lengths[i] = lengths[i - 1] + (samples[i] - samples[i - 1]).getDistance()
    val total = lengths.last()
    val spacing = 20.dp.toPx()
    val random = Random(1231)
    val bulbs = ArrayList<Bulb>()
    var distance = spacing * .8f
    var i = 1
    while (distance < total - spacing * .5f) {
        while (i < lengths.size - 1 && lengths[i] < distance) i++
        val point = samples[i]
        val tangent = samples[i] - samples[i - 1]
        // Lights sit just under the wire; on the steep right part they lean into the card.
        var nx = -tangent.y; var ny = tangent.x
        if (ny < 0) { nx = -nx; ny = -ny }
        if (abs(ny) < abs(nx) * .35f && nx > 0) { nx = -nx; ny = -ny }
        val length = hypot(nx, ny).coerceAtLeast(.001f)
        val hang = 2.4.dp.toPx()
        bulbs += Bulb(Offset(point.x + nx / length * hang, point.y + ny / length * hang), distance / total,
            3f + random.nextFloat() * 2.2f, random.nextFloat() * 2f * PI.toFloat())
        distance += spacing
    }
    GarlandShape(wire, bulbs)
}

private fun smooth(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

/**
 * Minimal lights in the top-right corner of the date card: a hairline wire and small round
 * lamps in soft Material tones, slightly harmonised with the accent. Each lamp gently twinkles on
 * its own 3–5.2 s cycle and colours drift one step along the wire every 7 s. A tap on a lamp sends
 * one light wave along the wire; touches elsewhere are left to the card.
 */
@Composable
internal fun Garland(compact: Boolean, modifier: Modifier = Modifier) {
    val decor = LocalFestiveDecor.current ?: return
    val clock = decor.clock
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < .5f
    val palette = remember(dark, scheme.primary) { (if (dark) darkBulbs else lightBulbs).map { lerp(it, scheme.primary, .12f) } }
    val wireColor = scheme.outline.copy(alpha = if (dark) .45f else .4f)
    val dimmed = scheme.surfaceContainerLow
    val glowStrength = if (dark) .32f else .2f
    val haptics = LocalEverisHaptics.current
    val cache = remember { GarlandCache() }
    var tapAt by remember { mutableFloatStateOf(-100f) }
    Canvas(modifier.pointerInput(clock != null) {
        if (clock == null) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val target = cache.shape ?: return@awaitEachGesture
            val radius = 20.dp.toPx()
            if (target.bulbs.none { (it.position - down.position).getDistance() < radius }) return@awaitEachGesture
            if (waitForUpOrCancellation() != null) { tapAt = clock.value; haptics?.select() }
        }
    }) {
        val current = cache.shape?.takeIf { cache.size == size && cache.compact == compact }
            ?: garlandShape(size, compact, this).also { cache.shape = it; cache.size = size; cache.compact = compact }
        val t = clock?.value ?: 0f
        val shown = decor.appear.value
        val sinceTap = t - tapAt
        val wave = if (sinceTap in 0f..1.6f) sinceTap / 1.1f * 1.4f - .2f else -10f
        val step = t / 7f
        val shift = floor(step).toInt()
        val blend = smooth(.75f, 1f, step - shift)
        drawPath(current.wire, wireColor.copy(alpha = wireColor.alpha * shown), style = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round))
        val radius = 3.1.dp.toPx()
        current.bulbs.forEachIndexed { index, bulb ->
            val color = lerp(palette[(index + shift) % palette.size], palette[(index + shift + 1) % palette.size], blend)
            val breathe = if (clock == null) .9f else .3f + .7f * (.5f + .5f * sin(2f * PI.toFloat() * t / bulb.period + bulb.phase))
            val boost = exp(-((bulb.along - wave) * (bulb.along - wave)) / (2f * .012f))
            val level = (breathe + boost * .6f).coerceAtMost(1f)
            val glow = radius * (2.6f + boost)
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = glowStrength * level * shown), Color.Transparent), bulb.position, glow), glow, bulb.position)
            drawCircle(lerp(dimmed, color, .35f + .65f * level), radius, bulb.position, alpha = shown)
        }
    }
}

/** Plain fields: geometry is rebuilt in draw only when the card size changes, never observed. */
private class GarlandCache { var shape: GarlandShape? = null; var size = Size.Zero; var compact = false }

/**
 * A thin snow cap along the top edge of the date card: a softly waving drift of about 3–5 dp
 * with three small rounded drops, clipped by the card's own shape so it follows the corners.
 * It has no motion of its own and only fades in with the rest of the decor. Drawn above the
 * garland, so the wire seems to come out from under the snow.
 */
@Composable
internal fun SnowCap(modifier: Modifier = Modifier) {
    val decor = LocalFestiveDecor.current ?: return
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < .5f
    // Opaque colours, so the drift and its drops can be one shape without double-alpha seams.
    val snow = if (dark) lerp(scheme.surfaceContainerLow, lerp(Color.White, scheme.primary, .08f), .8f) else Color.White
    val shade = (if (dark) Color.Black else scheme.primary).copy(alpha = if (dark) .3f else .18f)
    Spacer(modifier.drawWithCache {
        val unit = density
        val random = Random(1412)
        val phaseA = random.nextFloat() * 6.28f
        val phaseB = random.nextFloat() * 6.28f
        val base = 3.8f * unit
        val drops = listOf(.24f, .51f, .79f).map { size.width * it + (random.nextFloat() - .5f) * 18f * unit to (2.4f + random.nextFloat() * 1.4f) * unit }
        val neck = 3.2f * unit
        val tip = 1.8f * unit
        fun edge(at: Float): Float {
            val wave = .62f * sin(at / (23f * unit) + phaseA) + .38f * sin(at / (9.5f * unit) + phaseB)
            val dropped = drops.fold(0f) { value, (center, length) ->
                val d = (at - center) / neck
                value + (length - tip) * exp(-d * d)
            }
            return base + 1.4f * unit * wave + dropped
        }
        val drift = Path().apply {
            moveTo(-unit, -unit)
            var at = -unit
            while (at <= size.width + unit) { lineTo(at, edge(at)); at += unit * .75f }
            lineTo(size.width + unit, -unit)
            close()
        }
        val outline = drops.fold(drift) { shape, (center, length) ->
            val bead = Path().apply {
                addOval(androidx.compose.ui.geometry.Rect(Offset(center, base + length - tip), tip))
            }
            Path.combine(androidx.compose.ui.graphics.PathOperation.Union, shape, bead)
        }
        onDrawBehind {
            val shown = decor.appear.value
            // A soft shadow just below gives the drift depth on both light and dark cards.
            translate(top = 1.1f * unit) { drawPath(outline, shade, alpha = shown) }
            drawPath(outline, snow, alpha = shown)
        }
    })
}
