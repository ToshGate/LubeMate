package app.lubemate.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.Locale

class DecimalFieldTest {
    @Before fun pt() = Locale.setDefault(Locale.forLanguageTag("pt-PT"))

    @Test fun cashRegisterTyping() {
        // escrever 2, 2, 2, 3 num campo de 2 casas
        assertEquals("0,02", formatDigits("2", 2))
        assertEquals("0,22", formatDigits("22", 2))
        assertEquals("2,22", formatDigits("222", 2))
        assertEquals("22,23", formatDigits("2223", 2))
        assertEquals("", formatDigits("", 2))
        assertEquals("1,749", formatDigits("1749", 3))
    }

    @Test fun values() {
        assertEquals(22.23, digitsValue("2223", 2)!!, 1e-9)
        assertEquals(1.749, digitsValue("1749", 3)!!, 1e-9)
        assertNull(digitsValue("", 2))
    }

    @Test fun fromExistingValues() {
        assertEquals("2223", toDigits(22.23, 2))
        assertEquals("1196", toDigits(11.96, 2))
        assertEquals("4000", toDigits(40.0, 2))
        assertEquals("", toDigits(0.0, 2))
        assertEquals("", toDigits(null, 2))
        // preço 1,749 × 11,96 L = 20,918... -> 20,92
        assertEquals("2092", toDigits(1.749 * 11.96, 2))
    }
}
