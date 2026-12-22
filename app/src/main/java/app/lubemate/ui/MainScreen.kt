package app.lubemate.ui

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lubemate.AppViewModel
import app.lubemate.BuildConfig
import app.lubemate.MainTab
import app.lubemate.Screen
import app.lubemate.data.Record
import app.lubemate.data.RecordKind
import app.lubemate.data.Reminder
import app.lubemate.data.VehicleSummary
import app.lubemate.data.PendingOp
import androidx.compose.ui.focus.focusRequester

@Composable
fun MainScreen(vm: AppViewModel) {
    val id = vm.currentVehicleId
    LaunchedEffect(id) { if (id != null) vm.loadAll(id) }
    val snack = remember { SnackbarHostState() }
    ErrorSnack(vm, snack)
    LaunchedEffect(vm.info) { vm.info?.let { snack.showSnackbar(it); vm.info = null } }
    val s = vm.current
    MainContent(
        tab = vm.tab, onTab = { vm.tab = it },
        vehicles = vm.vehicles, current = s,
        images = vm.images,
        records = id?.let { vm.recordsFor(it) } ?: emptyMap(),
        reminders = id?.let { vm.reminders[it] },
        currency = vm.currency, useMpg = vm.useMpg,
        loading = vm.loadingDetail || vm.loadingVehicles,
        serverUrl = vm.config?.normalizedUrl ?: "",
        snack = snack,
        onRefresh = vm::refreshAll,
        onSelectVehicle = vm::selectVehicle,
        onAdd = { k -> id?.let { vm.navigate(Screen.EditRecord(it, k, null)) } },
        onOpen = { r -> id?.let { vm.navigate(Screen.EditRecord(it, r.kind, r)) } },
        onAddReminder = { id?.let { vm.navigate(Screen.EditReminder(it, null)) } },
        draftKinds = id?.let { vid ->
            val set = mutableSetOf<RecordKind?>()
            RecordKind.entries.filterTo(set) { vm.drafts.containsKey(app.lubemate.data.Drafts.recordKey(vid, it, null)) }
            if (vm.drafts.containsKey(app.lubemate.data.Drafts.reminderKey(vid, null))) set.add(null)
            set
        } ?: emptySet(),
        onOpenReminder = { r -> id?.let { vm.navigate(Screen.EditReminder(it, r)) } },
        header = vm.header,
        hideAutoOdometer = vm.hideAutoOdometer, onHideAuto = vm::setHideAuto,
        offline = vm.offline, cachedAt = vm.cachedAt,
        pending = vm.pending.filter { it.vehicleId == id }, syncing = vm.syncing,
        onSync = vm::syncNow, onDiscardPending = vm::discardPending, onRetryPending = vm::retryPending,
        notify = vm.notifyReminders, onNotify = vm::setNotify,
        proxyLabel = vm.config?.proxy?.label() ?: "", onConnection = { vm.navigate(Screen.Connection) },
        logging = vm.loggingEnabled, onLogging = vm::setLogging,
        onUnits = vm::setUnits, onCurrency = vm::setCurrencySymbol, onLogout = vm::logout,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainContent(
    tab: MainTab,
    onTab: (MainTab) -> Unit,
    vehicles: List<VehicleSummary>,
    current: VehicleSummary?,
    images: Map<String, Bitmap?>,
    records: Map<RecordKind, List<Record>>,
    reminders: List<Reminder>?,
    currency: String,
    useMpg: Boolean,
    loading: Boolean,
    serverUrl: String = "",
    snack: SnackbarHostState = remember { SnackbarHostState() },
    animateOdometer: Boolean = true,
    startCollapsed: Boolean = false,
    onRefresh: () -> Unit = {},
    onSelectVehicle: (Int) -> Unit = {},
    onAdd: (RecordKind) -> Unit = {},
    onOpen: (Record) -> Unit = {},
    onAddReminder: () -> Unit = {},
    draftKinds: Set<RecordKind?> = emptySet(),
    onOpenReminder: (Reminder) -> Unit = {},
    header: CollapseState = remember { CollapseState(if (startCollapsed) 100_000f else 0f) },
    hideAutoOdometer: Boolean = true,
    onHideAuto: (Boolean) -> Unit = {},
    offline: Boolean = false,
    cachedAt: Long? = null,
    pending: List<PendingOp> = emptyList(),
    syncing: Boolean = false,
    onSync: () -> Unit = {},
    onDiscardPending: (PendingOp) -> Unit = {},
    onRetryPending: (PendingOp) -> Unit = {},
    notify: Boolean = true,
    proxyLabel: String = "",
    onConnection: () -> Unit = {},
    logging: Boolean = true,
    onLogging: (Boolean) -> Unit = {},
    onNotify: (Boolean) -> Unit = {},
    onUnits: (Boolean) -> Unit = {},
    onCurrency: (String) -> Unit = {},
    onLogout: () -> Unit = {},
) {
    LightStatusIcons()
    val tabs = rememberSaveableStateHolder()
    var showAdd by remember { mutableStateOf(false) }
    var showVehicles by remember { mutableStateOf(false) }
    val unit = if (current?.vehicle?.useHours == true) "h" else "km"
    val alerts = reminders?.count { it.urgency == "PastDue" || it.urgency == "VeryUrgent" }
        ?: ((current?.pastDue ?: 0) + (current?.veryUrgent ?: 0))

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = { BottomNav(tab, alerts, onTab, onAdd = { if (current != null) showAdd = true }) },
    ) { pad ->
        PullToRefreshBox(loading, onRefresh, Modifier.padding(pad).fillMaxSize()) {
            Column(Modifier.fillMaxSize().nestedScroll(header.connection)) {
                CollapsingHero(
                    current, current?.let { images[it.vehicle.imageLocation] }, animateOdometer, header,
                    canSwitch = vehicles.size > 1, onSwitch = { showVehicles = true },
                )
                if (offline) OfflineBanner(cachedAt, onRefresh)
                when {
                    current == null && vehicles.isEmpty() && !loading -> EmptyState(
                        "Ainda não há veículos",
                        "Adicione um veículo no LubeLogger e puxe esta página para baixo.",
                        Icons.Outlined.DirectionsCar,
                    )
                    // Cada separador guarda a sua posição de scroll ao trocar de separador ou abrir um registo.
                    else -> tabs.SaveableStateProvider(tab.name) {
                        when (tab) {
                            MainTab.HISTORY -> HistoryTab(records, currency, unit, useMpg, hideAutoOdometer, onOpen,
                                pending, syncing, onSync, onDiscardPending, onRetryPending)
                            MainTab.REPORTS -> ReportsTab(records, currency, useMpg, unit)
                            MainTab.REMINDERS -> RemindersTab(reminders, unit, onOpenReminder)
                            MainTab.MORE -> MoreTab(vehicles, current, images, useMpg, currency, serverUrl,
                                hideAutoOdometer, onHideAuto, notify, onNotify,
                                proxyLabel, onConnection, logging, onLogging, onSelectVehicle, onUnits, onCurrency, onLogout)
                        }
                    }
                }
            }
        }
    }

    if (showAdd) AddSheet(draftKinds, onDismiss = { showAdd = false }) { k ->
        showAdd = false
        if (k == null) onAddReminder() else onAdd(k)
    }
    if (showVehicles) VehicleSheet(vehicles, current?.vehicle?.id, images, onDismiss = { showVehicles = false }) {
        showVehicles = false; onSelectVehicle(it)
    }
}

// ---------- Barra de navegação com botão central ----------

@Composable
fun BottomNav(tab: MainTab, alerts: Int, onTab: (MainTab) -> Unit, onAdd: () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 12.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.navigationBarsPadding().height(62.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NavItem(Icons.AutoMirrored.Outlined.FormatListBulleted, "Histórico", tab == MainTab.HISTORY) { onTab(MainTab.HISTORY) }
                NavItem(Icons.AutoMirrored.Outlined.ShowChart, "Relatórios", tab == MainTab.REPORTS) { onTab(MainTab.REPORTS) }
                Spacer(Modifier.weight(1f))
                NavItem(Icons.Outlined.Alarm, "Lembretes", tab == MainTab.REMINDERS, badge = alerts) { onTab(MainTab.REMINDERS) }
                NavItem(Icons.Outlined.MoreHoriz, "Mais", tab == MainTab.MORE) { onTab(MainTab.MORE) }
            }
        }
        // Botão "+" saliente, a cavalo no limite da barra
        Box(
            Modifier.align(Alignment.TopCenter).offset(y = (-16).dp).size(54.dp)
                .shadow(8.dp, CircleShape).clip(CircleShape).background(Palette.Signal)
                .clickable(onClickLabel = "Adicionar registo", onClick = onAdd),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.Add, "Adicionar registo", tint = Palette.Ink, modifier = Modifier.size(28.dp)) }
    }
}

@Composable
private fun RowScope.NavItem(icon: ImageVector, label: String, selected: Boolean, badge: Int = 0, onClick: () -> Unit) {
    val dark = LocalDark.current
    val fg = when {
        selected && dark -> Palette.Signal
        selected -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        Modifier.weight(1f).fillMaxHeight()
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box {
            Box(
                Modifier.width(52.dp).height(28.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (selected) Palette.Signal.copy(alpha = if (dark) 0.18f else 0.32f) else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = fg, modifier = Modifier.size(22.dp)) }
            if (badge > 0) Text(
                "$badge", color = Color.White, style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.TopEnd).offset(x = (-6).dp, y = (-2).dp)
                    .defaultMinSize(minWidth = 18.dp).clip(RoundedCornerShape(50)).background(Palette.PastDue)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1,
            fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else null)
    }
}

// ---------- Folha "Adicionar" ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddSheet(drafts: Set<RecordKind?>, onDismiss: () -> Unit, onPick: (RecordKind?) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        AddGrid(drafts, onPick)
    }
}

/** Opções do botão "+": os seis tipos de registo e, por fim, um lembrete (null). */
@Composable
fun AddGrid(drafts: Set<RecordKind?> = emptySet(), onPick: (RecordKind?) -> Unit) {
    val options: List<RecordKind?> = RecordKind.entries + listOf(null)
    Column(Modifier.background(MaterialTheme.colorScheme.surfaceContainer)
        .padding(start = 16.dp, end = 16.dp, bottom = 24.dp).navigationBarsPadding()) {
        Text("Adicionar", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 4.dp))
        Spacer(Modifier.height(12.dp))
        options.chunked(4).forEach { row ->
            Row {
                row.forEach { k ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { onPick(k) }.padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box {
                            Box(Modifier.size(52.dp).clip(CircleShape).background(k?.color() ?: Palette.Asphalt),
                                contentAlignment = Alignment.Center) {
                                Icon(k?.icon() ?: Icons.Outlined.Alarm, null, tint = Color.White, modifier = Modifier.size(26.dp))
                            }
                            // Há um rascunho por terminar deste tipo
                            if (k in drafts) Box(
                                Modifier.align(Alignment.TopEnd).size(20.dp).clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainer).padding(2.dp)
                                    .clip(CircleShape).background(Palette.Signal),
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Outlined.EditNote, "Rascunho", tint = Palette.Ink, modifier = Modifier.size(12.dp)) }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(k?.let(::kindName) ?: "Lembrete", style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center, maxLines = 1)
                        if (k in drafts) Text("Rascunho", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ---------- Trocar de veículo ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VehicleSheet(
    vehicles: List<VehicleSummary>, selected: Int?, images: Map<String, Bitmap?>,
    onDismiss: () -> Unit, onPick: (Int) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(bottom = 24.dp).navigationBarsPadding()) {
            Text("Veículos", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(8.dp))
            vehicles.forEach { VehicleRow(it, it.vehicle.id == selected, images[it.vehicle.imageLocation]) { onPick(it.vehicle.id) } }
        }
    }
}

@Composable
private fun VehicleRow(s: VehicleSummary, selected: Boolean, bmp: Bitmap?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VehiclePhoto(bmp, s.vehicle.make, Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(s.vehicle.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (s.vehicle.soldDate.isNotBlank()) "Vendido em ${prettyDate(s.vehicle.soldDate)}"
                else "${intNum(s.lastOdometer)} ${if (s.vehicle.useHours) "h" else "km"}",
                style = MaterialTheme.typography.bodySmall.tabular, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LicensePlate(s.vehicle.licensePlate, small = true)
        Spacer(Modifier.width(8.dp))
        Icon(
            if (selected) Icons.Outlined.CheckCircle else Icons.Outlined.Circle, null,
            tint = if (selected) Palette.Calm else MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

// ---------- Histórico ----------

@Composable
private fun HistoryTab(
    records: Map<RecordKind, List<Record>>, currency: String, unit: String, useMpg: Boolean, hideAuto: Boolean,
    onOpen: (Record) -> Unit,
    pending: List<PendingOp>, syncing: Boolean, onSync: () -> Unit,
    onDiscardPending: (PendingOp) -> Unit, onRetryPending: (PendingOp) -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val kind = filter?.let { RecordKind.valueOf(it) }
    val all = remember(records, kind, hideAuto) {
        // Em "Todos", as leituras automáticas duplicam o registo que as originou: ocultam-se se a opção estiver ligada.
        // No filtro "Odómetro" aparecem sempre todas as leituras.
        (if (kind == null) records.values.flatten().filterNot { hideAuto && it.isAutoOdometer } else records[kind].orEmpty())
            .sortedWith(compareByDescending<Record> { it.date }.thenByDescending { it.odometer.toIntOrNull() ?: 0 })
    }
    val shown = remember(all, query, currency) { searchRecords(all, query, currency) }
    Column {
        if (searching) {
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            OutlinedTextField(
                query, { query = it }, singleLine = true,
                placeholder = { Text("Pesquisar descrição, notas, etiquetas, valor…") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = {
                    IconButton({ query = ""; searching = false }) { Icon(Icons.Outlined.Close, "Fechar pesquisa") }
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp).focusRequester(focus),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!searching) IconButton({ searching = true }, Modifier.padding(start = 8.dp)) {
                Icon(Icons.Outlined.Search, "Pesquisar no histórico")
            }
            Box(Modifier.weight(1f)) { KindFilter(kind) { filter = it?.name } }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
            if (pending.isNotEmpty() && query.isBlank()) pendingSection(pending, syncing, currency, onSync, onDiscardPending, onRetryPending)
            if (query.isNotBlank()) item {
                Text(
                    if (shown.isEmpty()) "Nada encontrado para \"${query.trim()}\"." else plural(shown.size, "resultado", "resultados"),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
            if (all.isEmpty() && records.isNotEmpty()) item {
                EmptyState(
                    if (kind == null) "Ainda sem registos" else "Sem registos de ${kind.label.lowercase()}",
                    "Toque em + para adicionar o primeiro.", kind?.icon() ?: Icons.Outlined.Inbox,
                )
            }
            timeline(shown, currency, unit, useMpg, onOpen)
        }
    }
}

/** Pesquisa sem distinguir maiúsculas nem acentos; todas as palavras têm de aparecer. */
fun searchRecords(list: List<Record>, query: String, currency: String): List<Record> {
    val words = normalize(query).split(Regex("\\s+")).filter { it.isNotBlank() }
    if (words.isEmpty()) return list
    return list.filter { r ->
        val hay = normalize(listOf(
            kindName(r.kind), r.kind.label, r.description, r.notes, r.tags, prettyDate(r.date), monthTitle(r.date),
            money(r.cost, currency), editNum(r.cost), r.odometer, num(r.odometer), r.fuelConsumed, num(r.fuelConsumed),
            r.extraFields.joinToString(" ") { it.value },
        ).joinToString(" "))
        words.all { hay.contains(it) }
    }
}

private fun normalize(s: String) =
    java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase()

private fun androidx.compose.foundation.lazy.LazyListScope.pendingSection(
    pending: List<PendingOp>, syncing: Boolean, currency: String,
    onSync: () -> Unit, onDiscard: (PendingOp) -> Unit, onRetry: (PendingOp) -> Unit,
) {
    item(key = "pending-h") {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CloudUpload, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Por enviar", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (syncing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else TextButton(onSync) { Text("Enviar agora") }
        }
    }
    items(pending, key = { "p${it.id}" }) { op ->
        var confirm by remember { mutableStateOf(false) }
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            op.kind?.let { KindBadge(it, 36.dp) } ?: Box(Modifier.size(36.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Alarm, null, Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(op.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = listOfNotNull(
                    op.date.takeIf { it.isNotBlank() }?.let(::prettyDate),
                    op.amount.takeIf { it > 0 }?.let { money(it, currency) },
                    op.added.size.takeIf { it > 0 }?.let { plural(it, "foto", "fotos") },
                ).joinToString("   ")
                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall.tabular,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                op.error?.let { Text("Recusado pelo servidor: $it", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error) }
            }
            if (op.error != null) IconButton({ onRetry(op) }) { Icon(Icons.Outlined.Refresh, "Tentar de novo") }
            IconButton({ confirm = true }) { Icon(Icons.Outlined.DeleteOutline, "Descartar") }
        }
        if (confirm) AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Descartar este registo?") },
            text = { Text("Ainda não foi enviado para o servidor. Se o descartar, perde-o, incluindo as fotos.") },
            confirmButton = { TextButton({ confirm = false; onDiscard(op) }) { Text("Descartar", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ confirm = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun OfflineBanner(cachedAt: Long?, onRetry: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = 20.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.CloudOff, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(10.dp))
        val whenTxt = cachedAt?.let {
            java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(it))
        }
        Text(
            if (whenTxt != null) "Sem ligação. Dados de $whenTxt." else "Sem ligação ao servidor.",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
        )
        TextButton(onRetry) { Text("Tentar") }
    }
}

// ---------- Lembretes ----------

@Composable
private fun RemindersTab(reminders: List<Reminder>?, unit: String, onOpen: (Reminder) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 48.dp)) {
        when {
            reminders == null -> {}
            reminders.isEmpty() -> item {
                EmptyState("Sem lembretes", "Toque em + e escolha Lembrete para criar, por exemplo, a próxima inspeção.",
                    Icons.Outlined.Alarm)
            }
            else -> {
                val groups = listOf(
                    "Precisam de atenção" to reminders.filter { it.urgency == "PastDue" || it.urgency == "VeryUrgent" },
                    "Em breve" to reminders.filter { it.urgency == "Urgent" },
                    "Em dia" to reminders.filter { it.urgency !in setOf("PastDue", "VeryUrgent", "Urgent") },
                )
                groups.filter { it.second.isNotEmpty() }.forEach { (title, list) ->
                    item(key = title) {
                        Text(title, style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp))
                    }
                    items(list, key = { "r${it.id}" }) { ReminderRow(it, unit) { onOpen(it) } }
                }
            }
        }
    }
}

// ---------- Mais ----------

@Composable
private fun MoreTab(
    vehicles: List<VehicleSummary>, current: VehicleSummary?, images: Map<String, Bitmap?>,
    useMpg: Boolean, currency: String, serverUrl: String,
    hideAuto: Boolean, onHideAuto: (Boolean) -> Unit,
    notify: Boolean, onNotify: (Boolean) -> Unit,
    proxyLabel: String, onConnection: () -> Unit, logging: Boolean, onLogging: (Boolean) -> Unit,
    onSelectVehicle: (Int) -> Unit, onUnits: (Boolean) -> Unit, onCurrency: (String) -> Unit, onLogout: () -> Unit,
) {
    val ctx = LocalContext.current
    var confirmLogout by remember { mutableStateOf(false) }
    var cur by remember(currency) { mutableStateOf(currency) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item { SectionTitle("Veículos") }
        items(vehicles, key = { "v${it.vehicle.id}" }) {
            VehicleRow(it, it.vehicle.id == current?.vehicle?.id, images[it.vehicle.imageLocation]) { onSelectVehicle(it.vehicle.id) }
        }
        item { SectionTitle("Preferências") }
        item {
            SettingRow(Icons.Outlined.Straighten, "Unidades imperiais", "Galões e MPG em vez de litros e L/100 km",
                onClick = { onUnits(!useMpg) }) { Switch(useMpg, onUnits) }
        }
        item {
            SettingRow(Icons.Outlined.NotificationsActive, "Avisos de lembretes",
                "Notificação quando um lembrete fica urgente ou em atraso",
                onClick = { onNotify(!notify) }) { Switch(notify, onNotify) }
        }
        item {
            SettingRow(Icons.Outlined.VisibilityOff, "Ocultar leituras automáticas",
                "No histórico, esconde os quilómetros criados a partir de outro registo",
                onClick = { onHideAuto(!hideAuto) }) { Switch(hideAuto, onHideAuto) }
        }
        item {
            SettingRow(Icons.Outlined.Payments, "Moeda", "Símbolo mostrado nos valores") {
                OutlinedTextField(
                    cur, { cur = it.take(4); onCurrency(cur) }, singleLine = true, shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.width(76.dp), textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.Center),
                )
            }
        }
        item { SectionTitle("Servidor") }
        item {
            // Endereço e autenticação do proxy; o ícone abre o LubeLogger no navegador
            SettingRow(Icons.Outlined.Dns, "Ligação ao servidor", listOf(serverUrl.ifBlank { "—" }, proxyLabel)
                .filter { it.isNotBlank() }.joinToString("\n"), onClick = onConnection) {
                IconButton({ runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(serverUrl))) } }) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Abrir no navegador", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item { SectionTitle("Registo de diagnóstico") }
        item { LogSection(logging, onLogging) }
        item {
            SettingRow(Icons.AutoMirrored.Outlined.Logout, "Terminar sessão", "Apaga as credenciais deste telemóvel",
                tint = MaterialTheme.colorScheme.error, onClick = { confirmLogout = true })
        }
        item {
            Text(
                "LubeMate ${BuildConfig.VERSION_NAME}. Cliente não oficial para LubeLogger.\n" +
                    "Ícone do LubeLogger © 2024 Hargata Softworks, usado ao abrigo da licença MIT.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(24.dp),
            )
        }
    }
    if (confirmLogout) AlertDialog(
        onDismissRequest = { confirmLogout = false },
        title = { Text("Terminar sessão?") },
        text = { Text("As credenciais guardadas neste telemóvel serão apagadas.") },
        confirmButton = { TextButton({ confirmLogout = false; onLogout() }) { Text("Terminar sessão") } },
        dismissButton = { TextButton({ confirmLogout = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun SectionTitle(t: String) = Text(
    t, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp),
)

@Composable
private fun SettingRow(
    icon: ImageVector, title: String, subtitle: String, tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = tint)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

/** Registo de diagnóstico: interruptor, partilhar, guardar em Transferências e limpar. */
@Composable
private fun LogSection(enabled: Boolean, onEnabled: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val size = remember(version, enabled) { app.lubemate.util.AppLog.sizeBytes() }
    val sizeTxt = when {
        size == 0L -> "Ainda não há nada guardado"
        size < 1024 * 1024 -> "${(size + 1023) / 1024} KB"
        else -> "%.1f MB".format(size / 1048576.0)
    }
    Column {
        SettingRow(Icons.Outlined.BugReport, "Guardar registo de diagnóstico",
            "Ajuda a perceber problemas. Máximo 2 MB, sem chaves, segredos nem endereços; só sai do telemóvel se o partilhar.",
            onClick = { onEnabled(!enabled) }) { Switch(enabled, onEnabled) }
        SettingRow(Icons.Outlined.Share, "Partilhar registo", sizeTxt, onClick = {
            app.lubemate.util.AppLog.exportFile()?.let { f ->
                val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"; putExtra(Intent.EXTRA_STREAM, uri); putExtra(Intent.EXTRA_SUBJECT, "Registo LubeMate")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                ctx.startActivity(Intent.createChooser(send, "Partilhar registo"))
            }
        })
        SettingRow(Icons.Outlined.Download, "Guardar no telemóvel", "Em Transferências/LubeMate", onClick = {
            val saved = app.lubemate.util.AppLog.saveToDownloads(ctx)
            android.widget.Toast.makeText(ctx, if (saved != null) "Guardado em Transferências/LubeMate/$saved" else "Não há registo para guardar",
                android.widget.Toast.LENGTH_LONG).show()
        })
        SettingRow(Icons.Outlined.DeleteSweep, "Limpar registo", "Apaga o registo guardado", onClick = {
            app.lubemate.util.AppLog.clear(); version++
        })
    }
}
