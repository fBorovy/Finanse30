package com.fborowy.finanse30.domain.statement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PayeesTest {

    @Test
    fun `a party cell gives the first line that isn't an account number`() {
        assertEquals("JAN KOWALSKI", partyName("12345678901234567890123456\nJAN KOWALSKI\nUL. DŁUGA 1\n00-001 WARSZAWA"))
        assertEquals("Jan Kowalski", partyName("PL12 3456 7890 1234 5678 9012 3456\n Jan   Kowalski "))
        assertEquals("Biedronka 730", partyName("Biedronka 730"))
        assertEquals("", partyName("12345678901234567890123456"))
    }

    @Test
    fun `a card payment keeps only the shop`() {
        assertEquals(
            "JMP S.A. BIEDRONKA 730",
            cardPaymentShop("424242------1234 ANNA KOWALSKA RADOM JMP S.A. BIEDRONKA 730 POL 23,45 PLN 2026-09-14"),
        )
        assertEquals(
            "12345678 MZK RADOM",
            cardPaymentShop("424242------1234 ANNA KOWALSKA BYDGOSZCZ 12345678 MZK RADOM POL 4.20 PLN 2026-09-14"),
        )
        assertEquals("Rella", cardPaymentShop("424242------1234 ANNA KOWALSKA Radom Rella POL 18,00 PLN 2026-09-14"))
    }

    @Test
    fun `the holder is matched to an owner's name in any order and without Polish letters`() {
        val text = "424242------1234 ANNA MARIA WISNIEWSKA WARSZAWA KOLEO bilety POL 42,00 PLN 2026-09-14"

        assertEquals("KOLEO bilety", cardPaymentShop(text, owners = listOf("WIŚNIEWSKA ANNA MARIA")))
        // Without the owner's name, two words are taken as the holder.
        assertEquals("WARSZAWA KOLEO bilety", cardPaymentShop(text))
    }

    @Test
    fun `other descriptions aren't card payments`() {
        assertNull(cardPaymentShop("Kwota opłat/prowizji -9.99 PLN"))
        assertNull(cardPaymentShop("Przelew na telefon Dla Anna Kowalska Od JAN NOWAK"))
        assertNull(cardPaymentShop("Anna Kowalska"))
    }
}
