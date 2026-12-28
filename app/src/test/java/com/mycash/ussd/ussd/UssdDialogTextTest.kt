package com.mycash.ussd.ussd

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UssdDialogTextTest {

    @Test
    fun `confirm prompts with mahadsanid or confirmed are never carrier success`() {
        val prompts = listOf(
            "Confirm $5 to 907123456? Reply 1 to confirm. Mahadsanid",
            "Waxaad u dirayso USD 5.00 lambarka 907123456. Geli 1 si aad u xaqiijiso. Mahadsanid",
            "Your PIN is confirmed. Reply 1 to confirm payment of $5",
            "Mahadsanid! Si aad u xaqiijiso dir 1"
        )
        for (text in prompts) {
            assertTrue("expected confirm prompt: $text", MyCashAccessibilityService.isConfirmPromptText(text))
            assertFalse("confirm prompt must NOT be success: $text", MyCashAccessibilityService.isCarrierSuccessText(text))
        }
    }

    @Test
    fun `Somali Dir 1 and U dir 1 and xaqiiji prompts are recognized`() {
        val prompts = listOf(
            "Dir 1 si aad u xaqiijiso",
            "U dir 1 si aad u xaqiijiso lacagta",
            "Fadlan dir 1",
            "1 dir si aad u xaqiijiso",
            "1. Haa  2. Maya"
        )
        for (text in prompts) {
            assertTrue("expected confirm1 for: $text", MyCashAccessibilityService.isConfirmPromptText(text))
        }
    }

    @Test
    fun `genuine carrier success replies still match success and not confirm`() {
        val successes = listOf(
            "Waxaad u diray USD 5.00 907123456. Mahadsanid",
            "Waa la diray $5.00. Guul ah",
            "USD 5.00 has been sent to 907123456",
            "Payment confirmed. $5.00 sent",
            "Transaction completed successfully"
        )
        for (text in successes) {
            assertTrue("expected success for: $text", MyCashAccessibilityService.isCarrierSuccessText(text))
            assertFalse("success must NOT look like confirm1: $text", MyCashAccessibilityService.isConfirmPromptText(text))
        }
    }

    @Test
    fun `bare mahadsanid or standalone confirmed are not enough to claim money was sent`() {
        assertFalse(MyCashAccessibilityService.isCarrierSuccessText("Mahadsanid"))
        assertFalse(MyCashAccessibilityService.isCarrierSuccessText("PIN confirmed"))
        assertFalse(MyCashAccessibilityService.isCarrierSuccessText("Confirmed"))
    }
}
