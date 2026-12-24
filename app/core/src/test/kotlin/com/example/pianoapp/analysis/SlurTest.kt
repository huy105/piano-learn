package com.example.pianoapp.analysis

import com.example.pianoapp.engine.Judgement
import com.example.pianoapp.engine.JudgementResult.CORRECT
import com.example.pianoapp.midi.InputSource
import com.example.pianoapp.midi.NoteInput
import com.example.pianoapp.midi.PedalInput
import com.example.pianoapp.midi.Recorder
import com.example.pianoapp.score.model.Hand
import com.example.pianoapp.score.model.Slur
import com.example.pianoapp.score.model.SlurNote
import com.example.pianoapp.score.model.TempoMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlurTest {

    /** Ba nốt 65-69-72 dưới một dấu luyến, mỗi nốt một nửa phách. */
    private val slur = Slur(Hand.RIGHT, 4, listOf(SlurNote(0.0, 65), SlurNote(0.5, 69), SlurNote(1.0, 72)))

    private fun analyze(
        holds: List<Double>,
        pedals: List<Pair<Int, Double>> = emptyList(),
        source: InputSource = InputSource.MIDI,
        slurs: List<Slur> = listOf(slur),
    ): SlurStats? {
        val recorder = Recorder(0.0)
        val log = slur.notes.mapIndexed { i, n ->
            val on = 1000.0 + i * 300.0
            recorder.add(NoteInput(n.pitch, 60, true, on), source)
            recorder.add(NoteInput(n.pitch, 0, false, on + holds[i]), source)
            Judgement(0, i, 4, Hand.RIGHT, n.pitch, n.pitch, CORRECT, on, startBeat = n.startBeat)
        }
        pedals.forEach { (value, time) -> recorder.addPedal(PedalInput(value, time)) }
        return PracticeAnalyzer.analyze(log, emptyList(), recorder.stop(3000.0), TempoMap.constant(120.0), slurs).slurs
    }

    @Test fun `holding each note into the next is connected`() {
        // 280 ms: hở 20 ms, trong ngưỡng; 700 ms: giữ chồng sang cả nốt thứ ba
        val stats = analyze(listOf(700.0, 280.0, 100.0))!!
        assertEquals(2, stats.transitions)
        assertTrue(stats.breaks.isEmpty())
    }

    @Test fun `releasing early is a break`() {
        val stats = analyze(listOf(180.0, 310.0, 100.0))!!
        val only = stats.breaks.single()
        assertEquals(listOf(65), only.fromPitches)
        assertEquals(listOf(69), only.toPitches)
        assertEquals(120.0, only.gapMs, 1e-9)
        assertEquals(false, only.coveredByPedal)
    }

    @Test fun `pedal held over the gap covers it`() {
        val stats = analyze(listOf(180.0, 310.0, 100.0), pedals = listOf(127 to 900.0, 0 to 2000.0))!!
        assertTrue(stats.breaks.single().coveredByPedal)
    }

    @Test fun `pedal lifted inside the gap does not cover it`() {
        val stats = analyze(listOf(180.0, 310.0, 100.0), pedals = listOf(127 to 900.0, 0 to 1250.0, 127 to 1280.0))!!
        assertEquals(false, stats.breaks.single().coveredByPedal)
    }

    @Test fun `virtual keyboard and songs without slurs are not judged`() {
        assertNull(analyze(listOf(100.0, 100.0, 100.0), source = InputSource.VIRTUAL))
        assertNull(analyze(listOf(100.0, 100.0, 100.0), slurs = emptyList()))
    }
}
