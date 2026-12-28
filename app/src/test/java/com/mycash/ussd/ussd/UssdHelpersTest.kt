package com.mycash.ussd.ussd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UssdHelpersTest {

    @Test
    fun `formatAmountForUssd keeps documented table unchanged`() {
        assertEquals("010", UssdQueue.formatAmountForUssd(0.10))
        assertEquals("025", UssdQueue.formatAmountForUssd(0.25))
        assertEquals("050", UssdQueue.formatAmountForUssd(0.50))
        assertEquals("2*5", UssdQueue.formatAmountForUssd(2.50))
        assertEquals("3*65", UssdQueue.formatAmountForUssd(3.65))
        assertEquals("5", UssdQueue.formatAmountForUssd(5.0))
    }

    @Test
    fun `buildUssdCode selects merchant and wallet prefixes`() {
        assertEquals("*928*712345678*2*5#", UssdQueue.buildUssdCode("MYCASH", "712345678", 2.5))
        assertEquals("*926*909690*5#", UssdQueue.buildUssdCode("MYCASH", "909690", 5.0))
        assertEquals("*883*712345678*2*5#", UssdQueue.buildUssdCode("SAHAL", "712345678", 2.5))
        assertEquals("*884*123456*5#", UssdQueue.buildUssdCode("SAHAL", "123456", 5.0))
    }

    @Test
    fun `accountMatchesSubId matches exact and suffixed subscription ids only`() {
        assertTrue(UssdQueue.accountMatchesSubId("3", 3))
        assertTrue(UssdQueue.accountMatchesSubId("slot:3", 3))
        assertFalse(UssdQueue.accountMatchesSubId("13", 3))
        assertFalse(UssdQueue.accountMatchesSubId("4", 3))
    }

    @Test
    fun `PIN prompt detection rejects amount and number prompts`() {
        assertTrue(MyCashAccessibilityService.isPinPromptText("Enter PIN to confirm"))
        assertTrue(MyCashAccessibilityService.isPinPromptText("Geli lambarka sirta"))
        assertTrue(MyCashAccessibilityService.isPinPromptText("Enter Password"))
        assertFalse(MyCashAccessibilityService.isPinPromptText("Enter amount to send"))
        assertFalse(MyCashAccessibilityService.isPinPromptText("Enter receiver mobile number"))
        assertFalse(MyCashAccessibilityService.isPinPromptText("Keep spinning for luck"))
    }

    @Test
    fun `carrier failure and success classification`() {
        assertTrue(MyCashAccessibilityService.isCarrierFailureText("Transaction failed: insufficient balance"))
        assertTrue(MyCashAccessibilityService.isCarrierFailureText("Wrong PIN. Please try again"))
        assertFalse(MyCashAccessibilityService.isCarrierFailureText("Payment successful. You sent \$5"))

        assertTrue(MyCashAccessibilityService.isCarrierSuccessText("Transaction successful"))
        assertTrue(MyCashAccessibilityService.isCarrierSuccessText("Payment completed"))
        assertFalse(MyCashAccessibilityService.isCarrierSuccessText("Enter PIN"))
    }

    @Test
    fun `confirm prompt and session code scoping`() {
        assertTrue(MyCashAccessibilityService.isConfirmPromptText("Reply 1 to confirm transfer"))
        assertTrue(MyCashAccessibilityService.isConfirmPromptText("1. Yes  2. No"))
        assertFalse(MyCashAccessibilityService.isConfirmPromptText("Enter PIN"))

        val expected = "*883*907938178*2*5#"
        assertTrue(MyCashAccessibilityService.belongsToSession(expected, "*883*907938178*2*5# Enter PIN"))
        assertTrue(MyCashAccessibilityService.belongsToSession(expected, "Enter PIN"))
        assertFalse(MyCashAccessibilityService.belongsToSession(expected, "*121# Balance check Enter PIN"))
        assertFalse(MyCashAccessibilityService.belongsToSession(expected, "*926*909690*5# Enter PIN"))
    }

    @Test
    fun `phone package filter accepts dialers and telecom but rejects messaging or bank apps`() {
        assertTrue(MyCashAccessibilityService.isPhonePackageName("com.android.phone"))
        assertTrue(MyCashAccessibilityService.isPhonePackageName("com.android.systemui"))
        assertTrue(MyCashAccessibilityService.isPhonePackageName("com.samsung.android.dialer"))
        assertTrue(MyCashAccessibilityService.isPhonePackageName("com.transsion.telephony"))
        assertFalse(MyCashAccessibilityService.isPhonePackageName("com.mycash.ussd"))
        assertFalse(MyCashAccessibilityService.isPhonePackageName("com.whatsapp"))
        assertFalse(MyCashAccessibilityService.isPhonePackageName(null))
    }
}
