package com.example.pianoapp.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pianoapp.AppContainer
import com.example.pianoapp.engine.ChordTiming
import com.example.pianoapp.engine.Grade
import com.example.pianoapp.engine.NoteMark
import com.example.pianoapp.engine.PracticeMode
import com.example.pianoapp.engine.PracticeState
import com.example.pianoapp.score.model.Hand
import com.example.pianoapp.score.model.HandSelection
import com.example.pianoapp.ui.common.MidiStatusChip
import com.example.pianoapp.ui.common.rememberViewModel
import com.example.pianoapp.ui.theme.LocalNoteColors

/**
 * Màn hình chơi (bố cục theo theme-preview.html, phần 6):
 * thanh trên → thanh điều khiển → sheet khuông đôi → bàn phím ảo → dòng gợi ý.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(container: AppContainer, songId: Long, onBack: () -> Unit, onOpenMidi: () -> Unit) {
    val vm = rememberViewModel(key = "player-$songId") { PlayerViewModel(songId, container.repository, container.midi, container.settings) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val midiState by container.midi.state.collectAsStateWithLifecycle()
    val noteColors = LocalNoteColors.current
    var showTempo by remember { mutableStateOf(false) }
    var showLoop by remember { mutableStateOf(false) }

    // Giữ màn hình sáng khi đang ở màn hình chơi: đang tập thì tay ở trên đàn, không chạm vào điện thoại
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        TopAppBar(
            title = { Text(ui.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } },
            actions = { MidiStatusChip(midiState, onOpenMidi, Modifier.padding(end = 12.dp)) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        )

        when {
            ui.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            ui.error != null && ui.musicXml == null -> ErrorBox(ui.error!!)
            else -> {
                Controls(
                    ui = ui,
                    onMode = vm::setMode,
                    onHands = vm::setHands,
                    onTempo = { showTempo = true },
                    onLoop = { showLoop = true },
                    onRestartBeginning = vm::restartFromBeginning,
                    onRestartMeasure = vm::restartCurrentMeasure,
                    onTogglePlay = vm::togglePlay,
                    onShowMeasureNumbers = vm::setShowMeasureNumbers,
                    onShowFingerings = vm::setShowFingerings,
                    onChordWindow = vm::setChordWindowMs,
                    onPrevMeasure = vm::previousMeasure,
                    onNextMeasure = vm::nextMeasure,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                val p = ui.practice
                // Màu nốt trên sheet: đúng = xanh; khi đang bấm sai thì các nốt còn thiếu tô đỏ
                val sheetColors = buildMap<Int, Color> {
                    if (p.wrongPitches.isNotEmpty() || p.chordLate) (p.targetPitches - p.correctPitches).forEach { put(it, noteColors.wrong) }
                    p.correctPitches.forEach { put(it, noteColors.correct) }
                }

                // Màu cố định cho các bước đã xong: đúng = xanh, sai/trượt = đỏ
                val stepMarks = remember(p.marks, noteColors) {
                    p.marks.mapValues { (_, notes) ->
                        notes.mapValues { (_, mark) -> if (mark == NoteMark.CORRECT) noteColors.correct else noteColors.wrong }
                    }
                }

                Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFFFFFDFB))) {
                    ui.musicXml?.let { xml ->
                        SheetView(
                            musicXml = xml,
                            cursorIndex = p.cursorIndex,
                            noteColors = sheetColors,
                            stepMarks = stepMarks,
                            dimmedStaves = ui.dimmedStaves,
                            correctColor = noteColors.correct,
                            cursorColor = MaterialTheme.colorScheme.primary,
                            resetKey = ui.resetKey,
                            showMeasureNumbers = ui.showMeasureNumbers,
                            showFingerings = ui.showFingerings,
                            onLoaded = vm::onSheetLoaded,
                            onError = vm::onSheetError,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (ui.mode == PracticeMode.PLAY && !ui.started) {
                        Text(
                            "Bấm ▶ để bắt đầu",
                            Modifier.align(Alignment.TopCenter).padding(8.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.small)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    if (ui.error != null) {
                        Text(ui.error!!, Modifier.align(Alignment.BottomCenter).padding(8.dp), color = MaterialTheme.colorScheme.error)
                    }
                }

                VirtualKeyboard(
                    range = ui.keyRange,
                    targets = p.targetPitches,
                    correct = p.correctPitches,
                    wrong = p.wrongPitches,
                    held = p.heldPitches,
                    onNoteOn = { vm.onVirtualNote(it, true) },
                    onNoteOff = { vm.onVirtualNote(it, false) },
                    modifier = Modifier.fillMaxWidth().height(150.dp),
                )
                HintLine(ui.hands, p, ui.mode, Modifier.navigationBarsPadding())
            }
        }
    }

    if (showTempo) {
        TempoSheet(
            tempo = ui.tempo,
            onSetBpm = vm::setBpm,
            onAdjust = vm::adjustBpm,
            onSetRatio = vm::setRatio,
            onReset = vm::resetTempo,
            onDismiss = { showTempo = false },
        )
    }
    if (showLoop) {
        LoopDialog(
            measureCount = ui.measureCount,
            current = ui.loop,
            currentMeasure = ui.practice.currentStep?.measureIndex ?: 0,
            onApply = { vm.setLoop(it); showLoop = false },
            onDismiss = { showLoop = false },
        )
    }
    ui.result?.let { stats ->
        ResultDialog(stats, ui.mode, onReplay = { vm.dismissResult(); vm.restart() }, onDismiss = vm::dismissResult)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Controls(
    ui: PlayerUiState,
    onMode: (PracticeMode) -> Unit,
    onHands: (HandSelection) -> Unit,
    onTempo: () -> Unit,
    onLoop: () -> Unit,
    onRestartBeginning: () -> Unit,
    onRestartMeasure: () -> Unit,
    onTogglePlay: () -> Unit,
    onShowMeasureNumbers: (Boolean) -> Unit,
    onShowFingerings: (Boolean) -> Unit,
    onChordWindow: (Int) -> Unit,
    onPrevMeasure: () -> Unit,
    onNextMeasure: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val modes = listOf(PracticeMode.WAIT to "Wait", PracticeMode.PLAY to "Play")
        SingleChoiceSegmentedButtonRow {
            modes.forEachIndexed { i, (mode, label) ->
                SegmentedButton(
                    selected = ui.mode == mode,
                    onClick = { onMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                ) { Text(label) }
            }
        }
        MeasureNav(ui, onPrevMeasure, onNextMeasure)
        val hands = listOf(HandSelection.LEFT to "Trái", HandSelection.BOTH to "Cả hai", HandSelection.RIGHT to "Phải")
        SingleChoiceSegmentedButtonRow {
            hands.forEachIndexed { i, (h, label) ->
                SegmentedButton(
                    selected = ui.hands == h,
                    onClick = { onHands(h) },
                    shape = SegmentedButtonDefaults.itemShape(i, hands.size),
                ) { Text(label) }
            }
        }
        FilterChip(
            selected = true,
            onClick = onTempo,
            label = { Text(ui.tempo.label) },
            leadingIcon = { Icon(Icons.Default.Speed, null) },
        )
        FilterChip(
            selected = ui.loop != null,
            onClick = onLoop,
            label = { Text(ui.loop?.let { "Ô ${it.startMeasure + 1} → ${it.endMeasure + 1}" } ?: "Loop") },
            leadingIcon = { Icon(Icons.Default.Repeat, null) },
        )
        DisplayMenu(
            showMeasureNumbers = ui.showMeasureNumbers,
            showFingerings = ui.showFingerings,
            onShowMeasureNumbers = onShowMeasureNumbers,
            onShowFingerings = onShowFingerings,
        )
        ChordMenu(ui.chordWindowMs, onChordWindow)
        Spacer(Modifier.width(8.dp))
        RestartMenu(ui, onRestartBeginning, onRestartMeasure)
        if (ui.mode == PracticeMode.PLAY) {
            FilledIconButton(onClick = onTogglePlay) {
                Icon(if (ui.playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (ui.playing) "Tạm dừng" else "Bắt đầu")
            }
        }
    }
}

/** Nút "Hiển thị": bật/tắt số ô nhịp và số ngón tay trên sheet. */
@Composable
private fun DisplayMenu(
    showMeasureNumbers: Boolean,
    showFingerings: Boolean,
    onShowMeasureNumbers: (Boolean) -> Unit,
    onShowFingerings: (Boolean) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = showMeasureNumbers || showFingerings,
            onClick = { open = true },
            label = { Text("Hiển thị") },
            leadingIcon = { Icon(Icons.Default.Visibility, null) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Số ô nhịp") },
                leadingIcon = { Checkbox(checked = showMeasureNumbers, onCheckedChange = null) },
                onClick = { onShowMeasureNumbers(!showMeasureNumbers) },
            )
            DropdownMenuItem(
                text = { Text("Số ngón tay") },
                leadingIcon = { Checkbox(checked = showFingerings, onCheckedChange = null) },
                onClick = { onShowFingerings(!showFingerings) },
            )
        }
    }
}

/** ↻ Chơi lại: mở menu chọn về đầu ô đang tập hoặc về đầu bài (khi Loop: về đầu đoạn Loop). */
@Composable
private fun RestartMenu(ui: PlayerUiState, onBeginning: () -> Unit, onMeasure: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilledTonalIconButton(onClick = { open = true }) { Icon(Icons.Default.Refresh, "Chơi lại") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (ui.loop == null) {
                DropdownMenuItem(
                    text = { Text("Về đầu ô ${ui.currentMeasure + 1}") },
                    leadingIcon = { Icon(Icons.Default.Replay, null) },
                    onClick = { open = false; onMeasure() },
                )
                DropdownMenuItem(
                    text = { Text("Về đầu bài") },
                    leadingIcon = { Icon(Icons.Default.SkipPrevious, null) },
                    onClick = { open = false; onBeginning() },
                )
            } else {
                DropdownMenuItem(
                    text = { Text("Về đầu đoạn Loop (ô ${ui.loop.startMeasure + 1})") },
                    leadingIcon = { Icon(Icons.Default.Repeat, null) },
                    onClick = { open = false; onBeginning() },
                )
            }
        }
    }
}

/** ◀ Ô 5/7 ▶: chuyển ô nhịp để tập từng ô. Tắt khi đang Loop (Loop đã giới hạn đoạn tập). */
@Composable
private fun MeasureNav(ui: PlayerUiState, onPrev: () -> Unit, onNext: () -> Unit) {
    Row(
        Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.extraLarge),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onPrev, enabled = ui.canPrevMeasure) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Ô trước") }
        Text(
            if (ui.loop != null) "Loop" else "Ô ${ui.currentMeasure + 1}/${ui.measureCount}",
            style = MaterialTheme.typography.labelLarge,
            color = if (ui.loop != null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
        IconButton(onClick = onNext, enabled = ui.canNextMeasure) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Ô sau") }
    }
}

/** Nút "Hợp âm": chọn mức kiểm tra các nốt của hợp âm có được đánh cùng lúc không. */
@Composable
private fun ChordMenu(windowMs: Int, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = windowMs > 0,
            onClick = { open = true },
            label = { Text(if (windowMs > 0) "Hợp âm ≤ $windowMs ms" else "Hợp âm: tắt") },
            leadingIcon = { Icon(Icons.Default.Timer, null) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                "Các nốt của hợp âm phải đánh cùng lúc",
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ChordTiming.OPTIONS_MS.forEach { ms ->
                DropdownMenuItem(
                    text = { Text(chordOptionLabel(ms)) },
                    leadingIcon = { RadioButton(selected = ms == windowMs, onClick = null) },
                    onClick = { onSelect(ms); open = false },
                )
            }
        }
    }
}

private fun chordOptionLabel(ms: Int) = when (ms) {
    0 -> "Tắt (đánh lần lượt cũng được)"
    100 -> "Chặt: trong 100 ms"
    200 -> "Vừa: trong 200 ms"
    else -> "Dễ: trong $ms ms"
}

/** Dòng gợi ý: tay đang luyện, bước hiện tại / tổng, nốt cần bấm kèm tay. */
@Composable
private fun HintLine(hands: HandSelection, p: PracticeState, mode: PracticeMode, modifier: Modifier = Modifier) {
    val handLabel = when (hands) {
        HandSelection.BOTH -> "cả hai tay"
        HandSelection.LEFT -> "tay trái"
        HandSelection.RIGHT -> "tay phải"
    }
    val step = p.currentStep
    val text = when {
        p.finished -> "Xong bài!"
        step == null -> "Bài không có nốt nào cho $handLabel"
        else -> {
            val notes = step.notes.sortedByDescending { it.pitch }
                .joinToString(" + ") { noteName(it.pitch) + if (it.hand == Hand.LEFT) " (T)" else " (P)" }
            "Luyện $handLabel · bước ${p.stepIndex + 1}/${p.stepCount} · cần bấm: $notes"
        }
    }
    val late = p.chordLate && !p.finished && step != null
    Row(
        modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (late) {
                if (mode == PracticeMode.WAIT) "Hợp âm chưa cùng lúc: nhấc tay rồi đánh lại các nốt cùng một lúc"
                else "Hợp âm chưa cùng lúc"
            } else text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (late) LocalNoteColors.current.wrong else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (late) FontWeight.SemiBold else null,
            modifier = Modifier.weight(1f),
        )
        if (mode == PracticeMode.PLAY) {
            p.lastGrade?.let {
                Text(
                    if (it == Grade.PERFECT) "Hoàn hảo!" else "Tốt",
                    color = if (it == Grade.PERFECT) MaterialTheme.colorScheme.primary else LocalNoteColors.current.correct,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun ErrorBox(message: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
        Text(message, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
    }
}
