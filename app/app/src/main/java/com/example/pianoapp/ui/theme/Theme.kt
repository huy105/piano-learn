package com.example.pianoapp.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Màu trạng thái nốt, dùng chung cho sheet và bàn phím ảo (yeu-cau 3.2). */
@Immutable
data class NoteColors(
    val target: Color,
    val correct: Color,
    val wrong: Color,
    val cursor: Color,
    val keyWhite: Color,
    val keyBlack: Color,
    /** Nốt rơi tay trái (tay phải dùng màu primary) */
    val handLeft: Color = Color(0xFF2F7DD1),
)

private val LightNoteColors = NoteColors(NoteTargetLight, NoteCorrectLight, NoteWrongLight, CursorLight, KeyWhiteLight, KeyBlackLight)
private val DarkNoteColors = NoteColors(NoteTargetDark, NoteCorrectDark, NoteWrongDark, CursorDark, KeyWhiteDark, KeyBlackDark, Color(0xFF6FA8EC))

val LocalNoteColors = staticCompositionLocalOf { LightNoteColors }

private val LightScheme = lightColorScheme(
    primary = PrimaryLight, onPrimary = OnPrimaryLight,
    primaryContainer = PrimaryContainerLight, onPrimaryContainer = OnPrimaryContainerLight,
    secondary = SecondaryLight, onSecondary = OnSecondaryLight,
    secondaryContainer = SecondaryContainerLight, onSecondaryContainer = OnSecondaryContainerLight,
    tertiary = TertiaryLight, onTertiary = OnTertiaryLight, tertiaryContainer = TertiaryContainerLight,
    background = BackgroundLight, onBackground = OnSurfaceLight,
    surface = SurfaceLight, onSurface = OnSurfaceLight, onSurfaceVariant = OnSurfaceVariantLight,
    surfaceContainer = SurfaceContainerLight, surfaceContainerHigh = SurfaceContainerHighLight,
    outline = OutlineLight, outlineVariant = OutlineVariantLight,
    error = ErrorLight, onError = OnErrorLight,
)

private val DarkScheme = darkColorScheme(
    primary = PrimaryDark, onPrimary = OnPrimaryDark,
    primaryContainer = PrimaryContainerDark, onPrimaryContainer = OnPrimaryContainerDark,
    secondary = SecondaryDark, onSecondary = OnSecondaryDark,
    secondaryContainer = SecondaryContainerDark, onSecondaryContainer = OnSecondaryContainerDark,
    tertiary = TertiaryDark, onTertiary = OnTertiaryDark, tertiaryContainer = TertiaryContainerDark,
    background = BackgroundDark, onBackground = OnSurfaceDark,
    surface = SurfaceDark, onSurface = OnSurfaceDark, onSurfaceVariant = OnSurfaceVariantDark,
    surfaceContainer = SurfaceContainerDark, surfaceContainerHigh = SurfaceContainerHighDark,
    outline = OutlineDark, outlineVariant = OutlineVariantDark,
    error = ErrorDark, onError = OnErrorDark,
)

@Composable
fun PianoTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(
        LocalNoteColors provides if (darkTheme) DarkNoteColors else LightNoteColors,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            typography = Typography(), // Roboto, thang chữ Material 3
            content = content,
        )
    }
}
