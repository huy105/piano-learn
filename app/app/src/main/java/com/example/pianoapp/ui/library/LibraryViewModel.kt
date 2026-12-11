package com.example.pianoapp.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.pianoapp.data.SongEntity
import com.example.pianoapp.data.SongRepository
import com.example.pianoapp.score.parser.ScoreParseException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(private val repository: SongRepository) : ViewModel() {

    val songs: StateFlow<List<SongEntity>?> = repository.observeSongs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun import(uri: Uri) {
        viewModelScope.launch {
            _importing.value = true
            try {
                val song = repository.importFromUri(uri)
                _messages.send("Đã thêm \"${song.title}\"")
            } catch (e: ScoreParseException) {
                _messages.send(e.message ?: "File không hợp lệ")
            } catch (e: Exception) {
                _messages.send("Không nhập được file: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _importing.value = false
            }
        }
    }

    fun delete(song: SongEntity) {
        viewModelScope.launch {
            repository.deleteSong(song)
            _messages.send("Đã xoá \"${song.title}\"")
        }
    }
}
