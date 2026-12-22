package app.lubemate.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import app.lubemate.MainTab
import app.lubemate.data.*
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

/** Capturas do README (docs/screenshots), em português e só com dados inventados. */
class ReadmeScreensTest {
    init { Locale.setDefault(Locale.forLanguageTag("pt-PT")) }

    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "pt-rPT"), maxPercentDifference = 100.0)

    private val car = VehicleSummary(
        Vehicle(1, "2019", "Toyota", "Corolla", "AA-00-AA", "", false, false, ""), 124387, 1, 0, 1, 2, null, emptyMap())
    private val other = VehicleSummary(
        Vehicle(2, "2021", "Renault", "Zoe", "BB-00-BB", "", true, false, ""), 38210, 0, 0, 0, 0, null, emptyMap())

    private fun rec(k: RecordKind, id: Int, d: LocalDate, odo: Int, cost: Double, desc: String = "", l: String = "", eco: String = "") =
        Record(k, id, d.toString(), odo.toString(), desc, cost, "", "", l, eco, true, false, JSONObject())

    private val records: Map<RecordKind, List<Record>> = run {
        val today = LocalDate.now()
        val fuel = (0 until 24).map { i ->
            val litres = 36.4 + (i * 5 % 8)
            rec(RecordKind.FUEL, i, today.minusDays(15L * i + 3), 124387 - i * 640, Math.round(litres * 172.9) / 100.0,
                l = "%.2f".format(Locale.ROOT, litres), eco = "%.1f".format(Locale.ROOT, 5.7 + (i * 3 % 7) / 10.0))
        }
        mapOf(
            RecordKind.FUEL to fuel,
            RecordKind.SERVICE to listOf(
                rec(RecordKind.SERVICE, 100, today.minusDays(11), 124010, 189.9, "Mudança de óleo e filtros"),
                rec(RecordKind.SERVICE, 101, today.minusDays(200), 116000, 320.0, "Revisão geral")),
            RecordKind.REPAIR to listOf(rec(RecordKind.REPAIR, 200, today.minusDays(90), 120547, 249.9, "Pastilhas de travão")),
            RecordKind.TAX to listOf(rec(RecordKind.TAX, 300, today.minusDays(150), 0, 145.0, "IUC")),
            RecordKind.UPGRADE to emptyList(), RecordKind.ODOMETER to emptyList(),
        )
    }
    private val reminders = LocalDate.now().let { t ->
        listOf(
            Reminder(1, "Rodar os pneus", "PastDue", "Odometer", "", "124000", ""),
            Reminder(2, "Inspeção periódica", "Urgent", "Date", t.plusDays(21).toString(), "", ""),
            Reminder(3, "Mudança de óleo", "NotUrgent", "Both", t.plusDays(354).toString(), "134010", ""),
        )
    }

    @Composable private fun Main(tab: MainTab, collapsed: Boolean) = MainContent(
        tab, {}, listOf(car, other), car, emptyMap(), records, reminders, "€", false, false,
        "https://exemplo.pt", animateOdometer = false, startCollapsed = collapsed)

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) = paparazzi.snapshot(name) {
        LubeTheme(dark) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() } }
    }

    @Test fun historico() = shot("historico") { Main(MainTab.HISTORY, false) }
    @Test fun relatorios() = shot("relatorios") { Main(MainTab.REPORTS, true) }
    @Test fun relatoriosEscuro() = shot("relatorios-escuro", dark = true) { Main(MainTab.REPORTS, true) }
    @Test fun lembretes() = shot("lembretes") { Main(MainTab.REMINDERS, false) }
    @Test fun abastecimento() = shot("abastecimento") {
        RecordFormContent(RecordKind.FUEL, null, unit = "km", volUnit = "L", currency = "€", lastOdometer = 124387, busy = false, err = null,
            draft = JSONObject().put("odometer", "125020").put("fuel", "3840").put("unitPrice", "1729").put("cost", "6639"))
    }
    @Test fun ligacao() = shot("ligacao") {
        ConnectionContent("https://exemplo.pt", ProxyAuth(ProxyMode.CLOUDFLARE, "exemplo.access", "exemplo"), "Chave API", false, null)
    }
}
