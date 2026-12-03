package com.moneytracker

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/** Pure logic (no Android deps) so it can be unit-tested on a plain JVM. */

object Fmt {
    fun cny(fen: Long, plus: Boolean = false): String {
        val s = String.format(Locale.US, "%,.2f", abs(fen) / 100.0)
        val sign = if (fen < 0) "-" else if (plus) "+" else ""
        return sign + "¥" + s
    }

    fun idr(v: Long): String {
        val sym = DecimalFormatSymbols(Locale.US).apply { groupingSeparator = '.' }
        return (if (v < 0) "-" else "") + "Rp" + DecimalFormat("#,###", sym).format(abs(v))
    }

    fun rate(r: Double): String = "Rp" + DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US)).format(r)
}

fun fenToIdr(fen: Long, rate: Double): Long = Math.round(fen / 100.0 * rate)
fun idrToFen(idr: Long, rate: Double): Long = Math.round(idr / rate * 100.0)
fun convertAmount(amount: Long, cur: String, rate: Double): Long =
    if (rate <= 0) 0 else if (cur == "CNY") fenToIdr(amount, rate) else idrToFen(amount, rate)

/** CNY -> fen (x100). IDR -> whole rupiah. Returns null if invalid or <= 0. */
fun parseMinor(raw: String, cur: String): Long? {
    val s = raw.trim()
    if (s.isEmpty()) return null
    return if (cur == "IDR") s.replace(".", "").replace(",", "").toLongOrNull()?.takeIf { it > 0 }
    else s.replace(",", "").toBigDecimalOrNull()?.multiply(BigDecimal(100))
        ?.setScale(0, RoundingMode.HALF_UP)?.toLong()?.takeIf { it > 0 }
}

fun minorToText(v: Long, cur: String): String =
    if (cur == "IDR") v.toString() else String.format(Locale.US, "%.2f", v / 100.0)

enum class Period { DAY, WEEK, MONTH, YEAR }

object Rng {
    private fun anchor(d: LocalDate, sd: Int) = d.withDayOfMonth(min(sd, d.lengthOfMonth()))

    /** [start, end) as dates. MONTH honours the custom budget start day (1..28). */
    fun dates(p: Period, now: Long, offset: Int, startDay: Int): Pair<LocalDate, LocalDate> {
        val d = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
        val o = offset.toLong()
        return when (p) {
            Period.DAY -> d.plusDays(o).let { it to it.plusDays(1) }
            Period.WEEK -> d.with(DayOfWeek.MONDAY).plusWeeks(o).let { it to it.plusWeeks(1) }
            Period.MONTH -> {
                val a = anchor(d, startDay)
                val base = (if (d >= a) d else d.minusMonths(1)).withDayOfMonth(1).plusMonths(o)
                anchor(base, startDay) to anchor(base.plusMonths(1), startDay)
            }
            Period.YEAR -> d.withDayOfYear(1).plusYears(o).let { it to it.plusYears(1) }
        }
    }

    fun ms(d: LocalDate): Long = d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

data class Parsed(val isPayment: Boolean, val type: String, val amountFen: Long?, val merchant: String)

/** Parses Alipay / WeChat Pay notification text (Chinese). Wording varies by app version: tune keywords on a real device. */
object Parser {
    private val amount = Regex("""(?:[¥￥]|RMB|CNY)\s*(\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)|(\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)\s*(?:元|CNY|RMB)""")
    private val payWords = Regex("支付|付款|收款|到账|转账|红包|退款|消费|扣款|交易|入账|账单|付了")
    private val cancel = Regex("取消|已关闭|交易关闭|失败|未成功|超时|未支付")
    private val refund = Regex("退款|已退回|退回")
    private val income = Regex("收款|到账|已收到|收到|入账|向你转账|转账给你|红包")
    private val expense = Regex("支付成功|付款成功|已支付|支付了|付了|消费|扣款|交易成功|付款")
    private val merch1 = Regex("""(?:商户|商家|收款方|付款方)[:：]\s*([^\s,，。;；]{1,24})""")
    private val merch2 = Regex("""(?:向|在|给)\s*([^\s,，。:：¥￥]{1,24}?)\s*(?:付款|支付|消费|转账|付了)""")

    fun parse(text: String): Parsed {
        if (!payWords.containsMatchIn(text)) return Parsed(false, "UNKNOWN", null, "")
        val type = when {
            cancel.containsMatchIn(text) -> "CANCELLED"
            refund.containsMatchIn(text) -> "REFUND"
            income.containsMatchIn(text) -> "INCOME"
            expense.containsMatchIn(text) -> "EXPENSE"
            else -> "UNKNOWN"
        }
        val m = amount.find(text)
        val s = m?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
        val fen = s?.replace(",", "")?.toBigDecimalOrNull()?.multiply(BigDecimal(100))
            ?.setScale(0, RoundingMode.HALF_UP)?.toLong()?.takeIf { it > 0 }
        val merchant = (merch1.find(text) ?: merch2.find(text))?.groupValues?.get(1)?.trim() ?: ""
        return Parsed(true, type, fen, merchant)
    }
}
