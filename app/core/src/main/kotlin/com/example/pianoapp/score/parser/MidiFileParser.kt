package com.example.pianoapp.score.parser

import com.example.pianoapp.score.model.Hand
import com.example.pianoapp.score.model.TempoChange
import com.example.pianoapp.score.model.TimeSignature

/** Nốt đọc từ file MIDI, thời gian tính bằng phách nốt đen. */
data class MidiNote(val pitch: Int, val startBeat: Double, val durationBeats: Double, val hand: Hand)

data class MidiSong(
    val title: String?,
    val notes: List<MidiNote>,
    val tempoChanges: List<TempoChange>,
    val timeSignature: TimeSignature,
)

/**
 * Đọc Standard MIDI File (format 0 và 1).
 *
 * Chia tay: nếu có từ 2 track chứa nốt thì track thứ nhất là tay phải, track thứ hai là tay trái;
 * nếu chỉ có 1 track thì nốt từ Đô giữa (60) trở lên là tay phải, thấp hơn là tay trái.
 * Kênh 10 (trống) bị bỏ qua.
 */
object MidiFileParser {

    private class RawNote(val pitch: Int, val startTick: Long, val endTick: Long, val track: Int)

    fun parse(bytes: ByteArray): MidiSong {
        try {
            return parseInternal(bytes)
        } catch (e: ScoreParseException) {
            throw e
        } catch (e: Exception) {
            throw ScoreParseException("File MIDI bị hỏng hoặc không đúng định dạng", e)
        }
    }

    private fun parseInternal(bytes: ByteArray): MidiSong {
        val r = Reader(bytes)
        if (r.readAscii(4) != "MThd") throw ScoreParseException("Đây không phải file MIDI")
        val headerLen = r.readInt32()
        val format = r.readInt16()
        val trackCount = r.readInt16()
        val division = r.readInt16()
        r.skip(headerLen - 6)
        if (format > 1) throw ScoreParseException("Chưa hỗ trợ file MIDI format $format")
        if ((division and 0x8000) != 0) throw ScoreParseException("Chưa hỗ trợ file MIDI dùng thời gian SMPTE")
        val tpq = division.toDouble()

        val notes = mutableListOf<RawNote>()
        val tempos = mutableListOf<Pair<Long, Double>>()
        var timeSig: TimeSignature? = null
        var title: String? = null

        for (t in 0 until trackCount) {
            if (r.remaining < 8) break
            val id = r.readAscii(4)
            val len = r.readInt32()
            if (id != "MTrk") { r.skip(len); continue }
            val end = r.pos + len
            var tick = 0L
            var running = 0
            val open = mutableMapOf<Int, ArrayDeque<Long>>() // (channel<<8 | pitch) -> start ticks

            while (r.pos < end) {
                tick += r.readVarLen()
                var status = r.peekByte()
                if ((status and 0x80) != 0) { r.readByte(); running = status } else status = running
                when {
                    status == 0xFF -> {
                        val type = r.readByte()
                        val metaLen = r.readVarLen().toInt()
                        val data = r.readBytes(metaLen)
                        when (type) {
                            0x51 -> if (metaLen == 3) {
                                val us = ((data[0].toInt() and 0xFF) shl 16) or ((data[1].toInt() and 0xFF) shl 8) or (data[2].toInt() and 0xFF)
                                if (us > 0) tempos += tick to 60_000_000.0 / us
                            }
                            0x58 -> if (metaLen >= 2 && timeSig == null) {
                                timeSig = TimeSignature(data[0].toInt() and 0xFF, 1 shl (data[1].toInt() and 0xFF))
                            }
                            0x03 -> if (t == 0 && title == null) title = String(data, Charsets.ISO_8859_1).trim().ifEmpty { null }
                        }
                        running = 0
                    }
                    status == 0xF0 || status == 0xF7 -> { r.skip(r.readVarLen().toInt()); running = 0 }
                    else -> {
                        val cmd = status and 0xF0
                        val ch = status and 0x0F
                        val d1 = r.readByte()
                        val d2 = if (cmd == 0xC0 || cmd == 0xD0) 0 else r.readByte()
                        val k = (ch shl 8) or d1
                        if (cmd == 0x90 && d2 > 0) {
                            open.getOrPut(k) { ArrayDeque() }.addLast(tick)
                        } else if (cmd == 0x80 || (cmd == 0x90 && d2 == 0)) {
                            val start = open[k]?.removeFirstOrNull()
                            if (start != null && ch != 9 && tick > start) notes += RawNote(d1, start, tick, t)
                        }
                    }
                }
            }
            r.pos = end
        }

        if (notes.isEmpty()) throw ScoreParseException("File MIDI không có nốt nào")

        val noteTracks = notes.map { it.track }.distinct().sorted()
        fun handOf(n: RawNote): Hand = if (noteTracks.size >= 2) {
            if (n.track == noteTracks[0]) Hand.RIGHT else Hand.LEFT
        } else {
            if (n.pitch >= 60) Hand.RIGHT else Hand.LEFT
        }

        return MidiSong(
            title = title,
            notes = notes.sortedWith(compareBy({ it.startTick }, { it.pitch })).map {
                MidiNote(it.pitch, it.startTick / tpq, (it.endTick - it.startTick) / tpq, handOf(it))
            },
            tempoChanges = tempos.map { (tick, bpm) -> TempoChange(tick / tpq, bpm) },
            timeSignature = timeSig ?: TimeSignature(),
        )
    }

    private class Reader(private val b: ByteArray) {
        var pos = 0
        val remaining get() = b.size - pos
        fun readByte(): Int { if (pos >= b.size) throw ScoreParseException("File MIDI bị cắt cụt"); return b[pos++].toInt() and 0xFF }
        fun peekByte(): Int { if (pos >= b.size) throw ScoreParseException("File MIDI bị cắt cụt"); return b[pos].toInt() and 0xFF }
        fun readBytes(n: Int): ByteArray { if (n < 0 || pos + n > b.size) throw ScoreParseException("File MIDI bị cắt cụt"); return b.copyOfRange(pos, pos + n).also { pos += n } }
        fun skip(n: Int) { pos = (pos + maxOf(n, 0)).coerceAtMost(b.size) }
        fun readInt16() = (readByte() shl 8) or readByte()
        fun readInt32() = (readByte() shl 24) or (readByte() shl 16) or (readByte() shl 8) or readByte()
        fun readAscii(n: Int) = String(readBytes(n), Charsets.US_ASCII)
        fun readVarLen(): Long {
            var v = 0L
            repeat(4) {
                val c = readByte()
                v = (v shl 7) or (c and 0x7F).toLong()
                if ((c and 0x80) == 0) return v
            }
            return v
        }
    }
}
