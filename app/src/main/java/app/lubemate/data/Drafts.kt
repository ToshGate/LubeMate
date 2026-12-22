package app.lubemate.data

import android.content.Context
import org.json.JSONObject

/**
 * Rascunhos de registos e lembretes ainda não guardados no servidor.
 * Ficam no armazenamento privado da app, por isso sobrevivem ao fecho da app.
 */
class Drafts(context: Context) {
    private val sp = context.getSharedPreferences("drafts", Context.MODE_PRIVATE)

    fun all(): Map<String, JSONObject> = sp.all.mapNotNull { (k, v) ->
        runCatching { k to JSONObject(v as String) }.getOrNull()
    }.toMap()

    fun put(key: String, json: JSONObject) = sp.edit().putString(key, json.toString()).apply()
    fun remove(key: String) = sp.edit().remove(key).apply()

    companion object {
        /** Um rascunho por veículo e tipo para registos novos, e um por registo existente em edição. */
        fun recordKey(vehicleId: Int, kind: RecordKind, recordId: Int?) = "v$vehicleId-${kind.name}-${recordId ?: "new"}"
        fun reminderKey(vehicleId: Int, reminderId: Int?) = "v$vehicleId-REMINDER-${reminderId ?: "new"}"
    }
}
