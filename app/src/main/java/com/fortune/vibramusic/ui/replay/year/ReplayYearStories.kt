package com.fortune.vibramusic.ui.replay.year

import androidx.compose.runtime.snapshotFlow
import com.fortune.vibramusic.ui.haptics.Haptic
import com.fortune.vibramusic.ui.haptics.rememberHaptics
import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fortune.vibramusic.R
import com.fortune.vibramusic.data.model.Song
import com.fortune.vibramusic.data.settings.AppSettings
import com.fortune.vibramusic.ui.components.backdrop.Backdrop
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
import com.fortune.vibramusic.ui.replay.BACK_ZONE
import com.fortune.vibramusic.ui.replay.Segment
import com.fortune.vibramusic.ui.replay.StoryFrame
import com.fortune.vibramusic.ui.replay.rotated
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * The Replay year story: the year told as a run of loud, animated cards, each
 * scored with the best part of a song that belongs to it.
 *
 * It keeps everything the ordinary Replay story taught (see
 * [com.fortune.vibramusic.ui.replay.ReplayStories]): the fixed 9:16 frame, the
 * artwork mesh rotated to a new colour per card, tap right for on and left for
 * back, hold to stop the clock, swipe, the share button on every card. What it
 * adds is motion and sound: the cards don't slide past, they arrive, and each
 * card's big moment is timed to land with its clip's chorus.
 *
 * The one clock per card ([SlideClock]) drives every animation on it and the
 * progress bar both, so holding the card freezes the scene and the audio
 * together.
 */
@Composable
fun ReplayYearStories(
    year: ReplayYear,
    onClose: () -> Unit,
    /** Shares the card on screen, as its nearest card in the ordinary Replay. */
    onShare: (YearSlide) -> Unit,
    /** Holds everything while something (the share sheet) is up in front. */
    paused: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val slides = year.slides
    val reduceMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()

    var index by remember { mutableIntStateOf(0) }
    var forward by remember { mutableStateOf(true) }
    var held by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(readMuted(context)) }
    var progress by remember { mutableFloatStateOf(0f) }

    // Off screen (home, another app, the screen locked) the story stops where
    // it is, music and all, as if a finger were on the card, and carries on
    // from there on coming back. Closing the app tears it down and lets go.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val onScreen by lifecycle.currentStateFlow.collectAsState()
    val hidden = !onScreen.isAtLeast(Lifecycle.State.STARTED)

    // ── The soundtrack ──
    val player = remember { YearClipPlayer(context.applicationContext, scope) }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(muted) { player.muted = muted }
    val starts = remember { mutableStateMapOf<String, BestPartStart>() }

    // Pre-warm slide artwork into Coil's memory cache and look up each card's
    // best chorus timestamp after a tiny launch cushion so the modal sheet's
    // slide-up animation runs on an idle main thread at locked 60/120fps.
    LaunchedEffect(year) {
        val began = System.currentTimeMillis()
        val appContext = context.applicationContext
        val imageLoader = SingletonImageLoader.get(appContext)
        val summary = year.data.summary
        val artUrls = (
            summary.artists.take(5).mapNotNull { it.artworkUrl } +
                summary.albums.take(6).mapNotNull { it.artworkUrl } +
                summary.songs.take(10).mapNotNull { it.song.thumbnailUrl } +
                year.data.monthTops.take(6).mapNotNull { it.song.song.thumbnailUrl }
            ).distinct()
        artUrls.forEach { url ->
            imageLoader.enqueue(ImageRequest.Builder(appContext).data(url).build())
        }

        // Let the sheet's opening rise settle before starting network/audio work
        delay(220L)

        val songs = slides.mapNotNull { year.clips[it] }.distinctBy { it.videoId }
        val gate = Semaphore(LOOKUPS_AT_ONCE)
        songs.forEach { song ->
            BestParts.known(song.videoId)?.let { starts[song.videoId] = it }
            launch {
                if (song.videoId in starts) return@launch
                gate.withPermit { starts[song.videoId] = BestParts.startFor(appContext, song) }
            }
        }
        val first = year.clips[slides.first()]
        withTimeoutOrNull((BUILD_MAX_MS - 220L).coerceAtLeast(300L)) {
            while (first != null && first.videoId !in starts) delay(50)
        }
        clipOf(player, first, starts, slides.first())?.let(player::prime)
        delay((BUILD_MIN_MS - (System.currentTimeMillis() - began)).coerceAtLeast(0))
        ready = true
    }

    val slide = slides[index.coerceIn(0, slides.lastIndex)]

    LaunchedEffect(index, ready) {
        if (!ready) return@LaunchedEffect
        player.play(clipOf(player, year.clips[slide], starts, slide))
        // The next card's clip waits on the deck that is still fading this one's
        // predecessor out, then loads; by the time this card ends it is ready.
        slides.getOrNull(index + 1)?.let { next ->
            delay(PRIME_AFTER_MS)
            player.prime(clipOf(player, year.clips[next], starts, next))
        }
    }
    LaunchedEffect(held, paused, hidden) { player.hold(held || paused || hidden) }

    // The card's haptics, written down by its own animations as it composes
    // (see [SlideClock.beat]) and struck here as its clock passes each one, so
    // every landing is felt on the frame it is seen. Off the same clock as the
    // pictures: holding the card holds them too, and coming back plays them again.
    val beats = remember(index) { HapticBeats() }
    val haptics = rememberHaptics()
    LaunchedEffect(index, ready, beats) {
        if (!ready) return@LaunchedEffect
        var last = -1f
        snapshotFlow { progress * PAGE_MS }.collect { now ->
            val hit = beats.strongestBetween(last, now)
            last = now
            // With motion reduced nothing slides or counts, so only the landings are felt.
            if (hit != null && !(reduceMotion && hit == Haptic.Tick)) haptics.play(hit)
        }
    }

    fun goTo(target: Int) {
        if (target !in slides.indices) return
        forward = target > index
        // Reset in the same frame the card changes: the new card's clock reads
        // this, and a reset that waited a frame would show it already finished.
        progress = 0f
        index = target
    }

    fun step(ahead: Boolean) {
        if (ahead && index == slides.lastIndex) {
            onClose()
            return
        }
        goTo(index + if (ahead) 1 else -1)
    }

    LaunchedEffect(index, held, paused, hidden, ready) {
        if (!ready || held || paused || hidden) return@LaunchedEffect
        val remaining = ((1f - progress) * PAGE_MS).toInt().coerceAtLeast(0)
        animate(progress, 1f, animationSpec = tween(remaining, easing = LinearEasing)) { value, _ -> progress = value }
        // The last card waits out its time and then closes, as the Replay story does.
        if (index == slides.lastIndex) onClose() else goTo(index + 1)
    }

    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val liveGlass = isGlassSupported() && !reduceDynamicBlur
    val storyBackdrop = rememberLayerBackdrop()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 136.dp.toPx() }
    val dragOffsetY = remember { Animatable(0f) }

    val palette = paletteFor(year, slide)
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

    Box(Modifier.fillMaxSize()) {
        // Lightweight zero-blur Replay mesh glow reaching all the way behind the system
        // status bar (y = 0) and smoothly morphing to match the current Replay card's color.
        Box(
            Modifier
                .fillMaxWidth()
                .height(148.dp)
                .graphicsLayer {
                    val pull = (dragOffsetY.value / (dismissThresholdPx * 2f)).coerceIn(0f, 1f)
                    alpha = 0.94f + 0.06f * pull
                },
        ) {
            ReplayLiquidMesh(
                palette = palette,
                animated = !reduceMotion,
                paused = true,
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.24f),
                            0.65f to Color.Black.copy(alpha = 0.14f),
                            1.0f to Color.Black.copy(alpha = 0.36f),
                        ),
                    ),
            )
        }

        // Main full-screen Replay modal sheet starting cleanly below the status bar
        // and filling edge-to-edge on left, right, and bottom.
        Box(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 6.dp)
                .graphicsLayer {
                    val y = dragOffsetY.value.coerceAtLeast(0f)
                    translationY = y
                    val pull = (y / (dismissThresholdPx * 3.5f)).coerceIn(0f, 1f)
                    val s = 1f - 0.025f * pull
                    scaleX = s
                    scaleY = s
                }
                .clip(sheetShape)
                .background(Color(0xFF121216))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            held = true
                            tryAwaitRelease()
                            held = false
                        },
                        // Without onLongPress every press is treated as a tap.
                        onLongPress = {},
                        onTap = { offset -> if (ready) step(offset.x >= size.width * BACK_ZONE) },
                    )
                }
                .pointerInput(Unit) {
                    var totalX = 0f
                    var totalY = 0f
                    // 0 = undecided, 1 = horizontal slide swipe, 2 = vertical sheet dismiss
                    var axis = 0
                    detectDragGestures(
                        onDragStart = {
                            totalX = 0f
                            totalY = 0f
                            axis = 0
                        },
                        onDrag = { change, dragAmount ->
                            totalX += dragAmount.x
                            totalY += dragAmount.y
                            if (axis == 0 && (abs(totalX) > 14f || abs(totalY) > 14f)) {
                                axis = if (totalY > abs(totalX) && totalY > 0f) 2 else 1
                                if (axis == 2) held = true
                            }
                            if (axis == 1) {
                                change.consume()
                            } else if (axis == 2) {
                                change.consume()
                                val target = (dragOffsetY.value + dragAmount.y).coerceAtLeast(0f)
                                scope.launch { dragOffsetY.snapTo(target) }
                            }
                        },
                        onDragEnd = {
                            when (axis) {
                                1 -> if (ready && abs(totalX) > SWIPE_PX) step(ahead = totalX < 0)
                                2 -> {
                                    held = false
                                    if (dragOffsetY.value > dismissThresholdPx) {
                                        onClose()
                                    } else {
                                        scope.launch {
                                            dragOffsetY.animateTo(
                                                0f,
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                    stiffness = Spring.StiffnessMediumLow,
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        onDragCancel = {
                            if (axis == 2) {
                                held = false
                                scope.launch {
                                    dragOffsetY.animateTo(
                                        0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow,
                                        ),
                                    )
                                }
                            }
                        },
                    )
                },
        ) {
            // Capture the animated mesh backdrop + slide content into a LayerBackdrop
            // so the floating Close, Mute, and Share pills refract it with real Liquid Glass.
            Box(
                Modifier
                    .fillMaxSize()
                    .then(if (liveGlass) Modifier.layerBackdrop(storyBackdrop) else Modifier),
            ) {
                YearBackdrop(slide, palette, animated = !reduceMotion, paused = held || paused || hidden)

                Crossfade(
                    targetState = ready,
                    animationSpec = tween(520, easing = FluidEaseOut),
                    label = "replay-ready",
                ) { isReady ->
                    if (!isReady) {
                        ReplayIntroCurtain(year)
                    } else {
                        AnimatedContent(
                            targetState = index,
                            transitionSpec = { transitionInto(slides[targetState], forward, reduceMotion) },
                            label = "year-slide",
                        ) { shown ->
                            val shownSlide = slides[shown]
                            val shownPalette = paletteFor(year, shownSlide)
                            val live = shown == index
                            val clock = remember(live, reduceMotion, beats) {
                                // A card on its way out stays as it finished rather
                                // than replaying its entrance as it leaves.
                                if (live) SlideClock({ progress * PAGE_MS }, reduceMotion, beats)
                                else SlideClock({ Float.MAX_VALUE / 4f }, reduceMotion, isStill = true)
                            }
                            androidx.compose.runtime.CompositionLocalProvider(LocalSlideClock provides clock) {
                                YearSlideContent(
                                    slide = shownSlide,
                                    year = year,
                                    palette = shownPalette,
                                    onReplayAgain = { goTo(0) },
                                    onDone = onClose,
                                )
                            }
                        }
                    }
                }
            }

            YearChrome(
                year = year.year,
                count = slides.size,
                current = index,
                progress = { progress },
                onClose = onClose,
                backdrop = if (liveGlass) storyBackdrop else null,
                glassPerformance = glassPerformance,
            )

            if (ready) {
                // Symmetrical bottom-left Mute and bottom-right Share Liquid Glass pills
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ReplayGlassCircleButton(
                        icon = if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = stringResource(if (muted) R.string.replay_year_unmute else R.string.replay_year_mute),
                        size = 44.dp,
                        iconSize = 20.dp,
                        backdrop = if (liveGlass) storyBackdrop else null,
                        glassPerformance = glassPerformance,
                        onClick = {
                            muted = !muted
                            writeMuted(context, muted)
                        },
                    )
                    ReplayGlassCircleButton(
                        icon = Icons.Rounded.IosShare,
                        contentDescription = stringResource(R.string.share_my_replay),
                        size = 44.dp,
                        iconSize = 20.dp,
                        backdrop = if (liveGlass) storyBackdrop else null,
                        glassPerformance = glassPerformance,
                        onClick = { onShare(slide) },
                    )
                }
            }

            // Crisp top specular hairline defining the rounded modal sheet edge
            Box(
                Modifier
                    .fillMaxSize()
                    .border(
                        width = 0.75.dp,
                        brush = Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = 0.24f),
                            0.06f to Color.White.copy(alpha = 0.04f),
                            1.0f to Color.Transparent,
                        ),
                        shape = sheetShape,
                    ),
            )
        }
    }
}

/**
 * Circular Liquid Glass control for Replay story chrome (Close, Mute, Share):
 * live backdrop blur, optical lens refraction + chromatic aberration on API 33+,
 * directional specular rim highlight, and tactile spring press physics.
 */
@Composable
private fun ReplayGlassCircleButton(
    icon: ImageVector,
    contentDescription: String,
    size: Dp,
    iconSize: Dp,
    backdrop: Backdrop?,
    glassPerformance: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val glassSurface = if (backdrop != null && isGlassSupported()) {
        val blurPx = with(density) { (if (glassPerformance) 12.dp else 8.dp).toPx() }
        val lensHeightPx = with(density) { 12.dp.toPx() }
        val lensAmountPx = with(density) { 15.dp.toPx() }
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { CircleShape },
            effects = {
                colorControls(saturation = 1.35f)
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
                    color = Color.Black.copy(alpha = 0.25f),
                )
            },
            onDrawSurface = {
                drawRect(color = Color.White.copy(alpha = 0.14f), size = this.size)
            },
            // Quarter-res backdrop for blurred glass cuts GPU fill-rate 16x with identical visual softness
            backdropScale = 0.25f,
        )
    } else {
        Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.22f))
            .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
    }

    Box(
        modifier = modifier
            .size(size)
            .then(glassSurface)
            .liquidGlassButton(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * Silky fluid editorial transitions using a smooth quintic ease-out curve
 * (`0.22, 1, 0.36, 1`) so every card dissolves and glides effortlessly.
 */
private val FluidEaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

private fun transitionInto(slide: YearSlide, forward: Boolean, reduceMotion: Boolean): ContentTransform {
    if (reduceMotion) return fadeIn(tween(220)) togetherWith fadeOut(tween(180))
    val enterMs = 520
    val exitMs = 360
    return when (slide) {
        YearSlide.OPENER, YearSlide.SUMMARY, YearSlide.OUTRO ->
            (scaleIn(tween(enterMs, easing = FluidEaseOut), initialScale = if (forward) 0.965f else 1.03f) +
                fadeIn(tween(enterMs, easing = FluidEaseOut))) togetherWith
                (scaleOut(tween(exitMs, easing = FluidEaseOut), targetScale = if (forward) 1.025f else 0.975f) +
                    fadeOut(tween(exitMs, easing = FluidEaseOut)))
        else ->
            (slideInHorizontally(tween(enterMs, easing = FluidEaseOut)) { if (forward) (it * 0.08f).toInt() else -(it * 0.08f).toInt() } +
                scaleIn(tween(enterMs, easing = FluidEaseOut), initialScale = 0.98f) +
                fadeIn(tween(enterMs - 100, easing = FluidEaseOut))) togetherWith
                (slideOutHorizontally(tween(exitMs, easing = FluidEaseOut)) { if (forward) -(it * 0.10f).toInt() else (it * 0.10f).toInt() } +
                    scaleOut(tween(exitMs, easing = FluidEaseOut), targetScale = 0.985f) +
                    fadeOut(tween(exitMs, easing = FluidEaseOut)))
    }
}

/**
 * The clip for [slide], started early enough that the chorus's first word lands
 * on the card's reveal. Its best part is whatever is known by now; a song still
 * being looked up starts at the fallback.
 */
private fun clipOf(
    player: YearClipPlayer,
    song: Song?,
    starts: Map<String, BestPartStart>,
    slide: YearSlide,
): YearClipPlayer.Clip? {
    song ?: return null
    val best = starts[song.videoId] ?: BestParts.known(song.videoId)
        ?: BestPartStart(BestPart.fallbackMs(0), BestPartStart.Source.FALLBACK)
    // The best part starts a quarter-second before its line is sung (see
    // BestPart.snap), so the word itself is at startMs + 250.
    val seek = (best.startMs + SNAP_LEAD_MS - slide.revealAtMs).coerceAtLeast(0)
    return player.clipFor(song, seek)
}

private val StoryHeroDigits = FontFamily(Font(R.font.sf_pro_display_heavy, FontWeight.W900))

/**
 * Iconic vertical-stack Replay intro (0:00–0:02.6) built from the user's own
 * top listened album covers:
 *   1. Album Cover 1 (full-width wide landscape crop)
 *   2. Giant bold white century digits ("20") directly over the living gradient
 *   3. Three thin horizontal high-contrast B&W film strips of Album Cover 2,
 *      each offset sideways for crisp editorial motion
 *   4. Giant bold white year digits ("26", auto-updating every December)
 *   5. Album Cover 3 (large full-width portrait crop)
 * Slides briskly upward from the bottom edge with fast ease-out, holds briefly
 * filling the screen, then accelerates cleanly upward out of frame straight into
 * the Opener card.
 */
@Composable
private fun ReplayIntroCurtain(year: ReplayYear) {
    val clock = remember { Animatable(0f) }
    val yearStr = year.year.toString().padStart(4, '0')
    val topDigits = yearStr.take(2)
    val bottomDigits = yearStr.takeLast(2)
    val art = remember(year) {
        val summary = year.data.summary
        val pool = (
            summary.albums.mapNotNull { it.artworkUrl } +
                summary.songs.mapNotNull { it.song.thumbnailUrl } +
                summary.artists.mapNotNull { it.artworkUrl }
            ).distinct()
        if (pool.isEmpty()) emptyList()
        else List(3) { i -> pool[i % pool.size] }
    }
    val bwFilter = remember {
        val sat = ColorMatrix().apply { setToSaturation(0f) }
        val contrast = 1.32f
        val offset = -0.14f * 255f
        val con = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, offset,
                0f, contrast, 0f, 0f, offset,
                0f, 0f, contrast, 0f, offset,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        sat.timesAssign(con)
        ColorFilter.colorMatrix(sat)
    }

    LaunchedEffect(Unit) {
        clock.animateTo(INTRO_STACK_MS.toFloat(), tween(INTRO_STACK_MS.toInt(), easing = LinearEasing))
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val tSec = clock.value / 1_000f
        val s0 = evalSeam(tSec, INTRO_SEAM_0)
        val s1 = maxOf(s0, evalSeam(tSec, INTRO_SEAM_1))
        val s2 = maxOf(s1, evalSeam(tSec, INTRO_SEAM_2))
        val s3 = maxOf(s2, evalSeam(tSec, INTRO_SEAM_3))
        val s4 = maxOf(s3, evalSeam(tSec, INTRO_SEAM_4))
        val s5 = maxOf(s4, evalSeam(tSec, INTRO_SEAM_5))
        val totalH = maxHeight
        val digitSp = with(LocalDensity.current) { (totalH * 0.255f).toSp() }
        val digitStyle = remember(digitSp) {
            TextStyle(
                fontFamily = StoryHeroDigits,
                fontSize = digitSp,
                lineHeight = digitSp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-6).sp,
                color = Color.White,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            )
        }

        // Tile 0: User Album Cover 1 [s0 .. s1], pinned to top seam so art stays crisp while compressed
        IntroAccordionBand(rawTop = s0, rawBot = s1, totalH = totalH) { clipShift ->
            art.getOrNull(0)?.let { url ->
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(totalH * 0.56f)
                        .offset(y = -clipShift),
                )
            }
        }

        // Tile 1: Giant full-width "20" [s1 .. s2], top-pinned & cleanly clipped by arriving strips
        IntroAccordionBand(rawTop = s1, rawBot = s2, totalH = totalH) { clipShift ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = -clipShift - totalH * 0.015f),
                contentAlignment = Alignment.TopCenter,
            ) {
                Text(
                    text = topDigits,
                    style = digitStyle,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.graphicsLayer { scaleX = 1.16f },
                )
            }
        }

        // Tile 2: Three thin offset high-contrast B&W film strips of User Album Cover 2 [s2 .. s3]
        IntroAccordionBand(rawTop = s2, rawBot = s3, totalH = totalH) { clipShift ->
            val rawBandH = (totalH * (s3 - s2)).coerceAtLeast(1.dp)
            val tailWeight = 1f + 1.8f * (1f - easeOutQuint(window(clock.value, 760L, 340L)))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(rawBandH)
                    .offset(y = -clipShift),
            ) {
                val stripOffsets = floatArrayOf(-28f, 24f, -12f)
                repeat(3) { stripIdx ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .weight(if (stripIdx == 2) tailWeight else 1f)
                            .clipToBounds(),
                    ) {
                        art.getOrNull(1)?.let { url ->
                            AsyncImage(
                                model = url,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                colorFilter = bwFilter,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        translationX = stripOffsets[stripIdx].dp.toPx()
                                        scaleX = 1.32f
                                        scaleY = 1.32f
                                    },
                            )
                        }
                    }
                }
            }
        }

        // Tile 3: Giant full-width "26" [s3 .. s4], top-pinned & cleanly wiped from below by Cover 3
        IntroAccordionBand(rawTop = s3, rawBot = s4, totalH = totalH) { clipShift ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = -clipShift - totalH * 0.015f),
                contentAlignment = Alignment.TopCenter,
            ) {
                Text(
                    text = bottomDigits,
                    style = digitStyle,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.graphicsLayer { scaleX = 1.16f },
                )
            }
        }

        // Tile 4: User Album Cover 3 [s4 .. s5] (surges upward to accordion-wipe the stack out the top)
        IntroAccordionBand(rawTop = s4, rawBot = s5, totalH = totalH) { clipShift ->
            art.getOrNull(2)?.let { url ->
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(totalH * 0.68f)
                        .offset(y = -clipShift),
                )
            }
        }
    }
}

@Composable
private fun IntroAccordionBand(
    rawTop: Float,
    rawBot: Float,
    totalH: Dp,
    content: @Composable (clipShift: Dp) -> Unit,
) {
    if (rawBot <= rawTop + 0.002f) return
    val visTop = rawTop.coerceAtLeast(0f)
    val visBot = rawBot.coerceAtMost(1f)
    if (visBot <= visTop + 0.002f) return
    val clipShift = totalH * (visTop - rawTop)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .offset(y = totalH * visTop)
            .height(totalH * (visBot - visTop))
            .clipToBounds(),
    ) {
        content(clipShift)
    }
}

private data class SeamKey(val t: Float, val v: Float, val mode: Int)

private const val SEAM_LIN = 0
private const val SEAM_OUT_QUINT = 1
private const val SEAM_INOUT = 2
private const val SEAM_IN = 3

private fun evalSeam(t: Float, keys: Array<SeamKey>): Float {
    if (t <= keys.first().t) return keys.first().v
    if (t >= keys.last().t) return keys.last().v
    for (i in 0 until keys.lastIndex) {
        val a = keys[i]
        val b = keys[i + 1]
        if (t in a.t..b.t) {
            val u = ((t - a.t) / (b.t - a.t).coerceAtLeast(1e-5f)).coerceIn(0f, 1f)
            val e = when (a.mode) {
                SEAM_OUT_QUINT -> easeOutQuint(u)
                SEAM_INOUT -> easeInOutCubic(u)
                SEAM_IN -> u * u * u
                else -> u
            }
            return a.v + (b.v - a.v) * e
        }
    }
    return keys.last().v
}

private val INTRO_SEAM_0 = arrayOf(
    SeamKey(0.00f, 1.00f, SEAM_LIN),
    SeamKey(0.11f, 1.00f, SEAM_INOUT),
    SeamKey(0.35f, 0.45f, SEAM_OUT_QUINT),
    SeamKey(0.95f, 0.00f, SEAM_LIN),
    SeamKey(2.42f, -0.04f, SEAM_IN),
    SeamKey(2.85f, -0.24f, SEAM_LIN),
    SeamKey(3.10f, -0.45f, SEAM_LIN),
)
private val INTRO_SEAM_1 = arrayOf(
    SeamKey(0.00f, 1.00f, SEAM_LIN),
    SeamKey(0.28f, 1.00f, SEAM_INOUT),
    SeamKey(0.50f, 0.56f, SEAM_OUT_QUINT),
    SeamKey(0.95f, 0.16f, SEAM_OUT_QUINT),
    SeamKey(1.45f, 0.07f, SEAM_LIN),
    SeamKey(2.42f, 0.04f, SEAM_IN),
    SeamKey(2.68f, 0.01f, SEAM_IN),
    SeamKey(2.84f, -0.18f, SEAM_LIN),
    SeamKey(3.10f, -0.40f, SEAM_LIN),
)
private val INTRO_SEAM_2 = arrayOf(
    SeamKey(0.00f, 1.00f, SEAM_LIN),
    SeamKey(0.56f, 1.00f, SEAM_INOUT),
    SeamKey(0.75f, 0.59f, SEAM_OUT_QUINT),
    SeamKey(1.05f, 0.35f, SEAM_OUT_QUINT),
    SeamKey(1.45f, 0.25f, SEAM_LIN),
    SeamKey(2.42f, 0.21f, SEAM_IN),
    SeamKey(2.68f, 0.18f, SEAM_IN),
    SeamKey(2.84f, 0.00f, SEAM_IN),
    SeamKey(3.05f, -0.28f, SEAM_LIN),
)
private val INTRO_SEAM_3 = arrayOf(
    SeamKey(0.00f, 1.00f, SEAM_LIN),
    SeamKey(0.76f, 1.00f, SEAM_INOUT),
    SeamKey(0.95f, 0.63f, SEAM_OUT_QUINT),
    SeamKey(1.30f, 0.45f, SEAM_OUT_QUINT),
    SeamKey(1.50f, 0.41f, SEAM_LIN),
    SeamKey(2.42f, 0.36f, SEAM_IN),
    SeamKey(2.68f, 0.32f, SEAM_IN),
    SeamKey(2.85f, 0.12f, SEAM_IN),
    SeamKey(2.96f, -0.02f, SEAM_LIN),
    SeamKey(3.10f, -0.22f, SEAM_LIN),
)
private val INTRO_SEAM_4 = arrayOf(
    SeamKey(0.00f, 1.00f, SEAM_LIN),
    SeamKey(0.97f, 1.00f, SEAM_INOUT),
    SeamKey(1.22f, 0.73f, SEAM_OUT_QUINT),
    SeamKey(1.50f, 0.61f, SEAM_LIN),
    SeamKey(2.42f, 0.54f, SEAM_IN),
    SeamKey(2.68f, 0.45f, SEAM_IN),
    SeamKey(2.85f, 0.22f, SEAM_IN),
    SeamKey(2.98f, -0.02f, SEAM_LIN),
    SeamKey(3.10f, -0.20f, SEAM_LIN),
)
private val INTRO_SEAM_5 = arrayOf(
    SeamKey(0.00f, 1.00f, SEAM_LIN),
    SeamKey(2.71f, 1.00f, SEAM_IN),
    SeamKey(2.86f, 0.78f, SEAM_IN),
    SeamKey(3.05f, 0.00f, SEAM_LIN),
    SeamKey(3.10f, 0.00f, SEAM_LIN),
)

/**
 * Top story chrome: soft legibility scrim, cleanly inset segmented progress bar,
 * centered `Vibra Music Replay’YY` branding, and circular Liquid Glass close button.
 */
@Composable
private fun YearChrome(
    year: Int,
    count: Int,
    current: Int,
    progress: () -> Float,
    onClose: () -> Unit,
    backdrop: Backdrop? = null,
    glassPerformance: Boolean = false,
    /**
     * For the shared picture: only the name, where it sits on the story. The
     * buttons and segments keep their room, invisible, so the card below them
     * is laid out exactly as it was seen.
     */
    still: Boolean = false,
) {
    val controls = if (still) Modifier.alpha(0f) else Modifier
    val shortYear = (year % 100).toString().padStart(2, '0')
    Box(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Black.copy(alpha = 0.46f),
                    0.68f to Color.Black.copy(alpha = 0.16f),
                    1.0f to Color.Transparent,
                ),
            )
            .padding(bottom = 18.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Spacer(Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .then(controls),
            ) {
                repeat(count) { i ->
                    // Read progress strictly in the draw phase so YearChrome never recomposes per frame.
                    if (i == current) {
                        SmoothSegment(progress = progress, modifier = Modifier.weight(1f))
                    } else {
                        Segment(fraction = if (i < current) 1f else 0f, modifier = Modifier.weight(1f))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_logo),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Vibra Music",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.W800,
                        color = Color.White,
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Replay\u2019$shortYear",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.W600,
                        color = Color.White.copy(alpha = 0.90f),
                    )
                }
                ReplayGlassCircleButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.close_replay),
                    size = 36.dp,
                    iconSize = 18.dp,
                    backdrop = backdrop,
                    glassPerformance = glassPerformance,
                    onClick = onClose,
                    modifier = Modifier.align(Alignment.CenterEnd).then(controls),
                )
            }
        }
    }
}

/**
 * Zero-blur, draw-phase liquid mesh backdrop: smoothly crossfades between palettes
 * inside a single `drawBehind` pass with zero recompositions per frame and zero
 * expensive full-screen `Modifier.blur(64.dp)` RenderEffect passes, locking Replay
 * animations at 60/120fps across all devices.
 */
@Composable
private fun ReplayLiquidMesh(
    palette: MeshPalette,
    animated: Boolean = true,
    paused: Boolean = false,
) {
    var fromPalette by remember { mutableStateOf(palette) }
    var toPalette by remember { mutableStateOf(palette) }
    val blend = remember { Animatable(1f) }
    val orbit = remember { Animatable(0f) }

    LaunchedEffect(palette, animated) {
        if (palette == toPalette) return@LaunchedEffect
        val frac = blend.value.coerceIn(0f, 1f)
        val currentColors = List(4) { i ->
            val a = fromPalette.colors.getOrElse(i) { fromPalette.colors.firstOrNull() ?: Color(0xFF18181B) }
            val b = toPalette.colors.getOrElse(i) { toPalette.colors.firstOrNull() ?: a }
            lerp(a, b, frac)
        }
        fromPalette = MeshPalette(currentColors)
        toPalette = palette
        if (!animated) {
            blend.snapTo(1f)
        } else {
            blend.snapTo(0f)
            blend.animateTo(1f, tween(760, easing = FluidEaseOut))
        }
    }

    LaunchedEffect(animated, paused) {
        if (!animated || paused) return@LaunchedEffect
        while (isActive) {
            orbit.animateTo(
                targetValue = orbit.value + (2.0 * PI).toFloat(),
                animationSpec = tween(26_000, easing = LinearEasing),
            )
        }
    }

    Spacer(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .drawBehind {
                val t = blend.value.coerceIn(0f, 1f)
                val c0 = lerp(
                    fromPalette.colors.getOrElse(0) { Color(0xFF18181B) },
                    toPalette.colors.getOrElse(0) { Color(0xFF18181B) },
                    t,
                )
                val c1 = lerp(
                    fromPalette.colors.getOrElse(1) { c0 },
                    toPalette.colors.getOrElse(1) { c0 },
                    t,
                )
                val c2 = lerp(
                    fromPalette.colors.getOrElse(2) { c0 },
                    toPalette.colors.getOrElse(2) { c0 },
                    t,
                )
                val c3 = lerp(
                    fromPalette.colors.getOrElse(3) { c1 },
                    toPalette.colors.getOrElse(3) { c1 },
                    t,
                )

                // Deep smooth base wash
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to lerp(c0, Color.Black, 0.22f),
                        0.5f to lerp(c1, Color.Black, 0.18f),
                        1f to lerp(c2, Color.Black, 0.28f),
                    ),
                )

                val phase = orbit.value
                val radius = size.maxDimension * 0.78f

                for (i in 0 until 4) {
                    val color = when (i) {
                        0 -> c0
                        1 -> c1
                        2 -> c2
                        else -> c3
                    }
                    val cx = (MESH_ANCHOR_X[i] + 0.14f * cos(phase * MESH_SPEED[i] + i * 1.7f)) * size.width
                    val cy = (MESH_ANCHOR_Y[i] + 0.14f * sin(phase * MESH_SPEED[i] * 0.9f + i * 2.2f)) * size.height
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.00f to color.copy(alpha = 0.86f),
                            0.30f to color.copy(alpha = 0.58f),
                            0.62f to color.copy(alpha = 0.20f),
                            0.86f to color.copy(alpha = 0.04f),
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

private val MESH_ANCHOR_X = floatArrayOf(0.18f, 0.84f, 0.78f, 0.22f)
private val MESH_ANCHOR_Y = floatArrayOf(0.22f, 0.24f, 0.80f, 0.78f)
private val MESH_SPEED = floatArrayOf(1.0f, -0.75f, 0.85f, -1.1f)

/** Morphing mesh backdrop with continuous liquid color interpolation and tailored scrims. */
@Composable
private fun YearBackdrop(
    slide: YearSlide,
    palette: MeshPalette,
    animated: Boolean = true,
    paused: Boolean = false,
) {
    val moodySpotlight = slide == YearSlide.ARTIST_REVEAL || slide == YearSlide.SONG_REVEAL
    ReplayLiquidMesh(palette = palette, animated = animated, paused = paused)
    Box(
        Modifier
            .fillMaxSize()
            .background(
                if (moodySpotlight) {
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.56f),
                        0.36f to Color.Black.copy(alpha = 0.34f),
                        0.72f to Color.Black.copy(alpha = 0.44f),
                        1.0f to Color.Black.copy(alpha = 0.68f),
                    )
                } else {
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.16f),
                        0.30f to Color.Black.copy(alpha = 0.02f),
                        0.76f to Color.Black.copy(alpha = 0.06f),
                        1.0f to Color.Black.copy(alpha = 0.22f),
                    )
                },
            ),
    )
}

private val OutroSunburstPalette = MeshPalette(
    listOf(
        Color(0xFFF59E0B), // warm amber gold
        Color(0xFFEA580C), // radiant Replay orange
        Color(0xFFE11D48), // luminous rose crimson
        Color(0xFF9333EA), // deep violet glow
    ),
)

/**
 * Editorial color grading for [slide]: starts from the slide song's real artwork
 * colors, rotates to the slide's hue, and lifts saturation/luminance so vibrant
 * slides glow with luminous editorial richness while Artist/Song spotlight
 * slides sit in moody studio lighting. The closing [YearSlide.OUTRO] returns
 * full-circle to the signature warm Replay sunburst glow.
 */
@Composable
private fun paletteFor(year: ReplayYear, slide: YearSlide): MeshPalette {
    if (slide == YearSlide.OUTRO) return OutroSunburstPalette
    val artwork = year.clips[slide]?.thumbnailUrl ?: year.data.summary.songs.firstOrNull()?.song?.thumbnailUrl
    val base = rememberArtworkColors(artwork).rotated(slide.hue)
    val moodySpotlight = slide == YearSlide.ARTIST_REVEAL || slide == YearSlide.SONG_REVEAL
    return remember(base, moodySpotlight) {
        val hsl = FloatArray(3)
        MeshPalette(
            base.colors.mapIndexed { idx, color ->
                ColorUtils.colorToHSL(color.toArgb(), hsl)
                if (moodySpotlight) {
                    hsl[1] = hsl[1].coerceIn(0.28f, 0.62f)
                    hsl[2] = if (idx == 0) hsl[2].coerceIn(0.18f, 0.28f) else hsl[2].coerceIn(0.10f, 0.20f)
                } else {
                    hsl[1] = hsl[1].coerceIn(0.74f, 0.96f)
                    hsl[2] = when (idx % 4) {
                        0 -> hsl[2].coerceIn(0.46f, 0.56f)
                        1 -> hsl[2].coerceIn(0.40f, 0.50f)
                        2 -> hsl[2].coerceIn(0.36f, 0.46f)
                        else -> hsl[2].coerceIn(0.42f, 0.52f)
                    }
                }
                Color(ColorUtils.HSLToColor(hsl))
            },
        )
    }
}

/**
 * [slide] as it stands when its time on the story is up, everything landed:
 * the backdrop, the card and the name above it, without the buttons, the
 * progress or the share button. What the shared picture is made from.
 */
@Composable
internal fun YearCardStill(year: ReplayYear, slide: YearSlide, modifier: Modifier = Modifier) {
    val palette = paletteFor(year, slide)
    val clock = remember { SlideClock({ PAGE_MS }, reduceMotion = false, isStill = true) }
    Box(modifier.background(Color(0xFF17171A))) {
        YearBackdrop(slide, palette, animated = false, paused = true)
        androidx.compose.runtime.CompositionLocalProvider(LocalSlideClock provides clock) {
            YearSlideContent(slide, year, palette)
        }
        YearChrome(
            year = year.year,
            count = year.slides.size,
            current = year.slides.indexOf(slide),
            progress = { 1f },
            onClose = {},
            still = true,
        )
    }
}

/** Draw-phase progress pill: updates at 60/120fps with zero recompositions. */
@Composable
private fun SmoothSegment(progress: () -> Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(2.5.dp)
            .clip(RoundedCornerShape(2.dp))
            .drawBehind {
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(color = Color.White.copy(alpha = 0.28f), cornerRadius = radius)
                val w = (size.width * progress().coerceIn(0f, 1f)).coerceAtLeast(0f)
                if (w > 0f) {
                    drawRoundRect(
                        color = Color.White,
                        size = Size(w, size.height),
                        cornerRadius = radius,
                    )
                }
            },
    )
}

private fun prefs(context: Context) = context.getSharedPreferences("replay_year", Context.MODE_PRIVATE)

private fun readMuted(context: Context): Boolean =
    runCatching { prefs(context).getBoolean("muted", false) }.getOrDefault(false)

private fun writeMuted(context: Context, muted: Boolean) {
    runCatching { prefs(context).edit().putBoolean("muted", muted).apply() }
}

/** How long a card holds before moving on. About the length of a chorus. */
private const val PAGE_MS = 15_000f

/** Duration of the 6-seam accordion-stack intro choreography before transitioning into the opener. */
private const val INTRO_STACK_MS = 3_080L

/** The intro stack plays through its full 3.05s accordion wipe-up while the opening clip primes… */
private const val BUILD_MIN_MS = 3_050L

/** …and never holds longer than this before transitioning cleanly to the opener. */
private const val BUILD_MAX_MS = 3_250L

private const val LOOKUPS_AT_ONCE = 3
private const val PRIME_AFTER_MS = 650L
private const val SNAP_LEAD_MS = 250L
private const val SWIPE_PX = 120f
