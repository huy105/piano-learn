package com.example.pianoapp.analysis

import com.example.pianoapp.engine.Judgement
import com.example.pianoapp.engine.JudgementResult
import com.example.pianoapp.engine.JudgementResult.CORRECT
import com.example.pianoapp.engine.JudgementResult.MISSED
import com.example.pianoapp.engine.JudgementResult.WRONG
import com.example.pianoapp.engine.StepTiming
import com.example.pianoapp.midi.InputSource
import com.example.pianoapp.midi.NoteInput
import com.example.pianoapp.midi.PedalInput
import com.example.pianoapp.midi.Recorder
import com.example.pianoapp.midi.Recording
import com.example.pianoapp.score.model.Hand
import com.example.pianoapp.score.model.TempoChange
import com.example.pianoapp.score.model.TempoMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PracticeAnalyzerTest {

    private val tempo = TempoMap.constant(120.0) // 500 ms / phách
    private val empty = Recording(0.0, 0.0, emptyList(), emptyList())

    private fun j(
        step: Int,
        result: JudgementResult = CORRECT,
        time: Double = 0.0,
        hand: Hand? = Hand.RIGHT,
        pitch: Int = 60,
        offset: Double? = null,
        written: Double? = null,
        measure: Int = step / 4,
    ) = Judgement(0, step, measure, hand, pitch, pitch, result, time, offset, expectedDurationMs = written)

    /** Mỗi bước cách nhau 1 phách; [gaps] là thời gian thật (ms) giữa các bước. */
    private fun timings(gaps: List<Double>, beatsPerStep: Double = 1.0): List<StepTiming> {
        var time = 0.0
        return (listOf(0.0) + gaps).mapIndexed { i, gap ->
            time += gap
            StepTiming(0, i, (i * beatsPerStep).toInt() / 4, i * beatsPerStep, time, null)
        }
    }

    private fun tempoOf(gaps: List<Double>, log: List<Judgement> = emptyList(), map: TempoMap = tempo) =
        PracticeAnalyzer.analyze(log, timings(gaps), empty, map).waitTempo

    @Test fun `steady but slow playing is still even`() {
        val t = tempoOf(List(12) { 1000.0 })!!
        assertEquals(60.0, t.bpm, 1e-9)
        assertEquals(0.0, t.spreadPercent, 1e-9)
        assertEquals(0.0, t.changePercent!!, 1e-9)
        assertTrue(t.stalls.isEmpty())
    }

    @Test fun `slowing down gives a negative change`() {
        val t = tempoOf(List(6) { 500.0 } + List(6) { 600.0 })!!
        assertEquals(-16.67, t.changePercent!!, 0.01)
    }

    @Test fun `interval with a wrong note is excluded but still a stall`() {
        val gaps = List(12) { if (it == 5) 2000.0 else 500.0 }
        val t = tempoOf(gaps, listOf(j(step = 6, result = WRONG, hand = null)))!!
        assertEquals(11, t.cleanIntervals)
        assertEquals(120.0, t.bpm, 1e-9)
        assertEquals(1, t.stalls.size)
        assertEquals(300.0, t.stalls[0].slowerPercent, 1e-9)
        assertEquals(1, t.stalls[0].measureIndex)
    }

    @Test fun `written tempo change does not count as uneven`() {
        val map = TempoMap(listOf(TempoChange(0.0, 120.0), TempoChange(6.0, 60.0)))
        val t = tempoOf(List(6) { 500.0 } + List(6) { 1000.0 }, map = map)!!
        assertEquals(0.0, t.spreadPercent, 1e-9)
        assertEquals(120.0, t.bpm, 1e-9)
    }

    @Test fun `short notes are pooled into whole beats`() {
        // Móc đơn đánh lệch 200 / 300 ms nhưng mỗi phách vẫn tròn 500 ms
        val gaps = List(16) { if (it % 2 == 0) 200.0 else 300.0 }
        val t = PracticeAnalyzer.analyze(emptyList(), timings(gaps, beatsPerStep = 0.5), empty, tempo).waitTempo!!
        assertEquals(8, t.cleanIntervals)
        assertEquals(0.0, t.spreadPercent, 1e-9)
    }

    /** Ô 1–3 một tay đánh 500 ms/phách, ô 4–6 hai tay đánh 1000 ms/phách (mỗi ô 4 bước). */
    private fun oneThenTwoHands(): WaitTempo {
        val log = (0 until 24).flatMap { step ->
            val right = j(step)
            if (step < 12) listOf(right) else listOf(right, j(step, hand = Hand.LEFT, pitch = 48))
        }
        return tempoOf(List(23) { if (it < 12) 500.0 else 1000.0 }, log)!!
    }

    @Test fun `tempo is reported apart for one hand and two hand measures`() {
        val (one, both) = oneThenTwoHands().sections
        assertEquals(listOf(0, 1, 2), one.measureIndexes)
        assertEquals(listOf(3, 4, 5), both.measureIndexes)
        assertEquals(false to true, one.bothHands to both.bothHands)
        assertEquals(120.0, one.bpm, 1e-9)
        assertEquals(60.0, both.bpm, 1e-9)
    }

    @Test fun `slower two hand part is not called slowing down`() {
        val t = oneThenTwoHands()
        assertEquals(0.0, t.changePercent!!, 1e-9)
        assertEquals(0.0, t.spreadPercent, 1e-9)
    }

    @Test fun `lone held measure between two hand measures stays in the two hand group`() {
        // Ô 2 chỉ có nốt tay phải, ô 1 và ô 3 có cả hai tay
        val log = (0 until 12).flatMap { step ->
            val right = j(step)
            if (step / 4 == 1) listOf(right) else listOf(right, j(step, hand = Hand.LEFT, pitch = 48))
        }
        val section = tempoOf(List(11) { 500.0 }, log)!!.sections.single()
        assertEquals(true, section.bothHands)
        assertEquals(listOf(0, 1, 2), section.measureIndexes)
    }

    @Test fun `only intervals taking twice as long are stalls`() {
        val t = tempoOf(List(12) { if (it == 3) 900.0 else if (it == 8) 1100.0 else 500.0 })!!
        assertEquals(1, t.stalls.size)
        assertEquals(120.0, t.stalls[0].slowerPercent, 1e-9)
    }

    @Test fun `too few intervals gives no tempo`() {
        assertNull(tempoOf(List(7) { 500.0 }))
    }

    @Test fun `play offsets counts and chord spread`() {
        val log = listOf(
            j(0, time = 1000.0, offset = -20.0),
            j(0, time = 1040.0, offset = 20.0, pitch = 48, hand = Hand.LEFT),
            j(1, time = 1500.0, offset = 60.0),
            j(4, result = WRONG, hand = null),
            j(5, result = MISSED, hand = Hand.LEFT),
        )
        val r = PracticeAnalyzer.analyze(log, emptyList(), empty, tempo)
        assertEquals(20.0, r.offsets!!.medianMs, 1e-9)
        assertEquals(32.66, r.offsets!!.stdDevMs, 0.01)
        assertEquals(ChordStats(40.0, 40.0, 1), r.chords)
        assertEquals(listOf(MeasureCounts(0, 3, 0, 0, 0), MeasureCounts(1, 0, 1, 1, 0)), r.byMeasure)
        assertEquals(HandCounts(1, 1, 0), r.byHand[Hand.LEFT])
        assertNull(r.waitTempo)
    }

    private fun recording(source: InputSource): Recording {
        val r = Recorder(0.0)
        r.add(NoteInput(60, 70, true, 100.0), source)
        r.add(NoteInput(60, 0, false, 350.0), source)
        r.add(NoteInput(60, 90, true, 600.0), source)
        r.add(NoteInput(60, 0, false, 1100.0), source)
        return r.stop(2000.0)
    }

    private val twoNotes = listOf(j(0, time = 100.0, written = 500.0), j(4, time = 600.0, written = 500.0))

    @Test fun `hold velocity and pedal from a real keyboard`() {
        val rec = recording(InputSource.MIDI)
            .copy(pedals = listOf(PedalInput(127, 650.0), PedalInput(100, 700.0), PedalInput(0, 900.0)))
        val r = PracticeAnalyzer.analyze(twoNotes, emptyList(), rec, tempo)
        assertEquals(HoldStats(0.75, 2), r.hold!![Hand.RIGHT])
        assertEquals(VelocityStats(80.0, 10.0, 2), r.velocity!![Hand.RIGHT])
        assertEquals(PedalStats(1, listOf(1)), r.pedal)
    }

    @Test fun `virtual keyboard has no velocity or pedal`() {
        val r = PracticeAnalyzer.analyze(twoNotes, emptyList(), recording(InputSource.VIRTUAL), tempo)
        assertNull(r.velocity)
        assertNull(r.pedal)
        assertEquals(2, r.hold!![Hand.RIGHT]!!.count)
    }
}
