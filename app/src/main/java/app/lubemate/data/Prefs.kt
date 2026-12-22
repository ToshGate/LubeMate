package app.lubemate.data

import android.content.Context

/** Guarda a ligação no armazenamento privado da app (sem backup para a cloud). */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("lubemate", Context.MODE_PRIVATE)

    fun load(): ServerConfig? {
        val url = sp.getString("url", null) ?: return null
        val rawKey = sp.getString("apiKey", "") ?: ""
        val rawUser = sp.getString("user", "") ?: ""
        val rawPass = sp.getString("pass", "") ?: ""
        val rawProxy = sp.getString("proxy", "") ?: ""
        val apiKey = Crypto.decrypt(rawKey) ?: return null
        val user = Crypto.decrypt(rawUser) ?: return null
        val pass = Crypto.decrypt(rawPass) ?: return null
        val proxyJson = Crypto.decrypt(rawProxy) ?: return null
        val proxy = runCatching { ProxyAuth.fromJson(org.json.JSONObject(proxyJson)) }.getOrDefault(ProxyAuth())
        val cfg = ServerConfig(url, apiKey = apiKey, username = user, password = pass, proxy = proxy)
        // A autenticação básica do proxy (NPM) da 3.1 foi retirada: apaga o que tenha ficado guardado
        if (sp.contains("proxyUser") || sp.contains("proxyPass")) sp.edit().remove("proxyUser").remove("proxyPass").apply()
        // Migração: versões anteriores guardavam as credenciais em texto simples
        if (listOf(rawKey, rawUser, rawPass, rawProxy).any { it.isNotEmpty() && !Crypto.isEncrypted(it) }) save(cfg)
        return cfg
    }

    /** O endereço do servidor fica em claro; chave API, utilizador e palavra-passe vão encriptados. */
    fun save(cfg: ServerConfig) = sp.edit()
        .putString("url", cfg.normalizedUrl)
        .putString("apiKey", Crypto.encrypt(cfg.apiKey))
        .putString("user", Crypto.encrypt(cfg.username))
        .putString("pass", Crypto.encrypt(cfg.password))
        // Autenticação do proxy (Client ID/Secret ou cabeçalhos): só neste telemóvel, encriptada
        .putString("proxy", if (cfg.proxy.enabled) Crypto.encrypt(cfg.proxy.toJson().toString()) else "")
        .apply()

    fun clear() = sp.edit().remove("url").remove("apiKey").remove("user").remove("pass")
        .remove("proxy").remove("proxyUser").remove("proxyPass").apply()

    var useMpg: Boolean
        get() = sp.getBoolean("useMpg", false)
        set(v) = sp.edit().putBoolean("useMpg", v).apply()

    var hideAutoOdometer: Boolean
        get() = sp.getBoolean("hideAutoOdometer", true)
        set(v) = sp.edit().putBoolean("hideAutoOdometer", v).apply()

    var notifyReminders: Boolean
        get() = sp.getBoolean("notifyReminders", true)
        set(v) = sp.edit().putBoolean("notifyReminders", v).apply()

    var askedNotifications: Boolean
        get() = sp.getBoolean("askedNotifications", false)
        set(v) = sp.edit().putBoolean("askedNotifications", v).apply()

    /** Último nível de urgência já notificado por lembrete ("veículo:lembrete" -> nível). */
    var notified: Map<String, Int>
        get() = runCatching {
            val o = org.json.JSONObject(sp.getString("notified", "{}")!!)
            o.keys().asSequence().associateWith { o.getInt(it) }
        }.getOrDefault(emptyMap())
        set(v) = sp.edit().putString("notified", org.json.JSONObject(v).toString()).apply()

    var loggingEnabled: Boolean
        get() = sp.getBoolean("logging_enabled", true)
        set(v) = sp.edit().putBoolean("logging_enabled", v).apply()

    var vehicleId: Int
        get() = sp.getInt("vehicleId", 0)
        set(v) = sp.edit().putInt("vehicleId", v).apply()

    var currency: String
        get() = sp.getString("currency", "€") ?: "€"
        set(v) = sp.edit().putString("currency", v).apply()
}
