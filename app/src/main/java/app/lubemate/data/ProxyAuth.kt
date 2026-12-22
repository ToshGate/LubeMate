package app.lubemate.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Autenticação de um proxy à frente do LubeLogger (Cloudflare Access, Authelia, Authentik, nginx...).
 * É independente da autenticação da própria app (chave API em x-api-key ou utilizador em Authorization),
 * que continua igual: estes cabeçalhos juntam-se aos da app em todos os pedidos ao servidor.
 */
enum class ProxyMode { NONE, CLOUDFLARE, CUSTOM }

data class ProxyHeader(val name: String, val value: String)

data class ProxyAuth(
    val mode: ProxyMode = ProxyMode.NONE,
    val cfClientId: String = "",
    val cfClientSecret: String = "",
    val headers: List<ProxyHeader> = emptyList(),
) {
    val enabled: Boolean get() = mode != ProxyMode.NONE

    /** Cabeçalhos a juntar a cada pedido. */
    fun requestHeaders(): List<Pair<String, String>> = when (mode) {
        ProxyMode.NONE -> emptyList()
        ProxyMode.CLOUDFLARE -> listOf(CF_ID to cfClientId.trim(), CF_SECRET to cfClientSecret.trim())
        ProxyMode.CUSTOM -> headers.map { it.name.trim() to it.value.trim() }
    }

    /** Problema de configuração em pt-PT, ou null se estiver tudo certo. */
    fun problem(): String? = when (mode) {
        ProxyMode.NONE -> null
        ProxyMode.CLOUDFLARE -> when {
            cfClientId.isBlank() -> "Indique o Client ID do service token."
            cfClientSecret.isBlank() -> "Indique o Client Secret do service token."
            !isVisibleAscii(cfClientId.trim()) || !isVisibleAscii(cfClientSecret.trim()) ->
                "O Client ID e o Client Secret só podem ter caracteres simples (sem acentos nem espaços)."
            else -> null
        }
        ProxyMode.CUSTOM -> customProblem()
    }

    private fun customProblem(): String? {
        if (headers.isEmpty()) return "Acrescente pelo menos um cabeçalho."
        if (headers.size > MAX_HEADERS) return "No máximo $MAX_HEADERS cabeçalhos."
        val seen = mutableSetOf<String>()
        headers.forEachIndexed { i, h ->
            val n = h.name.trim()
            val pos = "Cabeçalho ${i + 1}"
            when {
                n.isEmpty() -> return "$pos: falta o nome."
                !n.all(::isTokenChar) -> return "$pos: o nome só pode ter letras sem acentos, algarismos e - _ ."
                n.lowercase() in RESERVED -> return "$pos: «$n» não pode ser usado, porque a app já o usa para se ligar ao LubeLogger."
                !seen.add(n.lowercase()) -> return "$pos: o nome «$n» está repetido."
                h.value.trim().isEmpty() -> return "$pos: falta o valor."
                !h.value.trim().all { it in ' '..'~' } -> return "$pos: o valor só pode ter caracteres simples (sem acentos)."
            }
        }
        return null
    }

    /** Texto para o registo de diagnóstico: diz o modo, nunca os valores. */
    fun describe(): String = when (mode) {
        ProxyMode.NONE -> "Desligada"
        ProxyMode.CLOUDFLARE -> "Cloudflare Access"
        ProxyMode.CUSTOM -> "${headers.size} cabeçalho(s)"
    }

    fun toJson(): JSONObject = JSONObject()
        .put("mode", mode.name)
        .put("cfClientId", cfClientId)
        .put("cfClientSecret", cfClientSecret)
        .put("headers", JSONArray().apply { headers.forEach { put(JSONObject().put("name", it.name).put("value", it.value)) } })

    companion object {
        const val CF_ID = "CF-Access-Client-Id"
        const val CF_SECRET = "CF-Access-Client-Secret"
        const val MAX_HEADERS = 5

        /**
         * Cabeçalhos que a app já usa (autenticação própria e o próprio pedido HTTP).
         * Authorization é recusado sempre: a app usa-o no modo utilizador/palavra-passe.
         */
        val RESERVED = setOf(
            "authorization", "x-api-key", "culture-invariant",
            "host", "content-length", "content-type", "transfer-encoding", "connection", "accept",
        )

        fun fromJson(o: JSONObject?): ProxyAuth {
            o ?: return ProxyAuth()
            return ProxyAuth(
                mode = runCatching { ProxyMode.valueOf(o.optString("mode", "NONE")) }.getOrDefault(ProxyMode.NONE),
                cfClientId = o.optString("cfClientId"),
                cfClientSecret = o.optString("cfClientSecret"),
                headers = o.optJSONArray("headers")?.let { a ->
                    (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { ProxyHeader(it.optString("name"), it.optString("value")) }
                } ?: emptyList(),
            )
        }

        /** Caracteres permitidos num nome de cabeçalho HTTP (token, RFC 9110). */
        fun isTokenChar(c: Char) = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "!#$%&'*+-.^_`|~"
        private fun isVisibleAscii(s: String) = s.all { it in '!'..'~' }
    }
}
