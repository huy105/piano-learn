package com.example.pianoapp

import android.app.Application
import com.example.pianoapp.data.RecordingStore
import com.example.pianoapp.data.SettingsStore
import com.example.pianoapp.data.SongDatabase
import com.example.pianoapp.data.SongRepository
import com.example.pianoapp.midi.BleMidiScanner
import com.example.pianoapp.midi.MidiConnectionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers

/** DI thủ công: app nhỏ, không cần Hilt. */
class AppContainer(app: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val db = SongDatabase.create(app)
    val settings = SettingsStore(app)
    val recordings = RecordingStore(app)
    val repository = SongRepository(app, db.songDao())
    val bleScanner = BleMidiScanner(app)
    val midi = MidiConnectionManager(app, settings, bleScanner, appScope)
}

class PianoApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.midi.autoConnect()
    }
}
