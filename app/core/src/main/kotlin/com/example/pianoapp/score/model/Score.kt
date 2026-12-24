package com.example.pianoapp.score.model

/** Tay chơi nốt. Staff 1 của MusicXML là tay phải, staff 2 là tay trái. */
enum class Hand { RIGHT, LEFT }

/** Tay đang luyện. */
enum class HandSelection {
    LEFT, BOTH, RIGHT;

    fun includes(hand: Hand): Boolean = when (this) {
        BOTH -> true
        LEFT -> hand == Hand.LEFT
        RIGHT -> hand == Hand.RIGHT
    }
}

/**
 * Một nốt trong bài.
 * @param pitch số MIDI (C4 = 60)
 * @param startBeat vị trí bắt đầu, tính bằng phách nốt đen từ đầu bài
 * @param durationBeats độ dài, tính bằng phách nốt đen
 */
data class NoteEvent(
    val pitch: Int,
    val startBeat: Double,
    val durationBeats: Double,
    val hand: Hand,
    val measureIndex: Int,
)

/** Một nốt nằm dưới dấu luyến, nhận ra bằng vị trí và cao độ. */
data class SlurNote(val startBeat: Double, val pitch: Int)

/** Dấu luyến: các nốt (hoặc hợp âm) phải nối liền nhau, theo thứ tự thời gian. */
data class Slur(val hand: Hand, val measureIndex: Int, val notes: List<SlurNote>)

data class TimeSignature(val beats: Int = 4, val beatType: Int = 4) {
    /** Độ dài một ô nhịp tính bằng phách nốt đen. */
    val quarterBeatsPerMeasure: Double get() = beats * 4.0 / beatType
}

/** Ô nhịp. `index` bắt đầu từ 0, `number` là số hiển thị trên sheet. */
data class Measure(
    val index: Int,
    val number: String,
    val startBeat: Double,
    val lengthBeats: Double,
)

data class Score(
    val title: String,
    val composer: String?,
    val notes: List<NoteEvent>,
    val measures: List<Measure>,
    val tempoMap: TempoMap,
    val timeSignature: TimeSignature,
    /**
     * Các thời điểm (beat) mà con trỏ OpenSheetMusicDisplay dừng lại:
     * mọi lần bắt đầu nốt hoặc dấu lặng ở mọi khuông, đã sắp xếp, không trùng.
     * Dùng để đổi một [Step] sang vị trí con trỏ.
     */
    val cursorBeats: List<Double>,
    /** Tay của từng khuông theo thứ tự khuông trên sheet (dùng để làm mờ một tay). */
    val staffHands: List<Hand>,
    val slurs: List<Slur> = emptyList(),
) {
    val minPitch: Int? get() = notes.minOfOrNull { it.pitch }
    val maxPitch: Int? get() = notes.maxOfOrNull { it.pitch }
    val totalBeats: Double get() = measures.lastOrNull()?.let { it.startBeat + it.lengthBeats } ?: 0.0

    fun measureIndexAt(beat: Double): Int {
        val i = measures.indexOfLast { it.startBeat <= beat + BEAT_EPSILON }
        return if (i < 0) 0 else i
    }

    companion object {
        const val BEAT_EPSILON = 1e-6
    }
}
