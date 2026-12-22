package app.lubemate.ui

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import app.lubemate.MainTab
import app.lubemate.data.*
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp

class ScreensTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6.copy(screenHeight = 4200), maxPercentDifference = 100.0)

    private val corolla = VehicleSummary(
        Vehicle(3, "2019", "Toyota", "Corolla Touring", "AA-00-AA", "", false, false, ""),
        124387, 1, 0, 1, 2, null, emptyMap(),
    )
    private val zoe = VehicleSummary(Vehicle(4, "2021", "Renault", "Zoe", "BB-00-BB", "", true, false, ""), 38210, 0, 0, 0, 0, null, emptyMap())

    private fun rec(k: RecordKind, id: Int, date: LocalDate, odo: Int, cost: Double, desc: String = "", l: String = "", eco: String = "") =
        Record(k, id, date.toString(), odo.toString(), desc, cost, "", "", l, eco, true, false, JSONObject())

    private val records: Map<RecordKind, List<Record>> = run {
        val today = LocalDate.now()
        val fuel = (0 until 26).map { i ->
            val d = today.minusDays(14L * i + 3)
            rec(RecordKind.FUEL, i, d, 124387 - i * 640, 62.0 + (i * 7 % 13), l = "${36 + (i * 5 % 8)}.4",
                eco = if (i == 25) "0" else "%.1f".format(java.util.Locale.ROOT, 5.7 + (i * 3 % 7) / 10.0))
        }
        mapOf(
            RecordKind.FUEL to fuel,
            RecordKind.SERVICE to listOf(rec(RecordKind.SERVICE, 100, today.minusDays(20), 123700, 189.9, "Mudança de óleo e filtros"),
                rec(RecordKind.SERVICE, 101, today.minusDays(200), 116000, 320.0, "Revisão dos 115 000 km")),
            RecordKind.REPAIR to listOf(rec(RecordKind.REPAIR, 200, today.minusDays(90), 120100, 389.9, "Pastilhas e discos dianteiros")),
            RecordKind.TAX to listOf(rec(RecordKind.TAX, 300, today.minusDays(150), 0, 145.0, "IUC")),
            RecordKind.UPGRADE to emptyList(), RecordKind.ODOMETER to emptyList(),
        )
    }
    private val reminders = listOf(
        Reminder(7, "Mudança de óleo", "PastDue", "Both", "2026-11-01", "120000", ""),
        Reminder(8, "Inspeção periódica obrigatória", "Urgent", "Both", "2026-12-20", "130000", ""),
        Reminder(10, "Pneus dianteiros", "NotUrgent", "Odometer", "", "140000", ""),
    )

    private fun main(tab: MainTab, dark: Boolean = false, collapsed: Boolean = false) = paparazzi.snapshot {
        LubeTheme(dark) {
            MainContent(tab, {}, listOf(corolla, zoe), corolla, emptyMap(), records, reminders, "€", false, false,
                "https://exemplo.pt", animateOdometer = false, startCollapsed = collapsed)
        }
    }

    @Test fun history() = main(MainTab.HISTORY)
    @Test fun historyCollapsed() = main(MainTab.HISTORY, collapsed = true)
    @Test fun reports() = main(MainTab.REPORTS, collapsed = true)
    @Test fun reportsDark() = main(MainTab.REPORTS, dark = true, collapsed = true)
    @Test fun reportsFocused() = paparazzi.snapshot(name = "focused") {
        LubeTheme(false) {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.height(2000.dp)) {
                ReportsTab(records, "€", false, "km", initialFocus = 9)
            }
        }
    }
    @Test fun reportsDistance() = paparazzi.snapshot(name = "distance") {
        LubeTheme(false) {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.height(2000.dp)) {
                ReportsTab(records, "€", false, "km")
            }
        }
    }
    @Test fun reminders() = main(MainTab.REMINDERS)
    @Test fun more() = main(MainTab.MORE, collapsed = true)
    @Test fun historyOfflineSearchPending() = paparazzi.snapshot {
        LubeTheme(false) {
            MainContent(MainTab.HISTORY, {}, listOf(corolla), corolla, emptyMap(), records, reminders, "€", false, false,
                animateOdometer = false, startCollapsed = true, offline = true, cachedAt = 1764660000000,
                pending = listOf(PendingOp(1, "record", "save", 3, RecordKind.FUEL, null, null, org.json.JSONObject(),
                    emptyList(), listOf("x"), "Abastecimento", "2026-12-02", 31.4)))
        }
    }
    @Test fun formExtraFieldsErrors() = paparazzi.snapshot {
        LubeTheme(false) {
            RecordFormContent(RecordKind.SERVICE, null, unit = "km", volUnit = "L", currency = "€", lastOdometer = 0,
                busy = false, err = null, extraDefs = listOf(
                    app.lubemate.data.ExtraFieldDef("Oficina", true, app.lubemate.data.ExtraFieldType.Text),
                    app.lubemate.data.ExtraFieldDef("Garantia até", false, app.lubemate.data.ExtraFieldType.Date)),
                startWithErrors = true)
        }
    }
    @Test fun loginCloudflare() = paparazzi.snapshot {
        LubeTheme(false) {
            LoginContent(ServerConfig("https://exemplo.pt", apiKey = "x",
                proxy = ProxyAuth(ProxyMode.CLOUDFLARE, "1a2b3c4d.access", "segredo")), false,
                "A Cloudflare Access recusou o pedido antes de chegar ao LubeLogger. Confirme o Client ID e o Client Secret do service token na Autenticação do proxy.") {}
        }
    }
    @Test fun connectionCustomHeaders() = paparazzi.snapshot {
        LubeTheme(false) {
            ConnectionContent("https://exemplo.pt", ProxyAuth(ProxyMode.CUSTOM,
                headers = listOf(ProxyHeader("X-Access-Token", "abc"), ProxyHeader("Authorization", "x"))),
                "Chave API", false, null)
        }
    }
    @Test fun addGrid() = paparazzi.snapshot { LubeTheme(false) { AddGrid(setOf(RecordKind.FUEL, null)) {} } }
    @Test fun formFromDraft() = paparazzi.snapshot {
        LubeTheme(false) {
            val d = org.json.JSONObject().put("fuel", "1196").put("unitPrice", "1749").put("cost", "2092").put("notes", "Posto da autoestrada")
            RecordFormContent(RecordKind.FUEL, null, draft = d, unit = "km", volUnit = "L", currency = "€",
                lastOdometer = 124387, busy = false, err = null)
        }
    }
    @Test fun reminderForm() = paparazzi.snapshot {
        LubeTheme(false) { ReminderFormContent(reminders[1], unit = "km", lastOdometer = 124387, busy = false, err = null) }
    }
    @Test fun photos() = paparazzi.snapshot {
        LubeTheme(false) {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(20.dp)) {
                PhotoSection(
                    androidx.compose.runtime.mutableStateListOf(Attachment("recibo.pdf", "/documents/a.pdf"), Attachment("f.jpg", "/documents/f.jpg")),
                    androidx.compose.runtime.mutableStateListOf(), emptyMap(), { _, _ -> },
                )
            }
        }
    }
    @Test fun form() = paparazzi.snapshot {
        LubeTheme(false) { RecordFormContent(RecordKind.FUEL, null, unit = "km", volUnit = "L", currency = "€", lastOdometer = 124387, busy = false, err = null) }
    }
}
