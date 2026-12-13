package com.example.pianoapp.engine

import com.example.pianoapp.TestData
import com.example.pianoapp.midi.MidiEventParser
import com.example.pianoapp.midi.NoteInput
import com.example.pianoapp.score.model.HandSelection
import com.example.pianoapp.score.model.LoopRange
import com.example.pianoapp.score.model.StepBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineTest {

    private val score = TestData.loader().load(TestData.TWO_HANDS_XML.toByteArray(), "ode.xml").score

    private fun on(p: Int, t: Double = 0.0) = NoteInput(p, 80, true, t)
    private fun off(p: Int, t: Double = 0.0) = NoteInput(p, 0, false, t)

    // ---------------- Wait mode ----------------

    @Test fun `wait mode needs every note of a two hand chord`() {
        val e = WaitModeEngine(StepBuilder.build(score, HandSelection.BOTH))
        assertEquals(setOf(64, 48, 55), e.state.value.targetPitches)

        e.onInput(on(64))
        assertEquals(0, e.state.value.stepIndex)
        assertEquals(setOf(64), e.state.value.correctPitches)

        e.onInput(on(48)); e.onInput(off(64)); e.onInput(off(48))
        assertEquals(0, e.state.value.stepIndex) // chưa đủ G3
        assertEquals(setOf(64, 48), e.state.value.correctPitches)

        e.onInput(on(55))
        assertEquals(1, e.state.value.stepIndex)
        assertTrue(e.state.value.correctPitches.isEmpty())
        assertEquals(setOf(64), e.state.value.targetPitches)
    }

    @Test fun `wrong note turns red while held and does not block`() {
        val e = WaitModeEngine(StepBuilder.build(score, HandSelection.RIGHT))
        e.onInput(on(70))
        assertEquals(setOf(70), e.state.value.wrongPitches)
        assertEquals(1, e.state.value.stats.wrong)
        e.onInput(off(70))
        assertTrue(e.state.value.wrongPitches.isEmpty())
        e.onInput(on(64))
        assertEquals(1, e.state.value.stepIndex)
    }

    @Test fun `repeated note needs a new key press`() {
        val e = WaitModeEngine(StepBuilder.build(score, HandSelection.RIGHT))
        e.onInput(on(64)) // bước 0: E4; bước 1 cũng là E4 nhưng không được tính luôn
        assertEquals(1, e.state.value.stepIndex)
        e.onInput(off(64)); e.onInput(on(64))
        assertEquals(2, e.state.value.stepIndex)
    }

    @Test fun `practicing one hand ignores the other hand`() {
        val e = WaitModeEngine(StepBuilder.build(score, HandSelection.LEFT))
        assertEquals(1, e.state.value.stepCount)
        e.onInput(on(48)); e.onInput(on(55))
        assertTrue(e.state.value.finished)
        assertEquals(2, e.state.value.stats.correct)
        assertEquals(1.0, e.state.value.stats.accuracy, 1e-9)
    }

    @Test fun `wait mode loops back to first step of the loop`() {
        val steps = StepBuilder.build(score, HandSelection.RIGHT, LoopRange(0, 0))
        val e = WaitModeEngine(steps, loop = true)
        listOf(64, 64, 65, 67).forEach { e.onInput(on(it)); e.onInput(off(it)) }
        assertFalse(e.state.value.finished)
        assertEquals(0, e.state.value.stepIndex)
        assertEquals(8, e.state.value.stats.totalNotes)
    }

    @Test fun `cursor index follows the step`() {
        val e = WaitModeEngine(StepBuilder.build(score, HandSelection.RIGHT))
        listOf(64, 64, 65, 67).forEach { e.onInput(on(it)) }
        assertEquals(4, e.state.value.cursorIndex)
    }

    // ---------------- Hợp âm phải đánh cùng lúc ----------------
    // Bước 0 (cả hai tay) là hợp âm E4 + C3 + G3.

    @Test fun `chord within the window counts as together`() {
        val e = WaitModeEngine(StepBuilder.build(score, HandSelection.BOTH), chordWindowMs = 200.0)
        e.onInput(on(64, 1000.0)); e.onInput(on(48, 1080.0)); e.onInput(on(55, 1190.0))
        assertEquals(1, e.state.value.stepIndex)
        assertEquals(0, e.state.value.stats.wrong)
        assertEquals(3, e.state.value.stats.correct)
        assertFalse(e.state.value.chordLate)
    }

    @Test fun `chord played too spread out is wrong and must be replayed`() {
        val e = WaitModeEngine(StepBuilder.build(score, HandSelection.BOTH), chordWindowMs = 200.0)
        e.onInput(on(64, 1000.0)); e.onInput(on(48, 1050.0))
        e.onInput(on(55, 1500.0)) // muộn 500 ms so với nốt đầu
        var st = e.state.value
        assertEquals(0, st.stepIndex) // chưa qua bước
        assertTrue(st.chordLate)
        assertTrue(st.correctPitches.isEmpty()) // các nốt đã xanh bị xoá
        assertEquals(1, st.stats.wrong); assertEquals(1, st.stats.lateChords)
        assertEquals(0, st.stats.correct)

        listOf(64, 48, 55).forEach { e.onInput(off(it, 1600.0)) }
        e.onInput(on(64, 2000.0)); e.onInput(on(48, 2010.0)); e.onInput(on(55, 2020.0))
        st = e.state.value
        assertEquals(1, st.stepIndex)
        assertFalse(st.chordLate)
        assertEquals(3, st.stats.correct) // không đếm trùng lần đánh hỏng
        assertEquals(1, st.stats.wrong)
    }

    @Test fun `replaying the chord together after a wrong try passes at once`() {
        // Lỗi người dùng báo: đúng 1 nốt + sai 1 nốt, nhấc tay, rồi đánh lại cả hợp âm cùng lúc
        // thì bị tính "chưa cùng lúc" và phải đánh thêm một lần nữa.
        val e = WaitModeEngine(StepBuilder.build(score, HandSelection.BOTH), chordWindowMs = 200.0)
        e.onInput(on(64, 1000.0)); e.onInput(on(50, 1010.0)) // E4 đúng, D3 sai (lẽ ra C3)
        e.onInput(off(64, 1300.0)); e.onInput(off(50, 1300.0))
        e.onInput(on(64, 2000.0)); e.onInput(on(48, 2010.0)); e.onInput(on(55, 2020.0)) // đánh lại cả hợp âm cùng lúc
        val st = e.state.value
        assertEquals(1, st.stepIndex)
        assertFalse(st.chordLate)
        assertEquals(1, st.stats.wrong) // chỉ nốt D3 sai
        assertEquals(0, st.stats.lateChords)
    }

    @Test fun `replaying in a different order also passes`() {
        val e = WaitModeEngine(StepBuilder.build(score, HandSelection.BOTH), chordWindowMs = 200.0)
        e.onInput(on(64, 1000.0)); e.onInput(off(64, 1100.0))
        e.onInput(on(55, 3000.0)); e.onInput(on(48, 3005.0)); e.onInput(on(64, 3010.0)) // nốt khác đánh trước
        assertEquals(1, e.state.value.stepIndex)
        assertEquals(0, e.state.value.stats.wrong)
    }

    @Test fun `holding a chord note and adding the rest late is still wrong`() {
        val e = WaitModeEngine(StepBuilder.build(score, HandSelection.BOTH), chordWindowMs = 200.0)
        e.onInput(on(64, 1000.0)) // giữ E4
        e.onInput(on(48, 1600.0)); e.onInput(on(55, 1610.0)) // thêm hai nốt kia muộn
        val st = e.state.value
        assertEquals(0, st.stepIndex)
        assertTrue(st.chordLate)
        assertEquals(1, st.stats.lateChords)
    }

    @Test fun `chord check off keeps the old behaviour`() {
        val e = WaitModeEngine(StepBuilder.build(score, HandSelection.BOTH))
        e.onInput(on(64, 0.0)); e.onInput(on(48, 5_000.0)); e.onInput(on(55, 10_000.0))
        assertEquals(1, e.state.value.stepIndex)
        assertEquals(0, e.state.value.stats.wrong)
    }

    @Test fun `single notes are never late chords`() {
        val e = WaitModeEngine(StepBuilder.build(score, HandSelection.RIGHT), chordWindowMs = 100.0)
        e.onInput(on(64, 0.0)); e.onInput(off(64, 10.0)); e.onInput(on(64, 5_000.0))
        assertEquals(2, e.state.value.stepIndex)
        assertEquals(0, e.state.value.stats.wrong)
    }

    @Test fun `play mode marks a late chord note wrong`() {
        // Cả hai tay, tempo 120: bước 0 (E4 + C3 + G3) ở 1000 ms
        val e = PlayModeEngine(
            steps = StepBuilder.build(score, HandSelection.BOTH),
            tempo = TempoController(score.tempoMap),
            endBeat = score.totalBeats,
            chordWindowMs = 100.0,
        )
        e.start(0.0)
        e.onInput(on(64, 900.0)); e.onInput(on(48, 950.0)) // cùng lúc (cách 50 ms)
        e.onInput(on(55, 1150.0)) // vẫn trong ±200 ms của nhịp nhưng muộn 250 ms so với nốt đầu
        var st = e.state.value
        assertEquals(2, st.stats.correct)
        assertEquals(1, st.stats.wrong); assertEquals(1, st.stats.lateChords)
        assertTrue(st.chordLate)
        e.tick(1150.0)
        assertEquals(setOf(64, 48), e.state.value.correctPitches) // nốt muộn không xanh
        var t = 1150.0
        while (t < 1400) { e.tick(t); t += 16.0 }
        st = e.state.value
        assertEquals(0, st.stats.missed) // nốt muộn không bị tính thêm "trượt"
    }

    // ---------------- Màu cố định cho bước đã xong ----------------

    @Test fun `wait mode marks every finished note green, single notes too`() {
        val e = WaitModeEngine(StepBuilder.build(score, HandSelection.BOTH))
        e.onInput(on(64)); e.onInput(on(48)); e.onInput(on(55)) // bước 0: hợp âm
        listOf(64, 48, 55).forEach { e.onInput(off(it)) }
        e.onInput(on(64)) // bước 1: nốt đơn, xong ngay
        val marks = e.state.value.marks
        assertEquals(mapOf(64 to NoteMark.CORRECT, 48 to NoteMark.CORRECT, 55 to NoteMark.CORRECT), marks[0])
        assertEquals(mapOf(64 to NoteMark.CORRECT), marks[1])
        assertEquals(2, marks.size)
    }

    @Test fun `wait mode loop clears marks for the new pass`() {
        val e = WaitModeEngine(StepBuilder.build(score, HandSelection.RIGHT, LoopRange(0, 0)), loop = true)
        listOf(64, 64, 65).forEach { e.onInput(on(it)); e.onInput(off(it)) }
        assertEquals(3, e.state.value.marks.size)
        e.onInput(on(67)) // hết ô 1 -> quay về đầu
        assertTrue(e.state.value.marks.isEmpty())
    }

    @Test fun `play mode marks hit notes green and missed notes red`() {
        val e = playEngine()
        e.start(0.0)
        e.onInput(on(64, 1000.0)) // bước 0 đúng; bước 1 (1500 ms) bỏ qua
        var t = 0.0
        while (t < 1800) { e.tick(t); t += 16.0 }
        val marks = e.state.value.marks
        assertEquals(mapOf(64 to NoteMark.CORRECT), marks[0])
        assertEquals(mapOf(64 to NoteMark.WRONG), marks[1])
    }

    // ---------------- Play mode ----------------
    // Tempo 120 ⇒ 500 ms / phách; lead-in 2 phách = 1000 ms. Bước i (tay phải, ô 1) ở 1000 + 500·i ms.

    private fun playEngine(loop: LoopRange? = null) = PlayModeEngine(
        steps = StepBuilder.build(score, HandSelection.RIGHT, loop),
        tempo = TempoController(score.tempoMap),
        endBeat = loop?.let { score.measures[it.endMeasure].let { m -> m.startBeat + m.lengthBeats } } ?: score.totalBeats,
        loop = loop != null,
    )

    @Test fun `play position for falling notes`() {
        val e = playEngine()
        assertEquals(-2.0, e.positionBeat(0.0), 1e-9)   // chưa bắt đầu: trước nốt đầu 2 phách lead-in
        e.start(0.0)
        assertEquals(-2.0, e.positionBeat(0.0), 1e-9)
        assertEquals(0.0, e.positionBeat(1000.0), 1e-9) // hết lead-in: nốt đầu chạm vạch
        assertEquals(1.0, e.positionBeat(1500.0), 1e-9)
        e.pause(1500.0)
        assertEquals(1.0, e.positionBeat(4000.0), 1e-9) // tạm dừng: đứng yên
        e.resume(4000.0)
        assertEquals(2.0, e.positionBeat(4500.0), 1e-9)
    }

    @Test fun `play mode grades perfect good and wrong`() {
        val e = playEngine()
        e.start(0.0)
        e.onInput(on(64, 1030.0)) // lệch 30 ms
        assertEquals(Grade.PERFECT, e.state.value.lastGrade)
        e.onInput(on(64, 1650.0)) // bước 1 ở 1500, lệch 150 ms
        assertEquals(Grade.GOOD, e.state.value.lastGrade)
        e.onInput(on(65, 1700.0)) // F4 ở 2000, lệch 300 ms ⇒ sai
        val st = e.state.value.stats
        assertEquals(2, st.correct); assertEquals(1, st.perfect); assertEquals(1, st.good); assertEquals(1, st.wrong)
    }

    @Test fun `play mode counts missed notes and finishes`() {
        val e = playEngine()
        e.start(0.0)
        e.onInput(on(64, 1000.0))
        var t = 0.0
        while (t < 10_000 && !e.state.value.finished) { e.tick(t); t += 16.0 }
        assertTrue(e.state.value.finished)
        assertEquals(1, e.state.value.stats.correct)
        assertEquals(4, e.state.value.stats.missed)
        assertNull(e.state.value.currentStep)
    }

    @Test fun `cursor moves with time`() {
        val e = playEngine()
        e.start(0.0)
        e.tick(500.0); assertEquals(0, e.state.value.stepIndex)
        e.tick(1450.0); assertEquals(1, e.state.value.stepIndex) // 100 ms trước bước 1
        e.tick(2600.0); assertEquals(3, e.state.value.stepIndex)
    }

    @Test fun `pause shifts the timeline`() {
        val e = playEngine()
        e.start(0.0)
        e.pause(200.0)
        e.resume(1200.0) // dừng 1000 ms
        e.onInput(on(64, 2000.0)) // bước 0 giờ ở 2000 ms
        assertEquals(Grade.PERFECT, e.state.value.lastGrade)
    }

    @Test fun `changing tempo while playing keeps position`() {
        val e = playEngine()
        e.start(0.0)
        val before = e.beatAt(1500.0)
        e.changeRatio(0.5, 1500.0)
        assertEquals(before, e.beatAt(1500.0), 1e-9)
        assertEquals(before + 0.5, e.beatAt(2000.0), 1e-9) // 50% ⇒ 1000 ms / phách
    }

    @Test fun `play mode loop restarts instead of finishing`() {
        val e = playEngine(LoopRange(0, 0))
        e.start(0.0)
        var t = 0.0
        while (t < 4000) { e.tick(t); t += 16.0 }
        assertFalse(e.state.value.finished)
        assertTrue(e.state.value.stats.totalNotes >= 8)
    }

    @Test fun `play mode loop waits before the next pass`() {
        val e = playEngine(LoopRange(0, 0))
        e.start(0.0)
        var t = 0.0
        while (e.state.value.stats.totalNotes < 8) { e.tick(t); t += 16.0 }
        val restartAt = t - 16.0
        // Ngay khi loop: đứng trước nốt đầu 2000 ms (= 4 phách ở tempo 120)
        assertEquals(-4.0, e.positionBeat(restartAt), 1e-9)
        assertEquals(0, e.state.value.stepIndex)
        // Trong lúc nghỉ vẫn giữ màu của lượt vừa xong
        assertTrue(e.state.value.marks.isNotEmpty())
        e.tick(restartAt + 1000.0)
        assertTrue(e.state.value.marks.isNotEmpty())
        // Gần tới nốt đầu của lượt mới thì xoá
        e.tick(restartAt + PlayModeEngine.DEFAULT_LOOP_GAP_MS - 100.0)
        assertTrue(e.state.value.marks.isEmpty())
        // Nốt đầu của lượt mới tới sau đúng 2000 ms
        e.onInput(on(64, restartAt + PlayModeEngine.DEFAULT_LOOP_GAP_MS))
        assertEquals(Grade.PERFECT, e.state.value.lastGrade)
    }

    // ---------------- MIDI bytes ----------------

    @Test fun `midi event parser handles running status and velocity zero`() {
        val p = MidiEventParser()
        val bytes = byteArrayOf(0x90.toByte(), 60, 100, 64, 90, 60, 0, 0xF8.toByte(), 0x80.toByte(), 64, 0)
        val events = p.parse(bytes, 0, bytes.size, 5.0)
        assertEquals(
            listOf(NoteInput(60, 100, true, 5.0), NoteInput(64, 90, true, 5.0), NoteInput(60, 0, false, 5.0), NoteInput(64, 0, false, 5.0)),
            events,
        )
        // message bị chia làm 2 lần gửi
        assertTrue(p.parse(byteArrayOf(0x90.toByte(), 62), 0, 2, 6.0).isEmpty())
        assertEquals(listOf(NoteInput(62, 70, true, 7.0)), p.parse(byteArrayOf(70), 0, 1, 7.0))
    }
}
