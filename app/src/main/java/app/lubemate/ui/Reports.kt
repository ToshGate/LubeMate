package app.lubemate.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.lubemate.data.Record
import app.lubemate.data.RecordKind
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.pow

private enum class Period(val label: String) { YEAR12("12 meses"), THIS_YEAR("Este ano"), ALL("Sempre") }

private fun Record.localDate(): LocalDate? = runCatching { LocalDate.parse(date.take(10)) }.getOrNull()

/** Um grupo do gráfico mensal: rótulo curto, título por extenso e custos por categoria. */
private data class Bucket(
    val short: String, val title: String, val parts: Map<RecordKind, Double>,
    val from: LocalDate, val until: LocalDate, // intervalo [from, until)
) {
    val total get() = parts.values.sum()
}

@Composable
fun ReportsTab(
    records: Map<RecordKind, List<Record>>, currency: String, useMpg: Boolean, unit: String, initialFocus: Int? = null,
) {
    var period by rememberSaveable { mutableStateOf(Period.YEAR12) }
    // Mês (ou ano) em análise, partilhado por todos os gráficos e indicadores. Limpa ao mudar de período.
    var sel by rememberSaveable(period) { mutableStateOf(if (period == Period.YEAR12) initialFocus else null) }
    val today = LocalDate.now()
    val start: LocalDate? = when (period) {
        Period.YEAR12 -> today.withDayOfMonth(1).minusMonths(11)
        Period.THIS_YEAR -> today.withDayOfYear(1)
        Period.ALL -> null
    }
    val inPeriod = remember(records, period) {
        records.values.flatten().filter { r -> val d = r.localDate(); d != null && (start == null || !d.isBefore(start)) }
    }
    val firstDate = inPeriod.mapNotNull { it.localDate() }.minOrNull()
    val periodCosts = inPeriod.filter { it.kind != RecordKind.ODOMETER && it.cost > 0 }
    val buckets = remember(periodCosts, period, firstDate) { buildBuckets(periodCosts, start ?: firstDate, today) }
    val focus = sel?.let { buckets.getOrNull(it) }
    val per = if (buckets.firstOrNull()?.short?.length == 4) "ano" else "mês"

    // Todas as leituras de quilómetros (de qualquer tipo de registo), fora e dentro do período
    val readings = remember(records) {
        records.values.flatten().mapNotNull { r ->
            val d = r.localDate(); val o = r.odometer.toIntOrNull()
            if (d != null && o != null && o > 0 && r.kind.hasOdometer) d to o else null
        }.sortedBy { it.first }
    }
    val distances = remember(buckets, readings) { buckets.map { distanceIn(it, readings) } }

    // Âmbito dos indicadores: o mês em análise ou o período inteiro
    val scope = if (focus == null) inPeriod
        else inPeriod.filter { r -> r.localDate()?.let { !it.isBefore(focus.from) && it.isBefore(focus.until) } == true }
    val costs = scope.filter { it.kind != RecordKind.ODOMETER && it.cost > 0 }
    val total = costs.sumOf { it.cost }
    val distance = if (focus != null) distances[sel!!].toInt() else {
        val odos = inPeriod.mapNotNull { r -> r.odometer.toIntOrNull()?.takeIf { it > 0 && r.kind.hasOdometer } }
        if (odos.size >= 2) odos.max() - odos.min() else 0
    }
    val fuels = scope.filter { it.kind == RecordKind.FUEL }
    val liters = fuels.sumOf { it.fuelConsumed.toDoubleOrNull() ?: 0.0 }
    val fuelCost = fuels.sumOf { it.cost }
    val ecoOf = { l: List<Record> -> l.mapNotNull { it.fuelEconomy.toDoubleOrNull()?.takeIf { v -> v > 0 } }.average().takeIf { !it.isNaN() } }
    val scopeEco = ecoOf(fuels)
    val ecoPoints = inPeriod.filter { it.kind == RecordKind.FUEL && (it.fuelEconomy.toDoubleOrNull() ?: 0.0) > 0 }.sortedBy { it.date }
    val vol = if (useMpg) "gal" else "L"
    val ecoUnit = if (useMpg) "mpg" else "L/100 km"
    val toggle: (Int?) -> Unit = { i -> sel = if (i == sel) null else i }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Period.entries.forEachIndexed { i, p ->
                    SegmentedButton(period == p, { period = p }, SegmentedButtonDefaults.itemShape(i, Period.entries.size)) {
                        Text(p.label)
                    }
                }
            }
        }
        item {
            Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(if (focus == null) "Gasto no período" else "Gasto em ${focus.title.lowercase()}",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(money(total, currency), style = MaterialTheme.typography.displaySmall.tabular)
                }
                if (focus != null) InputChip(
                    selected = true, onClick = { sel = null },
                    label = { Text(focus.title) },
                    trailingIcon = { Icon(Icons.Outlined.Close, "Ver o período todo", Modifier.size(18.dp)) },
                    colors = InputChipDefaults.inputChipColors(
                        selectedContainerColor = Palette.Signal.copy(alpha = 0.3f),
                        selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                        selectedTrailingIconColor = MaterialTheme.colorScheme.onSurface),
                    border = null,
                )
            }
            if (focus == null && buckets.size > 1) Text("Toque num $per de qualquer gráfico para o analisar em todos.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp))
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Metric("Custo por $unit", if (distance > 0 && total > 0) money(total / distance, currency) else "—", Modifier.weight(1f))
                Metric("Percorridos", if (distance > 0) "${intNum(distance)} $unit" else "—", Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Metric("Consumo médio", scopeEco?.let { "${num("%.2f".format(java.util.Locale.ROOT, it))} $ecoUnit" } ?: "—", Modifier.weight(1f))
                Metric("Preço médio por $vol", if (liters > 0) money(fuelCost / liters, currency) else "—", Modifier.weight(1f))
            }
        }
        item {
            ChartCard("Gastos por $per") {
                if (buckets.all { it.total == 0.0 }) NoData() else MonthlyBars(buckets, currency, sel, toggle)
            }
        }
        item {
            ChartCard("Distância por $per") {
                if (distances.all { it == 0.0 }) NoData("São precisas leituras de quilómetros em pelo menos dois momentos.")
                else BarChart(
                    buckets, buckets.indices.map { i -> listOf(distanceColor() to distances[i]) },
                    legend = emptyList(), avgLabel = "Média por $per", sel = sel, onSelect = toggle,
                ) { "${intNum(it.toInt())} $unit" }
            }
        }
        item {
            ChartCard("Consumo por abastecimento") {
                if (ecoPoints.size < 2) NoData("São precisos pelo menos dois abastecimentos com depósito cheio.")
                else EconomyLine(ecoPoints, ecoOf(ecoPoints)!!, ecoUnit, buckets, sel) { d ->
                    sel = buckets.indexOfFirst { !d.isBefore(it.from) && d.isBefore(it.until) }.takeIf { it >= 0 }
                }
            }
        }
        item {
            ChartCard(if (focus == null) "Onde vai o dinheiro" else "Onde foi o dinheiro em ${focus.title.lowercase()}") {
                val byKind = costs.groupBy { it.kind }.mapValues { (_, l) -> l.size to l.sumOf { it.cost } }
                    .entries.sortedByDescending { it.value.second }
                if (byKind.isEmpty()) NoData(if (focus == null) "Sem dados neste período." else "Sem gastos neste $per.") else {
                    SegmentBar(byKind.map { it.key to it.value.second })
                    Spacer(Modifier.height(10.dp))
                    byKind.forEach { (k, v) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(k.color()))
                            Spacer(Modifier.width(10.dp))
                            Text(k.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text("${(v.second / total * 100).toInt()}%", style = MaterialTheme.typography.bodySmall.tabular,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(money(v.second, currency), style = MaterialTheme.typography.titleSmall.tabular,
                                textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 96.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Distância percorrida num intervalo: última leitura até ao fim do intervalo menos a última leitura
 * antes dele. Sem leitura anterior, usa a primeira leitura dentro do intervalo.
 */
private fun distanceIn(b: Bucket, readings: List<Pair<LocalDate, Int>>): Double {
    val end = readings.filter { it.first.isBefore(b.until) }.maxOfOrNull { it.second } ?: return 0.0
    val before = readings.filter { it.first.isBefore(b.from) }.maxOfOrNull { it.second }
        ?: readings.filter { !it.first.isBefore(b.from) && it.first.isBefore(b.until) }.minOfOrNull { it.second }
        ?: return 0.0
    return (end - before).coerceAtLeast(0).toDouble()
}

@Composable
private fun distanceColor() = if (LocalDark.current) androidx.compose.ui.graphics.Color(0xFF8FB0F2) else Palette.EuBlue

private fun buildBuckets(costs: List<Record>, start: LocalDate?, today: LocalDate): List<Bucket> {
    val first = start ?: today
    val months = java.time.temporal.ChronoUnit.MONTHS.between(YearMonth.from(first), YearMonth.from(today)).toInt() + 1
    val monthFmt = DateTimeFormatter.ofPattern("MMM")
    val titleFmt = DateTimeFormatter.ofPattern("LLLL yyyy")
    return if (months <= 24) {
        (0 until months).map { i ->
            val ym = YearMonth.from(first).plusMonths(i.toLong())
            val parts = costs.filter { r -> r.localDate()?.let { YearMonth.from(it) == ym } == true }
                .groupBy { it.kind }.mapValues { (_, l) -> l.sumOf { it.cost } }
            Bucket(ym.atDay(1).format(monthFmt).trimEnd('.').take(3),
                ym.atDay(1).format(titleFmt).replaceFirstChar { it.uppercase() }, parts,
                ym.atDay(1), ym.plusMonths(1).atDay(1))
        }
    } else {
        (first.year..today.year).map { y ->
            val parts = costs.filter { it.localDate()?.year == y }.groupBy { it.kind }.mapValues { (_, l) -> l.sumOf { it.cost } }
            Bucket(y.toString(), y.toString(), parts, LocalDate.of(y, 1, 1), LocalDate.of(y + 1, 1, 1))
        }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(14.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.titleLarge.tabular, maxLines = 1)
    }
}

@Composable
private fun ChartCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun NoData(text: String = "Sem dados neste período.") =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 24.dp))

/** Escala "redonda" para o eixo: 1, 2, 2.5, 5 × 10^n */
private fun niceMax(v: Double): Double {
    if (v <= 0) return 1.0
    val exp = 10.0.pow(kotlin.math.floor(log10(v)))
    val f = v / exp
    val n = listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it >= f }
    return n * exp
}

private fun compact(v: Double): String = when {
    v >= 10_000 -> "${(v / 1000).toInt()}k"
    v >= 1000 -> "%.1fk".format(v / 1000).replace(".0k", "k")
    else -> v.toInt().toString()
}

// ---------- Barras empilhadas por mês ----------

@Composable
private fun MonthlyBars(buckets: List<Bucket>, currency: String, sel: Int?, onSelect: (Int?) -> Unit) {
    val kinds = RecordKind.entries.filter { k -> buckets.any { (it.parts[k] ?: 0.0) > 0 } }
    BarChart(
        buckets,
        buckets.map { b -> kinds.mapNotNull { k -> b.parts[k]?.takeIf { it > 0 }?.let { k.color() to it } } },
        legend = if (kinds.size > 1) kinds.map { it.color() to it.label } else emptyList(),
        avgLabel = "Média por ${if (buckets.first().short.length == 4) "ano" else "mês"}",
        sel = sel, onSelect = onSelect,
    ) { money(it, currency) }
}

/**
 * Barras (empilhadas quando há várias séries) por mês ou ano. Tocar numa barra mostra o seu valor
 * e a decomposição; sem seleção mostra a média.
 */
@Composable
private fun BarChart(
    buckets: List<Bucket>,
    stacks: List<List<Pair<androidx.compose.ui.graphics.Color, Double>>>,
    legend: List<Pair<androidx.compose.ui.graphics.Color, String>>,
    avgLabel: String,
    sel: Int?,
    onSelect: (Int?) -> Unit,
    format: (Double) -> String,
) {
    val measurer = rememberTextMeasurer()
    val axisStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val totals = stacks.map { s -> s.sumOf { it.second } }
    val ink = MaterialTheme.colorScheme.onSurface
    val band = if (LocalDark.current) androidx.compose.ui.graphics.Color.White.copy(alpha = 0.06f)
        else Palette.Signal.copy(alpha = 0.16f)
    val maxV = niceMax(totals.maxOrNull() ?: 0.0)

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Text(sel?.let { buckets[it].title } ?: avgLabel,
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(format(sel?.let { totals[it] } ?: (totals.sum() / buckets.size)), style = MaterialTheme.typography.titleMedium.tabular)
    }
    if (sel != null && stacks[sel].size > 1) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            stacks[sel].forEach { (c, v) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(c))
                    Spacer(Modifier.width(4.dp))
                    Text(format(v), style = MaterialTheme.typography.bodySmall.tabular)
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Canvas(
        Modifier.fillMaxWidth().height(180.dp)
            .semantics { contentDescription = buckets.indices.joinToString("; ") { "${buckets[it].title}: ${format(totals[it])}" } }
            .pointerInput(buckets, onSelect) {
                detectTapGestures { p ->
                    val left = 36.dp.toPx()
                    val slot = (size.width - left) / buckets.size
                    val i = ((p.x - left) / slot).toInt()
                    onSelect(i.takeIf { it in buckets.indices })
                }
            },
    ) {
        val left = 36.dp.toPx()
        val bottom = size.height - 20.dp.toPx()
        val top = 12.dp.toPx()
        val plotH = bottom - top
        // Grelha discreta: 0, metade, máximo
        listOf(0.0, maxV / 2, maxV).forEach { v ->
            val y = bottom - (v / maxV * plotH).toFloat()
            drawLine(grid, Offset(left, y), Offset(size.width, y), strokeWidth = if (v == 0.0) 1.5f else 1f,
                pathEffect = if (v == 0.0) null else PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            val t = measurer.measure(compact(v), axisStyle)
            drawText(t, topLeft = Offset(0f, y - t.size.height / 2))
        }
        val slot = (size.width - left) / buckets.size
        val barW = (slot * 0.58f).coerceAtMost(28.dp.toPx())
        val gap = 2.dp.toPx()
        val r = 4.dp.toPx()
        val step = if (buckets.size > 14) 2 else 1
        // Faixa de fundo no mês em análise
        sel?.let { drawRect(band, Offset(left + slot * it, top - 6.dp.toPx()), Size(slot, bottom - top + 6.dp.toPx())) }
        buckets.forEachIndexed { i, b ->
            val x = left + slot * i + (slot - barW) / 2
            val alpha = if (sel == null || sel == i) 1f else 0.35f
            var yTop = bottom
            val segs = stacks[i].filter { it.second > 0 }
            segs.forEachIndexed { si, (c, v) ->
                val h = (v / maxV * plotH).toFloat()
                val y0 = yTop - h
                val isTop = si == segs.lastIndex
                drawSegment(c.copy(alpha = alpha), Rect(x, y0, x + barW, yTop), if (isTop) r else 0f)
                yTop = y0
                if (!isTop) drawLine(surface, Offset(x, y0), Offset(x + barW, y0), strokeWidth = gap)
            }
            if (i % step == 0 || i == buckets.lastIndex || i == sel) {
                val t = measurer.measure(b.short, if (i == sel) axisStyle.copy(color = ink, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) else axisStyle)
                drawText(t, topLeft = Offset(left + slot * i + (slot - t.size.width) / 2, bottom + 4.dp.toPx()))
            }
        }
    }
    if (legend.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        FlowRowLegend(legend)
    }
}

private fun DrawScope.drawSegment(color: androidx.compose.ui.graphics.Color, rect: Rect, radius: Float) {
    if (radius == 0f) { drawRect(color, rect.topLeft, rect.size); return }
    val p = Path().apply {
        addRoundRect(RoundRect(rect, topLeft = CornerRadius(radius), topRight = CornerRadius(radius)))
    }
    drawPath(p, color)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowLegend(items: List<Pair<androidx.compose.ui.graphics.Color, String>>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { (c, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(c))
                Spacer(Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// ---------- Linha de consumo ----------

@Composable
private fun EconomyLine(
    points: List<Record>, avg: Double, unitLabel: String,
    buckets: List<Bucket>, focusIdx: Int?, onPickDate: (LocalDate) -> Unit,
) {
    var sel by remember(points) { mutableStateOf<Int?>(null) }
    val focus = focusIdx?.let { buckets.getOrNull(it) }
    LaunchedEffect(focusIdx) {
        // Ponto escolhido fora do mês em análise deixa de fazer sentido
        val d = sel?.let { points[it].localDate() }
        if (focus == null || d == null || d.isBefore(focus.from) || !d.isBefore(focus.until)) sel = null
    }
    val inFocus = points.indices.filter { i ->
        focus != null && points[i].localDate()?.let { !it.isBefore(focus.from) && it.isBefore(focus.until) } == true
    }
    val measurer = rememberTextMeasurer()
    val axisStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val band = if (LocalDark.current) androidx.compose.ui.graphics.Color.White.copy(alpha = 0.06f)
        else Palette.Signal.copy(alpha = 0.16f)
    val values = points.map { it.fuelEconomy.toDouble() }
    val lo = values.min(); val hi = values.max()
    val pad = ((hi - lo).takeIf { it > 0 } ?: 1.0) * 0.2
    val yMin = (lo - pad).coerceAtLeast(0.0); val yMax = hi + pad
    val c = RecordKind.FUEL.color()
    fun fmt(v: Double) = "${num("%.2f".format(java.util.Locale.ROOT, v))} $unitLabel"

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        val p = sel?.let { points[it] }
        val (label, value) = when {
            p != null -> prettyDate(p.date) to fmt(p.fuelEconomy.toDouble())
            focus != null && inFocus.isNotEmpty() -> "Média em ${focus.title.lowercase()}" to fmt(inFocus.map { values[it] }.average())
            focus != null -> "Sem abastecimentos em ${focus.title.lowercase()}" to "—"
            else -> "Média" to fmt(avg)
        }
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleMedium.tabular)
    }
    Spacer(Modifier.height(12.dp))
    Canvas(
        Modifier.fillMaxWidth().height(160.dp)
            .semantics { contentDescription = "Consumo médio ${fmt(avg)}" }
            .pointerInput(points, onPickDate) {
                detectTapGestures { tp ->
                    val left = 36.dp.toPx(); val right = 8.dp.toPx()
                    val stepX = (size.width - left - right) / (points.size - 1)
                    val i = ((tp.x - left) / stepX).let { kotlin.math.round(it).toInt() }.coerceIn(0, points.lastIndex)
                    if (i == sel) sel = null else {
                        sel = i
                        points[i].localDate()?.let(onPickDate) // destaca o mês deste abastecimento em todos os gráficos
                    }
                }
            },
    ) {
        val left = 36.dp.toPx(); val right = 8.dp.toPx()
        val top = 12.dp.toPx(); val bottom = size.height - 20.dp.toPx()
        fun y(v: Double) = bottom - ((v - yMin) / (yMax - yMin) * (bottom - top)).toFloat()
        val stepX = (size.width - left - right) / (points.size - 1)
        fun x(i: Int) = left + stepX * i
        // Faixa do mês em análise
        if (inFocus.isNotEmpty()) {
            val x0 = (x(inFocus.first()) - stepX / 2).coerceAtLeast(left)
            val x1 = (x(inFocus.last()) + stepX / 2).coerceAtMost(size.width)
            drawRect(band, Offset(x0, top - 6.dp.toPx()), Size(x1 - x0, bottom - top + 6.dp.toPx()))
        }
        listOf(yMin, (yMin + yMax) / 2, yMax).forEach { v ->
            drawLine(grid, Offset(left, y(v)), Offset(size.width, y(v)), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            val t = measurer.measure("%.1f".format(v), axisStyle)
            drawText(t, topLeft = Offset(0f, y(v) - t.size.height / 2))
        }
        drawLine(ink, Offset(left, y(avg)), Offset(size.width, y(avg)), 1.5f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        // Linha: esbatida fora do mês em análise, cheia dentro dele
        val dim = focus != null
        val path = Path().apply { values.forEachIndexed { i, v -> if (i == 0) moveTo(x(i), y(v)) else lineTo(x(i), y(v)) } }
        drawPath(path, c.copy(alpha = if (dim) 0.3f else 1f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        if (inFocus.isNotEmpty()) {
            val a = (inFocus.first() - 1).coerceAtLeast(0); val b = (inFocus.last() + 1).coerceAtMost(points.lastIndex)
            val seg = Path().apply { (a..b).forEach { i -> if (i == a) moveTo(x(i), y(values[i])) else lineTo(x(i), y(values[i])) } }
            drawPath(seg, c, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        }
        val showAll = points.size <= 24 && !dim
        values.forEachIndexed { i, v ->
            if (showAll || i == sel || i in inFocus) {
                val big = i == sel
                drawCircle(surface, radius = (if (big) 7 else 5).dp.toPx(), center = Offset(x(i), y(v)))
                drawCircle(c, radius = (if (big) 5f else 3.5f).dp.toPx(), center = Offset(x(i), y(v)))
            }
        }
        sel?.let { drawLine(ink.copy(alpha = 0.5f), Offset(x(it), top), Offset(x(it), bottom), 1f) }
        val fmtD = DateTimeFormatter.ofPattern("MMM yy")
        listOf(0, points.lastIndex).forEach { i ->
            val label = points[i].localDate()?.format(fmtD) ?: ""
            val t = measurer.measure(label, axisStyle)
            val tx = if (i == 0) left else size.width - right - t.size.width
            drawText(t, topLeft = Offset(tx, bottom + 4.dp.toPx()))
        }
    }
}

@Composable
private fun SegmentBar(parts: List<Pair<RecordKind, Double>>) {
    val total = parts.sumOf { it.second }
    Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        parts.forEach { (k, v) ->
            Box(Modifier.weight((v / total).toFloat().coerceAtLeast(0.01f)).fillMaxHeight().background(k.color()))
        }
    }
}
