package com.example.pianoapp

import com.example.pianoapp.score.parser.MusicXmlParser
import com.example.pianoapp.score.parser.ScoreLoader
import org.kxml2.io.KXmlParser
import java.io.ByteArrayOutputStream

object TestData {

    fun xmlParser() = MusicXmlParser { KXmlParser() }
    fun loader() = ScoreLoader { KXmlParser() }

    /**
     * 2 ô nhịp, khuông đôi, divisions = 2.
     * Ô 1: tay phải E4 E4 F4 G4 (nốt đen); tay trái hợp âm C3+G3 nốt tròn. Tempo 120 (metronome).
     * Ô 2: đổi tempo 60; tay phải G4 nốt trắng nối (tie) với G4 nốt đen, rồi dấu lặng đen; tay trái lặng cả ô.
     */
    val TWO_HANDS_XML = """
        <?xml version="1.0" encoding="UTF-8"?>
        <!DOCTYPE score-partwise PUBLIC "-//Recordare//DTD MusicXML 3.1 Partwise//EN" "http://www.musicxml.org/dtds/partwise.dtd">
        <score-partwise version="3.1">
          <work><work-title>Ode to Joy</work-title></work>
          <identification><creator type="composer">Beethoven</creator></identification>
          <part-list><score-part id="P1"><part-name>Piano</part-name></score-part></part-list>
          <part id="P1">
            <measure number="1">
              <attributes>
                <divisions>2</divisions>
                <time><beats>4</beats><beat-type>4</beat-type></time>
                <key><fifths>0</fifths></key>
                <staves>2</staves>
                <clef number="1"><sign>G</sign><line>2</line></clef>
                <clef number="2"><sign>F</sign><line>4</line></clef>
              </attributes>
              <direction><direction-type><metronome><beat-unit>quarter</beat-unit><per-minute>120</per-minute></metronome></direction-type></direction>
              <note><pitch><step>E</step><octave>4</octave></pitch><duration>2</duration><staff>1</staff></note>
              <note><pitch><step>E</step><octave>4</octave></pitch><duration>2</duration><staff>1</staff></note>
              <note><pitch><step>F</step><octave>4</octave></pitch><duration>2</duration><staff>1</staff></note>
              <note><pitch><step>G</step><octave>4</octave></pitch><duration>2</duration><staff>1</staff></note>
              <backup><duration>8</duration></backup>
              <note><pitch><step>C</step><octave>3</octave></pitch><duration>8</duration><staff>2</staff></note>
              <note><chord/><pitch><step>G</step><octave>3</octave></pitch><duration>8</duration><staff>2</staff></note>
            </measure>
            <measure number="2">
              <direction><direction-type><words>Lento</words></direction-type><sound tempo="60"/></direction>
              <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><tie type="start"/><staff>1</staff></note>
              <note><pitch><step>G</step><octave>4</octave></pitch><duration>2</duration><tie type="stop"/><staff>1</staff></note>
              <note><rest/><duration>2</duration><staff>1</staff></note>
              <backup><duration>8</duration></backup>
              <note><rest measure="yes"/><duration>8</duration><staff>2</staff></note>
            </measure>
          </part>
        </score-partwise>
    """.trimIndent()

    // ---------- Tạo file MIDI trong bộ nhớ ----------

    fun vlq(value: Int): ByteArray {
        var v = value
        val bytes = mutableListOf(v and 0x7F)
        v = v shr 7
        while (v > 0) { bytes.add(0, (v and 0x7F) or 0x80); v = v shr 7 }
        return bytes.map { it.toByte() }.toByteArray()
    }

    /** events: (delta ticks, bytes của event) */
    fun track(vararg events: Pair<Int, IntArray>): ByteArray {
        val body = ByteArrayOutputStream()
        for ((delta, data) in events) {
            body.write(vlq(delta))
            data.forEach { body.write(it) }
        }
        body.write(vlq(0)); body.write(byteArrayOf(0xFF.toByte(), 0x2F, 0x00))
        val b = body.toByteArray()
        return "MTrk".toByteArray() + int32(b.size) + b
    }

    fun midiFile(tpq: Int, vararg tracks: ByteArray): ByteArray {
        val format = if (tracks.size > 1) 1 else 0
        return "MThd".toByteArray() + int32(6) + int16(format) + int16(tracks.size) + int16(tpq) +
            tracks.fold(ByteArray(0)) { acc, t -> acc + t }
    }

    fun tempo(bpm: Int): IntArray {
        val us = 60_000_000 / bpm
        return intArrayOf(0xFF, 0x51, 0x03, (us shr 16) and 0xFF, (us shr 8) and 0xFF, us and 0xFF)
    }

    fun on(pitch: Int, vel: Int = 80, ch: Int = 0) = intArrayOf(0x90 or ch, pitch, vel)
    fun off(pitch: Int, ch: Int = 0) = intArrayOf(0x80 or ch, pitch, 0)

    private fun int32(v: Int) = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())
    private fun int16(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())
}
