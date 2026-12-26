package com.example.pianoapp.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.pianoapp.analysis.RecordComparison
import com.example.pianoapp.analysis.RunKind
import com.example.pianoapp.data.SavedRecording
import com.example.pianoapp.ui.theme.LocalNoteColors
import org.json.JSONObject
import kotlin.math.roundToInt

private class CompareRow(val label: String, val kind: RunKind, val values: List<Cell>)

/** Một ô của bảng: chữ hiện ra và số để xếp hạng (`null` là không xếp hoặc không đo được). */
private class Cell(val text: String?, val score: Double? = null)

private val TITLES = listOf("Đoạn", "Lỗi", "Giây/ô", "BPM", "Lệch nhịp", "Khựng", "Luyến liền", "Lực T / P", "Lệch 2 tay")

/** Cột được xếp hạng → giá trị nhỏ hơn là tốt. */
private val LOWER_IS_BETTER = mapOf(1 to true, 2 to true, 3 to false, 4 to true, 5 to true, 6 to false, 8 to true)

private fun row(recording: SavedRecording): CompareRow? {
    val report = recording.report
    val session = report.getJSONObject("session")
    val summary = report.getJSONObject("summary")
    val measures = playedMeasures(report)
    if (measures.isEmpty()) return null
    val play = session.getString("mode") == "PLAY"
    val kind = RunKind(session.getString("mode"), session.getString("hands"), measures.min(), measures.max())
    val hands = when (kind.hands) { "LEFT" -> "trái"; "RIGHT" -> "phải"; else -> "2 tay" }

    fun number(value: Double?, format: (Int) -> String = { "$it" }) =
        Cell(value?.let { format(it.roundToInt()) }, value?.roundToInt()?.toDouble())

    val errors = summary.getInt("wrong") + summary.getInt("missed") + summary.getInt("lateChord")
    val average = if (play) null else measureDurations(report).values.takeIf { it.isNotEmpty() }?.average()
    val tempo = summary.optJSONObject("waitTempo")
    // Bản ghi đời đầu dùng ngưỡng khựng khác nên không đem so
    val stalls = tempo?.takeIf { report.optInt("version") >= 2 }?.getJSONArray("stalls")?.length()
    val slurs = summary.optJSONObject("slurs")
    val velocity = summary.optJSONObject("velocity")
    fun mean(hand: String): String = velocity?.optJSONObject(hand)?.let { "${it.getDouble("mean").roundToInt()}" } ?: "–"

    return CompareRow(
        "${recordingLabel(recording)} · $hands",
        kind,
        listOf(
            Cell("ô ${kind.firstMeasure}–${kind.lastMeasure}"),
            number(errors.toDouble()),
            Cell(average?.let(::seconds), average?.let { (it / 100).roundToInt().toDouble() }),
            number(tempo?.getDouble("bpm")),
            number(tempo?.getDouble("spreadPercent")) { "±$it%" },
            number(stalls?.toDouble()),
            Cell(
                slurs?.let { "${it.getInt("fingerConnected")}/${it.getInt("transitions")}" },
                slurs?.let { it.getDouble("fingerConnected") / it.getDouble("transitions") },
            ),
            Cell(velocity?.let { "${mean("LEFT")} / ${mean("RIGHT")}" }),
            number(summary.optJSONObject("chordSpread")?.getDouble("medianMs")) { "$it ms" },
        ),
    )
}

/** Bảng so các bản ghi của một bài, mới nhất ở trên. */
@Composable
fun CompareDialog(recordings: List<SavedRecording>, onOpen: (SavedRecording) -> Unit, onDismiss: () -> Unit) {
    val rows = remember(recordings) { recordings.mapNotNull { r -> row(r)?.let { r to it } } }
    val reference = RecordComparison.referenceKind(rows.map { it.second.kind })
    var sameOnly by remember { mutableStateOf(true) }
    val shown = rows.filter { !sameOnly || it.second.kind == reference }
    val ranked = rows.filter { it.second.kind == reference }.map { it.second }
    val best = LOWER_IS_BETTER.mapValues { (column, lower) ->
        RecordComparison.best(ranked.map { it.values[column].score }, lower)
    }
    val good = LocalNoteColors.current.correct

    WideDialog(onDismiss) {
        Text("So sánh các bản ghi", style = MaterialTheme.typography.headlineSmall)
        if (reference != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = sameOnly, onCheckedChange = { sameOnly = it })
                Text(
                    "Chỉ các lượt cùng kiểu (ô ${reference.firstMeasure}–${reference.lastMeasure}, cùng chế độ và tay)",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        CompareLine("Bản ghi", TITLES.map { it to null }, bold = true)
        HorizontalDivider()
        val state = rememberScrollState()
        Column(
            Modifier.weight(1f, fill = false).scrollbar(state, MaterialTheme.colorScheme.outline)
                .verticalScroll(state).padding(end = 8.dp),
        ) {
            shown.forEach { (recording, r) ->
                val cells = r.values.mapIndexed { column, cell ->
                    val isBest = r.kind == reference && cell.score != null && cell.score == best[column]
                    (cell.text ?: "–") to if (isBest) good else null
                }
                // Bấm vào dòng để mở bản ghi đó
                CompareLine(r.label, cells, onClick = { onOpen(recording) })
                HorizontalDivider()
            }
        }
        Text(
            "Màu xanh là tốt nhất trong các lượt cùng kiểu. Bấm vào một dòng để mở bản ghi. “–” là không đo được.",
            Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text("Đóng") }
        }
    }
}

@Composable
private fun CompareLine(
    label: String,
    cells: List<Pair<String, androidx.compose.ui.graphics.Color?>>,
    bold: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val click = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Row(Modifier.fillMaxWidth().then(click).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(2.2f), style = MaterialTheme.typography.bodySmall, fontWeight = if (bold) FontWeight.Bold else null)
        cells.forEach { (text, color) ->
            Text(
                text,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (bold || color != null) FontWeight.Bold else null,
                color = color ?: MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End,
            )
        }
    }
}
