package com.example.pianoapp.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PracticeInsightsTest {

    private fun m(measure: Int, mistakes: Int = 0, breaks: Int = 0, duration: Double? = 2000.0) =
        MeasureSummary(measure, mistakes, breaks, duration)

    @Test fun `worst measures come first and at most three`() {
        val weak = PracticeInsights.weakMeasures(
            listOf(m(1), m(2, mistakes = 1), m(3, duration = 5000.0), m(4, breaks = 2), m(5, mistakes = 4), m(6)),
        )
        assertEquals(listOf(3, 5, 2), weak.map { it.measure })
        assertEquals(5000.0, weak[0].slowDurationMs!!, 1e-9)
        assertNull(weak[1].slowDurationMs)
    }

    @Test fun `a clean even run has no weak measure and one small slur gap is ignored`() {
        assertTrue(PracticeInsights.weakMeasures(listOf(m(1), m(2, breaks = 1), m(3, duration = null))).isEmpty())
    }

    @Test fun `comparison uses only measures in both runs`() {
        val c = PracticeInsights.compare(mapOf(1 to 2000.0, 2 to 5000.0, 9 to 100.0), mapOf(1 to 2400.0, 2 to 2500.0))!!
        assertEquals(3500.0, c.previousAverageMs, 1e-9)
        assertEquals(2450.0, c.currentAverageMs, 1e-9)
        assertEquals(2, c.mostImproved!!.measure)
        assertEquals(1, c.mostSlowed!!.measure)
        assertNull(PracticeInsights.compare(mapOf(1 to 1.0), mapOf(2 to 1.0)))
    }
}
