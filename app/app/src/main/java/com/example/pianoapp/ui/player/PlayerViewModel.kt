package com.example.pianoapp.ui.player

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.pianoapp.data.SettingsStore
import com.example.pianoapp.data.SongEntity
import com.example.pianoapp.data.SongRepository
import com.example.pianoapp.engine.ChordTiming
import com.example.pianoapp.engine.PlayModeEngine
import com.example.pianoapp.engine.PracticeEngine
import com.example.pianoapp.engine.PracticeMode
import com.example.pianoapp.engine.PracticeState
import com.example.pianoapp.engine.PracticeStats
import com.example.pianoapp.engine.TempoController
import com.example.pianoapp.engine.WaitModeEngine
import com.example.pianoapp.midi.MidiConnectionManager
import com.example.pianoapp.midi.NoteInput
import com.example.pianoapp.midi.nowMs
import com.example.pianoapp.score.model.HandSelection
import com.example.pianoapp.score.model.LoopRange
import com.example.pianoapp.score.model.MeasureNavigation
import com.example.pianoapp.score.model.Score
import com.example.pianoapp.score.model.StepBuilder
import com.example.pianoapp.score.parser.LoadedScore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class TempoUi(
    val displayBpm: Int = 120,
    val percent: Int = 100,
    val originalBpm: Int = 120,
    val minBpm: Int = 30,
    val maxBpm: Int = 180,
    val hasExplicitTempo: Boolean = true,
) {
    val label: String get() = "$displayBpm BPM ($percent%)"
}

/** Kiểu hiển thị ở màn chơi. */
enum class SheetViewMode { SHEET, FALL }

data class PlayerUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val title: String = "",
    val musicXml: String? = null,
    val mode: PracticeMode = PracticeMode.WAIT,
    val hands: HandSelection = HandSelection.BOTH,
    val tempo: TempoUi = TempoUi(),
    val loop: LoopRange? = null,
    val measureCount: Int = 0,
    val practice: PracticeState = PracticeState(),
    /** Play mode đã bấm bắt đầu và đang chạy */
    val playing: Boolean = false,
    /** Play mode đã bắt đầu (đang chạy hoặc tạm dừng) */
    val started: Boolean = false,
    val keyRange: IntRange = 36..83,
    /** Khuông bị làm mờ (tay không luyện) */
    val dimmedStaves: List<Int> = emptyList(),
    /** Thống kê khi chơi xong, để hiện màn hình tổng kết */
    val result: PracticeStats? = null,
    /** Tăng mỗi lần chơi lại để sheet xoá màu */
    val resetKey: Int = 0,
    /** Hiện số ô nhịp trên sheet */
    val showMeasureNumbers: Boolean = true,
    /** Hiện số ngón tay trên sheet */
    val showFingerings: Boolean = true,
    /** Hợp âm phải đánh cùng lúc trong khoảng này (ms); 0 = không kiểm tra */
    val chordWindowMs: Int = ChordTiming.DEFAULT_MS,
    /** Bắt đầu tập từ ô nhịp này (index từ 0), chọn bằng nút ◀ ▶. Không dùng khi đang Loop. */
    val fromMeasure: Int = 0,
    /** Ô nhịp đang tập (index từ 0), để hiện "Ô 5/7" giữa hai nút ◀ ▶ */
    val currentMeasure: Int = 0,
    val canPrevMeasure: Boolean = false,
    val canNextMeasure: Boolean = false,
    /** Khuông nhạc hoặc nốt rơi */
    val viewMode: SheetViewMode = SheetViewMode.SHEET,
    /** Các nốt của bài cho chế độ nốt rơi */
    val fallNotes: List<FallNote> = emptyList(),
    /** Phách bắt đầu của từng ô nhịp (vạch ô trong chế độ nốt rơi) */
    val measureStarts: List<Double> = emptyList(),
)

class PlayerViewModel(
    private val songId: Long,
    private val repository: SongRepository,
    private val midi: MidiConnectionManager,
    private val settings: SettingsStore,
) : ViewModel() {

    private val _ui = MutableStateFlow(PlayerUiState())
    val ui: StateFlow<PlayerUiState> = _ui

    private var song: SongEntity? = null
    private var score: Score? = null
    private var tempo: TempoController? = null
    private var engine: PracticeEngine? = null
    private var engineJob: Job? = null
    private var tickJob: Job? = null

    init {
        viewModelScope.launch { load() }
        viewModelScope.launch {
            midi.noteInputs.collect { engine?.onInput(it) }
        }
        viewModelScope.launch {
            settings.showMeasureNumbers.collect { show -> _ui.update { it.copy(showMeasureNumbers = show) } }
        }
        viewModelScope.launch {
            settings.showFingerings.collect { show -> _ui.update { it.copy(showFingerings = show) } }
        }
        viewModelScope.launch {
            settings.viewMode.collect { v ->
                val mode = runCatching { SheetViewMode.valueOf(v) }.getOrDefault(SheetViewMode.SHEET)
                _ui.update { it.copy(viewMode = mode) }
            }
        }
        viewModelScope.launch {
            settings.chordWindowMs.collect { ms ->
                val changed = ms != _ui.value.chordWindowMs
                _ui.update { it.copy(chordWindowMs = ms) }
                if (changed) rebuildEngine() // engine đọc khoảng thời gian lúc tạo
            }
        }
    }

    private suspend fun load() {
        val s = repository.getSong(songId)
        if (s == null) {
            _ui.update { it.copy(loading = false, error = "Không tìm thấy bài") }
            return
        }
        song = s
        val loaded: LoadedScore = try {
            repository.loadScore(s)
        } catch (e: Exception) {
            _ui.update { it.copy(loading = false, error = e.message ?: "Không đọc được bài", title = s.title) }
            return
        }
        repository.markPlayed(s.id)
        val sc = loaded.score
        score = sc
        tempo = TempoController(sc.tempoMap, s.tempoRatio)
        val hands = runCatching { HandSelection.valueOf(s.hands) }.getOrDefault(HandSelection.BOTH)
        val loop = if (s.loopStart != null && s.loopEnd != null && s.loopEnd < sc.measures.size && s.loopStart <= s.loopEnd) {
            LoopRange(s.loopStart, s.loopEnd)
        } else null

        _ui.update {
            it.copy(
                loading = false,
                title = s.title,
                musicXml = loaded.musicXml,
                hands = hands,
                loop = loop,
                measureCount = sc.measures.size,
                keyRange = keyboardRange(sc.minPitch, sc.maxPitch),
                dimmedStaves = dimmedFor(sc, hands),
                fallNotes = fallNotesFor(sc),
                measureStarts = sc.measures.map { m -> m.startBeat },
            )
        }
        updateTempoUi()
        rebuildEngine()
    }

    // ------------------------------------------------------------------ Điều khiển

    fun setMode(mode: PracticeMode) {
        if (mode == _ui.value.mode) return
        _ui.update { it.copy(mode = mode) }
        rebuildEngine()
    }

    /** Đổi tay thì bài bắt đầu lại từ bước đầu. */
    fun setHands(hands: HandSelection) {
        val sc = score ?: return
        if (hands == _ui.value.hands) return
        _ui.update { it.copy(hands = hands, dimmedStaves = dimmedFor(sc, hands)) }
        saveSettings()
        rebuildEngine()
    }

    fun setLoop(loop: LoopRange?) {
        _ui.update { it.copy(loop = loop, fromMeasure = 0) }
        saveSettings()
        rebuildEngine()
    }

    fun setBpm(bpm: Int) = changeTempo { it.setBpm(bpm.toDouble()); it.ratio }
    fun adjustBpm(delta: Int) = changeTempo { it.adjustBpm(delta); it.ratio }
    fun setRatio(ratio: Double) = changeTempo { it.setRatio(ratio); it.ratio }
    fun resetTempo() = changeTempo { it.reset(); it.ratio }

    private fun changeTempo(apply: (TempoController) -> Double) {
        val t = tempo ?: return
        val playEngine = engine as? PlayModeEngine
        if (playEngine != null && playEngine.isStarted) {
            // Đổi tempo khi đang chạy: giữ nguyên vị trí trong bài
            val sc = score ?: return
            val newRatio = apply(TempoController(sc.tempoMap, t.ratio))
            playEngine.changeRatio(newRatio, nowMs())
        } else {
            apply(t)
        }
        updateTempoUi()
        saveSettings()
    }

    /** Chơi lại từ chỗ bắt đầu hiện tại (ô đã chọn bằng ◀ ▶, hoặc đầu bài / đầu đoạn Loop). Dùng sau màn tổng kết. */
    fun restart() = rebuildEngine()

    /** ↻ "Về đầu bài": tập lại từ ô đầu tiên (khi đang Loop là đầu đoạn Loop). */
    fun restartFromBeginning() {
        _ui.update { it.copy(fromMeasure = 0) }
        rebuildEngine()
    }

    /** ↻ "Về đầu ô": tập lại từ đầu ô nhịp con trỏ đang đứng. */
    fun restartCurrentMeasure() {
        if (_ui.value.loop != null) return restartFromBeginning()
        _ui.update { it.copy(fromMeasure = it.currentMeasure) }
        rebuildEngine()
    }

    /** ◀: sang ô nhịp trước (có nốt của tay đang luyện) và tập từ đó. */
    fun previousMeasure() = jumpMeasure { measures, cur -> MeasureNavigation.previous(measures, cur) }

    /** ▶: sang ô nhịp sau (có nốt của tay đang luyện) và tập từ đó. */
    fun nextMeasure() = jumpMeasure { measures, cur -> MeasureNavigation.next(measures, cur) }

    private fun jumpMeasure(pick: (List<Int>, Int) -> Int?) {
        val sc = score ?: return
        val state = _ui.value
        if (state.loop != null) return
        val measures = MeasureNavigation.playableMeasures(StepBuilder.build(sc, state.hands))
        val target = pick(measures, state.currentMeasure) ?: return
        _ui.update { it.copy(fromMeasure = target) }
        rebuildEngine()
    }

    private fun measureNavFor(sc: Score, state: PlayerUiState, ps: PracticeState): Triple<Int, Boolean, Boolean> {
        val measures = MeasureNavigation.playableMeasures(StepBuilder.build(sc, state.hands))
        // Xong bài thì coi như đứng sau ô cuối: ◀ về ô cuối
        val current = ps.currentStep?.measureIndex ?: if (ps.finished) sc.measures.size else state.fromMeasure
        val enabled = state.loop == null
        return Triple(
            current.coerceAtMost(sc.measures.size - 1),
            enabled && MeasureNavigation.previous(measures, current) != null,
            enabled && MeasureNavigation.next(measures, current) != null,
        )
    }

    /** Play mode: bắt đầu / tạm dừng / chạy tiếp. */
    fun togglePlay() {
        val e = engine as? PlayModeEngine ?: return
        val now = nowMs()
        when {
            !e.isStarted || e.state.value.finished -> { e.start(now); startTicking(e) }
            e.isPaused -> { e.resume(now); startTicking(e) }
            else -> { e.pause(now); tickJob?.cancel() }
        }
        _ui.update { it.copy(playing = e.isStarted && !e.isPaused, started = e.isStarted) }
    }

    fun onVirtualNote(pitch: Int, on: Boolean) {
        engine?.onInput(NoteInput(pitch, if (on) 100 else 0, on, nowMs()))
    }

    fun dismissResult() = _ui.update { it.copy(result = null) }

    /** Đổi giữa khuông nhạc và nốt rơi; lưu lại cho mọi bài. */
    fun setViewMode(mode: SheetViewMode) {
        _ui.update { it.copy(viewMode = mode) }
        viewModelScope.launch { settings.setViewMode(mode.name) }
    }

    /** Vị trí phát hiện tại (phách) của Play mode, cho nốt rơi; null ở Wait mode. */
    fun playPositionBeat(): Double? = (engine as? PlayModeEngine)?.positionBeat(nowMs())

    /** Bật/tắt số ô nhịp trên sheet; lưu lại cho mọi bài. */
    fun setShowMeasureNumbers(show: Boolean) {
        viewModelScope.launch { settings.setShowMeasureNumbers(show) }
    }

    /** Bật/tắt số ngón tay trên sheet; lưu lại cho mọi bài. */
    fun setShowFingerings(show: Boolean) {
        viewModelScope.launch { settings.setShowFingerings(show) }
    }

    /** Đổi mức kiểm tra hợp âm cùng lúc; lưu cho mọi bài, bài chạy lại từ đầu. */
    fun setChordWindowMs(ms: Int) {
        viewModelScope.launch { settings.setChordWindowMs(ms) }
    }

    fun onSheetLoaded(osmdSteps: Int) {
        val expected = score?.cursorBeats?.size ?: return
        if (osmdSteps != expected) {
            Log.w(TAG, "Số bước con trỏ OSMD ($osmdSteps) khác số bước của engine ($expected): con trỏ có thể lệch")
        }
    }

    fun onSheetError(message: String) = _ui.update { it.copy(error = "Không vẽ được sheet: $message") }

    override fun onCleared() {
        tickJob?.cancel()
        engineJob?.cancel()
    }

    // ------------------------------------------------------------------ Nội bộ

    private fun rebuildEngine() {
        val sc = score ?: return
        val t = tempo ?: return
        val state = _ui.value
        tickJob?.cancel()
        engineJob?.cancel()

        val allSteps = StepBuilder.build(sc, state.hands, state.loop)
        val steps = if (state.loop == null) MeasureNavigation.startingFrom(allSteps, state.fromMeasure) else allSteps
        val newEngine: PracticeEngine = when (state.mode) {
            PracticeMode.WAIT -> WaitModeEngine(steps, loop = state.loop != null, chordWindowMs = state.chordWindowMs.toDouble())
            PracticeMode.PLAY -> PlayModeEngine(
                steps = steps,
                tempo = t,
                endBeat = state.loop?.let { sc.measures[it.endMeasure].let { m -> m.startBeat + m.lengthBeats } }
                    ?: allSteps.flatMap { it.notes }.maxOfOrNull { it.startBeat + it.durationBeats }
                    ?: sc.totalBeats,
                loop = state.loop != null,
                chordWindowMs = state.chordWindowMs.toDouble(),
            )
        }
        engine = newEngine
        _ui.update { it.copy(playing = false, started = false, result = null, resetKey = it.resetKey + 1) }

        engineJob = viewModelScope.launch {
            var wasFinished = false
            newEngine.state.collect { ps ->
                val justFinished = ps.finished && !wasFinished && ps.stepCount > 0
                wasFinished = ps.finished
                _ui.update {
                    val (curMeasure, canPrev, canNext) = measureNavFor(sc, it, ps)
                    it.copy(
                        currentMeasure = curMeasure,
                        canPrevMeasure = canPrev,
                        canNextMeasure = canNext,
                        practice = ps,
                        playing = if (ps.finished) false else it.playing,
                        result = if (justFinished) ps.stats else it.result,
                    )
                }
                if (justFinished) tickJob?.cancel()
            }
        }
    }

    private fun startTicking(e: PlayModeEngine) {
        tickJob?.cancel()
        tickJob = viewModelScope.launch {
            while (isActive) {
                e.tick(nowMs())
                delay(16)
            }
        }
    }

    private fun updateTempoUi() {
        val t = tempo ?: return
        val sc = score ?: return
        val shown = t
        _ui.update {
            it.copy(
                tempo = TempoUi(
                    displayBpm = shown.displayBpm,
                    percent = shown.percent,
                    originalBpm = Math.round(shown.originalBpm).toInt(),
                    minBpm = shown.minBpm,
                    maxBpm = shown.maxBpm,
                    hasExplicitTempo = sc.tempoMap.hasExplicitTempo,
                ),
            )
        }
    }

    private fun saveSettings() {
        val s = song ?: return
        val t = tempo ?: return
        val state = _ui.value
        viewModelScope.launch { repository.saveSettings(s.id, t.ratio, state.hands, state.loop) }
    }

    /** Gắn mỗi nốt với bước con trỏ có cùng thời điểm bắt đầu, để tô màu theo [PracticeState.marks]. */
    private fun fallNotesFor(sc: Score): List<FallNote> = sc.notes.map { n ->
        FallNote(n.pitch, n.startBeat, n.durationBeats, n.hand, StepBuilder.cursorIndexFor(sc.cursorBeats, n.startBeat))
    }

    private fun dimmedFor(sc: Score, hands: HandSelection): List<Int> =
        sc.staffHands.mapIndexedNotNull { i, hand -> if (hands.includes(hand)) null else i }

    private companion object {
        const val TAG = "PlayerViewModel"
    }
}
