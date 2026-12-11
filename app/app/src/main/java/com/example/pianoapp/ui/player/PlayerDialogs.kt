package com.example.pianoapp.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pianoapp.engine.PracticeMode
import com.example.pianoapp.engine.PracticeStats
import com.example.pianoapp.engine.TempoController
import com.example.pianoapp.score.model.LoopRange
import com.example.pianoapp.ui.theme.LocalNoteColors
import kotlin.math.roundToInt

/**
 * Chỉnh tempo (yeu-cau 3.3): thanh trượt, nút ±1/±5, gõ số BPM, nút nhanh 50/75/100%, reset về gốc.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TempoSheet(
    tempo: TempoUi,
    onSetBpm: (Int) -> Unit,
    onAdjust: (Int) -> Unit,
    onSetRatio: (Double) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${tempo.displayBpm}", fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
                Text(" BPM ", style = MaterialTheme.typography.titleMedium)
                Text("(${tempo.percent}%)", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text(
                    "Gốc: ${tempo.originalBpm} BPM" + if (tempo.hasExplicitTempo) "" else " (mặc định)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!tempo.hasExplicitTempo) {
                Text(
                    "File không có thông tin tempo nên app dùng 120 BPM. Bạn có thể chỉnh lại cho đúng bài.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            var sliderValue by remember(tempo.displayBpm) { mutableStateOf(tempo.displayBpm.toFloat()) }
            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                onValueChangeFinished = { onSetBpm(sliderValue.roundToInt()) },
                valueRange = tempo.minBpm.toFloat()..tempo.maxBpm.toFloat(),
            )

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { onAdjust(-5) }) { Text("−5") }
                FilledTonalButton(onClick = { onAdjust(-1) }) { Text("−1") }
                var text by remember(tempo.displayBpm) { mutableStateOf(tempo.displayBpm.toString()) }
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { it.isDigit() }.take(3) },
                    singleLine = true,
                    modifier = Modifier.width(88.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { text.toIntOrNull()?.let(onSetBpm) }),
                    textStyle = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center),
                )
                FilledTonalButton(onClick = { onAdjust(1) }) { Text("+1") }
                FilledTonalButton(onClick = { onAdjust(5) }) { Text("+5") }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TempoController.QUICK_RATIOS.forEach { r ->
                    val pct = (r * 100).roundToInt()
                    FilterChip(selected = tempo.percent == pct, onClick = { onSetRatio(r) }, label = { Text("$pct%") })
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onReset) { Text("↺ Về gốc") }
            }
            Text(
                "Giới hạn ${tempo.minBpm}–${tempo.maxBpm} BPM (25%–150% so với gốc).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Chọn đoạn loop theo ô nhịp. */
@Composable
fun LoopDialog(
    measureCount: Int,
    current: LoopRange?,
    currentMeasure: Int,
    onApply: (LoopRange?) -> Unit,
    onDismiss: () -> Unit,
) {
    val last = (measureCount - 1).coerceAtLeast(0)
    var range by remember {
        val start = current?.startMeasure ?: currentMeasure.coerceIn(0, last)
        val end = current?.endMeasure ?: (start + 3).coerceAtMost(last)
        mutableStateOf(start.toFloat()..end.toFloat())
    }
    val start = range.start.roundToInt()
    val end = range.endInclusive.roundToInt()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Loop đoạn") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Ô nhịp ${start + 1} → ${end + 1}", style = MaterialTheme.typography.titleMedium)
                if (measureCount > 1) {
                    RangeSlider(
                        value = range,
                        onValueChange = { range = it },
                        valueRange = 0f..last.toFloat(),
                        steps = (last - 1).coerceAtLeast(0),
                    )
                }
                Text(
                    "Hết ô nhịp cuối của đoạn, bài sẽ quay lại ô nhịp đầu.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { Button(onClick = { onApply(LoopRange(start, maxOf(start, end))) }) { Text("Áp dụng") } },
        dismissButton = {
            Row {
                if (current != null) TextButton(onClick = { onApply(null) }) { Text("Bỏ loop") }
                TextButton(onClick = onDismiss) { Text("Huỷ") }
            }
        },
    )
}

/** Màn hình tổng kết sau khi chơi xong. */
@Composable
fun ResultDialog(stats: PracticeStats, mode: PracticeMode, onReplay: () -> Unit, onDismiss: () -> Unit) {
    val colors = LocalNoteColors.current
    val percent = stats.scorePercent
    var animated by remember { mutableStateOf(0f) }
    LaunchedEffect(percent) { animated = percent / 100f }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hoàn thành! 🎉", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { animated },
                        modifier = Modifier.size(120.dp),
                        strokeWidth = 12.dp,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    )
                    Text("$percent%", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatRow("Nốt đúng", "${stats.correct} / ${stats.totalNotes}", colors.correct)
                    if (mode == PracticeMode.PLAY) {
                        StatRow("Hoàn hảo (±80 ms)", "${stats.perfect}", MaterialTheme.colorScheme.primary)
                        StatRow("Tốt (±200 ms)", "${stats.good}", null)
                        StatRow("Trượt", "${stats.missed}", colors.wrong)
                    }
                    StatRow("Bấm sai", "${stats.wrong}", colors.wrong)
                    if (stats.lateChords > 0) StatRow("  trong đó hợp âm chưa cùng lúc", "${stats.lateChords}", colors.wrong)
                }
            }
        },
        confirmButton = { Button(onClick = onReplay) { Text("↻ Chơi lại") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Đóng") } },
    )
}

@Composable
private fun StatRow(label: String, value: String, color: androidx.compose.ui.graphics.Color?) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f))
        Text(value, fontWeight = FontWeight.Bold, color = color ?: MaterialTheme.colorScheme.onSurface)
    }
}
