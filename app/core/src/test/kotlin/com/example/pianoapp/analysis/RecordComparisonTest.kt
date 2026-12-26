package com.example.pianoapp.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecordComparisonTest {

    private fun kind(last: Int, mode: String = "WAIT") = RunKind(mode, "BOTH", 1, last)

    @Test fun `the most frequent kind is the reference`() {
        assertEquals(kind(17), RecordComparison.referenceKind(listOf(kind(6), kind(17), kind(42), kind(17))))
    }

    @Test fun `ties go to the longer range, then to the newer run`() {
        assertEquals(kind(17), RecordComparison.referenceKind(listOf(kind(6), kind(17))))
        assertEquals(kind(17, "PLAY"), RecordComparison.referenceKind(listOf(kind(17, "PLAY"), kind(17))))
        assertNull(RecordComparison.referenceKind(emptyList()))
    }

    @Test fun `best ignores missing values`() {
        assertEquals(1.0, RecordComparison.best(listOf(3.0, null, 1.0), lowerIsBetter = true)!!, 0.0)
        assertEquals(3.0, RecordComparison.best(listOf(3.0, null, 1.0), lowerIsBetter = false)!!, 0.0)
        assertNull(RecordComparison.best(listOf(null), lowerIsBetter = true))
    }
}
