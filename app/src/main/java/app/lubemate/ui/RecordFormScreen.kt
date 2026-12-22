package app.lubemate.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.lubemate.AppViewModel
import androidx.activity.compose.BackHandler
import app.lubemate.data.Attachment
import app.lubemate.data.Drafts
import app.lubemate.data.ExtraFieldDef
import app.lubemate.data.ExtraFieldType
import app.lubemate.data.ExtraFieldValue
import org.json.JSONArray
import org.json.JSONObject
import app.lubemate.data.Record
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import app.lubemate.data.RecordKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun RecordFormScreen(vm: AppViewModel, vehicleId: Int, kind: RecordKind, record: Record?) {
    val s = vm.summary(vehicleId)
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val draftKey = Drafts.recordKey(vehicleId, kind, record?.id)
    val draft = remember { vm.drafts[draftKey] }
    RecordFormContent(
        kind = kind, record = record, draft = draft, extraDefs = vm.extraDefs[kind].orEmpty(),
        onKeepDraft = { vm.keepDraft(draftKey, it) },
        onDiscardDraft = { vm.discardDraft(draftKey, it) },
        unit = if (s?.vehicle?.useHours == true) "h" else "km",
        volUnit = if (vm.useMpg) "gal" else "L",
        currency = vm.currency, lastOdometer = s?.lastOdometer ?: 0,
        busy = busy, err = err,
        onBack = { vm.back() },
        onDelete = { vm.discardDraft(draftKey); vm.deleteRecord(vehicleId, it); vm.back() },
        thumbs = vm.images, onNeedImage = vm::loadAttachment,
        onSave = { f, kept, added ->
            busy = true; err = null
            vm.saveRecord(vehicleId, kind, record, f, kept, added, draftKey) { e -> busy = false; if (e == null) vm.back() else err = e }
        },
    )
}

private fun editTitle(k: RecordKind) = when (k) {
    RecordKind.FUEL -> "Editar abastecimento"
    RecordKind.SERVICE -> "Editar manutenção"
    RecordKind.REPAIR -> "Editar reparação"
    RecordKind.UPGRADE -> "Editar melhoria"
    RecordKind.TAX -> "Editar imposto"
    RecordKind.ODOMETER -> "Editar quilómetros"
}

private fun descriptionHint(k: RecordKind) = when (k) {
    RecordKind.SERVICE -> "Ex.: Mudança de óleo e filtros"
    RecordKind.REPAIR -> "Ex.: Substituição das pastilhas"
    RecordKind.UPGRADE -> "Ex.: Câmara de marcha-atrás"
    RecordKind.TAX -> "Ex.: IUC 2026"
    else -> ""
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordFormContent(
    kind: RecordKind,
    record: Record?,
    draft: JSONObject? = null,
    extraDefs: List<ExtraFieldDef> = emptyList(),
    startWithErrors: Boolean = false,
    onKeepDraft: (JSONObject) -> Unit = {},
    onDiscardDraft: (JSONObject?) -> Unit = {},
    unit: String,
    volUnit: String,
    currency: String,
    lastOdometer: Int,
    busy: Boolean,
    err: String?,
    onBack: () -> Unit = {},
    onDelete: (Record) -> Unit = {},
    thumbs: Map<String, android.graphics.Bitmap?> = emptyMap(),
    onNeedImage: (String, Int) -> Unit = { _, _ -> },
    onSave: (Map<String, Any>, List<Attachment>, List<android.net.Uri>) -> Unit = { _, _, _ -> },
) {
    // Campos personalizados: os configurados no servidor mais os que este registo já tenha
    val extraList = remember {
        val existing = record?.extraFields.orEmpty().associateBy { it.name }
        val fromDefs = extraDefs.map { d -> ExtraFieldValue(d.name, existing[d.name]?.value ?: "", d.required, d.type) }
        fromDefs + existing.values.filter { e -> extraDefs.none { it.name == e.name } }
    }
    // Estado original do formulário (do registo a editar, ou valores por defeito num registo novo)
    val original = remember {
        RecordFormState(
            date = record?.date?.take(10)?.ifBlank { null } ?: LocalDate.now().toString(),
            odometer = record?.odometer ?: lastOdometer.takeIf { it > 0 }?.toString() ?: "",
            description = record?.description ?: "",
            cost = toDigits(record?.cost, 2),
            fuel = toDigits(record?.fuelConsumed?.toDoubleOrNull(), 2),
            unitPrice = "",
            full = record?.isFillToFull ?: true,
            missed = record?.missedFuelUp ?: false,
            notes = record?.notes ?: "",
            tags = record?.tags ?: "",
            kept = record?.photos.orEmpty(),
            added = emptyList(),
            extras = extraList.associate { it.name to it.value },
        )
    }
    // Se houver rascunho, começa a partir dele
    val start = remember { draft?.let { RecordFormState.fromJson(it, original) } ?: original }
    val kept = remember { mutableStateListOf<Attachment>().apply { addAll(start.kept) } }
    // Ligações internas a outros registos: não se mostram, mas mantêm-se ao guardar.
    val links = remember { record?.files.orEmpty().filter { it.isRecordLink } }
    val added = rememberSaveable(saver = listSaver<SnapshotStateList<android.net.Uri>, String>(
        save = { l -> l.map { it.toString() } },
        restore = { l -> mutableStateListOf<android.net.Uri>().apply { addAll(l.map(android.net.Uri::parse)) } },
    )) { mutableStateListOf<android.net.Uri>().apply { addAll(start.added.map(android.net.Uri::parse)) } }
    LightStatusIcons()
    var date by rememberSaveable { mutableStateOf(start.date) }
    var odometer by rememberSaveable { mutableStateOf(start.odometer) }
    var description by rememberSaveable { mutableStateOf(start.description) }
    // Valores guardados como algarismos; a vírgula é automática (ver DecimalField)
    var cost by rememberSaveable { mutableStateOf(start.cost) }
    var fuel by rememberSaveable { mutableStateOf(start.fuel) }
    var unitPrice by rememberSaveable { mutableStateOf(start.unitPrice) }
    var full by rememberSaveable { mutableStateOf(start.full) }
    var missed by rememberSaveable { mutableStateOf(start.missed) }
    var notes by rememberSaveable { mutableStateOf(start.notes) }
    var tags by rememberSaveable { mutableStateOf(start.tags) }
    var fromDraft by rememberSaveable { mutableStateOf(draft != null) }
    var askDraft by remember { mutableStateOf(false) }
    val extras = remember { mutableStateMapOf<String, String>().apply { putAll(start.extras) } }
    var showErrors by rememberSaveable { mutableStateOf(startWithErrors) }

    fun current() = RecordFormState(date, odometer, description, cost, fuel, unitPrice, full, missed, notes, tags,
        kept.toList(), added.map { it.toString() }, extras.toMap())
    fun apply(st: RecordFormState) {
        date = st.date; odometer = st.odometer; description = st.description; cost = st.cost; fuel = st.fuel
        unitPrice = st.unitPrice; full = st.full; missed = st.missed; notes = st.notes; tags = st.tags
        kept.clear(); kept.addAll(st.kept); added.clear(); added.addAll(st.added.map(android.net.Uri::parse))
        extras.clear(); extras.putAll(st.extras)
    }
    // Sair: se houver alterações, pergunta se fica como rascunho
    val exit = {
        if (current() != original) askDraft = true
        else { if (fromDraft) onDiscardDraft(null); onBack() }
    }
    BackHandler { exit() }

    var pickDate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    var firstCalc by remember { mutableStateOf(true) }
    LaunchedEffect(unitPrice, fuel) {
        if (firstCalc) { firstCalc = false; return@LaunchedEffect } // não mexe no total vindo do rascunho
        val p = digitsValue(unitPrice, 3); val q = digitsValue(fuel, 2)
        if (p != null && q != null) cost = toDigits(p * q, 2)
    }
    val odoInt = odometer.toIntOrNull()
    val odoWarning = kind.hasOdometer && record == null && odoInt != null && lastOdometer > 0 && odoInt < lastOdometer
    // Campos obrigatórios em falta (assinalados a vermelho depois de tentar guardar)
    val missing: Set<String> = buildSet {
        if (date.isBlank()) add("date")
        if (kind.hasOdometer && odoInt == null) add("odometer")
        if (kind.hasDescription && description.isBlank()) add("description")
        if (kind != RecordKind.ODOMETER && digitsValue(cost, 2) == null) add("cost")
        if (kind == RecordKind.FUEL && (digitsValue(fuel, 2) ?: 0.0) <= 0.0) add("fuel")
        extraList.filter { it.required && extras[it.name].isNullOrBlank() }.forEach { add("x:" + it.name) }
    }
    fun err(id: String) = showErrors && id in missing
    val required: @Composable () -> Unit = { Text("Obrigatório") }
    val accent = kind.color()
    val shape = RoundedCornerShape(12.dp)

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Button(
                    onClick = {
                        if (missing.isNotEmpty()) { showErrors = true; return@Button }
                        onSave(buildMap<String, Any> {
                            put("date", date)
                            if (kind.hasOdometer) put("odometer", odometer.toInt())
                            if (kind.hasDescription) put("description", description.trim())
                            if (kind != RecordKind.ODOMETER) put("cost", digitsValue(cost, 2)!!)
                            if (kind == RecordKind.FUEL) {
                                put("fuelConsumed", digitsValue(fuel, 2)!!)
                                put("isFillToFull", full); put("missedFuelUp", missed)
                            }
                            put("notes", notes)
                            put("tags", tags.trim().replace(Regex("\\s+"), " "))
                            if (extraList.isNotEmpty()) put("extraFields", JSONArray().apply {
                                extraList.forEach { put(it.copy(value = extras[it.name].orEmpty().trim()).toJson()) }
                            })
                        }, kept.toList() + links, added.toList())
                    },
                    enabled = !busy,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.Signal, contentColor = Palette.Ink),
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp).height(54.dp),
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Palette.Ink, strokeWidth = 2.dp)
                    else Text(when {
                        added.isNotEmpty() -> "Enviar fotos e guardar"
                        record == null -> "Guardar registo"
                        else -> "Guardar alterações"
                    },
                        style = MaterialTheme.typography.labelLarge)
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            // Cabeçalho na cor da categoria
            Column(Modifier.fillMaxWidth().background(Palette.Asphalt).statusBarsPadding()
                .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(exit) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", tint = Color.White) }
                    Spacer(Modifier.weight(1f))
                    if (record != null) IconButton({ confirmDelete = true }) {
                        Icon(Icons.Outlined.DeleteOutline, "Apagar registo", tint = Color.White)
                    }
                }
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(accent),
                        contentAlignment = Alignment.Center) {
                        Icon(kind.icon(), null, tint = Color.White)
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(if (record == null) addLabel(kind) else editTitle(kind),
                        style = MaterialTheme.typography.headlineMedium, color = Color.White)
                }
            }

            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (fromDraft) DraftBanner {
                    // Recomeçar: descarta o rascunho e volta aos valores originais
                    onDiscardDraft(current().toJson()); apply(original); fromDraft = false
                }
                Box {
                    OutlinedTextField(
                        prettyDate(date), {}, readOnly = true, label = { Text("Data") }, shape = shape,
                        trailingIcon = { Icon(Icons.Outlined.Event, null) }, modifier = Modifier.fillMaxWidth(),
                        isError = err("date"), supportingText = if (err("date")) required else null,
                    )
                    Box(Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, null) { pickDate = true })
                }
                if (kind.hasDescription) OutlinedTextField(
                    description, { description = it }, label = { Text("Descrição") }, shape = shape,
                    placeholder = { Text(descriptionHint(kind)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    isError = err("description"), supportingText = if (err("description")) required else null,
                )
                if (kind.hasOdometer) OutlinedTextField(
                    odometer, { odometer = it.filter(Char::isDigit) }, label = { Text("Conta-quilómetros") },
                    suffix = { Text(unit) }, singleLine = true, shape = shape, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = odoWarning || err("odometer"),
                    supportingText = when {
                        err("odometer") -> required
                        odoWarning -> {{ Text("Abaixo da última leitura (${intNum(lastOdometer)} $unit).") }}
                        lastOdometer > 0 && record == null -> {{ Text("Última leitura: ${intNum(lastOdometer)} $unit") }}
                        else -> null
                    },
                )
                if (kind == RecordKind.FUEL) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DecimalField(
                            fuel, { fuel = it }, 2, "Quantidade", Modifier.weight(1f), suffix = volUnit, shape = shape,
                            isError = err("fuel"), supportingText = if (err("fuel")) required else null,
                        )
                        DecimalField(
                            unitPrice, { unitPrice = it }, 3, "Preço por $volUnit", Modifier.weight(1f),
                            suffix = currency, shape = shape,
                        )
                    }
                }
                if (kind != RecordKind.ODOMETER) DecimalField(
                    cost, { cost = it }, 2, "Total pago", Modifier.fillMaxWidth(), suffix = currency, shape = shape,
                    textStyle = MaterialTheme.typography.titleLarge.tabular,
                    isError = err("cost"),
                    supportingText = when {
                        err("cost") -> required
                        kind == RecordKind.FUEL -> {{ Text("Calculado a partir da quantidade e do preço, se os preencher.") }}
                        else -> null
                    },
                )
                if (kind == RecordKind.FUEL) Column(
                    Modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainer),
                ) {
                    SwitchRow("Atestou o depósito", "Necessário para calcular o consumo", full) { full = it }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SwitchRow("Falhou o registo anterior", "Ignora este intervalo no consumo médio", missed) { missed = it }
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notas") }, minLines = 3, shape = shape,
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    tags, { tags = it }, label = { Text("Etiquetas") }, singleLine = true, shape = shape,
                    supportingText = { Text("Separe com espaços, ex.: viagem trabalho") }, modifier = Modifier.fillMaxWidth(),
                )
                if (extraList.isNotEmpty()) {
                    Text("Outros campos", style = MaterialTheme.typography.titleMedium)
                    extraList.forEach { f ->
                        ExtraFieldInput(f, extras[f.name].orEmpty(), { extras[f.name] = it }, shape, err("x:" + f.name))
                    }
                }
                PhotoSection(kept, added, thumbs, onNeedImage)
                if (showErrors && missing.isNotEmpty()) Text("Preencha os campos obrigatórios assinalados.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                if (err != null) Text(err, color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (pickDate) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = runCatching {
                LocalDate.parse(date).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            }.getOrNull()
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }
                    pickDate = false
                }) { Text("Escolher") }
            },
            dismissButton = { TextButton({ pickDate = false }) { Text("Cancelar") } },
        ) { DatePicker(state) }
    }
    if (askDraft) DraftDialog(
        onKeep = { askDraft = false; onKeepDraft(current().toJson()); onBack() },
        onDiscard = { askDraft = false; onDiscardDraft(current().toJson()); onBack() },
        onStay = { askDraft = false },
    )
    if (confirmDelete && record != null) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Apagar este registo?") },
        text = { Text("Não é possível recuperá-lo depois. A chave API tem de ter permissão de gestor.") },
        confirmButton = {
            TextButton({ confirmDelete = false; onDelete(record) }) { Text("Apagar", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun SwitchRow(label: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange, colors = SwitchDefaults.colors(
            checkedTrackColor = Palette.Signal, checkedThumbColor = Palette.Ink, checkedBorderColor = Palette.Signal))
    }
}

/** Tudo o que o utilizador pode alterar no formulário de um registo (para comparar e guardar como rascunho). */
data class RecordFormState(
    val date: String, val odometer: String, val description: String,
    val cost: String, val fuel: String, val unitPrice: String,
    val full: Boolean, val missed: Boolean, val notes: String, val tags: String,
    val kept: List<Attachment>, val added: List<String>,
    val extras: Map<String, String> = emptyMap(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("date", date).put("odometer", odometer).put("description", description)
        .put("cost", cost).put("fuel", fuel).put("unitPrice", unitPrice)
        .put("full", full).put("missed", missed).put("notes", notes).put("tags", tags)
        .put("kept", JSONArray().apply { kept.forEach { put(it.toJson()) } })
        .put("added", JSONArray().apply { added.forEach { put(it) } })
        .put("extras", JSONObject(extras))
        .put("savedAt", System.currentTimeMillis())

    companion object {
        fun fromJson(o: JSONObject, d: RecordFormState) = RecordFormState(
            date = o.optString("date", d.date), odometer = o.optString("odometer", d.odometer),
            description = o.optString("description", d.description), cost = o.optString("cost", d.cost),
            fuel = o.optString("fuel", d.fuel), unitPrice = o.optString("unitPrice", d.unitPrice),
            full = o.optBoolean("full", d.full), missed = o.optBoolean("missed", d.missed),
            notes = o.optString("notes", d.notes), tags = o.optString("tags", d.tags),
            kept = o.optJSONArray("kept")?.let { a ->
                (0 until a.length()).map { a.getJSONObject(it) }.map { Attachment(it.optString("name"), it.optString("location")) }
            } ?: d.kept,
            added = o.optJSONArray("added")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: d.added,
            extras = o.optJSONObject("extras")?.let { e -> d.extras + e.keys().asSequence().associateWith { e.optString(it) } } ?: d.extras,
        )
    }
}

/** Campo personalizado do LubeLogger, com o teclado/seletor adequado ao tipo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExtraFieldInput(f: ExtraFieldValue, value: String, onChange: (String) -> Unit, shape: androidx.compose.ui.graphics.Shape, isErr: Boolean) {
    val label = f.name + if (f.required) " *" else ""
    val support: (@Composable () -> Unit)? = if (isErr) {{ Text("Obrigatório") }} else null
    when (f.type) {
        ExtraFieldType.Date -> {
            var pick by remember { mutableStateOf(false) }
            Box {
                OutlinedTextField(
                    if (value.isBlank()) "" else prettyDate(value), {}, readOnly = true, label = { Text(label) }, shape = shape,
                    trailingIcon = { Icon(Icons.Outlined.Event, null) }, modifier = Modifier.fillMaxWidth(),
                    isError = isErr, supportingText = support,
                )
                Box(Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, null) { pick = true })
            }
            if (pick) {
                val st = rememberDatePickerState(runCatching {
                    LocalDate.parse(value).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                }.getOrNull())
                DatePickerDialog(
                    onDismissRequest = { pick = false },
                    confirmButton = {
                        TextButton({
                            st.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }
                            pick = false
                        }) { Text("Escolher") }
                    },
                    dismissButton = { TextButton({ pick = false }) { Text("Cancelar") } },
                ) { DatePicker(st) }
            }
        }
        else -> OutlinedTextField(
            value,
            { v ->
                onChange(when (f.type) {
                    ExtraFieldType.Number -> v.filter { it.isDigit() || it == '-' }
                    ExtraFieldType.Decimal -> v.replace(',', '.').filter { it.isDigit() || it == '.' || it == '-' }
                    ExtraFieldType.Time -> v.filter { it.isDigit() || it == ':' }.take(5)
                    else -> v
                })
            },
            label = { Text(label) }, singleLine = f.type != ExtraFieldType.Text, shape = shape,
            modifier = Modifier.fillMaxWidth(), isError = isErr, supportingText = support,
            placeholder = if (f.type == ExtraFieldType.Time) {{ Text("hh:mm") }} else null,
            keyboardOptions = KeyboardOptions(keyboardType = when (f.type) {
                ExtraFieldType.Number -> KeyboardType.Number
                ExtraFieldType.Decimal -> KeyboardType.Decimal
                ExtraFieldType.Time -> KeyboardType.Number
                else -> KeyboardType.Text
            }),
        )
    }
}
