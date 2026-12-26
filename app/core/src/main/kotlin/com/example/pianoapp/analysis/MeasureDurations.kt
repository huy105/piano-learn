package com.example.pianoapp.analysis

/** Một nốt đã đánh đúng: lượt loop, ô nhịp và lúc bấm. */
data class PlayedAt(val pass: Int, val measure: Int, val timeMs: Double)

/**
 * Thời gian đánh mỗi ô: từ nốt đầu của ô tới nốt đầu của ô ngay sau trong cùng lượt.
 * Ô cuối (không có ô sau) thì không đo được. Đánh nhiều lượt thì lấy trung vị.
 */
object MeasureDurations {
    fun of(notes: List<PlayedAt>): Map<Int, Double> {
        val starts = notes.groupBy { it.pass to it.measure }.mapValues { (_, items) -> items.minOf { it.timeMs } }
        return starts.entries
            .mapNotNull { (key, start) -> starts[key.first to key.second + 1]?.let { key.second to it - start } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, values) ->
                val sorted = values.sorted()
                (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
            }
    }
}
