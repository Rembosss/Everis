package org.everis.app

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Observe the insets of the editor's own window, including when hosted in a Dialog. */
@Composable
internal fun rememberImeDismiss(onDismiss: () -> Unit): () -> Unit {
    val insets = WindowInsets.ime
    val density = LocalDensity.current
    val view = LocalView.current
    fun imeVisible() = insets.getBottom(density) > 0 ||
        ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    var pending by remember { mutableStateOf(false) }
    return {
        if (!pending) {
            if (!imeVisible()) dismiss()
            else {
                pending = true
                keyboard?.hide()
                focus.clearFocus(force = true)
                scope.launch {
                    // Some IMEs never dispatch their final inset.
                    withTimeoutOrNull(700) { while (imeVisible()) withFrameNanos { } }
                    pending = false
                    dismiss()
                }
            }
        }
    }
}
