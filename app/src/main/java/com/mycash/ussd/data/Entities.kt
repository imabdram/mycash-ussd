package com.mycash.ussd.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "customers",
    indices = [Index(value = ["mycashNumber"]), Index(value = ["sahalNumber"])]
)
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Normalized Amtel/MyCash number: receives MyCash and is the MyCash send target. */
    val mycashNumber: String,
    /** Normalized Golis/Sahal number: receives Sahal and is the Sahal send target. */
    val sahalNumber: String,
    /** Which wallet channel we SEND to the customer on: MYCASH or SAHAL only (cross-wallet incoming only), or BOTH (auto-swap). */
    val payMode: String = "BOTH",
    val maxSendLimit: Double = 0.0,
    val isEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "transactions",
    indices = [Index(value = ["fingerprint"], unique = true)]
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fingerprint: String,
    val customerId: Long?,
    val customerName: String?,
    val provider: String,
    val receivingNumber: String,
    /** Destination number (Amtel/MyCash or Golis/Sahal, depending on channel). */
    @ColumnInfo(name = "amtelNumber")
    val targetNumber: String?,
    val amount: Double,
    /** QUEUED, SENDING, SENT, UNCONFIRMED, FAILED, UNMATCHED, PAUSED, DISMISSED */
    val status: String,
    val note: String? = null,
    /** MYCASH or SAHAL - which USSD channel this transaction uses. */
    val channel: String = "MYCASH",
    val timestamp: Long = System.currentTimeMillis()
)
