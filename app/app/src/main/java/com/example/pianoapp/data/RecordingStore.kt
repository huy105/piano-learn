package com.example.pianoapp.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Một bản ghi đã lưu: file báo cáo và nội dung của nó. */
class SavedRecording(val file: File, val report: JSONObject)

/** Bản ghi lưu thành file JSON trong `filesDir/recordings/`, chia sẻ ra ngoài qua FileProvider. */
class RecordingStore(private val context: Context) {

    private val dir: File get() = File(context.filesDir, "recordings").apply { mkdirs() }

    fun save(song: String, json: String): SavedRecording {
        val safeName = song.replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(40).ifEmpty { "bai" }
        val base = "PianoCam_${safeName}_${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())}"
        var file = File(dir, "$base.json")
        var n = 2
        while (file.exists()) file = File(dir, "$base-${n++}.json")
        file.writeText(json)
        return SavedRecording(file, JSONObject(json))
    }

    /** Các bản ghi của một bài, mới nhất trước. File hỏng thì bỏ qua. */
    fun list(songId: Long): List<SavedRecording> =
        dir.listFiles { f -> f.extension == "json" }.orEmpty()
            .sortedByDescending { it.lastModified() }
            .mapNotNull { f -> runCatching { SavedRecording(f, JSONObject(f.readText())) }.getOrNull() }
            .filter { it.report.optJSONObject("session")?.optLong("songId") == songId }

    fun delete(recording: SavedRecording) {
        recording.file.delete()
    }

    /** Mở bảng Chia sẻ của Android (Drive, Gmail, app AI...) với file báo cáo. */
    fun share(activityContext: Context, recording: SavedRecording) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", recording.file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("application/json")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, recording.file.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        activityContext.startActivity(Intent.createChooser(send, "Chia sẻ bản ghi"))
    }
}
