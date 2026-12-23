package com.example.pianoapp.analysis

import com.example.pianoapp.engine.Judgement
import com.example.pianoapp.engine.JudgementResult
import com.example.pianoapp.engine.StepTiming
import com.example.pianoapp.midi.InputSource
import com.example.pianoapp.midi.RecordedNote
import com.example.pianoapp.midi.Recording
import com.example.pianoapp.score.model.Hand
import com.example.pianoapp.score.model.TempoMap
import kotlin.math.abs
import kotlin.math.sqrt

/** Tính số liệu từ nhật ký chấm của engine và dữ liệu thô của lần ghi. Không chấm lại nốt nào. */
object PracticeAnalyzer {

    /** Cần ít nhất chừng này khoảng không có bấm sai thì mới đo nhịp ở Wait mode. */
    const val MIN_CLEAN_INTERVALS = 8
    /** Khoảng chậm hơn tempo thực tế quá tỉ lệ này (mất gấp đôi thời gian) là chỗ khựng. */
    const val STALL_RATIO = 2.0
    /** Số khoảng sạch tối thiểu để báo tempo của một nhóm ô. */
    const val MIN_SECTION_INTERVALS = 6

    private const val BEAT_EPSILON = 1e-6

    /**
     * @param timings `WaitModeEngine.stepTimings()`; để trống ở Play mode
     * @param tempoMap tempo của bài, để đoạn đổi tempo không bị tính là đánh không đều
     */
    fun analyze(
        judgements: List<Judgement>,
        timings: List<StepTiming>,
        recording: Recording,
        tempoMap: TempoMap,
    ): PracticeReport {
        val played = matchRecording(judgements, recording)
        return PracticeReport(
            byMeasure = byMeasure(judgements),
            byHand = byHand(judgements),
            offsets = offsets(judgements),
            waitTempo = waitTempo(judgements, timings, tempoMap),
            hold = hold(played),
            velocity = velocity(played),
            chords = chords(judgements),
            pedal = pedal(judgements, recording),
        )
    }

    private fun byMeasure(log: List<Judgement>) = log.groupBy { it.measureIndex }.toSortedMap().map { (measure, items) ->
        MeasureCounts(
            measureIndex = measure,
            correct = items.count { it.result == JudgementResult.CORRECT },
            wrong = items.count { it.result == JudgementResult.WRONG },
            missed = items.count { it.result == JudgementResult.MISSED },
            lateChord = items.count { it.result == JudgementResult.LATE_CHORD },
        )
    }

    private fun byHand(log: List<Judgement>): Map<Hand, HandCounts> =
        log.filter { it.hand != null }.groupBy { it.hand!! }.mapValues { (_, items) ->
            HandCounts(
                correct = items.count { it.result == JudgementResult.CORRECT },
                missed = items.count { it.result == JudgementResult.MISSED },
                lateChord = items.count { it.result == JudgementResult.LATE_CHORD },
            )
        }

    private fun offsets(log: List<Judgement>): OffsetStats? {
        val values = log.filter { it.result == JudgementResult.CORRECT }.mapNotNull { it.offsetMs }
        if (values.isEmpty()) return null
        return OffsetStats(median(values), stdDev(values), values.size)
    }

    // ---------------------------------------------------------------- Nhịp ở Wait mode

    /** @param slowness thời gian thật chia cho thời gian theo bản nhạc ở tempo gốc: lớn hơn là chậm hơn */
    private class Interval(
        val pass: Int,
        /** Ô của nốt đầu khoảng: khoảng thời gian này là lúc đang đánh ô đó */
        val fromMeasure: Int,
        /** Ô của nốt cuối khoảng: chỗ người chơi phải chờ để vào được */
        val measureIndex: Int,
        val slowness: Double,
        val clean: Boolean,
    )

    private fun waitTempo(log: List<Judgement>, timings: List<StepTiming>, tempoMap: TempoMap): WaitTempo? {
        val intervals = intervals(log, timings, tempoMap)
        val clean = intervals.filter { it.clean }.map { it.slowness }
        if (clean.size < MIN_CLEAN_INTERVALS) return null
        val typical = median(clean)

        val twoHanded = twoHandedMeasures(log)
        val groups = intervals.filter { it.clean }.groupBy { it.fromMeasure in twoHanded }
        val deviations = groups.values.flatMap { group ->
            val middle = median(group.map { it.slowness })
            group.map { abs(it.slowness - middle) / middle }
        }
        val sections = groups.entries.sortedBy { it.key }
            .filter { it.value.size >= MIN_SECTION_INTERVALS }
            .map { (bothHands, group) ->
                val values = group.map { it.slowness }
                val middle = median(values)
                TempoSection(
                    bothHands = bothHands,
                    measureIndexes = group.map { it.fromMeasure }.distinct().sorted(),
                    bpm = tempoMap.initialBpm / middle,
                    spreadPercent = median(values.map { abs(it - middle) / middle }) * 100,
                    changePercent = change(values),
                    cleanIntervals = values.size,
                )
            }
        return WaitTempo(
            bpm = tempoMap.initialBpm / typical,
            spreadPercent = median(deviations) * 100,
            changePercent = sections.maxByOrNull { it.cleanIntervals }?.changePercent,
            sections = sections,
            cleanIntervals = clean.size,
            stalls = intervals.filter { it.slowness > typical * STALL_RATIO }
                .map { Stall(it.pass, it.measureIndex, (it.slowness / typical - 1) * 100) },
        )
    }

    /**
     * Ô có nốt cần bấm của cả hai tay. Một ô lẻ kẹp giữa hai ô như vậy cũng tính là hai tay:
     * thường là tay kia đang giữ nốt nối dây nên không có nốt mới.
     */
    private fun twoHandedMeasures(log: List<Judgement>): Set<Int> {
        val both = log.filter { it.hand != null }
            .groupBy({ it.measureIndex }, { it.hand })
            .filterValues { it.distinct().size > 1 }.keys
        return both + both.map { it + 1 }.filter { it + 1 in both }
    }

    /** Nửa sau so với nửa đầu, hoặc `null` khi quá ít khoảng để nói về xu hướng. */
    private fun change(values: List<Double>): Double? {
        if (values.size < MIN_CLEAN_INTERVALS) return null
        val half = values.size / 2
        return (median(values.take(half)) / median(values.takeLast(half)) - 1) * 100
    }

    /**
     * Khoảng giữa các bước liên tiếp trong cùng một lượt. Khoảng ngắn hơn 1 phách được gộp với khoảng sau
     * cho đủ 1 phách, để độ trễ Bluetooth không làm nhiễu; phần lẻ còn lại cuối lượt thì bỏ.
     */
    private fun intervals(log: List<Judgement>, timings: List<StepTiming>, tempoMap: TempoMap): List<Interval> {
        val mistakes = log
            .filter { it.result == JudgementResult.WRONG || it.result == JudgementResult.LATE_CHORD }
            .mapTo(mutableSetOf()) { it.pass to it.stepIndex }
        val out = mutableListOf<Interval>()
        timings.groupBy { it.pass }.forEach { (pass, steps) ->
            var from = 0
            var dirty = false
            for (i in 1 until steps.size) {
                val start = steps[from]
                val end = steps[i]
                if ((pass to end.stepIndex) in mistakes) dirty = true
                if (end.startBeat - start.startBeat < 1.0 - BEAT_EPSILON) continue
                val written = tempoMap.beatToMs(end.startBeat) - tempoMap.beatToMs(start.startBeat)
                out += Interval(pass, start.measureIndex, end.measureIndex, (end.onsetMs - start.onsetMs) / written, !dirty)
                from = i
                dirty = false
            }
        }
        return out
    }

    // ---------------------------------------------------------------- Từ dữ liệu thô

    /** Nốt đã bấm đúng, ghép với lần nhấn và nhả tương ứng trong bản ghi. */
    private class Played(val judgement: Judgement, val press: RecordedNote, val heldMs: Double?)

    private fun matchRecording(log: List<Judgement>, recording: Recording): List<Played> {
        val notes = recording.notes
        val presses = notes.indices.filter { notes[it].input.isOn }
            .associateBy { notes[it].input.pitch to notes[it].input.timeMs }
        return log.filter { it.result == JudgementResult.CORRECT }.mapNotNull { j ->
            val index = presses[j.playedPitch to j.timeMs] ?: return@mapNotNull null
            val press = notes[index]
            val release = (index + 1 until notes.size).asSequence().map { notes[it] }.firstOrNull {
                !it.input.isOn && it.input.pitch == press.input.pitch && it.source == press.source
            }
            Played(j, press, release?.let { it.input.timeMs - press.input.timeMs })
        }
    }

    private fun hold(played: List<Played>): Map<Hand, HoldStats>? =
        played.mapNotNull { p ->
            val written = p.judgement.expectedDurationMs?.takeIf { it > 0 } ?: return@mapNotNull null
            val held = p.heldMs ?: return@mapNotNull null
            p.judgement.hand!! to held / written
        }.groupBy({ it.first }, { it.second })
            .mapValues { HoldStats(median(it.value), it.value.size) }
            .ifEmpty { null }

    private fun velocity(played: List<Played>): Map<Hand, VelocityStats>? =
        played.filter { it.press.source == InputSource.MIDI }
            .groupBy({ it.judgement.hand!! }, { it.press.input.velocity.toDouble() })
            .mapValues { VelocityStats(it.value.average(), stdDev(it.value), it.value.size) }
            .ifEmpty { null }

    private fun chords(log: List<Judgement>): ChordStats? {
        val spreads = log.filter { it.result == JudgementResult.CORRECT }
            .groupBy { it.pass to it.stepIndex }
            .values.filter { it.size > 1 }
            .map { notes -> notes.maxOf { it.timeMs } - notes.minOf { it.timeMs } }
        if (spreads.isEmpty()) return null
        return ChordStats(median(spreads), spreads.max(), spreads.size)
    }

    /** `null` khi không đánh bằng đàn thật (bàn phím ảo không có pedal). */
    private fun pedal(log: List<Judgement>, recording: Recording): PedalStats? {
        if (recording.notes.none { it.source == InputSource.MIDI } && recording.pedals.isEmpty()) return null
        var down = false
        val presses = recording.pedals.filter { event ->
            val pressed = event.isDown && !down
            down = event.isDown
            pressed
        }
        val ordered = log.sortedBy { it.timeMs }
        return PedalStats(
            presses = presses.size,
            measureIndexes = presses.mapNotNull { pedal ->
                (ordered.lastOrNull { it.timeMs <= pedal.timeMs } ?: ordered.firstOrNull())?.measureIndex
            },
        )
    }

    // ----------------------------------------------------------------

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
    }

    private fun stdDev(values: List<Double>): Double {
        val mean = values.average()
        return sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size)
    }
}
