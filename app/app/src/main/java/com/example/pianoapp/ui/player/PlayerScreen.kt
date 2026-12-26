package com.example.pianoapp.ui.player

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Checkbox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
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
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedIconButton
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
import androidx.compose.runtime.LaunchedEffect
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pianoapp.AppContainer
import com.example.pianoapp.data.SavedRecording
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
    val vm = rememberViewModel(key = "player-$songId") {
        PlayerViewModel(songId, container.repository, container.midi, container.settings, container.recordings, container.appScope)
    }
    val ui by vm.ui.collectAsStateWithLifecycle()
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var showCompare by remember { mutableStateOf(false) }
    val midiState by container.midi.state.collectAsStateWithLifecycle()
    val noteColors = LocalNoteColors.current
    var showTempo by remember { mutableStateOf(false) }
    var showLoop by remember { mutableStateOf(false) }
    // Bàn phím và nốt rơi dùng chung vị trí cuộn để thanh rơi thẳng hàng với phím
    val keyScroll = rememberScrollState()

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
                    onViewMode = vm::setViewMode,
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
                    onToggleRecording = vm::toggleRecording,
                    onOpenRecording = vm::openRecording,
                    onDeleteAll = { confirmDeleteAll = true },
                    onCompare = { showCompare = true },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ui.recordingSeconds?.let { RecordingBar(it, ui.recordedNotes) }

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
                    if (ui.viewMode == SheetViewMode.FALL) {
                        FallingNotes(
                            range = ui.keyRange,
                            notes = ui.fallNotes,
                            measureStarts = ui.measureStarts,
                            hands = ui.hands,
                            practice = p,
                            scroll = keyScroll,
                            playPosition = if (ui.mode == PracticeMode.PLAY) ({ vm.playPositionBeat() ?: 0.0 }) else null,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else ui.musicXml?.let { xml ->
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
                    scroll = keyScroll,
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
    // Hết bài khi đang ghi: xem tổng kết trước, đóng lại thì tới bản ghi
    val activityContext = LocalContext.current
    ui.openRecording?.takeIf { ui.result == null }?.let { recording ->
        // Lượt liền trước cùng chế độ và cùng tay, để so tiến bộ
        val previous = ui.recordings.dropWhile { it !== recording }.drop(1).firstOrNull { comparable(it, recording) }
        RecordingDialog(
            recording,
            previous = previous,
            measureCount = ui.measureCount,
            onShare = { container.recordings.share(activityContext, recording) },
            onDelete = { vm.deleteRecording(recording) },
            onDismiss = { vm.openRecording(null) },
        )
    }
    // Mở một bản ghi từ bảng so sánh thì đóng lại sẽ quay về bảng
    if (showCompare && ui.openRecording == null) {
        CompareDialog(ui.recordings, onOpen = vm::openRecording, onDismiss = { showCompare = false })
    }
    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text("Xoá tất cả bản ghi?") },
            text = { Text("${ui.recordings.size} bản ghi của bài này sẽ bị xoá và không lấy lại được. File đã chia sẻ ra ngoài vẫn còn.") },
            confirmButton = {
                TextButton(onClick = { confirmDeleteAll = false; vm.deleteAllRecordings() }) {
                    Text("Xoá tất cả", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text("Huỷ") } },
        )
    }
    ui.recordingMessage?.let { message ->
        LaunchedEffect(message) {
            Toast.makeText(activityContext, message, Toast.LENGTH_LONG).show()
            vm.dismissRecordingMessage()
        }
    }
}

/**
 * Thanh điều khiển gọn một dòng (theo theme-preview.html, phần 6):
 * Wait/Play · ◀ Ô x/y ▶ · tempo · khuông nhạc/nốt rơi · tay ... ⋯ · ↻ · ▶/⏸.
 * Các tuỳ chọn ít dùng (Loop, mức hợp âm, hiển thị số ô nhịp / số ngón tay) nằm trong menu ⋯.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Controls(
    ui: PlayerUiState,
    onMode: (PracticeMode) -> Unit,
    onHands: (HandSelection) -> Unit,
    onViewMode: (SheetViewMode) -> Unit,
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
    onToggleRecording: () -> Unit,
    onOpenRecording: (SavedRecording) -> Unit,
    onDeleteAll: () -> Unit,
    onCompare: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val modes = listOf(PracticeMode.WAIT to "Wait", PracticeMode.PLAY to "Play")
            SingleChoiceSegmentedButtonRow {
                modes.forEachIndexed { i, (mode, label) ->
                    SegmentedButton(
                        selected = ui.mode == mode,
                        onClick = { onMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                        icon = {},
                    ) { Text(label) }
                }
            }
            MeasureNav(ui, onPrevMeasure, onNextMeasure)
            FilterChip(
                selected = true,
                onClick = onTempo,
                label = { Text("${ui.tempo.displayBpm} · ${ui.tempo.percent}%") },
                leadingIcon = { Icon(Icons.Default.Speed, "Tempo") },
            )
            val views = listOf(
                Triple(SheetViewMode.SHEET, Icons.Default.LibraryMusic, "Khuông nhạc"),
                Triple(SheetViewMode.FALL, Icons.Default.VerticalAlignBottom, "Nốt rơi"),
            )
            SingleChoiceSegmentedButtonRow {
                views.forEachIndexed { i, (mode, icon, label) ->
                    SegmentedButton(
                        selected = ui.viewMode == mode,
                        onClick = { onViewMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(i, views.size),
                        icon = {},
                    ) { Icon(icon, label) }
                }
            }
            val hands = listOf(HandSelection.LEFT to "Trái", HandSelection.BOTH to "2 tay", HandSelection.RIGHT to "Phải")
            SingleChoiceSegmentedButtonRow {
                hands.forEachIndexed { i, (h, label) ->
                    SegmentedButton(
                        selected = ui.hands == h,
                        onClick = { onHands(h) },
                        shape = SegmentedButtonDefaults.itemShape(i, hands.size),
                        icon = {},
                    ) { Text(label) }
                }
            }
        }
        Spacer(Modifier.width(4.dp))
        MoreMenu(ui, onLoop, onChordWindow, onShowMeasureNumbers, onShowFingerings, onOpenRecording, onDeleteAll, onCompare)
        Spacer(Modifier.width(4.dp))
        RestartMenu(ui, onRestartBeginning, onRestartMeasure)
        RecordButton(recording = ui.recordingSeconds != null, onClick = onToggleRecording)
        if (ui.mode == PracticeMode.PLAY) {
            FilledIconButton(onClick = onTogglePlay) {
                Icon(if (ui.playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (ui.playing) "Tạm dừng" else "Bắt đầu")
            }
        }
    }
}

/**
 * Menu ⋯: Loop đoạn, mức kiểm tra hợp âm cùng lúc, hiển thị số ô nhịp / số ngón tay.
 * Có chấm cam khi đang bật Loop hoặc mức hợp âm khác mặc định, để không quên tuỳ chọn đang bật.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreMenu(
    ui: PlayerUiState,
    onLoop: () -> Unit,
    onChordWindow: (Int) -> Unit,
    onShowMeasureNumbers: (Boolean) -> Unit,
    onShowFingerings: (Boolean) -> Unit,
    onOpenRecording: (SavedRecording) -> Unit,
    onDeleteAll: () -> Unit,
    onCompare: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val flagged = ui.loop != null || ui.chordWindowMs != ChordTiming.DEFAULT_MS
    Box {
        // Viền như các nút khác trên thanh, để không chìm vào nền ở giao diện tối
        OutlinedIconButton(
            onClick = { open = true },
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        ) {
            BadgedBox(badge = { if (flagged) Badge(containerColor = MaterialTheme.colorScheme.primary) }) {
                Icon(Icons.Default.MoreHoriz, "Tuỳ chọn khác")
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MenuHeader("Loop đoạn")
            DropdownMenuItem(
                text = { Text(ui.loop?.let { "Ô ${it.startMeasure + 1} → ${it.endMeasure + 1}" } ?: "Tắt") },
                leadingIcon = { Icon(Icons.Default.Repeat, null) },
                trailingIcon = { Text("Chọn…", color = MaterialTheme.colorScheme.primary) },
                onClick = { open = false; onLoop() },
            )
            HorizontalDivider()
            MenuHeader("Hợp âm phải đánh cùng lúc")
            ChordTiming.OPTIONS_MS.forEach { ms ->
                DropdownMenuItem(
                    text = { Text(chordOptionLabel(ms)) },
                    leadingIcon = { RadioButton(selected = ms == ui.chordWindowMs, onClick = null) },
                    onClick = { onChordWindow(ms); open = false },
                )
            }
            HorizontalDivider()
            MenuHeader("Hiển thị trên khuông")
            DropdownMenuItem(
                text = { Text("Số ô nhịp") },
                leadingIcon = { Checkbox(checked = ui.showMeasureNumbers, onCheckedChange = null) },
                onClick = { onShowMeasureNumbers(!ui.showMeasureNumbers) },
            )
            DropdownMenuItem(
                text = { Text("Số ngón tay") },
                leadingIcon = { Checkbox(checked = ui.showFingerings, onCheckedChange = null) },
                onClick = { onShowFingerings(!ui.showFingerings) },
            )
            HorizontalDivider()
            MenuHeader("Bản ghi gần đây")
            if (ui.recordings.isEmpty()) {
                DropdownMenuItem(text = { Text("Chưa có bản ghi") }, enabled = false, onClick = {})
            }
            ui.recordings.take(5).forEach { recording ->
                DropdownMenuItem(
                    text = { Text(recordingLabel(recording)) },
                    onClick = { open = false; onOpenRecording(recording) },
                )
            }
            if (ui.recordings.isNotEmpty()) {
                DropdownMenuItem(
                    text = { Text("So sánh các bản ghi") },
                    onClick = { open = false; onCompare() },
                )
                DropdownMenuItem(
                    text = { Text("Xoá tất cả bản ghi (${ui.recordings.size})", color = MaterialTheme.colorScheme.error) },
                    onClick = { open = false; onDeleteAll() },
                )
            }
        }
    }
}

@Composable
private fun MenuHeader(text: String) {
    Text(
        text,
        Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** ● bắt đầu ghi phần đánh, ■ dừng. */
@Composable
private fun RecordButton(recording: Boolean, onClick: () -> Unit) {
    val red = LocalNoteColors.current.wrong
    OutlinedIconButton(
        onClick = onClick,
        border = BorderStroke(1.dp, if (recording) red else MaterialTheme.colorScheme.outline),
        colors = IconButtonDefaults.outlinedIconButtonColors(
            containerColor = if (recording) red else Color.Transparent,
            contentColor = if (recording) Color.White else red,
        ),
    ) {
        Icon(
            if (recording) Icons.Default.Stop else Icons.Default.FiberManualRecord,
            if (recording) "Dừng ghi" else "Ghi phần đánh",
        )
    }
}

/** ↻ Chơi lại: mở menu chọn về đầu ô đang tập hoặc về đầu bài (khi Loop: về đầu đoạn Loop). */
@Composable
private fun RestartMenu(ui: PlayerUiState, onBeginning: () -> Unit, onMeasure: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        // Nền primaryContainer: cam nhạt ở giao diện sáng, cam đậm ở giao diện tối (khác hẳn nút ⋯ và nền)
        FilledTonalIconButton(
            onClick = { open = true },
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
        ) { Icon(Icons.Default.Refresh, "Chơi lại") }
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
