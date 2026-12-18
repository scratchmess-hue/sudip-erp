package np.com.sudip.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import np.com.sudip.core.ui.SudipApp

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "SUDIP (सुदीप) — Unified 9-Sector ERP",
        state = rememberWindowState(width = 1280.dp, height = 820.dp),
    ) {
        SudipApp()
    }
}
