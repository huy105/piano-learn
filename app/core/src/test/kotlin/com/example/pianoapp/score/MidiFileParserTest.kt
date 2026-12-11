package com.example.pianoapp.score

import com.example.pianoapp.TestData
import com.example.pianoapp.TestData.midiFile
import com.example.pianoapp.TestData.off
import com.example.pianoapp.TestData.on
import com.example.pianoapp.TestData.tempo
import com.example.pianoapp.TestData.track
import com.example.pianoapp.score.model.Hand
import com.example.pianoapp.score.model.HandSelection
import com.example.pianoapp.score.model.StepBuilder
import com.example.pianoapp.score.parser.MidiFileParser
import com.example.pianoapp.score.parser.ScoreFormat
import com.example.pianoapp.score.parser.ScoreParseException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MidiFileParserTest {

    private val tpq = 480

    /** 2 track: track 0 = tempo + tay phải C5 D5, track 1 = tay trái C3 nốt trắng. Đổi tempo 60 ở beat 1. */
    private val twoTracks = midiFile(
        tpq,
        track(
            0 to tempo(120),
            0 to on(72), tpq to off(72),
            0 to tempo(60),
            0 to on(74), tpq to off(74),
        ),
        track(0 to on(48), tpq * 2 to off(48)),
    )

    @Test fun `two tracks map to right and left hand`() {
        val song = MidiFileParser.parse(twoTracks)
        assertEquals(listOf(48 to Hand.LEFT, 72 to Hand.RIGHT, 74 to Hand.RIGHT), song.notes.map { it.pitch to it.hand }.sortedBy { it.first })
        val d5 = song.notes.first { it.pitch == 74 }
        assertEquals(1.0, d5.startBeat, 1e-9)
        assertEquals(1.0, d5.durationBeats, 1e-9)
        assertEquals(listOf(120.0, 60.0), song.tempoChanges.map { Math.round(it.bpm).toDouble() })
        assertEquals(1.0, song.tempoChanges[1].beat, 1e-9)
    }

    @Test fun `single track splits hands at middle C and handles running status`() {
        // Running status: chỉ byte status đầu tiên, các event sau không lặp lại 0x90
        val data = midiFile(
            tpq,
            track(
                0 to on(60), 0 to intArrayOf(55, 70),   // C4 + G3 (running status)
                tpq to intArrayOf(60, 0),               // note on velocity 0 = off
                0 to intArrayOf(55, 0),
            ),
        )
        val song = MidiFileParser.parse(data)
        assertEquals(Hand.RIGHT, song.notes.first { it.pitch == 60 }.hand)
        assertEquals(Hand.LEFT, song.notes.first { it.pitch == 55 }.hand)
        assertTrue(song.notes.all { it.durationBeats == 1.0 })
    }

    @Test fun `drum channel is ignored`() {
        val data = midiFile(tpq, track(0 to on(60), 0 to on(36, ch = 9), tpq to off(60), 0 to off(36, ch = 9)))
        assertEquals(listOf(60), MidiFileParser.parse(data).notes.map { it.pitch })
    }

    @Test fun `midi converts to MusicXML and keeps onsets`() {
        val loaded = TestData.loader().load(twoTracks, "song.mid")
        assertEquals(ScoreFormat.MIDI, loaded.format)
        assertTrue(loaded.musicXml.contains("<staves>2</staves>"))
        val score = loaded.score
        assertEquals("song", score.title)
        val both = StepBuilder.build(score, HandSelection.BOTH)
        assertEquals(listOf(0.0, 1.0), both.map { it.startBeat })
        assertEquals(setOf(72, 48), both[0].pitches)
        assertEquals(120.0, score.tempoMap.initialBpm, 0.01)
        assertEquals(60.0, score.tempoMap.bpmAt(1.5), 0.01)
    }

    @Test fun `broken midi gives readable error`() {
        assertThrows(ScoreParseException::class.java) { MidiFileParser.parse("MThd".toByteArray()) }
        assertThrows(ScoreParseException::class.java) { MidiFileParser.parse(midiFile(tpq, track(0 to tempo(100)))) }
    }
}
