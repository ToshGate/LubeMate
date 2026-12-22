package app.lubemate.data

import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Servidor simulado com respostas no formato do LubeLogger em modo "culture-invariant"
 * (camelCase, números como números, datas yyyy-MM-dd), conforme o código-fonte do projeto.
 */
class LubeApiTest {
    private lateinit var server: ServerSocket
    private val requests = java.util.Collections.synchronizedList(mutableListOf<Req>())
    data class Req(val method: String, val path: String, val query: String?, val headers: Map<String, String>, val body: String)
    private val routes = mutableMapOf<String, Pair<Int, String>>()

    /** Servidor HTTP/1.1 mínimo (uma ligação por pedido). */
    @Before fun start() {
        server = ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                sock.use { s ->
                    val inp = s.getInputStream().buffered()
                    fun line(): String { val sb = StringBuilder(); while (true) { val c = inp.read(); if (c < 0 || c == '\n'.code) break; if (c != '\r'.code) sb.append(c.toChar()) }; return sb.toString() }
                    val (method, target) = line().split(" ").let { it[0] to it[1] }
                    val headers = mutableMapOf<String, String>()
                    while (true) { val l = line(); if (l.isEmpty()) break; val i = l.indexOf(':'); headers[l.substring(0, i).lowercase()] = l.substring(i + 1).trim() }
                    val len = headers["content-length"]?.toInt() ?: 0
                    val body = ByteArray(len).also { var o = 0; while (o < len) o += inp.read(it, o, len - o) }.decodeToString()
                    val path = target.substringBefore('?'); val query = if ('?' in target) target.substringAfter('?') else null
                    requests += Req(method, path, query, headers, body)
                    val (code, resp) = routes["$method $path"] ?: (404 to "")
                    val bytes = resp.toByteArray()
                    val out = s.getOutputStream()
                    out.write("HTTP/1.1 $code X\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    out.write(bytes); out.flush()
                }
            }
        }
    }
    @After fun stop() = server.close()

    private fun api(key: String = "abc", user: String = "") =
        LubeApi(ServerConfig("http://127.0.0.1:${server.localPort}/", apiKey = key, username = user, password = "pw"))

    private val vehicleInfo = """
      [{"vehicleData":{"id":3,"imageLocation":"/images/car.jpg","year":2019,"make":"Toyota","model":"Corolla",
        "licensePlate":"AA-00-AA","soldDate":"","isElectric":false,"useHours":false,"tags":[],"extraFields":[]},
        "veryUrgentReminderCount":1,"urgentReminderCount":0,"notUrgentReminderCount":2,"pastDueReminderCount":1,
        "nextReminder":{"vehicleId":3,"id":7,"description":"Mudar óleo","urgency":"PastDue","metric":"Both",
          "userMetric":"Both","notes":"","dueDate":"2026-11-01","dueOdometer":120000,"dueDays":-30,"dueDistance":-500,"tags":""},
        "serviceRecordCount":2,"serviceRecordCost":250.5,"repairRecordCount":0,"repairRecordCost":0,
        "upgradeRecordCount":0,"upgradeRecordCost":0,"taxRecordCount":1,"taxRecordCost":120,
        "gasRecordCount":3,"gasRecordCost":180.25,"lastReportedOdometer":120500,
        "planRecordBackLogCount":0,"planRecordInProgressCount":0,"planRecordTestingCount":0,"planRecordDoneCount":0},
       {"vehicleData":{"id":4,"imageLocation":"/defaults/noimage.png","year":2005,"make":"Marca","model":"Modelo",
        "licensePlate":"","soldDate":"2024-01-01","isElectric":false,"useHours":false},
        "veryUrgentReminderCount":0,"urgentReminderCount":0,"notUrgentReminderCount":0,"pastDueReminderCount":0,
        "nextReminder":null,"lastReportedOdometer":0}]
    """.trimIndent()

    private val gasRecords = """
      [{"vehicleId":3,"id":11,"date":"2026-10-01","odometer":119000,"fuelConsumed":40.5,"cost":70.1,
        "fuelEconomy":6.2,"isFillToFull":true,"missedFuelUp":false,"startingSoc":20,"endingSoc":80,
        "notes":"","extraFields":[{"name":"Posto","value":"Posto A","isRequired":false,"fieldType":0}],
        "files":[{"name":"recibo.pdf","location":"/documents/x.pdf","isPending":false}],"tags":"viagem"},
       {"vehicleId":3,"id":12,"date":"2026-11-15","odometer":120500,"fuelConsumed":38,"cost":66,
        "fuelEconomy":0,"isFillToFull":false,"missedFuelUp":false,"notes":"n","extraFields":[],"files":[],"tags":""}]
    """.trimIndent()

    @Test fun sendsApiKeyAndInvariantHeader() = runTest {
        routes["GET /api/whoami"] = 200 to """{"username":"utilizador","emailAddress":"","isAdmin":false,"isRoot":true}"""
        assertEquals("utilizador", api().whoAmI())
        val r = requests.single()
        assertEquals("abc", r.headers["x-api-key"])
        assertTrue(r.headers.containsKey("culture-invariant"))
    }

    @Test fun basicAuth() = runTest {
        routes["GET /api/whoami"] = 200 to """{"username":"utilizador"}"""
        api(key = "", user = "utilizador").whoAmI()
        assertEquals("Basic " + java.util.Base64.getEncoder().encodeToString("utilizador:pw".toByteArray()),
            requests.single().headers["authorization"])
    }

    @Test fun unauthorized() = runTest {
        routes["GET /api/whoami"] = 401 to ""
        val e = runCatching { api().whoAmI() }.exceptionOrNull()
        assertTrue(e is ApiException && e.code == 401)
    }

    @Test fun htmlLoginPageIsRejected() = runTest {
        routes["GET /api/whoami"] = 200 to "<!DOCTYPE html><html>login</html>"
        assertTrue(runCatching { api().whoAmI() }.exceptionOrNull() is ApiException)
    }

    @Test fun parsesVehicleInfo() = runTest {
        routes["GET /api/vehicle/info"] = 200 to vehicleInfo
        val list = api().vehicles()
        assertEquals(2, list.size)
        val v = list[0]   // vendidos vão para o fim
        assertEquals("2019 Toyota Corolla", v.vehicle.title)
        assertEquals(120500, v.lastOdometer)
        assertEquals(1, v.pastDue)
        assertEquals("Mudar óleo", v.nextReminder?.description)
        assertEquals("120000", v.nextReminder?.dueOdometer)
        assertEquals(250.5 + 120 + 180.25, v.totalCost, 0.001)
        assertEquals("2024-01-01", list[1].vehicle.soldDate)
        assertNull(list[1].nextReminder)
    }

    @Test fun fallsBackToVehiclesOnOldServers() = runTest {
        routes["GET /api/vehicles"] = 200 to """[{"id":9,"year":2010,"make":"VW","model":"Golf","licensePlate":"X"}]"""
        val list = api().vehicles()
        assertEquals("2010 VW Golf", list.single().vehicle.title)
    }

    @Test fun parsesFuelRecords() = runTest {
        routes["GET /api/vehicle/gasrecords"] = 200 to gasRecords
        val list = api().records(RecordKind.FUEL, 3, useMpg = false)
        assertEquals("vehicleId=3", requests.single().query)
        assertEquals(12, list[0].id) // mais recente primeiro
        assertEquals("38", list[0].fuelConsumed)
        assertFalse(list[0].isFillToFull)
        assertEquals("40.5", list[1].fuelConsumed)
        assertEquals("119000", list[1].odometer)
        assertEquals(70.1, list[1].cost, 0.001)
        assertEquals("viagem", list[1].tags)
    }

    @Test fun addFuelRecordSendsTypedJson() = runTest {
        routes["POST /api/vehicle/gasrecords/add"] = 200 to """{"success":true,"message":"Gas Record Added","additionalData":{"recordId":13}}"""
        api().saveRecord(RecordKind.FUEL, 3, null, mapOf(
            "date" to "2026-12-01", "odometer" to 121000, "fuelConsumed" to 41.2, "cost" to 72.5,
            "isFillToFull" to true, "missedFuelUp" to false, "notes" to "", "tags" to "",
        ))
        val r = requests.single()
        assertEquals("vehicleId=3", r.query)
        assertTrue(r.headers["content-type"]!!.startsWith("application/json"))
        val b = JSONObject(r.body)
        assertEquals(121000, b.getInt("odometer"))
        assertEquals(41.2, b.getDouble("fuelConsumed"), 1e-9)
        assertTrue(b.getBoolean("isFillToFull"))
        assertEquals("2026-12-01", b.getString("date"))
        assertEquals(0, b.getJSONArray("files").length())
    }

    @Test fun updatePreservesFilesAndExtraFields() = runTest {
        routes["GET /api/vehicle/gasrecords"] = 200 to gasRecords
        routes["PUT /api/vehicle/gasrecords/update"] = 200 to """{"success":true,"message":"Gas Record Updated"}"""
        val a = api()
        val rec = a.records(RecordKind.FUEL, 3, false).first { it.id == 11 }
        a.saveRecord(RecordKind.FUEL, 3, rec, mapOf("cost" to 75.0, "notes" to "corrigido"))
        val b = JSONObject(requests.last().body)
        assertEquals("11", b.getString("id"))
        assertEquals(75.0, b.getDouble("cost"), 1e-9)
        assertEquals("corrigido", b.getString("notes"))
        assertEquals("recibo.pdf", b.getJSONArray("files").getJSONObject(0).getString("name"))
        assertEquals("Posto A", b.getJSONArray("extraFields").getJSONObject(0).getString("value"))
        assertFalse(b.has("fuelEconomy"))
    }

    @Test fun serverValidationErrorIsSurfaced() = runTest {
        routes["POST /api/vehicle/servicerecords/add"] = 400 to
            """{"success":false,"message":"Input object invalid, Date, Description, Odometer, and Cost cannot be empty."}"""
        val e = runCatching {
            api().saveRecord(RecordKind.SERVICE, 3, null, mapOf("date" to "2026-12-01"))
        }.exceptionOrNull()
        assertTrue(e?.message!!.startsWith("Input object invalid"))
    }

    @Test fun deleteUsesIdQuery() = runTest {
        routes["DELETE /api/vehicle/repairrecords/delete"] = 200 to """{"success":true,"message":"Repair Record Deleted"}"""
        api().deleteRecord(RecordKind.REPAIR, 42)
        assertEquals("id=42", requests.single().query)
    }

    @Test fun remindersSortedByUrgency() = runTest {
        routes["GET /api/vehicle/reminders"] = 200 to """[
          {"id":1,"description":"Pneus","urgency":"NotUrgent","metric":"Date","dueDate":"2027-05-01","dueOdometer":0},
          {"id":2,"description":"Óleo","urgency":"PastDue","metric":"Odometer","dueDate":"","dueOdometer":120000},
          {"id":3,"description":"IPO","urgency":"Urgent","metric":"Date","dueDate":"2026-12-20","dueOdometer":0}]"""
        assertEquals(listOf("Óleo", "IPO", "Pneus"), api().reminders(3).map { it.description })
    }

    @Test fun uploadSendsMultipartDocuments() = runTest {
        routes["POST /api/documents/upload"] = 200 to """[{"name":"foto_1.jpg","location":"/documents/abc.jpg","isPending":false}]"""
        val res = api().upload(listOf("foto_1.jpg" to byteArrayOf(1, 2, 3)))
        assertEquals(Attachment("foto_1.jpg", "/documents/abc.jpg"), res.single())
        val r = requests.single()
        assertTrue(r.headers["content-type"]!!.startsWith("multipart/form-data; boundary="))
        assertTrue(r.body.contains("name=\"documents\"; filename=\"foto_1.jpg\""))
    }

    @Test fun uploadRejectedExtensionIsSurfaced() = runTest {
        routes["POST /api/documents/upload"] = 400 to """{"success":false,"message":"User tried to upload attachment with unapproved extension .jpg"}"""
        val e = runCatching { api().upload(listOf("a.jpg" to byteArrayOf(1))) }.exceptionOrNull()
        assertTrue(e?.message!!.contains("unapproved extension"))
    }

    @Test fun recordFilesParsedAndSentBack() = runTest {
        routes["GET /api/vehicle/gasrecords"] = 200 to gasRecords
        routes["PUT /api/vehicle/gasrecords/update"] = 200 to """{"success":true}"""
        val a = api()
        val rec = a.records(RecordKind.FUEL, 3, false).first { it.id == 11 }
        assertEquals(listOf(Attachment("recibo.pdf", "/documents/x.pdf")), rec.files)
        val files = org.json.JSONArray().put(Attachment("n.jpg", "/documents/n.jpg").toJson())
        a.saveRecord(RecordKind.FUEL, 3, rec, mapOf("files" to files))
        val sent = JSONObject(requests.last().body).getJSONArray("files")
        assertEquals(1, sent.length())
        assertEquals("/documents/n.jpg", sent.getJSONObject(0).getString("location"))
    }

    @Test fun reminderAddUpdateDelete() = runTest {
        routes["POST /api/vehicle/reminders/add"] = 200 to """{"success":true,"message":"Reminder Record Added"}"""
        routes["PUT /api/vehicle/reminders/update"] = 200 to """{"success":true,"message":"Reminder Record Updated"}"""
        routes["DELETE /api/vehicle/reminders/delete"] = 200 to """{"success":true,"message":"Reminder Record Deleted"}"""
        val a = api()
        a.saveReminder(3, null, mapOf("description" to "IPO", "metric" to "Date", "dueDate" to "2027-05-01", "dueOdometer" to 0))
        assertEquals("vehicleId=3", requests[0].query)
        assertEquals("Date", JSONObject(requests[0].body).getString("metric"))
        val r = Reminder(9, "IPO", "Urgent", "Date", "2027-05-01", "", "")
        a.saveReminder(3, r, mapOf("description" to "IPO 2027", "metric" to "Both", "dueDate" to "2027-05-01", "dueOdometer" to 130000))
        val b = JSONObject(requests[1].body)
        assertEquals("9", b.getString("id")); assertEquals(130000, b.getInt("dueOdometer"))
        a.deleteReminder(9)
        assertEquals("id=9", requests[2].query)
    }

    @Test fun reminderValidationFailureWith200IsSurfaced() = runTest {
        // A API devolve 200 com success=false quando a métrica não bate certo com os campos.
        routes["POST /api/vehicle/reminders/add"] = 200 to """{"success":false,"message":"Input object invalid, DueDate and DueOdometer must be valid if Metric is Both"}"""
        val e = runCatching { api().saveReminder(3, null, mapOf("description" to "x", "metric" to "Both")) }.exceptionOrNull()
        assertTrue(e?.message!!.contains("must be valid"))
    }

    @Test fun detectsAutoInsertedOdometer() = runTest {
        routes["GET /api/vehicle/odometerrecords"] = 200 to """[
          {"id":1,"date":"2026-10-26","initialOdometer":21665,"odometer":21878,"notes":"Auto Insert From Fuel Record: 98",
           "files":[{"name":"Gas Record - 21878","location":"::GasRecord:41","isPending":false}],"tags":""},
          {"id":2,"date":"2026-10-30","initialOdometer":21878,"odometer":21950,"notes":"","files":[],"tags":""},
          {"id":3,"date":"2026-11-02","initialOdometer":21950,"odometer":22000,"notes":"",
           "files":[{"name":"foto.jpg","location":"/documents/f.jpg","isPending":false}],"tags":""}]"""
        val list = api().records(RecordKind.ODOMETER, 3, false).associateBy { it.id }
        assertTrue(list[1]!!.isAutoOdometer)
        assertEquals(0, list[1]!!.photos.size)
        assertFalse(list[2]!!.isAutoOdometer)
        assertFalse(list[3]!!.isAutoOdometer)
        assertEquals(1, list[3]!!.photos.size)
    }
}
