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
import androidx.compose.ui.draw.shadow
import kotlinx.coroutines.delay
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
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
import com.fortune.vibramusic.ui.player.MeshGradientBackground
import com.fortune.vibramusic.ui.player.rememberArtworkColors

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
 * a vibrant artwork-sampled mesh gradient card with centered `"Replay your year
 * in music."` typography, Vibra Music corner branding, and a live Liquid Glass
 * `▶ Highlight Reel` pill button.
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
    val palette = remember(rawPalette) {
        val hsl = FloatArray(3)
        com.fortune.vibramusic.ui.player.MeshPalette(
            rawPalette.colors.mapIndexed { idx, color ->
                ColorUtils.colorToHSL(color.toArgb(), hsl)
                hsl[1] = hsl[1].coerceIn(0.76f, 0.96f)
                hsl[2] = if (idx % 2 == 0) hsl[2].coerceIn(0.46f, 0.56f) else hsl[2].coerceIn(0.38f, 0.48f)
                Color(ColorUtils.HSLToColor(hsl))
            },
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
        // Capture the mesh gradient + subtle contrast sheen so the Highlight Reel
        // pill refracts it with real Liquid Glass.
        Box(
            Modifier
                .fillMaxSize()
                .then(if (liveGlass) Modifier.layerBackdrop(cardBackdrop) else Modifier),
        ) {
            MeshGradientBackground(
                palette = palette,
                trackKey = "replay-home-${badge.year}-${badge.artworkUrl.orEmpty()}",
                animated = !reduceMotion,
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.14f),
                            0.45f to Color.Black.copy(alpha = 0.08f),
                            1.0f to Color.Black.copy(alpha = 0.24f),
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
                    backdropScale = if (glassPerformance) 0.5f else 1f,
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
