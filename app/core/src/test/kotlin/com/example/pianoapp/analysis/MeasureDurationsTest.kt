package com.example.pianoapp.analysis

import org.junit.Assert.assertEquals
import org.junit.Test

class MeasureDurationsTest {

    @Test fun `time runs from the first note of a measure to the first note of the next`() {
        val notes = listOf(PlayedAt(0, 1, 1000.0), PlayedAt(0, 1, 1500.0), PlayedAt(0, 2, 2400.0), PlayedAt(0, 3, 3900.0))
        assertEquals(mapOf(1 to 1400.0, 2 to 1500.0), MeasureDurations.of(notes))
    }

    @Test fun `passes are not joined and repeated passes take the median`() {
        val notes = listOf(
            PlayedAt(0, 1, 0.0), PlayedAt(0, 2, 1000.0),
            PlayedAt(1, 1, 60_000.0), PlayedAt(1, 2, 62_000.0),
        )
        assertEquals(mapOf(1 to 1500.0), MeasureDurations.of(notes))
    }

    @Test fun `a skipped measure has no duration`() {
        assertEquals(emptyMap<Int, Double>(), MeasureDurations.of(listOf(PlayedAt(0, 1, 0.0), PlayedAt(0, 3, 900.0))))
    }
}
