package app.lubemate.ui

import android.app.Activity
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import app.lubemate.AppViewModel
import app.lubemate.data.Record
import app.lubemate.data.RecordKind
import app.lubemate.data.Reminder
import app.lubemate.data.VehicleSummary

// ---------- Utilitários ----------

/** O cabeçalho é sempre escuro: ícones da barra de estado claros enquanto o ecrã está visível. */
@Composable
fun LightStatusIcons() {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = (view.context as? Activity)?.window ?: return
    DisposableEffect(Unit) {
        val c = WindowCompat.getInsetsController(window, view)
        val before = c.isAppearanceLightStatusBars
        c.isAppearanceLightStatusBars = false
        onDispose { c.isAppearanceLightStatusBars = before }
    }
}

fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

@Composable
fun ErrorSnack(vm: AppViewModel, host: SnackbarHostState) {
    val e = vm.error
    LaunchedEffect(e) { if (e != null) { host.showSnackbar(e); vm.error = null } }
}

/** Nome do tipo de registo, no singular, para o menu "+" e o título do formulário. */
fun kindName(k: RecordKind) = when (k) {
    RecordKind.FUEL -> "Abastecimento"
    RecordKind.SERVICE -> "Manutenção"
    RecordKind.REPAIR -> "Reparação"
    RecordKind.UPGRADE -> "Melhoria"
    RecordKind.TAX -> "Imposto"
    RecordKind.ODOMETER -> "Quilómetros"
}

fun addLabel(k: RecordKind) = when (k) {
    RecordKind.FUEL -> "Novo abastecimento"
    RecordKind.SERVICE -> "Nova manutenção"
    RecordKind.REPAIR -> "Nova reparação"
    RecordKind.UPGRADE -> "Nova melhoria"
    RecordKind.TAX -> "Novo imposto"
    RecordKind.ODOMETER -> "Registar quilómetros"
}

// ---------- Cabeçalho que encolhe ----------

/** Quantos píxeis o cabeçalho já encolheu, até ao máximo `range`. */
class CollapseState(initial: Float = 0f) {
    var offset by mutableFloatStateOf(initial)
    var range by mutableIntStateOf(0)
    /** 0 = aberto, 1 = fechado */
    val fraction: Float get() = if (range == 0) 0f else (offset.coerceIn(0f, range.toFloat()) / range)

    // Encolhe antes de a lista andar; só volta a abrir quando a lista chega ao topo.
    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (available.y >= 0) return Offset.Zero
            val cur = offset.coerceIn(0f, range.toFloat())
            val next = (cur - available.y).coerceAtMost(range.toFloat())
            offset = next
            return Offset(0f, -(next - cur))
        }
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (available.y <= 0) return Offset.Zero
            val cur = offset.coerceIn(0f, range.toFloat())
            val next = (cur - available.y).coerceAtLeast(0f)
            offset = next
            return Offset(0f, cur - next)
        }
    }
}

@Composable
fun CollapsingHero(
    s: VehicleSummary?,
    image: Bitmap?,
    animate: Boolean,
    st: CollapseState,
    canSwitch: Boolean,
    onSwitch: () -> Unit,
) {
    val title = s?.vehicle?.title?.ifBlank { null } ?: "Veículo"
    val unit = if (s?.vehicle?.useHours == true) "h" else "km"
    Layout(
        modifier = Modifier.fillMaxWidth().background(Palette.Asphalt).clipToBounds(),
        content = {
            // 0: conteúdo expandido
            Box(Modifier.fillMaxWidth().graphicsLayer { alpha = (1f - st.fraction * 1.4f).coerceIn(0f, 1f) }) {
                if (image != null) {
                    VehiclePhoto(image, "", Modifier.fillMaxWidth().height(230.dp))
                    Box(
                        Modifier.fillMaxWidth().height(230.dp).background(
                            Brush.verticalGradient(0f to Palette.Asphalt.copy(alpha = 0.55f), 0.35f to Color.Transparent,
                                1f to Palette.Asphalt)
                        )
                    )
                }
                Column(Modifier.statusBarsPadding().padding(top = 8.dp, bottom = 20.dp)) {
                    Spacer(Modifier.height(if (image != null) 120.dp else 36.dp))
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        // O nome é só informativo: trocar de veículo faz-se pelas setas no canto superior direito ou em Mais
                        Text(title, style = MaterialTheme.typography.headlineLarge, color = Color.White,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (!s?.vehicle?.licensePlate.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            LicensePlate(s!!.vehicle.licensePlate)
                        }
                        Spacer(Modifier.height(18.dp))
                        MechanicalOdometer(s?.lastOdometer ?: 0, unit, cell = 30.dp, animate = animate)
                    }
                }
            }
            // 1: barra fixa com o nome (aparece ao encolher)
            Row(
                Modifier.fillMaxWidth()
                    .drawBehind { drawRect(Palette.Asphalt.copy(alpha = st.fraction)) }
                    .statusBarsPadding().height(56.dp).padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).graphicsLayer { alpha = ((st.fraction - 0.6f) / 0.4f).coerceIn(0f, 1f) },
                )
                if (canSwitch) IconButton(onSwitch) {
                    Icon(Icons.Outlined.SwapHoriz, "Trocar de veículo", tint = Color.White)
                }
            }
            // 2: linha tracejada amarela, sempre visível
            RoadStripe(Modifier.fillMaxWidth().padding(start = 20.dp, bottom = 12.dp))
        },
    ) { m, c ->
        val loose = c.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        val exp = m[0].measure(loose)
        val bar = m[1].measure(loose)
        val stripe = m[2].measure(loose)
        val full = maxOf(exp.height, bar.height) + stripe.height
        val collapsed = bar.height + stripe.height
        val range = (full - collapsed).coerceAtLeast(0)
        if (st.range != range) st.range = range
        val off = st.offset.coerceIn(0f, range.toFloat()).toInt()
        val h = full - off
        layout(c.maxWidth, h) {
            exp.place(0, -off)
            bar.place(0, 0)
            stripe.place(0, h - stripe.height)
        }
    }
}

// ---------- Filtro por categoria ----------

@Composable
fun KindFilter(selected: RecordKind?, onKind: (RecordKind?) -> Unit) {
    val items: List<RecordKind?> = listOf(null) + RecordKind.entries
    LazyRow(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(items) { k ->
            val sel = k == selected
            val color = k?.color() ?: MaterialTheme.colorScheme.onBackground
            Row(
                Modifier.clip(RoundedCornerShape(50))
                    .background(if (sel) color else MaterialTheme.colorScheme.surfaceContainer)
                    .clickable { onKind(k) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val fg = if (sel) (if (k == null) MaterialTheme.colorScheme.background else Color.White) else color
                Icon(k?.icon() ?: Icons.AutoMirrored.Outlined.FormatListBulleted, null, tint = fg, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(k?.label ?: "Todos", style = MaterialTheme.typography.labelLarge,
                    color = if (sel) fg else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

// ---------- Linhas de lista ----------

@Composable
fun Meta(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.bodySmall.tabular, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Linha de metadados que passa para a linha seguinte em vez de cortar texto. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MetaRow(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }

@Composable
fun ReminderRow(r: Reminder, unit: String, onClick: () -> Unit = {}) {
    val c = urgencyColor(r.urgency)
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick),
    ) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(c))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(r.description, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(6.dp))
            MetaRow {
                UrgencyPill(r.urgency)
                if (r.dueDate.isNotBlank() && r.metric != "Odometer") Meta(Icons.Outlined.Event, prettyDate(r.dueDate))
                if (r.dueOdometer.isNotBlank() && r.dueOdometer != "0" && r.metric != "Date")
                    Meta(Icons.Outlined.Speed, "${num(r.dueOdometer)} $unit")
            }
            if (r.notes.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(r.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Histórico agrupado por mês, com o total de cada mês. */
fun LazyListScope.timeline(
    records: List<Record>, currency: String, unit: String, useMpg: Boolean, onOpen: (Record) -> Unit,
) {
    records.groupBy { it.date.take(7) }.forEach { (month, list) ->
        item(key = "m$month") {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(monthTitle(list.first().date), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                val total = list.sumOf { it.cost }
                if (total > 0) Text(money(total, currency), style = MaterialTheme.typography.bodyMedium.tabular,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(list, key = { "${it.kind}-${it.id}" }) { r -> RecordRow(r, currency, unit, useMpg) { onOpen(r) } }
    }
}

@Composable
fun RecordRow(r: Record, currency: String, unit: String, useMpg: Boolean, onClick: () -> Unit) {
    val (day, mon) = shortDate(r.date)
    val c = r.kind.color()
    Row(
        Modifier.padding(horizontal = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.width(46.dp).clip(RoundedCornerShape(10.dp)).background(c.copy(alpha = 0.12f)).padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(day, style = MaterialTheme.typography.titleLarge.tabular, color = c)
            Text(mon, style = MaterialTheme.typography.labelSmall, color = c)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(r.kind.icon(), null, tint = c, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    when (r.kind) {
                        RecordKind.FUEL -> if (r.isFillToFull) "Abastecimento" else "Abastecimento parcial"
                        RecordKind.ODOMETER -> "Leitura de quilómetros"
                        else -> r.description.ifBlank { kindName(r.kind) }
                    },
                    style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(2.dp))
            MetaRow {
                if (r.kind == RecordKind.FUEL && r.fuelConsumed.isNotBlank())
                    Meta(Icons.Outlined.LocalGasStation, "${num(r.fuelConsumed)} ${if (useMpg) "gal" else "L"}")
                if (r.kind.hasOdometer && r.odometer.isNotBlank()) Meta(Icons.Outlined.Speed, "${num(r.odometer)} $unit")
                val eco = r.fuelEconomy.toDoubleOrNull() ?: 0.0
                if (r.kind == RecordKind.FUEL && eco > 0)
                    Meta(Icons.Outlined.WaterDrop, "${num(r.fuelEconomy)} ${if (useMpg) "mpg" else "L/100"}")
                if (r.tags.isNotBlank()) Meta(Icons.Outlined.Sell, r.tags)
                if (r.kind == RecordKind.ODOMETER && r.notes.isNotBlank()) Meta(Icons.AutoMirrored.Outlined.Notes, r.notes)
                val photos = r.photos.size
                if (photos > 0) Meta(Icons.Outlined.PhotoCamera, "$photos")
            }
        }
        if (r.kind != RecordKind.ODOMETER) {
            Spacer(Modifier.width(8.dp))
            Text(money(r.cost, currency), style = MaterialTheme.typography.titleMedium.tabular)
        }
    }
}

// ---------- Rascunhos ----------

@Composable
fun DraftDialog(onKeep: () -> Unit, onDiscard: () -> Unit, onStay: () -> Unit) = AlertDialog(
    onDismissRequest = onStay,
    icon = { Icon(Icons.Outlined.EditNote, null) },
    title = { Text("Manter como rascunho?") },
    text = { Text("Pode sair para consultar outra informação e continuar mais tarde a partir daqui.") },
    confirmButton = { TextButton(onKeep) { Text("Manter rascunho") } },
    dismissButton = {
        Row {
            TextButton(onDiscard) { Text("Descartar", color = MaterialTheme.colorScheme.error) }
            TextButton(onStay) { Text("Continuar a editar") }
        }
    },
)

@Composable
fun DraftBanner(onRestart: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Signal.copy(alpha = 0.22f))
            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.EditNote, null, Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text("A continuar o rascunho", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(onRestart) { Text("Recomeçar") }
    }
}
