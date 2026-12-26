package com.example.pianoapp.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import com.example.pianoapp.analysis.MeasureDurations
import com.example.pianoapp.analysis.MeasureSummary
import com.example.pianoapp.analysis.PlayedAt
import com.example.pianoapp.analysis.PracticeInsights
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

/** Hộp thoại rộng gần hết màn hình (AlertDialog bị giới hạn bề ngang, không đủ cho tablet). */
@Composable
fun WideDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.fillMaxWidth(0.94f).widthIn(max = 1180.dp).padding(vertical = 16.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 20.dp), content = content)
        }
    }
}

/** Thanh trượt nhìn thấy được cho vùng cuộn dọc. Đặt trước `verticalScroll` trong chuỗi modifier. */
fun Modifier.scrollbar(state: ScrollState, color: Color): Modifier = drawWithContent {
    drawContent()
    if (state.maxValue in 1 until Int.MAX_VALUE) {
        val total = size.height + state.maxValue
        val width = 4.dp.toPx()
        drawRoundRect(
            color,
            topLeft = Offset(size.width - width, state.value * size.height / total),
            size = Size(width, size.height * size.height / total),
            cornerRadius = CornerRadius(width / 2),
        )
    }
}

/** Tóm tắt một bản ghi, đọc từ chính file báo cáo nên bản ghi cũ xem lại được y hệt. */
@Composable
fun RecordingDialog(
    recording: SavedRecording,
    previous: SavedRecording?,
    measureCount: Int,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val report = recording.report
    val session = report.getJSONObject("session")
    val summary = report.getJSONObject("summary")
    val colors = LocalNoteColors.current
    val play = session.getString("mode") == "PLAY"
    val hands = when (session.getString("hands")) { "LEFT" -> "tay trái"; "RIGHT" -> "tay phải"; else -> "2 tay" }
    // Đánh chưa tới cuối đoạn đã chọn thì nói rõ, kẻo tưởng ít lỗi hơn
    val end = session.optJSONObject("loop")?.getInt("toMeasure") ?: measureCount
    val last = playedMeasures(report).maxOrNull()
    val stopped = if (last != null && last < end) " · dừng ở ô $last" else ""

    val overview: @Composable () -> Unit = {
        Line("Nốt đúng", "${summary.getInt("correct")}", colors.correct)
        Line("Bấm sai", "${summary.getInt("wrong")}", colors.wrong)
        if (play) Line("Trượt", "${summary.getInt("missed")}", colors.wrong)
        if (summary.getInt("lateChord") > 0) Line("Hợp âm chưa cùng lúc", "${summary.getInt("lateChord")}", colors.wrong)
        WeakMeasures(report, play)
        if (previous != null) Progress(previous, report, play)
    }
    val details: @Composable () -> Unit = {
        Header("Nhịp")
        if (play) PlayTiming(summary.optJSONObject("offsets"))
        else {
            WaitTiming(summary.optJSONObject("waitTempo"), session.getInt("bpm"))
            targetMeasureMs(report)?.let { Line("Đúng tempo đã chọn", "${seconds(it)} mỗi ô") }
            val durations = measureDurations(report)
            if (previous == null && durations.isNotEmpty()) Line("Trung bình mỗi ô", seconds(durations.values.average()))
        }
        summary.optJSONObject("slurs")?.let { Slurs(it) }
        Hands(report, summary)
        if (session.getString("input") == "virtual") {
            Text("Bàn phím ảo không đo được lực bấm và pedal.", style = MaterialTheme.typography.bodySmall)
        }
    }

    WideDialog(onDismiss) {
        Text("Bản ghi", style = MaterialTheme.typography.headlineSmall)
        Text(
            "${recordingLabel(recording)} · $hands · dài ${clock((session.getDouble("durationMs") / 1000).toLong())}$stopped",
            style = MaterialTheme.typography.bodySmall,
        )
        BoxWithConstraints(Modifier.weight(1f, fill = false).padding(top = 8.dp)) {
            if (maxWidth >= THREE_COLUMN_WIDTH) {
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { overview() }
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { details() }
                    Column(Modifier.weight(0.85f)) { MeasureTable(report, play, scrolls = true) }
                }
            } else {
                // Tablet để dọc: một cột
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    overview()
                    details()
                    MeasureTable(report, play, scrolls = false)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDelete) { Text("Xoá") }
            TextButton(onClick = onDismiss) { Text("Đóng") }
            Button(onClick = onShare) { Text("Chia sẻ") }
        }
    }
}

private val THREE_COLUMN_WIDTH = 840.dp

/** Số thứ tự (từ 1) các ô đã được chấm trong bản ghi. */
internal fun playedMeasures(report: JSONObject): List<Int> {
    val rows = report.getJSONArray("byMeasure")
    return (0 until rows.length()).map { rows.getJSONObject(it).getInt("measure") }
}

@Composable
private fun Header(text: String) {
    Text(text, Modifier.padding(top = 10.dp), fontWeight = FontWeight.Bold)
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
    Header("Dấu luyến")
    Line("Ngón nối liền", "${slurs.getInt("fingerConnected")}/${slurs.getInt("transitions")}")
    (0 until breaks.length()).map { breaks.getJSONObject(it) }.groupBy { it.getInt("measure") }.toSortedMap()
        .forEach { (measure, items) ->
            val heard = items.count { !it.getBoolean("coveredByPedal") }
            val pedal = if (heard == 0) " (pedal che)" else " · $heard nghe bị ngắt"
            val longest = items.maxOf { it.getDouble("gapMs") }.roundToInt()
            Line("Ô $measure: ${items.size} chỗ", "hở tối đa $longest ms$pedal")
        }
}

private fun trendText(percent: Double): String {
    val change = percent.roundToInt()
    return when {
        abs(change) < 5 -> "Giữ ổn định"
        change > 0 -> "Nhanh dần (+$change%)"
        else -> "Chậm dần ($change%)"
    }
}

/** [1, 2, 3, 5] thành "1–3, 5". */
internal fun measureRanges(sorted: List<Int>): String {
    val ranges = mutableListOf<IntRange>()
    sorted.forEach { m ->
        val last = ranges.lastOrNull()
        if (last != null && m == last.last + 1) ranges[ranges.lastIndex] = last.first..m else ranges += m..m
    }
    return ranges.joinToString(", ") { if (it.first == it.last) "${it.first}" else "${it.first}–${it.last}" }
}

@Composable
private fun ColumnScope.MeasureTable(report: JSONObject, play: Boolean, scrolls: Boolean) {
    val rows = report.getJSONArray("byMeasure")
    if (rows.length() == 0) return
    // Tính từ danh sách nốt nên bản ghi cũ cũng có
    val durations = if (play) emptyMap() else measureDurations(report)
    val third = if (play) "Trượt" else null
    val time = if (play) emptyList() else listOf("Thời gian")
    TableRow(listOf("Ô nhịp") + time + listOf("Đúng", "Sai") + listOfNotNull(third), bold = true)
    val state = rememberScrollState()
    // Khi cả hộp đã cuộn (một cột) thì bảng hiện hết: weight trong vùng cuộn sẽ co về 0
    val body = if (!scrolls) Modifier else Modifier.weight(1f, fill = false).heightIn(max = ROW_HEIGHT * VISIBLE_ROWS)
        .scrollbar(state, MaterialTheme.colorScheme.outline).verticalScroll(state).padding(end = 8.dp)
    Column(body) {
        for (i in 0 until rows.length()) {
            val m = rows.getJSONObject(i)
            val measure = m.getInt("measure")
            val duration = if (play) emptyList() else listOf(durations[measure]?.let(::seconds) ?: "–")
            val missed = listOfNotNull(if (play) "${m.getInt("missed")}" else null)
            TableRow(listOf("Ô $measure") + duration + listOf("${m.getInt("correct")}", "${m.getInt("wrong")}") + missed)
        }
    }
}

private val ROW_HEIGHT = 20.dp
private const val VISIBLE_ROWS = 17

/** Hai bản ghi so được với nhau khi cùng chế độ và cùng tay. */
fun comparable(a: SavedRecording, b: SavedRecording): Boolean {
    val x = a.report.getJSONObject("session")
    val y = b.report.getJSONObject("session")
    return x.getString("mode") == y.getString("mode") && x.getString("hands") == y.getString("hands")
}

/** Thời gian một ô nếu đánh đúng tempo đã chọn; bản ghi cũ không có số phách nên là `null`. */
private fun targetMeasureMs(report: JSONObject): Double? {
    val session = report.getJSONObject("session")
    val beats = session.optDouble("beatsPerMeasure", 0.0)
    return if (beats > 0) beats * 60_000 / session.getInt("bpm") else null
}

@Composable
private fun WeakMeasures(report: JSONObject, play: Boolean) {
    val durations = if (play) emptyMap() else measureDurations(report)
    val breaks = report.getJSONObject("summary").optJSONObject("slurs")?.getJSONArray("breaks")
    val breakCounts = (0 until (breaks?.length() ?: 0)).groupingBy { breaks!!.getJSONObject(it).getInt("measure") }.eachCount()
    val rows = report.getJSONArray("byMeasure")
    val weak = PracticeInsights.weakMeasures(
        (0 until rows.length()).map { rows.getJSONObject(it) }.map {
            val measure = it.getInt("measure")
            MeasureSummary(
                measure,
                it.getInt("wrong") + it.getInt("missed") + it.getInt("lateChord"),
                breakCounts[measure] ?: 0,
                durations[measure],
            )
        },
    )
    Header("Nên tập")
    if (weak.isEmpty()) {
        Line("Không có ô nào nổi cộm", "")
        return
    }
    weak.forEach { w ->
        val reasons = listOfNotNull(
            w.mistakes.takeIf { it > 0 }?.let { "$it lỗi" },
            w.slowDurationMs?.let { "chậm ${seconds(it)}" },
            w.slurBreaks.takeIf { it > 0 }?.let { "hở luyến $it" },
        )
        Line("Ô ${w.measure}", reasons.joinToString(" · "))
    }
}

@Composable
private fun Progress(previous: SavedRecording, report: JSONObject, play: Boolean) {
    Header("So với lượt trước (${recordingLabel(previous)})")
    val common = playedMeasures(report).intersect(playedMeasures(previous.report).toSet()).sorted()
    if (common.isEmpty()) {
        Line("Hai lượt không có ô nào chung", "")
        return
    }
    fun mistakes(r: JSONObject): Int {
        val rows = r.getJSONArray("byMeasure")
        return (0 until rows.length()).map { rows.getJSONObject(it) }.filter { it.getInt("measure") in common }
            .sumOf { it.getInt("wrong") + it.getInt("missed") + it.getInt("lateChord") }
    }
    Line("Số lỗi (ô ${measureRanges(common)})", "${mistakes(previous.report)} → ${mistakes(report)}")
    if (play) return
    val change = PracticeInsights.compare(measureDurations(previous.report), measureDurations(report)) ?: return
    Line("Trung bình mỗi ô", "${seconds(change.previousAverageMs)} → ${seconds(change.currentAverageMs)}")
    change.mostImproved?.let { Line("Nhanh lên nhiều nhất: ô ${it.measure}", "${seconds(it.previousMs)} → ${seconds(it.currentMs)}") }
    change.mostSlowed?.let { Line("Chậm đi nhiều nhất: ô ${it.measure}", "${seconds(it.previousMs)} → ${seconds(it.currentMs)}") }
}

/** Lực hai tay, độ lệch giữa các nốt cùng lúc, nốt quá nhẹ và (Play mode) giữ nốt. */
@Composable
private fun Hands(report: JSONObject, summary: JSONObject) {
    val velocity = summary.optJSONObject("velocity")
    val chords = summary.optJSONObject("chordSpread")
    val hold = summary.optJSONObject("holdRatio")
    val notes = report.getJSONArray("notes")
    val soft = (0 until notes.length()).map { notes.getJSONObject(it) }
        .filter { it.getString("result") == "CORRECT" && it.has("velocity") && it.getInt("velocity") < SOFT_VELOCITY }
    if (velocity == null && chords == null && hold == null) return

    Header("Hai tay")
    fun perHand(values: JSONObject, format: (JSONObject) -> String) = listOf("LEFT" to "trái", "RIGHT" to "phải")
        .mapNotNull { (key, name) -> values.optJSONObject(key)?.let { "$name ${format(it)}" } }
        .joinToString(" · ")
    velocity?.let { v -> Line("Lực bấm (1–127)", perHand(v) { "${it.getDouble("mean").roundToInt()}" }) }
    chords?.let { Line("Nốt cùng phách lệch nhau", "${it.getDouble("medianMs").roundToInt()} ms") }
    hold?.let { h -> Line("Giữ nốt so với bản nhạc", perHand(h) { "${(it.getDouble("median") * 100).roundToInt()}%" }) }
    if (velocity != null) {
        val where = soft.map { it.getInt("measure") }.distinct().sorted()
        Line("Nốt quá nhẹ (dưới $SOFT_VELOCITY)", if (soft.isEmpty()) "Không có" else "${soft.size} nốt, ô ${measureRanges(where)}")
    }
}

private const val SOFT_VELOCITY = 10

internal fun seconds(ms: Double) = "%.1f s".format(ms / 1000)

/** Ô (tính từ 1) → thời gian đánh ô đó, ms. */
internal fun measureDurations(report: JSONObject): Map<Int, Double> {
    val notes = report.getJSONArray("notes")
    return MeasureDurations.of(
        (0 until notes.length()).map { notes.getJSONObject(it) }
            .filter { it.getString("result") == "CORRECT" }
            .map { PlayedAt(it.optInt("pass"), it.getInt("measure"), it.getDouble("tMs")) },
    )
}

@Composable
private fun TableRow(cells: List<String>, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth()) {
        cells.forEachIndexed { i, cell ->
            Text(
                cell,
                Modifier.weight(if (i <= 1) 1.3f else 1f).height(ROW_HEIGHT),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (bold) FontWeight.Bold else null,
                textAlign = if (i == 0) TextAlign.Start else TextAlign.End,
            )
        }
    }
}

@Composable
private fun Line(label: String, value: String, color: Color? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = color ?: MaterialTheme.colorScheme.onSurface)
    }
}
