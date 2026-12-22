package com.example.pianoapp.midi

/** Nguồn của sự kiện phím. Bàn phím ảo không đo được lực bấm. */
enum class InputSource { MIDI, VIRTUAL }

/** Một lần nhấn hoặc nhả phím trong bản ghi. */
data class RecordedNote(val input: NoteInput, val source: InputSource)

/**
 * Dữ liệu thô của một lần ghi. Thời điểm cùng đồng hồ với [NoteInput.timeMs].
 * Mọi phím đã nhấn đều có sự kiện nhả tương ứng.
 */
data class Recording(
    val startMs: Double,
    val endMs: Double,
    val notes: List<RecordedNote>,
    val pedals: List<PedalInput>,
)

/**
 * Gom sự kiện thành một [Recording].
 *
 * - Nhả phím mà không có lần nhấn trong bản ghi (phím đã giữ từ trước khi ghi) thì bỏ.
 * - Nhấn lại phím đang giữ (mất sự kiện nhả) thì đóng lần trước tại thời điểm đó.
 * - Lúc dừng, phím còn giữ và pedal còn đạp được đóng tại thời điểm dừng.
 *
 * Không thread-safe: gọi từ một thread (main).
 */
class Recorder(private val startMs: Double) {
    private val notes = mutableListOf<RecordedNote>()
    private val pedals = mutableListOf<PedalInput>()

    /** Phím đang giữ. Đàn thật và bàn phím ảo giữ riêng, để nhả bên này không đóng nốt của bên kia. */
    private val held = linkedSetOf<Pair<Int, InputSource>>()
    private var stopped = false

    fun add(input: NoteInput, source: InputSource) {
        if (stopped) return
        val key = input.pitch to source
        if (input.isOn) {
            if (!held.add(key)) notes += release(key, input.timeMs)
        } else if (!held.remove(key)) {
            return
        }
        notes += RecordedNote(input, source)
    }

    fun addPedal(pedal: PedalInput) {
        if (!stopped) pedals += pedal
    }

    /** Kết thúc bản ghi. Sự kiện đến sau đó bị bỏ qua. */
    fun stop(nowMs: Double): Recording {
        if (!stopped) {
            stopped = true
            held.forEach { notes += release(it, nowMs) }
            held.clear()
            if (pedals.lastOrNull()?.isDown == true) pedals += PedalInput(0, nowMs)
        }
        // sortedBy ổn định: cùng thời điểm thì giữ thứ tự đến
        return Recording(startMs, nowMs, notes.sortedBy { it.input.timeMs }, pedals.toList())
    }

    private fun release(key: Pair<Int, InputSource>, timeMs: Double) =
        RecordedNote(NoteInput(key.first, 0, false, timeMs), key.second)
}
