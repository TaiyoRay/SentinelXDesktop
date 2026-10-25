package com.nikhil.sentinelx.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.rememberWindowState
import com.nikhil.sentinelx.desktop.ui.AppShell
import com.nikhil.sentinelx.desktop.ui.AppState
import com.nikhil.sentinelx.desktop.ui.UnlockScreen
import com.nikhil.sentinelx.desktop.ui.components.BridgeDialogs
import com.nikhil.sentinelx.desktop.ui.theme.*

fun main() {
    // An uncaught exception on the AWT event thread otherwise tears the window down
    // and takes any unsaved edit with it — which is how a FocusRequester timing bug
    // in the command palette killed the whole app. Every mutation is persisted
    // immediately, so surviving in a degraded state is strictly better than exiting.
    //
    // Deliberately logs rather than swallowing silently: a crash that leaves no
    // trace is worse to diagnose than one that closes the window.
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        System.err.println("Uncaught exception on ${thread.name}:")
        error.printStackTrace()
    }
    runApp()
}

private fun runApp() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "SentinelX",
        // Window icon: taskbar, Alt-Tab and the window manager's title bar. The
        // packaged installer sets its own icon, but `./gradlew run` and any plain
        // `java -jar` launch would otherwise show the generic Java coffee cup.
        icon = painterResource("app-icon.png"),
        state = rememberWindowState(width = 1180.dp, height = 760.dp)
    ) {
        val state = remember { AppState() }

        MaterialTheme(
            typography = ObsidianTypography,
            colorScheme = darkColorScheme(
                primary = GoldTarnished,
                secondary = CyanGlow,
                background = BackgroundDeep,
                surface = SurfaceStone,
                onPrimary = BackgroundVoid,
                onBackground = TextParchment,
                onSurface = TextParchment,
                error = ExpenseRed
            )
        ) {
            Box(Modifier.fillMaxSize().background(BackgroundDeep)) {
                // The gate stays up after the key derives, until its flash has played;
                // then the shell appears under SealCurtain, which redraws the gate's
                // final frame and splits it to the window edges (Obsidian Court).
                // Locking fades back to the gate.
                var gateOpen by remember { mutableStateOf(!state.locked) }
                var curtain by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(state.locked) { if (state.locked) { gateOpen = false; curtain = null } }

                AnimatedVisibility(
                    visible = !gateOpen,
                    enter = fadeIn(tween(400)),
                    exit = ExitTransition.None
                ) {
                    UnlockScreen(state) { subtitle -> curtain = subtitle; gateOpen = true }
                }
                if (gateOpen && !state.locked) {
                    AppShell(state)
                    curtain?.let { SealCurtain(subtitle = it, onOpened = { curtain = null }) }
                }

                // Mounted above the shell so a browser fill/capture request floats
                // over whatever section is showing, and survives it recomposing.
                if (!state.locked) BridgeDialogs(state)
            }
        }
    }
}
