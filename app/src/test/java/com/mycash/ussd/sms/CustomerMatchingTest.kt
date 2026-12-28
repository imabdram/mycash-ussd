package com.mycash.ussd.sms

import com.mycash.ussd.data.CustomerDao
import com.mycash.ussd.data.CustomerEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomerMatchingTest {

    private class FakeCustomerDao(
        private val mycashMatches: List<CustomerEntity> = emptyList(),
        private val sahalMatches: List<CustomerEntity> = emptyList()
    ) : CustomerDao {
        val calls = mutableListOf<String>()

        override fun observeAll(): Flow<List<CustomerEntity>> = flowOf(emptyList())
        override suspend fun getAll(): List<CustomerEntity> = emptyList()
        override suspend fun getById(id: Long): CustomerEntity? = null

        override suspend fun findByMycashNumber(normalizedNumber: String): List<CustomerEntity> {
            calls.add("mycash:$normalizedNumber")
            return mycashMatches
        }

        override suspend fun findBySahalNumber(normalizedNumber: String): List<CustomerEntity> {
            calls.add("sahal:$normalizedNumber")
            return sahalMatches
        }

        override suspend fun insert(customer: CustomerEntity): Long = 0L
        override suspend fun update(customer: CustomerEntity) = Unit
        override suspend fun delete(customer: CustomerEntity) = Unit
    }

    private fun customer(id: Long, mycash: String, sahal: String) = CustomerEntity(
        id = id,
        name = "C$id",
        mycashNumber = mycash,
        sahalNumber = sahal
    )

    @Test
    fun `MyCash SMS matches mycashNumber only and never falls back to sahalNumber`() = runBlocking {
        // Customer only has sender in sahalNumber; no mycashNumber match.
        val dao = FakeCustomerDao(
            mycashMatches = emptyList(),
            sahalMatches = listOf(customer(1L, "712000000", "717111222"))
        )
        val result = SmsReceiver.findMatchingCustomers(dao, "717111222", incomingMyCash = true)

        assertTrue("cross-wallet fallback must not return a customer", result.isEmpty())
        assertEquals(listOf("mycash:717111222"), dao.calls)
    }

    @Test
    fun `Sahal or EVC SMS matches sahalNumber only and never falls back to mycashNumber`() = runBlocking {
        val dao = FakeCustomerDao(
            mycashMatches = listOf(customer(1L, "907938178", "638111222")),
            sahalMatches = emptyList()
        )
        val result = SmsReceiver.findMatchingCustomers(dao, "907938178", incomingMyCash = false)

        assertTrue("cross-wallet fallback must not return a customer", result.isEmpty())
        assertEquals(listOf("sahal:907938178"), dao.calls)
    }

    @Test
    fun `primary wallet match still works normally`() = runBlocking {
        val expected = customer(5L, "717111222", "907938178")
        val daoMyCash = FakeCustomerDao(mycashMatches = listOf(expected))
        assertEquals(
            listOf(expected),
            SmsReceiver.findMatchingCustomers(daoMyCash, "717111222", incomingMyCash = true)
        )
        assertEquals(listOf("mycash:717111222"), daoMyCash.calls)

        val daoSahal = FakeCustomerDao(sahalMatches = listOf(expected))
        assertEquals(
            listOf(expected),
            SmsReceiver.findMatchingCustomers(daoSahal, "907938178", incomingMyCash = false)
        )
        assertEquals(listOf("sahal:907938178"), daoSahal.calls)
    }
}
