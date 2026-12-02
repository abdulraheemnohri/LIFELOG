package app.lifelog

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "LIFELOG — Private Journal") {
        LifelogApp()
    }
}
