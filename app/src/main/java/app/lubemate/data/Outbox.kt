package app.lubemate.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Operações feitas sem rede, à espera de serem enviadas para o servidor.
 * Ficam guardadas no telemóvel e são enviadas por ordem quando houver ligação.
 */
data class PendingOp(
    val id: Long,
    val type: String,            // "record" | "reminder"
    val action: String,          // "save" | "delete"
    val vehicleId: Int,
    val kind: RecordKind?,       // null nos lembretes
    val targetId: Int?,          // id no servidor (editar/apagar); null num registo novo
    val base: JSONObject?,       // JSON original do registo a editar (preserva anexos e campos)
    val fields: JSONObject,      // valores a enviar
    val kept: List<Attachment>,  // anexos do servidor a manter
    val added: List<String>,     // fotografias locais por enviar (URIs)
    val label: String,           // texto para mostrar na lista "Por enviar"
    val date: String,
    val amount: Double,
    val error: String? = null,   // recusa do servidor (precisa de ação do utilizador)
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("type", type).put("action", action)
        .put("vehicleId", vehicleId).put("kind", kind?.name).put("targetId", targetId).put("base", base)
        .put("fields", fields).put("kept", JSONArray().apply { kept.forEach { put(it.toJson()) } })
        .put("added", JSONArray(added)).put("label", label).put("date", date).put("amount", amount).put("error", error)

    companion object {
        fun fromJson(o: JSONObject) = PendingOp(
            id = o.getLong("id"), type = o.getString("type"), action = o.getString("action"),
            vehicleId = o.getInt("vehicleId"),
            kind = o.optString("kind").takeIf { it.isNotBlank() && it != "null" }?.let { RecordKind.valueOf(it) },
            targetId = if (o.isNull("targetId")) null else o.getInt("targetId"),
            base = o.optJSONObject("base"), fields = o.getJSONObject("fields"),
            kept = o.optJSONArray("kept")?.let { a ->
                (0 until a.length()).map { a.getJSONObject(it) }.map { Attachment(it.optString("name"), it.optString("location")) }
            } ?: emptyList(),
            added = o.optJSONArray("added")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
            label = o.optString("label"), date = o.optString("date"), amount = o.optDouble("amount", 0.0),
            error = if (o.isNull("error")) null else o.optString("error"),
        )
    }
}

class Outbox(context: Context) {
    private val sp = context.getSharedPreferences("outbox", Context.MODE_PRIVATE)

    @Synchronized fun all(): List<PendingOp> = runCatching {
        val a = JSONArray(sp.getString("ops", "[]"))
        (0 until a.length()).map { PendingOp.fromJson(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    @Synchronized private fun write(ops: List<PendingOp>) =
        sp.edit().putString("ops", JSONArray().apply { ops.forEach { put(it.toJson()) } }.toString()).commit()

    @Synchronized fun add(op: PendingOp) = write(all() + op)
    @Synchronized fun remove(id: Long) = write(all().filterNot { it.id == id })
    @Synchronized fun update(op: PendingOp) = write(all().map { if (it.id == op.id) op else it })
    @Synchronized fun clear() = write(emptyList())
}
