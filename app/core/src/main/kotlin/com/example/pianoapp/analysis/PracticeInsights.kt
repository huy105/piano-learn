package com.example.pianoapp.analysis

/** Một ô của bản ghi: số lỗi (sai, trượt, muộn hợp âm), số chỗ hở dấu luyến và thời gian đánh. */
data class MeasureSummary(val measure: Int, val mistakes: Int, val slurBreaks: Int, val durationMs: Double?)

/** Ô nên tập lại. [slowDurationMs] khác `null` khi ô đó chậm rõ so với các ô khác. */
data class WeakMeasure(val measure: Int, val mistakes: Int, val slurBreaks: Int, val slowDurationMs: Double?)

/** So thời gian mỗi ô giữa hai lượt, chỉ trên các ô cả hai lượt đều đo được. */
data class Comparison(
    val previousAverageMs: Double,
    val currentAverageMs: Double,
    /** Ô nhanh lên nhiều nhất: ô, thời gian trước, thời gian nay */
    val mostImproved: Change?,
    val mostSlowed: Change?,
) {
    data class Change(val measure: Int, val previousMs: Double, val currentMs: Double)
}

object PracticeInsights {

    /** Ô lâu hơn trung vị quá tỉ lệ này là chậm. */
    const val SLOW_RATIO = 1.25
    /** Thay đổi nhỏ hơn mức này thì không nêu. */
    const val NOTABLE_CHANGE_MS = 300.0
    const val MAX_WEAK = 3

    fun weakMeasures(measures: List<MeasureSummary>): List<WeakMeasure> {
        val durations = measures.mapNotNull { it.durationMs }.sorted()
        val median = if (durations.isEmpty()) null else (durations[(durations.size - 1) / 2] + durations[durations.size / 2]) / 2
        return measures.mapNotNull { m ->
            val slow = m.durationMs?.takeIf { median != null && it > median * SLOW_RATIO }
            val score = m.mistakes + m.slurBreaks * 0.5 + (if (slow != null) (slow / median!! - 1) * 4 else 0.0)
            if (score < 1.0) null else score to WeakMeasure(m.measure, m.mistakes, m.slurBreaks, slow)
        }.sortedByDescending { it.first }.take(MAX_WEAK).map { it.second }
    }

    fun compare(previous: Map<Int, Double>, current: Map<Int, Double>): Comparison? {
        val common = current.keys.filter { it in previous }.sorted()
        if (common.isEmpty()) return null
        val changes = common.map { Comparison.Change(it, previous.getValue(it), current.getValue(it)) }
        return Comparison(
            previousAverageMs = changes.map { it.previousMs }.average(),
            currentAverageMs = changes.map { it.currentMs }.average(),
            mostImproved = changes.filter { it.previousMs - it.currentMs >= NOTABLE_CHANGE_MS }
                .maxByOrNull { it.previousMs - it.currentMs },
            mostSlowed = changes.filter { it.currentMs - it.previousMs >= NOTABLE_CHANGE_MS }
                .maxByOrNull { it.currentMs - it.previousMs },
        )
    }
}
