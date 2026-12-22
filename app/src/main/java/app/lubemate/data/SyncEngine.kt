package app.lubemate.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** Envia para o servidor as operações feitas sem rede, por ordem. */
class SyncEngine(private val context: Context) {
    private val outbox = Outbox(context)

    enum class Result { DONE, NO_NETWORK }

    suspend fun run(api: LubeApi): Result {
        for (op in outbox.all()) {
            if (op.error != null) continue // recusada pelo servidor: espera decisão do utilizador
            try {
                send(api, op)
                outbox.remove(op.id)
                op.added.forEach { PhotoUtil.deleteLocal(context, Uri.parse(it)) }
            } catch (e: ApiException) {
                // Proxy a recusar ou credenciais: não é um problema do registo; tenta mais tarde
                if (e.blockedByProxy || e.code == 401) return Result.NO_NETWORK
                outbox.update(op.copy(error = e.message ?: "Recusado pelo servidor"))
            } catch (e: IOException) {
                return Result.NO_NETWORK
            }
        }
        return Result.DONE
    }

    private suspend fun send(api: LubeApi, op: PendingOp) {
        val fields = op.fields.toMap()
        when {
            op.type == "record" && op.action == "save" -> {
                val kind = op.kind!!
                val uploaded = if (op.added.isEmpty()) emptyList() else {
                    val payload = withContext(Dispatchers.IO) {
                        op.added.mapIndexed { i, u -> "foto_${op.id}_$i.jpg" to PhotoUtil.compress(context, Uri.parse(u)) }
                    }
                    api.upload(payload)
                }
                val files = JSONArray().apply { (op.kept + uploaded).forEach { put(it.toJson()) } }
                val record = op.base?.let { Parse.record(kind, it) }
                api.saveRecord(kind, op.vehicleId, record, fields + ("files" to files))
            }
            op.type == "record" && op.action == "delete" -> api.deleteRecord(op.kind!!, op.targetId!!)
            op.type == "reminder" && op.action == "save" -> {
                val r = op.targetId?.let { Reminder(it, "", "", "", "", "", "") }
                api.saveReminder(op.vehicleId, r, fields)
            }
            op.type == "reminder" && op.action == "delete" -> api.deleteReminder(op.targetId!!)
        }
    }
}

fun JSONObject.toMap(): Map<String, Any> = keys().asSequence().associateWith { get(it) }
