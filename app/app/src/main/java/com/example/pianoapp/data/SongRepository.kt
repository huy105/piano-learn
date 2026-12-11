package com.example.pianoapp.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import com.example.pianoapp.score.model.HandSelection
import com.example.pianoapp.score.model.LoopRange
import com.example.pianoapp.score.parser.LoadedScore
import com.example.pianoapp.score.parser.ScoreFormat
import com.example.pianoapp.score.parser.ScoreLoader
import com.example.pianoapp.score.parser.ScoreParseException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class SongRepository(
    private val context: Context,
    private val dao: SongDao,
) {
    private val loader = ScoreLoader { Xml.newPullParser() }
    private val songsDir: File get() = File(context.filesDir, "songs").apply { mkdirs() }

    fun observeSongs(): Flow<List<SongEntity>> = dao.observeAll()

    suspend fun getSong(id: Long): SongEntity? = dao.get(id)

    /**
     * Nhập file người dùng chọn bằng trình chọn file hệ thống (yeu-cau 3.6):
     * đọc qua `contentResolver`, kiểm tra parse được, copy vào `filesDir/songs/` rồi lưu vào thư viện.
     * @throws ScoreParseException với thông báo tiếng Việt khi file hỏng / sai định dạng
     */
    suspend fun importFromUri(uri: Uri): SongEntity = withContext(Dispatchers.IO) {
        val name = displayName(uri) ?: "bai-hat"
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw ScoreParseException("Không đọc được file")
        if (bytes.size > MAX_FILE_BYTES) throw ScoreParseException("File quá lớn (tối đa 20 MB)")

        val loaded = loader.load(bytes, name) // ném lỗi nếu file hỏng: chưa ghi gì vào bộ nhớ
        val ext = name.substringAfterLast('.', "").lowercase()
            .takeIf { it in ScoreFormat.SUPPORTED_EXTENSIONS } ?: defaultExtension(loaded.format)
        val file = File(songsDir, "${UUID.randomUUID()}.$ext")
        file.writeBytes(bytes)

        val title = loaded.score.title.takeUnless { it == "Không tên" } ?: name.substringBeforeLast('.')
        val entity = SongEntity(
            title = title,
            composer = loaded.score.composer,
            format = loaded.format.name,
            filePath = file.absolutePath,
            originalFileName = name,
            addedAt = System.currentTimeMillis(),
        )
        entity.copy(id = dao.insert(entity))
    }

    suspend fun loadScore(song: SongEntity): LoadedScore = withContext(Dispatchers.Default) {
        val file = File(song.filePath)
        if (!file.exists()) throw ScoreParseException("Không tìm thấy file của bài này, hãy nhập lại")
        loader.load(file.readBytes(), song.originalFileName)
    }

    suspend fun deleteSong(song: SongEntity) = withContext(Dispatchers.IO) {
        File(song.filePath).delete()
        dao.delete(song.id)
    }

    suspend fun saveSettings(id: Long, ratio: Double, hands: HandSelection, loop: LoopRange?) =
        dao.updateSettings(id, ratio, hands.name, loop?.startMeasure, loop?.endMeasure)

    suspend fun markPlayed(id: Long) = dao.markPlayed(id, System.currentTimeMillis())

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment

    private fun defaultExtension(format: ScoreFormat) = when (format) {
        ScoreFormat.MUSICXML -> "musicxml"
        ScoreFormat.MXL -> "mxl"
        ScoreFormat.MIDI -> "mid"
    }

    companion object {
        private const val MAX_FILE_BYTES = 20 * 1024 * 1024

        /**
         * MIME cho trình chọn file. Nhiều trình quản lý file báo .musicxml / .mxl là
         * octet-stream hoặc zip nên phải nhận cả hai; định dạng thật được kiểm tra khi parse.
         */
        val PICKER_MIME_TYPES = arrayOf(
            "application/vnd.recordare.musicxml+xml",
            "application/vnd.recordare.musicxml",
            "text/xml",
            "application/xml",
            "audio/midi",
            "audio/x-midi",
            "audio/mid",
            "application/zip",
            "application/octet-stream",
        )
    }
}
