package app.lubemate.data

import app.lubemate.util.AppLog
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Contra o LubeLogger real com a imitação da Cloudflare Access (scripts/fake_access.py) à frente.
 * Variáveis: PROXY_URL (8081, 401 em HTML), PROXY_REDIRECT_URL (8082, redireciona), PROXY_LOGIN_URL (8083, página de login),
 * LUBE_KEY (chave Editor), LUBE_VIEWER_KEY (chave só de leitura), CF_ID, CF_SECRET, CUSTOM_HEADER, CUSTOM_VALUE.
 * Sem elas, os testes são ignorados.
 */
class ProxyAuthIntegrationTest {
    private val env = System.getenv()
    private val proxyUrl = env["PROXY_URL"].orEmpty()
    private val redirectUrl = env["PROXY_REDIRECT_URL"].orEmpty()
    private val loginUrl = env["PROXY_LOGIN_URL"].orEmpty()
    private val key = env["LUBE_KEY"].orEmpty()
    private val viewerKey = env["LUBE_VIEWER_KEY"].orEmpty()
    private val cf = ProxyAuth(ProxyMode.CLOUDFLARE, env["CF_ID"].orEmpty(), env["CF_SECRET"].orEmpty())
    private val custom = ProxyAuth(ProxyMode.CUSTOM, headers = listOf(ProxyHeader(env["CUSTOM_HEADER"].orEmpty(), env["CUSTOM_VALUE"].orEmpty())))

    @Before fun needsServers() = assumeTrue("Sem PROXY_URL: testes de integração ignorados", proxyUrl.isNotBlank())

    private fun api(url: String = proxyUrl, proxy: ProxyAuth = cf, apiKey: String = key) =
        LubeApi(ServerConfig(url, apiKey = apiKey, proxy = proxy))

    private suspend fun blocked(block: suspend () -> Unit): ApiException {
        val e = runCatching { block() }.exceptionOrNull()
        assertTrue("esperava ApiException, veio $e", e is ApiException)
        return e as ApiException
    }

    @Test fun rightTokenPassesForReadWriteUploadAndImages() = runTest {
        val a = api()
        assertEquals("editor", a.whoAmI())
        val v = a.vehicles().first { it.vehicle.make == "Marca" }.vehicle
        // escrita e leitura de volta
        a.saveRecord(RecordKind.SERVICE, v.id, null, mapOf("date" to "2026-12-11", "odometer" to 22500,
            "description" to "Teste proxy", "cost" to 12.5, "notes" to "", "tags" to "", "files" to org.json.JSONArray(),
            "extraFields" to org.json.JSONArray()))
        val rec = a.records(RecordKind.SERVICE, v.id, false).first { it.description == "Teste proxy" }
        // envio e descarga de uma imagem pelo mesmo proxy
        val png = Base64Png.bytes
        val up = a.upload(listOf("proxy.png" to png)).single()
        assertNotNull(a.imageBytes(up.location))
        a.deleteRecord(RecordKind.SERVICE, rec.id)
        assertTrue(a.records(RecordKind.SERVICE, v.id, false).none { it.id == rec.id })
    }

    @Test fun customHeaderPasses() = runTest {
        assertEquals("editor", api(proxy = custom).whoAmI())
    }

    @Test fun missingTokenGetsProxyMessage() = runTest {
        val e = blocked { api(proxy = ProxyAuth()).whoAmI() }
        assertTrue(e.blockedByProxy); assertEquals(401, e.code)
        assertTrue(e.message!!.startsWith("O pedido foi bloqueado antes de chegar ao LubeLogger"))
    }

    @Test fun wrongSecretGetsCloudflareMessage() = runTest {
        val e = blocked { api(proxy = cf.copy(cfClientSecret = "segredo-errado")).vehicles() }
        assertTrue(e.blockedByProxy)
        assertTrue(e.message!!.startsWith("A Cloudflare Access recusou o pedido"))
        assertFalse(e.message!!.contains("chave API"))
    }

    @Test fun wrongCustomValueGetsProxyMessage() = runTest {
        val e = blocked { api(proxy = custom.copy(headers = listOf(custom.headers[0].copy(value = "errado")))).whoAmI() }
        assertTrue(e.blockedByProxy && e.message!!.startsWith("O proxy recusou o pedido"))
    }

    @Test fun redirectToLoginIsDetected() = runTest {
        val e = blocked { api(url = redirectUrl, proxy = cf.copy(cfClientSecret = "x")).whoAmI() }
        assertTrue(e.blockedByProxy); assertEquals(302, e.code)
        assertEquals("editor", api(url = redirectUrl).whoAmI()) // com o token certo passa
    }

    @Test fun htmlPageWith200IsDetected() = runTest {
        val e = blocked { api(url = loginUrl, proxy = ProxyAuth()).whoAmI() }
        assertTrue(e.blockedByProxy); assertEquals(200, e.code)
    }

    @Test fun wrongApiKeyBehindProxyBlamesTheApp() = runTest {
        val e = blocked { api(apiKey = "chave-errada").whoAmI() }
        assertFalse(e.blockedByProxy); assertEquals(401, e.code)
        assertEquals("O LubeLogger recusou a chave API (401).", e.message)
    }

    @Test fun viewerKeyWritingBehindProxyBlamesThePermission() = runTest {
        val e = blocked {
            api(apiKey = viewerKey).saveRecord(RecordKind.SERVICE, 1, null, mapOf("date" to "2026-12-11", "odometer" to 1,
                "description" to "x", "cost" to 1.0, "files" to org.json.JSONArray()))
        }
        assertFalse(e.blockedByProxy); assertEquals(403, e.code)
        assertTrue(e.message!!.startsWith("O LubeLogger recusou a operação (403)"))
    }

    @Test fun imagesAreBlockedToo() = runTest {
        val e = blocked { api(proxy = cf.copy(cfClientSecret = "x")).imageBytes("/defaults/x.png") }
        assertTrue(e.blockedByProxy)
    }

    @Test fun secretNeverReachesTheLog() = runTest {
        val dir = Files.createTempDirectory("applog").toFile()
        AppLog.initForTest(dir); AppLog.clear()
        // o que a app regista ao iniciar sessão e ao mudar a ligação
        AppLog.i("Sessao", "Sessão iniciada (chave API); autenticação do proxy: ${cf.describe()}")
        AppLog.i("Sessao", "Ligação ao servidor alterada; autenticação do proxy: ${custom.describe()}")
        api().whoAmI(); api().vehicles()
        runCatching { api(proxy = cf.copy(cfClientSecret = "segredo-errado-123")).whoAmI() }
        runCatching { api(proxy = custom).whoAmI() }
        runCatching { api(url = redirectUrl, proxy = ProxyAuth()).whoAmI() }
        runCatching { api(apiKey = "chave-errada-456").whoAmI() }
        val log = AppLog.readAll()
        assertTrue(log.contains("Cloudflare Access"))
        assertTrue(log.contains("recusado pelo proxy"))
        listOf(cf.cfClientId, cf.cfClientSecret, "segredo-errado-123", custom.headers[0].value, key, "chave-errada-456",
            proxyUrl.removePrefix("http://"), "127.0.0.1").forEach { s ->
            assertFalse("o registo contém «$s»", log.contains(s))
        }
        File(dir, "lubemate.log").delete()
    }
}

/** PNG de 1×1 píxel para testar envios. */
private object Base64Png {
    val bytes: ByteArray = java.util.Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==")
}
