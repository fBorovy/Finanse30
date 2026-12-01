package com.fborowy.finanse30.domain.statement

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PayeesTest {

    private fun row(payee: String, description: String, amountMinor: Long = -699) = StatementRow(
        date = LocalDate.of(2026, 11, 12),
        amountMinor = amountMinor,
        currencyCode = "PLN",
        payee = payee,
        description = description,
        suggestion = RowSuggestion.EXPENSE,
        importKey = "key",
    )

    @Test
    fun `account numbers, masked cards and the row's own amount and date are taken out of the text`() {
        val cleaned = row(
            payee = "ZABKA Z1234 K.1 RADOM",
            description = "Płatność kartą 12.11.2026 Nr karty 4246xx1234 /OPF/ PL1234567890123456789012345 POL 6,99 PLN 2026-11-12",
        ).withoutNoise()

        assertEquals("ZABKA Z1234 K.1 RADOM", cleaned.payee)
        assertEquals("Płatność kartą Nr karty /OPF/ POL", cleaned.description)
        assertEquals("key", cleaned.importKey)
    }

    @Test
    fun `spaced account numbers go, and short numbers, other amounts and other dates stay`() {
        val cleaned = row(
            payee = "Jan Nowak 12 1234 5678 9012 3456 7890 1234",
            description = "BLIK 12345678901 tel. 500600700 zwrot 6,99 za 2 bilety z 01.11.2026, razem 13,98 PLN",
        ).withoutNoise()

        assertEquals("Jan Nowak", cleaned.payee)
        assertEquals(
            "BLIK 12345678901 tel. 500600700 zwrot 6,99 za 2 bilety z 01.11.2026, razem 13,98 PLN",
            cleaned.description,
        )
    }

    @Test
    fun `an amount is matched whole, with either separator and the currency on either side`() {
        assertEquals("Zwrot", row("", "Zwrot 1234.50 PLN", amountMinor = 123450).withoutNoise().description)
        assertEquals("Zwrot", row("", "Zwrot PLN -1234,50", amountMinor = -123450).withoutNoise().description)
        assertEquals("Zwrot 11234,50 PLN", row("", "Zwrot 11234,50 PLN", amountMinor = 123450).withoutNoise().description)
    }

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
    fun `titles from earlier imports lose card details and leading account numbers`() {
        assertEquals(
            "ZABKA Z1234 K.1",
            cleanedImportTitle("424242------1234 ANNA KOWALSKA RADOM ZABKA Z1234 K.1 POL 6,99 PLN 2026-11-12"),
        )
        assertEquals("Ewa Wiśniewska", cleanedImportTitle("12345678901234567890123456 Ewa Wiśniewska"))
        assertEquals("Jan Nowak", cleanedImportTitle("PL12 1234 5678 9012 3456 7890 1234 Jan Nowak"))
        // The address can't be told apart from the name any more, so it stays.
        assertEquals(
            "FIRMA SP. Z O.O. ALEJA ZIELONA 18 02-653 WARSZAWA PL",
            cleanedImportTitle("12345678901234567890123456 FIRMA SP. Z O.O. ALEJA ZIELONA 18 02-653 WARSZAWA PL"),
        )
    }

    @Test
    fun `titles typed by the user or with only an account number are left alone`() {
        assertNull(cleanedImportTitle("Pokój listopad"))
        assertNull(cleanedImportTitle("Biedronka"))
        assertNull(cleanedImportTitle("12345678901234567890123456"))
        assertNull(cleanedImportTitle("123 Pizza"))
    }

    @Test
    fun `a name is found as whole words in any order, ignoring case and Polish letters`() {
        assertEquals(true, containsName("To PIOTR ZAWADA", "Piotr Zawada"))
        assertEquals(true, containsName("Przelew od ŁUKASZ ŻÓŁW", "Lukasz Zolw"))
        assertEquals(true, containsName("Anna Kowalska-Nowak", "KOWALSKA-NOWAK ANNA"))
        assertEquals(false, containsName("Piotr Nowak", "Piotr Zawada"))
        assertEquals(false, containsName("Piotrek Zawada", "Piotr Zawada"))
        assertEquals(false, containsName("Piotr Zawada", ""))
    }

    @Test
    fun `the same name is recognised in another word order`() {
        assertEquals(true, isSameName("ZAWADA PIOTR", "Piotr Zawada"))
        assertEquals(false, isSameName("Piotr Zawada", "Piotr Jan Zawada"))
    }

    @Test
    fun `only names not known yet are added, each once`() {
        assertEquals(
            listOf("KOWALSKA ANNA"),
            newOwnerNames(
                found = listOf("ZAWADA PIOTR", "KOWALSKA ANNA", "Anna Kowalska", " "),
                known = listOf("Piotr Zawada"),
            ),
        )
    }

    @Test
    fun `other descriptions aren't card payments`() {
        assertNull(cardPaymentShop("Kwota opłat/prowizji -9.99 PLN"))
        assertNull(cardPaymentShop("Przelew na telefon Dla Anna Kowalska Od JAN NOWAK"))
        assertNull(cardPaymentShop("Anna Kowalska"))
    }

    @Test
    fun `shared words are counted once each, ignoring case, Polish letters and words under 3 letters`() {
        assertEquals(2, sharedWordCount("Zwrot za bilet do Krakowa i Kraków", "BILET KRAKOW"))
        // "za" and "do" are too short to count.
        assertEquals(0, sharedWordCount("Zwrot za obiad do domu", "Opłata za prąd do"))
        assertEquals(1, sharedWordCount("Zwrot bilet bilet", "Bilet"))
        assertEquals(0, sharedWordCount("", "Bilet"))
    }
}
