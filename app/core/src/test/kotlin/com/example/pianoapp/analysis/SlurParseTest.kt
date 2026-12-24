package com.example.pianoapp.analysis

import com.example.pianoapp.score.model.Hand
import com.example.pianoapp.score.parser.MusicXmlParser
import org.junit.Assert.assertEquals
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.File

class SlurParseTest {

    @Test fun `little life has its right hand slurs`() {
        val xml = File("../../bai-hat/LittleLife/LittleLife.musicxml").readText()
        val score = MusicXmlParser { KXmlParser() }.parse(xml)
        val first = score.slurs.first()
        assertEquals(Hand.RIGHT, first.hand)
        assertEquals(4, first.measureIndex)
        assertEquals(listOf(65, 69, 72, 77), first.notes.map { it.pitch })
        println("Little Life slurs: ${score.slurs.size} " + score.slurs.map { "${it.measureIndex + 1}:${it.hand}:${it.notes.size}" })
    }
}
