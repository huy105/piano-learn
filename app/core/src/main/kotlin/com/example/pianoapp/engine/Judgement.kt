package com.example.pianoapp.engine

import com.example.pianoapp.score.model.Hand
import com.example.pianoapp.score.model.Step

enum class JudgementResult { CORRECT, WRONG, MISSED, LATE_CHORD }

/**
 * Một mục trong nhật ký chấm. Số mục khớp với [PracticeStats]:
 * `CORRECT` = correct, `WRONG + LATE_CHORD` = wrong, `MISSED` = missed.
 *
 * @param pass lượt loop, bắt đầu từ 0
 * @param stepIndex bước được chấm; với `WRONG` là bước đang đứng lúc bấm
 * @param hand tay của nốt cần bấm; `null` với `WRONG` vì không biết phím sai do tay nào
 * @param expectedPitch nốt cần bấm; `null` với `WRONG`
 * @param playedPitch nốt đã bấm; `null` với `MISSED`
 * @param timeMs lúc bấm phím (cùng đồng hồ với `NoteInput.timeMs`); với `MISSED` là lúc engine xác định trượt
 * @param offsetMs Play mode: lệch so với nhịp, âm là sớm, dương là muộn
 * @param expectedDurationMs Play mode, với nốt đã bấm đúng nhịp: thời gian giữ theo bản nhạc ở tempo lúc bấm
 * @param nearestStepIndex Play mode, chỉ với `WRONG`: bước gần nhất theo thời gian có cùng cao độ,
 *   để phân biệt bấm lệch nhịp với bấm nhầm phím
 * @param nearestOffsetMs độ lệch so với [nearestStepIndex]
 * @param startBeat vị trí trong bản nhạc của nốt cần bấm; `null` với `WRONG`
 */
data class Judgement(
    val pass: Int,
    val stepIndex: Int,
    val measureIndex: Int,
    val hand: Hand?,
    val expectedPitch: Int?,
    val playedPitch: Int?,
    val result: JudgementResult,
    val timeMs: Double,
    val offsetMs: Double? = null,
    val nearestStepIndex: Int? = null,
    val nearestOffsetMs: Double? = null,
    val expectedDurationMs: Double? = null,
    val startBeat: Double? = null,
)

/**
 * Thời điểm của một bước đã hoàn thành ở Wait mode, để đo nhịp.
 *
 * @param startBeat vị trí của bước trong bản nhạc (phách nốt đen)
 * @param onsetMs lúc bấm nốt đầu tiên của lần đánh đúng
 * @param waitMs từ lúc bước hiện ra (bước trước hoàn thành) tới lúc bấm đủ; `null` với bước đầu tiên
 */
data class StepTiming(
    val pass: Int,
    val stepIndex: Int,
    val measureIndex: Int,
    val startBeat: Double,
    val onsetMs: Double,
    val waitMs: Double?,
)

/** Mục cho một nốt cần bấm của bước. */
internal fun Step.judge(
    pass: Int,
    pitch: Int,
    result: JudgementResult,
    timeMs: Double,
    offsetMs: Double? = null,
    expectedDurationMs: Double? = null,
) = Judgement(
    pass = pass,
    stepIndex = index,
    measureIndex = measureIndex,
    hand = notes.first { it.pitch == pitch }.hand,
    expectedPitch = pitch,
    playedPitch = pitch.takeIf { result != JudgementResult.MISSED },
    result = result,
    timeMs = timeMs,
    offsetMs = offsetMs,
    expectedDurationMs = expectedDurationMs,
    startBeat = startBeat,
)
