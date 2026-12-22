package com.example.pianoapp.engine

import com.example.pianoapp.TestData
import com.example.pianoapp.engine.JudgementResult.CORRECT
import com.example.pianoapp.engine.JudgementResult.LATE_CHORD
import com.example.pianoapp.engine.JudgementResult.MISSED
import com.example.pianoapp.engine.JudgementResult.WRONG
import com.example.pianoapp.midi.NoteInput
import com.example.pianoapp.score.model.Hand
import com.example.pianoapp.score.model.HandSelection
import com.example.pianoapp.score.model.LoopRange
import com.example.pianoapp.score.model.StepBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JudgementTest {

    private val score = TestData.loader().load(TestData.TWO_HANDS_XML.toByteArray(), "ode.xml").score

    private fun on(p: Int, t: Double = 0.0) = NoteInput(p, 80, true, t)
    private fun off(p: Int, t: Double = 0.0) = NoteInput(p, 0, false, t)

    private fun assertMatchesStats(e: PracticeEngine) {
        val log = e.judgements()
        val stats = e.state.value.stats
        assertEquals(stats.correct, log.count { it.result == CORRECT })
        assertEquals(stats.wrong, log.count { it.result == WRONG || it.result == LATE_CHORD })
        assertEquals(stats.missed, log.count { it.result == MISSED })
    }

    @Test fun `wait mode logs each note with its press time and hand`() {
        val e = WaitModeEngine(StepBuilder.build(score, HandSelection.BOTH), chordWindowMs = 200.0)
        e.onInput(on(64, 1000.0)); e.onInput(on(48, 1020.0)); e.onInput(on(55, 1050.0))
        val log = e.judgements().sortedBy { it.timeMs }
        assertEquals(listOf(1000.0, 1020.0, 1050.0), log.map { it.timeMs })
        assertEquals(listOf(Hand.RIGHT, Hand.LEFT, Hand.LEFT), log.map { it.hand })
        assertTrue(log.all { it.result == CORRECT && it.offsetMs == null })
        assertMatchesStats(e)
    }

    @Test fun `wait mode step timing uses the successful attempt`() {
        val e = WaitModeEngine(StepBuilder.build(score, HandSelection.BOTH), chordWindowMs = 200.0)
        e.onInput(on(64, 1000.0)); e.onInput(on(48, 1600.0)) // đánh rải: E4 còn giữ
        listOf(64, 48).forEach { e.onInput(off(it, 1700.0)) }
        e.onInput(on(70, 1800.0)) // phím sai
        e.onInput(on(64, 2000.0)); e.onInput(on(48, 2010.0)); e.onInput(on(55, 2030.0))
        e.onInput(off(64, 2100.0)); e.onInput(on(64, 2600.0)) // bước 1

        val timings = e.stepTimings()
        assertEquals(listOf(2000.0, 2600.0), timings.map { it.onsetMs })
        assertEquals(listOf(0.0, 1.0), timings.map { it.startBeat })
        assertNull(timings[0].waitMs)
        assertEquals(570.0, timings[1].waitMs!!, 1e-9) // từ 2030 tới 2600
        assertEquals(listOf(LATE_CHORD, WRONG), e.judgements().take(2).map { it.result })
        assertNull(e.judgements()[1].hand)
        assertEquals(70, e.judgements()[1].playedPitch)
        assertMatchesStats(e)
    }

    @Test fun `wait mode loop numbers the passes and reset clears the log`() {
        val e = WaitModeEngine(StepBuilder.build(score, HandSelection.RIGHT, LoopRange(0, 0)), loop = true)
        repeat(2) { listOf(64, 64, 65, 67).forEach { e.onInput(on(it)); e.onInput(off(it)) } }
        assertEquals(listOf(0, 1), e.judgements().map { it.pass }.distinct())
        assertEquals(listOf(0, 1), e.stepTimings().map { it.pass }.distinct())
        assertMatchesStats(e)
        e.reset()
        assertTrue(e.judgements().isEmpty())
        assertTrue(e.stepTimings().isEmpty())
    }

    // Tay phải, ô 1, tempo 120: bước i ở 1000 + 500·i ms
    private fun playEngine(loop: LoopRange? = null) = PlayModeEngine(
        steps = StepBuilder.build(score, HandSelection.RIGHT, loop),
        tempo = TempoController(score.tempoMap),
        endBeat = loop?.let { score.measures[it.endMeasure].let { m -> m.startBeat + m.lengthBeats } } ?: score.totalBeats,
        loop = loop != null,
    )

    private fun PlayModeEngine.runUntil(from: Double, to: Double) {
        var t = from
        while (t < to) { tick(t); t += 16.0 }
    }

    @Test fun `play mode logs signed offsets`() {
        val e = playEngine()
        e.start(0.0)
        e.onInput(on(64, 970.0))  // sớm 30
        e.onInput(on(64, 1650.0)) // muộn 150
        assertEquals(listOf(-30.0, 150.0), e.judgements().map { it.offsetMs })
        assertMatchesStats(e)
    }

    @Test fun `play mode wrong note points to the nearest step with that pitch`() {
        val e = playEngine()
        e.start(0.0)
        e.tick(1900.0)
        e.onInput(on(65, 2350.0)) // F4 ở 2000: muộn 350 ms, ngoài cửa sổ chấm
        e.onInput(on(30, 2360.0)) // phím không có trong bài
        val (late, stray) = e.judgements().filter { it.result == WRONG }
        assertEquals(2, late.nearestStepIndex)
        assertEquals(350.0, late.nearestOffsetMs!!, 1e-9)
        assertNull(late.offsetMs)
        assertNull(stray.nearestStepIndex)
    }

    @Test fun `play mode log matches stats across loop passes and tempo change`() {
        val e = playEngine(LoopRange(0, 0))
        e.start(0.0)
        e.onInput(on(64, 1000.0))
        e.runUntil(0.0, 1500.0)
        e.changeRatio(0.5, 1500.0)
        e.onInput(on(64, 1500.0))
        e.onInput(on(30, 1600.0))
        e.runUntil(1500.0, 15_000.0)
        assertTrue(e.judgements().any { it.pass == 1 && it.result == MISSED })
        assertNull(e.judgements().first { it.result == MISSED }.playedPitch)
        assertMatchesStats(e)
        e.reset()
        assertTrue(e.judgements().isEmpty())
    }

    @Test fun `play mode logs late chord notes`() {
        val e = PlayModeEngine(
            steps = StepBuilder.build(score, HandSelection.BOTH),
            tempo = TempoController(score.tempoMap),
            endBeat = score.totalBeats,
            chordWindowMs = 100.0,
        )
        e.start(0.0)
        e.onInput(on(64, 900.0)); e.onInput(on(48, 950.0)); e.onInput(on(55, 1150.0))
        assertEquals(listOf(CORRECT, CORRECT, LATE_CHORD), e.judgements().map { it.result })
        assertEquals(150.0, e.judgements()[2].offsetMs!!, 1e-9)
        assertMatchesStats(e)
    }
}
