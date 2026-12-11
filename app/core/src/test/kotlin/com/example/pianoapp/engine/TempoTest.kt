package com.example.pianoapp.engine

import com.example.pianoapp.score.model.TempoChange
import com.example.pianoapp.score.model.TempoMap
import org.junit.Assert.assertEquals
import org.junit.Test

class TempoTest {

    @Test fun `120 bpm original and 90 chosen gives 75 percent`() {
        val t = TempoController(TempoMap.constant(120.0))
        t.setBpm(90.0)
        assertEquals(0.75, t.ratio, 1e-9)
        assertEquals(90, t.displayBpm)
        assertEquals(75, t.percent)
        assertEquals("90 BPM (75%)", t.label())
    }

    @Test fun `beat duration follows 60000 over bpm times ratio`() {
        val t = TempoController(TempoMap.constant(120.0), ratio = 0.5)
        assertEquals(1000.0, t.msPerBeatAt(0.0), 1e-9) // 60000 / (120 × 0.5)
        assertEquals(2000.0, t.beatToMs(2.0), 1e-9)    // nốt trắng = 2 phách
    }

    @Test fun `ratio is clamped between 25 and 150 percent`() {
        val t = TempoController(TempoMap.constant(100.0))
        t.setBpm(10.0); assertEquals(0.25, t.ratio, 1e-9)
        t.setBpm(400.0); assertEquals(1.5, t.ratio, 1e-9)
        assertEquals(25, t.minBpm); assertEquals(150, t.maxBpm)
        t.reset(); assertEquals(100, t.displayBpm)
        t.adjustBpm(-5); assertEquals(95, t.displayBpm)
    }

    @Test fun `tempo map with several sections`() {
        val map = TempoMap(listOf(TempoChange(0.0, 120.0), TempoChange(4.0, 60.0)))
        assertEquals(2000.0, map.beatToMs(4.0), 1e-9)
        assertEquals(4000.0, map.beatToMs(6.0), 1e-9)
        assertEquals(4000.0, map.beatToMs(4.0, ratio = 0.5), 1e-9)
        assertEquals(6.0, map.msToBeat(4000.0), 1e-9)
        assertEquals(2.0, map.msToBeat(1000.0), 1e-9)
        // Giữ tỉ lệ: ở 50%, mọi đoạn đều chậm gấp đôi
        assertEquals(8000.0, map.beatToMs(6.0, ratio = 0.5), 1e-9)
    }

    @Test fun `tempo change that starts later is padded from beat 0`() {
        val map = TempoMap(listOf(TempoChange(2.0, 90.0)))
        assertEquals(90.0, map.initialBpm, 1e-9)
        assertEquals(0.0, map.changes.first().beat, 1e-9)
    }
}
