package com.example.pianoapp.score.model

/**
 * Nút ◀ ▶ trên màn hình chơi: chuyển sang ô nhịp trước / sau để tập từng ô.
 *
 * Chỉ đi qua các ô có nốt của tay đang luyện (ví dụ luyện tay phải bài Little Life thì ô 1–4 toàn dấu lặng
 * nên bị bỏ qua), nếu không bấm ◀ ở ô 5 sẽ nhảy về ô 4 rồi engine lại đưa con trỏ về ô 5.
 */
object MeasureNavigation {

    /** Các ô nhịp (index từ 0) có ít nhất một bước, theo thứ tự. */
    fun playableMeasures(steps: List<Step>): List<Int> = steps.map { it.measureIndex }.distinct().sorted()

    /** Ô có nốt ngay trước [current], hoặc null nếu đang ở ô đầu. */
    fun previous(measures: List<Int>, current: Int): Int? = measures.lastOrNull { it < current }

    /** Ô có nốt ngay sau [current], hoặc null nếu đang ở ô cuối. */
    fun next(measures: List<Int>, current: Int): Int? = measures.firstOrNull { it > current }

    /** Các bước bắt đầu từ ô [fromMeasure] trở đi. */
    fun startingFrom(steps: List<Step>, fromMeasure: Int): List<Step> =
        if (fromMeasure <= 0) steps else steps.filter { it.measureIndex >= fromMeasure }
}
