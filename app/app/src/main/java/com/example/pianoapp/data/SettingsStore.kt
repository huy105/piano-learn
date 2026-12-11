package com.example.pianoapp.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.dataStore by preferencesDataStore(name = "settings")

/** Thiết bị MIDI dùng gần nhất, để tự kết nối lại khi mở app hoặc khi mất kết nối. */
data class SavedMidiDevice(val address: String, val name: String)

class SettingsStore(private val context: Context) {

    suspend fun lastMidiDevice(): SavedMidiDevice? {
        val prefs = context.dataStore.data.first()
        val address = prefs[KEY_ADDRESS] ?: return null
        return SavedMidiDevice(address, prefs[KEY_NAME] ?: address)
    }

    suspend fun saveMidiDevice(device: SavedMidiDevice) {
        context.dataStore.edit {
            it[KEY_ADDRESS] = device.address
            it[KEY_NAME] = device.name
        }
    }

    suspend fun clearMidiDevice() {
        context.dataStore.edit {
            it.remove(KEY_ADDRESS)
            it.remove(KEY_NAME)
        }
    }

    private companion object {
        val KEY_ADDRESS = stringPreferencesKey("midi_device_address")
        val KEY_NAME = stringPreferencesKey("midi_device_name")
    }
}
