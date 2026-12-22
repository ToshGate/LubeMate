package app.lubemate.data

import android.content.Context
import java.io.File

/**
 * Cópia local das respostas do servidor, para a app abrir e mostrar dados sem rede.
 * Guarda o JSON tal como chegou; a leitura usa os mesmos conversores (Parse).
 */
class Cache(context: Context) {
    private val dir = File(context.filesDir, "cache").apply { mkdirs() }
    private val imgDir = File(context.filesDir, "cache/img").apply { mkdirs() }

    private fun file(name: String) = File(dir, name)

    fun put(name: String, json: String) = runCatching {
        val tmp = file("$name.tmp"); tmp.writeText(json); tmp.renameTo(file(name))
    }
    fun get(name: String): String? = file(name).takeIf { it.exists() }?.readText()

    /** Quando foi guardada (ms), ou null. */
    fun time(name: String): Long? = file(name).takeIf { it.exists() }?.lastModified()

    fun clear() { dir.deleteRecursively(); dir.mkdirs(); imgDir.mkdirs() }

    // Imagens (fotografia do veículo, miniaturas)
    private fun imgFile(key: String) = File(imgDir, key.hashCode().toUInt().toString(16) + ".img")
    fun putImage(key: String, bytes: ByteArray) = runCatching { imgFile(key).writeBytes(bytes) }
    fun getImage(key: String): ByteArray? = imgFile(key).takeIf { it.exists() }?.readBytes()

    companion object {
        const val VEHICLES = "vehicles.json"
        const val EXTRA_FIELDS = "extrafields.json"
        fun records(vehicleId: Int, kind: RecordKind) = "records_${vehicleId}_${kind.name}.json"
        fun reminders(vehicleId: Int) = "reminders_$vehicleId.json"
    }
}
