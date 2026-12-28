package com.mycash.ussd.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PayoutRoutingTest {

    private val mycash = "717111222"
    private val sahal = "907938178"

    @Test
    fun `MyCash only sends MyCash to mycashNumber when customer pays from Sahal or EVC or Zaad`() {
        val r = SmsReceiver.resolveRouting("MYCASH", incomingMyCash = false, mycash, sahal)
        assertEquals("MYCASH", r.channel)
        assertEquals(mycash, r.targetNumber)
        assertTrue(r.modeAllowed)
    }

    @Test
    fun `MyCash only holds PAUSED same-wallet MyCash payments`() {
        val r = SmsReceiver.resolveRouting("MYCASH", incomingMyCash = true, mycash, sahal)
        assertEquals("MYCASH", r.channel)
        assertEquals(mycash, r.targetNumber)
        assertFalse(r.modeAllowed)
    }

    @Test
    fun `Sahal only sends Sahal to sahalNumber when customer pays from MyCash`() {
        val r = SmsReceiver.resolveRouting("SAHAL", incomingMyCash = true, mycash, sahal)
        assertEquals("SAHAL", r.channel)
        assertEquals(sahal, r.targetNumber)
        assertTrue(r.modeAllowed)
    }

    @Test
    fun `Sahal only holds PAUSED non-MyCash Sahal side payments`() {
        val r = SmsReceiver.resolveRouting("SAHAL", incomingMyCash = false, mycash, sahal)
        assertEquals("SAHAL", r.channel)
        assertEquals(sahal, r.targetNumber)
        assertFalse(r.modeAllowed)
    }

    @Test
    fun `Both still auto-swaps to opposite wallet in both directions`() {
        val fromMyCash = SmsReceiver.resolveRouting("BOTH", incomingMyCash = true, mycash, sahal)
        assertEquals("SAHAL", fromMyCash.channel)
        assertEquals(sahal, fromMyCash.targetNumber)
        assertTrue(fromMyCash.modeAllowed)

        val fromSahal = SmsReceiver.resolveRouting("BOTH", incomingMyCash = false, mycash, sahal)
        assertEquals("MYCASH", fromSahal.channel)
        assertEquals(mycash, fromSahal.targetNumber)
        assertTrue(fromSahal.modeAllowed)
    }

    @Test
    fun `target numbers are normalized and blank targets stay null`() {
        val r = SmsReceiver.resolveRouting("MYCASH", incomingMyCash = false, "+252717111222", sahal)
        assertEquals("717111222", r.targetNumber)

        val missing = SmsReceiver.resolveRouting("MYCASH", incomingMyCash = false, null, sahal)
        assertEquals(null, missing.targetNumber)
    }
}
