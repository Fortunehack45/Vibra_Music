package com.fortune.vibramusic.ui.replay.year

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fortune.vibramusic.ui.haptics.Haptic
import com.fortune.vibramusic.ui.replay.HeadlineRun
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * The time on the card being shown, in ms since it arrived.
 *
 * Every animation on a card is a function of this one number rather than an
 * animation of its own. That is what lets holding the card freeze the whole
 * scene at once, and the reason it reads as a read of [elapsed] inside layer
 * and draw lambdas: those run again on a new frame without composing anything,
 * so a card full of moving parts costs one invalidated layer per part.
 */
class SlideClock(
    val elapsed: () -> Float,
    val reduceMotion: Boolean,
    /** Where this card's haptics are written down; null on a card that is leaving. */
    val beats: HapticBeats? = null,
    /** True when rendered as a static shareable frame (YearCardStill). */
    val isStill: Boolean = false,
) {
    /**
     * Asks for [haptic] at [atMs] into the card. Called by each animation as it
     * is set up, with the moment its own movement lands, so the hand feels
     * exactly what the eye sees and nothing is timed twice.
     */
    fun beat(atMs: Long, haptic: Haptic) {
        beats?.add(atMs, haptic)
    }
}

val LocalSlideClock = compositionLocalOf { SlideClock({ Float.MAX_VALUE }, reduceMotion = true) }

/**
 * One card's haptics: what to strike, and when, in ms into the card.
 *
 * Filled in while the card composes, by the animations themselves, and played
 * by the story as the card's clock passes each one. Two things landing at the
 * same moment are one beat, the stronger of the two; composing again writes
 * the same beats again, which changes nothing. Main thread only.
 */
class HapticBeats {
    private val at = java.util.TreeMap<Long, Haptic>()

    fun add(atMs: Long, haptic: Haptic) {
        val had = at[atMs]
        if (had == null || weight(haptic) > weight(had)) at[atMs] = haptic
    }

    /**
     * The strongest beat after [afterMs] up to and including [untilMs]: the one
     * to play for a frame that covered that stretch. Several in one frame are
     * closer together than the motor can tell apart anyway.
     */
    fun strongestBetween(afterMs: Float, untilMs: Float): Haptic? {
        if (untilMs <= afterMs) return null
        val from = kotlin.math.floor(afterMs).toLong() + 1
        val to = kotlin.math.floor(untilMs).toLong()
        if (to < from) return null
        return at.subMap(from, true, to, true).values.maxByOrNull(::weight)
    }

    private fun weight(haptic: Haptic): Int = when (haptic) {
        Haptic.Slam -> 3
        Haptic.Tap -> 2
        else -> 1
    }
}

// ── Curves ──────────────────────────────────────────────────────────────────

/** How far through [start]..[start]+[duration] the time [t] is, 0..1. */
fun window(t: Float, start: Long, duration: Long): Float =
    ((t - start) / duration.coerceAtLeast(1)).coerceIn(0f, 1f)

fun easeOutCubic(x: Float): Float = 1f - (1f - x).let { it * it * it }

fun easeInOutCubic(x: Float): Float =
    if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).let { it * it * it } / 2f

/** Crisp exponential deceleration — high initial velocity into a silky stop. */
fun easeOutExpo(x: Float): Float =
    if (x >= 1f) 1f else if (x <= 0f) 0f else 1f - 2f.pow(-10f * x)

/** Silky quintic deceleration — effortless editorial glide with zero overshoot. */
fun easeOutQuint(x: Float): Float {
    val inv = 1f - x.coerceIn(0f, 1f)
    return 1f - inv * inv * inv * inv * inv
}

/** Past the end and back: kept mild for subtle micro-settle where needed. */
fun easeOutBack(x: Float, overshoot: Float = 1.15f): Float {
    val c3 = overshoot + 1f
    val y = x - 1f
    return 1f + c3 * y * y * y + overshoot * y * y
}

// ── Entrances ───────────────────────────────────────────────────────────────

/**
 * Arrives at [start]: rises from [fromY] (or slides from [fromX]), grows from
 * [fromScale], turns from [fromRotation], and lands smoothly with quintic
 * deceleration. With motion reduced it only fades.
 */
fun Modifier.enter(
    clock: SlideClock,
    start: Long,
    duration: Long = 580,
    fromY: Dp = 28.dp,
    fromX: Dp = 0.dp,
    fromScale: Float = 1f,
    fromRotation: Float = 0f,
    haptic: Haptic? = Haptic.Tick,
): Modifier {
    if (haptic != null) clock.beat(start + duration * 35 / 100, haptic)
    return enterLayer(clock, start, duration, fromY, fromX, fromScale, fromRotation)
}

private fun Modifier.enterLayer(
    clock: SlideClock,
    start: Long,
    duration: Long,
    fromY: Dp,
    fromX: Dp,
    fromScale: Float,
    fromRotation: Float,
): Modifier = graphicsLayer {
    val p = window(clock.elapsed(), start, duration)
    alpha = easeOutCubic((p * 1.8f).coerceAtMost(1f))
    if (clock.reduceMotion) return@graphicsLayer
    val e = easeOutQuint(p)
    translationY = fromY.toPx() * (1f - e)
    translationX = fromX.toPx() * (1f - e)
    val s = fromScale + (1f - fromScale) * e
    scaleX = s
    scaleY = s
    rotationZ = fromRotation * (1f - e)
}

/**
 * Clean editorial reveal: fast ease-out-expo rise and fade with zero bounce,
 * matching bold headline and caption choreography.
 */
fun Modifier.editorialEnter(
    clock: SlideClock,
    start: Long,
    duration: Long = 560,
    fromY: Dp = 24.dp,
    fromX: Dp = 0.dp,
    fromScale: Float = 1f,
    haptic: Haptic? = Haptic.Tick,
): Modifier {
    if (haptic != null) clock.beat(start + duration * 35 / 100, haptic)
    return graphicsLayer {
        val p = window(clock.elapsed(), start, duration)
        alpha = easeOutCubic((p * 1.8f).coerceAtMost(1f))
        if (clock.reduceMotion) return@graphicsLayer
        val e = easeOutExpo(p)
        translationY = fromY.toPx() * (1f - e)
        translationX = fromX.toPx() * (1f - e)
        val s = fromScale + (1f - fromScale) * e
        scaleX = s
        scaleY = s
    }
}

/**
 * Cinematic editorial focus reveal: settles softly from a gentle scale offset
 * into crisp focus with zero cartoonish bounce or shake.
 */
fun Modifier.editorialFocusEnter(
    clock: SlideClock,
    start: Long,
    duration: Long = 640,
    fromScale: Float = 1.09f,
    fromY: Dp = 14.dp,
    haptic: Haptic? = Haptic.Tap,
): Modifier {
    if (haptic != null) clock.beat(start + duration * 40 / 100, haptic)
    return graphicsLayer {
        val p = window(clock.elapsed(), start, duration)
        alpha = easeOutCubic((p * 1.9f).coerceAtMost(1f))
        if (clock.reduceMotion) return@graphicsLayer
        val e = easeOutQuint(p)
        val s = fromScale + (1f - fromScale) * e
        scaleX = s
        scaleY = s
        translationY = fromY.toPx() * (1f - e)
    }
}

/**
 * Retained for source compatibility; delegates to calm editorial focus reveal
 * with no jarring jolt.
 */
fun Modifier.slam(clock: SlideClock, start: Long, duration: Long = 560, from: Float = 1.12f): Modifier =
    editorialFocusEnter(clock, start = start, duration = duration, fromScale = from.coerceIn(0.86f, 1.16f), haptic = Haptic.Tap)

/** No-op retained for source compatibility (editorial motion never shakes the viewport). */
fun Modifier.shake(clock: SlideClock, at: Long): Modifier = this

/** A slow swell once [start] has passed, so nothing on a card is ever quite still. */
fun Modifier.breathe(clock: SlideClock, start: Long, amount: Float = 0.025f, periodMs: Float = 2_600f): Modifier =
    graphicsLayer {
        if (clock.reduceMotion) return@graphicsLayer
        val after = clock.elapsed() - start
        if (after <= 0f) return@graphicsLayer
        val ramp = (after / 600f).coerceAtMost(1f)
        val s = 1f + amount * ramp * sin(2f * PI.toFloat() * after / periodMs)
        scaleX = s
        scaleY = s
    }

/**
 * Slow, ambient organic floating drift (figure-eight orbital sway + subtle scale breath)
 * for hero artist portraits and album covers over the morphing mesh backdrop.
 */
fun Modifier.ambientFloat(
    clock: SlideClock,
    start: Long,
    amplitudeX: Dp = 7.dp,
    amplitudeY: Dp = 9.dp,
    periodMs: Float = 5_400f,
    phaseOffset: Float = 0f,
): Modifier = graphicsLayer {
    if (clock.reduceMotion || clock.isStill) return@graphicsLayer
    val after = clock.elapsed() - start
    if (after <= 0f) return@graphicsLayer
    val ramp = (after / 900f).coerceAtMost(1f)
    val theta = 2f * PI.toFloat() * after / periodMs + phaseOffset
    translationX = amplitudeX.toPx() * ramp * sin(theta)
    translationY = amplitudeY.toPx() * ramp * cos(theta * 0.75f)
    val s = 1f + 0.022f * ramp * sin(theta * 0.5f)
    scaleX = s
    scaleY = s
}

/**
 * Giant scrolling horizontal ticker (right-to-left) for big stats and numbers.
 * In live playback it glides across the full viewport; on reduced motion or
 * static share renders it frames cleanly centered.
 */
@Composable
fun HorizontalTicker(
    text: String,
    start: Long,
    duration: Long,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
) {
    val clock = LocalSlideClock.current
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds(),
        contentAlignment = Alignment.CenterStart,
    ) {
        val viewportPx = constraints.maxWidth.toFloat()
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .graphicsLayer {
                    if (clock.reduceMotion || clock.isStill) {
                        val fitScale = if (size.width > viewportPx && size.width > 0f) {
                            (viewportPx / size.width).coerceIn(0.45f, 1f)
                        } else {
                            1f
                        }
                        scaleX = fitScale
                        scaleY = fitScale
                        translationX = (viewportPx - size.width) / 2f
                        alpha = 1f
                        return@graphicsLayer
                    }
                    val t = clock.elapsed()
                    val p = window(t, start, duration)
                    if (p <= 0f) {
                        alpha = 0f
                        return@graphicsLayer
                    }
                    // Smooth entry fade + exit fade only if it fully crosses;
                    // loop smoothly after the first sweep so it never goes blank on long holds.
                    val elapsedAfter = (t - start).coerceAtLeast(0f)
                    val cycle = duration.toFloat().coerceAtLeast(1f)
                    val phase = (elapsedAfter % cycle) / cycle
                    val startX = viewportPx * 1.05f
                    val endX = -size.width - viewportPx * 0.12f
                    translationX = startX + (endX - startX) * phase
                    alpha = easeOutCubic((p * 6f).coerceAtMost(1f))
                },
        )
    }
}

/**
 * Giant multi-line editorial panoramic sweep (right-to-left) that carries huge
 * kinetic copy across the viewport edge-to-edge, then glides cleanly out.
 */
@Composable
fun PanoramicMarquee(
    text: String,
    start: Long,
    duration: Long,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
) {
    val clock = LocalSlideClock.current
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds(),
        contentAlignment = Alignment.CenterStart,
    ) {
        val viewportPx = constraints.maxWidth.toFloat()
        Text(
            text = text,
            style = style,
            color = color,
            softWrap = false,
            modifier = Modifier
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .graphicsLayer {
                    if (clock.reduceMotion || clock.isStill) {
                        val fitScale = if (size.width > viewportPx && size.width > 0f) {
                            (viewportPx / size.width).coerceIn(0.45f, 1f)
                        } else {
                            1f
                        }
                        scaleX = fitScale
                        scaleY = fitScale
                        translationX = (viewportPx - size.width) / 2f
                        alpha = 1f
                        return@graphicsLayer
                    }
                    val t = clock.elapsed()
                    val p = window(t, start, duration)
                    if (p <= 0f || p >= 1f) {
                        alpha = 0f
                        return@graphicsLayer
                    }
                    val startX = viewportPx * 1.04f
                    val endX = -size.width - viewportPx * 0.08f
                    // Gentle speed contour: glides smoothly across center so it stays effortlessly readable
                    val eased = p * 0.65f + easeInOutCubic(p) * 0.35f
                    translationX = startX + (endX - startX) * eased
                    val fadeIn = easeOutCubic((p * 10f).coerceAtMost(1f))
                    val fadeOut = 1f - easeOutCubic(((p - 0.88f) / 0.12f).coerceIn(0f, 1f))
                    alpha = fadeIn * fadeOut
                },
        )
    }
}

// ── Words ───────────────────────────────────────────────────────────────────

/**
 * A sentence that arrives a word at a time, each word rising smoothly into
 * place a beat after the one before it. The emphasised runs are set heavy and
 * the rest light, so the key figure stands out naturally.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KineticText(
    runs: List<HeadlineRun>,
    start: Long,
    style: TextStyle,
    modifier: Modifier = Modifier,
    stagger: Long = 55,
    color: Color = Color.White,
    center: Boolean = false,
) {
    val clock = LocalSlideClock.current
    val words = remember(runs) {
        runs.flatMap { run ->
            run.text.split(' ').filter { it.isNotEmpty() }.map { it to run.bold }
        }
    }
    // Each word is its own text, carrying its side bearings into the gap, so the
    // gap is set well under a typed space to read as one.
    val gap = style.fontSize.value.dp * 0.18f
    FlowRow(
        modifier = modifier,
        horizontalArrangement = if (center) Arrangement.spacedBy(gap, Alignment.CenterHorizontally) else Arrangement.spacedBy(gap),
    ) {
        words.forEachIndexed { index, (word, bold) ->
            Text(
                text = word,
                style = style,
                fontWeight = if (bold) FontWeight.W800 else FontWeight.W500,
                color = if (bold) color else color.copy(alpha = 0.84f),
                modifier = Modifier.editorialEnter(
                    clock,
                    start = start + index * stagger,
                    duration = 480,
                    fromY = 20.dp,
                    haptic = null,
                ),
            )
        }
    }
}

/**
 * A number running up to [target] between [start] and [start]+[duration],
 * fast at first and settling onto the figure. Only this text recomposes as it
 * runs, and only when the shown figure changes.
 */
@Composable
fun CountUp(
    target: Long,
    start: Long,
    duration: Long,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    format: (Long) -> String,
) {
    val clock = LocalSlideClock.current
    // Ticks that slow down as the figure does: one each time it passes another
    // fourteenth of the way, on the same curve it counts on, then a tap as it lands.
    for (k in 1 until COUNT_TICKS) {
        val p = 1.0 - Math.cbrt(1.0 - k.toDouble() / COUNT_TICKS)
        clock.beat(start + (duration * p).toLong(), Haptic.Tick)
    }
    clock.beat(start + duration, Haptic.Tap)
    val shown by remember(target, start, duration, clock) {
        derivedStateOf {
            val p = if (clock.reduceMotion) 1f else easeOutCubic(window(clock.elapsed(), start, duration))
            (target * p).toLong()
        }
    }
    Text(text = format(shown), style = style, color = color, modifier = modifier)
}

// ── Decoration ──────────────────────────────────────────────────────────────

/**
 * A burst of confetti from the middle of its box at [at]: flecks and dots in
 * [colors] flung out, falling, turning and fading over a second and a half.
 * Drawn in one layer from arrays made once, so the burst allocates nothing per
 * frame. Nothing at all with motion reduced.
 */
@Composable
fun Burst(at: Long, colors: List<Color>, modifier: Modifier = Modifier, count: Int = 56, seed: Int = 7) {
    val clock = LocalSlideClock.current
    if (clock.reduceMotion) return
    val parts = remember(count, seed) {
        val random = Random(seed)
        FloatArray(count * 5) { i ->
            when (i % 5) {
                0 -> random.nextFloat() * 2f * PI.toFloat() // direction
                1 -> 0.45f + random.nextFloat() * 0.75f // speed, in box half-widths per second
                2 -> random.nextFloat() * 360f // spin
                3 -> 4f + random.nextFloat() * 7f // size, dp
                else -> random.nextFloat() // colour pick and shape
            }
        }
    }
    Spacer(
        modifier.drawBehind {
            val t = (clock.elapsed() - at) / 1000f
            if (t < 0f || t > BURST_SECONDS || colors.isEmpty()) return@drawBehind
            val fade = 1f - (t / BURST_SECONDS).let { it * it }
            val reach = size.minDimension / 2f
            val gravity = reach * 0.9f
            for (i in 0 until count) {
                val b = i * 5
                val angle = parts[b]
                val speed = parts[b + 1] * reach * 1.7f
                val drag = 1f - exp(-t * 3.2f)
                val x = center.x + cos(angle) * speed * drag / 3.2f
                val y = center.y + sin(angle) * speed * drag / 3.2f + gravity * t * t * 0.5f
                val side = parts[b + 3].dp.toPx()
                val color = colors[(parts[b + 4] * colors.size).toInt().coerceIn(0, colors.lastIndex)]
                    .copy(alpha = fade)
                if (parts[b + 4] > 0.5f) {
                    rotate(parts[b + 2] + t * 540f, Offset(x, y)) {
                        drawRect(color, Offset(x - side / 2f, y - side / 4f), androidx.compose.ui.geometry.Size(side, side / 2f))
                    }
                } else {
                    drawCircle(color, side / 2.6f, Offset(x, y))
                }
            }
        },
    )
}

/**
 * Slow rings turning behind a card's subject: the colour of the card, drawn
 * thin, so the space around the artwork has some life without competing
 * with it.
 */
@Composable
fun OrbitRings(start: Long, color: Color, modifier: Modifier = Modifier) {
    val clock = LocalSlideClock.current
    Spacer(
        modifier.drawBehind {
            val t = clock.elapsed()
            val grow = easeOutCubic(window(t, start, 900))
            if (grow <= 0f) return@drawBehind
            val turn = if (clock.reduceMotion) 0f else t / 40f
            val base = size.minDimension / 2f
            for (i in 0 until 3) {
                val radius = base * (0.62f + i * 0.17f) * grow
                rotate(turn * (if (i % 2 == 0) 1f else -0.7f) + i * 40f) {
                    drawArc(
                        color = color.copy(alpha = 0.55f - i * 0.14f),
                        startAngle = 0f,
                        sweepAngle = 250f - i * 50f,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f),
                        style = Stroke(width = (2.5f - i * 0.5f).dp.toPx()),
                    )
                }
            }
        },
    )
}

private const val SHAKE_MS = 420f
private const val BURST_SECONDS = 1.6f

private const val COUNT_TICKS = 14
