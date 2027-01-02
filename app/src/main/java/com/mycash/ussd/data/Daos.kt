package com.mycash.ussd.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers ORDER BY name ASC")
    fun observeAll(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers ORDER BY name ASC")
    suspend fun getAll(): List<CustomerEntity>

    @Query("SELECT * FROM customers WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): CustomerEntity?

    @Query("SELECT * FROM customers WHERE mycashNumber = :normalizedNumber ORDER BY name ASC")
    suspend fun findByMycashNumber(normalizedNumber: String): List<CustomerEntity>

    @Query("SELECT * FROM customers WHERE sahalNumber = :normalizedNumber ORDER BY name ASC")
    suspend fun findBySahalNumber(normalizedNumber: String): List<CustomerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(customer: CustomerEntity): Long

    @Update
    suspend fun update(customer: CustomerEntity)

    @Delete
    suspend fun delete(customer: CustomerEntity)
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    fun observeRecent(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE status IN ('SENDING', 'UNCONFIRMED') AND timestamp >= :since ORDER BY timestamp DESC")
    suspend fun getRecentPending(since: Long): List<TransactionEntity>

    @Query("SELECT id FROM transactions WHERE status = 'QUEUED' ORDER BY timestamp ASC")
    suspend fun getQueuedIds(): List<Long>

    @Query("UPDATE transactions SET status = 'FAILED', note = 'Interrupted while sending (app restarted). Check wallet balance before retrying.' WHERE status = 'SENDING'")
    suspend fun failInterruptedSending(): Int

    @Query("UPDATE transactions SET status = 'SENDING', note = :note WHERE id = :id AND status = 'QUEUED'")
    suspend fun markSendingIfQueued(id: Long, note: String): Int

    @Query(
        """
        UPDATE transactions
        SET status = 'QUEUED', note = :note, customerId = :customerId, customerName = :customerName, amtelNumber = :targetNumber
        WHERE id = :id AND status IN ('FAILED', 'UNMATCHED', 'PAUSED', 'UNCONFIRMED')
        """
    )
    suspend fun requeueForRetry(
        id: Long,
        customerId: Long?,
        customerName: String?,
        targetNumber: String?,
        note: String
    ): Int

    @Query(
        """
        UPDATE transactions
        SET status = 'PAUSED', note = :note
        WHERE id = :id AND status IN ('FAILED', 'UNMATCHED', 'PAUSED', 'UNCONFIRMED')
        """
    )
    suspend fun pauseForReview(id: Long, note: String): Int

    @Query(
        """
        UPDATE transactions
        SET status = 'DISMISSED', note = :note
        WHERE id = :id AND status IN ('FAILED', 'UNMATCHED', 'PAUSED', 'UNCONFIRMED')
        """
    )
    suspend fun dismissForReview(id: Long, note: String): Int

    @Query("SELECT EXISTS(SELECT 1 FROM transactions WHERE fingerprint = :fingerprint)")
    suspend fun existsByFingerprint(fingerprint: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tx: TransactionEntity): Long

    @Query("UPDATE transactions SET status = :status, note = :note WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, note: String? = null)
}
