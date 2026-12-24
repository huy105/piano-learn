package com.example.pianoapp.analysis

import com.example.pianoapp.score.model.Hand

/** Kết quả đếm theo một ô nhịp (index từ 0). */
data class MeasureCounts(val measureIndex: Int, val correct: Int, val wrong: Int, val missed: Int, val lateChord: Int)

/** Đếm theo tay. Không có `wrong` vì không biết phím sai do tay nào bấm. */
data class HandCounts(val correct: Int, val missed: Int, val lateChord: Int)

/** Play mode: [medianMs] âm là hay bấm sớm, dương là muộn; [stdDevMs] càng nhỏ càng đều. */
data class OffsetStats(val medianMs: Double, val stdDevMs: Double, val count: Int)

/** Một chỗ khựng ở Wait mode: chậm hơn tempo thực tế [slowerPercent] %. */
data class Stall(val pass: Int, val measureIndex: Int, val slowerPercent: Double)

/**
 * Tempo của các ô cùng kiểu: chỉ một tay, hoặc ghép hai tay (hai kiểu khó khác nhau nên không gộp).
 *
 * @param bothHands các ô có nốt của cả hai tay
 * @param measureIndexes ô nhịp thuộc nhóm, tính từ 0
 * @param changePercent nửa sau so với nửa đầu của nhóm: dương là nhanh dần; `null` là chưa đủ dữ liệu
 */
data class TempoSection(
    val bothHands: Boolean,
    val measureIndexes: List<Int>,
    val bpm: Double,
    val spreadPercent: Double,
    val changePercent: Double?,
    val cleanIntervals: Int,
)

/**
 * Nhịp ở Wait mode.
 *
 * @param bpm tempo thực tế người chơi đánh, quy về BPM đầu bài
 * @param spreadPercent độ lệch điển hình so với tempo của nhóm ô cùng kiểu
 * @param changePercent xu hướng của nhóm nhiều dữ liệu nhất; `null` là chưa đủ dữ liệu
 * @param sections tempo theo kiểu ô; nhóm quá ít dữ liệu thì không có
 */
data class WaitTempo(
    val bpm: Double,
    val spreadPercent: Double,
    val changePercent: Double?,
    val cleanIntervals: Int,
    val stalls: List<Stall>,
    val sections: List<TempoSection>,
)

/** Thời gian giữ thật chia cho thời gian theo bản nhạc: 1.0 là đủ, nhỏ hơn là ngắt sớm. */
data class HoldStats(val medianRatio: Double, val count: Int)

data class VelocityStats(val mean: Double, val stdDev: Double, val count: Int)

/** Khoảng cách giữa nốt đầu và nốt cuối của các hợp âm đã đánh đúng. */
data class ChordStats(val medianSpreadMs: Double, val maxSpreadMs: Double, val count: Int)

/** @param measureIndexes ô nhịp đang đánh ở mỗi lần đạp */
data class PedalStats(val presses: Int, val measureIndexes: List<Int>)

/**
 * Một chỗ ngón tay không nối liền trong dấu luyến.
 *
 * @param gapMs từ lúc nhả nốt trước tới lúc bấm nốt sau
 * @param coveredByPedal pedal đạp suốt khoảng hở nên tai vẫn nghe liền
 */
data class SlurBreak(
    val pass: Int,
    val measureIndex: Int,
    val hand: Hand,
    val fromPitches: List<Int>,
    val toPitches: List<Int>,
    val gapMs: Double,
    val coveredByPedal: Boolean,
)

/** @param transitions số lần chuyển nốt trong dấu luyến đã chấm; [breaks] là các lần bị hở */
data class SlurStats(val transitions: Int, val breaks: List<SlurBreak>)

/** Số liệu của một bản ghi. `null` nghĩa là không tính được (sai chế độ, thiếu dữ liệu, bàn phím ảo). */
data class PracticeReport(
    val byMeasure: List<MeasureCounts>,
    val byHand: Map<Hand, HandCounts>,
    val offsets: OffsetStats?,
    val waitTempo: WaitTempo?,
    val hold: Map<Hand, HoldStats>?,
    val velocity: Map<Hand, VelocityStats>?,
    val chords: ChordStats?,
    val pedal: PedalStats?,
    val slurs: SlurStats?,
)
