package app.lubemate.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lubemate.data.RecordKind
import kotlinx.coroutines.delay

// ---------- Odómetro mecânico (o elemento-assinatura da app) ----------

/**
 * Contador com um dígito por célula, como nos painéis antigos. O último dígito fica em amarelo.
 * Na primeira apresentação os dígitos rolam até ao valor (respeita a escala de animação do sistema).
 */
@Composable
fun MechanicalOdometer(
    value: Int,
    unit: String,
    modifier: Modifier = Modifier,
    digits: Int = 6,
    cell: Dp = 30.dp,
    animate: Boolean = true,
) {
    val text = value.coerceAtLeast(0).toString().padStart(digits, '0').takeLast(maxOf(digits, value.toString().length))
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Row(
            Modifier.clip(RoundedCornerShape(6.dp)).background(Palette.AsphaltDeep).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            text.forEachIndexed { i, ch ->
                val last = i == text.lastIndex
                RollingDigit(
                    digit = ch.digitToInt(), height = cell * 1.36f, width = cell,
                    delayMs = if (animate) 60 * i else -1,
                    bg = if (last) Palette.Signal else Color(0xFF2E333A),
                    fg = if (last) Palette.Ink else Color(0xFFF1F3F5),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(unit, style = MaterialTheme.typography.titleMedium, color = Palette.Signal,
            modifier = Modifier.padding(bottom = 2.dp))
    }
}

@Composable
private fun RollingDigit(digit: Int, height: Dp, width: Dp, delayMs: Int, bg: Color, fg: Color) {
    val anim = remember { Animatable(if (delayMs < 0) digit.toFloat() else 0f) }
    LaunchedEffect(digit) {
        if (delayMs >= 0) delay(delayMs.toLong())
        anim.animateTo(digit.toFloat(), tween(700 + digit * 40, easing = FastOutSlowInEasing))
    }
    val hPx = with(LocalDensity.current) { height.toPx() }
    Box(
        Modifier.size(width, height).clip(RoundedCornerShape(3.dp))
            .background(Brush.verticalGradient(listOf(bg.copy(alpha = 0.82f), bg, bg.copy(alpha = 0.82f))))
            .clipToBounds(),
    ) {
        Column(
            Modifier.wrapContentHeight(Alignment.Top, unbounded = true)
                .offset { IntOffset(0, -(anim.value * hPx).toInt()) }
        ) {
            for (d in 0..9) {
                Box(Modifier.size(width, height), contentAlignment = Alignment.Center) {
                    Text(
                        d.toString(), color = fg, fontFamily = BarlowCond, fontWeight = FontWeight.SemiBold,
                        fontSize = (width.value * 0.82f).sp, textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

// ---------- Matrícula europeia ----------

@Composable
fun LicensePlate(text: String, modifier: Modifier = Modifier, small: Boolean = false) {
    if (text.isBlank()) return
    val h = if (small) 22.dp else 28.dp
    Row(
        modifier.height(h).clip(RoundedCornerShape(4.dp)).background(Color.White)
            .border(1.dp, Color(0xFF1D2126), RoundedCornerShape(4.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.fillMaxHeight().width(if (small) 12.dp else 15.dp).background(Palette.EuBlue),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Text("P", color = Color.White, fontSize = if (small) 8.sp else 9.sp, fontFamily = Barlow,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 1.dp))
        }
        Text(
            text.uppercase(), color = Palette.Ink, fontFamily = BarlowCond, fontWeight = FontWeight.Bold,
            fontSize = if (small) 13.sp else 16.sp, letterSpacing = 1.sp,
            modifier = Modifier.padding(horizontal = if (small) 6.dp else 8.dp),
        )
    }
}

// ---------- Ícones por categoria ----------

fun RecordKind.icon(): ImageVector = when (this) {
    RecordKind.FUEL -> Icons.Outlined.LocalGasStation
    RecordKind.SERVICE -> Icons.Outlined.OilBarrel
    RecordKind.REPAIR -> Icons.Outlined.Build
    RecordKind.UPGRADE -> Icons.Outlined.AutoAwesome
    RecordKind.TAX -> Icons.Outlined.ReceiptLong
    RecordKind.ODOMETER -> Icons.Outlined.Speed
}

@Composable
fun KindBadge(kind: RecordKind, size: Dp = 40.dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(kind.color().copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) { Icon(kind.icon(), null, tint = kind.color(), modifier = Modifier.size(size * 0.55f)) }
}

// ---------- Fotografia do veículo ----------

@Composable
fun VehiclePhoto(bitmap: Bitmap?, make: String, modifier: Modifier = Modifier) {
    Box(modifier.background(Palette.Asphalt), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(bitmap.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            // Sem foto: inicial da marca sobre faixa de estrada tracejada
            RoadStripe(Modifier.align(Alignment.Center).fillMaxWidth())
            Text(
                make.take(1).uppercase().ifBlank { "?" }, color = Color.White.copy(alpha = 0.92f),
                fontFamily = BarlowCond, fontWeight = FontWeight.Bold, fontSize = 34.sp,
                modifier = Modifier.background(Palette.Asphalt).padding(horizontal = 10.dp),
            )
        }
    }
}

@Composable
fun RoadStripe(modifier: Modifier = Modifier, color: Color = Palette.Signal) {
    Row(modifier.height(4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(24) { Box(Modifier.width(18.dp).fillMaxHeight().background(color.copy(alpha = 0.55f))) }
    }
}

// ---------- Urgência ----------

fun urgencyColor(u: String): Color = when (u) {
    "PastDue" -> Palette.PastDue
    "VeryUrgent" -> Palette.VeryUrgent
    "Urgent" -> Palette.Urgent
    else -> Palette.Calm
}

fun urgencyLabel(u: String) = when (u) {
    "PastDue" -> "Em atraso"; "VeryUrgent" -> "Muito urgente"; "Urgent" -> "Urgente"; else -> "Em dia"
}

@Composable
fun UrgencyPill(u: String) {
    val c = urgencyColor(u)
    Text(
        urgencyLabel(u), color = c, style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.13f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

// ---------- Estados ----------

@Composable
fun EmptyState(title: String, body: String, icon: ImageVector = Icons.Outlined.Inbox, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center)
    }
}
