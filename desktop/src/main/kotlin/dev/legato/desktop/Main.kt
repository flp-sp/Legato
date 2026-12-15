package dev.legato.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.legato.desktop.ui.LegatoDesktopApp

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Legato",
        state = rememberWindowState(width = 1100.dp, height = 720.dp)
    ) {
        LegatoDesktopApp()
    }
}
