package app.lubemate

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.lubemate.data.*
import app.lubemate.ui.CollapseState
import app.lubemate.work.Background
import app.lubemate.work.ReminderWorker
import app.lubemate.util.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

sealed interface Screen {
    data object Login : Screen
    data object Main : Screen
    // `nonce` torna cada abertura única: um formulário novo nunca herda fotos ou campos de um anterior.
    data class EditRecord(val vehicleId: Int, val kind: RecordKind, val record: Record?, val nonce: Long = System.nanoTime()) : Screen
    data class EditReminder(val vehicleId: Int, val reminder: Reminder?, val nonce: Long = System.nanoTime()) : Screen
    /** Definições → Ligação ao servidor (endereço e autenticação do proxy, sem terminar a sessão). */
    data object Connection : Screen
}

enum class MainTab { HISTORY, REPORTS, REMINDERS, MORE }

/** Falha de ligação (sem rede, servidor inacessível), por oposição a uma recusa do servidor. */
fun isNetworkError(e: Throwable) = e is IOException && e !is ApiException && e !is javax.net.ssl.SSLException

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    val prefs = Prefs(app)
    private val cache = Cache(app)
    private val outbox = Outbox(app)
    private var api: LubeApi? = prefs.load()?.let(::LubeApi)

    var config by mutableStateOf(prefs.load()); private set
    var stack by mutableStateOf(listOf<Screen>(if (api != null) Screen.Main else Screen.Login)); private set
    val screen: Screen get() = stack.last()

    var tab by mutableStateOf(MainTab.HISTORY)
    /** Estado do cabeçalho que encolhe: sobrevive à abertura de um registo. */
    val header = CollapseState()
    var currentVehicleId by mutableStateOf(prefs.vehicleId.takeIf { it != 0 }); private set

    var vehicles by mutableStateOf<List<VehicleSummary>>(emptyList()); private set
    var loadingVehicles by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null)
    /** Mensagem informativa (não é erro), por exemplo "guardado para enviar mais tarde". */
    var info by mutableStateOf<String?>(null)

    val records = mutableStateMapOf<Pair<Int, RecordKind>, List<Record>>()
    val reminders = mutableStateMapOf<Int, List<Reminder>>()
    val images = mutableStateMapOf<String, Bitmap?>()
    var loadingDetail by mutableStateOf(false); private set

    var useMpg by mutableStateOf(prefs.useMpg)
    var currency by mutableStateOf(prefs.currency)
    var hideAutoOdometer by mutableStateOf(prefs.hideAutoOdometer)
    var notifyReminders by mutableStateOf(prefs.notifyReminders)

    /** Campos personalizados configurados no servidor, por tipo de registo. */
    var extraDefs by mutableStateOf<Map<RecordKind, List<ExtraFieldDef>>>(emptyMap()); private set

    // ---------- Sem rede ----------
    /** Verdadeiro quando o último pedido falhou por falta de ligação: a app mostra os dados guardados. */
    var offline by mutableStateOf(false); private set
    /** Hora (ms) dos dados guardados que estão a ser mostrados. */
    var cachedAt by mutableStateOf<Long?>(null); private set
    var pending by mutableStateOf(outbox.all()); private set
    var syncing by mutableStateOf(false); private set

    // ---------- Rascunhos ----------
    private val draftStore = Drafts(app)
    val drafts = mutableStateMapOf<String, JSONObject>().apply { putAll(draftStore.all()) }

    fun keepDraft(key: String, json: JSONObject) { drafts[key] = json; draftStore.put(key, json) }

    /** Apaga o rascunho e as fotografias locais que ele referia. */
    fun discardDraft(key: String, json: JSONObject? = drafts[key]) {
        dropDraft(key)
        json?.optJSONArray("added")?.let { a -> (0 until a.length()).forEach { deleteLocalPhoto(Uri.parse(a.getString(it))) } }
    }

    private fun dropDraft(key: String) { drafts.remove(key); draftStore.remove(key) }

    fun deleteLocalPhoto(uri: Uri) = PhotoUtil.deleteLocal(ctx, uri)

    fun setHideAuto(v: Boolean) { prefs.hideAutoOdometer = v; hideAutoOdometer = v }

    fun setNotify(v: Boolean) {
        prefs.notifyReminders = v; notifyReminders = v
        Background.scheduleReminders(ctx, v)
    }

    // ---------- Atalhos e notificações ----------
    /** Tipo de registo pedido por um atalho do ícone, à espera de haver veículo selecionado. */
    private var pendingAdd: String? = null

    fun handleIntent(intent: Intent?) {
        intent ?: return
        if (api == null) return
        intent.getStringExtra("add")?.let { pendingAdd = it; intent.removeExtra("add") }
        val vid = intent.getIntExtra(ReminderWorker.EXTRA_VEHICLE, 0)
        if (vid != 0) {
            intent.removeExtra(ReminderWorker.EXTRA_VEHICLE)
            stack = listOf(Screen.Main); tab = MainTab.REMINDERS
            if (vid != currentVehicleId) selectVehicle(vid)
        }
        tryShortcut()
    }

    private fun tryShortcut() {
        val what = pendingAdd ?: return
        val vid = currentVehicleId ?: return
        pendingAdd = null
        stack = listOf(Screen.Main)
        if (what == "REMINDER") navigate(Screen.EditReminder(vid, null))
        else runCatching { RecordKind.valueOf(what) }.getOrNull()?.let { navigate(Screen.EditRecord(vid, it, null)) }
    }

    init {
        if (api != null) {
            loadFromCache()
            refreshVehicles()
            Background.scheduleReminders(ctx, prefs.notifyReminders)
            if (pending.isNotEmpty()) syncNow()
        }
    }

    fun navigate(s: Screen) { stack = stack + s }
    fun back(): Boolean {
        if (stack.size <= 1) return false
        stack = stack.dropLast(1); return true
    }

    fun summary(id: Int?) = vehicles.firstOrNull { it.vehicle.id == id }
    val current: VehicleSummary? get() = summary(currentVehicleId)

    fun recordsFor(id: Int): Map<RecordKind, List<Record>> =
        RecordKind.entries.mapNotNull { k -> records[id to k]?.let { k to it } }.toMap()

    // ---------- Ligação ----------

    fun login(cfg: ServerConfig, onDone: (String?) -> Unit) {
        val candidate = LubeApi(cfg)
        viewModelScope.launch {
            try {
                candidate.whoAmI()
                candidate.vehicles()
                prefs.save(cfg); api = candidate; config = cfg
                AppLog.i("Sessao", "Sessão iniciada (${if (cfg.apiKey.isNotBlank()) "chave API" else "utilizador"}); " +
                    "autenticação do proxy: ${cfg.proxy.describe()}")
                stack = listOf(Screen.Main)
                refreshVehicles()
                Background.scheduleReminders(ctx, prefs.notifyReminders)
                onDone(null)
            } catch (e: Exception) {
                AppLog.w("Sessao", "Início de sessão falhou" + if ((e as? ApiException)?.blockedByProxy == true) " (recusado pelo proxy)" else "")
                onDone(friendly(e))
            }
        }
    }

    /**
     * Muda o endereço e a autenticação do proxy sem terminar a sessão. Só guarda depois de o servidor responder;
     * se falhar, a ligação atual fica como estava.
     */
    fun changeConnection(url: String, proxy: ProxyAuth, onDone: (String?) -> Unit) {
        val old = config ?: return
        proxy.problem()?.let { onDone(it); return }
        val candidate = old.copy(baseUrl = url, proxy = proxy)
        val test = LubeApi(candidate)
        viewModelScope.launch {
            try {
                test.whoAmI()
                test.vehicles()
                prefs.save(candidate); api = test; config = candidate
                AppLog.i("Sessao", "Ligação ao servidor alterada; autenticação do proxy: ${proxy.describe()}")
                info = "Ligação guardada."
                offline = false
                refreshAll()
                if (pending.isNotEmpty()) syncNow()
                onDone(null)
            } catch (e: Exception) {
                AppLog.w("Sessao", "Teste da ligação falhou; mantém-se a anterior" +
                    if ((e as? ApiException)?.blockedByProxy == true) " (recusado pelo proxy)" else "")
                onDone(friendly(e))
            }
        }
    }

    fun setLogging(v: Boolean) { prefs.loggingEnabled = v; loggingEnabled = v; AppLog.enabled = v }
    var loggingEnabled by mutableStateOf(prefs.loggingEnabled); private set

    /** Termina a sessão e apaga do telemóvel tudo o que veio do servidor ou estava por enviar. */
    fun logout() {
        AppLog.i("Sessao", "Sessão terminada")
        prefs.clear(); api = null; config = null
        Background.cancelAll(ctx)
        outbox.all().forEach { op -> op.added.forEach { deleteLocalPhoto(Uri.parse(it)) } }
        outbox.clear(); pending = emptyList()
        drafts.keys.toList().forEach { discardDraft(it) }
        cache.clear(); prefs.notified = emptyMap()
        vehicles = emptyList(); records.clear(); reminders.clear(); images.clear(); extraDefs = emptyMap()
        offline = false; cachedAt = null
        stack = listOf(Screen.Login); tab = MainTab.HISTORY
    }

    fun setUnits(mpg: Boolean) {
        if (mpg == useMpg) return
        prefs.useMpg = mpg; useMpg = mpg
        records.keys.filter { it.second == RecordKind.FUEL }.forEach { records.remove(it) }
        currentVehicleId?.let { loadAll(it) }
    }

    fun setCurrencySymbol(c: String) { prefs.currency = c; currency = c }

    // ---------- Dados ----------

    /** Mostra de imediato o que ficou guardado da última vez (antes de a rede responder). */
    private fun loadFromCache() {
        runCatching { cache.get(Cache.VEHICLES)?.let { vehicles = Parse.vehicles(it); cachedAt = cache.time(Cache.VEHICLES) } }
        runCatching { cache.get(Cache.EXTRA_FIELDS)?.let { extraDefs = Parse.extraFields(it) } }
        if (summary(currentVehicleId) == null) currentVehicleId = vehicles.firstOrNull { it.vehicle.soldDate.isBlank() }?.vehicle?.id
        currentVehicleId?.let(::loadVehicleCache)
        vehicles.forEach { loadImage(it.vehicle.imageLocation) }
        tryShortcut()
    }

    private fun loadVehicleCache(vehicleId: Int) {
        RecordKind.entries.forEach { k ->
            if (!records.containsKey(vehicleId to k)) runCatching {
                cache.get(Cache.records(vehicleId, k))?.let { records[vehicleId to k] = Parse.records(k, it) }
            }
        }
        if (!reminders.containsKey(vehicleId)) runCatching {
            cache.get(Cache.reminders(vehicleId))?.let { reminders[vehicleId] = Parse.reminders(it) }
        }
    }

    fun selectVehicle(id: Int) {
        currentVehicleId = id; prefs.vehicleId = id
        loadVehicleCache(id)
        loadAll(id)
        tryShortcut()
    }

    fun refreshVehicles() {
        val a = api ?: return
        viewModelScope.launch {
            loadingVehicles = true
            try {
                val json = a.vehiclesJson()
                vehicles = Parse.vehicles(json)
                cache.put(Cache.VEHICLES, json)
                offline = false; cachedAt = null
                if (summary(currentVehicleId) == null) {
                    (vehicles.firstOrNull { it.vehicle.soldDate.isBlank() } ?: vehicles.firstOrNull())
                        ?.let { selectVehicle(it.vehicle.id) }
                }
                vehicles.forEach { loadImage(it.vehicle.imageLocation) }
                // Campos personalizados (opcional: servidores antigos ou sem permissão não os devolvem)
                runCatching { a.extraFieldsJson() }.getOrNull()?.let { j ->
                    runCatching { extraDefs = Parse.extraFields(j); cache.put(Cache.EXTRA_FIELDS, j) }
                }
                if (pending.isNotEmpty()) syncNow()
            } catch (e: Exception) {
                if (isNetworkError(e)) { offline = true; cachedAt = cache.time(Cache.VEHICLES) }
                if (!isNetworkError(e) || vehicles.isEmpty()) error = friendly(e)
            }
            loadingVehicles = false
            tryShortcut()
        }
    }

    private fun loadImage(path: String) {
        if (path.isBlank() || images.containsKey(path)) return
        images[path] = null
        viewModelScope.launch { images[path] = fetchImage(path, 1280) }
    }

    /** Imagem do servidor com cópia em disco, para aparecer também sem rede. */
    private suspend fun fetchImage(path: String, maxDim: Int): Bitmap? {
        val key = "$maxDim:$path"
        val bytes = api?.let { runCatching { it.imageBytes(path) }.getOrNull() }
        if (bytes != null) {
            withContext(Dispatchers.IO) { cache.putImage(key, bytes) }
            return decodeScaled(bytes, maxDim)
        }
        return withContext(Dispatchers.IO) { cache.getImage(key)?.let { decodeScaled(it, maxDim) } }
    }

    /** Carrega todas as categorias e os lembretes em paralelo (e guarda-os para uso sem rede). */
    fun loadAll(vehicleId: Int, force: Boolean = false) {
        val a = api ?: return
        viewModelScope.launch {
            loadingDetail = true
            val errors = mutableListOf<Exception>()
            val jobs = RecordKind.entries
                .filter { force || !records.containsKey(vehicleId to it) || offline || cachedAt != null }
                .map { k ->
                    async {
                        try {
                            val json = a.recordsJson(k, vehicleId, useMpg)
                            records[vehicleId to k] = Parse.records(k, json)
                            cache.put(Cache.records(vehicleId, k), json)
                        } catch (e: Exception) { errors += e }
                    }
                } + async {
                    try {
                        val json = a.remindersJson(vehicleId)
                        reminders[vehicleId] = Parse.reminders(json)
                        cache.put(Cache.reminders(vehicleId), json)
                    } catch (e: Exception) { errors += e }
                }
            jobs.awaitAll()
            val net = errors.firstOrNull(::isNetworkError)
            if (net != null) { offline = true; loadVehicleCache(vehicleId) }
            else if (errors.isEmpty()) offline = false
            errors.firstOrNull { !isNetworkError(it) }?.let { error = friendly(it) }
            loadingDetail = false
        }
    }

    fun refreshAll() {
        refreshVehicles()
        currentVehicleId?.let { loadAll(it, force = true) }
    }

    // ---------- Gravar (com fila para quando não há rede) ----------

    /**
     * Guarda um registo. As fotografias novas são reduzidas, enviadas e juntadas aos anexos mantidos.
     * Sem ligação, o registo fica na fila "Por enviar" e é enviado automaticamente mais tarde.
     */
    fun saveRecord(
        vehicleId: Int, kind: RecordKind, record: Record?, fields: Map<String, Any>,
        kept: List<Attachment>, newPhotos: List<Uri>, draftKey: String? = null, onDone: (String?) -> Unit,
    ) {
        val a = api ?: return
        viewModelScope.launch {
            try {
                val uploaded = if (newPhotos.isEmpty()) emptyList() else {
                    val payload = withContext(Dispatchers.IO) {
                        newPhotos.mapIndexed { i, u -> "foto_${System.currentTimeMillis()}_$i.jpg" to PhotoUtil.compress(ctx, u) }
                    }
                    a.upload(payload)
                }
                val files = JSONArray().apply { (kept + uploaded).forEach { put(it.toJson()) } }
                a.saveRecord(kind, vehicleId, record, fields + ("files" to files))
                draftKey?.let(::dropDraft)
                newPhotos.forEach(::deleteLocalPhoto)
                afterChange(vehicleId)
                onDone(null)
            } catch (e: Exception) {
                if (isNetworkError(e)) {
                    enqueue(PendingOp(
                        id = System.currentTimeMillis(), type = "record", action = "save", vehicleId = vehicleId,
                        kind = kind, targetId = record?.id, base = record?.raw, fields = JSONObject(fields),
                        kept = kept, added = newPhotos.map { it.toString() },
                        label = (fields["description"] as? String)?.takeIf { it.isNotBlank() } ?: app.lubemate.ui.kindName(kind),
                        date = fields["date"] as? String ?: "", amount = (fields["cost"] as? Number)?.toDouble() ?: 0.0,
                    ))
                    draftKey?.let(::dropDraft) // as fotos mantêm-se: a fila precisa delas
                    onDone(null)
                } else onDone(friendly(e))
            }
        }
    }

    fun deleteRecord(vehicleId: Int, record: Record) {
        val a = api ?: return
        viewModelScope.launch {
            try { a.deleteRecord(record.kind, record.id); afterChange(vehicleId) }
            catch (e: Exception) {
                if (isNetworkError(e)) enqueue(PendingOp(
                    System.currentTimeMillis(), "record", "delete", vehicleId, record.kind, record.id, null, JSONObject(),
                    emptyList(), emptyList(), "Apagar: " + record.description.ifBlank { app.lubemate.ui.kindName(record.kind) },
                    record.date, 0.0,
                )) else error = friendly(e)
            }
        }
    }

    /** Miniatura (ou imagem grande) de um anexo, com cache. */
    fun loadAttachment(location: String, maxDim: Int) {
        val key = "$maxDim:$location"
        if (images.containsKey(key)) return
        images[key] = null
        viewModelScope.launch { images[key] = fetchImage(location, maxDim) }
    }

    fun saveReminder(vehicleId: Int, reminder: Reminder?, fields: Map<String, Any>, onDone: (String?) -> Unit) {
        val a = api ?: return
        val key = Drafts.reminderKey(vehicleId, reminder?.id)
        viewModelScope.launch {
            try {
                a.saveReminder(vehicleId, reminder, fields)
                dropDraft(key)
                afterChange(vehicleId)
                onDone(null)
            } catch (e: Exception) {
                if (isNetworkError(e)) {
                    enqueue(PendingOp(
                        System.currentTimeMillis(), "reminder", "save", vehicleId, null, reminder?.id, null, JSONObject(fields),
                        emptyList(), emptyList(), "Lembrete: " + (fields["description"] as? String ?: ""),
                        fields["dueDate"] as? String ?: "", 0.0,
                    ))
                    dropDraft(key); onDone(null)
                } else onDone(friendly(e))
            }
        }
    }

    fun deleteReminder(vehicleId: Int, reminder: Reminder) {
        val a = api ?: return
        viewModelScope.launch {
            try { a.deleteReminder(reminder.id); afterChange(vehicleId) }
            catch (e: Exception) {
                if (isNetworkError(e)) enqueue(PendingOp(
                    System.currentTimeMillis(), "reminder", "delete", vehicleId, null, reminder.id, null, JSONObject(),
                    emptyList(), emptyList(), "Apagar lembrete: ${reminder.description}", "", 0.0,
                )) else error = friendly(e)
            }
        }
    }

    private fun enqueue(op: PendingOp) {
        outbox.add(op); pending = outbox.all()
        offline = true
        info = "Sem ligação. Fica por enviar e segue sozinho quando houver rede."
        Background.scheduleSync(ctx)
    }

    /** Envia já o que está por enviar (também corre em segundo plano quando a rede volta). */
    fun syncNow() {
        val a = api ?: return
        if (syncing) return
        viewModelScope.launch {
            syncing = true
            val before = outbox.all()
            val result = SyncEngine(ctx).run(a)
            pending = outbox.all()
            syncing = false
            val sent = before.filter { b -> pending.none { it.id == b.id } }
            if (sent.isNotEmpty()) {
                info = "${app.lubemate.ui.plural(sent.size, "registo enviado", "registos enviados")} para o servidor."
                sent.map { it.vehicleId }.distinct().forEach { afterChange(it) }
            }
            if (result == SyncEngine.Result.NO_NETWORK && pending.isNotEmpty()) Background.scheduleSync(ctx)
        }
    }

    /** Desiste de uma operação por enviar (por exemplo, recusada pelo servidor). */
    fun discardPending(op: PendingOp) {
        op.added.forEach { deleteLocalPhoto(Uri.parse(it)) }
        outbox.remove(op.id); pending = outbox.all()
    }

    /** Volta a tentar uma operação recusada (depois de o utilizador corrigir no servidor, por exemplo). */
    fun retryPending(op: PendingOp) {
        outbox.update(op.copy(error = null)); pending = outbox.all(); syncNow()
    }

    // Um registo novo pode gerar leituras de odómetro e mudar lembretes: recarrega tudo.
    private fun afterChange(vehicleId: Int) {
        loadAll(vehicleId, force = true)
        refreshVehicles()
    }

    private fun friendly(e: Exception): String = when (e) {
        is ApiException -> e.message ?: "Erro"
        is java.net.UnknownHostException -> "Servidor não encontrado. Verifique o endereço e a ligação."
        is java.net.ConnectException -> "Não foi possível ligar ao servidor."
        is java.net.SocketTimeoutException -> "O servidor demorou demasiado a responder."
        is javax.net.ssl.SSLException -> "Erro de certificado HTTPS: ${e.message}"
        is java.net.MalformedURLException -> "Endereço inválido. Ex.: https://lubelogger.exemplo.pt"
        is org.json.JSONException -> "Resposta inválida do servidor."
        else -> e.message ?: e.javaClass.simpleName
    }
}
