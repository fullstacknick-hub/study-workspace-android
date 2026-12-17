package app.studyworkspace.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily

/*
 * The frame uses the device's dynamic colour on Android 12+. Older devices, or a student who
 * turns dynamic colour off, get a scheme generated from one muted teal seed (#1F6A66) instead
 * of Material's purple baseline, which is the most common "AI-generated" tell.
 * The app defines no brand colours beyond that seed.
 */
private val FallbackLight = lightColorScheme(
    primary = Color(0xFF1F6A66), onPrimary = Color.White,
    primaryContainer = Color(0xFFCDE8E4), onPrimaryContainer = Color(0xFF00201E),
    secondary = Color(0xFF4A6360), onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCE8E3), onSecondaryContainer = Color(0xFF05201D),
    tertiary = Color(0xFF46617A), onTertiary = Color.White,
    background = Color(0xFFF7FAF9), onBackground = Color(0xFF191C1C),
    surface = Color(0xFFF7FAF9), onSurface = Color(0xFF191C1C),
    surfaceVariant = Color(0xFFDAE5E3), onSurfaceVariant = Color(0xFF3F4948),
    surfaceContainer = Color(0xFFEBEFEE), surfaceContainerHigh = Color(0xFFE5E9E8),
    surfaceContainerLow = Color(0xFFF1F4F3),
    outline = Color(0xFF6F7978), outlineVariant = Color(0xFFBEC9C7),
)

private val FallbackDark = darkColorScheme(
    primary = Color(0xFF89D3CC), onPrimary = Color(0xFF003734),
    primaryContainer = Color(0xFF00504C), onPrimaryContainer = Color(0xFFA6F0E8),
    secondary = Color(0xFFB0CCC7), onSecondary = Color(0xFF1C3532),
    secondaryContainer = Color(0xFF324B48), onSecondaryContainer = Color(0xFFCCE8E3),
    tertiary = Color(0xFFAECAE6), onTertiary = Color(0xFF16334A),
    background = Color(0xFF0F1414), onBackground = Color(0xFFDEE4E2),
    surface = Color(0xFF0F1414), onSurface = Color(0xFFDEE4E2),
    surfaceVariant = Color(0xFF3F4948), onSurfaceVariant = Color(0xFFBEC9C7),
    surfaceContainer = Color(0xFF1B2120), surfaceContainerHigh = Color(0xFF252B2A),
    surfaceContainerLow = Color(0xFF171D1C),
    outline = Color(0xFF889391), outlineVariant = Color(0xFF3F4948),
)

@Composable
fun StudyTheme(dynamicColor: Boolean = true, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val ctx = LocalContext.current
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        dark -> FallbackDark
        else -> FallbackLight
    }
    // Interface text: the system font at Material's standard type scale, unchanged.
    MaterialTheme(colorScheme = scheme, content = content)
}

/** The reading surface does not pick up dynamic colour: three fixed presets. */
@Immutable
data class ReadingPreset(val name: String, val background: Color, val text: Color, val selection: Color)

object ReadingPresets {
    val Light = ReadingPreset("Light", Color(0xFFFFFFFF), Color(0xFF1A1A1A), Color(0xFFE3F0EE))
    val Sepia = ReadingPreset("Sepia", Color(0xFFF4ECD8), Color(0xFF5B4636), Color(0xFFE6DAB8))
    val Dark = ReadingPreset("Dark", Color(0xFF121212), Color(0xFFE0E0E0), Color(0xFF2A3B39))
    val all = listOf(Light, Sepia, Dark)
}

/** Reader settings. Fonts are a short openly licensed list per script; bundling comes next. */
@Immutable
data class ReadingSettings(
    val preset: ReadingPreset = ReadingPresets.Light,
    val sizeSp: Float = 17f,
    val latinLineHeight: Float = 1.5f,
    val cjkLineHeight: Float = 1.7f,
    val latinFont: FontFamily = FontFamily.Serif,
    val cjkFont: FontFamily = FontFamily.Default,
)

val LocalReading = staticCompositionLocalOf { ReadingSettings() }
