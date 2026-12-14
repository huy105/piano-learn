package com.example.pianoapp.score

import com.example.pianoapp.TestData
import com.example.pianoapp.score.model.HandSelection
import com.example.pianoapp.score.model.MeasureNavigation
import com.example.pianoapp.score.model.StepBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class MeasureNavigationTest {

    private val score = TestData.loader().load(File("../../bai-hat/LittleLife/LittleLife.musicxml").readBytes(), "LittleLife.musicxml").score

    @Test fun `both hands can visit every measure`() {
        val steps = StepBuilder.build(score, HandSelection.BOTH)
        val measures = MeasureNavigation.playableMeasures(steps)
        assertEquals((0..41).toList(), measures)
        assertEquals(3, MeasureNavigation.next(measures, 2))
        assertEquals(1, MeasureNavigation.previous(measures, 2))
        assertNull(MeasureNavigation.previous(measures, 0))
        assertNull(MeasureNavigation.next(measures, 41))
    }

    @Test fun `right hand skips the rest-only intro`() {
        // Little Life: tay phải nghỉ ô 1–4; ô 12 và 36 chỉ giữ nốt nối dây, ô 37 nghỉ cả ô
        val steps = StepBuilder.build(score, HandSelection.RIGHT)
        val measures = MeasureNavigation.playableMeasures(steps)
        assertEquals((4..41).toList() - listOf(11, 35, 36), measures)
        assertNull(MeasureNavigation.previous(measures, 4)) // ở ô 5 không lùi về ô nghỉ
    }

    @Test fun `starting from a measure drops earlier steps`() {
        val steps = StepBuilder.build(score, HandSelection.BOTH)
        val from5 = MeasureNavigation.startingFrom(steps, 4)
        assertEquals(4, from5.first().measureIndex)
        assertEquals(steps.count { it.measureIndex >= 4 }, from5.size)
        assertEquals(steps, MeasureNavigation.startingFrom(steps, 0))
    }
}
