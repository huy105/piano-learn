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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * File .mid được chuyển thành MusicXML rồi đọc lại để luyện. Số điểm dừng của con trỏ (cursorBeats)
 * phải bằng số bước mà OpenSheetMusicDisplay đếm được: đã kiểm tra bằng trình duyệt headless
 * với đúng file này (OSMD: 15 bước, 23 nốt).
 */
class MidiRoundTripTest {

    private val q = 480

    private fun odeToJoy(): ByteArray {
        val rh = listOf(64, 64, 65, 67, 67, 65, 64, 62, 60, 60, 62, 64, 64, 62, 62)
        val rhEvents = mutableListOf<Pair<Int, IntArray>>(0 to tempo(100))
        rh.forEachIndexed { i, p ->
            if (i == 8) rhEvents += 0 to tempo(80)
            rhEvents += 0 to on(p)
            rhEvents += (if (i == 14) q * 2 else q) to off(p)
        }
        val lhEvents = mutableListOf<Pair<Int, IntArray>>()
        listOf(48 to 55, 43 to 50, 48 to 55, 43 to 50).forEach { (a, b) ->
            lhEvents += 0 to on(a); lhEvents += 0 to on(b)
            lhEvents += q * 4 to off(a); lhEvents += 0 to off(b)
        }
        return midiFile(q, track(*rhEvents.toTypedArray()), track(*lhEvents.toTypedArray()))
    }

    @Test fun `converted score keeps notes hands tempo and cursor stops`() {
        val loaded = TestData.loader().load(odeToJoy(), "ode.mid")
        val s = loaded.score
        assertEquals(23, s.notes.size)
        assertEquals(15, s.notes.count { it.hand == Hand.RIGHT })
        assertEquals(8, s.notes.count { it.hand == Hand.LEFT })
        assertEquals(4, s.measures.size)
        assertEquals(15, s.cursorBeats.size)
        assertEquals(100.0, s.tempoMap.initialBpm, 0.01)
        assertEquals(80.0, s.tempoMap.bpmAt(9.0), 0.01)
        assertEquals(listOf(Hand.RIGHT, Hand.LEFT), s.staffHands)
    }

    @Test fun `every practice step maps to a distinct cursor stop`() {
        val s = TestData.loader().load(odeToJoy(), "ode.mid").score
        val steps = StepBuilder.build(s, HandSelection.BOTH)
        assertEquals(15, steps.size)
        assertEquals((0 until 15).toList(), steps.map { it.cursorIndex })
        // Chỉ tay trái: 4 hợp âm, con trỏ vẫn nhảy đúng tới đầu mỗi ô nhịp
        val left = StepBuilder.build(s, HandSelection.LEFT)
        assertEquals(listOf(0, 4, 8, 12), left.map { it.cursorIndex })
        assertTrue(left.all { it.notes.size == 2 })
    }
}
