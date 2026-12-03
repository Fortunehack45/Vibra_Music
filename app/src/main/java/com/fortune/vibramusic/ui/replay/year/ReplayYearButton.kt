package com.fortune.vibramusic.ui.replay.year

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fortune.vibramusic.R
import com.fortune.vibramusic.data.settings.AppSettings
import com.fortune.vibramusic.ui.components.backdrop.backdrops.layerBackdrop
import com.fortune.vibramusic.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.fortune.vibramusic.ui.components.backdrop.drawBackdrop
import com.fortune.vibramusic.ui.components.backdrop.effects.blur
import com.fortune.vibramusic.ui.components.backdrop.effects.colorControls
import com.fortune.vibramusic.ui.components.backdrop.effects.lens
import com.fortune.vibramusic.ui.components.backdrop.highlight.Highlight
import com.fortune.vibramusic.ui.components.backdrop.shadow.Shadow as BackdropShadow
import com.fortune.vibramusic.ui.components.isGlassSupported
import com.fortune.vibramusic.ui.components.liquidGlassButton
import com.fortune.vibramusic.ui.player.MeshPalette
import com.fortune.vibramusic.ui.player.rememberArtworkColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * What Home needs to offer the December Replay year section: which year, the
 * artwork its colour mesh is taken from, and what opening it does. Null outside
 * Dec 1–31 (or when there is no listening data yet), in which case the Home
 * section is not rendered at all.
 */
@Immutable
class ReplayYearBadge(
    val year: Int,
    /** The year's top song's artwork, which the card's vibrant mesh takes its colours from. */
    val artworkUrl: String?,
    val contentDescription: String,
    val onOpen: () -> Unit,
)

/**
 * Dedicated Home section hero card for the December Replay experience:
 * a smoothly colour-morphing living mesh gradient card with centered
 * `"Replay your year in music."` typography, Vibra Music corner branding,
 * and a fixed-width live Liquid Glass `▶ Highlight Reel ⇄ Replay’YY` pill.
 */
@Composable
fun ReplayYearHomeCard(
    badge: ReplayYearBadge,
    modifier: Modifier = Modifier,
) {
    val reduceMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val liveGlass = isGlassSupported() && !reduceDynamicBlur
    val cardBackdrop = rememberLayerBackdrop()
    val rawPalette = rememberArtworkColors(badge.artworkUrl)
    val paletteStops = remember(rawPalette) {
        val hsl = FloatArray(3)
        val userLead = MeshPalette(
            rawPalette.colors.mapIndexed { idx, color ->
                ColorUtils.colorToHSL(color.toArgb(), hsl)
                hsl[1] = hsl[1].coerceIn(0.78f, 0.96f)
                hsl[2] = if (idx % 2 == 0) hsl[2].coerceIn(0.46f, 0.56f) else hsl[2].coerceIn(0.38f, 0.48f)
                Color(ColorUtils.HSLToColor(hsl))
            },
        )
        listOf(
            // Radiant Replay sunburst gold -> tangerine -> coral
            MeshPalette(listOf(Color(0xFFF59E0B), Color(0xFFEA580C), Color(0xFFE11D48), Color(0xFFF97316))),
            // User's own top-artwork vibrant palette
            userLead,
            // Deep violet -> vivid magenta -> rose
            MeshPalette(listOf(Color(0xFF6D28D9), Color(0xFFC026D3), Color(0xFFDB2777), Color(0xFF4F46E5))),
            // Luminous sapphire -> cyan -> emerald glow
            MeshPalette(listOf(Color(0xFF0284C7), Color(0xFF2563EB), Color(0xFF0D9488), Color(0xFF38BDF8))),
        )
    }
    val shortYear = (badge.year % 100).toString().padStart(2, '0')
    val cardShape = RoundedCornerShape(22.dp)
    val density = LocalDensity.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(252.dp)
            .shadow(14.dp, cardShape, clip = false)
            .clip(cardShape)
            .clickable(role = Role.Button, onClick = badge.onOpen)
            .semantics { contentDescription = badge.contentDescription },
    ) {
        // Capture the smoothly colour-cycling mesh + subtle contrast sheen so the
        // Highlight Reel pill refracts it with real Liquid Glass.
        Box(
            Modifier
                .fillMaxSize()
                .then(if (liveGlass) Modifier.layerBackdrop(cardBackdrop) else Modifier),
        ) {
            ReplayHomeLivingMesh(
                palettes = paletteStops,
                animated = !reduceMotion,
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.14f),
                            0.45f to Color.Black.copy(alpha = 0.06f),
                            1.0f to Color.Black.copy(alpha = 0.22f),
                        ),
                    ),
            )
        }

        // Subtle corner Vibra Music Replay branding
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Replay\u2019$shortYear",
                style = TextStyle(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.W700,
                    color = Color.White.copy(alpha = 0.90f),
                ),
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = painterResource(R.drawable.ic_logo),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.90f),
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = "Vibra Music",
                style = TextStyle(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.W700,
                    color = Color.White.copy(alpha = 0.90f),
                ),
            )
        }

        // Centered headline + Liquid Glass "▶ Highlight Reel" button
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 24.dp)
                .padding(top = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.W900)) {
                        append("Replay")
                    }
                    withStyle(SpanStyle(fontWeight = FontWeight.W600)) {
                        append(" your year\nin music.")
                    }
                },
                style = TextStyle(
                    fontSize = 30.sp,
                    lineHeight = 35.sp,
                    letterSpacing = (-0.6).sp,
                    color = Color.White,
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.26f),
                        offset = Offset(0f, 3f),
                        blurRadius = 14f,
                    ),
                ),
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(22.dp))

            val pillSurface = if (liveGlass) {
                val blurPx = with(density) { (if (glassPerformance) 14.dp else 9.dp).toPx() }
                val lensHeightPx = with(density) { 11.dp.toPx() }
                val lensAmountPx = with(density) { 14.dp.toPx() }
                Modifier.drawBackdrop(
                    backdrop = cardBackdrop,
                    shape = { CircleShape },
                    effects = {
                        colorControls(saturation = 1.3f)
                        blur(blurPx)
                        if (!glassPerformance && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            lens(
                                refractionHeight = lensHeightPx,
                                refractionAmount = lensAmountPx,
                                depthEffect = true,
                                chromaticAberration = true,
                            )
                        }
                    },
                    highlight = { Highlight.Default },
                    shadow = {
                        BackdropShadow(
                            radius = 10.dp,
                            offset = DpOffset(0.dp, 2.dp),
                            color = Color.Black.copy(alpha = 0.22f),
                        )
                    },
                    onDrawSurface = {
                        drawRect(color = Color.Black.copy(alpha = 0.16f), size = size)
                    },
                    backdropScale = 0.25f,
                )
            } else {
                Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.28f))
                    .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
            }

            val highlightText = "Highlight Reel"
            val replayText = "Replay\u2019$shortYear"
            var showReplayYear by remember { mutableStateOf(false) }
            val rollIn = remember { androidx.compose.animation.core.Animatable(0f) }
            val rollOut = remember { androidx.compose.animation.core.Animatable(0f) }

            val activeText = if (showReplayYear) replayText else highlightText
            val pillGlyphStagger = 34f
            val pillGlyphMs = 360f
            val pillOutStagger = 24f
            val pillOutMs = 230f

            LaunchedEffect(reduceMotion, replayText) {
                rollOut.snapTo(0f)
                if (reduceMotion) {
                    showReplayYear = false
                    rollIn.snapTo(10_000f)
                    return@LaunchedEffect
                }
                var isYear = false
                while (true) {
                    showReplayYear = isYear
                    val current = if (isYear) replayText else highlightText
                    val inEnd = current.length * pillGlyphStagger + pillGlyphMs
                    val outEnd = current.length * pillOutStagger + pillOutMs
                    rollOut.snapTo(0f)
                    rollIn.snapTo(0f)
                    rollIn.animateTo(inEnd, tween(inEnd.toInt(), easing = androidx.compose.animation.core.LinearEasing))
                    delay(3_200L)
                    rollOut.animateTo(outEnd, tween(outEnd.toInt(), easing = androidx.compose.animation.core.LinearEasing))
                    isYear = !isYear
                }
            }

            val pillTextStyle = TextStyle(
                fontSize = 15.sp,
                fontWeight = FontWeight.W700,
                letterSpacing = (-0.2).sp,
                color = Color.White,
            )

            Row(
                modifier = Modifier
                    .then(pillSurface)
                    .liquidGlassButton(onClick = badge.onOpen)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                // Fixed-width slot locked by the wider label so the pill NEVER changes width or length
                Box(
                    modifier = Modifier.clipToBounds(),
                    contentAlignment = Alignment.Center,
                ) {
                    // Invisible measurer keeps pill width constant across both labels
                    Text(
                        text = highlightText,
                        style = pillTextStyle,
                        maxLines = 1,
                        modifier = Modifier.graphicsLayer { alpha = 0f },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        activeText.forEachIndexed { index, ch ->
                            val from = if (index % 2 == 0) -1f else 1f
                            Text(
                                text = ch.toString(),
                                style = pillTextStyle,
                                maxLines = 1,
                                modifier = Modifier.graphicsLayer {
                                    val span = size.height + 6.dp.toPx()
                                    val p = ((rollIn.value - index * pillGlyphStagger) / pillGlyphMs).coerceIn(0f, 1f)
                                    val q = ((rollOut.value - index * pillOutStagger) / pillOutMs).coerceIn(0f, 1f)
                                    val easedIn = pillBackOut(p)
                                    translationY = from * span * (1f - easedIn) - from * span * q * q
                                    alpha = (p * 2.2f).coerceIn(0f, 1f) * (1f - q)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun pillBackOut(x: Float): Float {
    val c1 = 1.65f
    val c3 = c1 + 1f
    val y = x - 1f
    return 1f + c3 * y * y * y + c1 * y * y
}

/**
 * Zero-blur draw-phase mesh that continuously and smoothly cycles the Home
 * Replay hero card through radiant Replay palettes at 60/120fps with zero
 * recompositions.
 */
@Composable
private fun ReplayHomeLivingMesh(
    palettes: List<MeshPalette>,
    animated: Boolean,
) {
    val cycle = remember { Animatable(0f) }
    LaunchedEffect(animated, palettes.size) {
        if (!animated || palettes.size < 2) return@LaunchedEffect
        while (isActive) {
            cycle.animateTo(
                targetValue = cycle.value + palettes.size.toFloat(),
                animationSpec = tween(palettes.size * 5_400, easing = LinearEasing),
            )
        }
    }
    Spacer(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .drawBehind {
                val n = palettes.size.coerceAtLeast(1)
                val pos = cycle.value % n
                val idxA = pos.toInt() % n
                val idxB = (idxA + 1) % n
                val frac = pos - pos.toInt()
                val smoothFrac = frac * frac * (3f - 2f * frac)
                val palA = palettes[idxA]
                val palB = palettes[idxB]

                val c0 = lerp(palA.colors[0], palB.colors[0], smoothFrac)
                val c1 = lerp(palA.colors[1 % palA.colors.size], palB.colors[1 % palB.colors.size], smoothFrac)
                val c2 = lerp(palA.colors[2 % palA.colors.size], palB.colors[2 % palB.colors.size], smoothFrac)
                val c3 = lerp(palA.colors[3 % palA.colors.size], palB.colors[3 % palB.colors.size], smoothFrac)

                drawRect(
                    brush = Brush.verticalGradient(
                        0f to lerp(c0, Color.Black, 0.14f),
                        0.55f to lerp(c1, Color.Black, 0.12f),
                        1f to lerp(c2, Color.Black, 0.22f),
                    ),
                )

                val phase = (cycle.value * 2.0 * PI / n).toFloat()
                val radius = size.maxDimension * 0.76f
                for (i in 0 until 4) {
                    val col = when (i) {
                        0 -> c0
                        1 -> c1
                        2 -> c2
                        else -> c3
                    }
                    val cx = (HOME_ANCHOR_X[i] + 0.14f * cos(phase * HOME_SPEED[i] + i * 1.5f)) * size.width
                    val cy = (HOME_ANCHOR_Y[i] + 0.16f * sin(phase * HOME_SPEED[i] * 0.9f + i * 2.0f)) * size.height
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.00f to col.copy(alpha = 0.88f),
                            0.32f to col.copy(alpha = 0.58f),
                            0.64f to col.copy(alpha = 0.18f),
                            1.00f to Color.Transparent,
                            center = Offset(cx, cy),
                            radius = radius,
                        ),
                        radius = radius,
                        center = Offset(cx, cy),
                    )
                }
            },
    )
}

private val HOME_ANCHOR_X = floatArrayOf(0.20f, 0.82f, 0.76f, 0.24f)
private val HOME_ANCHOR_Y = floatArrayOf(0.22f, 0.28f, 0.82f, 0.76f)
private val HOME_SPEED = floatArrayOf(1.0f, -0.8f, 0.9f, -1.1f)
