package com.example.pianoapp.score.parser

import com.example.pianoapp.score.model.Hand
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Sinh MusicXML đơn giản (khuông đôi) từ file MIDI để OpenSheetMusicDisplay vẽ được.
 *
 * - Lượng tử hoá về nốt móc kép (divisions = 4 trên mỗi nốt đen).
 * - Mỗi tay là một chuỗi hợp âm: độ dài hợp âm bị cắt tại lần bắt đầu nốt tiếp theo và tại vạch nhịp.
 * - Độ dài không vẽ được bằng một hình nốt thì lấy hình nốt lớn nhất vừa, phần còn lại là dấu lặng.
 *
 * Bản vẽ thô hơn MusicXML gốc, nhưng thời điểm bắt đầu nốt (thứ dùng để chấm) được giữ đúng.
 * App luôn đọc lại chính MusicXML này để luyện, nên sheet và engine khớp nhau.
 */
object MidiToMusicXml {

    private const val DIV = 4 // 1 nốt đen = 4 nốt móc kép

    private data class Q(val pitch: Int, val start: Int, val end: Int)
    private data class Chord(val start: Int, val duration: Int, val pitches: List<Int>)

    /** (độ dài theo móc kép, type, có chấm dôi) — từ lớn đến nhỏ. */
    private val SHAPES = listOf(
        Triple(16, "whole", false), Triple(12, "half", true), Triple(8, "half", false),
        Triple(6, "quarter", true), Triple(4, "quarter", false), Triple(3, "eighth", true),
        Triple(2, "eighth", false), Triple(1, "16th", false),
    )

    private val NAMES = listOf("C" to 0, "C" to 1, "D" to 0, "D" to 1, "E" to 0, "F" to 0, "F" to 1, "G" to 0, "G" to 1, "A" to 0, "A" to 1, "B" to 0)

    fun convert(song: MidiSong, fallbackTitle: String = "Không tên"): String {
        val ts = song.timeSignature
        val measureLen = max(1, ts.beats * DIV * 4 / ts.beatType)
        val quantized = song.notes.map {
            val s = (it.startBeat * DIV).roundToInt()
            val e = max(s + 1, ((it.startBeat + it.durationBeats) * DIV).roundToInt())
            it.hand to Q(it.pitch, s, e)
        }
        val lastEnd = quantized.maxOf { it.second.end }
        val measureCount = max(1, ceil(lastEnd.toDouble() / measureLen).toInt())

        val chordsByHand = Hand.entries.associateWith { hand -> buildChords(quantized.filter { it.first == hand }.map { it.second }, measureLen) }
        val temposByMeasure = song.tempoChanges
            .map { (it.beat * DIV).roundToInt() to it.bpm }
            .groupBy { (pos, _) -> (pos / measureLen).coerceIn(0, measureCount - 1) }

        val title = escape(song.title ?: fallbackTitle)
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        sb.append("""<score-partwise version="3.1">""")
        sb.append("<work><work-title>$title</work-title></work>")
        sb.append("""<part-list><score-part id="P1"><part-name>Piano</part-name></score-part></part-list>""")
        sb.append("""<part id="P1">""")

        for (m in 0 until measureCount) {
            val mStart = m * measureLen
            sb.append("""<measure number="${m + 1}">""")
            if (m == 0) {
                sb.append("<attributes><divisions>$DIV</divisions><key><fifths>0</fifths></key>")
                sb.append("<time><beats>${ts.beats}</beats><beat-type>${ts.beatType}</beat-type></time>")
                sb.append("<staves>2</staves>")
                sb.append("""<clef number="1"><sign>G</sign><line>2</line></clef>""")
                sb.append("""<clef number="2"><sign>F</sign><line>4</line></clef></attributes>""")
            }
            val tempos = temposByMeasure[m].orEmpty().map { (pos, bpm) -> (pos - mStart).coerceIn(0, measureLen) to bpm }.toMutableList()
            writeStaff(sb, chordsByHand.getValue(Hand.RIGHT), mStart, measureLen, staff = 1, voice = 1, tempos = tempos)
            sb.append("<backup><duration>$measureLen</duration></backup>")
            writeStaff(sb, chordsByHand.getValue(Hand.LEFT), mStart, measureLen, staff = 2, voice = 5, tempos = mutableListOf())
            if (m == measureCount - 1) sb.append("""<barline location="right"><bar-style>light-heavy</bar-style></barline>""")
            sb.append("</measure>")
        }
        sb.append("</part></score-partwise>")
        return sb.toString()
    }

    private fun buildChords(notes: List<Q>, measureLen: Int): List<Chord> {
        val groups = notes.groupBy { it.start }.toSortedMap()
        val starts = groups.keys.toList()
        return starts.mapIndexed { i, s ->
            val g = groups.getValue(s)
            val nextStart = starts.getOrNull(i + 1) ?: Int.MAX_VALUE
            val barEnd = (s / measureLen + 1) * measureLen
            val end = minOf(g.minOf { it.end }, nextStart, barEnd)
            Chord(s, max(1, end - s), g.map { it.pitch }.distinct().sorted())
        }
    }

    private fun writeStaff(
        sb: StringBuilder, chords: List<Chord>, mStart: Int, measureLen: Int,
        staff: Int, voice: Int, tempos: MutableList<Pair<Int, Double>>,
    ) {
        val inMeasure = chords.filter { it.start >= mStart && it.start < mStart + measureLen }
        fun flushTempos(upTo: Int) {
            val due = tempos.filter { it.first <= upTo }
            due.forEach { (_, bpm) ->
                val b = bpm.roundToInt()
                sb.append("""<direction placement="above"><direction-type><metronome><beat-unit>quarter</beat-unit><per-minute>$b</per-minute></metronome></direction-type><sound tempo="${"%.2f".format(java.util.Locale.US, bpm)}"/></direction>""")
            }
            tempos.removeAll(due)
        }

        if (inMeasure.isEmpty()) {
            flushTempos(measureLen)
            sb.append("""<note><rest measure="yes"/><duration>$measureLen</duration><voice>$voice</voice><staff>$staff</staff></note>""")
            return
        }
        var t = 0
        for (c in inMeasure) {
            val rel = c.start - mStart
            if (rel > t) { flushTempos(t); writeRests(sb, rel - t, voice, staff); t = rel }
            flushTempos(t)
            val shape = SHAPES.first { it.first <= c.duration }
            c.pitches.forEachIndexed { i, p ->
                val (step, alter) = NAMES[p % 12]
                val octave = p / 12 - 1
                sb.append("<note>")
                if (i > 0) sb.append("<chord/>")
                sb.append("<pitch><step>$step</step>")
                if (alter != 0) sb.append("<alter>$alter</alter>")
                sb.append("<octave>$octave</octave></pitch>")
                sb.append("<duration>${shape.first}</duration><voice>$voice</voice><type>${shape.second}</type>")
                if (shape.third) sb.append("<dot/>")
                sb.append("<staff>$staff</staff></note>")
            }
            t = rel + shape.first
            val rest = minOf(c.duration, measureLen - rel) - shape.first
            if (rest > 0) { writeRests(sb, rest, voice, staff); t += rest }
        }
        flushTempos(measureLen)
        if (t < measureLen) writeRests(sb, measureLen - t, voice, staff)
    }

    private fun writeRests(sb: StringBuilder, length: Int, voice: Int, staff: Int) {
        var left = length
        while (left > 0) {
            val shape = SHAPES.first { it.first <= left }
            sb.append("<note><rest/><duration>${shape.first}</duration><voice>$voice</voice><type>${shape.second}</type>")
            if (shape.third) sb.append("<dot/>")
            sb.append("<staff>$staff</staff></note>")
            left -= shape.first
        }
    }

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
