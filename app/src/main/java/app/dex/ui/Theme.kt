package app.dex.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Light "catalogue" palette: cream paper, red header, ink card, amber actions. */
object C {
    val bg = Color(0xFFF2EADB)       // cream paper
    val panel = Color(0xFFF8F2E6)    // cards and rows
    val raised = Color(0xFFFBF7EF)   // dialogs, sheets
    val line = Color(0xFFD9CEBA)
    val text = Color(0xFF1F1C17)
    val dim = Color(0xFF6C6457)
    val faint = Color(0xFF9B927F)
    val accent = Color(0xFFE6AE3A)   // amber buttons and selection
    val onAccent = Color(0xFF2A1F08)
    val steel = Color(0xFF3A352C)    // icon ink
    val red = Color(0xFFB8322A)      // header bar, same red as the logo
    val onRed = Color(0xFFFFF6EC)
    val ink = Color(0xFF1C1C1A)      // storage card, status bar
    val onInk = Color(0xFFF2EADB)
    val danger = Color(0xFFC0392B)
    val warn = Color(0xFFA8691A)
    val ok = Color(0xFF2E7D32)
    // storage categories
    val catImages = Color(0xFF4CAF50)
    val catVideo = Color(0xFF26A69A)
    val catDocs = Color(0xFF4A7FD6)
    val catAudio = Color(0xFF9C5BD6)
    val catApps = Color(0xFFE6AE3A)
    val catOther = Color(0xFF8A8478)
    val catFree = Color(0xFF3A3A37)
}

val Mono = FontFamily.Monospace

@Composable
fun DexTheme(content: @Composable () -> Unit) {
    val scheme = lightColorScheme(
        primary = C.accent, onPrimary = C.onAccent,
        secondary = C.steel, onSecondary = C.bg,
        background = C.bg, onBackground = C.text,
        surface = C.bg, onSurface = C.text,
        surfaceVariant = C.panel, onSurfaceVariant = C.dim,
        surfaceContainer = C.raised, surfaceContainerHigh = C.raised, surfaceContainerHighest = C.raised,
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
        else -> "dd MMM yyyy"
    }
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(ms))
}
