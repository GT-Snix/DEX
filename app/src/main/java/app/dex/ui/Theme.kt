package app.dex.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object C {
    val bg = Color(0xFF111316)
    val panel = Color(0xFF191C20)
    val raised = Color(0xFF22262B)
    val line = Color(0xFF2B3036)
    val text = Color(0xFFECEEF0)
    val dim = Color(0xFF9AA2AB)
    val faint = Color(0xFF656D76)
    val accent = Color(0xFFE9B949)   // folder amber
    val onAccent = Color(0xFF1B1405)
    val steel = Color(0xFFB8C2CC)
    val danger = Color(0xFFE5675C)
    val warn = Color(0xFFE9A23B)
    val ok = Color(0xFF7CC38A)
}

@Composable
fun DexTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = C.accent, onPrimary = C.onAccent,
        secondary = C.steel, onSecondary = C.bg,
        background = C.bg, onBackground = C.text,
        surface = C.bg, onSurface = C.text,
        surfaceVariant = C.panel, onSurfaceVariant = C.dim,
        surfaceContainer = C.panel, surfaceContainerHigh = C.raised, surfaceContainerHighest = C.raised,
        surfaceContainerLow = C.panel, surfaceContainerLowest = C.bg,
        outline = C.line, outlineVariant = C.line,
        error = C.danger,
    )
    val t = Typography()
    MaterialTheme(
        colorScheme = scheme,
        typography = t.copy(
            titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
            titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium),
            bodyMedium = TextStyle(fontSize = 14.sp),
            labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp),
        ),
    ) {
        // Every Text and Icon defaults to the light text colour unless it sets its own.
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides C.text, content = content)
    }
}

/** Decimal units (1 GB = 1000 MB), the same way Android's own Settings counts storage. */
fun fmtSize(b: Long): String {
    if (b < 1000) return "$b B"
    val u = arrayOf("KB", "MB", "GB", "TB")
    var v = b / 1000.0; var i = 0
    while (v >= 1000 && i < u.lastIndex) { v /= 1000; i++ }
    return if (v >= 100) "%.0f %s".format(v, u[i]) else "%.1f %s".format(v, u[i])
}

fun fmtDate(ms: Long): String {
    val now = Calendar.getInstance(); val c = Calendar.getInstance().apply { timeInMillis = ms }
    val pattern = when {
        now.get(Calendar.YEAR) == c.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == c.get(Calendar.DAY_OF_YEAR) -> "'Today' HH:mm"
        now.get(Calendar.YEAR) == c.get(Calendar.YEAR) -> "d MMM, HH:mm"
        else -> "d MMM yyyy"
    }
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(ms))
}
