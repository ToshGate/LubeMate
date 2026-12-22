package app.lubemate.util

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Registo de diagnóstico (segundo o guia AppLog do projeto). Fica no armazenamento privado da app,
 * no máximo ~2 MB, e só sai do telemóvel se o utilizador o partilhar.
 * Nunca se registam chaves, segredos, valores de cabeçalhos, endereços do servidor nem dados do veículo:
 * a máscara abaixo é só uma rede de segurança.
 */
object AppLog {
    private const val APP = "lubemate"

    /** Só escreve em ficheiro enquanto for true (o logcat recebe sempre). */
    @Volatile var enabled: Boolean = true

    private const val MAX_BYTES = 1_000_000L
    private const val SELF = "AppLog"

    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "AppLog").apply { isDaemon = true } }
    private val timeFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    }

    // Valores de chaves, tokens, segredos e cabeçalhos de autenticação, em URLs, cabeçalhos e JSON simples.
    private val secrets = Regex(
        "(?i)(api[-_]?key|x-api-key|token|authorization|password|passwd|pw|secret|cf-access-client-(?:id|secret)|client[-_]?(?:id|secret))" +
            "(\"?\\s*[=:]\\s*\"?)([^&\\s\"]+)"
    )
    private val bearerOrBasic = Regex("(?i)\\b(Bearer|Basic)\\s+[A-Za-z0-9._~+/=-]{8,}")
    private val urls = Regex("(?i)\\bhttps?://[^\\s\"']+")

    /** Rede de segurança aplicada a tudo o que é escrito. */
    fun mask(text: String): String {
        // Primeiro "Basic …"/"Bearer …" (senão a regra seguinte tapava só a palavra e deixava o valor)
        var t = bearerOrBasic.replace(text) { it.groupValues[1] + " ***" }
        t = secrets.replace(t) { it.groupValues[1] + it.groupValues[2] + "***" }
        t = urls.replace(t, "<servidor>")
        return t
    }

    private var dir: File? = null
    private val current: File? get() = dir?.let { File(it, "$APP.log") }
    private val previous: File? get() = dir?.let { File(it, "$APP.old.log") }

    fun init(context: Context, enabled: Boolean) {
        this.enabled = enabled
        dir = File(context.filesDir, "logs").apply { mkdirs() }
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { writeNow(format("E", "Crash", "Falha não tratada em '${thread.name}'", error)) }
            previousHandler?.uncaughtException(thread, error)
        }
        val version = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).let { "${it.versionName} (${it.longVersionCode})" }
        }.getOrDefault("?")
        i(SELF, "Processo iniciado: $APP $version, ${Build.MANUFACTURER} ${Build.MODEL}, " +
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
    }

    /** Para testes na JVM: escreve diretamente numa pasta, sem Context. */
    fun initForTest(folder: File) { dir = folder.apply { mkdirs() }; enabled = true }

    fun d(tag: String, msg: String, error: Throwable? = null) { runCatching { Log.d(tag, msg, error) }; write("D", tag, msg, error) }
    fun i(tag: String, msg: String, error: Throwable? = null) { runCatching { Log.i(tag, msg, error) }; write("I", tag, msg, error) }
    fun w(tag: String, msg: String, error: Throwable? = null) { runCatching { Log.w(tag, msg, error) }; write("W", tag, msg, error) }
    fun e(tag: String, msg: String, error: Throwable? = null) { runCatching { Log.e(tag, msg, error) }; write("E", tag, msg, error) }

    private fun format(level: String, tag: String, msg: String, error: Throwable?): String {
        val stack = error?.let { runCatching { Log.getStackTraceString(it) }.getOrNull() ?: it.stackTraceToString() }
        // A hora fica fora da máscara; tudo o resto passa por ela.
        val body = buildString {
            append(level).append('/').append(tag).append(": ").append(msg)
            if (!stack.isNullOrBlank()) append('\n').append(stack.trimEnd())
        }
        return timeFormat.get()!!.format(Date()) + " " + mask(body) + "\n"
    }

    private fun write(level: String, tag: String, msg: String, error: Throwable?) {
        if (!enabled || dir == null) return
        val line = format(level, tag, msg, error)
        executor.execute { runCatching { writeNow(line) } }
    }

    @Synchronized
    private fun writeNow(line: String) {
        val file = current ?: return
        if (file.length() > MAX_BYTES) { previous?.delete(); file.renameTo(previous!!) }
        file.appendText(line)
    }

    /** Espera que as escritas pendentes terminem (usado nos testes e antes de exportar). */
    fun flush() { runCatching { executor.submit {}.get() } }

    fun sizeBytes(): Long = (current?.length() ?: 0L) + (previous?.length() ?: 0L)

    fun clear() { executor.execute { runCatching { synchronized(this) { current?.delete(); previous?.delete() } } } }

    /** Conteúdo completo (antigo + atual). */
    fun readAll(): String { flush(); return (previous?.takeIf { it.exists() }?.readText() ?: "") + (current?.takeIf { it.exists() }?.readText() ?: "") }

    @Synchronized
    fun exportFile(): File? {
        flush()
        val folder = dir ?: return null
        if (sizeBytes() == 0L) return null
        val out = File(folder, "$APP-registo.txt")
        out.delete()
        out.outputStream().use { o ->
            previous?.takeIf { it.exists() }?.inputStream()?.use { it.copyTo(o) }
            current?.takeIf { it.exists() }?.inputStream()?.use { it.copyTo(o) }
        }
        return out
    }

    /** Copia para Transferências/LubeMate. Devolve o nome ou null. */
    fun saveToDownloads(context: Context): String? {
        val source = exportFile() ?: return null
        val name = "$APP-registo-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/LubeMate")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
            resolver.openOutputStream(uri)!!.use { out -> source.inputStream().use { it.copyTo(out) } }
            name
        }.getOrNull()
    }
}
