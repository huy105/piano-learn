package com.example.pianoapp.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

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

    /** Hiện số ô nhịp trên sheet (mặc định bật). Áp dụng cho mọi bài. */
    val showMeasureNumbers: Flow<Boolean> = context.dataStore.data.map { it[KEY_MEASURE_NUMBERS] ?: true }

    /** Hiện số ngón tay trên sheet (mặc định bật). Áp dụng cho mọi bài. */
    val showFingerings: Flow<Boolean> = context.dataStore.data.map { it[KEY_FINGERINGS] ?: true }

    /** Khoảng thời gian (ms) cho phép giữa các nốt của hợp âm; 0 = không kiểm tra. Áp dụng cho mọi bài. */
    val chordWindowMs: Flow<Int> = context.dataStore.data.map { it[KEY_CHORD_WINDOW] ?: com.example.pianoapp.engine.ChordTiming.DEFAULT_MS }

    /** Kiểu hiển thị ở màn chơi: "SHEET" (khuông nhạc) hoặc "FALL" (nốt rơi). Áp dụng cho mọi bài. */
    val viewMode: Flow<String> = context.dataStore.data.map { it[KEY_VIEW_MODE] ?: "SHEET" }

    suspend fun setViewMode(mode: String) {
        context.dataStore.edit { it[KEY_VIEW_MODE] = mode }
    }

    suspend fun setChordWindowMs(ms: Int) {
        context.dataStore.edit { it[KEY_CHORD_WINDOW] = ms }
    }

    suspend fun setShowMeasureNumbers(show: Boolean) {
        context.dataStore.edit { it[KEY_MEASURE_NUMBERS] = show }
    }

    suspend fun setShowFingerings(show: Boolean) {
        context.dataStore.edit { it[KEY_FINGERINGS] = show }
    }

    private companion object {
        val KEY_ADDRESS = stringPreferencesKey("midi_device_address")
        val KEY_NAME = stringPreferencesKey("midi_device_name")
        val KEY_MEASURE_NUMBERS = booleanPreferencesKey("show_measure_numbers")
        val KEY_FINGERINGS = booleanPreferencesKey("show_fingerings")
        val KEY_CHORD_WINDOW = intPreferencesKey("chord_window_ms")
        val KEY_VIEW_MODE = stringPreferencesKey("view_mode")
    }
}
