package com.example.pokemonalertsv2.ui.components

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.example.pokemonalertsv2.ui.theme.LocalAppDarkTheme

/**
 * A dialog that is a whole screen, drawn behind the system bars like the screens under it.
 * [content] keeps clear of the bars itself.
 */
@Composable
internal fun FullScreenDialog(onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val view = LocalView.current
        val dark = LocalAppDarkTheme.current
        SideEffect {
            // A dialog has its own window, whose bar icons do not follow the app's theme.
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).run {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
        Surface(modifier.fillMaxSize(), content = content)
    }
}
