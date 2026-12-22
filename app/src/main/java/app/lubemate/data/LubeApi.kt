package app.lubemate.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import app.lubemate.util.AppLog

/**
 * Ligação ao servidor. A app autentica-se no LubeLogger com chave API (recomendado) ou utilizador/palavra-passe;
 * `proxy` é a autenticação opcional do proxy à frente dele (Cloudflare Access ou cabeçalhos próprios).
 */
data class ServerConfig(
    val baseUrl: String,
    val apiKey: String = "",
    val username: String = "",
    val password: String = "",
    val proxy: ProxyAuth = ProxyAuth(),
) {
    val normalizedUrl: String get() = baseUrl.trim().trimEnd('/')
}

/**
 * Erro de um pedido. `blockedByProxy` indica que a resposta não veio do LubeLogger, mas de um proxy
 * ou de uma página de login à frente dele: nesse caso as credenciais da app não estão em causa.
 */
class ApiException(message: String, val code: Int = 0, val blockedByProxy: Boolean = false) : IOException(message)

/** Tipos de registo suportados pela API do LubeLogger. */
enum class RecordKind(val path: String, val label: String, val hasOdometer: Boolean, val hasDescription: Boolean) {
    FUEL("gasrecords", "Combustível", true, false),
    SERVICE("servicerecords", "Manutenção", true, true),
    REPAIR("repairrecords", "Reparações", true, true),
    UPGRADE("upgraderecords", "Melhorias", true, true),
    TAX("taxrecords", "Impostos", false, true),
    ODOMETER("odometerrecords", "Odómetro", true, false),
}

data class Vehicle(
    val id: Int,
    val year: String,
    val make: String,
    val model: String,
    val licensePlate: String,
    val imageLocation: String,
    val isElectric: Boolean,
    val useHours: Boolean,
    val soldDate: String,
) {
    val title: String get() = listOf(year, make, model).filter { it.isNotBlank() && it != "0" }.joinToString(" ")
}

data class Reminder(
    val id: Int,
    val description: String,
    val urgency: String,
    val metric: String,
    val dueDate: String,
    val dueOdometer: String,
    val notes: String,
    val tags: String = "",
) {
    val urgencyRank: Int get() = when (urgency) {
        "PastDue" -> 0; "VeryUrgent" -> 1; "Urgent" -> 2; else -> 3
    }
}

data class VehicleSummary(
    val vehicle: Vehicle,
    val lastOdometer: Int,
    val pastDue: Int,
    val veryUrgent: Int,
    val urgent: Int,
    val notUrgent: Int,
    val nextReminder: Reminder?,
    val costs: Map<RecordKind, Pair<Int, Double>>,
) {
    val totalCost: Double get() = costs.values.sumOf { it.second }
}

/** Registo genérico. `raw` guarda o JSON original para preservar anexos e campos extra ao editar. */
data class Record(
    val kind: RecordKind,
    val id: Int,
    val date: String,
    val odometer: String,
    val description: String,
    val cost: Double,
    val notes: String,
    val tags: String,
    val fuelConsumed: String = "",
    val fuelEconomy: String = "",
    val isFillToFull: Boolean = true,
    val missedFuelUp: Boolean = false,
    val raw: JSONObject,
) {
    val files: List<Attachment> get() = raw.optJSONArray("files")?.let { a ->
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { Attachment(it.optString("name"), it.optString("location")) }
    } ?: emptyList()

    /** Campos personalizados preenchidos neste registo. */
    val extraFields: List<ExtraFieldValue> get() = raw.optJSONArray("extraFields")?.let { a ->
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map {
            ExtraFieldValue(it.optString("name"), it.optString("value"), it.optBoolean("isRequired"),
                ExtraFieldDef.typeOf(it.optString("fieldType")))
        }
    } ?: emptyList()

    /** Fotografias e documentos reais (exclui as ligações internas a outros registos). */
    val photos: List<Attachment> get() = files.filterNot { it.isRecordLink }

    /** Leitura de quilómetros criada automaticamente pelo servidor a partir de outro registo. */
    val isAutoOdometer: Boolean get() = kind == RecordKind.ODOMETER &&
        (files.any { it.isRecordLink } || notes.startsWith("Auto Insert From"))
}

/** Anexo guardado no servidor (fotografia ou documento). */
data class Attachment(val name: String, val location: String) {
    /** O LubeLogger liga registos entre si com anexos do tipo "::GasRecord:123". */
    val isRecordLink: Boolean get() = location.startsWith("::")
    val isImage: Boolean get() = location.substringAfterLast('.').lowercase() in setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "bmp")
    fun toJson(): JSONObject = JSONObject().put("name", name).put("location", location).put("isPending", false)
}

class LubeApi(private val cfg: ServerConfig) {

    private fun basic(user: String, pass: String) =
        "Basic " + java.util.Base64.getEncoder().encodeToString("$user:$pass".toByteArray())

    /** Autenticação da app no LubeLogger (não muda com o proxy). */
    private val appHeaders: List<Pair<String, String>> = when {
        cfg.apiKey.isNotBlank() -> listOf("x-api-key" to cfg.apiKey.trim())
        cfg.username.isNotBlank() -> listOf("Authorization" to basic(cfg.username, cfg.password))
        else -> emptyList()
    }

    /** Todos os cabeçalhos de autenticação: os da app mais os do proxy. Vão em todos os pedidos ao servidor. */
    private val authHeaders: List<Pair<String, String>> = appHeaders + cfg.proxy.requestHeaders()

    private fun HttpURLConnection.applyAuth() = authHeaders.forEach { (k, v) -> setRequestProperty(k, v) }

    private val base: URL = URL(cfg.normalizedUrl)
    private fun URL.effectivePort() = if (port == -1) defaultPort else port

    // ---------- Recusa pelo proxy ----------

    private enum class Expect { JSON, IMAGE }

    /** Mensagem quando o pedido foi travado antes de chegar ao LubeLogger (não culpa as credenciais da app). */
    fun proxyMessage(): String = when (cfg.proxy.mode) {
        ProxyMode.CLOUDFLARE -> "A Cloudflare Access recusou o pedido antes de chegar ao LubeLogger. " +
            "Confirme o Client ID e o Client Secret do service token na Autenticação do proxy."
        ProxyMode.CUSTOM -> "O proxy recusou o pedido antes de chegar ao LubeLogger. " +
            "Confirme os cabeçalhos na Autenticação do proxy."
        ProxyMode.NONE -> "O pedido foi bloqueado antes de chegar ao LubeLogger, por um proxy ou uma página de login " +
            "(por exemplo, a Cloudflare Access). Se o servidor está protegido, configure a Autenticação do proxy."
    }

    private fun blocked(code: Int) = ApiException(proxyMessage(), code, blockedByProxy = true)

    /** O LubeLogger responde 401 sempre com "WWW-Authenticate: Basic", sem realm (confirmado no servidor real). */
    private fun isLubeLoggerChallenge(conn: HttpURLConnection): Boolean =
        conn.getHeaderField("WWW-Authenticate")?.trim()?.equals("Basic", ignoreCase = true) == true

    /** Os erros do LubeLogger vêm em JSON com "message" (ex.: 403 {"success":false,"message":"Access Denied"}). */
    private fun lubeLoggerMessage(text: String): String? = errorMessage(text)

    /**
     * Um redirecionamento é do proxy quando vai para outro anfitrião ou porta, passa por /cdn-cgi/access
     * (Cloudflare Access) ou sai do caminho base do servidor.
     */
    private fun isProxyRedirect(conn: HttpURLConnection): Boolean {
        val location = conn.getHeaderField("Location") ?: return true
        val target = runCatching { URL(conn.url, location) }.getOrNull() ?: return true
        return !target.host.equals(base.host, true) ||
            target.effectivePort() != base.effectivePort() ||
            target.path.contains("/cdn-cgi/access", true) ||
            !target.path.startsWith(base.path.trimEnd('/'))
    }

    private fun isHtml(conn: HttpURLConnection, text: String) =
        conn.contentType?.contains("html", true) == true || text.trimStart().startsWith("<")

    /** Analisa a resposta e lança o erro certo. `text` é o corpo já lido (vazio para imagens). */
    private fun check(conn: HttpURLConnection, code: Int, text: String, expect: Expect) {
        when {
            code in 300..399 -> throw if (isProxyRedirect(conn)) blocked(code)
                else ApiException("O LubeLogger redirecionou o pedido, provavelmente para a página de login. " +
                    "Confirme o endereço e a chave API.", code)
            code == 401 -> throw if (isLubeLoggerChallenge(conn) || lubeLoggerMessage(text) != null) {
                ApiException(if (cfg.apiKey.isNotBlank()) "O LubeLogger recusou a chave API (401)." else "O LubeLogger recusou o utilizador ou a palavra-passe (401).", code)
            } else blocked(code)
            code == 403 -> throw lubeLoggerMessage(text)?.let {
                ApiException("O LubeLogger recusou a operação (403): sem permissão na chave API. ($it)", code)
            } ?: blocked(code)
            code !in 200..299 -> throw ApiException(errorMessage(text) ?: "Erro do servidor ($code).", code)
            // Sucesso, mas em HTML: é a página de um proxy ou de login, não a API do LubeLogger
            expect == Expect.JSON && isHtml(conn, text) -> throw blocked(code)
            expect == Expect.IMAGE && conn.contentType?.contains("html", true) == true -> throw blocked(code)
        }
    }

    /** Linha do registo: método, endpoint (sem parâmetros nem endereço), código e tempo. */
    private fun logRequest(method: String, path: String, code: Int, t0: Long, e: ApiException?) {
        val ms = System.currentTimeMillis() - t0
        val what = "$method ${logPath(path)} → $code em $ms ms"
        when {
            e?.blockedByProxy == true -> AppLog.w("Net", "$what (recusado pelo proxy; autenticação do proxy: ${cfg.proxy.describe()})")
            e != null -> AppLog.w("Net", "$what (erro do LubeLogger)")
            else -> AppLog.d("Net", what)
        }
    }

    private fun url(path: String, query: Map<String, Any?> = emptyMap()): URL {
        val q = query.filterValues { it != null }.entries.joinToString("&") {
            "${it.key}=${URLEncoder.encode(it.value.toString(), "UTF-8")}"
        }
        return URL(cfg.normalizedUrl + path + if (q.isNotEmpty()) "?$q" else "")
    }

    private suspend fun call(method: String, path: String, query: Map<String, Any?> = emptyMap(), body: JSONObject? = null): String =
        withContext(Dispatchers.IO) {
            val t0 = System.currentTimeMillis()
            val conn = url(path, query).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = method
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                conn.instanceFollowRedirects = false
                conn.setRequestProperty("Accept", "application/json")
                // Respostas com números como números e datas em yyyy-MM-dd, independentes do locale do servidor.
                conn.setRequestProperty("culture-invariant", "true")
                conn.applyAuth()
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    conn.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                val code = conn.responseCode
                val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() } ?: ""
                try { check(conn, code, text, Expect.JSON) } catch (e: ApiException) { logRequest(method, path, code, t0, e); throw e }
                logRequest(method, path, code, t0, null)
                text
            } catch (e: ApiException) { throw e
            } catch (e: IOException) {
                AppLog.w("Net", "$method ${logPath(path)} falhou: ${e.javaClass.simpleName}") // sem a mensagem: inclui o endereço
                throw e
            } finally {
                conn.disconnect()
            }
        }

    private fun errorMessage(text: String): String? = runCatching {
        JSONObject(text).optString("message").takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun checkOperation(text: String) {
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return
        if (obj.has("success") && !obj.optBoolean("success")) {
            throw ApiException(obj.optString("message").ifBlank { "A operação falhou." })
        }
    }

    // ---------- Leitura ----------

    suspend fun whoAmI(): String {
        val o = JSONObject(call("GET", "/api/whoami"))
        return o.s("username")
    }

    // Cada leitura tem duas partes: o JSON em bruto (guardado em cache para uso sem rede) e a conversão.

    /** JSON dos veículos: /api/vehicle/info, ou /api/vehicles em servidores antigos. */
    suspend fun vehiclesJson(): String = try {
        call("GET", "/api/vehicle/info")
    } catch (e: ApiException) {
        if (e.code == 404) call("GET", "/api/vehicles") else throw e
    }

    suspend fun recordsJson(kind: RecordKind, vehicleId: Int, useMpg: Boolean): String {
        val q = mutableMapOf<String, Any?>("vehicleId" to vehicleId)
        if (kind == RecordKind.FUEL && useMpg) q["useMPG"] = true
        return call("GET", "/api/vehicle/${kind.path}", q)
    }

    suspend fun remindersJson(vehicleId: Int): String = call("GET", "/api/vehicle/reminders", mapOf("vehicleId" to vehicleId))

    suspend fun extraFieldsJson(): String = call("GET", "/api/extrafields")

    suspend fun vehicles(): List<VehicleSummary> = Parse.vehicles(vehiclesJson())
    suspend fun records(kind: RecordKind, vehicleId: Int, useMpg: Boolean): List<Record> =
        Parse.records(kind, recordsJson(kind, vehicleId, useMpg))
    suspend fun reminders(vehicleId: Int): List<Reminder> = Parse.reminders(remindersJson(vehicleId))
    suspend fun extraFields(): Map<RecordKind, List<ExtraFieldDef>> = Parse.extraFields(extraFieldsJson())

    /** Bytes de uma imagem do servidor; null se não existir. Lança IOException sem rede ou se o proxy a recusar. */
    suspend fun imageBytes(path: String): ByteArray? = withContext(Dispatchers.IO) {
        if (path.isBlank() || path.contains("noimage") || path.startsWith("::")) return@withContext null
        val u = if (path.startsWith("http")) URL(path) else URL(cfg.normalizedUrl + "/" + path.trimStart('/'))
        val t0 = System.currentTimeMillis()
        val conn = u.openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = false
        // Credenciais (da app e do proxy) só seguem para o próprio servidor, nunca para outro anfitrião
        if (u.host.equals(base.host, true) && u.effectivePort() == base.effectivePort()) conn.applyAuth()
        conn.connectTimeout = 10_000
        try {
            val code = conn.responseCode
            if (code == 404) return@withContext null
            val err = if (code in 200..299) "" else conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
            try { check(conn, code, err, Expect.IMAGE) } catch (e: ApiException) { logRequest("GET", "/imagem", code, t0, e); throw e }
            conn.inputStream.use { it.readBytes() }
        } finally { conn.disconnect() }
    }

    /** Descarrega uma imagem do servidor, reduzida para caber em `maxDim` píxeis. */
    suspend fun image(path: String, maxDim: Int = 1280): Bitmap? =
        runCatching { imageBytes(path)?.let { decodeScaled(it, maxDim) } }.getOrNull()

    /** Envia ficheiros para /api/documents/upload e devolve os anexos criados. */
    suspend fun upload(files: List<Pair<String, ByteArray>>): List<Attachment> = withContext(Dispatchers.IO) {
        val boundary = "----LubeMate" + System.currentTimeMillis()
        val t0 = System.currentTimeMillis()
        val conn = url("/api/documents/upload").openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.requestMethod = "POST"; conn.doOutput = true
            conn.connectTimeout = 15_000; conn.readTimeout = 120_000
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            conn.setRequestProperty("culture-invariant", "true")
            conn.applyAuth()
            val body = java.io.ByteArrayOutputStream().also { out ->
                files.forEach { (name, data) ->
                    out.write("--$boundary\r\n".toByteArray())
                    out.write("Content-Disposition: form-data; name=\"documents\"; filename=\"${name.replace("\"", "")}\"\r\n".toByteArray())
                    out.write("Content-Type: ${if (name.endsWith(".png")) "image/png" else "image/jpeg"}\r\n\r\n".toByteArray())
                    out.write(data)
                    out.write("\r\n".toByteArray())
                }
                out.write("--$boundary--\r\n".toByteArray())
            }.toByteArray()
            conn.setFixedLengthStreamingMode(body.size)
            conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            try { check(conn, code, text, Expect.JSON) } catch (e: ApiException) {
                logRequest("POST", "/api/documents/upload", code, t0, e)
                throw if (e.blockedByProxy || code == 401 || code == 403) e
                else ApiException(errorMessage(text) ?: "Falha ao enviar fotografias ($code).", code)
            }
            logRequest("POST", "/api/documents/upload", code, t0, null)
            JSONArray(text).objects().map { Attachment(it.s("name"), it.s("location")) }
        } finally { conn.disconnect() }
    }

    // ---------- Lembretes ----------

    suspend fun saveReminder(vehicleId: Int, reminder: Reminder?, fields: Map<String, Any>) {
        val body = JSONObject()
        fields.forEach { (k, v) -> body.put(k, v) }
        val text = if (reminder == null) {
            call("POST", "/api/vehicle/reminders/add", mapOf("vehicleId" to vehicleId), body)
        } else {
            body.put("id", reminder.id.toString())
            call("PUT", "/api/vehicle/reminders/update", body = body)
        }
        checkOperation(text)
    }

    suspend fun deleteReminder(id: Int) {
        checkOperation(call("DELETE", "/api/vehicle/reminders/delete", mapOf("id" to id)))
    }

    // ---------- Escrita ----------

    /**
     * Cria (record == null) ou atualiza um registo. Ao atualizar, parte do JSON original
     * para que anexos (files) e campos extra não sejam apagados pelo servidor.
     */
    suspend fun saveRecord(kind: RecordKind, vehicleId: Int, record: Record?, fields: Map<String, Any>) {
        val body = if (record != null) JSONObject(record.raw.toString()) else JSONObject()
        if (record == null) {
            body.put("extraFields", JSONArray())
            body.put("files", JSONArray())
        }
        fields.forEach { (k, v) -> body.put(k, v) }
        // Campos só de leitura que o servidor não espera receber.
        body.remove("fuelEconomy"); body.remove("vehicleId"); body.remove("distanceTraveled")
        val text = if (record == null) {
            call("POST", "/api/vehicle/${kind.path}/add", mapOf("vehicleId" to vehicleId), body)
        } else {
            body.put("id", record.id.toString())
            call("PUT", "/api/vehicle/${kind.path}/update", body = body)
        }
        checkOperation(text)
    }

    suspend fun deleteRecord(kind: RecordKind, id: Int) {
        checkOperation(call("DELETE", "/api/vehicle/${kind.path}/delete", mapOf("id" to id)))
    }

}

/** Conversão das respostas JSON da API (também usada para ler a cache). */
object Parse {
    fun vehicles(text: String): List<VehicleSummary> {
        val arr = JSONArray(text).objects()
        // /api/vehicles devolve veículos simples; /api/vehicle/info devolve-os dentro de "vehicleData"
        if (arr.none { it.has("vehicleData") }) {
            return arr.map { VehicleSummary(vehicle(it), 0, 0, 0, 0, 0, null, emptyMap()) }
        }
        return arr.map { o ->
            VehicleSummary(
                vehicle = vehicle(o.optJSONObject("vehicleData") ?: JSONObject()),
                lastOdometer = o.optInt("lastReportedOdometer"),
                pastDue = o.optInt("pastDueReminderCount"),
                veryUrgent = o.optInt("veryUrgentReminderCount"),
                urgent = o.optInt("urgentReminderCount"),
                notUrgent = o.optInt("notUrgentReminderCount"),
                nextReminder = o.optJSONObject("nextReminder")?.let(::reminder)?.takeIf { it.description.isNotBlank() },
                costs = mapOf(
                    RecordKind.SERVICE to (o.optInt("serviceRecordCount") to o.optDouble("serviceRecordCost", 0.0)),
                    RecordKind.REPAIR to (o.optInt("repairRecordCount") to o.optDouble("repairRecordCost", 0.0)),
                    RecordKind.UPGRADE to (o.optInt("upgradeRecordCount") to o.optDouble("upgradeRecordCost", 0.0)),
                    RecordKind.TAX to (o.optInt("taxRecordCount") to o.optDouble("taxRecordCost", 0.0)),
                    RecordKind.FUEL to (o.optInt("gasRecordCount") to o.optDouble("gasRecordCost", 0.0)),
                ),
            )
        }.sortedWith(compareBy({ it.vehicle.soldDate.isNotBlank() }, { it.vehicle.title }))
    }

    fun records(kind: RecordKind, text: String): List<Record> =
        JSONArray(text).objects().map { record(kind, it) }
            .sortedWith(compareByDescending<Record> { it.date }.thenByDescending { it.odometer.toIntOrNull() ?: 0 })

    fun record(kind: RecordKind, o: JSONObject) = Record(
        kind = kind,
        id = o.s("id").toIntOrNull() ?: 0,
        date = o.s("date"),
        odometer = o.s("odometer"),
        description = o.s("description"),
        cost = o.s("cost").toDoubleOrNull() ?: 0.0,
        notes = o.s("notes"),
        tags = o.s("tags"),
        fuelConsumed = o.s("fuelConsumed"),
        fuelEconomy = o.s("fuelEconomy"),
        isFillToFull = o.s("isFillToFull").equals("true", true),
        missedFuelUp = o.s("missedFuelUp").equals("true", true),
        raw = o,
    )

    fun reminders(text: String): List<Reminder> = JSONArray(text).objects().map(::reminder).sortedBy { it.urgencyRank }

    /** Campos personalizados configurados no LubeLogger, por tipo de registo. */
    fun extraFields(text: String): Map<RecordKind, List<ExtraFieldDef>> {
        val byType = mapOf(
            "GasRecord" to RecordKind.FUEL, "ServiceRecord" to RecordKind.SERVICE, "RepairRecord" to RecordKind.REPAIR,
            "UpgradeRecord" to RecordKind.UPGRADE, "TaxRecord" to RecordKind.TAX, "OdometerRecord" to RecordKind.ODOMETER,
        )
        return JSONArray(text).objects().mapNotNull { o ->
            val kind = byType[o.s("recordType")] ?: return@mapNotNull null
            kind to (o.optJSONArray("extraFields")?.objects().orEmpty().map { f ->
                ExtraFieldDef(f.s("name"), f.s("isRequired").equals("true", true), ExtraFieldDef.typeOf(f.s("fieldType")))
            })
        }.toMap()
    }

    fun vehicle(o: JSONObject) = Vehicle(
        id = o.optInt("id"),
        year = o.s("year"),
        make = o.s("make"),
        model = o.s("model"),
        licensePlate = o.s("licensePlate"),
        imageLocation = o.s("imageLocation"),
        isElectric = o.s("isElectric").equals("true", true),
        useHours = o.s("useHours").equals("true", true),
        soldDate = o.s("soldDate"),
    )

    fun reminder(o: JSONObject) = Reminder(
        id = o.s("id").toIntOrNull() ?: 0,
        description = o.s("description"),
        urgency = o.s("urgency"),
        metric = o.s("metric"),
        dueDate = o.s("dueDate"),
        dueOdometer = o.s("dueOdometer"),
        notes = o.s("notes"),
        tags = o.s("tags"),
    )
}

/** Tipos de campo personalizado do LubeLogger (a ordem corresponde ao valor numérico no servidor). */
enum class ExtraFieldType { Text, Number, Decimal, Date, Time, Location }

data class ExtraFieldDef(val name: String, val required: Boolean, val type: ExtraFieldType) {
    companion object {
        fun typeOf(s: String): ExtraFieldType =
            s.toIntOrNull()?.let { ExtraFieldType.entries.getOrNull(it) }
                ?: ExtraFieldType.entries.firstOrNull { it.name.equals(s, true) } ?: ExtraFieldType.Text
    }
}

/** Valor de um campo personalizado num registo. */
data class ExtraFieldValue(val name: String, val value: String, val required: Boolean, val type: ExtraFieldType) {
    fun toJson(): JSONObject = JSONObject().put("name", name).put("value", value)
        .put("isRequired", required).put("fieldType", type.ordinal)
}

/** Caminho para o registo: só o endpoint, sem endereço do servidor nem parâmetros (ids, nomes). */
fun logPath(path: String): String = path.substringBefore('?').replace(Regex("/\\d+(?=/|$)"), "/*")

fun decodeScaled(bytes: ByteArray, maxDim: Int): Bitmap? {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    var sample = 1
    while (o.outWidth / (sample * 2) >= maxDim || o.outHeight / (sample * 2) >= maxDim) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

private fun JSONObject.s(key: String): String =
    if (!has(key) || isNull(key)) "" else optString(key, "").let { if (it.endsWith(".0")) it.dropLast(2) else it }

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
