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
 * - Kiểm tra hợp âm cùng lúc ([chordWindowMs] > 0): nốt của hợp âm đến muộn hơn [chordWindowMs] so với nốt
 *   đầu tiên của hợp âm đó thì tính là sai (dù vẫn trong cửa sổ nhịp ±[GOOD_MS]).
 * - Có loop: tới `endBeat` thì chờ [loopGapMs] rồi quay về bước đầu. Trong lúc chờ vẫn giữ màu xanh/đỏ
 *   của lượt vừa xong, tới gần nốt đầu của lượt mới mới xoá.
 *
 * Engine không tự chạy đồng hồ: UI gọi [tick] khoảng 60 lần/giây và truyền thời gian
 * (cùng đồng hồ với [NoteInput.timeMs]). Nhờ vậy test được mà không cần thời gian thật.
 *
 * @param endBeat beat kết thúc bài hoặc kết thúc đoạn loop
 * @param leadInBeats số phách chờ trước nốt đầu tiên
 * @param chordWindowMs khoảng thời gian cho phép giữa nốt đầu và nốt cuối của hợp âm; 0 = không kiểm tra
 * @param loopGapMs thời gian nghỉ giữa hai lượt loop (ms), tính đến lúc nốt đầu của lượt mới chạm vạch
 */
class PlayModeEngine(
    private val steps: List<Step>,
    private val tempo: TempoController,
    private val endBeat: Double,
    private val loop: Boolean = false,
    private val leadInBeats: Double = 2.0,
    private val chordWindowMs: Double = 0.0,
    private val loopGapMs: Double = DEFAULT_LOOP_GAP_MS,
) : PracticeEngine {

    private val originBeat = steps.firstOrNull()?.startBeat ?: 0.0
    private val totalNotesPerPass = steps.sumOf { it.notes.size }

    private var startMs = 0.0
    private var pausedAtMs: Double? = null
    private var started = false
    /** Đang nghỉ giữa hai lượt loop: còn giữ màu của lượt trước. */
    private var keepLastPassMarks = false

    private val matched = Array(steps.size) { mutableSetOf<Int>() }
    private val missChecked = BooleanArray(steps.size)
    private val firstMatchMs = arrayOfNulls<Double>(steps.size)
    private val chordLateCounted = BooleanArray(steps.size)
    /** Nốt của hợp âm đến muộn: đã khớp (không tính trượt) nhưng không tô xanh. */
    private val late = Array(steps.size) { mutableSetOf<Int>() }

    private val log = mutableListOf<Judgement>()
    private var pass = 0

    override fun judgements(): List<Judgement> = log.toList()

    private fun greenOf(i: Int): Set<Int> = matched[i] - late[i]

    private fun clearPass() {
        matched.forEach { it.clear() }
        missChecked.fill(false)
        firstMatchMs.fill(null)
        chordLateCounted.fill(false)
        late.forEach { it.clear() }
    }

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
        keepLastPassMarks = false
        pausedAtMs = null
        clearPass()
        log.clear()
        pass = 0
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

    /**
     * Vị trí hiện tại trong bài (phách), dùng cho chế độ nốt rơi.
     * Chưa bắt đầu: đứng trước nốt đầu [leadInBeats] phách. Đang tạm dừng: đứng yên.
     */
    fun positionBeat(nowMs: Double): Double =
        if (!started) originBeat - leadInBeats else beatAt(pausedAtMs ?: nowMs)

    fun beatAt(nowMs: Double): Double {
        val elapsed = nowMs - startMs - leadInMs()
        return if (elapsed < 0) originBeat + elapsed / tempo.msPerBeatAt(originBeat)
        else tempo.msToBeat(elapsed + tempo.beatToMs(originBeat))
    }

    private fun expectedMs(i: Int) = songMs(steps[i].startBeat)

    /** Thời gian giữ nốt theo bản nhạc ở tempo hiện tại. */
    private fun durationMs(step: Step, pitch: Int): Double {
        val beats = step.notes.first { it.pitch == pitch }.durationBeats
        return tempo.beatToMs(step.startBeat + beats) - tempo.beatToMs(step.startBeat)
    }

    fun tick(nowMs: Double) {
        if (!started || pausedAtMs != null || _state.value.finished) return
        val elapsed = nowMs - startMs
        var s = _state.value
        var stats = s.stats
        var marks = s.marks

        // Trượt: bước đã qua cửa sổ chấm mà còn nốt chưa bấm
        for (i in steps.indices) {
            if (missChecked[i]) continue
            if (expectedMs(i) + GOOD_MS < elapsed) {
                missChecked[i] = true
                val missed = steps[i].pitches - matched[i]
                stats = stats.copy(missed = stats.missed + missed.size)
                missed.forEach { log += steps[i].judge(pass, it, JudgementResult.MISSED, nowMs) }
                // Bước đã hết cửa sổ chấm: cố định màu (đúng = xanh; muộn hợp âm hoặc trượt = đỏ)
                val green = greenOf(i)
                marks = marks + (steps[i].cursorIndex to steps[i].pitches.associateWith {
                    if (it in green) NoteMark.CORRECT else NoteMark.WRONG
                })
            } else if (expectedMs(i) > elapsed) break
        }

        // Hết bài / hết đoạn loop
        if (beatAt(nowMs) >= endBeat && missChecked.all { it }) {
            if (loop) {
                // Nghỉ [loopGapMs] rồi nốt đầu của lượt mới mới tới vạch
                startMs = nowMs - songMs(originBeat) + loopGapMs
                clearPass()
                pass++
                keepLastPassMarks = true // giữ màu lượt vừa xong trong lúc nghỉ
                stats = stats.copy(totalNotes = stats.totalNotes + totalNotesPerPass)
            } else {
                _state.value = s.copy(stats = stats, marks = marks, finished = true, isRunning = false, currentStep = null, targetPitches = emptySet())
                return
            }
        }

        // Hết lúc nghỉ (nốt đầu sắp vào cửa sổ chấm): xoá màu lượt trước, sheet sạch lại
        if (keepLastPassMarks && nowMs - startMs >= expectedMs(0) - GOOD_MS) {
            keepLastPassMarks = false
            marks = emptyMap()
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
            correctPitches = greenOf(idx),
            cursorIndex = step.cursorIndex,
            chordLate = s.chordLate && idx == s.stepIndex,
            marks = marks,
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
        val first = if (best >= 0) firstMatchMs[best] else null
        if (best >= 0 && chordWindowMs > 0 && steps[best].pitches.size > 1 && first != null && input.timeMs - first > chordWindowMs) {
            // Nốt của hợp âm đến muộn: tính sai; ghi là đã khớp để không bị tính thêm "trượt"
            matched[best] += input.pitch
            late[best] += input.pitch
            log += steps[best].judge(pass, input.pitch, JudgementResult.LATE_CHORD, input.timeMs, elapsed - expectedMs(best))
            val newChord = !chordLateCounted[best]
            chordLateCounted[best] = true
            _state.value = s.copy(
                heldPitches = held,
                wrongPitches = s.wrongPitches + input.pitch,
                chordLate = true,
                lastGrade = null,
                stats = s.stats.copy(wrong = s.stats.wrong + 1, lateChords = s.stats.lateChords + if (newChord) 1 else 0),
            )
        } else if (best >= 0) {
            if (first == null) firstMatchMs[best] = input.timeMs
            matched[best] += input.pitch
            log += steps[best].judge(pass, input.pitch, JudgementResult.CORRECT, input.timeMs, elapsed - expectedMs(best), durationMs(steps[best], input.pitch))
            val grade = if (bestDiff <= PERFECT_MS) Grade.PERFECT else Grade.GOOD
            val st = s.stats
            _state.value = s.copy(
                heldPitches = held,
                lastGrade = grade,
                chordLate = false,
                correctPitches = if (best == s.stepIndex) greenOf(best) else s.correctPitches,
                stats = st.copy(
                    correct = st.correct + 1,
                    perfect = st.perfect + if (grade == Grade.PERFECT) 1 else 0,
                    good = st.good + if (grade == Grade.GOOD) 1 else 0,
                ),
            )
        } else {
            val step = steps[s.stepIndex]
            val nearest = steps.indices.filter { input.pitch in steps[it].pitches }
                .minByOrNull { abs(expectedMs(it) - elapsed) }
            log += Judgement(
                pass, step.index, step.measureIndex, null, null, input.pitch, JudgementResult.WRONG, input.timeMs,
                nearestStepIndex = nearest?.let { steps[it].index },
                nearestOffsetMs = nearest?.let { elapsed - expectedMs(it) },
            )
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
        const val DEFAULT_LOOP_GAP_MS = 2000.0
    }
}
