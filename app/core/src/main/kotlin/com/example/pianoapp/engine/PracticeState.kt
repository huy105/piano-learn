package com.example.pianoapp.engine

import com.example.pianoapp.midi.NoteInput
import com.example.pianoapp.score.model.Step

enum class PracticeMode { WAIT, PLAY }

enum class Grade { PERFECT, GOOD }

/** Thống kê để hiện màn hình tổng kết. */
data class PracticeStats(
    val correct: Int = 0,
    val wrong: Int = 0,
    val perfect: Int = 0,
    val good: Int = 0,
    val missed: Int = 0,
    val totalNotes: Int = 0,
) {
    /** Tỉ lệ nốt đúng trên tổng số nốt cần bấm (0..1). */
    val accuracy: Double get() = if (totalNotes == 0) 0.0 else correct.toDouble() / totalNotes

    /** Tỉ lệ đúng nhịp: Hoàn hảo tính 1, Tốt tính 0.5 (chỉ có ý nghĩa ở Play mode). */
    val timing: Double get() = if (correct == 0) 0.0 else (perfect + good * 0.5) / correct

    /** Điểm tổng (0..100), có trừ điểm khi bấm sai. */
    val scorePercent: Int get() {
        if (totalNotes == 0) return 0
        val raw = (correct - wrong * 0.25) / totalNotes
        return (raw.coerceIn(0.0, 1.0) * 100).toInt()
    }
}

data class PracticeState(
    val mode: PracticeMode = PracticeMode.WAIT,
    val stepIndex: Int = 0,
    val stepCount: Int = 0,
    val currentStep: Step? = null,
    /** Nốt cần bấm ở bước hiện tại (cả hai tay). */
    val targetPitches: Set<Int> = emptySet(),
    /** Nốt của bước hiện tại đã bấm đúng (giữ màu xanh tới khi qua bước). */
    val correctPitches: Set<Int> = emptySet(),
    /** Phím sai đang được giữ (màu đỏ). */
    val wrongPitches: Set<Int> = emptySet(),
    /** Mọi phím đang được giữ. */
    val heldPitches: Set<Int> = emptySet(),
    /** Đánh giá nhịp gần nhất (Play mode), để hiện "Hoàn hảo"/"Tốt". */
    val lastGrade: Grade? = null,
    val stats: PracticeStats = PracticeStats(),
    val finished: Boolean = false,
    /** Vị trí con trỏ OSMD. */
    val cursorIndex: Int = 0,
    val isRunning: Boolean = false,
)

/** Engine chung cho Wait mode và Play mode. */
interface PracticeEngine {
    val state: kotlinx.coroutines.flow.StateFlow<PracticeState>
    fun onInput(input: NoteInput)
    fun reset()
}
