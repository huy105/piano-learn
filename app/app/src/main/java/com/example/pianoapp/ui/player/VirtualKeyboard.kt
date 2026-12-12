package com.example.pianoapp.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pianoapp.ui.theme.LocalNoteColors
import kotlin.math.max

private val BLACK_KEYS = setOf(1, 3, 6, 8, 10)

/** Độ rộng tối thiểu của một phím trắng; hẹp hơn thì bàn phím cuộn ngang. */
internal val MIN_WHITE_KEY_WIDTH = 24.dp

/** Lề trái/phải của bàn phím (nốt rơi dùng cùng lề để thẳng hàng). */
internal val KEYBOARD_SIDE_PADDING = 6.dp
fun isBlackKey(pitch: Int) = (pitch % 12) in BLACK_KEYS

private val NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
fun noteName(pitch: Int) = NAMES[pitch % 12] + (pitch / 12 - 1)

/**
 * Dải phím hiển thị: bao quanh các nốt của bài, tối thiểu C2..B5 để đủ chỗ cho cả hai tay.
 */
fun keyboardRange(minPitch: Int?, maxPitch: Int?): IntRange {
    val lo = minOf(minPitch ?: 36, 36).let { it - it % 12 }.coerceAtLeast(21)
    val hi = maxOf(maxPitch ?: 83, 83).let { it - it % 12 + 11 }.coerceAtMost(108)
    return lo..hi
}

/** Bố cục phím theo pixel, dùng chung cho bàn phím, nốt rơi và nhận chạm. */
internal class KeyLayout(val range: IntRange, val width: Float, val height: Float) {
    val whites = range.filter { !isBlackKey(it) }
    val whiteW = width / max(1, whites.size)
    val blackW = whiteW * 0.64f
    val blackH = height * 0.6f

    fun whiteX(pitch: Int) = whites.indexOf(pitch) * whiteW
    fun blackX(pitch: Int) = whiteX(pitch - 1) + whiteW - blackW / 2

    fun hitTest(o: Offset): Int? {
        if (o.y < 0 || o.y > height || o.x < 0 || o.x > width) return null
        if (o.y <= blackH) {
            range.filter { isBlackKey(it) && (it - 1) in range }
                .firstOrNull { p -> o.x >= blackX(p) && o.x <= blackX(p) + blackW }
                ?.let { return it }
        }
        return whites.getOrNull((o.x / whiteW).toInt())
    }
}

/**
 * Bàn phím ảo (yeu-cau 3.2): phím cần bấm (cam nhạt), đúng (xanh), sai (đỏ).
 * Chạm vào phím phát note on/off như đàn thật, hỗ trợ nhiều ngón cùng lúc.
 */
@Composable
fun VirtualKeyboard(
    range: IntRange,
    targets: Set<Int>,
    correct: Set<Int>,
    wrong: Set<Int>,
    held: Set<Int>,
    onNoteOn: (Int) -> Unit,
    onNoteOff: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Truyền cùng một ScrollState cho [FallingNotes] để nốt rơi thẳng hàng với phím khi bàn phím cuộn. */
    scroll: ScrollState = rememberScrollState(),
) {
    val colors = LocalNoteColors.current
    val textMeasurer = rememberTextMeasurer()
    val labelColor = Color.Black.copy(alpha = 0.45f)
    val pressedTint = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
    val outline = Color.Black.copy(alpha = 0.2f)
    val noteOn by rememberUpdatedState(onNoteOn)
    val noteOff by rememberUpdatedState(onNoteOff)
    val density = LocalDensity.current

    BoxWithConstraints(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        val whiteCount = range.count { !isBlackKey(it) }
        val contentWidth = maxOf(maxWidth, MIN_WHITE_KEY_WIDTH * whiteCount)

        // Tự cuộn để phím cần bấm luôn nằm trong màn hình
        LaunchedEffect(targets, contentWidth) {
            if (targets.isEmpty() || contentWidth <= maxWidth) return@LaunchedEffect
            val layoutPx = with(density) { contentWidth.toPx() }
            val viewPx = with(density) { maxWidth.toPx() }
            val layout = KeyLayout(range, layoutPx, 1f)
            val xs = targets.map { if (isBlackKey(it)) layout.blackX(it) else layout.whiteX(it) }
            val center = (xs.min() + xs.max()) / 2
            scroll.animateScrollTo((center - viewPx / 2).toInt().coerceIn(0, scroll.maxValue))
        }

        Canvas(
            Modifier
                .horizontalScroll(scroll, enabled = false)
                .width(contentWidth)
                .fillMaxHeight()
                .padding(horizontal = KEYBOARD_SIDE_PADDING, vertical = 6.dp)
                .pointerInput(range) {
                    awaitPointerEventScope {
                        val active = mutableMapOf<PointerId, Int>()
                        while (true) {
                            val event = awaitPointerEvent()
                            val layout = KeyLayout(range, size.width.toFloat(), size.height.toFloat())
                            for (change in event.changes) {
                                val current = active[change.id]
                                if (change.pressed) {
                                    val p = layout.hitTest(change.position)
                                    if (p != current) {
                                        current?.let { noteOff(it) }
                                        if (p != null) { active[change.id] = p; noteOn(p) } else active.remove(change.id)
                                    }
                                } else if (current != null) {
                                    noteOff(current)
                                    active.remove(change.id)
                                }
                                change.consume()
                            }
                        }
                    }
                },
        ) {
            val layout = KeyLayout(range, size.width, size.height)
            fun fillFor(p: Int, base: Color): Color = when (p) {
                in wrong -> colors.wrong
                in correct -> colors.correct
                in targets -> colors.target
                else -> base
            }
            val corner = CornerRadius(6.dp.toPx())

            layout.whites.forEach { p ->
                val x = layout.whiteX(p) + 1f
                val w = layout.whiteW - 2f
                drawRoundRect(fillFor(p, colors.keyWhite), Offset(x, 0f), Size(w, size.height), corner)
                if (p in held && p !in wrong && p !in correct) drawRoundRect(pressedTint, Offset(x, 0f), Size(w, size.height), corner)
                drawRoundRect(outline, Offset(x, 0f), Size(w, size.height), corner, style = Stroke(1f))
                if (p % 12 == 0) {
                    val label = textMeasurer.measure(noteName(p), TextStyle(fontSize = 10.sp, color = labelColor))
                    drawText(label, topLeft = Offset(x + (w - label.size.width) / 2, size.height - label.size.height - 6.dp.toPx()))
                }
            }
            range.filter { isBlackKey(it) && (it - 1) in range }.forEach { p ->
                val x = layout.blackX(p)
                drawRoundRect(fillFor(p, colors.keyBlack), Offset(x, 0f), Size(layout.blackW, layout.blackH), CornerRadius(5.dp.toPx()))
                if (p in held && p !in wrong && p !in correct) {
                    drawRoundRect(pressedTint, Offset(x, 0f), Size(layout.blackW, layout.blackH), CornerRadius(5.dp.toPx()))
                }
            }
        }
    }
}
