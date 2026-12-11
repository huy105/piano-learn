package com.example.pianoapp.engine

import com.example.pianoapp.midi.NoteInput
import com.example.pianoapp.score.model.Step
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Wait mode: app chờ người chơi bấm đúng mọi nốt của bước hiện tại rồi mới đi tiếp.
 *
 * - Nốt đúng: tô xanh, giữ xanh tới khi qua bước (không cần giữ phím).
 * - Nốt sai: tô đỏ trong lúc giữ phím, tính một lần sai, không chặn tiến.
 * - Đủ nốt của hợp âm (cả hai tay nếu luyện cả hai) thì sang bước tiếp.
 * - Kiểm tra hợp âm cùng lúc ([chordWindowMs] > 0): các nốt của hợp âm phải bấm trong vòng [chordWindowMs]
 *   tính từ nốt đầu tiên của lần đánh. Khi một nốt đúng đến sau khoảng đó:
 *   - nếu còn giữ phím một nốt của lần đánh trước: đó là đánh rải ⇒ tính sai (một lần cho cả hợp âm),
 *     các nốt đã xanh bị xoá, phải đánh lại cả hợp âm;
 *   - nếu đã nhấc hết: lần đánh trước chỉ hết hạn, nốt này bắt đầu lần đánh mới (không tính sai).
 *     Nhờ vậy đánh hụt rồi nhấc tay đánh lại cả hợp âm cùng lúc là qua ngay.
 * - Có loop: hết bước cuối thì quay về bước đầu của đoạn loop.
 *
 * Số nốt đúng được cộng khi hoàn thành một bước, nên đánh lại hợp âm không bị đếm trùng.
 *
 * @param steps các bước đã lọc theo tay và đoạn loop (xem `StepBuilder`)
 * @param chordWindowMs khoảng thời gian cho phép giữa nốt đầu và nốt cuối của hợp âm; 0 = không kiểm tra
 */
class WaitModeEngine(
    private val steps: List<Step>,
    private val loop: Boolean = false,
    private val chordWindowMs: Double = 0.0,
) : PracticeEngine {

    private val totalNotesPerPass = steps.sumOf { it.notes.size }
    private val _state = MutableStateFlow(initialState())
    override val state: StateFlow<PracticeState> = _state

    /** Thời điểm nốt đúng đầu tiên của lần đánh hợp âm hiện tại. */
    private var chordStartMs: Double? = null

    private fun initialState() = PracticeState(
        mode = PracticeMode.WAIT,
        stepIndex = 0,
        stepCount = steps.size,
        currentStep = steps.firstOrNull(),
        targetPitches = steps.firstOrNull()?.pitches.orEmpty(),
        stats = PracticeStats(totalNotes = totalNotesPerPass),
        finished = steps.isEmpty(),
        cursorIndex = steps.firstOrNull()?.cursorIndex ?: 0,
        isRunning = steps.isNotEmpty(),
    )

    override fun reset() = synchronized(this) {
        chordStartMs = null
        _state.value = initialState()
    }

    // Có trạng thái phụ (chordStartMs) nên không dùng MutableStateFlow.update (lambda có thể chạy lại)
    override fun onInput(input: NoteInput) = synchronized(this) { _state.value = next(_state.value, input) }

    private fun next(s: PracticeState, input: NoteInput): PracticeState {
        if (!input.isOn) {
            return s.copy(heldPitches = s.heldPitches - input.pitch, wrongPitches = s.wrongPitches - input.pitch)
        }
        val held = s.heldPitches + input.pitch
        if (s.finished || s.currentStep == null) return s.copy(heldPitches = held)

        return if (input.pitch in s.targetPitches) {
            var attempt = s.correctPitches
            val start = chordStartMs
            if (chordWindowMs > 0 && start != null && input.timeMs - start > chordWindowMs) {
                chordStartMs = null
                val stillHeld = attempt.any { it != input.pitch && it in s.heldPitches }
                if (stillHeld) {
                    // Đánh rải (vẫn giữ nốt trước, nốt này đến muộn): tính sai một lần, phải đánh lại cả hợp âm
                    return s.copy(
                        heldPitches = held,
                        correctPitches = emptySet(),
                        chordLate = true,
                        stats = s.stats.copy(wrong = s.stats.wrong + 1, lateChords = s.stats.lateChords + 1),
                    )
                }
                // Đã nhấc tay: lần đánh trước hết hạn, nốt này bắt đầu lần đánh mới
                attempt = emptySet()
            }
            if (input.pitch in attempt) return s.copy(heldPitches = held)
            if (chordStartMs == null) chordStartMs = input.timeMs

            val correct = attempt + input.pitch
            if (correct.containsAll(s.targetPitches)) {
                val stats = s.stats.copy(correct = s.stats.correct + s.targetPitches.size)
                advance(s.copy(heldPitches = held, stats = stats, chordLate = false))
            } else {
                // chordLate giữ nguyên tới khi qua bước, để dòng gợi ý còn nhắc đánh lại cùng lúc
                s.copy(heldPitches = held, correctPitches = correct)
            }
        } else {
            s.copy(
                heldPitches = held,
                wrongPitches = s.wrongPitches + input.pitch,
                stats = s.stats.copy(wrong = s.stats.wrong + 1),
            )
        }
    }

    private fun advance(s: PracticeState): PracticeState {
        chordStartMs = null
        val done = steps[s.stepIndex]
        var marks = s.marks + (done.cursorIndex to done.pitches.associateWith { NoteMark.CORRECT })
        var next = s.stepIndex + 1
        var stats = s.stats
        if (next >= steps.size) {
            if (!loop) {
                return s.copy(
                    stepIndex = steps.size, currentStep = null, targetPitches = emptySet(),
                    correctPitches = emptySet(), finished = true, isRunning = false, marks = marks,
                )
            }
            next = 0
            stats = stats.copy(totalNotes = stats.totalNotes + totalNotesPerPass)
            marks = emptyMap() // lượt loop mới: sheet sạch lại
        }
        val step = steps[next]
        return s.copy(
            stepIndex = next,
            currentStep = step,
            targetPitches = step.pitches,
            correctPitches = emptySet(),
            cursorIndex = step.cursorIndex,
            stats = stats,
            marks = marks,
        )
    }
}
