package com.moneytracker

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    @Query("SELECT * FROM accounts ORDER BY id") fun accounts(): Flow<List<Account>>
    @Query("SELECT * FROM accounts ORDER BY id") suspend fun accountsNow(): List<Account>
    @Query("SELECT * FROM accounts WHERE id=:id") suspend fun account(id: Long): Account?
    @Query("SELECT COUNT(*) FROM accounts") suspend fun accountCount(): Int
    @Insert suspend fun insertAccount(a: Account): Long
    @Update suspend fun updateAccount(a: Account)
    @Query("DELETE FROM accounts WHERE id=:id") suspend fun deleteAccount(id: Long)

    @Query("SELECT * FROM transactions ORDER BY timestamp DESC") fun txs(): Flow<List<Tx>>
    @Query("SELECT * FROM transactions ORDER BY timestamp DESC") suspend fun txsNow(): List<Tx>
    @Query("SELECT * FROM transactions WHERE accountId=:id") suspend fun txOfAccount(id: Long): List<Tx>
    @Query("SELECT * FROM transactions WHERE goalId=:id") suspend fun goalTxs(id: Long): List<Tx>
    @Query("SELECT * FROM transactions WHERE transferGroup=:g") suspend fun group(g: String): List<Tx>
    @Insert suspend fun insertTx(t: Tx): Long
    @Update suspend fun updateTx(t: Tx)
    @Query("DELETE FROM transactions WHERE id=:id") suspend fun deleteTx(id: Long)
    @Query("DELETE FROM transactions WHERE transferGroup=:g") suspend fun deleteGroup(g: String)
    @Query("DELETE FROM transactions WHERE accountId=:id") suspend fun deleteTxOfAccount(id: Long)
    @Query("UPDATE transactions SET categoryId=NULL WHERE categoryId=:id") suspend fun clearCategory(id: Long)
    @Query("SELECT COALESCE(SUM(CASE WHEN transactionType IN ('INCOME','REFUND','TRANSFER_IN') THEN amount ELSE -amount END),0) FROM transactions WHERE accountId=:id AND status='CONFIRMED'")
    suspend fun net(id: Long): Long

    @Query("SELECT * FROM categories ORDER BY id") fun categories(): Flow<List<Category>>
    @Query("SELECT * FROM categories ORDER BY id") suspend fun categoriesNow(): List<Category>
    @Query("SELECT COUNT(*) FROM categories") suspend fun categoryCount(): Int
    @Insert suspend fun insertCategory(c: Category): Long
    @Update suspend fun updateCategory(c: Category)
    @Query("DELETE FROM categories WHERE id=:id") suspend fun deleteCategory(id: Long)
    @Query("DELETE FROM budgets WHERE categoryId=:id") suspend fun deleteBudgetsOfCategory(id: Long)

    @Query("SELECT * FROM budgets") fun budgets(): Flow<List<Budget>>
    @Query("DELETE FROM budgets WHERE categoryId=:c AND month=:m AND year=:y") suspend fun deleteBudget(c: Long, m: Int, y: Int)
    @Insert suspend fun insertBudget(b: Budget)

    @Query("SELECT * FROM saving_goals ORDER BY id") fun goals(): Flow<List<SavingGoal>>
    @Query("SELECT * FROM saving_goals WHERE id=:id") suspend fun goal(id: Long): SavingGoal?
    @Insert suspend fun insertGoal(g: SavingGoal): Long
    @Update suspend fun updateGoal(g: SavingGoal)
    @Query("DELETE FROM saving_goals WHERE id=:id") suspend fun deleteGoal(id: Long)
    @Query("UPDATE transactions SET goalId=NULL WHERE goalId=:id") suspend fun detachGoal(id: Long)

    @Query("SELECT * FROM exchange_rates ORDER BY lastUpdated DESC LIMIT 20") fun rates(): Flow<List<ExchangeRate>>
    @Query("SELECT * FROM exchange_rates ORDER BY lastUpdated DESC LIMIT 1") suspend fun latestRate(): ExchangeRate?
    @Insert suspend fun insertRate(r: ExchangeRate)

    @Query("SELECT * FROM pending_transactions ORDER BY timestamp DESC") fun pending(): Flow<List<Pending>>
    @Insert suspend fun insertPending(p: Pending): Long
    @Query("DELETE FROM pending_transactions WHERE id=:id") suspend fun deletePending(id: Long)
    @Query("DELETE FROM pending_transactions") suspend fun clearPending()

    @Insert suspend fun insertLog(l: DetectionLog)
    @Query("SELECT COUNT(*) FROM detection_log WHERE hash=:h AND time>=:since") suspend fun logCount(h: String, since: Long): Int
    @Query("DELETE FROM detection_log") suspend fun clearLog()
}

@Database(
    entities = [Account::class, Category::class, Tx::class, Budget::class, SavingGoal::class,
        ExchangeRate::class, Pending::class, DetectionLog::class],
    version = 1, exportSchema = false
)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        const val NAME = "moneytracker.db"
        @Volatile private var inst: AppDb? = null
        fun get(c: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(c.applicationContext, AppDb::class.java, NAME)
                .setJournalMode(RoomDatabase.JournalMode.TRUNCATE) // single-file DB => safe backup/restore
                .build().also { inst = it }
        }
        fun close() { inst?.close(); inst = null }
    }
}
