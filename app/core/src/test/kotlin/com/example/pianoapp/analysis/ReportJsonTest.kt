package com.example.pianoapp.analysis

import com.example.pianoapp.TestData
import com.example.pianoapp.engine.PlayModeEngine
import com.example.pianoapp.engine.PracticeMode
import com.example.pianoapp.engine.TempoController
import com.example.pianoapp.engine.WaitModeEngine
import com.example.pianoapp.midi.InputSource
import com.example.pianoapp.midi.NoteInput
import com.example.pianoapp.midi.PedalInput
import com.example.pianoapp.midi.Recorder
import com.example.pianoapp.score.model.HandSelection
import com.example.pianoapp.score.model.Score
import com.example.pianoapp.score.model.StepBuilder
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class ReportJsonTest {

    private val score = TestData.loader().load(TestData.TWO_HANDS_XML.toByteArray(), "ode.xml").score

    private fun session(score: Score, mode: PracticeMode) = SessionInfo(
        songId = 7, song = "Bài \"thử\"\n\\", composer = null, mode = mode, hands = HandSelection.BOTH,
        bpm = 90, tempoPercent = 75, loop = null, fromMeasure = 0, chordWindowMs = 200, startedAt = "2026-01-31T20:15:00",
    )

    /** Đánh đúng cả bài ở Wait mode, mỗi phách [beatMs], qua bàn phím [source]. */
    private fun playThrough(score: Score, source: InputSource, beatMs: Double = 500.0): String {
        val steps = StepBuilder.build(score, HandSelection.BOTH)
        val engine = WaitModeEngine(steps)
        val recorder = Recorder(1000.0)
        fun send(input: NoteInput) { recorder.add(input, source); engine.onInput(input) }
        steps.forEach { step ->
            val t = 2000.0 + step.startBeat * beatMs
            step.pitches.forEach { send(NoteInput(it, 70, true, t)) }
            step.pitches.forEach { send(NoteInput(it, 0, false, t + 200)) }
        }
        recorder.addPedal(PedalInput(127, 2100.0))
        val recording = recorder.stop(2000.0 + score.totalBeats * beatMs)
        return ReportJson.build(
            session(score, PracticeMode.WAIT), engine.judgements(), engine.stepTimings(), recording, score.tempoMap,
        )
    }

    @Test fun `report is valid json with the planned sections`() {
        val json = JSONObject(playThrough(score, InputSource.MIDI))
        assertEquals(1, json.getInt("version"))
        assertTrue(json.getString("guide").contains("WRONG"))
        val session = json.getJSONObject("session")
        assertEquals("Bài \"thử\"\n\\", session.getString("song"))
        assertEquals("midi", session.getString("input"))
        assertTrue(session.isNull("loop"))
        assertEquals(json.getJSONObject("summary").getInt("correct"), json.getJSONArray("notes").length())
        val first = json.getJSONArray("notes").getJSONObject(0)
        assertEquals(70, first.getInt("velocity"))
        assertEquals(200, first.getInt("heldMs"))
        assertEquals(1000, first.getInt("tMs"))
        assertEquals(1, first.getInt("measure"))
        assertEquals(2, json.getJSONArray("pedal").length()) // đạp, và tự nhả lúc dừng
    }

    @Test fun `virtual keyboard report has null velocity`() {
        val json = JSONObject(playThrough(score, InputSource.VIRTUAL))
        assertEquals("virtual", json.getJSONObject("session").getString("input"))
        assertTrue(json.getJSONObject("summary").isNull("velocity"))
        assertTrue(!json.getJSONArray("notes").getJSONObject(0).has("velocity"))
    }

    @Test fun `play mode report keeps offsets`() {
        val steps = StepBuilder.build(score, HandSelection.RIGHT)
        val engine = PlayModeEngine(steps, TempoController(score.tempoMap), score.totalBeats)
        val recorder = Recorder(0.0)
        engine.start(0.0)
        val input = NoteInput(64, 80, true, 1040.0)
        recorder.add(input, InputSource.MIDI)
        engine.onInput(input)
        val json = JSONObject(
            ReportJson.build(
                session(score, PracticeMode.PLAY), engine.judgements(), emptyList(), recorder.stop(1500.0), score.tempoMap,
            ),
        )
        assertEquals(40, json.getJSONObject("summary").getJSONObject("offsets").getInt("medianMs"))
        assertEquals(40, json.getJSONArray("notes").getJSONObject(0).getInt("offsetMs"))
        assertTrue(json.getJSONObject("summary").isNull("waitTempo"))
    }

    @Test fun `whole Little Life report stays under 200 KB`() {
        val file = File("../../bai-hat/LittleLife/LittleLife.musicxml")
        assumeTrue(file.exists())
        val little = TestData.loader().load(file.readBytes(), file.name).score
        val text = playThrough(little, InputSource.MIDI, beatMs = 700.0)
        val bytes = text.toByteArray().size
        println("Little Life report: $bytes bytes")
        assertTrue("$bytes bytes", bytes < 200 * 1024)
        assertEquals(60000 / 700.0, JSONObject(text).getJSONObject("summary").getJSONObject("waitTempo").getDouble("bpm"), 30.0)
    }
}
