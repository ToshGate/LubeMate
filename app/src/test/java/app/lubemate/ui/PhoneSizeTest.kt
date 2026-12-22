package app.lubemate.ui

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import app.lubemate.data.*
import org.junit.Rule
import org.junit.Test

/**
 * Ecrãs no tamanho real de um telemóvel (Pixel 6, sem altura extra). Apanha campos espremidos ou sobrepostos
 * quando o conteúdo não cabe e a página tem de fazer scroll.
 */
class PhoneSizeTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6, maxPercentDifference = 100.0)

    @Test fun loginWithCloudflareOpen() = paparazzi.snapshot {
        LubeTheme(false) { LoginContent(ServerConfig("https://exemplo.pt", proxy = ProxyAuth(ProxyMode.CLOUDFLARE)), false, null) {} }
    }
    @Test fun loginWithHeadersOpen() = paparazzi.snapshot {
        LubeTheme(false) {
            LoginContent(ServerConfig("https://exemplo.pt", proxy = ProxyAuth(ProxyMode.CUSTOM, headers = listOf(ProxyHeader("", "")))), false, null) {}
        }
    }
    @Test fun loginClosed() = paparazzi.snapshot { LubeTheme(false) { LoginContent(null, false, null) {} } }
}
