package com.mycash.ussd.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentSmsParserTest {

    @Test
    fun `Sahal sample A parses amount phone and Haraagaagu balance`() {
        val body = "[SAHAL] Tix: 7667953382, Waxaad \$0.5 ka heshay  XALIIMO  ABSHIR SHIRE (907938178) Tar: 12/12/26 16:56:51, Haraagaagu waa \$29.86 Warbixinta Dhaqdhaqaaqa SAHAL kahel WAAFI http://onelink.to/waafi"
        val result = PaymentSmsParser.parse("898", body)

        assertNotNull(result)
        assertEquals("SAHAL", result?.provider)
        assertEquals(0.5, result?.amount ?: 0.0, 0.0001)
        assertEquals("907938178", result?.senderPhone)
        assertEquals("29.86", result?.balance)
    }

    @Test
    fun `Sahal sample B with 252 prefix normalizes phone and balance`() {
        val body = "[SAHAL] Tix: 7650718532, Waxaad \$0.25 ka heshay  SHAAFI SHOP 4845409 (252904845409) Tar: 07/12/26 13:14:50, Haraagaagu waa \$0.4..."
        val result = PaymentSmsParser.parse("898", body)

        assertNotNull(result)
        assertEquals(0.25, result?.amount ?: 0.0, 0.0001)
        assertEquals("904845409", result?.senderPhone)
        assertEquals("0.4", result?.balance)
    }

    @Test
    fun `Sahal sample C kaheshay and Haraagaadu balance`() {
        val body = "[SAHAL] \$0.5 ayaad kaheshay BARKHADLE CABDIRAXMAAN CABDILAAHI CAWAD(252638287926) via Telesom ZAAD, Haraagaadu waa \$5.05."
        val result = PaymentSmsParser.parse("898", body)

        assertNotNull(result)
        assertEquals(0.5, result?.amount ?: 0.0, 0.0001)
        assertEquals("638287926", result?.senderPhone)
        assertEquals("5.05", result?.balance)
    }

    @Test
    fun `Sahal Haraagadu variant balance is parsed`() {
        val body = "[SAHAL] Waxaad \$2 ka heshay TEST USER (617777777) Tar: 12/12/26 10:00:00, Haraagadu waa \$12.00."
        val result = PaymentSmsParser.parse("898", body)
        assertEquals("12.00", result?.balance)
    }

    @Test
    fun `Sahal outgoing u dirtay is never parsed as incoming`() {
        val body = "[SAHAL] Tix: 7681697197, \$ 10.5 ayaad u dirtay CABDIRAXMAAN AXMED MAXAMUUD(6290450) Tar 16/12/26 19:35:28, Haraagaagu waa \$0."
        assertNull(PaymentSmsParser.parse("898", body))

        val fullPhone = "[SAHAL] Tix: 7681697198, \$ 10.5 ayaad u dirtay CABDIRAXMAAN AXMED MAXAMUUD(252907102026) Tar 16/12/26 19:35:28, Haraagaagu waa \$20."
        assertNull(PaymentSmsParser.parse("898", fullPhone))
    }

    @Test
    fun `Outgoing without ka heshay phrase and dollar fallback is rejected`() {
        val body = "[SAHAL] Ayaad diratay \$25 iyo lacag kale oo \$3. Haraagaagu waa \$10."
        assertNull(PaymentSmsParser.parse("898", body))
    }

    @Test
    fun `EVC bare phone after ka heshay never misreads phone digits as amount`() {
        val body = "[-EVCPLUS-] waxaad \$0.49 ka heshay 0618803822, Tar: 16/12/26 07:37:41 haraagagu waa \$2.54."
        val result = PaymentSmsParser.parse("EVCPlus", body)

        assertNotNull(result)
        assertEquals(0.49, result?.amount ?: 0.0, 0.0001)
        assertEquals("618803822", result?.senderPhone)
        assertEquals("2.54", result?.balance)
    }

    @Test
    fun `EVC via Sahal sample parses amount phone and balance`() {
        val body = "[EVCPlus] \$0.1 ayaad ka Heshay FARDOWSA CABDIRAXMAAN MIRE (252907102026) via Sahal mfs, Haraagaagu waa \$5.05."
        val result = PaymentSmsParser.parse("EVCPlus", body)

        assertNotNull(result)
        assertEquals(0.1, result?.amount ?: 0.0, 0.0001)
        assertEquals("907102026", result?.senderPhone)
        assertEquals("5.05", result?.balance)
    }

    @Test
    fun `EVC outgoing transfer is rejected`() {
        val body = "[-EVCPLUS-] \$20 ayaad u dirtay FOO BAR (252618803822), Tar: 16/12/26 07:37:41 haraagagu waa \$2.54."
        assertNull(PaymentSmsParser.parse("EVCPlus", body))
    }

    @Test
    fun `MyCash standard incoming parses USD amount and balance`() {
        val body = "-MYCASH- waxaad USD 1.50 ka heshay FARDOWSO CABDISHAKUUR MIRE +252717961195 Tariikhda: On 12 Dec 2026 at 05:13PM Haraagaagu waa USD7.84."
        val result = PaymentSmsParser.parse("MYCASH", body)

        assertNotNull(result)
        assertEquals("MYCASH", result?.provider)
        assertEquals(1.5, result?.amount ?: 0.0, 0.0001)
        assertEquals("717961195", result?.senderPhone)
        assertEquals("7.84", result?.balance)
    }

    @Test
    fun `MyCash merchant variant with colon balance parses`() {
        val body = "-MYCASH- USD 0.20 Ayaad ka heshay ganacsade DHADHAN IYO DHEEF +252717999469 Tariikhda: On 14 Dec 2026 at 11:14AM Haraagaagu:waa USD7.34."
        val result = PaymentSmsParser.parse("MYCASH", body)

        assertNotNull(result)
        assertEquals(0.2, result?.amount ?: 0.0, 0.0001)
        assertEquals("717999469", result?.senderPhone)
        assertEquals("7.34", result?.balance)
    }

    @Test
    fun `MyCash single-a Haraagagu with dollar sign parses`() {
        val body = "-MYCASH- waxaad \$1.50 ka heshay FARDOWSO CABDISHAKUUR MIRE +252717961195 Tariikhda: On 12 Dec 2026 at 05:13PM Haraagagu waa \$7.84."
        val result = PaymentSmsParser.parse("MYCASH", body)

        assertEquals(1.5, result?.amount ?: 0.0, 0.0001)
        assertEquals("7.84", result?.balance)
    }

    @Test
    fun `MyCash outgoing uwareejisay and airtime sale are ignored`() {
        val outgoing = "-MYCASH- USD 75.00 ayaad uwareejisay Cabdishakuur Axmed Aadan (+252717732796) Tariikhda: On 12 Dec 2026 at 07:26PM Haraagaagu waa USD10.84."
        assertNull(PaymentSmsParser.parse("MYCASH", outgoing))

        val airtime = "You received Airtime from 252710000040 - mfsuser on 15/12/2026 09:59:52, TransactionID is 04366700000030524827; Amount is \$+5.00"
        assertNull(PaymentSmsParser.parse("MYCASH", airtime))
    }

    @Test
    fun `reversal and OTP messages are ignored`() {
        assertNull(PaymentSmsParser.parse("MYCASH", "-MYCASH- Reversal of transaction 123 reversed. You received USD 5.00 from 252717961195"))
        assertNull(PaymentSmsParser.parse("MYCASH", "Your OTP verification code is 123456. Do not share"))
    }

    @Test
    fun `sender allow-list is strict and case-insensitive`() {
        val allowed = listOf("898", "192", "EVCPlus", "MYCASH", "AMTEL")
        assertTrue(PaymentSmsParser.isSenderAllowed("MYCASH", allowed))
        assertTrue(PaymentSmsParser.isSenderAllowed("mycash", allowed))
        assertTrue(PaymentSmsParser.isSenderAllowed("EVCPlus", allowed))
        assertFalse(PaymentSmsParser.isSenderAllowed("+252618803822", allowed))
        assertFalse(PaymentSmsParser.isSenderAllowed("898 ", listOf("")) )
        assertFalse(PaymentSmsParser.isSenderAllowed("", allowed))
    }

    @Test
    fun `fingerprint is stable for identical SMS and changes when body changes`() {
        val body = "[SAHAL] Waxaad \$1 ka heshay A (619999999) Tar: 12/12/26, Haraagaagu waa \$10."
        val first = PaymentSmsParser.parse("898", body)
        val second = PaymentSmsParser.parse("898", body)
        val third = PaymentSmsParser.parse("898", body.replace("\$1 ", "\$2 "))
        assertEquals(first?.fingerprint, second?.fingerprint)
        assertTrue(first?.fingerprint != third?.fingerprint)
    }

    @Test
    fun `MyCash payment with appended auto top-up receipt is parsed as payment`() {
        // Real concatenated format from carrier (same as casri-data-amtel SmsParserTest "capture MyCash top ups attached to an incoming payment").
        val body = "-MYCASH- waxaad USD 0.50 ka heshay MAXAMED HARIIR SHUGRI +252717619394 Tariikhda: On 16 Dec 2026 at 06:41PM Haraagaagu waa USD6.98.B1RTOP261216.1918.tlKqZC Confirmed On 16 Dec 2026 at 07:18PM.You top-uped USD 5.00 to +252717102026. Service charge USD 0.00."
        val result = PaymentSmsParser.parse("MYCASH", body)

        assertNotNull(result)
        assertEquals("MYCASH", result?.provider)
        assertEquals(0.5, result?.amount ?: 0.0, 0.0001)
        assertEquals("717619394", result?.senderPhone)
        assertEquals("6.98", result?.balance)
    }

    @Test
    fun `MyCash payment with top-up phrasing without B1RTOP still parses payment segment`() {
        val body = "-MYCASH- USD 3.00 Ayaad ka heshay ALI HASSAN 0712345678 Tariikhda: On 15 Dec 2026 at 10:00AM Haraagaagu waa USD20.00. You top-uped USD 10.00 to +252717102026. Service charge USD 0.00."
        val result = PaymentSmsParser.parse("MYCASH", body)

        assertNotNull(result)
        assertEquals(3.0, result?.amount ?: 0.0, 0.0001)
        assertEquals("712345678", result?.senderPhone)
        assertEquals("20.00", result?.balance)
    }

    @Test
    fun `standalone MyCash top-up receipts and outgoing transfers stay ignored`() {
        assertNull(
            PaymentSmsParser.parse(
                "MYCASH",
                "B1RTOP261216.1918.tlKqZC Confirmed On 16 Dec 2026 at 07:18PM.You top-uped USD 5.00 to +252717102026. Service charge USD 0.00."
            )
        )
        assertNull(PaymentSmsParser.parse("MYCASH", "You top-uped USD 5.00 to +252717102026. Haraagaagu waa USD 6.98."))
        // Outgoing transfer with u wareejisay must still be rejected even if top-up text follows.
        assertNull(
            PaymentSmsParser.parse(
                "MYCASH",
                "-MYCASH- USD 5.00 u wareejisay ALI +252717111222. You top-uped USD 5.00 to +252717102026."
            )
        )
    }
}
