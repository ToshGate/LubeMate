package app.lubemate.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.lubemate.R
import app.lubemate.data.RecordKind
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

// ---------- Paleta: estrada e painel de instrumentos ----------

object Palette {
    val Asphalt = Color(0xFF23272D)      // superfícies "painel"
    val AsphaltDeep = Color(0xFF181B1F)
    val Signal = Color(0xFFF2B705)       // amarelo de marcação rodoviária
    val Paper = Color(0xFFEDEFF2)        // fundo claro, cinza frio
    val Ink = Color(0xFF1D2126)
    val Steel = Color(0xFF6A727C)        // texto secundário
    val EuBlue = Color(0xFF1F4BA5)

    val Fuel = Color(0xFF0F8C73)
    val Service = Color(0xFF3D63C9)
    val Repair = Color(0xFFCC4A2E)
    val Upgrade = Color(0xFF9050BC)
    val Tax = Color(0xFF9A7D12)
    val Odometer = Color(0xFF5B636D)

    val PastDue = Color(0xFFCC4A2E)
    val VeryUrgent = Color(0xFFDE6A12)
    val Urgent = Color(0xFFD9A000)
    val Calm = Color(0xFF3E8E63)
}

fun RecordKind.color(): Color = when (this) {
    RecordKind.FUEL -> Palette.Fuel
    RecordKind.SERVICE -> Palette.Service
    RecordKind.REPAIR -> Palette.Repair
    RecordKind.UPGRADE -> Palette.Upgrade
    RecordKind.TAX -> Palette.Tax
    RecordKind.ODOMETER -> Palette.Odometer
}

private val LightScheme = lightColorScheme(
    primary = Palette.Asphalt, onPrimary = Color.White,
    primaryContainer = Palette.Asphalt, onPrimaryContainer = Color.White,
    secondary = Palette.Signal, onSecondary = Palette.Ink,
    secondaryContainer = Color(0xFFFFE7A3), onSecondaryContainer = Palette.Ink,
    tertiary = Palette.EuBlue,
    background = Palette.Paper, onBackground = Palette.Ink,
    surface = Palette.Paper, onSurface = Palette.Ink,
    surfaceVariant = Color(0xFFDDE1E6), onSurfaceVariant = Palette.Steel,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F8FA),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFE4E7EB),
    surfaceContainerHighest = Color(0xFFDDE1E6),
    outline = Color(0xFFB9C0C8), outlineVariant = Color(0xFFD5DAE0),
    error = Palette.Repair,
)

private val DarkScheme = darkColorScheme(
    primary = Palette.Signal, onPrimary = Palette.Ink,
    primaryContainer = Color(0xFF2C3138), onPrimaryContainer = Color.White,
    secondary = Palette.Signal, onSecondary = Palette.Ink,
    secondaryContainer = Color(0xFF4A3D10), onSecondaryContainer = Color(0xFFFFE7A3),
    tertiary = Color(0xFF8FB0F2),
    background = Color(0xFF131518), onBackground = Color(0xFFE6E8EB),
    surface = Color(0xFF131518), onSurface = Color(0xFFE6E8EB),
    surfaceVariant = Color(0xFF2A2F35), onSurfaceVariant = Color(0xFF9AA3AD),
    surfaceContainerLowest = Color(0xFF0F1113),
    surfaceContainerLow = Color(0xFF181B1F),
    surfaceContainer = Color(0xFF1C2024),
    surfaceContainerHigh = Color(0xFF252A30),
    surfaceContainerHighest = Color(0xFF2E343A),
    outline = Color(0xFF4A525B), outlineVariant = Color(0xFF30363D),
    error = Color(0xFFFF8A73),
)

// ---------- Tipografia ----------

val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semi_bold, FontWeight.SemiBold),
)
val BarlowCond = FontFamily(
    Font(R.font.barlow_semi_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_semi_condensed_semi_bold, FontWeight.SemiBold),
    Font(R.font.barlow_semi_condensed_bold, FontWeight.Bold),
)

private val Typo = Typography().let { t ->
    fun TextStyle.body() = copy(fontFamily = Barlow)
    fun TextStyle.head(w: FontWeight = FontWeight.SemiBold) = copy(fontFamily = BarlowCond, fontWeight = w)
    t.copy(
        displayLarge = t.displayLarge.head(FontWeight.Bold),
        displayMedium = t.displayMedium.head(FontWeight.Bold),
        displaySmall = t.displaySmall.head(FontWeight.Bold).copy(letterSpacing = (-0.01).em),
        headlineLarge = t.headlineLarge.head(FontWeight.Bold),
        headlineMedium = t.headlineMedium.head(FontWeight.Bold),
        headlineSmall = t.headlineSmall.head(),
        titleLarge = t.titleLarge.head().copy(fontSize = 22.sp),
        titleMedium = t.titleMedium.head().copy(fontSize = 18.sp, letterSpacing = 0.sp),
        titleSmall = t.titleSmall.head().copy(fontSize = 15.sp),
        bodyLarge = t.bodyLarge.body().copy(fontSize = 16.sp, lineHeight = 22.sp),
        bodyMedium = t.bodyMedium.body().copy(fontSize = 14.sp, lineHeight = 19.sp),
        bodySmall = t.bodySmall.body().copy(fontSize = 12.5.sp, lineHeight = 17.sp),
        labelLarge = t.labelLarge.head().copy(fontSize = 15.sp, letterSpacing = 0.2.sp),
        labelMedium = t.labelMedium.body().copy(fontWeight = FontWeight.Medium),
        labelSmall = t.labelSmall.body().copy(fontWeight = FontWeight.Medium),
    )
}

/** Números alinhados em colunas (valores, odómetro). */
val TextStyle.tabular: TextStyle get() = copy(fontFeatureSettings = "tnum")

val LocalDark = staticCompositionLocalOf { false }

@Composable
fun LubeTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, typography = Typo, content = content)
    }
}

// ---------- Formatação ----------

private val numberFmt = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 2 }
private val intFmt = NumberFormat.getIntegerInstance()

fun money(v: Double, currency: String): String {
    val n = NumberFormat.getNumberInstance().apply { minimumFractionDigits = 2; maximumFractionDigits = 2 }.format(v)
    return if (currency.length <= 1 || currency == "€") "$n $currency".trim() else "$currency $n"
}

fun num(s: String): String = s.toDoubleOrNull()?.let { numberFmt.format(it) } ?: s
fun intNum(v: Int): String = intFmt.format(v)

fun prettyDate(iso: String): String = runCatching {
    LocalDate.parse(iso.take(10)).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
}.getOrDefault(iso)

fun shortDate(iso: String): Pair<String, String> = runCatching {
    val d = LocalDate.parse(iso.take(10))
    d.dayOfMonth.toString() to d.format(DateTimeFormatter.ofPattern("MMM")).trimEnd('.')
}.getOrDefault(iso to "")

fun monthTitle(iso: String): String = runCatching {
    val s = LocalDate.parse(iso.take(10)).format(DateTimeFormatter.ofPattern("LLLL yyyy"))
    s.replaceFirstChar { it.uppercase() }
}.getOrDefault("")

/** Aceita "12,5" ou "12.5". */
fun parseDecimal(s: String): Double? = s.trim().replace(" ", "").replace(',', '.').toDoubleOrNull()

/** Número para campos editáveis, sem separadores de milhares. */
fun editNum(v: Double): String = java.math.BigDecimal.valueOf(v).stripTrailingZeros().toPlainString()
