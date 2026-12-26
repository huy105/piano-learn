package com.example.pianoapp.analysis

/** Những điều phải giống nhau thì hai lượt mới xếp hạng với nhau được. */
data class RunKind(val mode: String, val hands: String, val firstMeasure: Int, val lastMeasure: Int)

object RecordComparison {

    /**
     * Kiểu lượt dùng làm mốc so sánh: kiểu hay đánh nhất; bằng nhau thì đoạn dài hơn, rồi tới lượt mới hơn.
     * @param kinds mới nhất trước
     */
    fun referenceKind(kinds: List<RunKind>): RunKind? {
        val counts = kinds.groupingBy { it }.eachCount()
        return counts.keys.maxWithOrNull(
            compareBy<RunKind> { counts.getValue(it) }
                .thenBy { it.lastMeasure - it.firstMeasure }
                .thenByDescending { kinds.indexOf(it) },
        )
    }

    /** Giá trị tốt nhất của một cột, bỏ các ô không đo được. */
    fun best(values: List<Double?>, lowerIsBetter: Boolean): Double? {
        val known = values.filterNotNull()
        return if (lowerIsBetter) known.minOrNull() else known.maxOrNull()
    }
}
