package app.lubemate.data

import app.lubemate.util.AppLog
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProxyAuthModelTest {
    @Test fun cloudflareSendsBothHeaders() {
        val p = ProxyAuth(ProxyMode.CLOUDFLARE, " id.access ", " segredo ")
        assertEquals(listOf("CF-Access-Client-Id" to "id.access", "CF-Access-Client-Secret" to "segredo"), p.requestHeaders())
        assertNull(p.problem())
        assertTrue(ProxyAuth().requestHeaders().isEmpty())
    }

    @Test fun cloudflareNeedsIdAndSecret() {
        assertNotNull(ProxyAuth(ProxyMode.CLOUDFLARE, "", "x").problem())
        assertNotNull(ProxyAuth(ProxyMode.CLOUDFLARE, "x", "").problem())
        assertNotNull(ProxyAuth(ProxyMode.CLOUDFLARE, "com espaço", "x").problem())
    }

    @Test fun customHeadersRefuseWhatTheAppUses() {
        fun prob(n: String, v: String = "valor") = ProxyAuth(ProxyMode.CUSTOM, headers = listOf(ProxyHeader(n, v))).problem()
        assertNull(prob("X-Access-Token"))
        assertTrue(prob("Authorization")!!.contains("a app já o usa"))
        assertTrue(prob("x-api-key")!!.contains("a app já o usa"))
        assertTrue(prob("Content-Type")!!.contains("a app já o usa"))
        assertNotNull(prob("Com espaço"))
        assertNotNull(prob("Cabeçalho"))           // acento no nome
        assertNotNull(prob("X-Token", "valor€"))  // valor fora do ASCII visível
        assertNotNull(prob("X-Token", ""))
        val dup = ProxyAuth(ProxyMode.CUSTOM, headers = listOf(ProxyHeader("X-A", "1"), ProxyHeader("x-a", "2")))
        assertTrue(dup.problem()!!.contains("repetido"))
        val six = ProxyAuth(ProxyMode.CUSTOM, headers = (1..6).map { ProxyHeader("X-$it", "v") })
        assertNotNull(six.problem())
        assertNotNull(ProxyAuth(ProxyMode.CUSTOM).problem())
    }

    @Test fun jsonRoundTripAndDescribeWithoutValues() {
        val p = ProxyAuth(ProxyMode.CUSTOM, "id-x", "seg-x", listOf(ProxyHeader("X-Access-Token", "valor-secreto")))
        assertEquals(p, ProxyAuth.fromJson(JSONObject(p.toJson().toString())))
        assertEquals("1 cabeçalho(s)", p.describe())
        assertEquals("Cloudflare Access", p.copy(mode = ProxyMode.CLOUDFLARE).describe())
        assertEquals("Desligada", ProxyAuth().describe())
        assertFalse(p.describe().contains("valor-secreto"))
        assertEquals(ProxyAuth(), ProxyAuth.fromJson(null))
    }

    @Test fun logMaskHidesSecretsAndAddresses() {
        val line = "CF-Access-Client-Id: abc.access CF-Access-Client-Secret: 0123456789abcdef x-api-key=chave-exemplo " +
            "Authorization: Basic YWRtaW46eA== em https://exemplo.pt:8443/api/whoami?id=3 versão 3.2 em 120 ms"
        val m = AppLog.mask(line)
        listOf("abc.access", "0123456789abcdef", "chave-exemplo", "YWRtaW46eA==", "exemplo.pt").forEach { assertFalse(it, m.contains(it)) }
        assertTrue(m.contains("3.2") && m.contains("120 ms"))
    }

    @Test fun logPathDropsQueryAndIds() {
        assertEquals("/api/vehicle/gasrecords", logPath("/api/vehicle/gasrecords?vehicleId=3"))
        assertEquals("/api/vehicle/*/x", logPath("/api/vehicle/12/x"))
    }
}
