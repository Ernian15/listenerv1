package com.moneytracker

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Financial calculations. Transfers never count as income/expense. */
object Calc {
    /** Value of a transaction in CNY fen. Historical rate by default, latest rate when useLatest. */
    fun cny(t: Tx, latest: Double, useLatest: Boolean): Long = when {
        t.currency == "CNY" -> t.amount
        (useLatest || t.exchangeRate <= 0) -> if (latest > 0) idrToFen(t.amount, latest) else 0
        else -> idrToFen(t.amount, t.exchangeRate)
    }

    fun idr(t: Tx, latest: Double, useLatest: Boolean): Long {
        if (t.currency == "IDR") return t.amount
        val r = if (useLatest || t.exchangeRate <= 0) latest else t.exchangeRate
        return if (r > 0) fenToIdr(t.amount, r) else 0
    }

    /** Account balance in CNY fen (IDR accounts converted with the latest rate). */
    fun accountCny(a: Account, latest: Double): Long =
        if (a.currency == "CNY") a.currentBalance else if (latest > 0) idrToFen(a.currentBalance, latest) else 0

    data class Sum(val income: Long, val expense: Long, val refund: Long, val saved: Long) {
        val netExpense get() = expense - refund
    }

    fun inRange(txs: List<Tx>, s: Long, e: Long) = txs.filter { it.timestamp in s until e }

    fun summarize(list: List<Tx>, latest: Double, useLatest: Boolean): Sum {
        var i = 0L; var ex = 0L; var rf = 0L; var sv = 0L
        for (t in list) {
            val v = cny(t, latest, useLatest)
            when (t.transactionType) {
                "INCOME" -> i += v
                "EXPENSE" -> ex += v
                "REFUND" -> rf += v
                "TRANSFER_OUT" -> if (t.goalId != null) sv += v
            }
        }
        return Sum(i, ex, rf, sv)
    }

    fun byCategory(list: List<Tx>, latest: Double, useLatest: Boolean): List<Pair<Long?, Long>> =
        list.filter { it.transactionType == "EXPENSE" || it.transactionType == "REFUND" }
            .groupBy { it.categoryId }
            .map { (k, v) -> k to v.sumOf { (if (it.transactionType == "EXPENSE") 1 else -1) * cny(it, latest, useLatest) } }
            .filter { it.second > 0 }.sortedByDescending { it.second }

    fun byAccount(list: List<Tx>, latest: Double, useLatest: Boolean): List<Pair<Long, Long>> =
        list.filter { it.transactionType == "EXPENSE" || it.transactionType == "REFUND" }
            .groupBy { it.accountId }
            .map { (k, v) -> k to v.sumOf { (if (it.transactionType == "EXPENSE") 1 else -1) * cny(it, latest, useLatest) } }
            .filter { it.second > 0 }.sortedByDescending { it.second }

    /** label, income, expense per bucket (hours/3 for a day, weekdays, days of month, months). */
    fun buckets(p: Period, list: List<Tx>, s: LocalDate, e: LocalDate, latest: Double, useLatest: Boolean): List<Triple<String, Long, Long>> {
        val months = listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")
        val days = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
        val n = when (p) { Period.DAY -> 8; Period.WEEK -> 7; Period.YEAR -> 12; Period.MONTH -> ChronoUnit.DAYS.between(s, e).toInt() }
        val labels = when (p) {
            Period.DAY -> List(8) { "${it * 3}h" }
            Period.WEEK -> days
            Period.YEAR -> months
            Period.MONTH -> List(n) { s.plusDays(it.toLong()).dayOfMonth.toString() }
        }
        val inc = LongArray(n); val exp = LongArray(n)
        for (t in list) {
            val dt = Instant.ofEpochMilli(t.timestamp).atZone(ZoneId.systemDefault())
            val idx = when (p) {
                Period.DAY -> dt.hour / 3
                Period.WEEK -> dt.dayOfWeek.value - 1
                Period.YEAR -> dt.monthValue - 1
                Period.MONTH -> ChronoUnit.DAYS.between(s, dt.toLocalDate()).toInt()
            }.coerceIn(0, n - 1)
            val v = cny(t, latest, useLatest)
            when (t.transactionType) {
                "INCOME" -> inc[idx] += v
                "EXPENSE" -> exp[idx] += v
                "REFUND" -> exp[idx] -= v
            }
        }
        return List(n) { Triple(labels[it], inc[it], exp[it].coerceAtLeast(0)) }
    }

    /** Pure balance rule: initial + income + refund + transfers in - expense - transfers out. */
    fun balance(initial: Long, txs: List<Tx>): Long = initial + txs.filter { it.status == "CONFIRMED" }.sumOf {
        when (it.transactionType) { "INCOME", "REFUND", "TRANSFER_IN" -> it.amount; else -> -it.amount }
    }
}
