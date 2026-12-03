package com.fortune.vibramusic.ui.replay.year

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

private val SheetEnterEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val SheetExitEase = CubicBezierEasing(0.32f, 0f, 0.67f, 0f)

/**
 * The year story and its share sheet, as the app mounts them over everything.
 *
 * Presents the Replay story as a full-screen modal sheet that slides smoothly
 * up from the bottom over a dimmed backdrop and slides cleanly back down when
 * closed or swiped away. Back unwinds the share sheet first, then the story.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplayYearHost(year: ReplayYear?, open: Boolean, onClose: () -> Unit) {
    var sharing by rememberSaveable { mutableStateOf<YearSlide?>(null) }
    year ?: return

    BackHandler(enabled = open && sharing == null, onBack = onClose)
    BackHandler(enabled = sharing != null) { sharing = null }

    // Subtle dimmed backdrop behind the rising/falling modal Replay sheet
    AnimatedVisibility(
        visible = open,
        enter = fadeIn(tween(340, easing = SheetEnterEase)),
        exit = fadeOut(tween(340, easing = SheetExitEase)),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.38f)),
        )
    }

    // Full-screen Replay modal sheet with silky slide-up open & slide-down close
    AnimatedVisibility(
        visible = open,
        enter = slideInVertically(
            animationSpec = tween(520, easing = SheetEnterEase),
            initialOffsetY = { it },
        ),
        exit = slideOutVertically(
            animationSpec = tween(400, easing = SheetExitEase),
            targetOffsetY = { it },
        ),
    ) {
        ReplayYearStories(
            year = year,
            onClose = onClose,
            onShare = { slide -> sharing = slide },
            paused = sharing != null || !open,
        )
    }

    // Its own sheet: a card of the year story is shared as that card, as it
    // stood when it finished, not as one of the ordinary Replay's posters.
    sharing?.let { slide ->
        ModalBottomSheet(
            onDismissRequest = { sharing = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            ReplayYearShareSheet(year = year, slide = slide, onDismiss = { sharing = null })
        }
    }
}
