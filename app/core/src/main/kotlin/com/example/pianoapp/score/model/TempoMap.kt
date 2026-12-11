package com.example.pianoapp.score.model

/** Tempo bắt đầu từ `beat` (phách nốt đen). */
data class TempoChange(val beat: Double, val bpm: Double)

/**
 * Danh sách thay đổi tempo trong bài, BPM tính theo nốt đen.
 * Nếu file không có thông tin tempo thì dùng [DEFAULT_BPM].
 */
class TempoMap(input: List<TempoChange>) {

    val changes: List<TempoChange> = normalize(input)

    /** BPM ở đầu bài: đây là "BPM gốc" hiển thị cho người dùng. */
    val initialBpm: Double get() = changes.first().bpm

    /** File có thông tin tempo hay không (false nghĩa là đang dùng 120 mặc định). */
    val hasExplicitTempo: Boolean = input.any { it.bpm > 0 }

    fun bpmAt(beat: Double): Double =
        changes.lastOrNull { it.beat <= beat + Score.BEAT_EPSILON }?.bpm ?: initialBpm

    /**
     * Thời gian (ms) từ đầu bài tới `beat`, khi chạy với tỉ lệ tốc độ `ratio`.
     * Mỗi đoạn: thời lượng 1 phách = 60000 / (bpm × ratio).
     */
    fun beatToMs(beat: Double, ratio: Double = 1.0): Double {
        require(ratio > 0) { "ratio must be > 0" }
        var ms = 0.0
        for (i in changes.indices) {
            val segStart = changes[i].beat
            if (beat <= segStart) break
            val segEnd = if (i + 1 < changes.size) minOf(changes[i + 1].beat, beat) else beat
            ms += (segEnd - segStart) * msPerBeat(changes[i].bpm, ratio)
        }
        return ms
    }

    /** Ngược lại của [beatToMs]. */
    fun msToBeat(ms: Double, ratio: Double = 1.0): Double {
        require(ratio > 0) { "ratio must be > 0" }
        if (ms <= 0) return 0.0
        var elapsed = 0.0
        for (i in changes.indices) {
            val c = changes[i]
            val perBeat = msPerBeat(c.bpm, ratio)
            val next = changes.getOrNull(i + 1)
            if (next == null) return c.beat + (ms - elapsed) / perBeat
            val segMs = (next.beat - c.beat) * perBeat
            if (elapsed + segMs >= ms) return c.beat + (ms - elapsed) / perBeat
            elapsed += segMs
        }
        return 0.0
    }

    companion object {
        const val DEFAULT_BPM = 120.0

        fun msPerBeat(bpm: Double, ratio: Double = 1.0): Double = 60000.0 / (bpm * ratio)

        fun constant(bpm: Double = DEFAULT_BPM) = TempoMap(listOf(TempoChange(0.0, bpm)))

        private fun normalize(input: List<TempoChange>): List<TempoChange> {
            val valid = input.filter { it.bpm > 0 && it.beat >= 0 }.sortedBy { it.beat }
            // Giữ thay đổi cuối cùng nếu có nhiều thay đổi cùng một beat
            val dedup = valid.groupBy { Math.round(it.beat * 1e6) }.map { it.value.last() }.sortedBy { it.beat }
            if (dedup.isEmpty()) return listOf(TempoChange(0.0, DEFAULT_BPM))
            return if (dedup.first().beat > Score.BEAT_EPSILON) {
                listOf(TempoChange(0.0, dedup.first().bpm)) + dedup
            } else dedup
        }
    }
}
