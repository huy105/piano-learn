package com.example.pianoapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.pianoapp.ui.library.LibraryScreen
import com.example.pianoapp.ui.midi.MidiScreen
import com.example.pianoapp.ui.player.PlayerScreen
import com.example.pianoapp.ui.theme.PianoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PianoApp).container
        setContent {
            PianoTheme {
                AppNavigation(container)
            }
        }
    }
}

private object Routes {
    const val LIBRARY = "library"
    const val MIDI = "midi"
    const val PLAYER = "player/{songId}"
    fun player(id: Long) = "player/$id"
}

@Composable
private fun AppNavigation(container: AppContainer) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = Routes.LIBRARY) {
        composable(Routes.LIBRARY) {
            LibraryScreen(
                container = container,
                onOpenSong = { nav.navigate(Routes.player(it)) },
                onOpenMidi = { nav.navigate(Routes.MIDI) },
            )
        }
        composable(Routes.MIDI) {
            MidiScreen(container = container, onBack = { nav.popBackStack() })
        }
        composable(
            Routes.PLAYER,
            arguments = listOf(navArgument("songId") { type = NavType.LongType }),
        ) { entry ->
            PlayerScreen(
                container = container,
                songId = entry.arguments?.getLong("songId") ?: 0L,
                onBack = { nav.popBackStack() },
                onOpenMidi = { nav.navigate(Routes.MIDI) },
            )
        }
    }
}
