package com.example.pianoapp.engine

import com.example.pianoapp.score.model.TempoMap
import kotlin.math.roundToInt

/**
 * Tempo người chơi chọn.
 *
 * Bên trong lưu tỉ lệ `ratio` (= BPM đã chọn / BPM gốc) để bài đổi tempo giữa chừng vẫn chạy đúng.
 * BPM hiển thị là BPM ở đầu bài × ratio, ví dụ "90 BPM (75%)".
 */
class TempoController(private val tempoMap: TempoMap, ratio: Double = 1.0) {

    val originalBpm: Double get() = tempoMap.initialBpm

    var ratio: Double = clampRatio(ratio)
        private set

    val displayBpm: Int get() = (originalBpm * ratio).roundToInt()
    val percent: Int get() = (ratio * 100).roundToInt()
    val minBpm: Int get() = kotlin.math.ceil(originalBpm * MIN_RATIO).toInt()
    val maxBpm: Int get() = kotlin.math.floor(originalBpm * MAX_RATIO).toInt()

    fun setRatio(value: Double) { ratio = clampRatio(value) }
    fun setBpm(bpm: Double) = setRatio(bpm / originalBpm)
    fun adjustBpm(delta: Int) = setBpm((displayBpm + delta).toDouble())
    fun reset() = setRatio(1.0)

    /** Thời gian (ms) tới `beat` ở tempo hiện tại. */
    fun beatToMs(beat: Double): Double = tempoMap.beatToMs(beat, ratio)
    fun msToBeat(ms: Double): Double = tempoMap.msToBeat(ms, ratio)

    /** Thời lượng 1 phách (ms) tại `beat`: 60000 / (bpm × ratio). */
    fun msPerBeatAt(beat: Double): Double = TempoMap.msPerBeat(tempoMap.bpmAt(beat), ratio)

    fun label(): String = "$displayBpm BPM ($percent%)"

    companion object {
        const val MIN_RATIO = 0.25
        const val MAX_RATIO = 1.5
        val QUICK_RATIOS = listOf(0.5, 0.75, 1.0)
        fun clampRatio(r: Double) = if (r.isNaN()) 1.0 else r.coerceIn(MIN_RATIO, MAX_RATIO)
    }
}
