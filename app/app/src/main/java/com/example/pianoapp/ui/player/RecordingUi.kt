package com.example.pianoapp.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.pianoapp.data.SavedRecording
import com.example.pianoapp.ui.theme.LocalNoteColors
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

private fun clock(seconds: Long) = "%02d:%02d".format(seconds / 60, seconds % 60)

/** Tên ngắn của bản ghi trong danh sách: ngày giờ bắt đầu và chế độ. */
fun recordingLabel(recording: SavedRecording): String {
    val session = recording.report.getJSONObject("session")
    val at = session.getString("startedAt") // yyyy-MM-ddTHH:mm:ss
    val mode = if (session.getString("mode") == "PLAY") "Play" else "Wait"
    return "${at.substring(8, 10)}/${at.substring(5, 7)} ${at.substring(11, 16)} · $mode"
}

/** Dải báo đang ghi, dưới thanh điều khiển. */
@Composable
fun RecordingBar(seconds: Long, noteCount: Int) {
    val red = LocalNoteColors.current.wrong
    Row(
        Modifier.fillMaxWidth().background(red.copy(alpha = 0.14f)).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(9.dp).background(red, CircleShape))
        Text("Đang ghi ${clock(seconds)}", style = MaterialTheme.typography.labelLarge)
        Text("· $noteCount nốt đã bấm", style = MaterialTheme.typography.bodySmall)
    }
}

/** Tóm tắt một bản ghi, đọc từ chính file báo cáo nên bản ghi cũ xem lại được y hệt. */
@Composable
fun RecordingDialog(recording: SavedRecording, onShare: () -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val report = recording.report
    val session = report.getJSONObject("session")
    val summary = report.getJSONObject("summary")
    val colors = LocalNoteColors.current
    val play = session.getString("mode") == "PLAY"
    val hands = when (session.getString("hands")) { "LEFT" -> "tay trái"; "RIGHT" -> "tay phải"; else -> "2 tay" }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bản ghi") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "${recordingLabel(recording)} · $hands · dài ${clock((session.getDouble("durationMs") / 1000).toLong())}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Line("Nốt đúng", "${summary.getInt("correct")}", colors.correct)
                Line("Bấm sai", "${summary.getInt("wrong")}", colors.wrong)
                if (play) Line("Trượt", "${summary.getInt("missed")}", colors.wrong)
                if (summary.getInt("lateChord") > 0) Line("Hợp âm chưa cùng lúc", "${summary.getInt("lateChord")}", colors.wrong)

                Text("Nhịp", Modifier.padding(top = 10.dp), fontWeight = FontWeight.Bold)
                if (play) PlayTiming(summary.optJSONObject("offsets"))
                else WaitTiming(summary.optJSONObject("waitTempo"), session.getInt("bpm"))

                summary.optJSONObject("slurs")?.let { Slurs(it) }

                MeasureTable(report, play)
                if (session.getString("input") == "virtual") {
                    Text("Bàn phím ảo không đo được lực bấm và pedal.", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { Button(onClick = onShare) { Text("Chia sẻ") } },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text("Xoá") }
                TextButton(onClick = onDismiss) { Text("Đóng") }
            }
        },
    )
}

@Composable
private fun PlayTiming(offsets: JSONObject?) {
    if (offsets == null) {
        Line("Chưa đủ dữ liệu", "")
        return
    }
    val median = offsets.getDouble("medianMs").roundToInt()
    Line("Xu hướng", if (median == 0) "Đúng nhịp" else "${if (median < 0) "Sớm" else "Muộn"} ${abs(median)} ms")
    Line("Độ đều (lệch chuẩn)", "${offsets.getDouble("stdDevMs").roundToInt()} ms")
}

@Composable
private fun WaitTiming(tempo: JSONObject?, targetBpm: Int) {
    if (tempo == null) {
        Line("Chưa đủ dữ liệu (cần thêm đoạn đánh liền mạch)", "")
        return
    }
    Line("Tempo thực tế (đã chọn $targetBpm)", "${tempo.getDouble("bpm").roundToInt()} BPM")
    Line("Lệch nhịp điển hình", "±${tempo.getDouble("spreadPercent").roundToInt()}%")
    // Bản ghi cũ không có "sections": chỉ hiện một xu hướng chung
    val sections = tempo.optJSONArray("sections")
    if (sections != null && sections.length() > 1) {
        for (i in 0 until sections.length()) {
            val s = sections.getJSONObject(i)
            val label = if (s.getString("hands") == "BOTH") "Hai tay" else "Một tay"
            val measures = s.getJSONArray("measures")
            val ranges = measureRanges((0 until measures.length()).map { measures.getInt(it) })
            val trend = if (s.isNull("changePercent")) "" else ", " + trendText(s.getDouble("changePercent")).lowercase()
            Line("$label (ô $ranges)", "${s.getDouble("bpm").roundToInt()} BPM$trend")
        }
    } else if (!tempo.isNull("changePercent")) {
        Line("Xu hướng", trendText(tempo.getDouble("changePercent")))
    }
    val stalls = tempo.getJSONArray("stalls")
    val measures = (0 until stalls.length()).map { stalls.getJSONObject(it).getInt("measure") }.distinct()
    Line("Chỗ khựng", if (measures.isEmpty()) "Không có" else "Ô ${measures.joinToString(", ")}")
}

@Composable
private fun Slurs(slurs: JSONObject) {
    val breaks = slurs.getJSONArray("breaks")
    Text("Dấu luyến", Modifier.padding(top = 10.dp), fontWeight = FontWeight.Bold)
    Line("Ngón nối liền", "${slurs.getInt("fingerConnected")}/${slurs.getInt("transitions")}")
    for (i in 0 until minOf(breaks.length(), MAX_BREAKS)) {
        val b = breaks.getJSONObject(i)
        val pedal = if (b.getBoolean("coveredByPedal")) " (pedal che)" else ""
        Line(
            "Ô ${b.getInt("measure")}: ${b.getString("from")} → ${b.getString("to")}",
            "hở ${b.getDouble("gapMs").roundToInt()} ms$pedal",
        )
    }
    if (breaks.length() > MAX_BREAKS) {
        Text("Còn ${breaks.length() - MAX_BREAKS} chỗ nữa trong file chia sẻ.", style = MaterialTheme.typography.bodySmall)
    }
}

private const val MAX_BREAKS = 8

private fun trendText(percent: Double): String {
    val change = percent.roundToInt()
    return when {
        abs(change) < 5 -> "Giữ ổn định"
        change > 0 -> "Nhanh dần (+$change%)"
        else -> "Chậm dần ($change%)"
    }
}

/** [1, 2, 3, 5] thành "1–3, 5". */
private fun measureRanges(sorted: List<Int>): String {
    val ranges = mutableListOf<IntRange>()
    sorted.forEach { m ->
        val last = ranges.lastOrNull()
        if (last != null && m == last.last + 1) ranges[ranges.lastIndex] = last.first..m else ranges += m..m
    }
    return ranges.joinToString(", ") { if (it.first == it.last) "${it.first}" else "${it.first}–${it.last}" }
}

@Composable
private fun MeasureTable(report: JSONObject, play: Boolean) {
    val rows = report.getJSONArray("byMeasure")
    if (rows.length() == 0) return
    Column(Modifier.padding(top = 10.dp)) {
        TableRow(listOf("Ô nhịp", "Đúng", "Sai", if (play) "Trượt" else "Chờ lâu nhất"), bold = true)
        for (i in 0 until rows.length()) {
            val m = rows.getJSONObject(i)
            val last = when {
                play -> "${m.getInt("missed")}"
                m.isNull("longestWaitMs") -> "–"
                else -> "%.1f s".format(m.getDouble("longestWaitMs") / 1000)
            }
            TableRow(listOf("Ô ${m.getInt("measure")}", "${m.getInt("correct")}", "${m.getInt("wrong")}", last))
        }
    }
}

@Composable
private fun TableRow(cells: List<String>, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth()) {
        cells.forEachIndexed { i, cell ->
            Text(
                cell,
                Modifier.weight(if (i == 3) 1.6f else 1f),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (bold) FontWeight.Bold else null,
                textAlign = if (i == 0) TextAlign.Start else TextAlign.End,
            )
        }
    }
}

@Composable
private fun Line(label: String, value: String, color: androidx.compose.ui.graphics.Color? = null) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f))
        Text(value, fontWeight = FontWeight.Bold, color = color ?: MaterialTheme.colorScheme.onSurface)
    }
}
