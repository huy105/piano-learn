package com.example.pianoapp.midi

/**
 * Sự kiện phím từ đàn (hoặc từ bàn phím ảo).
 * @param timeMs thời điểm theo cùng một đồng hồ đơn điệu (ms), dùng để chấm nhịp ở Play mode
 */
data class NoteInput(val pitch: Int, val velocity: Int, val isOn: Boolean, val timeMs: Double)

/**
 * Tách luồng byte MIDI thành Note On / Note Off.
 * Hỗ trợ running status; Note On velocity 0 được tính là Note Off. Các message khác bị bỏ qua.
 * Không thread-safe: mỗi cổng MIDI dùng một instance.
 */
class MidiEventParser {
    private var runningStatus = 0
    private val data = IntArray(2)
    private var dataCount = 0

    fun parse(bytes: ByteArray, offset: Int, count: Int, timeMs: Double): List<NoteInput> {
        val out = mutableListOf<NoteInput>()
        for (i in offset until offset + count) {
            val b = bytes[i].toInt() and 0xFF
            when {
                b >= 0xF8 -> Unit // real-time message: không ảnh hưởng running status
                b >= 0xF0 -> { runningStatus = 0; dataCount = 0 } // system common / sysex
                b >= 0x80 -> { runningStatus = b; dataCount = 0 }
                runningStatus != 0 -> {
                    data[dataCount++] = b
                    val needed = when (runningStatus and 0xF0) { 0xC0, 0xD0 -> 1; else -> 2 }
                    if (dataCount == needed) {
                        dataCount = 0
                        when (runningStatus and 0xF0) {
                            0x90 -> out += NoteInput(data[0], data[1], data[1] > 0, timeMs)
                            0x80 -> out += NoteInput(data[0], data[1], false, timeMs)
                        }
                    }
                }
            }
        }
        return out
    }
}
