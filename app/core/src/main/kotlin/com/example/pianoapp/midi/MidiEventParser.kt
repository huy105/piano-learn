package com.example.pianoapp.midi

/**
 * Sự kiện phím từ đàn (hoặc từ bàn phím ảo).
 * @param timeMs thời điểm theo cùng một đồng hồ đơn điệu (ms), dùng để chấm nhịp ở Play mode
 */
data class NoteInput(val pitch: Int, val velocity: Int, val isOn: Boolean, val timeMs: Double)

/**
 * Pedal giữ tiếng (sustain, CC64).
 * @param value 0..127; đàn hỗ trợ half-pedal gửi cả các mức ở giữa
 * @param timeMs cùng đồng hồ với [NoteInput.timeMs]
 */
data class PedalInput(val value: Int, val timeMs: Double) {
    /** Theo chuẩn MIDI, từ 64 trở lên là đang đạp. */
    val isDown: Boolean get() = value >= 64
}

/**
 * Tách luồng byte MIDI thành Note On / Note Off và pedal giữ tiếng.
 * Hỗ trợ running status; Note On velocity 0 được tính là Note Off. Các message khác bị bỏ qua.
 * Không thread-safe: mỗi cổng MIDI dùng một instance.
 */
class MidiEventParser {
    private var runningStatus = 0
    private val data = IntArray(2)
    private var dataCount = 0

    /** Trả về các sự kiện phím; pedal được đưa ra qua [onPedal] để engine chấm nốt không phải biết tới. */
    fun parse(
        bytes: ByteArray,
        offset: Int,
        count: Int,
        timeMs: Double,
        onPedal: (PedalInput) -> Unit = {},
    ): List<NoteInput> {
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
                            0xB0 -> if (data[0] == SUSTAIN_CONTROLLER) onPedal(PedalInput(data[1], timeMs))
                        }
                    }
                }
            }
        }
        return out
    }

    private companion object {
        const val SUSTAIN_CONTROLLER = 64
    }
}
