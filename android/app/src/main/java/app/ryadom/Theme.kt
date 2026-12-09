package app.ryadom

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val RyadomGreen = Color(0xFF159B62)
private val RyadomDark = Color(0xFF15382A)
private val RyadomBackground = Color(0xFFF7FAF8)

@Composable
fun RyadomTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = RyadomGreen,
            onPrimary = Color.White,
            secondary = Color(0xFF5D9B7C),
            background = RyadomBackground,
            surface = Color.White,
            onSurface = RyadomDark,
            surfaceVariant = Color(0xFFEDF4F0),
            outline = Color(0xFFDCE8E0)
        ),
        content = content
    )
}
