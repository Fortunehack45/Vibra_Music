package com.fortune.vibramusic.ui.replay.year

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import coil3.compose.AsyncImage
import com.fortune.vibramusic.R
import com.fortune.vibramusic.ui.haptics.Haptic
import com.fortune.vibramusic.data.model.CARD_ART_PX
import com.fortune.vibramusic.data.model.HEADER_ART_PX
import com.fortune.vibramusic.data.model.ROW_ART_PX
import com.fortune.vibramusic.ui.player.MeshPalette
import com.fortune.vibramusic.ui.replay.CHROME_HEIGHT
import com.fortune.vibramusic.ui.replay.Cover
import com.fortune.vibramusic.ui.replay.HeadlineRun
import com.fortune.vibramusic.ui.replay.ReplayRow
import com.fortune.vibramusic.ui.replay.albumRows
import com.fortune.vibramusic.ui.replay.artistRows
import com.fortune.vibramusic.ui.replay.formatDay
import com.fortune.vibramusic.ui.replay.formatHour
import com.fortune.vibramusic.ui.replay.grouped
import com.fortune.vibramusic.ui.replay.songRows
import java.time.LocalDate
import java.time.format.TextStyle as DateTextStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * One card of the year story, drawn over the backdrop the shell has already
 * laid down. Every card follows the same three beats: the line that sets it up,
 * the reveal at [YearSlide.revealAtMs] (which is when the clip's chorus lands),
 * and the detail after it.
 */
@Composable
fun YearSlideContent(
    slide: YearSlide,
    year: ReplayYear,
    palette: MeshPalette,
    onReplayAgain: () -> Unit = {},
    onDone: () -> Unit = {},
) {
    val accent = remember(palette) { accentOf(palette) }
    val confetti = remember(palette) { confettiOf(palette) }
    val stripFadeColor = remember(palette) {
        val c2 = palette.colors.getOrElse(2) { palette.colors.firstOrNull() ?: Color(0xFF18181B) }
        val c3 = palette.colors.getOrElse(3) { c2 }
        lerp(lerp(c2, c3, 0.5f), Color.Black, 0.14f)
    }
    Box(Modifier.fillMaxSize()) {
        // Full-bleed edge-to-edge atmospheric artwork layer covering 100% of the sheet
        // (under top chrome and bottom Liquid Glass pills) so every card feels full-screen.
        SlideFullBleedAtmosphere(slide, year)

        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp)
                .padding(top = CHROME_HEIGHT + 6.dp, bottom = 78.dp),
        ) {
            when (slide) {
                YearSlide.OPENER -> Opener(year, stripFadeColor)
                YearSlide.MINUTES -> Minutes(year, accent, confetti)
                YearSlide.BUSIEST_DAY -> BusiestDay(year, accent)
                YearSlide.CLOCK -> Clock(year, accent)
                YearSlide.GENRES -> Genres(year, accent)
                YearSlide.ARTIST_REVEAL -> ArtistReveal(year, accent, confetti)
                YearSlide.TOP_ARTISTS -> RankList(
                    stringResource(R.string.replay_year_top_artists),
                    year.data.summary.artistRows(5),
                    circular = true,
                    accent = accent,
                )
                YearSlide.SONG_REVEAL -> SongReveal(year, accent, confetti)
                YearSlide.TOP_SONGS -> RankList(
                    stringResource(R.string.replay_year_top_songs),
                    year.data.summary.songRows(5).drop(1),
                    circular = false,
                    accent = accent,
                )
                YearSlide.ALBUMS -> RankList(
                    stringResource(R.string.replay_year_albums),
                    year.data.summary.albumRows(5),
                    circular = false,
                    accent = accent,
                )
                YearSlide.MONTHS -> Months(year, accent)
                YearSlide.DISCOVERY -> Discovery(year, accent)
                YearSlide.SUMMARY -> Summary(year, stripFadeColor)
                YearSlide.OUTRO -> Outro(year, onReplayAgain, onDone)
            }
        }
    }
}

/**
 * Full-screen edge-to-edge editorial artwork layer behind each slide's content.
 * On ArtistReveal and SongReveal, renders full-clarity uncropped hero photography
 * feathered smoothly under a color-matched top veil for editorial story copy.
 * On all other slides, blends a rich full-bleed artwork wash seamlessly over the
 * living mesh so every single card feels completely filled top-to-bottom.
 */
@Composable
private fun SlideFullBleedAtmosphere(slide: YearSlide, year: ReplayYear) {
    if (slide == YearSlide.OPENER || slide == YearSlide.MINUTES || slide == YearSlide.DISCOVERY || slide == YearSlide.SUMMARY || slide == YearSlide.OUTRO) return
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val artUrl = remember(slide, year) {
        when (slide) {
            YearSlide.ARTIST_REVEAL, YearSlide.TOP_ARTISTS ->
                summary.artists.firstOrNull()?.artworkUrl ?: summary.songs.firstOrNull()?.song?.thumbnailUrl
            YearSlide.SONG_REVEAL, YearSlide.TOP_SONGS ->
                summary.songs.firstOrNull()?.song?.thumbnailUrl
            YearSlide.ALBUMS ->
                summary.albums.firstOrNull()?.artworkUrl ?: summary.songs.firstOrNull()?.song?.thumbnailUrl
            YearSlide.BUSIEST_DAY ->
                year.data.busiestDaySong?.thumbnailUrl ?: summary.songs.firstOrNull()?.song?.thumbnailUrl
            YearSlide.MONTHS ->
                year.data.monthTops.firstOrNull()?.song?.song?.thumbnailUrl ?: summary.songs.firstOrNull()?.song?.thumbnailUrl
            else ->
                year.clips[slide]?.thumbnailUrl ?: summary.songs.firstOrNull()?.song?.thumbnailUrl
        }
    } ?: return
    val isHeroPoster = slide == YearSlide.ARTIST_REVEAL || slide == YearSlide.SONG_REVEAL
    val targetAlpha = if (isHeroPoster) 0.90f else 0.24f

    Box(Modifier.fillMaxSize()) {
        AsyncImage(
            model = artUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val t = clock.elapsed()
                    val fadeIn = easeOutCubic(window(t, 0L, 680L))
                    alpha = targetAlpha * fadeIn
                    val driftP = if (clock.reduceMotion || clock.isStill) 0.35f else (t / 15_000f).coerceIn(0f, 1f)
                    val s = if (isHeroPoster) 1.02f + 0.08f * driftP else 1.06f + 0.09f * driftP
                    scaleX = s
                    scaleY = s
                },
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    if (isHeroPoster) {
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.68f),
                            0.30f to Color.Black.copy(alpha = 0.50f),
                            0.52f to Color.Black.copy(alpha = 0.14f),
                            0.82f to Color.Black.copy(alpha = 0.16f),
                            1.0f to Color.Black.copy(alpha = 0.56f),
                        )
                    } else {
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.30f),
                            0.45f to Color.Black.copy(alpha = 0.16f),
                            1.0f to Color.Black.copy(alpha = 0.44f),
                        )
                    },
                ),
        )
    }
}

// ── Type ────────────────────────────────────────────────────────────────────

private val Setup = TextStyle(fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp)
private val Huge = TextStyle(fontWeight = FontWeight.W900, letterSpacing = (-3).sp, color = Color.White)
private val Detail = TextStyle(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.W600, color = Color.White)

private fun huge(size: TextUnit) = Huge.copy(fontSize = size, lineHeight = size * 0.95f)

/** A line that sets a card up, arriving word by word from the top of the card. */
@Composable
private fun SetupLine(text: String, start: Long = 120) {
    KineticText(listOf(HeadlineRun(text, bold = true)), start = start, style = Setup)
}

/**
 * Stacked full-bleed edge-to-edge horizontal cinema strips that glide gently in
 * alternating horizontal parallax and dissolve softly at the bottom edge into
 * the color-matched editorial canvas beneath them (zero offscreen FBO overhead).
 */
@Composable
private fun FullBleedCinemaStrips(
    artUrls: List<String>,
    fadeIntoColor: Color,
    overlayYearText: String? = null,
    modifier: Modifier = Modifier,
) {
    val clock = LocalSlideClock.current
    val strips = remember(artUrls) {
        if (artUrls.isEmpty()) emptyList()
        else List(3) { i -> artUrls[i % artUrls.size] }
    }
    if (strips.isEmpty()) return

    Box(
        modifier = modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val sideBleed = 22.dp.roundToPx()
                val topBleed = (CHROME_HEIGHT + 16.dp).roundToPx()
                val fullW = constraints.maxWidth + sideBleed * 2
                val fullH = constraints.maxHeight + topBleed
                val placeable = measurable.measure(
                    constraints.copy(minWidth = fullW, maxWidth = fullW, minHeight = fullH, maxHeight = fullH),
                )
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(-sideBleed, -topBleed)
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            strips.forEachIndexed { idx, url ->
                val weight = if (idx == 2) 1.35f else 1f
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(weight)
                        .clipToBounds(),
                ) {
                    AsyncImage(
                        model = url,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val t = clock.elapsed()
                                val enterP = easeOutExpo(window(t, idx * 95L, 640L))
                                alpha = enterP
                                val drift = if (clock.reduceMotion || clock.isStill) 0f else (t / 15_000f).coerceIn(0f, 1f)
                                val dir = if (idx % 2 == 0) 1f else -1f
                                val panPx = 18.dp.toPx() * dir * (drift - 0.35f) + 24.dp.toPx() * dir * (1f - enterP)
                                translationX = panPx
                                val s = 1.12f + 0.04f * drift
                                scaleX = s
                                scaleY = s
                            },
                    )
                    // Subtle top chrome legibility veil on the uppermost strip
                    if (idx == 0) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color.Black.copy(alpha = 0.42f),
                                        1f to Color.Transparent,
                                    ),
                                ),
                        )
                    }
                    // Giant stacked kinetic year typography ("2026 / 2026 / 2026") on the middle cinema strip
                    if (idx == 1 && overlayYearText != null) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.14f))
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy((-14).dp),
                                modifier = Modifier.graphicsLayer {
                                    val t = clock.elapsed()
                                    val p = easeOutExpo(window(t, 220L, 620L))
                                    alpha = p
                                    val drift = if (clock.reduceMotion || clock.isStill) 0f else (t / 15_000f).coerceIn(0f, 1f)
                                    translationX = -16.dp.toPx() * drift + 20.dp.toPx() * (1f - p)
                                },
                            ) {
                                repeat(3) { rowIdx ->
                                    Text(
                                        text = overlayYearText,
                                        style = huge(50.sp).copy(
                                            fontFamily = YearDigits,
                                            letterSpacing = (-2.2).sp,
                                            lineHeight = 46.sp,
                                        ),
                                        color = Color.White.copy(alpha = if (rowIdx == 1) 1f else 0.92f),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        // Soft GPU-native bottom feather dissolving the lowest cinema strip seamlessly into the mesh backdrop
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.66f to Color.Transparent,
                        0.88f to fadeIntoColor.copy(alpha = 0.72f),
                        1.0f to fadeIntoColor,
                    ),
                ),
        )
    }
}

// ── Cards ───────────────────────────────────────────────────────────────────

@Composable
private fun ColumnScope.Opener(year: ReplayYear, stripFadeColor: Color) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val shortYear = (year.year % 100).toString().padStart(2, '0')
    val stripArt = remember(summary) {
        (summary.artists.mapNotNull { it.artworkUrl } +
            summary.albums.mapNotNull { it.artworkUrl } +
            summary.songs.mapNotNull { it.song.thumbnailUrl })
            .distinct()
            .take(4)
    }

    // Top 56%: 3 stacked full-bleed horizontal cinema strips dissolving softly into lower canvas
    FullBleedCinemaStrips(
        artUrls = stripArt,
        fadeIntoColor = stripFadeColor,
        modifier = Modifier.weight(1.22f),
    )

    // Bottom 44%: Clean centered "Welcome to your Replay'26" editorial typography
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(0.95f)
            .padding(top = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "Welcome\nto your",
            style = huge(40.sp).copy(
                lineHeight = 43.sp,
                letterSpacing = (-1.4).sp,
                fontWeight = FontWeight.W800,
            ),
            color = Color.White.copy(alpha = 0.72f),
            textAlign = TextAlign.Center,
            modifier = Modifier.editorialEnter(clock, start = 240L, duration = 640L, fromY = 20.dp, haptic = null),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Replay\u2019$shortYear",
            style = huge(52.sp).copy(
                fontFamily = YearDigits,
                letterSpacing = (-2.0).sp,
                lineHeight = 54.sp,
            ),
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .breathe(clock, 1_050L, amount = 0.015f, periodMs = 4_000f)
                .editorialEnter(clock, start = 440L, duration = 680L, fromY = 22.dp, fromScale = 0.94f, haptic = Haptic.Tap),
        )
        Spacer(Modifier.height(22.dp))
        Text(
            text = "Get Started",
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.W600, letterSpacing = (-0.1).sp),
            color = Color.White.copy(alpha = 0.76f),
            modifier = Modifier.editorialEnter(clock, start = 760L, duration = 560L, fromY = 12.dp, haptic = null),
        )
    }
}

/**
 * SF Pro's Heavy cut, for the year and giant editorial figures.
 */
private val YearDigits = FontFamily(Font(R.font.sf_pro_display_heavy, FontWeight.W900))

@Composable
private fun ColumnScope.Minutes(year: ReplayYear, accent: Color, confetti: List<Color>) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val reveal = YearSlide.MINUTES.revealAtMs
    val countFor = 1_400L
    val landed = reveal + countFor
    clock.beat(landed, Haptic.Tap)

    val minutesWord = pluralStringResource(
        R.plurals.replay_year_minutes_word,
        summary.minutes.toInt().coerceAtLeast(0),
    )

    // Top-left crisp editorial headline ("This year you listened for" / "42,773 minutes.")
    SetupLine(stringResource(R.string.replay_year_minutes_start), start = 120L)
    Spacer(Modifier.height(4.dp))
    Row(
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.editorialEnter(clock, start = 460L, duration = 540L, fromY = 18.dp),
    ) {
        CountUp(
            target = summary.minutes,
            start = 500L,
            duration = countFor,
            style = Setup.copy(fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.W800),
            format = ::grouped,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "$minutesWord.",
            style = Setup.copy(fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.W800),
            color = Color.White,
        )
    }

    Spacer(Modifier.weight(0.75f))

    // Center stage: Giant edge-to-edge pure white horizontal scrolling number ticker + subtle depth echo
    Box(
        Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val bleed = 22.dp.roundToPx()
                val fullW = constraints.maxWidth + bleed * 2
                val placeable = measurable.measure(constraints.copy(minWidth = fullW, maxWidth = fullW))
                layout(constraints.maxWidth, placeable.height) { placeable.place(-bleed, 0) }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (!clock.reduceMotion && !clock.isStill) {
            HorizontalTicker(
                text = grouped(summary.minutes),
                start = 420L,
                duration = 8_600L,
                style = huge(186.sp).copy(
                    fontFamily = YearDigits,
                    letterSpacing = (-6).sp,
                ),
                color = Color.White.copy(alpha = 0.14f),
            )
        }
        HorizontalTicker(
            text = grouped(summary.minutes),
            start = 540L,
            duration = 6_400L,
            style = huge(156.sp).copy(
                fontFamily = YearDigits,
                letterSpacing = (-5).sp,
                shadow = Shadow(Color.Black.copy(alpha = 0.14f), Offset(0f, 4f), blurRadius = 14f),
            ),
            color = Color.White,
        )
    }

    Spacer(Modifier.weight(1f))

    val days = summary.minutes / 1_440.0
    val amount = if (days >= 1) {
        stringResource(R.string.replay_year_minutes_days_value, String.format(java.util.Locale.getDefault(), "%.1f", days))
    } else {
        stringResource(R.string.replay_year_minutes_hours_value, grouped(summary.hours))
    }
    KineticText(
        listOf(
            HeadlineRun(stringResource(R.string.replay_year_minutes_days_start) + " ", bold = false),
            HeadlineRun(amount, bold = true),
            HeadlineRun(" " + stringResource(R.string.replay_year_minutes_days_end), bold = false),
        ),
        start = landed + 220L,
        style = Setup.copy(fontSize = 26.sp, lineHeight = 30.sp),
    )
}

@Composable
private fun ColumnScope.BusiestDay(year: ReplayYear, accent: Color) {
    val clock = LocalSlideClock.current
    val context = LocalContext.current
    val summary = year.data.summary
    val reveal = YearSlide.BUSIEST_DAY.revealAtMs
    val busiest = summary.busiestDay ?: return

    Text(
        text = stringResource(R.string.replay_year_busiest_start),
        style = Detail.copy(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.W600),
        color = Color.White.copy(alpha = 0.78f),
        modifier = Modifier.editorialEnter(clock, start = 120L, duration = 480L, fromY = 14.dp, haptic = null),
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = formatDay(context, busiest),
        style = huge(50.sp).copy(fontFamily = YearDigits, letterSpacing = (-1.6).sp),
        color = Color.White,
        modifier = Modifier.editorialFocusEnter(clock, start = 280L, fromScale = 0.94f),
    )
    Spacer(Modifier.height(20.dp))
    YearGrid(
        year = year,
        busiest = busiest,
        accent = Color.White,
        reveal = reveal,
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
    )
    Spacer(Modifier.height(16.dp))
    Text(
        text = stringResource(R.string.replay_year_busiest_minutes, grouped(summary.busiestDayMs / 60_000)),
        style = Detail.copy(fontSize = 20.sp, fontWeight = FontWeight.W700),
        color = Color.White,
        modifier = Modifier.editorialEnter(clock, start = reveal + 260L, fromY = 16.dp, haptic = null),
    )
    year.data.busiestDaySong?.let { song ->
        Spacer(Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .editorialEnter(clock, start = reveal + 520L, fromY = 16.dp, haptic = Haptic.Tick),
        ) {
            Cover(song.thumbnailUrl, song.title, 48.dp, RoundedCornerShape(10.dp), ROW_ART_PX, elevated = true)
            Spacer(Modifier.width(14.dp))
            Text(
                text = stringResource(R.string.replay_year_busiest_song, song.title),
                style = Detail.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.W700),
                color = Color.White.copy(alpha = 0.94f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The whole year as twelve rows of days, each lit by how much was played on
 * it, drawing in a month at a time; then the busiest day flares.
 */
@Composable
private fun YearGrid(year: ReplayYear, busiest: String, accent: Color, reveal: Long, modifier: Modifier) {
    val clock = LocalSlideClock.current
    val cells = remember(year) {
        val max = year.data.dayMs.values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
        Array(12) { m ->
            val month = java.time.YearMonth.of(year.year, m + 1)
            FloatArray(31) { d ->
                if (d >= month.lengthOfMonth()) -1f
                else (year.data.dayMs["%04d-%02d-%02d".format(java.util.Locale.ROOT, year.year, m + 1, d + 1)] ?: 0L)
                    .toFloat() / max
            }
        }
    }
    val target = remember(busiest) {
        runCatching { LocalDate.parse(busiest) }.getOrNull()?.let { it.monthValue - 1 to it.dayOfMonth - 1 }
    }
    val monthLabels = remember {
        java.time.Month.entries.map { it.getDisplayName(DateTextStyle.NARROW, java.util.Locale.getDefault()) }
    }
    Row(modifier) {
        Column(Modifier.padding(end = 8.dp)) {
            monthLabels.forEachIndexed { m, label ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .editorialEnter(clock, 180L + m * 55L, fromY = 0.dp, fromX = (-10).dp, haptic = null),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        label,
                        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.W700),
                        color = Color.White.copy(alpha = 0.68f),
                    )
                }
            }
        }
        Spacer(
            Modifier
                .weight(1f)
                .fillMaxSize()
                .drawBehind {
                    val t = clock.elapsed()
                    val rowH = size.height / 12f
                    val cell = minOf(size.width / 31f, rowH)
                    val gap = cell * 0.20f
                    val box = cell - gap
                    for (m in 0 until 12) {
                        val rowIn = easeOutCubic(window(t, 180L + m * 55L, 420))
                        if (rowIn <= 0f) continue
                        val y = m * rowH + (rowH - box) / 2f
                        for (d in 0 until 31) {
                            val v = cells[m][d]
                            if (v < 0f) continue
                            val x = d * cell
                            val lit = if (v > 0f) 0.36f + 0.64f * v else 0.13f
                            drawRoundRect(
                                color = Color.White.copy(alpha = lit * rowIn),
                                topLeft = Offset(x, y),
                                size = Size(box, box),
                                cornerRadius = CornerRadius(box * 0.32f),
                            )
                        }
                    }
                    target?.let { (m, d) ->
                        val p = window(t, reveal, 920)
                        if (p <= 0f) return@let
                        val cx = d * cell + box / 2f
                        val cy = m * rowH + rowH / 2f
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(cx - box / 2f, cy - box / 2f),
                            size = Size(box, box),
                            cornerRadius = CornerRadius(box * 0.30f),
                        )
                        val ring = if (clock.reduceMotion) 0f else easeOutCubic(p)
                        if (ring in 0.01f..0.99f) {
                            drawCircle(
                                color = Color.White.copy(alpha = 1f - ring),
                                radius = box * (1f + ring * 6f),
                                center = Offset(cx, cy),
                                style = Stroke(width = 1.75.dp.toPx()),
                            )
                        }
                    }
                },
        )
    }
}

@Composable
private fun ColumnScope.Clock(year: ReplayYear, accent: Color) {
    val clock = LocalSlideClock.current
    val context = LocalContext.current
    val summary = year.data.summary
    val reveal = YearSlide.CLOCK.revealAtMs
    val peak = summary.peakHour ?: return
    val personality = year.personality ?: return
    Text(
        text = stringResource(R.string.replay_year_clock_start),
        style = Detail.copy(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.W600),
        color = Color.White.copy(alpha = 0.76f),
        modifier = Modifier.editorialEnter(clock, start = 120L, duration = 480L, fromY = 14.dp, haptic = null),
    )
    Spacer(Modifier.weight(0.45f))
    Box(Modifier.fillMaxWidth().aspectRatio(1.15f), contentAlignment = Alignment.Center) {
        for (h in 0 until 24) clock.beat(BAR_START + h * BAR_STAGGER + BAR_GROW * 40 / 100, Haptic.Tick)
        val hours = remember(summary) {
            val max = summary.hourOfDay.maxOrNull()?.coerceAtLeast(1L) ?: 1L
            FloatArray(24) { summary.hourOfDay.getOrElse(it) { 0L }.toFloat() / max }
        }
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                val t = clock.elapsed()
                val outer = size.minDimension / 2f
                val inner = outer * 0.44f
                for (h in 0 until 24) {
                    val grow = easeOutQuint(window(t, BAR_START + h * BAR_STAGGER, BAR_GROW))
                    if (grow <= 0f) continue
                    val angle = (h / 24f) * 2f * PI.toFloat() - PI.toFloat() / 2f
                    val length = (outer - inner) * (0.14f + 0.86f * hours[h]) * grow
                    val isPeak = h == peak
                    val pulse = if (isPeak && !clock.reduceMotion && t > reveal) {
                        1f + 0.06f * sin((t - reveal) / 260f)
                    } else {
                        1f
                    }
                    val start = Offset(center.x + cos(angle) * inner, center.y + sin(angle) * inner)
                    val end = Offset(
                        center.x + cos(angle) * (inner + length * pulse),
                        center.y + sin(angle) * (inner + length * pulse),
                    )
                    drawLine(
                        color = if (isPeak && t > reveal) Color.White else Color.White.copy(alpha = 0.36f + 0.24f * hours[h]),
                        start = start,
                        end = end,
                        strokeWidth = (if (isPeak) 8.dp else 4.5.dp).toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            },
        )
        Text(
            formatHour(context, peak),
            style = huge(34.sp).copy(fontFamily = YearDigits, letterSpacing = (-1).sp),
            color = Color.White,
            modifier = Modifier.editorialFocusEnter(clock, start = reveal, fromScale = 0.90f),
        )
    }
    Spacer(Modifier.weight(0.5f))
    val (title, detail) = when (personality) {
        ListeningPersonality.NIGHT_OWL -> R.string.replay_year_night_owl to R.string.replay_year_night_owl_detail
        ListeningPersonality.EARLY_BIRD -> R.string.replay_year_early_bird to R.string.replay_year_early_bird_detail
        ListeningPersonality.GOLDEN_HOUR -> R.string.replay_year_golden_hour to R.string.replay_year_golden_hour_detail
        ListeningPersonality.DAYTIME -> R.string.replay_year_daytime to R.string.replay_year_daytime_detail
        ListeningPersonality.ALL_DAY -> R.string.replay_year_all_day to R.string.replay_year_all_day_detail
    }
    Text(
        stringResource(title),
        style = huge(46.sp).copy(fontFamily = YearDigits, letterSpacing = (-1.4).sp),
        color = Color.White,
        modifier = Modifier.editorialEnter(clock, start = reveal + 380L, fromY = 18.dp, haptic = Haptic.Tap),
    )
    Spacer(Modifier.height(8.dp))
    Text(
        stringResource(detail),
        style = Detail.copy(fontSize = 18.sp, lineHeight = 24.sp),
        color = Color.White.copy(alpha = 0.88f),
        modifier = Modifier.editorialEnter(clock, start = reveal + 620L, fromY = 14.dp, haptic = null),
    )
}

@Composable
private fun ColumnScope.Genres(year: ReplayYear, accent: Color) {
    val clock = LocalSlideClock.current
    val reveal = YearSlide.GENRES.revealAtMs
    val genres = year.data.summary.genres.take(5)
    SetupLine(stringResource(R.string.replay_year_genres_start))
    Spacer(Modifier.weight(0.5f))
    Column(Modifier.fillMaxWidth().clipToBounds()) {
        genres.forEachIndexed { index, genre ->
            // The top genre stands out; the rest share one size.
            val size = if (index == 0) 70.sp else 60.sp
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier
                    .editorialEnter(
                        clock,
                        start = 480L + index * 150L,
                        duration = 620L,
                        fromX = if (index % 2 == 0) (-56).dp else 56.dp,
                        fromY = 0.dp,
                        haptic = Haptic.Tick,
                    )
                    .then(if (index == 0) Modifier.breathe(clock, 1_100L, amount = 0.015f, periodMs = 3_800f) else Modifier),
            ) {
                Text(
                    "${index + 1}",
                    style = huge(size * 0.42f),
                    color = Color.White.copy(alpha = if (index == 0) 0.92f else 0.56f),
                    modifier = Modifier.padding(end = 10.dp, bottom = 6.dp),
                )
                // A long name ("Bollywood", "Singer-Songwriter") shrinks to the
                // width of the card rather than running off its edge.
                BasicText(
                    genre.title.replaceFirstChar { it.titlecase() },
                    style = huge(size).copy(
                        lineHeight = 0.95.em,
                        color = if (index == 0) Color.White else Color.White.copy(alpha = 0.84f),
                    ),
                    maxLines = 1,
                    softWrap = false,
                    autoSize = TextAutoSize.StepBased(minFontSize = size * 0.45f, maxFontSize = size, stepSize = 1.sp),
                )
            }
        }
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.ArtistReveal(year: ReplayYear, accent: Color, confetti: List<Color>) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val top = summary.artists.firstOrNull() ?: return
    val mins = grouped(top.ms / 60_000)
    val plays = pluralStringResource(R.plurals.replay_play_count, top.plays, grouped(top.plays.toLong()))

    // Upper editorial story block floating cleanly over the full-bleed uncropped artist photography
    Text(
        text = stringResource(R.string.replay_year_artist_start),
        style = Detail.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.W600),
        color = Color.White.copy(alpha = 0.78f),
        modifier = Modifier.editorialEnter(clock, start = 120L, duration = 500L, fromY = 14.dp, haptic = null),
    )
    Spacer(Modifier.height(10.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.editorialEnter(clock, start = 240L, duration = 600L, fromY = 18.dp, haptic = Haptic.Tap),
    ) {
        Cover(
            url = top.artworkUrl,
            fallbackText = top.title,
            size = 34.dp,
            shape = CircleShape,
            px = ROW_ART_PX,
            elevated = true,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = top.title,
            style = huge(28.sp).copy(letterSpacing = (-0.8).sp, lineHeight = 32.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Spacer(Modifier.height(10.dp))
    Text(
        text = if (summary.distinctArtists > 1) {
            "claimed the top spot out of ${grouped(summary.distinctArtists.toLong())} artists, with $mins minutes and $plays."
        } else {
            "claimed your #1 spot with $mins minutes and $plays."
        },
        style = TextStyle(
            fontSize = 20.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.W600,
            letterSpacing = (-0.3).sp,
            color = Color.White.copy(alpha = 0.92f),
        ),
        modifier = Modifier.editorialEnter(clock, start = 440L, duration = 640L, fromY = 16.dp, haptic = null),
    )

    // Leave lower ~68% completely open so the full-bleed uncropped hero artist photography shines
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.SongReveal(year: ReplayYear, accent: Color, confetti: List<Color>) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val top = summary.songs.firstOrNull() ?: return
    val song = top.song
    val playedText = pluralStringResource(R.plurals.replay_year_played_times, top.plays, grouped(top.plays.toLong()))

    // Upper editorial story block floating cleanly over the full-bleed uncropped song cover art
    Text(
        text = stringResource(R.string.replay_year_song_start),
        style = Detail.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.W600),
        color = Color.White.copy(alpha = 0.78f),
        modifier = Modifier.editorialEnter(clock, start = 120L, duration = 500L, fromY = 14.dp, haptic = null),
    )
    Spacer(Modifier.height(10.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.editorialEnter(clock, start = 240L, duration = 600L, fromY = 18.dp, haptic = Haptic.Tap),
    ) {
        Cover(
            url = song.thumbnailUrl,
            fallbackText = song.title,
            size = 34.dp,
            shape = RoundedCornerShape(6.dp),
            px = ROW_ART_PX,
            elevated = true,
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = huge(26.sp).copy(letterSpacing = (-0.8).sp, lineHeight = 30.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (song.artist.isNotBlank()) {
                Text(
                    text = song.artist,
                    style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.W600, color = Color.White.copy(alpha = 0.80f)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Text(
        text = if (summary.distinctSongs > 1) {
            "rose to #1 out of ${grouped(summary.distinctSongs.toLong())} songs — $playedText."
        } else {
            "$playedText."
        },
        style = TextStyle(
            fontSize = 20.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.W600,
            letterSpacing = (-0.3).sp,
            color = Color.White.copy(alpha = 0.92f),
        ),
        modifier = Modifier.editorialEnter(clock, start = 440L, duration = 640L, fromY = 16.dp, haptic = null),
    )

    // Leave lower ~68% completely open so the full-bleed uncropped song artwork shines
    Spacer(Modifier.weight(1f))
}

/** A borderless editorial chart of up to five floating cleanly over the full-bleed canvas. */
@Composable
private fun ColumnScope.RankList(title: String, rows: List<ReplayRow>, circular: Boolean, accent: Color) {
    val clock = LocalSlideClock.current
    val reveal = 380L
    SetupLine(title)
    Spacer(Modifier.height(20.dp))
    Column(
        Modifier.fillMaxWidth().weight(1f),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        rows.forEachIndexed { index, row ->
            val lead = index == 0
            val art = if (lead) 76.dp else 56.dp
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .editorialEnter(
                        clock,
                        start = reveal + index * 115L,
                        duration = 580L,
                        fromY = 22.dp,
                        fromX = 0.dp,
                        fromScale = 0.96f,
                        haptic = Haptic.Tick,
                    ),
            ) {
                Text(
                    "${row.rank}",
                    style = huge(if (lead) 34.sp else 24.sp).copy(fontFamily = YearDigits, letterSpacing = (-1.0).sp),
                    color = Color.White.copy(alpha = if (lead) 1f else 0.68f),
                    modifier = Modifier.width(38.dp),
                )
                Cover(
                    url = row.artworkUrl,
                    fallbackText = row.title,
                    size = art,
                    shape = if (circular) CircleShape else RoundedCornerShape(if (lead) 12.dp else 10.dp),
                    px = if (lead) CARD_ART_PX else ROW_ART_PX,
                    elevated = true,
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        row.title,
                        style = TextStyle(
                            fontSize = if (lead) 22.sp else 18.sp,
                            fontWeight = FontWeight.W800,
                            letterSpacing = (-0.4).sp,
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    row.subtitle?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            it,
                            style = TextStyle(fontSize = if (lead) 14.sp else 13.sp, fontWeight = FontWeight.W500),
                            color = Color.White.copy(alpha = 0.76f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Each month's top song floating cleanly along an edge-to-edge horizontal gallery ribbon. */
@Composable
private fun ColumnScope.Months(year: ReplayYear, accent: Color) {
    val clock = LocalSlideClock.current
    val tops = year.data.monthTops
    SetupLine(stringResource(R.string.replay_year_months))
    Spacer(Modifier.weight(0.45f))
    val card = 168.dp
    val gap = 16.dp
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(card + 92.dp)
            .layout { measurable, constraints ->
                val bleed = 22.dp.roundToPx()
                val fullW = constraints.maxWidth + bleed * 2
                val placeable = measurable.measure(constraints.copy(minWidth = fullW, maxWidth = fullW))
                layout(constraints.maxWidth, placeable.height) { placeable.place(-bleed, 0) }
            }
            .clipToBounds(),
    ) {
        val travel = ((card + gap) * tops.size + 44.dp - gap - maxWidth).coerceAtLeast(0.dp)
        val passes = (travel / (card + gap)).toInt()
        for (k in 1..passes) {
            val p = inverseOf(::easeInOutCubic, (card + gap).value * k / travel.value)
            clock.beat(RIBBON_START + (RIBBON_MS * p).toLong(), Haptic.Tick)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier
                .padding(horizontal = 22.dp)
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .graphicsLayer {
                    val p = if (clock.reduceMotion) 0f else easeInOutCubic(window(clock.elapsed(), RIBBON_START, RIBBON_MS))
                    translationX = -travel.toPx() * p
                },
        ) {
            tops.forEachIndexed { index, top ->
                Column(
                    Modifier
                        .width(card)
                        .editorialEnter(clock, 320L + index * 85L, duration = 560L, fromY = 24.dp, fromScale = 0.95f, haptic = null),
                ) {
                    Text(
                        top.month.month.getDisplayName(DateTextStyle.SHORT, java.util.Locale.getDefault()).uppercase(),
                        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.W800, letterSpacing = 0.8.sp),
                        color = Color.White.copy(alpha = 0.82f),
                    )
                    Spacer(Modifier.height(8.dp))
                    Cover(
                        top.song.song.thumbnailUrl,
                        top.song.song.title,
                        card,
                        RoundedCornerShape(10.dp),
                        CARD_ART_PX,
                        elevated = true,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        top.song.song.title,
                        style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.W800, letterSpacing = (-0.2).sp),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (top.song.song.artist.isNotBlank()) {
                        Text(
                            top.song.song.artist,
                            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.W500),
                            color = Color.White.copy(alpha = 0.74f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.Discovery(year: ReplayYear, accent: Color) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val albumTiles = remember(summary) {
        (summary.albums.mapNotNull { it.artworkUrl } + summary.songs.mapNotNull { it.song.thumbnailUrl })
            .distinct()
            .take(15)
    }
    val artistTiles = remember(summary) {
        summary.artists.mapNotNull { it.artworkUrl }.distinct().take(9)
    }
    val stats = listOf(
        summary.distinctSongs to R.plurals.replay_year_songs_word,
        summary.distinctArtists to R.plurals.replay_year_artists_word,
        summary.distinctAlbums to R.plurals.replay_year_albums_word,
    ).filter { it.first > 0 }

    val marqueeStart = 4_150L
    val marqueeDuration = 3_400L
    val statsStart = if (clock.reduceMotion || clock.isStill || albumTiles.isEmpty()) 0L else 7_150L

    val heroArtistsWord = pluralStringResource(
        R.plurals.replay_year_artists_word,
        summary.distinctArtists.coerceAtLeast(1),
    )

    Box(Modifier.fillMaxWidth().weight(1f)) {
        // Phase A & B (0..4,500ms, live only): True full-screen edge-to-edge 3x5 photo wall
        // filling 100% of the sheet top-to-bottom and left-to-right, cascading into circular
        // artist portraits before sweeping smoothly downward.
        if (!clock.reduceMotion && !clock.isStill && albumTiles.isNotEmpty()) {
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .layout { measurable, constraints ->
                        val sideBleed = 22.dp.roundToPx()
                        val topBleed = (CHROME_HEIGHT + 16.dp).roundToPx()
                        val bottomBleed = 92.dp.roundToPx()
                        val fullW = constraints.maxWidth + sideBleed * 2
                        val fullH = constraints.maxHeight + topBleed + bottomBleed
                        val placeable = measurable.measure(
                            constraints.copy(minWidth = fullW, maxWidth = fullW, minHeight = fullH, maxHeight = fullH),
                        )
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.place(-sideBleed, -topBleed)
                        }
                    }
                    .graphicsLayer {
                        val t = clock.elapsed()
                        val exit = easeOutCubic(window(t, 3_820L, 620L))
                        alpha = 1f - exit
                        translationY = 220.dp.toPx() * exit
                    },
                contentAlignment = Alignment.Center,
            ) {
                val gap = 2.dp
                val cell = (maxWidth - gap * 2) / 3f
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    for (row in 0 until 5) {
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            for (col in 0 until 3) {
                                val idx = row * 3 + col
                                val artUrl = albumTiles[idx % albumTiles.size]
                                val tileIn = 100L + idx * 65L
                                val morphStart = 2_050L + idx * 60L
                                val artistUrl = artistTiles.getOrNull(idx % artistTiles.size.coerceAtLeast(1))
                                if (idx < 9) clock.beat(tileIn + 70L, Haptic.Tick)
                                Box(Modifier.size(cell)) {
                                    // Crisp edge-to-edge sharp square album cover snaps into full-screen wall
                                    Cover(
                                        url = artUrl,
                                        fallbackText = "",
                                        size = cell,
                                        shape = RoundedCornerShape(0.dp),
                                        px = CARD_ART_PX,
                                        modifier = Modifier.graphicsLayer {
                                            val t = clock.elapsed()
                                            val pin = easeOutExpo(window(t, tileIn, 300L))
                                            val out = if (artistUrl != null && idx < 9) {
                                                easeOutCubic(window(t, morphStart, 340L))
                                            } else {
                                                0f
                                            }
                                            alpha = pin * (1f - out)
                                            val s = (0.78f + 0.22f * pin) * (1f - 0.14f * out)
                                            scaleX = s
                                            scaleY = s
                                        },
                                    )
                                    // Circular artist portrait cascades smoothly down over the photo wall
                                    if (artistUrl != null && idx < 9) {
                                        Cover(
                                            url = artistUrl,
                                            fallbackText = "",
                                            size = cell,
                                            shape = CircleShape,
                                            px = CARD_ART_PX,
                                            modifier = Modifier.graphicsLayer {
                                                val t = clock.elapsed()
                                                val pin = easeOutExpo(window(t, morphStart, 380L))
                                                alpha = pin
                                                val s = 0.62f + 0.38f * pin
                                                scaleX = s
                                                scaleY = s
                                                translationY = (-24).dp.toPx() * (1f - pin)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Phase C (4,150..7,550ms, live only): Massive edge-to-edge multi-line panoramic sweep
        if (!clock.reduceMotion && !clock.isStill && albumTiles.isNotEmpty() && summary.distinctArtists > 0) {
            Box(
                Modifier
                    .fillMaxSize()
                    .layout { measurable, constraints ->
                        val bleed = 22.dp.roundToPx()
                        val fullW = constraints.maxWidth + bleed * 2
                        val placeable = measurable.measure(constraints.copy(minWidth = fullW, maxWidth = fullW))
                        layout(constraints.maxWidth, placeable.height) { placeable.place(-bleed, 0) }
                    },
                contentAlignment = Alignment.Center,
            ) {
                PanoramicMarquee(
                    text = "And ${grouped(summary.distinctArtists.toLong())}\n$heroArtistsWord\ntotal.",
                    start = marqueeStart,
                    duration = marqueeDuration,
                    style = huge(104.sp).copy(
                        fontFamily = YearDigits,
                        lineHeight = 100.sp,
                        letterSpacing = (-3.6).sp,
                    ),
                    color = Color.White,
                )
            }
        }

        // Phase D (7,200ms+, and settled for YearCardStill): Bold stacked discovery counts
        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (clock.reduceMotion || clock.isStill) {
                        alpha = 1f
                        return@graphicsLayer
                    }
                    alpha = easeOutCubic(window(clock.elapsed(), statsStart - 240L, 460L))
                },
        ) {
            SetupLine(stringResource(R.string.replay_year_discovery_start), start = statsStart)
            Spacer(Modifier.weight(0.45f))
            stats.forEachIndexed { index, (count, word) ->
                val start = statsStart + 240L + index * 420L
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.editorialEnter(
                        clock,
                        start = start,
                        duration = 620L,
                        fromX = 72.dp,
                        fromY = 0.dp,
                        haptic = Haptic.Tap,
                    ),
                ) {
                    CountUp(
                        target = count.toLong(),
                        start = start,
                        duration = 1_050L,
                        style = huge(76.sp).copy(fontFamily = YearDigits),
                        color = Color.White,
                        format = ::grouped,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        pluralStringResource(word, count),
                        style = huge(30.sp).copy(letterSpacing = (-0.5).sp),
                        color = Color.White.copy(alpha = if (index == 0) 0.96f else 0.78f),
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun ColumnScope.Summary(year: ReplayYear, stripFadeColor: Color) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val topArtist = summary.artists.firstOrNull()
    val topAlbum = summary.albums.firstOrNull()
    val topSong = summary.songs.firstOrNull()
    val stripArt = remember(summary) {
        listOfNotNull(
            summary.artists.getOrNull(1)?.artworkUrl ?: topSong?.song?.thumbnailUrl,
            topAlbum?.artworkUrl ?: topSong?.song?.thumbnailUrl,
            topArtist?.artworkUrl ?: topSong?.song?.thumbnailUrl,
        ).ifEmpty {
            summary.songs.mapNotNull { it.song.thumbnailUrl }.distinct().take(3)
        }
    }

    // Top 48%: 3 stacked full-bleed cinema strips with giant kinetic "2026 / 2026 / 2026" middle band
    FullBleedCinemaStrips(
        artUrls = stripArt,
        fadeIntoColor = stripFadeColor,
        overlayYearText = year.year.toString(),
        modifier = Modifier.weight(1.05f),
    )

    // Bottom 52%: Clean "Your 2026" heading + Top Artist, Top Album, Top Song hero rows
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1.12f)
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        Text(
            text = stringResource(R.string.replay_year_summary_title, year.year.toString()),
            style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.W800, letterSpacing = (-0.3).sp),
            color = Color.White,
            modifier = Modifier.editorialEnter(clock, start = 240L, duration = 560L, fromY = 14.dp, haptic = null),
        )
        topArtist?.let { artist ->
            SummaryHeroRow(
                category = "Top Artist",
                title = artist.title,
                subtitle = null,
                artworkUrl = artist.artworkUrl,
                circular = true,
                start = 380L,
            )
        }
        topAlbum?.let { album ->
            SummaryHeroRow(
                category = "Top Album",
                title = album.title,
                subtitle = album.subtitle?.takeIf { it.isNotBlank() },
                artworkUrl = album.artworkUrl,
                circular = false,
                start = 520L,
            )
        }
        topSong?.let { ranked ->
            SummaryHeroRow(
                category = "Top Song",
                title = ranked.song.title,
                subtitle = ranked.song.artist.takeIf { it.isNotBlank() },
                artworkUrl = ranked.song.thumbnailUrl,
                circular = false,
                start = 660L,
            )
        }
    }
}

@Composable
private fun SummaryHeroRow(
    category: String,
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    circular: Boolean,
    start: Long,
) {
    val clock = LocalSlideClock.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .editorialEnter(clock, start = start, duration = 600L, fromY = 18.dp, haptic = Haptic.Tick),
    ) {
        Cover(
            url = artworkUrl,
            fallbackText = title,
            size = 56.dp,
            shape = if (circular) CircleShape else RoundedCornerShape(10.dp),
            px = ROW_ART_PX,
            elevated = true,
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = category,
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.W600),
                color = Color.White.copy(alpha = 0.68f),
                maxLines = 1,
            )
            Text(
                text = title,
                style = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.W800, letterSpacing = (-0.3).sp),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.W500),
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Closing editorial card: gently drifting artwork memories around a radiant
 * sunburst glow, centered Vibra Music emblem, smooth odometer year-roll from
 * the current year into next year ("See you in 2027"), and clean Watch Again /
 * Done controls.
 */
@Composable
private fun ColumnScope.Outro(
    year: ReplayYear,
    onReplayAgain: () -> Unit,
    onDone: () -> Unit,
) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val memories = remember(summary) {
        (summary.artists.mapNotNull { it.artworkUrl } +
            summary.albums.mapNotNull { it.artworkUrl } +
            summary.songs.mapNotNull { it.song.thumbnailUrl })
            .distinct()
            .take(4)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
        contentAlignment = Alignment.Center,
    ) {
        // Subtle floating memory thumbnails drifting gently around the periphery
        if (memories.isNotEmpty()) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val spots = listOf(
                    Triple(0.06f, 0.08f, 64.dp),
                    Triple(0.76f, 0.05f, 58.dp),
                    Triple(0.04f, 0.68f, 54.dp),
                    Triple(0.78f, 0.64f, 68.dp),
                )
                memories.forEachIndexed { idx, url ->
                    val (fx, fy, sz) = spots[idx % spots.size]
                    val circular = idx % 2 == 0
                    Cover(
                        url = url,
                        fallbackText = "",
                        size = sz,
                        shape = if (circular) CircleShape else RoundedCornerShape(14.dp),
                        px = ROW_ART_PX,
                        elevated = true,
                        modifier = Modifier
                            .offset(x = maxWidth * fx, y = maxHeight * fy)
                            .ambientFloat(
                                clock = clock,
                                start = 200L + idx * 120L,
                                amplitudeX = 6.dp,
                                amplitudeY = 8.dp,
                                periodMs = 6_200f + idx * 700f,
                                phaseOffset = idx * 1.6f,
                            )
                            .graphicsLayer {
                                val p = easeOutExpo(window(clock.elapsed(), 180L + idx * 110L, 760L))
                                alpha = p * 0.42f
                                val s = 0.84f + 0.16f * p
                                scaleX = s
                                scaleY = s
                            },
                    )
                }
            }
        }

        // Centered editorial finale typography + Watch Again / Done actions
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(72.dp)
                    .drawBehind {
                        val p = easeOutCubic(window(clock.elapsed(), 100L, 800L))
                        if (p > 0f) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0f to Color.White.copy(alpha = 0.28f * p),
                                    0.6f to Color.White.copy(alpha = 0.08f * p),
                                    1f to Color.Transparent,
                                ),
                                radius = size.minDimension * 0.95f,
                            )
                        }
                    },
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_logo),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .size(38.dp)
                        .breathe(clock, 1_100L, amount = 0.025f, periodMs = 3_600f)
                        .editorialFocusEnter(clock, start = 120L, duration = 640L, fromScale = 0.84f, haptic = null),
                )
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = "That\u2019s a wrap on ${year.year}.",
                style = TextStyle(
                    fontSize = 19.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.W600,
                    letterSpacing = (-0.2).sp,
                ),
                color = Color.White.copy(alpha = 0.82f),
                textAlign = TextAlign.Center,
                modifier = Modifier.editorialEnter(clock, start = 280L, duration = 560L, fromY = 16.dp, haptic = null),
            )

            Spacer(Modifier.height(10.dp))

            Text(
                text = "See you in",
                style = huge(40.sp).copy(
                    lineHeight = 44.sp,
                    letterSpacing = (-1.2).sp,
                    fontWeight = FontWeight.W800,
                ),
                color = Color.White.copy(alpha = 0.84f),
                textAlign = TextAlign.Center,
                modifier = Modifier.editorialEnter(clock, start = 460L, duration = 620L, fromY = 18.dp, haptic = null),
            )

            Spacer(Modifier.height(2.dp))

            YearRollDigits(
                fromYear = year.year,
                toYear = year.year + 1,
                enterStart = 580L,
                rollStart = 1_050L,
                rollDuration = 880L,
            )

            Spacer(Modifier.height(14.dp))

            Text(
                text = "Keep listening on Vibra Music.",
                style = TextStyle(
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.W500,
                    letterSpacing = (-0.1).sp,
                ),
                color = Color.White.copy(alpha = 0.78f),
                textAlign = TextAlign.Center,
                modifier = Modifier.editorialEnter(clock, start = 1_650L, duration = 580L, fromY = 12.dp, haptic = null),
            )

            if (!clock.isStill) {
                Spacer(Modifier.height(34.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .editorialEnter(clock, start = 1_900L, duration = 600L, fromY = 16.dp, fromScale = 0.94f, haptic = null)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable(onClick = onReplayAgain)
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Replay,
                        contentDescription = null,
                        tint = Color(0xFF141418),
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Watch Again",
                        style = TextStyle(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.W700,
                            letterSpacing = (-0.2).sp,
                        ),
                        color = Color(0xFF141418),
                    )
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    text = "Done",
                    style = TextStyle(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.W600,
                        letterSpacing = (-0.1).sp,
                    ),
                    color = Color.White.copy(alpha = 0.84f),
                    modifier = Modifier
                        .editorialEnter(clock, start = 2_060L, duration = 560L, fromY = 12.dp, haptic = null)
                        .clip(CircleShape)
                        .clickable(onClick = onDone)
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/**
 * Smooth vertical odometer roll from [fromYear] to [toYear] (e.g. `2026` -> `2027`):
 * leading unchanged digits stay rock-steady while only the changing digit(s) glide
 * cleanly upward inside a clipped slot with quintic deceleration.
 */
@Composable
private fun YearRollDigits(
    fromYear: Int,
    toYear: Int,
    enterStart: Long,
    rollStart: Long,
    rollDuration: Long,
) {
    val clock = LocalSlideClock.current
    val fromStr = fromYear.toString()
    val toStr = toYear.toString()
    val digitStyle = huge(78.sp).copy(
        fontFamily = YearDigits,
        lineHeight = 82.sp,
        letterSpacing = (-2.6).sp,
        shadow = Shadow(Color.Black.copy(alpha = 0.16f), Offset(0f, 4f), blurRadius = 16f),
    )

    clock.beat(rollStart + rollDuration * 55 / 100, Haptic.Tap)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .breathe(clock, rollStart + rollDuration + 180L, amount = 0.015f, periodMs = 4_000f)
            .editorialEnter(clock, start = enterStart, duration = 640L, fromY = 20.dp, fromScale = 0.94f, haptic = null),
    ) {
        val len = maxOf(fromStr.length, toStr.length)
        for (i in 0 until len) {
            val oldChar = fromStr.getOrNull(i)?.toString() ?: ""
            val newChar = toStr.getOrNull(i)?.toString() ?: ""
            if (oldChar == newChar || clock.reduceMotion || clock.isStill) {
                Text(
                    text = newChar,
                    style = digitStyle,
                    color = Color.White,
                    maxLines = 1,
                )
            } else {
                val stagger = (len - 1 - i) * 70L
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.clipToBounds(),
                ) {
                    // Invisible measurer keeps width rock-steady during the roll
                    Text(
                        text = newChar,
                        style = digitStyle,
                        color = Color.Transparent,
                        maxLines = 1,
                    )
                    Text(
                        text = oldChar,
                        style = digitStyle,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.graphicsLayer {
                            val p = easeOutQuint(window(clock.elapsed(), rollStart + stagger, rollDuration))
                            translationY = -size.height * p
                            alpha = (1f - p * 1.35f).coerceIn(0f, 1f)
                        },
                    )
                    Text(
                        text = newChar,
                        style = digitStyle,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.graphicsLayer {
                            val p = easeOutQuint(window(clock.elapsed(), rollStart + stagger, rollDuration))
                            translationY = size.height * (1f - p)
                            alpha = (p * 1.5f).coerceIn(0f, 1f)
                        },
                    )
                }
            }
        }
    }
}

// ── Colour ──────────────────────────────────────────────────────────────────

/**
 * The card's highlight: the most colourful of its four mesh colours, lifted
 * until it reads against the darkened backdrop. Sampled from the card's own
 * palette so every card's accent belongs to its backdrop.
 */
internal fun accentOf(palette: MeshPalette): Color {
    val hsl = FloatArray(3)
    val best = palette.colors.maxByOrNull { color ->
        ColorUtils.colorToHSL(color.toArgb(), hsl)
        hsl[1] * (1f - kotlin.math.abs(hsl[2] - 0.5f))
    } ?: return Color.White
    ColorUtils.colorToHSL(best.toArgb(), hsl)
    hsl[1] = hsl[1].coerceAtLeast(0.55f)
    hsl[2] = 0.72f
    return Color(ColorUtils.HSLToColor(hsl))
}

private fun confettiOf(palette: MeshPalette): List<Color> {
    val hsl = FloatArray(3)
    return palette.colors.map { color ->
        ColorUtils.colorToHSL(color.toArgb(), hsl)
        hsl[1] = hsl[1].coerceAtLeast(0.6f)
        hsl[2] = 0.68f
        Color(ColorUtils.HSLToColor(hsl))
    } + Color.White
}

// ── Timings shared by an animation and its haptics ──────────────────────────

private const val BAR_START = 150L
private const val BAR_STAGGER = 45L
private const val BAR_GROW = 520L
private const val TYPE_DELAY = 250L
private const val TYPE_MS = 38L
private const val TYPED_FELT = 40
private const val RIBBON_START = 1_500L
private const val RIBBON_MS = 9_000L

/** Where a rising [curve] over 0..1 reaches [y], by halving. */
private fun inverseOf(curve: (Float) -> Float, y: Float): Float {
    var lo = 0f
    var hi = 1f
    repeat(24) {
        val mid = (lo + hi) / 2f
        if (curve(mid) < y) lo = mid else hi = mid
    }
    return (lo + hi) / 2f
}
