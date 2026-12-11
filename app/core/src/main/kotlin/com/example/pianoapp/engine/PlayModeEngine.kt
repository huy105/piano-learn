package com.example.pianoapp.engine

import com.example.pianoapp.midi.NoteInput
import com.example.pianoapp.score.model.Step
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

/**
 * Play mode: sheet chạy theo tempo, chấm điểm theo độ đúng nhịp.
 *
 * - Mỗi bước có thời điểm mong đợi (theo [TempoController], có tính tempo map).
 * - Nốt đến trong ±[PERFECT_MS] là Hoàn hảo, trong ±[GOOD_MS] là Tốt, ngoài ra tính là sai.
 * - Bước trôi qua quá [GOOD_MS] mà nốt chưa được bấm thì tính là trượt.
 * - Có loop: tới `endBeat` thì quay về bước đầu, chạy liền mạch.
 *
 * Engine không tự chạy đồng hồ: UI gọi [tick] khoảng 60 lần/giây và truyền thời gian
 * (cùng đồng hồ với [NoteInput.timeMs]). Nhờ vậy test được mà không cần thời gian thật.
 *
 * @param endBeat beat kết thúc bài hoặc kết thúc đoạn loop
 * @param leadInBeats số phách chờ trước nốt đầu tiên
 */
class PlayModeEngine(
    private val steps: List<Step>,
    private val tempo: TempoController,
    private val endBeat: Double,
    private val loop: Boolean = false,
    private val leadInBeats: Double = 2.0,
) : PracticeEngine {

    private val originBeat = steps.firstOrNull()?.startBeat ?: 0.0
    private val totalNotesPerPass = steps.sumOf { it.notes.size }

    private var startMs = 0.0
    private var pausedAtMs: Double? = null
    private var started = false

    private val matched = Array(steps.size) { mutableSetOf<Int>() }
    private val missChecked = BooleanArray(steps.size)

    private val _state = MutableStateFlow(initialState())
    override val state: StateFlow<PracticeState> = _state

    private fun initialState() = PracticeState(
        mode = PracticeMode.PLAY,
        stepCount = steps.size,
        currentStep = steps.firstOrNull(),
        targetPitches = steps.firstOrNull()?.pitches.orEmpty(),
        stats = PracticeStats(totalNotes = totalNotesPerPass),
        finished = steps.isEmpty(),
        cursorIndex = steps.firstOrNull()?.cursorIndex ?: 0,
        isRunning = false,
    )

    override fun reset() {
        started = false
        pausedAtMs = null
        matched.forEach { it.clear() }
        missChecked.fill(false)
        _state.value = initialState()
    }

    val isStarted: Boolean get() = started
    val isPaused: Boolean get() = pausedAtMs != null

    fun start(nowMs: Double) {
        if (steps.isEmpty()) return
        reset()
        started = true
        startMs = nowMs
        _state.value = _state.value.copy(isRunning = true)
    }

    fun pause(nowMs: Double) {
        if (!started || pausedAtMs != null) return
        pausedAtMs = nowMs
        _state.value = _state.value.copy(isRunning = false)
    }

    fun resume(nowMs: Double) {
        val p = pausedAtMs ?: return
        startMs += nowMs - p
        pausedAtMs = null
        _state.value = _state.value.copy(isRunning = true)
    }

    /** Đổi tempo khi đang chạy mà không nhảy vị trí. */
    fun changeRatio(ratio: Double, nowMs: Double) {
        val t = pausedAtMs ?: nowMs
        val beat = if (started) beatAt(t) else null
        tempo.setRatio(ratio)
        if (beat != null) startMs = t - songMs(beat)
    }

    /** ms (tính từ lúc bấm bắt đầu) tại đó tới `beat`. */
    private fun songMs(beat: Double): Double =
        tempo.beatToMs(beat) - tempo.beatToMs(originBeat) + leadInMs()

    private fun leadInMs(): Double = leadInBeats * tempo.msPerBeatAt(originBeat)

    fun beatAt(nowMs: Double): Double {
        val elapsed = nowMs - startMs - leadInMs()
        return if (elapsed < 0) originBeat + elapsed / tempo.msPerBeatAt(originBeat)
        else tempo.msToBeat(elapsed + tempo.beatToMs(originBeat))
    }

    private fun expectedMs(i: Int) = songMs(steps[i].startBeat)

    fun tick(nowMs: Double) {
        if (!started || pausedAtMs != null || _state.value.finished) return
        val elapsed = nowMs - startMs
        var s = _state.value
        var stats = s.stats

        // Trượt: bước đã qua cửa sổ chấm mà còn nốt chưa bấm
        for (i in steps.indices) {
            if (missChecked[i]) continue
            if (expectedMs(i) + GOOD_MS < elapsed) {
                missChecked[i] = true
                stats = stats.copy(missed = stats.missed + (steps[i].pitches - matched[i]).size)
            } else if (expectedMs(i) > elapsed) break
        }

        // Hết bài / hết đoạn loop
        if (beatAt(nowMs) >= endBeat && missChecked.all { it }) {
            if (loop) {
                startMs = nowMs - songMs(originBeat)
                matched.forEach { it.clear() }
                missChecked.fill(false)
                stats = stats.copy(totalNotes = stats.totalNotes + totalNotesPerPass)
            } else {
                _state.value = s.copy(stats = stats, finished = true, isRunning = false, currentStep = null, targetPitches = emptySet())
                return
            }
        }

        // Con trỏ tới bước khi còn [CURSOR_LEAD_MS] nữa là tới thời điểm của bước
        val elapsedNow = nowMs - startMs
        var idx = 0
        for (i in steps.indices) if (expectedMs(i) - CURSOR_LEAD_MS <= elapsedNow) idx = i else break
        val step = steps[idx]
        s = s.copy(
            stepIndex = idx,
            currentStep = step,
            targetPitches = step.pitches,
            correctPitches = matched[idx].toSet(),
            cursorIndex = step.cursorIndex,
            stats = stats,
        )
        _state.value = s
    }

    override fun onInput(input: NoteInput) {
        val s = _state.value
        if (!input.isOn) {
            _state.value = s.copy(heldPitches = s.heldPitches - input.pitch, wrongPitches = s.wrongPitches - input.pitch)
            return
        }
        val held = s.heldPitches + input.pitch
        if (!started || pausedAtMs != null || s.finished) {
            _state.value = s.copy(heldPitches = held)
            return
        }
        val elapsed = input.timeMs - startMs
        var best = -1
        var bestDiff = Double.MAX_VALUE
        for (i in steps.indices) {
            val diff = abs(expectedMs(i) - elapsed)
            if (expectedMs(i) - GOOD_MS > elapsed) break
            if (diff <= GOOD_MS && input.pitch in steps[i].pitches && input.pitch !in matched[i] && diff < bestDiff) {
                best = i; bestDiff = diff
            }
        }
        if (best >= 0) {
            matched[best] += input.pitch
            val grade = if (bestDiff <= PERFECT_MS) Grade.PERFECT else Grade.GOOD
            val st = s.stats
            _state.value = s.copy(
                heldPitches = held,
                lastGrade = grade,
                correctPitches = if (best == s.stepIndex) matched[best].toSet() else s.correctPitches,
                stats = st.copy(
                    correct = st.correct + 1,
                    perfect = st.perfect + if (grade == Grade.PERFECT) 1 else 0,
                    good = st.good + if (grade == Grade.GOOD) 1 else 0,
                ),
            )
        } else {
            _state.value = s.copy(
                heldPitches = held,
                wrongPitches = s.wrongPitches + input.pitch,
                stats = s.stats.copy(wrong = s.stats.wrong + 1),
            )
        }
    }

    companion object {
        const val PERFECT_MS = 80.0
        const val GOOD_MS = 200.0
        const val CURSOR_LEAD_MS = 100.0
    }
}
