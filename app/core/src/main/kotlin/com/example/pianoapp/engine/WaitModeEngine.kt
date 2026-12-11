package com.example.pianoapp.engine

import com.example.pianoapp.midi.NoteInput
import com.example.pianoapp.score.model.Step
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Wait mode: app chờ người chơi bấm đúng mọi nốt của bước hiện tại rồi mới đi tiếp.
 *
 * - Nốt đúng: tô xanh, giữ xanh tới khi qua bước (không cần giữ phím).
 * - Nốt sai: tô đỏ trong lúc giữ phím, tính một lần sai, không chặn tiến.
 * - Đủ nốt của hợp âm (cả hai tay nếu luyện cả hai) thì sang bước tiếp.
 * - Có loop: hết bước cuối thì quay về bước đầu của đoạn loop.
 *
 * @param steps các bước đã lọc theo tay và đoạn loop (xem `StepBuilder`)
 */
class WaitModeEngine(
    private val steps: List<Step>,
    private val loop: Boolean = false,
) : PracticeEngine {

    private val totalNotesPerPass = steps.sumOf { it.notes.size }
    private val _state = MutableStateFlow(initialState())
    override val state: StateFlow<PracticeState> = _state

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

    override fun reset() { _state.value = initialState() }

    override fun onInput(input: NoteInput) {
        _state.update { s ->
            if (!input.isOn) {
                return@update s.copy(heldPitches = s.heldPitches - input.pitch, wrongPitches = s.wrongPitches - input.pitch)
            }
            val held = s.heldPitches + input.pitch
            if (s.finished || s.currentStep == null) return@update s.copy(heldPitches = held)

            if (input.pitch in s.targetPitches) {
                if (input.pitch in s.correctPitches) return@update s.copy(heldPitches = held)
                val correct = s.correctPitches + input.pitch
                val stats = s.stats.copy(correct = s.stats.correct + 1)
                if (correct.containsAll(s.targetPitches)) advance(s.copy(heldPitches = held, stats = stats))
                else s.copy(heldPitches = held, correctPitches = correct, stats = stats)
            } else {
                s.copy(
                    heldPitches = held,
                    wrongPitches = s.wrongPitches + input.pitch,
                    stats = s.stats.copy(wrong = s.stats.wrong + 1),
                )
            }
        }
    }

    private fun advance(s: PracticeState): PracticeState {
        var next = s.stepIndex + 1
        var stats = s.stats
        if (next >= steps.size) {
            if (!loop) {
                return s.copy(
                    stepIndex = steps.size, currentStep = null, targetPitches = emptySet(),
                    correctPitches = emptySet(), finished = true, isRunning = false,
                )
            }
            next = 0
            stats = stats.copy(totalNotes = stats.totalNotes + totalNotesPerPass)
        }
        val step = steps[next]
        return s.copy(
            stepIndex = next,
            currentStep = step,
            targetPitches = step.pitches,
            correctPitches = emptySet(),
            cursorIndex = step.cursorIndex,
            stats = stats,
        )
    }
}
