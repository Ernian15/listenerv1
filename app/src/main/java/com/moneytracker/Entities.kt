package com.moneytracker

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Amounts: CNY in fen (x100), IDR in whole rupiah. */
@Entity(tableName = "accounts")
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountName: String,
    val accountType: String, // BANK, EWALLET, ALIPAY, WECHAT, CASH
    val currency: String,    // CNY | IDR
    val initialBalance: Long,
    val currentBalance: Long
)

@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val icon: String,
    val color: Long,
    val keywords: String = "" // comma separated merchant rules
)

@Entity(tableName = "transactions", indices = [Index("accountId"), Index("transferGroup")])
data class Tx(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val amount: Long,                 // original amount, in the account currency (never changed by rate)
    val currency: String,
    val exchangeRate: Double = 0.0,   // CNY->IDR snapshot at transaction time
    val convertedAmount: Long = 0,    // value in the other currency at that snapshot
    val transactionType: String,      // INCOME, EXPENSE, REFUND, TRANSFER_IN, TRANSFER_OUT
    val categoryId: Long? = null,
    val merchant: String = "",
    val source: String = "Manual",
    val timestamp: Long,
    val status: String = "CONFIRMED",
    val notificationReference: String? = null,
    val note: String = "",
    val transferGroup: String? = null,
    val goalId: Long? = null
)

@Entity(tableName = "budgets")
data class Budget(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryId: Long, // 0 = overall
    val budgetAmount: Long,
    val currency: String = "CNY",
    val month: Int,
    val year: Int
)

@Entity(tableName = "saving_goals")
data class SavingGoal(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val goalName: String,
    val targetAmount: Long,
    val currentAmount: Long = 0,
    val currency: String = "CNY",
    val deadline: Long? = null
)

@Entity(tableName = "exchange_rates")
data class ExchangeRate(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val baseCurrency: String,
    val targetCurrency: String,
    val rate: Double,
    val effectiveDate: String,
    val lastUpdated: Long,
    val source: String
)

@Entity(tableName = "pending_transactions")
data class Pending(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: String,
    val detectedAmount: Long,
    val currency: String = "CNY",
    val merchant: String = "",
    val timestamp: Long,
    val detectionStatus: String, // AWAITING_CONFIRMATION, NO_AMOUNT, UNKNOWN_TYPE, NO_ACCOUNT, CURRENCY_MISMATCH
    val detectedType: String = "UNKNOWN",
    val notificationReference: String? = null
)

/** Hashes only (no raw notification text) used for duplicate detection. */
@Entity(tableName = "detection_log", indices = [Index("hash")])
data class DetectionLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val hash: String,
    val time: Long,
    val result: String
)
