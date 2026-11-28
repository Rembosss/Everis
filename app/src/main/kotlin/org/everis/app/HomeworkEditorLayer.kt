package org.everis.app

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.asComposeRenderEffect
import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp

private const val EDITOR_FADE_START = .38f

internal fun dayOpacity(progress: Float) = (1f - progress / EDITOR_FADE_START).coerceIn(0f, 1f)
internal fun editorOpacity(progress: Float) = ((progress - EDITOR_FADE_START) / (1f - EDITOR_FADE_START)).coerceIn(0f, 1f)

@Composable
internal fun HomeworkEditorLayer(visible: Boolean, background: @Composable BoxScope.() -> Unit, content: @Composable () -> Unit) {
    val transition = updateTransition(visible, label = "homework editor")
    val efficient = LocalPerformanceMode.current
    val progress by transition.animateFloat(transitionSpec = { tween(if (efficient) 140 else 410) },
        label = "editor reveal") { if (it) 1f else 0f }
    val blurPx = with(LocalDensity.current) { 7.dp.toPx() }
    val travel = with(LocalDensity.current) { (if (efficient) 0.dp else 22.dp).toPx() }
    Box(Modifier.fillMaxSize()) {
        // Keep the same day and scroll position; never paint overlapping text from both screens.
        Box(Modifier.matchParentSize().graphicsLayer { alpha = dayOpacity(progress)
            val radius = (1f - alpha) * blurPx
            renderEffect = if (!efficient && alpha > 0f && radius > .1f)
                RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP).asComposeRenderEffect() else null
        }
            .then(if (visible) Modifier.clearAndSetSemantics {} else Modifier), content = background)
        if (transition.currentState || transition.targetState || transition.isRunning) {
            Box(Modifier.matchParentSize().graphicsLayer {
                val opacity = editorOpacity(progress)
                alpha = opacity
                translationY = travel * (1f - opacity)
                val radius = blurPx * (1f - opacity)
                renderEffect = if (!efficient && opacity > 0f && radius > .1f)
                    RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP).asComposeRenderEffect() else null
            }) { content() }
        }
    }
}
