package org.everis.app

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private val navigationItems = listOf(R.string.home to R.drawable.ic_home, R.string.disciplines to R.drawable.ic_disciplines,
    R.string.timetable to R.drawable.ic_calendar_agenda, R.string.settings to R.drawable.ic_settings)
private val ClassicHeight = 80.dp
private const val FloatingMaxWidth = 340

private fun mix(start: Float, stop: Float, fraction: Float) = start + (stop - start) * fraction
private fun smooth(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

/**
 * One container for both navigation styles. Switching the style simply squeezes the bar into the
 * capsule or stretches it back: width, height, corner radius and bottom gap follow one critically
 * damped spring, with no overshoot, and the contents crossfade. Only the target style receives
 * touches and accessibility focus during the morph.
 */
@Composable
fun AppNavigation(floating: Boolean, selected: Int, onSelect: (Int) -> Unit, onSectionRoot: (Int) -> Unit, modifier: Modifier = Modifier) {
    val efficient = LocalPerformanceMode.current
    val progress = remember { Animatable(if (floating) 1f else 0f) }
    LaunchedEffect(floating, efficient) {
        val target = if (floating) 1f else 0f
        if (efficient || !ValueAnimator.areAnimatorsEnabled()) progress.snapTo(target)
        else progress.animateTo(target, spring(dampingRatio = 1f, stiffness = 320f, visibilityThreshold = .0005f))
    }
    val showClassic by remember { derivedStateOf { progress.value < .999f } }
    val showFloating by remember { derivedStateOf { progress.value > .001f } }
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val insets = WindowInsets.navigationBars
    val bottomInset = insets.getBottom(density)
    val sideInsets = insets.getLeft(density, direction) + insets.getRight(density, direction)
    val classicColor = NavigationBarDefaults.containerColor
    val floatingColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val labels = navigationItems.map { stringResource(it.first) }
    val measurer = rememberTextMeasurer(cacheSize = 16)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val fullWidth = constraints.maxWidth
        val floatingWidthDp = minOf(FloatingMaxWidth.dp, with(density) { (fullWidth - sideInsets).toDp() } - 32.dp).coerceAtLeast(160.dp)
        // Same label fitting as before: regular, compact, or icons only.
        val cell = floatingWidthDp / navigationItems.size
        val available = with(density) { (cell - 8.dp).roundToPx() }
        val regularStyle = MaterialTheme.typography.labelSmall
        val compactStyle = regularStyle.copy(fontSize = 10.sp, lineHeight = 14.sp)
        val regularSizes = labels.map { measurer.measure(it, style = regularStyle, softWrap = false).size }
        val compactSizes = labels.map { measurer.measure(it, style = compactStyle, softWrap = false).size }
        val regularFits = regularSizes.all { it.width <= available }
        val showLabels = regularFits || compactSizes.all { it.width <= available }
        val textHeight = with(density) { (if (regularFits) regularSizes else compactSizes).maxOf { it.height }.toDp() }
        val dockHeight = if (showLabels) maxOf(58.dp, 24.dp + textHeight + 12.dp) else 58.dp
        val floatingWidth = with(density) { floatingWidthDp.toPx() }
        val floatingHeight = with(density) { dockHeight.toPx() }
        val classicHeight = with(density) { ClassicHeight.toPx() } + bottomInset
        val gap = with(density) { 8.dp.toPx() }
        Box(Modifier.fillMaxWidth()
            .layout { measurable, outer ->
                val p = progress.value
                val width = mix(fullWidth.toFloat(), floatingWidth, p).coerceIn(1f, fullWidth.toFloat())
                val height = mix(classicHeight, floatingHeight, p).coerceAtLeast(1f)
                val below = mix(0f, bottomInset + gap, p).coerceAtLeast(0f)
                val above = mix(0f, gap, p).coerceAtLeast(0f)
                val total = (height + below + above).roundToInt()
                val placeable = measurable.measure(Constraints.fixed(width.roundToInt(), height.roundToInt()))
                layout(outer.maxWidth, total) { placeable.place((outer.maxWidth - placeable.width) / 2, total - below.roundToInt() - placeable.height) }
            }
            .graphicsLayer {
                val p = progress.value
                val clamped = p.coerceIn(0f, 1f)
                shape = RoundedCornerShape(mix(0f, size.height / 2f, clamped).coerceAtMost(size.height / 2f))
                clip = true
                shadowElevation = 3.dp.toPx() * clamped
            }
            .drawBehind { drawRect(lerp(classicColor, floatingColor, progress.value.coerceIn(0f, 1f))) }) {
            if (showClassic) Box(Modifier.fillMaxWidth().height(ClassicHeight).align(Alignment.TopCenter)
                .then(if (floating) Modifier.clearAndSetSemantics { } else Modifier)
                .graphicsLayer { swapLayer(this, 1f - smooth(0f, .55f, progress.value)) }) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    ClassicItems(selected, onSelect, onSectionRoot, labels, interactive = !floating)
                }
            }
            if (showFloating) Box(Modifier.fillMaxWidth().height(dockHeight).align(Alignment.Center)
                .then(if (!floating) Modifier.clearAndSetSemantics { } else Modifier)
                .graphicsLayer { swapLayer(this, smooth(.45f, 1f, progress.value)) }) {
                FloatingItems(selected, onSelect, onSectionRoot, labels, dockHeight, showLabels,
                    if (regularFits) regularStyle else compactStyle, interactive = floating)
            }
        }
    }
}

private fun swapLayer(layer: androidx.compose.ui.graphics.GraphicsLayerScope, visibility: Float) = with(layer) {
    alpha = visibility
}

/** A transparent row; one full-height capsule follows taps and optional horizontal scrubbing. */
@Composable
private fun FloatingItems(selected: Int, onSelect: (Int) -> Unit, onSectionRoot: (Int) -> Unit, labels: List<String>,
    dockHeight: Dp, showLabels: Boolean, labelStyle: TextStyle, interactive: Boolean) {
    val efficient = LocalPerformanceMode.current
    val density = LocalDensity.current
    val haptics = LocalEverisHaptics.current
    var scrubPosition by remember { mutableStateOf<Float?>(null) }
    var lastTick by remember { mutableIntStateOf(selected) }
    val latestSelection by rememberUpdatedState(onSelect)
    val rootAction = stringResource(R.string.section_root_action)
    val position by animateFloatAsState(scrubPosition ?: selected.toFloat(),
        if (efficient) tween(130) else spring(dampingRatio = 1f, stiffness = if (scrubPosition != null) 1000f else 480f, visibilityThreshold = .001f), label = "dock capsule")
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth / navigationItems.size
        val cellPixels = with(density) { width.toPx() }
        // Translate the entire state layer instead of relaying out or crossfading two pills.
        Surface(Modifier.width(width).height(dockHeight).graphicsLayer { translationX = cellPixels * position },
            shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {}
        Row(Modifier.fillMaxWidth().height(dockHeight).selectableGroup().then(if (!interactive) Modifier else Modifier.pointerInput(cellPixels) {
            detectHorizontalDragGestures(
                onDragStart = { point -> scrubPosition = (point.x / cellPixels - .5f).coerceIn(0f, 3f); lastTick = scrubPosition!!.roundToInt() },
                onHorizontalDrag = { change, _ ->
                    change.consume()
                    val next = (change.position.x / cellPixels - .5f).coerceIn(0f, 3f)
                    scrubPosition = next
                    val tick = next.roundToInt()
                    if (tick != lastTick) { haptics?.tick(); lastTick = tick }
                },
                onDragEnd = { val index = scrubPosition?.roundToInt(); scrubPosition = null; if (index != null) latestSelection(index) },
                onDragCancel = { scrubPosition = null })
        })) {
            navigationItems.forEachIndexed { index, (title, icon) ->
                val source = remember { MutableInteractionSource() }
                val selectedFraction by animateFloatAsState(if (selected == index) 1f else 0f,
                    MaterialTheme.motionScheme.fastEffectsSpec(), label = "dock selection")
                val color = lerp(MaterialTheme.colorScheme.onSurfaceVariant,
                    MaterialTheme.colorScheme.onSecondaryContainer, selectedFraction)
                Column(Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                    .semantics { this.selected = selected == index }
                    .then(if (!interactive) Modifier else Modifier.combinedClickable(role = Role.Tab, interactionSource = source, indication = null,
                        hapticFeedbackEnabled = false, onClick = { latestSelection(index) },
                        onLongClickLabel = if (selected == index) rootAction else null,
                        onLongClick = if (selected == index) ({ onSectionRoot(index) }) else null)),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(painterResource(icon), stringResource(title), Modifier.size(22.dp).pressFeedback(source), tint = color)
                    if (showLabels)
                        Text(labels[index], Modifier.padding(start = 4.dp, end = 4.dp, top = 2.dp), style = labelStyle,
                            color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Traditional Material navigation retains the same section-root action. */
@Composable
private fun ClassicItems(selected: Int, onSelect: (Int) -> Unit, onSectionRoot: (Int) -> Unit, labels: List<String>, interactive: Boolean) {
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val rootAction = stringResource(R.string.section_root_action)
    BoxWithConstraints(Modifier.fillMaxWidth().height(ClassicHeight)
        .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))) {
        val cell = maxWidth / navigationItems.size
        val available = with(LocalDensity.current) { (cell - 8.dp).roundToPx() }
        val regular = MaterialTheme.typography.labelSmall
        val compact = regular.copy(fontSize = 10.sp, lineHeight = 14.sp)
        val regularFits = labels.all { measurer.measure(it, style = regular, softWrap = false).size.width <= available }
        val showLabels = regularFits || labels.all { measurer.measure(it, style = compact, softWrap = false).size.width <= available }
        Row(Modifier.fillMaxSize().selectableGroup()) {
            navigationItems.forEachIndexed { index, (_, icon) ->
                val source = remember { MutableInteractionSource() }
                val active = selected == index
                val selectedFraction by animateFloatAsState(if (active) 1f else 0f,
                    MaterialTheme.motionScheme.fastEffectsSpec(), label = "classic navigation selection")
                val tint = lerp(MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.onSecondaryContainer, selectedFraction)
                val fill = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = selectedFraction)
                Column(Modifier.weight(1f).fillMaxHeight().semantics { this.selected = active }
                    .then(if (!interactive) Modifier else Modifier.combinedClickable(role = Role.Tab, interactionSource = source, indication = null,
                        hapticFeedbackEnabled = false, onClick = { onSelect(index) }, onLongClickLabel = if (active) rootAction else null,
                        onLongClick = if (active) ({ onSectionRoot(index) }) else null)),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Surface(Modifier.size(width = minOf(64.dp, cell - 8.dp), height = 32.dp), shape = CircleShape, color = fill) {
                        Box(contentAlignment = Alignment.Center) { Icon(painterResource(icon), labels[index], Modifier.size(24.dp).pressFeedback(source), tint = tint) }
                    }
                    if (showLabels)
                        Text(labels[index], Modifier.padding(top = 4.dp), style = if (regularFits) regular else compact, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
