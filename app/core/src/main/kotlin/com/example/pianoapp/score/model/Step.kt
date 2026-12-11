package com.example.pianoapp.score.model

import kotlin.math.abs

/**
 * Một bước luyện tập: các nốt bắt đầu cùng lúc (một hợp âm, có thể gồm cả hai tay).
 * @param cursorIndex vị trí con trỏ OSMD ứng với bước này (index trong [Score.cursorBeats])
 */
data class Step(
    val index: Int,
    val startBeat: Double,
    val notes: List<NoteEvent>,
    val measureIndex: Int,
    val cursorIndex: Int,
) {
    val pitches: Set<Int> get() = notes.mapTo(mutableSetOf()) { it.pitch }
}

/** Đoạn loop, gồm cả ô nhịp đầu và cuối (index từ 0). */
data class LoopRange(val startMeasure: Int, val endMeasure: Int) {
    init {
        require(startMeasure >= 0 && endMeasure >= startMeasure) { "Invalid loop $startMeasure..$endMeasure" }
    }

    operator fun contains(measureIndex: Int) = measureIndex in startMeasure..endMeasure
}

object StepBuilder {

    /**
     * Gom các nốt thành bước theo thời điểm bắt đầu, chỉ lấy nốt của tay đang luyện.
     * Bước không còn nốt nào của tay đang luyện thì bỏ qua.
     * Nếu có `loop` thì chỉ giữ các bước nằm trong đoạn loop.
     */
    fun build(score: Score, hands: HandSelection, loop: LoopRange? = null): List<Step> {
        val filtered = score.notes
            .filter { hands.includes(it.hand) }
            .filter { loop == null || it.measureIndex in loop }
            .sortedWith(compareBy({ it.startBeat }, { it.pitch }))

        val groups = mutableListOf<MutableList<NoteEvent>>()
        for (n in filtered) {
            val last = groups.lastOrNull()
            if (last != null && abs(last.first().startBeat - n.startBeat) < GROUP_EPSILON) last += n
            else groups += mutableListOf(n)
        }
        return groups.mapIndexed { i, notes ->
            val beat = notes.first().startBeat
            Step(
                index = i,
                startBeat = beat,
                notes = notes.distinctBy { it.pitch },
                measureIndex = notes.first().measureIndex,
                cursorIndex = cursorIndexFor(score.cursorBeats, beat),
            )
        }
    }

    /** Index của beat trong danh sách con trỏ (tìm phần tử gần nhất). */
    fun cursorIndexFor(cursorBeats: List<Double>, beat: Double): Int {
        if (cursorBeats.isEmpty()) return 0
        var lo = 0
        var hi = cursorBeats.size - 1
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (cursorBeats[mid] < beat - GROUP_EPSILON) lo = mid + 1 else hi = mid
        }
        if (lo > 0 && abs(cursorBeats[lo - 1] - beat) < abs(cursorBeats[lo] - beat)) return lo - 1
        return lo
    }

    private const val GROUP_EPSILON = 1e-4
}
