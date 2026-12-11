package com.example.pianoapp.ui.common

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pianoapp.midi.MidiConnectionState
import com.example.pianoapp.ui.theme.LocalNoteColors

/** Trạng thái kết nối MIDI ở thanh trên cùng (yeu-cau 3.4). Bấm để mở màn hình kết nối. */
@Composable
fun MidiStatusChip(state: MidiConnectionState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val (label, color, pulsing) = when (state) {
        is MidiConnectionState.Connected -> Triple(state.name, LocalNoteColors.current.correct, false)
        is MidiConnectionState.Connecting -> Triple("Đang kết nối…", MaterialTheme.colorScheme.primary, true)
        is MidiConnectionState.Reconnecting -> Triple("Đang kết nối lại…", MaterialTheme.colorScheme.primary, true)
        is MidiConnectionState.Error -> Triple("Lỗi kết nối", MaterialTheme.colorScheme.error, false)
        MidiConnectionState.Disconnected -> Triple("Chưa kết nối", MaterialTheme.colorScheme.outline, false)
    }
    val alpha by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 1f, targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "pulseAlpha",
    )
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(9.dp)
                .alpha(if (pulsing) alpha else 1f)
                .clip(CircleShape)
                .background(color),
        )
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
