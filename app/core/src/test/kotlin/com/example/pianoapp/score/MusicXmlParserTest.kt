package com.example.pianoapp.score

import com.example.pianoapp.TestData
import com.example.pianoapp.score.model.Hand
import com.example.pianoapp.score.model.HandSelection
import com.example.pianoapp.score.model.LoopRange
import com.example.pianoapp.score.model.StepBuilder
import com.example.pianoapp.score.parser.MxlUnzipper
import com.example.pianoapp.score.parser.ScoreFormat
import com.example.pianoapp.score.parser.ScoreParseException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MusicXmlParserTest {

    private val score = TestData.loader().load(TestData.TWO_HANDS_XML.toByteArray(), "ode.musicxml").score

    @Test fun `reads title and composer`() {
        assertEquals("Ode to Joy", score.title)
        assertEquals("Beethoven", score.composer)
    }

    @Test fun `reads notes with pitch beat and hand`() {
        val rh = score.notes.filter { it.hand == Hand.RIGHT }
        val lh = score.notes.filter { it.hand == Hand.LEFT }
        assertEquals(listOf(64, 64, 65, 67, 67), rh.map { it.pitch })
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0, 4.0), rh.map { it.startBeat })
        assertEquals(listOf(48, 55), lh.map { it.pitch })
        assertTrue(lh.all { it.startBeat == 0.0 && it.durationBeats == 4.0 })
    }

    @Test fun `tie merges into one longer note`() {
        val g = score.notes.last { it.pitch == 67 }
        assertEquals(4.0, g.startBeat, 1e-9)
        assertEquals(3.0, g.durationBeats, 1e-9)
        assertEquals(1, g.measureIndex)
    }

    @Test fun `reads measures and tempo changes`() {
        assertEquals(2, score.measures.size)
        assertEquals(4.0, score.measures[1].startBeat, 1e-9)
        assertEquals(120.0, score.tempoMap.initialBpm, 1e-9)
        assertEquals(60.0, score.tempoMap.bpmAt(5.0), 1e-9)
        assertTrue(score.tempoMap.hasExplicitTempo)
    }

    @Test fun `cursor beats include rests and tie continuation`() {
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0, 4.0, 6.0, 7.0), score.cursorBeats)
        assertEquals(listOf(Hand.RIGHT, Hand.LEFT), score.staffHands)
    }

    @Test fun `steps group chords across both hands`() {
        val both = StepBuilder.build(score, HandSelection.BOTH)
        assertEquals(5, both.size)
        assertEquals(setOf(64, 48, 55), both[0].pitches)

        val left = StepBuilder.build(score, HandSelection.LEFT)
        assertEquals(1, left.size)
        assertEquals(setOf(48, 55), left[0].pitches)

        val right = StepBuilder.build(score, HandSelection.RIGHT)
        assertEquals(listOf(0, 1, 2, 3, 4), right.map { it.cursorIndex })
    }

    @Test fun `loop keeps only steps inside the measure range`() {
        val steps = StepBuilder.build(score, HandSelection.BOTH, LoopRange(1, 1))
        assertEquals(1, steps.size)
        assertEquals(4.0, steps[0].startBeat, 1e-9)
        assertEquals(4, steps[0].cursorIndex)
    }

    @Test fun `mxl is unzipped through container xml`() {
        val zip = ByteArrayOutputStream().also { bos ->
            ZipOutputStream(bos).use { z ->
                z.putNextEntry(ZipEntry("META-INF/container.xml"))
                z.write("""<container><rootfiles><rootfile full-path="score/ode.xml"/></rootfiles></container>""".toByteArray())
                z.putNextEntry(ZipEntry("score/ode.xml"))
                z.write(TestData.TWO_HANDS_XML.toByteArray())
            }
        }.toByteArray()
        assertEquals(ScoreFormat.MXL, ScoreFormat.sniff(zip))
        assertTrue(String(MxlUnzipper.extractMainXml(zip)).contains("Ode to Joy"))
        val loaded = TestData.loader().load(zip, "ode.mxl")
        assertEquals(ScoreFormat.MXL, loaded.format)
        assertEquals(7, loaded.score.notes.size)
    }

    @Test fun `files renamed by phone downloads are detected by content`() {
        // Tải từ GitHub trên điện thoại: trình duyệt có thể thêm .txt hoặc bỏ đuôi file
        val loader = TestData.loader()
        val xml = TestData.TWO_HANDS_XML.toByteArray()
        for (name in listOf("ode.musicxml.txt", "ode.txt", "download", "ode (1).musicxml")) {
            val loaded = loader.load(xml, name)
            assertEquals(name, ScoreFormat.MUSICXML, loaded.format)
            assertEquals(name, 7, loaded.score.notes.size)
        }
        // File MIDI bị đổi đuôi .txt vẫn nhận ra nhờ chữ ký "MThd"
        val midi = TestData.midiFile(480, TestData.track(0 to TestData.on(60), 480 to TestData.off(60)))
        assertEquals(ScoreFormat.MIDI, loader.load(midi, "song.mid.txt").format)
    }

    @Test fun `github web page saved as musicxml gets a helpful error`() {
        // Bấm giữ tên file trên GitHub rồi "tải xuống liên kết" sẽ lưu trang HTML với tên .musicxml
        val html = "<!DOCTYPE html>\n<html lang=\"en\"><head><title>piano-learn</title></head><body>...</body></html>"
        for (name in listOf("LittleLife.musicxml", "LittleLife.musicxml.txt", "LittleLife.xml")) {
            val e = assertThrows(ScoreParseException::class.java) { TestData.loader().load(html.toByteArray(), name) }
            assertTrue(name, e.message!!.startsWith("Đây là trang web (HTML)"))
        }
    }

    @Test fun `parse errors include where the file is broken`() {
        val e = assertThrows(ScoreParseException::class.java) {
            TestData.loader().load("<score-partwise><part id=\"P1\"><measure></part>".toByteArray(), "x.musicxml")
        }
        assertTrue(e.message, e.message!!.startsWith("File MusicXML bị hỏng hoặc không đúng định dạng ("))
    }

    @Test fun `broken and unsupported files give readable errors`() {
        val loader = TestData.loader()
        assertThrows(ScoreParseException::class.java) { loader.load("<score-partwise><part".toByteArray(), "x.xml") }
        assertThrows(ScoreParseException::class.java) { loader.load("hello".toByteArray(), "x.txt") }
        assertThrows(ScoreParseException::class.java) { loader.load(byteArrayOf(), "x.xml") }
        assertThrows(ScoreParseException::class.java) { loader.load("PK-not-a-zip".toByteArray(), "x.mxl") }
        val e = assertThrows(ScoreParseException::class.java) {
            loader.load("""<score-partwise><part-list/><part id="P1"><measure number="1"/></part></score-partwise>""".toByteArray(), "x.xml")
        }
        assertEquals("Bài không có nốt nào", e.message)
    }

    @Test fun `missing tempo falls back to 120`() {
        val xml = TestData.TWO_HANDS_XML
            .replace(Regex("<direction>.*?</direction>"), "")
        val s = TestData.loader().load(xml.toByteArray(), "x.xml").score
        assertEquals(120.0, s.tempoMap.initialBpm, 1e-9)
        assertFalse(s.tempoMap.hasExplicitTempo)
    }

    @Test fun `separate parts map to right and left hands`() {
        val xml = """
            <score-partwise><part-list/>
              <part id="P1"><measure number="1"><attributes><divisions>1</divisions></attributes>
                <note><pitch><step>C</step><octave>5</octave></pitch><duration>4</duration></note></measure></part>
              <part id="P2"><measure number="1"><attributes><divisions>1</divisions></attributes>
                <note><pitch><step>C</step><alter>1</alter><octave>3</octave></pitch><duration>4</duration></note></measure></part>
            </score-partwise>
        """.trimIndent()
        val s = TestData.xmlParser().parse(xml)
        assertEquals(Hand.RIGHT, s.notes.first { it.pitch == 72 }.hand)
        assertEquals(Hand.LEFT, s.notes.first { it.pitch == 49 }.hand)
        assertEquals(listOf(Hand.RIGHT, Hand.LEFT), s.staffHands)
    }
}
