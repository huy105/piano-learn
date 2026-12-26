package com.example.pianoapp.analysis

import com.example.pianoapp.engine.Judgement
import com.example.pianoapp.engine.JudgementResult
import com.example.pianoapp.engine.PracticeMode
import com.example.pianoapp.engine.StepTiming
import com.example.pianoapp.midi.InputSource
import com.example.pianoapp.midi.Recording
import com.example.pianoapp.score.model.Hand
import com.example.pianoapp.score.model.HandSelection
import com.example.pianoapp.score.model.LoopRange
import com.example.pianoapp.score.model.Slur
import com.example.pianoapp.score.model.TempoMap

/** Cấu hình lúc bắt đầu ghi. Ô nhịp tính từ 0. */
data class SessionInfo(
    val songId: Long,
    val song: String,
    val composer: String?,
    val mode: PracticeMode,
    val hands: HandSelection,
    val bpm: Int,
    val tempoPercent: Int,
    val loop: LoopRange?,
    val fromMeasure: Int,
    val chordWindowMs: Int,
    /** Giờ địa phương, dạng `2026-01-31T20:15:00` */
    val startedAt: String,
    /** Số phách nốt đen của một ô, để tính thời gian một ô theo tempo đã chọn. */
    val beatsPerMeasure: Double? = null,
)

/** File báo cáo của một bản ghi, tự giải thích để dán vào AI nào cũng nhận xét được. */
object ReportJson {

    const val VERSION = 3

    private val GUIDE = """
        Đây là bản ghi một lần luyện piano. Hãy nhận xét bằng tiếng Việt: điểm làm được, lỗi có quy luật (theo ô nhịp, theo tay), nhịp, và đề xuất đoạn nên tập lại, tempo nên tập.
        Ô nhịp (measure) tính từ 1. Thời gian tính bằng ms, tMs tính từ lúc bắt đầu ghi. Trường là null hoặc vắng mặt nghĩa là không đo được.
        result: CORRECT đúng, WRONG bấm sai phím, MISSED trượt (không bấm), LATE_CHORD nốt hợp âm đến muộn.
        offsetMs (Play mode): âm là sớm, dương là muộn. Play mode chỉ chấm đúng trong ±200 ms; nốt WRONG có nearestOffsetMs là bấm lệch nhịp nếu số này nhỏ (dưới khoảng 500 ms), ngược lại là bấm nhầm phím.
        waitTempo (Wait mode, app chờ người chơi nên không có đồng hồ): bpm là tempo thực tế, spreadPercent là độ lệch điển hình giữa các phách, changePercent dương là nhanh dần (null là chưa đủ dữ liệu), stalls là chỗ mất gấp đôi thời gian trở lên. sections tách tempo theo ô một tay (ONE) và ô ghép hai tay (BOTH): hãy so tempo trong từng nhóm, đừng coi việc chậm hơn ở ô hai tay là đuối dần. Đánh chậm mà đều không phải lỗi.
        slurs (chỉ đàn thật): transitions là số lần chuyển nốt trong dấu luyến đã chấm, fingerConnected là số lần ngón tay nối liền, breaks là các chỗ nhả nốt trước rồi mới bấm nốt sau (gapMs). coveredByPedal true nghĩa là tai vẫn nghe liền nhờ pedal, vẫn nên sửa ngón. Giữ chồng nốt không bị tính lỗi.
        byMeasure.durationMs (Wait mode): thời gian đánh cả ô, tới nốt đầu của ô sau; ô cuối không đo được. longestWaitMs là quãng lâu nhất giữa hai bước trong ô, gồm cả thời gian ngân đúng của nốt.
        holdRatio: thời gian giữ nốt chia cho thời gian theo bản nhạc. velocity: lực bấm 1-127.
        Kết nối Bluetooth có độ trễ, nên đừng kết luận là bấm muộn chỉ từ một độ lệch nhỏ và đều ở mọi nốt.
    """.trimIndent()

    private val NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    private fun noteName(pitch: Int) = NAMES[pitch % 12] + (pitch / 12 - 1)

    fun build(
        session: SessionInfo,
        judgements: List<Judgement>,
        timings: List<StepTiming>,
        recording: Recording,
        tempoMap: TempoMap,
        slurs: List<Slur> = emptyList(),
    ): String {
        val report = PracticeAnalyzer.analyze(judgements, timings, recording, tempoMap, slurs)
        return Json.write(
            linkedMapOf(
                "version" to VERSION,
                "guide" to GUIDE,
                "session" to session(session, recording),
                "summary" to summary(judgements, report),
                "byMeasure" to byMeasure(report, timings, durations(session, judgements)),
                "notes" to notes(judgements, recording),
                "pedal" to pedals(recording),
            ),
        )
    }

    private fun session(s: SessionInfo, recording: Recording) = linkedMapOf(
        "songId" to s.songId,
        "song" to s.song,
        "composer" to s.composer,
        "mode" to s.mode.name,
        "hands" to s.hands.name,
        "bpm" to s.bpm,
        "tempoPercent" to s.tempoPercent,
        "loop" to s.loop?.let { linkedMapOf("fromMeasure" to it.startMeasure + 1, "toMeasure" to it.endMeasure + 1) },
        "fromMeasure" to (s.loop?.startMeasure ?: s.fromMeasure) + 1,
        "chordWindowMs" to s.chordWindowMs,
        "input" to inputType(recording),
        "startedAt" to s.startedAt,
        "beatsPerMeasure" to s.beatsPerMeasure,
        "durationMs" to recording.endMs - recording.startMs,
    )

    private fun inputType(recording: Recording): String {
        val sources = recording.notes.mapTo(mutableSetOf()) { it.source }
        return when {
            sources.size > 1 -> "mixed"
            InputSource.MIDI in sources -> "midi"
            else -> "virtual"
        }
    }

    private fun summary(log: List<Judgement>, r: PracticeReport) = linkedMapOf(
        "correct" to log.count { it.result == JudgementResult.CORRECT },
        "wrong" to log.count { it.result == JudgementResult.WRONG },
        "missed" to log.count { it.result == JudgementResult.MISSED },
        "lateChord" to log.count { it.result == JudgementResult.LATE_CHORD },
        "byHand" to perHand(r.byHand) { linkedMapOf("correct" to it.correct, "missed" to it.missed, "lateChord" to it.lateChord) },
        "offsets" to r.offsets?.let { linkedMapOf("medianMs" to it.medianMs, "stdDevMs" to it.stdDevMs, "count" to it.count) },
        "waitTempo" to r.waitTempo?.let { t ->
            linkedMapOf(
                "bpm" to t.bpm,
                "spreadPercent" to t.spreadPercent,
                "changePercent" to t.changePercent,
                "cleanIntervals" to t.cleanIntervals,
                "sections" to t.sections.map {
                    linkedMapOf(
                        "hands" to if (it.bothHands) "BOTH" else "ONE",
                        "measures" to it.measureIndexes.map { m -> m + 1 },
                        "bpm" to it.bpm,
                        "spreadPercent" to it.spreadPercent,
                        "changePercent" to it.changePercent,
                        "cleanIntervals" to it.cleanIntervals,
                    )
                },
                "stalls" to t.stalls.map {
                    linkedMapOf("pass" to it.pass, "measure" to it.measureIndex + 1, "slowerPercent" to it.slowerPercent)
                },
            )
        },
        "holdRatio" to r.hold?.let { hold -> perHand(hold) { linkedMapOf("median" to it.medianRatio, "count" to it.count) } },
        "velocity" to r.velocity?.let { v ->
            perHand(v) { linkedMapOf("mean" to it.mean, "stdDev" to it.stdDev, "count" to it.count) }
        },
        "chordSpread" to r.chords?.let {
            linkedMapOf("medianMs" to it.medianSpreadMs, "maxMs" to it.maxSpreadMs, "count" to it.count)
        },
        "pedal" to r.pedal?.let {
            linkedMapOf("presses" to it.presses, "measures" to it.measureIndexes.map { m -> m + 1 })
        },
        "slurs" to r.slurs?.let { s ->
            linkedMapOf(
                "transitions" to s.transitions,
                "fingerConnected" to s.transitions - s.breaks.size,
                "breaks" to s.breaks.map {
                    linkedMapOf(
                        "pass" to it.pass,
                        "measure" to it.measureIndex + 1,
                        "hand" to it.hand.name,
                        "from" to it.fromPitches.joinToString("+", transform = ::noteName),
                        "to" to it.toPitches.joinToString("+", transform = ::noteName),
                        "gapMs" to it.gapMs,
                        "coveredByPedal" to it.coveredByPedal,
                    )
                },
            )
        },
    )

    private fun <T> perHand(values: Map<Hand, T>, map: (T) -> Any) =
        values.toSortedMap().entries.associate { it.key.name to map(it.value) }

    /** Play mode chạy theo đồng hồ nên thời gian mỗi ô không nói lên điều gì. */
    private fun durations(session: SessionInfo, log: List<Judgement>): Map<Int, Double> =
        if (session.mode == PracticeMode.PLAY) emptyMap()
        else MeasureDurations.of(
            log.filter { it.result == JudgementResult.CORRECT }.map { PlayedAt(it.pass, it.measureIndex, it.timeMs) },
        )

    private fun byMeasure(report: PracticeReport, timings: List<StepTiming>, durations: Map<Int, Double>): List<Any> {
        val waits = timings.filter { it.waitMs != null }.groupBy { it.measureIndex }
        return report.byMeasure.map { m ->
            linkedMapOf(
                "measure" to m.measureIndex + 1,
                "correct" to m.correct,
                "wrong" to m.wrong,
                "missed" to m.missed,
                "lateChord" to m.lateChord,
                "durationMs" to durations[m.measureIndex],
                "longestWaitMs" to waits[m.measureIndex]?.maxOf { it.waitMs!! },
            )
        }
    }

    /** Một dòng cho mỗi mục chấm; bỏ trường không có để file gọn. */
    private fun notes(log: List<Judgement>, recording: Recording): List<Any> {
        val raw = recording.notes
        val presses = raw.indices.filter { raw[it].input.isOn }.associateBy { raw[it].input.pitch to raw[it].input.timeMs }
        return log.sortedBy { it.timeMs }.map { j ->
            val index = j.playedPitch?.let { presses[it to j.timeMs] }
            val press = index?.let { raw[it] }
            val release = if (index == null || press == null) null else {
                (index + 1 until raw.size).asSequence().map { raw[it] }
                    .firstOrNull { !it.input.isOn && it.input.pitch == press.input.pitch && it.source == press.source }
            }
            linkedMapOf(
                "tMs" to j.timeMs - recording.startMs,
                "measure" to j.measureIndex + 1,
                "pass" to j.pass.takeIf { it > 0 },
                "hand" to j.hand?.name,
                "expected" to j.expectedPitch?.let(::noteName),
                "played" to j.playedPitch?.let(::noteName),
                "result" to j.result.name,
                "offsetMs" to j.offsetMs,
                "nearestOffsetMs" to j.nearestOffsetMs,
                "heldMs" to if (press != null && release != null) release.input.timeMs - press.input.timeMs else null,
                "velocity" to press?.takeIf { it.source == InputSource.MIDI }?.input?.velocity,
            ).filterValues { it != null }
        }
    }

    /** Chỉ ghi lúc đạp và lúc nhả, bỏ các mức trung gian của half-pedal. */
    private fun pedals(recording: Recording): List<Any> {
        var down = false
        return recording.pedals.mapNotNull { p ->
            if (p.isDown == down) return@mapNotNull null
            down = p.isDown
            linkedMapOf("tMs" to p.timeMs - recording.startMs, "down" to p.isDown)
        }
    }
}
