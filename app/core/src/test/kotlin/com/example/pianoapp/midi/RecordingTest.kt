package com.example.pianoapp.midi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingTest {

    private fun on(p: Int, t: Double, v: Int = 80) = NoteInput(p, v, true, t)
    private fun off(p: Int, t: Double) = NoteInput(p, 0, false, t)
    private fun Recording.events() = notes.map { Triple(it.input.pitch, it.input.isOn, it.input.timeMs) }

    @Test fun `parser reports sustain pedal separately from notes`() {
        val pedals = mutableListOf<PedalInput>()
        // Đạp pedal, nốt C4, CC7 (âm lượng, bỏ qua), nhả pedal bằng running status
        val bytes = byteArrayOf(0xB0.toByte(), 64, 127, 0x90.toByte(), 60, 100, 0xB0.toByte(), 7, 90, 64, 0)
        val notes = MidiEventParser().parse(bytes, 0, bytes.size, 3.0) { pedals += it }
        assertEquals(listOf(NoteInput(60, 100, true, 3.0)), notes)
        assertEquals(listOf(PedalInput(127, 3.0), PedalInput(0, 3.0)), pedals)
        assertTrue(pedals[0].isDown)
        assertFalse(pedals[1].isDown)
    }

    @Test fun `keeps velocity source and press release pairs`() {
        val r = Recorder(startMs = 0.0)
        r.add(on(60, 10.0, v = 55), InputSource.MIDI)
        r.add(off(60, 200.0), InputSource.MIDI)
        val rec = r.stop(500.0)
        assertEquals(listOf(Triple(60, true, 10.0), Triple(60, false, 200.0)), rec.events())
        assertEquals(55, rec.notes[0].input.velocity)
        assertEquals(InputSource.MIDI, rec.notes[0].source)
        assertEquals(500.0, rec.endMs, 0.0)
    }

    @Test fun `held keys and pedal are closed at stop`() {
        val r = Recorder(startMs = 0.0)
        r.addPedal(PedalInput(127, 5.0))
        r.add(on(60, 10.0), InputSource.MIDI)
        val rec = r.stop(300.0)
        assertEquals(listOf(Triple(60, true, 10.0), Triple(60, false, 300.0)), rec.events())
        assertEquals(listOf(PedalInput(127, 5.0), PedalInput(0, 300.0)), rec.pedals)
    }

    @Test fun `release without a press is dropped`() {
        val r = Recorder(startMs = 0.0)
        r.add(off(60, 10.0), InputSource.MIDI)
        assertTrue(r.stop(20.0).notes.isEmpty())
    }

    @Test fun `pressing a held key again closes the previous press`() {
        val r = Recorder(startMs = 0.0)
        r.add(on(60, 10.0), InputSource.MIDI)
        r.add(on(60, 50.0), InputSource.MIDI)
        val rec = r.stop(90.0)
        assertEquals(
            listOf(Triple(60, true, 10.0), Triple(60, false, 50.0), Triple(60, true, 50.0), Triple(60, false, 90.0)),
            rec.events(),
        )
    }

    @Test fun `real and virtual keys are tracked apart`() {
        val r = Recorder(startMs = 0.0)
        r.add(on(60, 10.0), InputSource.MIDI)
        r.add(off(60, 20.0), InputSource.VIRTUAL) // bàn phím ảo không giữ phím này
        r.add(off(60, 30.0), InputSource.MIDI)
        assertEquals(listOf(Triple(60, true, 10.0), Triple(60, false, 30.0)), r.stop(40.0).events())
    }

    @Test fun `events after stop are ignored`() {
        val r = Recorder(startMs = 0.0)
        r.stop(10.0)
        r.add(on(60, 20.0), InputSource.MIDI)
        r.addPedal(PedalInput(127, 20.0))
        val rec = r.stop(30.0)
        assertTrue(rec.notes.isEmpty())
        assertTrue(rec.pedals.isEmpty())
    }
}
