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
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.lubemate.AppViewModel
import androidx.activity.compose.BackHandler
import app.lubemate.data.Drafts
import app.lubemate.data.Reminder
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun ReminderFormScreen(vm: AppViewModel, vehicleId: Int, reminder: Reminder?) {
    val s = vm.summary(vehicleId)
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val draftKey = Drafts.reminderKey(vehicleId, reminder?.id)
    val draft = remember { vm.drafts[draftKey] }
    ReminderFormContent(
        reminder = reminder, draft = draft,
        onKeepDraft = { vm.keepDraft(draftKey, it) },
        onDiscardDraft = { vm.discardDraft(draftKey, it) },
        unit = if (s?.vehicle?.useHours == true) "h" else "km",
        lastOdometer = s?.lastOdometer ?: 0,
        busy = busy, err = err,
        onBack = { vm.back() },
        onDelete = { vm.discardDraft(draftKey); vm.deleteReminder(vehicleId, it); vm.back() },
        onSave = { f ->
            busy = true; err = null
            vm.saveReminder(vehicleId, reminder, f) { e -> busy = false; if (e == null) vm.back() else err = e }
        },
    )
}

/** Métricas aceites pela API do LubeLogger. */
private val metrics = listOf("Date" to "Data", "Odometer" to "Quilómetros", "Both" to "Ambos")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReminderFormContent(
    reminder: Reminder?,
    draft: JSONObject? = null,
    onKeepDraft: (JSONObject) -> Unit = {},
    onDiscardDraft: (JSONObject?) -> Unit = {},
    unit: String,
    lastOdometer: Int,
    busy: Boolean,
    err: String?,
    onBack: () -> Unit = {},
    onDelete: (Reminder) -> Unit = {},
    onSave: (Map<String, Any>) -> Unit = {},
) {
    LightStatusIcons()
    val original = remember {
        mapOf(
            "description" to (reminder?.description ?: ""),
            "metric" to (reminder?.metric?.takeIf { m -> metrics.any { it.first == m } } ?: "Date"),
            "date" to (reminder?.dueDate?.take(10)?.takeIf { it.length == 10 } ?: LocalDate.now().plusYears(1).toString()),
            "odometer" to (reminder?.dueOdometer?.takeIf { it.isNotBlank() && it != "0" }
                ?: (if (lastOdometer > 0) (lastOdometer + 10_000).toString() else "")),
            "notes" to (reminder?.notes ?: ""),
            "tags" to (reminder?.tags ?: ""),
        )
    }
    val start = remember { original.mapValues { (k, v) -> draft?.optString(k, v) ?: v } }
    var description by rememberSaveable { mutableStateOf(start.getValue("description")) }
    var metric by rememberSaveable { mutableStateOf(start.getValue("metric")) }
    var date by rememberSaveable { mutableStateOf(start.getValue("date")) }
    var odometer by rememberSaveable { mutableStateOf(start.getValue("odometer")) }
    var notes by rememberSaveable { mutableStateOf(start.getValue("notes")) }
    var tags by rememberSaveable { mutableStateOf(start.getValue("tags")) }
    var fromDraft by rememberSaveable { mutableStateOf(draft != null) }
    var askDraft by remember { mutableStateOf(false) }
    fun current() = mapOf("description" to description, "metric" to metric, "date" to date,
        "odometer" to odometer, "notes" to notes, "tags" to tags)
    fun apply(m: Map<String, String>) {
        description = m.getValue("description"); metric = m.getValue("metric"); date = m.getValue("date")
        odometer = m.getValue("odometer"); notes = m.getValue("notes"); tags = m.getValue("tags")
    }
    val exit = {
        if (current() != original) askDraft = true
        else { if (fromDraft) onDiscardDraft(null); onBack() }
    }
    BackHandler { exit() }
    var pickDate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val usesDate = metric != "Odometer"
    val usesOdo = metric != "Date"
    var showErrors by rememberSaveable { mutableStateOf(false) }
    val missDesc = description.isBlank()
    val missOdo = usesOdo && odometer.toIntOrNull() == null
    val valid = !missDesc && !missOdo
    val shape = RoundedCornerShape(12.dp)

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Button(
                    onClick = {
                        if (!valid) { showErrors = true; return@Button }
                        onSave(buildMap {
                            put("description", description.trim())
                            put("metric", metric)
                            // A API valida os dois campos; o que não é usado vai com um valor neutro.
                            put("dueDate", date)
                            put("dueOdometer", if (usesOdo) odometer.toInt() else 0)
                            put("notes", notes)
                            put("tags", tags.trim().replace(Regex("\\s+"), " "))
                        })
                    },
                    enabled = !busy,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.Signal, contentColor = Palette.Ink),
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp).height(52.dp),
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Palette.Ink, strokeWidth = 2.dp)
                    else Text(if (reminder == null) "Criar lembrete" else "Guardar alterações", style = MaterialTheme.typography.labelLarge)
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().background(Palette.Asphalt).statusBarsPadding()
                .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(exit) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", tint = Color.White) }
                    Spacer(Modifier.weight(1f))
                    if (reminder != null) IconButton({ confirmDelete = true }) {
                        Icon(Icons.Outlined.DeleteOutline, "Apagar lembrete", tint = Color.White)
                    }
                }
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(
                        reminder?.let { urgencyColor(it.urgency) } ?: Palette.Signal), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Alarm, null, tint = if (reminder == null) Palette.Ink else Color.White)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(if (reminder == null) "Novo lembrete" else "Editar lembrete",
                            style = MaterialTheme.typography.headlineMedium, color = Color.White)
                        if (reminder != null) Text(urgencyLabel(reminder.urgency), style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.75f))
                    }
                }
            }

            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (fromDraft) DraftBanner { onDiscardDraft(null); apply(original); fromDraft = false }
                OutlinedTextField(
                    description, { description = it }, label = { Text("O que é preciso fazer") }, shape = shape,
                    isError = showErrors && missDesc, supportingText = if (showErrors && missDesc) {{ Text("Obrigatório") }} else null,
                    placeholder = { Text("Ex.: Inspeção periódica") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )

                Text("Avisar por", style = MaterialTheme.typography.titleMedium)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    metrics.forEachIndexed { i, (key, label) ->
                        SegmentedButton(metric == key, { metric = key }, SegmentedButtonDefaults.itemShape(i, metrics.size)) {
                            Text(label, maxLines = 1)
                        }
                    }
                }

                if (metric == "Both") Text("Avisa quando chegar à data ou aos quilómetros, o que acontecer primeiro.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (usesDate) {
                    Box {
                        OutlinedTextField(
                            prettyDate(date), {}, readOnly = true, label = { Text("Data limite") }, shape = shape,
                            trailingIcon = { Icon(Icons.Outlined.Event, null) }, modifier = Modifier.fillMaxWidth(),
                        )
                        Box(Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, null) { pickDate = true })
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Daqui a 6 meses" to 6L, "Daqui a 1 ano" to 12L, "Daqui a 2 anos" to 24L).forEach { (l, m) ->
                            SuggestionChip({ date = LocalDate.now().plusMonths(m).toString() }, { Text(l) })
                        }
                    }
                }
                if (usesOdo) {
                    OutlinedTextField(
                        odometer, { odometer = it.filter(Char::isDigit) }, label = { Text("Aos quilómetros") },
                        suffix = { Text(unit) }, singleLine = true, shape = shape, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = showErrors && missOdo,
                        supportingText = when {
                            showErrors && missOdo -> {{ Text("Obrigatório") }}
                            lastOdometer > 0 -> {{ Text("Leitura atual: ${intNum(lastOdometer)} $unit") }}
                            else -> null
                        },
                    )
                    if (lastOdometer > 0) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5_000, 10_000, 15_000, 30_000).forEach { d ->
                            SuggestionChip({ odometer = (lastOdometer + d).toString() }, { Text("+${intNum(d)} $unit") })
                        }
                    }
                }

                OutlinedTextField(notes, { notes = it }, label = { Text("Notas") }, minLines = 3, shape = shape,
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(tags, { tags = it }, label = { Text("Etiquetas") }, singleLine = true, shape = shape,
                    supportingText = { Text("Separe com espaços") }, modifier = Modifier.fillMaxWidth())
                Text(
                    "Lembretes que se repetem (por exemplo, todos os anos) configuram-se no LubeLogger. " +
                        "Ao editar aqui, essa repetição mantém-se.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
        onKeep = { askDraft = false; onKeepDraft(JSONObject(current() + ("savedAt" to System.currentTimeMillis().toString()))); onBack() },
        onDiscard = { askDraft = false; onDiscardDraft(null); onBack() },
        onStay = { askDraft = false },
    )
    if (confirmDelete && reminder != null) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Apagar este lembrete?") },
        text = { Text("Não é possível recuperá-lo depois. A chave API tem de ter permissão de gestor.") },
        confirmButton = {
            TextButton({ confirmDelete = false; onDelete(reminder) }) { Text("Apagar", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancelar") } },
    )
}
