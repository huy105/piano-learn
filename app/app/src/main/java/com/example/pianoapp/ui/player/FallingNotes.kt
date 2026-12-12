package com.example.pianoapp.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pianoapp.engine.NoteMark
import com.example.pianoapp.engine.PracticeState
import com.example.pianoapp.score.model.Hand
import com.example.pianoapp.score.model.HandSelection
import com.example.pianoapp.ui.theme.LocalNoteColors

/** Một nốt cho chế độ nốt rơi. [cursorIndex] khớp với [PracticeState.marks] và bước của engine. */
data class FallNote(
    val pitch: Int,
    val startBeat: Double,
    val durationBeats: Double,
    val hand: Hand,
    val cursorIndex: Int,
)

private val FALL_BACKGROUND = Color(0xFF1E1814)

/** Số phách nhìn thấy trên màn hình (từ vạch chạm lên mép trên). */
private const val VISIBLE_BEATS = 4.5f

/**
 * Chế độ nốt rơi (kiểu piano roll): mỗi nốt là một thanh rơi thẳng xuống phím cần bấm.
 * Thanh dài theo độ dài nốt, ghi tên nốt; tay phải màu primary, tay trái màu xanh dương.
 *
 * Wait mode ([playPosition] = null): thanh dừng khi nốt cần bấm chạm vạch trên bàn phím.
 * Play mode: thanh rơi đều theo vị trí phát của engine.
 *
 * Dùng chung [KeyLayout], lề và [scroll] với [VirtualKeyboard] để thanh thẳng hàng với phím.
 */
@Composable
fun FallingNotes(
    range: IntRange,
    notes: List<FallNote>,
    measureStarts: List<Double>,
    hands: HandSelection,
    practice: PracticeState,
    scroll: ScrollState,
    playPosition: (() -> Double)?,
    modifier: Modifier = Modifier,
) {
    val colors = LocalNoteColors.current
    val rightColor = MaterialTheme.colorScheme.primary
    val hitColor = MaterialTheme.colorScheme.primary
    val textMeasurer = rememberTextMeasurer()
    val labels = remember(textMeasurer) { HashMap<String, TextLayoutResult>() }
    fun label(text: String, size: Int, color: Color): TextLayoutResult = labels.getOrPut("$text/$size/${color.value}") {
        textMeasurer.measure(text, TextStyle(fontSize = size.sp, color = color, fontWeight = FontWeight.SemiBold))
    }

    // Vị trí hiện tại (phách) ở vạch chạm
    var position by remember { mutableFloatStateOf(0f) }
    val waitTarget = (practice.currentStep?.startBeat
        ?: notes.maxOfOrNull { it.startBeat + it.durationBeats }
        ?: 0.0).toFloat()
    val playPos by rememberUpdatedState(playPosition)
    val animated = remember { Animatable(waitTarget - 3f) }

    if (playPosition == null) {
        LaunchedEffect(waitTarget) {
            animated.snapTo(position)
            animated.animateTo(waitTarget, tween(260)) { position = value }
        }
    } else {
        LaunchedEffect(Unit) {
            while (true) {
                withFrameNanos { }
                playPos?.let { position = it().toFloat() }
            }
        }
    }

    val current = practice.currentStep
    val showWrong = practice.wrongPitches.isNotEmpty() || practice.chordLate

    BoxWithConstraints(modifier) {
        val whiteCount = range.count { !isBlackKey(it) }
        val contentWidth = maxOf(maxWidth, MIN_WHITE_KEY_WIDTH * whiteCount)
        Canvas(Modifier.fillMaxSize()) {
            drawRect(FALL_BACKGROUND)
            val side = KEYBOARD_SIDE_PADDING.toPx()
            val layout = KeyLayout(range, contentWidth.toPx() - side * 2, size.height)
            val dx = side - scroll.value
            val hitY = size.height - 3.dp.toPx()
            val ppb = hitY / VISIBLE_BEATS
            fun yOf(beat: Double) = hitY - ((beat - position) * ppb).toFloat()

            clipRect {
                // Làn dọc theo phím trắng, đậm hơn ở nốt Đô
                layout.whites.forEach { p ->
                    val x = dx + layout.whiteX(p)
                    drawLine(Color.White.copy(alpha = if (p % 12 == 0) 0.19f else 0.07f), Offset(x, 0f), Offset(x, size.height), 1f)
                }
                // Vạch đầu ô nhịp + số ô
                measureStarts.forEachIndexed { i, beat ->
                    val y = yOf(beat)
                    if (y < -20f || y > size.height) return@forEachIndexed
                    drawLine(Color.White.copy(alpha = 0.25f), Offset(0f, y), Offset(size.width, y), 1f)
                    drawText(label("Ô ${i + 1}", 11, Color.White.copy(alpha = 0.5f)), topLeft = Offset(6.dp.toPx(), y - 16.dp.toPx()))
                }
                // Thanh nốt
                val gap = 2.dp.toPx()
                val corner = CornerRadius(5.dp.toPx())
                notes.forEach { n ->
                    val bottom = yOf(n.startBeat) - gap / 2
                    val top = yOf(n.startBeat + n.durationBeats) + gap / 2
                    if (bottom < 0f || top > size.height) return@forEach
                    val black = isBlackKey(n.pitch)
                    if (black && (n.pitch - 1) !in range) return@forEach
                    if (!black && n.pitch !in range) return@forEach
                    val inset = if (black) 1.dp.toPx() else 2.dp.toPx()
                    val x = dx + (if (black) layout.blackX(n.pitch) else layout.whiteX(n.pitch)) + inset
                    val w = (if (black) layout.blackW else layout.whiteW) - inset * 2

                    val isCurrent = current != null && n.cursorIndex == current.cursorIndex && n.pitch in practice.targetPitches
                    val mark = practice.marks[n.cursorIndex]?.get(n.pitch)
                    val fill = when {
                        isCurrent && n.pitch in practice.correctPitches -> colors.correct
                        isCurrent && showWrong -> colors.wrong
                        mark == NoteMark.CORRECT -> colors.correct
                        mark == NoteMark.WRONG -> colors.wrong
                        n.hand == Hand.LEFT -> colors.handLeft
                        else -> rightColor
                    }
                    val alpha = if (hands.includes(n.hand)) 1f else 0.22f
                    val h = (bottom - top).coerceAtLeast(4f)
                    drawRoundRect(fill.copy(alpha = alpha), Offset(x, top), Size(w, h), corner)
                    if (isCurrent && n.pitch !in practice.correctPitches) {
                        drawRoundRect(Color.White, Offset(x, top), Size(w, h), corner, style = Stroke(2.dp.toPx()))
                    }
                    if (h > 16.dp.toPx() && w > 14.dp.toPx()) {
                        val t = label(noteName(n.pitch), if (w > 22.dp.toPx()) 10 else 8, Color.White.copy(alpha = alpha))
                        drawText(t, topLeft = Offset(x + (w - t.size.width) / 2, bottom - t.size.height - 3.dp.toPx()))
                    }
                }
            }
            // Vạch chạm ngay trên bàn phím
            drawRect(hitColor.copy(alpha = 0.35f), Offset(0f, hitY - 4.dp.toPx()), Size(size.width, 4.dp.toPx()))
            drawRect(hitColor, Offset(0f, hitY), Size(size.width, size.height - hitY))
        }
    }
}
