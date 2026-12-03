package com.moneytracker

import android.app.Application
import androidx.datastore.preferences.core.MutablePreferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

class VM(val app: Application) : AndroidViewModel(app) {
    val dao = AppDb.get(app).dao()
    private fun <T> Flow<T>.st(i: T) = stateIn(viewModelScope, SharingStarted.Eagerly, i)

    val cfg = app.ds.data.map { it.toCfg() }.st(Cfg())
    val accounts = dao.accounts().st(emptyList())
    val txs = dao.txs().st(emptyList())
    val cats = dao.categories().st(emptyList())
    val budgets = dao.budgets().st(emptyList())
    val goals = dao.goals().st(emptyList())
    val rates = dao.rates().st(emptyList())
    val pending = dao.pending().st(emptyList())
    val latest = rates.map { it.firstOrNull()?.rate ?: 0.0 }.st(0.0)

    init { viewModelScope.launch { RateApi.refresh(app) } } // refresh rate whenever the app opens

    /** Runs [b]; shows validation/other errors in a snackbar; calls [onOk] only on success. */
    fun go(onOk: () -> Unit = {}, b: suspend () -> Unit) {
        viewModelScope.launch {
            try { b(); onOk() } catch (e: Exception) { Bus.events.tryEmit(Ev(e.message ?: "Something went wrong")) }
        }
    }

    fun pref(f: (MutablePreferences) -> Unit) { viewModelScope.launch { app.savePrefs(f) } }

    fun refreshRate() {
        viewModelScope.launch {
            val ok = RateApi.refresh(app)
            Bus.events.tryEmit(Ev(if (ok) "Exchange rate updated" else "Couldn't reach the rate service — using the saved rate"))
        }
    }

    fun setReminder(on: Boolean) {
        pref { it[K.nReminder] = on }
        val wm = WorkManager.getInstance(app)
        if (on) {
            val now = LocalDateTime.now()
            var t = now.toLocalDate().atTime(20, 0)
            if (!t.isAfter(now)) t = t.plusDays(1)
            wm.enqueueUniquePeriodicWork("reminder", ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<ReminderWorker>(24, TimeUnit.HOURS)
                    .setInitialDelay(Duration.between(now, t).toMillis(), TimeUnit.MILLISECONDS).build())
        } else wm.cancelUniqueWork("reminder")
    }

    fun clearDetectionHistory() = go { dao.clearLog(); dao.clearPending(); Bus.events.tryEmit(Ev("Detection history cleared")) }
}
