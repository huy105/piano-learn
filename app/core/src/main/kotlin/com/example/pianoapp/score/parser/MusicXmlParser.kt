package com.example.pianoapp.score.parser

import com.example.pianoapp.score.model.Hand
import com.example.pianoapp.score.model.Measure
import com.example.pianoapp.score.model.NoteEvent
import com.example.pianoapp.score.model.Score
import com.example.pianoapp.score.model.Slur
import com.example.pianoapp.score.model.SlurNote
import com.example.pianoapp.score.model.TempoChange
import com.example.pianoapp.score.model.TempoMap
import com.example.pianoapp.score.model.TimeSignature
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Đọc MusicXML dạng `score-partwise`.
 *
 * Hỗ trợ: divisions, pitch, duration, chord, backup/forward, tie, staff, time, sound tempo / metronome,
 * nhiều part (part 1 = tay phải, part 2 = tay trái nếu mỗi part chỉ có 1 khuông).
 * Chưa hỗ trợ: dấu nhắc lại (repeat / volta / D.C.), nốt hoa mỹ (grace) bị bỏ qua.
 *
 * @param newParser tạo XmlPullParser: trên Android dùng `android.util.Xml.newPullParser()`,
 *                  trong unit test dùng `org.kxml2.io.KXmlParser()`.
 */
class MusicXmlParser(private val newParser: () -> XmlPullParser) {

    fun parse(xml: String): Score {
        val root = try {
            XmlTree.parse(StringReader(xml), newParser())
        } catch (e: ScoreParseException) {
            throw e
        } catch (e: Exception) {
            // Kèm chi tiết (thường có số dòng / cột) để biết file hỏng ở đâu
            val detail = (e.message ?: e.javaClass.simpleName).lineSequence().first().take(160)
            throw ScoreParseException("File MusicXML bị hỏng hoặc không đúng định dạng ($detail)", e)
        }
        return parse(root)
    }

    private fun parse(root: XmlElement): Score {
        when (root.name) {
            "score-partwise" -> Unit
            "score-timewise" -> throw ScoreParseException("Chưa hỗ trợ MusicXML dạng score-timewise")
            else -> throw ScoreParseException("Đây không phải file MusicXML (thẻ gốc là <${root.name}>)")
        }

        val title = root.path("work", "work-title")?.text?.takeIf { it.isNotEmpty() }
            ?: root.childText("movement-title")
            ?: "Không tên"
        val composer = root.child("identification")?.children("creator")
            ?.firstOrNull { it.attrs["type"] == "composer" }?.text?.takeIf { it.isNotEmpty() }

        val parts = root.children("part")
        if (parts.isEmpty()) throw ScoreParseException("File MusicXML không có part nào")

        val notes = mutableListOf<NoteEvent>()
        val measures = mutableListOf<Measure>()
        val tempos = mutableListOf<TempoChange>()
        val cursorBeats = sortedSetOf<Long>()
        val staffHands = mutableListOf<Hand>()
        var scoreTimeSig: TimeSignature? = null
        val slurs = mutableListOf<Slur>()

        parts.forEachIndexed { partIdx, part ->
            var divisions = 1.0
            var staves = 1
            var timeSig = TimeSignature()
            var nextMeasureStart = 0.0
            // tie đang mở: (pitch, staff) -> index trong notes
            val openTies = mutableMapOf<Pair<Int, Int>, Int>()
            // dấu luyến đang mở, theo số hiệu của thẻ <slur>
            val openSlurs = mutableMapOf<String, OpenSlur>()

            fun handOf(staff: Int): Hand =
                if (parts.size >= 2 && staves == 1) (if (partIdx == 0) Hand.RIGHT else Hand.LEFT)
                else if (staff <= 1) Hand.RIGHT else Hand.LEFT

            part.children("measure").forEachIndexed { mi, measureEl ->
                val measureStart = if (partIdx == 0) nextMeasureStart
                else measures.getOrNull(mi)?.startBeat ?: nextMeasureStart
                var pos = 0.0
                var maxPos = 0.0
                var lastNoteStart = 0.0

                for (el in measureEl.children) {
                    when (el.name) {
                        "attributes" -> {
                            el.childText("divisions")?.toDoubleOrNull()?.takeIf { it > 0 }?.let { divisions = it }
                            el.childText("staves")?.toIntOrNull()?.let { staves = it }
                            el.child("time")?.let { t ->
                                val beats = t.childText("beats")?.substringBefore('+')?.toIntOrNull()
                                val type = t.childText("beat-type")?.toIntOrNull()
                                if (beats != null && type != null) {
                                    timeSig = TimeSignature(beats, type)
                                    if (scoreTimeSig == null) scoreTimeSig = timeSig
                                }
                            }
                        }
                        "direction" -> {
                            val bpm = el.child("sound")?.attrs?.get("tempo")?.toDoubleOrNull()
                                ?: metronomeBpm(el)
                            if (bpm != null && partIdx == 0) tempos += TempoChange(measureStart + pos, bpm)
                        }
                        "sound" -> {
                            el.attrs["tempo"]?.toDoubleOrNull()?.let {
                                if (partIdx == 0) tempos += TempoChange(measureStart + pos, it)
                            }
                        }
                        "backup" -> pos -= (el.childText("duration")?.toDoubleOrNull() ?: 0.0) / divisions
                        "forward" -> {
                            pos += (el.childText("duration")?.toDoubleOrNull() ?: 0.0) / divisions
                            maxPos = max(maxPos, pos)
                        }
                        "note" -> {
                            if (el.has("grace")) continue
                            val dur = (el.childText("duration")?.toDoubleOrNull() ?: 0.0) / divisions
                            val isChord = el.has("chord")
                            val start = if (isChord) lastNoteStart else pos
                            val staff = el.childText("staff")?.toIntOrNull() ?: 1
                            val absStart = measureStart + start
                            cursorBeats += key(absStart)

                            val pitch = el.child("pitch")?.let(::midiPitch)
                            if (pitch != null && !el.has("rest") && !el.has("cue")) {
                                val tieTypes = el.children("tie").mapNotNull { it.attrs["type"] }
                                val tieKey = pitch to staff
                                val openIdx = openTies[tieKey]
                                // Nốt nối dây không bấm lại: dấu luyến tính từ nốt đầu của dây nối
                                val pressedAt = if ("stop" in tieTypes && openIdx != null) notes[openIdx].startBeat else absStart
                                collectSlurs(el, openSlurs, staff, SlurNote(pressedAt, pitch), handOf(staff), mi, slurs)
                                if ("stop" in tieTypes && openIdx != null) {
                                    val prev = notes[openIdx]
                                    notes[openIdx] = prev.copy(durationBeats = absStart + dur - prev.startBeat)
                                    if ("start" !in tieTypes) openTies.remove(tieKey)
                                } else {
                                    notes += NoteEvent(pitch, absStart, dur, handOf(staff), mi)
                                    if ("start" in tieTypes) openTies[tieKey] = notes.lastIndex
                                }
                            }
                            if (!isChord) {
                                lastNoteStart = pos
                                pos += dur
                            }
                            maxPos = max(maxPos, pos)
                        }
                    }
                }

                if (partIdx == 0) {
                    val tsLength = timeSig.quarterBeatsPerMeasure
                    val implicit = measureEl.attrs["implicit"] == "yes"
                    val length = when {
                        maxPos <= 0.0 -> tsLength
                        implicit -> maxPos
                        else -> max(maxPos, tsLength)
                    }
                    measures += Measure(mi, measureEl.attrs["number"] ?: "${mi + 1}", measureStart, length)
                    nextMeasureStart = measureStart + length
                }
            }

            repeat(max(staves, 1)) { s -> staffHands += handOf(s + 1) }
        }

        if (notes.isEmpty()) throw ScoreParseException("Bài không có nốt nào")

        return Score(
            title = title,
            composer = composer,
            notes = notes.sortedWith(compareBy({ it.startBeat }, { it.pitch })),
            measures = measures,
            tempoMap = TempoMap(tempos),
            timeSignature = scoreTimeSig ?: TimeSignature(),
            slurs = slurs.sortedBy { it.notes.first().startBeat },
            cursorBeats = cursorBeats.map { it / KEY_SCALE },
            staffHands = staffHands,
        )
    }

    private class OpenSlur(val staff: Int, val voice: String?, val hand: Hand, val measureIndex: Int) {
        val notes = mutableListOf<SlurNote>()
    }

    /** Mở, thêm nốt và đóng dấu luyến. Nốt thuộc dấu luyến khi cùng khuông, cùng bè với nốt mở. */
    private fun collectSlurs(
        note: XmlElement,
        open: MutableMap<String, OpenSlur>,
        staff: Int,
        slurNote: SlurNote,
        hand: Hand,
        measureIndex: Int,
        out: MutableList<Slur>,
    ) {
        val voice = note.childText("voice")
        val marks = note.children("notations").flatMap { it.children("slur") }
        marks.filter { it.attrs["type"] == "start" }.forEach {
            open[it.attrs["number"] ?: "1"] = OpenSlur(staff, voice, hand, measureIndex)
        }
        val stops = marks.filter { it.attrs["type"] == "stop" }.map { it.attrs["number"] ?: "1" }
        open.forEach { (number, slur) ->
            if (number in stops || (slur.staff == staff && slur.voice == voice)) slur.notes += slurNote
        }
        stops.forEach { number ->
            val slur = open.remove(number) ?: return@forEach
            val distinct = slur.notes.distinct()
            if (distinct.map { it.startBeat }.distinct().size > 1) out += Slur(slur.hand, slur.measureIndex, distinct)
        }
    }

    private fun metronomeBpm(direction: XmlElement): Double? {
        val metronome = direction.children("direction-type").firstNotNullOfOrNull { it.child("metronome") } ?: return null
        val perMinute = metronome.childText("per-minute")?.toDoubleOrNull() ?: return null
        val unit = when (metronome.childText("beat-unit")) {
            "whole" -> 4.0
            "half" -> 2.0
            "eighth" -> 0.5
            "16th" -> 0.25
            else -> 1.0
        }
        val dotted = if (metronome.has("beat-unit-dot")) 1.5 else 1.0
        return perMinute * unit * dotted
    }

    private fun key(beat: Double): Long = Math.round(beat * KEY_SCALE)

    companion object {
        private const val KEY_SCALE = 1e6

        private val STEP_SEMITONE = mapOf("C" to 0, "D" to 2, "E" to 4, "F" to 5, "G" to 7, "A" to 9, "B" to 11)

        fun midiPitch(pitch: XmlElement): Int? {
            val step = STEP_SEMITONE[pitch.childText("step")?.uppercase()] ?: return null
            val octave = pitch.childText("octave")?.toIntOrNull() ?: return null
            val alter = pitch.childText("alter")?.toDoubleOrNull()?.roundToInt() ?: 0
            return (octave + 1) * 12 + step + alter
        }
    }
}
