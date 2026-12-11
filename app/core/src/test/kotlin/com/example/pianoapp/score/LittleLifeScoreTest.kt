package com.example.pianoapp.score

import com.example.pianoapp.TestData
import com.example.pianoapp.score.model.Hand
import com.example.pianoapp.score.model.HandSelection
import com.example.pianoapp.score.model.StepBuilder
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Kiểm tra bai-hat/LittleLife.musicxml (tạo từ bai-hat/LittleLife.md) đọc được và đúng với phân tích. */
class LittleLifeScoreTest {

    private val file = File("../../bai-hat/LittleLife.musicxml")

    private fun score() = TestData.loader().load(file.readBytes(), file.name).score

    @Test fun `little life matches the written analysis`() {
        assumeTrue("không thấy ${file.absolutePath}", file.exists())
        val s = score()
        assertEquals("Little Life", s.title)
        assertEquals(7, s.measures.size)
        assertEquals(3, s.timeSignature.beats); assertEquals(4, s.timeSignature.beatType)
        assertEquals(3.0, s.measures[0].lengthBeats, 1e-9)
        // OpenSheetMusicDisplay đếm đúng 25 điểm dừng con trỏ cho file này (đã kiểm tra bằng trình duyệt)
        assertEquals(25, s.cursorBeats.size)

        // Tay trái: mỗi ô bass + quãng đôi x2 = 5 nốt, bass đi F E D E F E D
        val lh = s.notes.filter { it.hand == Hand.LEFT }
        assertEquals(35, lh.size)
        val bass = lh.filter { it.startBeat % 3.0 == 0.0 }.map { it.pitch }
        assertEquals(listOf(53, 52, 50, 52, 53, 52, 50), bass) // F3 E3 D3 E3 F3 E3 D3 (như ảnh gốc)
        // Quãng đôi phách 2 và 3 luôn là A3 + C4 (dòng kẻ trên cùng + dòng kẻ phụ)
        val doubleStops = lh.filter { it.startBeat % 3.0 != 0.0 }.map { it.pitch }.toSet()
        assertEquals(setOf(57, 60), doubleStops)

        // Tay phải: nghỉ ô 1-4, ô 5-6 = 5 nốt, ô 7 = 1 nốt trắng chấm dôi
        val rh = s.notes.filter { it.hand == Hand.RIGHT }
        assertEquals(11, rh.size)
        assertEquals(12.0, rh.first().startBeat, 1e-9)
        assertEquals(listOf(77, 65, 69, 72, 77, 76, 64, 69, 72, 76, 76), rh.map { it.pitch })
        assertEquals(3.0, rh.last().durationBeats, 1e-9)
    }

    @Test fun `little life steps for each hand`() {
        assumeTrue(file.exists())
        val s = score()
        assertEquals(7 * 3, StepBuilder.build(s, HandSelection.LEFT).size)
        assertEquals(11, StepBuilder.build(s, HandSelection.RIGHT).size) // ô 5: 5 nốt, ô 6: 5 nốt, ô 7: 1 nốt
    }
}
