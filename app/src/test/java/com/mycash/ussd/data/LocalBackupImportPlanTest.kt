package com.mycash.ussd.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalBackupImportPlanTest {

    private fun c(name: String, mycash: String, sahal: String, enabled: Boolean = true) = CustomerEntity(
        name = name,
        mycashNumber = mycash,
        sahalNumber = sahal,
        isEnabled = enabled
    )

    @Test
    fun `fresh import into empty db inserts everything`() {
        val imported = listOf(c("A", "717111222", "907111222"), c("B", "717333444", "907333444"))
        val plan = LocalBackup.planCustomerImport(emptyList(), imported)
        assertEquals(imported, plan.toInsert)
        assertEquals(0, plan.skippedCount)
    }

    @Test
    fun `importing same backup twice skips all duplicates on second import`() {
        val imported = listOf(
            c("A", "717111222", "907111222", enabled = false),
            c("B", "717333444", "907333444")
        )
        val first = LocalBackup.planCustomerImport(emptyList(), imported)
        assertEquals(2, first.toInsert.size)

        // Simulate rows already persisted in Room (with generated ids and user toggled settings).
        val persisted = first.toInsert.mapIndexed { idx, entity -> entity.copy(id = idx + 10L, isEnabled = true) }
        val second = LocalBackup.planCustomerImport(persisted, imported)

        assertTrue(second.toInsert.isEmpty())
        assertEquals(2, second.skippedCount)
    }

    @Test
    fun `overlap on only mycashNumber or only sahalNumber is skipped without touching existing`() {
        val existing = listOf(
            c("ExistingMyCash", "717111222", "907999999"),
            c("ExistingSahal", "717888888", "907555555")
        )
        val imported = listOf(
            c("ClashMyCash", "717111222", "907111111"),   // same mycash, new sahal -> would break mycash matching
            c("ClashSahal", "717222222", "907555555"),    // same sahal, new mycash -> would break sahal matching
            c("BrandNew", "717333333", "907333333")
        )
        val plan = LocalBackup.planCustomerImport(existing, imported)

        assertEquals(listOf("BrandNew"), plan.toInsert.map { it.name })
        assertEquals(2, plan.skippedCount)
    }

    @Test
    fun `duplicates inside the backup file itself are collapsed to first row`() {
        val imported = listOf(
            c("First", "717111222", "907111222"),
            c("CopySamePair", "717111222", "907111222"),
            c("CopyMyCashOnly", "0717111222", "907999999") // normalizes to same 717111222
        )
        val plan = LocalBackup.planCustomerImport(emptyList(), imported)

        assertEquals(listOf("First"), plan.toInsert.map { it.name })
        assertEquals(2, plan.skippedCount)
    }

    @Test
    fun `blank numbers never collide with other blank numbers`() {
        val imported = listOf(
            c("OnlySahal1", "", "907111222"),
            c("OnlySahal2", "", "907333444")
        )
        val plan = LocalBackup.planCustomerImport(emptyList(), imported)
        assertEquals(2, plan.toInsert.size)
        assertEquals(0, plan.skippedCount)
    }
}
