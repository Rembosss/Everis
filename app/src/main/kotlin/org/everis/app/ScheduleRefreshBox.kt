package org.everis.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.animation.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import android.os.SystemClock
import kotlin.math.abs
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScheduleRefreshBox(diary: DiaryViewModel, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val pull = rememberPullToRefreshState()
    val active = LocalScreenActive.current
    val message = LocalAppMessage.current
    val haptics = LocalEverisHaptics.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.LaunchedEffect(diary, active, owner) {
        if (active) owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            diary.pullMessages.collect {
                // The result is felt as well as shown: a confirmation, or a distinct rejection.
                if (it == R.string.schedule_refresh_failed) haptics?.reject() else haptics?.confirm()
                message(it)
            }
        }
    }
    // One light click when the pull reaches the refresh threshold, again only after backing off.
    androidx.compose.runtime.LaunchedEffect(pull, active) {
        if (active) androidx.compose.runtime.snapshotFlow { pull.distanceFraction >= 1f }
            .distinctUntilChanged().collect { reached -> if (reached) haptics?.select() }
    }
    // A pager fling or a nested scroll settling at the top is not a manual refresh.
    val gesture = remember { longArrayOf(0L) }
    val label = stringResource(R.string.refresh)
    val input = modifier.clipToBounds().pointerInput(active) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            gesture[0] = 0L
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                val delta = pointer.position - down.position
                gesture[0] = if (event.changes.size == 1 && delta.y > 64.dp.toPx() && delta.y > abs(delta.x))
                    SystemClock.uptimeMillis() else 0L
            } while (pointer.pressed)
        }
    }.semantics { customActions = listOf(CustomAccessibilityAction(label) {
        if (active) diary.refreshFromGesture()
        active
    }) }
    // The pull indicator belongs to the finger only. After release the content springs back at
    // once, so lists can scroll and days can be swiped without a fixed spinner over the cards;
    // an ongoing refresh is a thin line along the top edge of the list area instead.
    PullToRefreshBox(isRefreshing = false, onRefresh = {
        val pulledAt = gesture[0]
        gesture[0] = 0
        if (active && pulledAt != 0L && SystemClock.uptimeMillis() - pulledAt < 750) diary.refreshFromGesture()
    }, state = pull, modifier = input, indicator = {
        PullToRefreshDefaults.Indicator(state = pull, isRefreshing = false, modifier = Modifier.align(Alignment.TopCenter))
    }) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            translationY = 80.dp.toPx() * pull.distanceFraction.coerceIn(0f, 2f)
        }, content = content)
        val motion = MaterialTheme.motionScheme
        AnimatedVisibility(diary.pullRefreshing, Modifier.align(Alignment.TopCenter).fillMaxWidth(),
            enter = fadeIn(motion.defaultEffectsSpec()) + expandHorizontally(motion.defaultSpatialSpec(), Alignment.CenterHorizontally),
            exit = fadeOut(motion.defaultEffectsSpec())) {
            LinearProgressIndicator(Modifier.padding(horizontal = 28.dp, vertical = 4.dp).fillMaxWidth().height(4.dp).clip(CircleShape),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
        }
    }
}
