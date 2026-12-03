package com.moneytracker

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

// ---------- Settings (DataStore) ----------
val Context.ds by preferencesDataStore("settings")

object K {
    val listenerOn = booleanPreferencesKey("listenerOn")
    val alipay = booleanPreferencesKey("alipay")
    val wechat = booleanPreferencesKey("wechat")
    val auto = booleanPreferencesKey("auto")
    val theme = stringPreferencesKey("theme")
    val startDay = intPreferencesKey("startDay")
    val income = longPreferencesKey("income")
    val limit = longPreferencesKey("limit")
    val saveTarget = longPreferencesKey("saveTarget")
    val useLatest = booleanPreferencesKey("useLatest")
    val nDetected = booleanPreferencesKey("nDetected")
    val nBudget = booleanPreferencesKey("nBudget")
    val nGoal = booleanPreferencesKey("nGoal")
    val nRate = booleanPreferencesKey("nRate")
    val nReminder = booleanPreferencesKey("nReminder")
    val sound = booleanPreferencesKey("sound")
    val vibrate = booleanPreferencesKey("vibrate")
    val rateFailed = booleanPreferencesKey("rateFailed")
    val alertKey = stringPreferencesKey("alertKey")
    val seeded = booleanPreferencesKey("seeded")
}

data class Cfg(
    val listenerOn: Boolean = false, val alipay: Boolean = true, val wechat: Boolean = true,
    val auto: Boolean = false, val theme: String = "system", val startDay: Int = 1,
    val income: Long = 0, val limit: Long = 0, val saveTarget: Long = 0, val useLatest: Boolean = false,
    val nDetected: Boolean = true, val nBudget: Boolean = true, val nGoal: Boolean = true,
    val nRate: Boolean = false, val nReminder: Boolean = false, val sound: Boolean = true,
    val vibrate: Boolean = true, val rateFailed: Boolean = false, val alertKey: String = ""
)

fun Preferences.toCfg() = Cfg(
    this[K.listenerOn] ?: false, this[K.alipay] ?: true, this[K.wechat] ?: true,
    this[K.auto] ?: false, this[K.theme] ?: "system", this[K.startDay] ?: 1,
    this[K.income] ?: 0, this[K.limit] ?: 0, this[K.saveTarget] ?: 0, this[K.useLatest] ?: false,
    this[K.nDetected] ?: true, this[K.nBudget] ?: true, this[K.nGoal] ?: true,
    this[K.nRate] ?: false, this[K.nReminder] ?: false, this[K.sound] ?: true,
    this[K.vibrate] ?: true, this[K.rateFailed] ?: false, this[K.alertKey] ?: ""
)

suspend fun Context.cfg(): Cfg = ds.data.first().toCfg()
suspend fun Context.savePrefs(f: (MutablePreferences) -> Unit) { ds.edit { f(it) } }

// ---------- Events to UI ----------
data class Ev(val msg: String, val action: String? = null)
object Bus { val events = MutableSharedFlow<Ev>(extraBufferCapacity = 16) }

// ---------- Exchange rate (Frankfurter) ----------
object RateApi {
    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000; c.readTimeout = 10000
        try {
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }

    private fun parse(j: JSONObject): Pair<Double, String> {
        val r = if (j.has("rate")) j.getDouble("rate") else j.getJSONObject("rates").getDouble("IDR")
        require(r > 0) { "bad rate" }
        return r to j.optString("date", LocalDate.now().toString())
    }

    private fun fetch(): Pair<Double, String> = try {
        parse(JSONObject(get("https://api.frankfurter.dev/v2/rate/cny/idr")))
    } catch (e: Exception) { // fallback to the same provider's v1 endpoint if v2 shape/route changes
        parse(JSONObject(get("https://api.frankfurter.dev/v1/latest?base=CNY&symbols=IDR")))
    }

    suspend fun refresh(ctx: Context): Boolean = withContext(Dispatchers.IO) {
        try {
            val (rate, date) = fetch()
            AppDb.get(ctx).dao().insertRate(ExchangeRate(baseCurrency = "CNY", targetCurrency = "IDR", rate = rate,
                effectiveDate = date, lastUpdated = System.currentTimeMillis(), source = "Frankfurter"))
            ctx.savePrefs { it[K.rateFailed] = false }
            true
        } catch (e: Exception) {
            ctx.savePrefs { it[K.rateFailed] = true }
            false
        }
    }

    const val STALE_MS = 48L * 3600 * 1000
    fun status(r: ExchangeRate?, failed: Boolean, now: Long = System.currentTimeMillis()) = when {
        r == null -> "No rate yet"
        now - r.lastUpdated > STALE_MS -> "Stale"
        failed -> "Offline (using saved rate)"
        else -> "Updated"
    }
}

// ---------- Notifications ----------
object Notifier {
    const val DETECT = "detect"; const val ALERT = "alert"; const val INFO = "info"

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(DETECT, "Detected payments", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(ALERT, "Budget & goals", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(INFO, "Reminders & exchange rate", NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun show(ctx: Context, id: Int, channel: String, title: String, text: String, page: String? = null, silent: Boolean = false) {
        val i = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (page != null) putExtra("page", page)
        }
        val pi = PendingIntent.getActivity(ctx, id, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, channel).setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title).setContentText(text.lines().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi).setAutoCancel(true).setSilent(silent).build()
        try { NotificationManagerCompat.from(ctx).notify(id, n) } catch (_: SecurityException) { }
    }

    fun feedback(ctx: Context, cfg: Cfg) {
        if (cfg.vibrate) {
            val v = ctx.getSystemService(Vibrator::class.java)
            v?.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE))
        }
        if (cfg.sound) try {
            android.media.RingtoneManager.getRingtone(ctx, android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION))?.play()
        } catch (_: Exception) { }
    }
}

// ---------- Repository / business rules ----------
object Repo {
    private fun dao(ctx: Context) = AppDb.get(ctx).dao()
    private fun bad(m: String): Nothing = throw IllegalArgumentException(m)

    suspend fun seed(ctx: Context) {
        if (ctx.ds.data.first()[K.seeded] == true) return
        val d = dao(ctx)
        if (d.categoryCount() == 0) listOf(
            Category(name = "Food & Beverage", icon = "🍜", color = 0xFFE67E22, keywords = "美团,饿了么,餐,饭,面,粉,咖啡,瑞幸,星巴克,奶茶,蜜雪,喜茶,麦当劳,肯德基,食堂,外卖,coffee"),
            Category(name = "Transportation", icon = "🚇", color = 0xFF3498DB, keywords = "滴滴,地铁,公交,高铁,12306,哈啰,出行,打车,单车,航空"),
            Category(name = "Shopping", icon = "🛍️", color = 0xFF9B59B6, keywords = "淘宝,天猫,京东,拼多多,闲鱼,购物"),
            Category(name = "Necessities", icon = "🧺", color = 0xFF16A085, keywords = "超市,盒马,便利店,全家,罗森,7-eleven,日用,水电"),
            Category(name = "Impulsive", icon = "⚡", color = 0xFFE74C3C),
            Category(name = "Education", icon = "🎓", color = 0xFF2C3E50, keywords = "学校,学费,书,教材,打印,课"),
            Category(name = "Entertainment", icon = "🎬", color = 0xFFF39C12, keywords = "电影,游戏,腾讯视频,哔哩,B站,KTV,演出"),
            Category(name = "Health", icon = "💊", color = 0xFF27AE60, keywords = "药,医院,诊所,体检"),
            Category(name = "Subscription", icon = "🔁", color = 0xFF7F8C8D, keywords = "会员,订阅,Netflix,Spotify,iCloud,VPN"),
            Category(name = "Other", icon = "📦", color = 0xFF95A5A6)
        ).forEach { d.insertCategory(it) }
        if (d.accountCount() == 0) listOf(
            Account(accountName = "Alipay", accountType = "ALIPAY", currency = "CNY", initialBalance = 0, currentBalance = 0),
            Account(accountName = "WeChat Pay", accountType = "WECHAT", currency = "CNY", initialBalance = 0, currentBalance = 0),
            Account(accountName = "Bank of China", accountType = "BANK", currency = "CNY", initialBalance = 0, currentBalance = 0),
            Account(accountName = "Cash", accountType = "CASH", currency = "CNY", initialBalance = 0, currentBalance = 0),
            Account(accountName = "BSI", accountType = "BANK", currency = "IDR", initialBalance = 0, currentBalance = 0),
            Account(accountName = "Bank Jago", accountType = "BANK", currency = "IDR", initialBalance = 0, currentBalance = 0),
            Account(accountName = "blu by BCA", accountType = "BANK", currency = "IDR", initialBalance = 0, currentBalance = 0)
        ).forEach { d.insertAccount(it) }
        ctx.savePrefs { it[K.seeded] = true }
    }

    suspend fun latestRate(ctx: Context): Double = dao(ctx).latestRate()?.rate ?: 0.0

    suspend fun recompute(ctx: Context, accountId: Long) {
        val d = dao(ctx)
        val a = d.account(accountId) ?: return
        d.updateAccount(a.copy(currentBalance = a.initialBalance + d.net(accountId)))
    }

    suspend fun recomputeGoal(ctx: Context, goalId: Long) {
        val d = dao(ctx)
        val g = d.goal(goalId) ?: return
        val r = latestRate(ctx)
        d.updateGoal(g.copy(currentAmount = d.goalTxs(goalId).sumOf { Calc.cny(it, r, false) }))
    }

    fun autoCategory(merchant: String, cats: List<Category>): Long? {
        if (merchant.isBlank()) return cats.firstOrNull { it.name == "Other" }?.id
        val m = merchant.lowercase()
        cats.firstOrNull { c -> c.keywords.split(",").map { it.trim().lowercase() }.any { it.isNotEmpty() && m.contains(it) } }?.let { return it.id }
        return cats.firstOrNull { it.name == "Other" }?.id
    }

    /** Low-level insert (already validated). */
    suspend fun add(ctx: Context, accountId: Long, type: String, amount: Long, categoryId: Long?, merchant: String,
                    source: String, ts: Long, note: String, ref: String? = null): Long {
        val d = dao(ctx)
        val acc = d.account(accountId) ?: bad("Account not found")
        val rate = latestRate(ctx)
        val id = d.insertTx(Tx(accountId = accountId, amount = amount, currency = acc.currency, exchangeRate = rate,
            convertedAmount = convertAmount(amount, acc.currency, rate), transactionType = type, categoryId = categoryId,
            merchant = merchant.trim(), source = source, timestamp = ts, notificationReference = ref, note = note))
        recompute(ctx, accountId)
        if (type == "EXPENSE") budgetCheck(ctx)
        return id
    }

    suspend fun saveTx(ctx: Context, editing: Tx?, type: String, accountId: Long?, toId: Long?, amountText: String,
                       categoryId: Long?, merchant: String, note: String, ts: Long, source: String = "Manual", ref: String? = null) {
        val d = dao(ctx)
        if (editing != null && editing.transactionType.startsWith("TRANSFER")) bad("Transfers can't be edited. Delete and create again.")
        val acc = d.account(accountId ?: -1) ?: bad("Select an account")
        val amt = parseMinor(amountText, acc.currency) ?: bad("Enter a valid amount greater than 0")
        if (type == "TRANSFER") {
            val to = d.account(toId ?: -1) ?: bad("Select destination account")
            if (to.id == acc.id) bad("Source and destination must be different")
            transfer(ctx, acc, to, amt, ts, note, null)
            return
        }
        val cat = if (type == "EXPENSE" || type == "REFUND") categoryId ?: autoCategory(merchant, d.categoriesNow()) else null
        if (editing == null) { add(ctx, acc.id, type, amt, cat, merchant, source, ts, note, ref); return }
        val rate = if (editing.exchangeRate > 0 && editing.currency == acc.currency) editing.exchangeRate else latestRate(ctx)
        d.updateTx(editing.copy(accountId = acc.id, amount = amt, currency = acc.currency, exchangeRate = rate,
            convertedAmount = convertAmount(amt, acc.currency, rate), transactionType = type, categoryId = cat,
            merchant = merchant.trim(), timestamp = ts, note = note))
        recompute(ctx, editing.accountId); recompute(ctx, acc.id)
    }

    suspend fun transfer(ctx: Context, from: Account, to: Account, amt: Long, ts: Long, note: String, goalId: Long?) {
        val d = dao(ctx)
        val rate = latestRate(ctx)
        val toAmt = when {
            from.currency == to.currency -> amt
            rate <= 0 -> bad("Exchange rate not available yet. Connect to the internet once.")
            from.currency == "CNY" -> fenToIdr(amt, rate)
            else -> idrToFen(amt, rate)
        }
        val g = UUID.randomUUID().toString()
        d.insertTx(Tx(accountId = from.id, amount = amt, currency = from.currency, exchangeRate = rate,
            convertedAmount = convertAmount(amt, from.currency, rate), transactionType = "TRANSFER_OUT",
            merchant = "→ ${to.accountName}", timestamp = ts, note = note, transferGroup = g))
        d.insertTx(Tx(accountId = to.id, amount = toAmt, currency = to.currency, exchangeRate = rate,
            convertedAmount = convertAmount(toAmt, to.currency, rate), transactionType = "TRANSFER_IN",
            merchant = "← ${from.accountName}", timestamp = ts, note = note, transferGroup = g))
        recompute(ctx, from.id); recompute(ctx, to.id)
    }

    suspend fun deleteTx(ctx: Context, t: Tx) {
        val d = dao(ctx)
        val ids = mutableSetOf(t.accountId)
        val g = t.transferGroup
        if (g != null) { d.group(g).forEach { ids += it.accountId }; d.deleteGroup(g) } else d.deleteTx(t.id)
        ids.forEach { recompute(ctx, it) }
        t.goalId?.let { recomputeGoal(ctx, it) }
    }

    suspend fun saveAccount(ctx: Context, a: Account?, name: String, type: String, cur: String, initialText: String) {
        val d = dao(ctx)
        if (name.isBlank()) bad("Account name is required")
        val t = initialText.trim()
        val init = if (t.isEmpty() || t.toDoubleOrNull() == 0.0) 0L else parseMinor(t, cur) ?: bad("Invalid initial balance")
        if (a == null) {
            val id = d.insertAccount(Account(accountName = name.trim(), accountType = type, currency = cur, initialBalance = init, currentBalance = init))
            recompute(ctx, id)
        } else {
            if (cur != a.currency && d.txOfAccount(a.id).isNotEmpty()) bad("Can't change currency of an account that has transactions")
            d.updateAccount(a.copy(accountName = name.trim(), accountType = type, currency = cur, initialBalance = init))
            recompute(ctx, a.id)
        }
    }

    suspend fun deleteAccount(ctx: Context, a: Account) {
        val d = dao(ctx)
        val others = mutableSetOf<Long>(); val goals = mutableSetOf<Long>()
        d.txOfAccount(a.id).forEach { t ->
            t.goalId?.let { goals += it }
            t.transferGroup?.let { g -> d.group(g).filter { it.accountId != a.id }.forEach { others += it.accountId }; d.deleteGroup(g) }
        }
        d.deleteTxOfAccount(a.id); d.deleteAccount(a.id)
        others.forEach { recompute(ctx, it) }; goals.forEach { recomputeGoal(ctx, it) }
    }

    suspend fun deposit(ctx: Context, goalId: Long, accountId: Long?, amountText: String) {
        val d = dao(ctx)
        val goal = d.goal(goalId) ?: bad("Goal not found")
        val acc = d.account(accountId ?: -1) ?: bad("Select an account")
        val amt = parseMinor(amountText, acc.currency) ?: bad("Enter a valid amount greater than 0")
        if (amt > acc.currentBalance) bad("Insufficient balance in ${acc.accountName}")
        val rate = latestRate(ctx)
        d.insertTx(Tx(accountId = acc.id, amount = amt, currency = acc.currency, exchangeRate = rate,
            convertedAmount = convertAmount(amt, acc.currency, rate), transactionType = "TRANSFER_OUT",
            merchant = "Saving: ${goal.goalName}", source = "Savings", timestamp = System.currentTimeMillis(), goalId = goalId))
        recompute(ctx, acc.id); recomputeGoal(ctx, goalId)
        val g2 = d.goal(goalId)!!
        if (g2.currentAmount >= g2.targetAmount && goal.currentAmount < goal.targetAmount && ctx.cfg().nGoal)
            Notifier.show(ctx, 3000 + goalId.toInt(), Notifier.ALERT, "Goal reached 🎉", "${g2.goalName}: ${Fmt.cny(g2.currentAmount)} saved")
    }

    suspend fun confirmPending(ctx: Context, p: Pending, type: String, accountId: Long?, amountText: String, categoryId: Long?, merchant: String, note: String, ts: Long) {
        saveTx(ctx, null, type, accountId, null, amountText, categoryId, merchant, note, ts, p.source, p.notificationReference)
        dao(ctx).deletePending(p.id)
    }

    suspend fun budgetCheck(ctx: Context) {
        val cfg = ctx.cfg()
        if (!cfg.nBudget || cfg.limit <= 0) return
        val now = System.currentTimeMillis()
        val (s, e) = Rng.dates(Period.MONTH, now, 0, cfg.startDay)
        val rate = latestRate(ctx)
        val spent = Calc.summarize(Calc.inRange(dao(ctx).txsNow(), Rng.ms(s), Rng.ms(e)), rate, cfg.useLatest).netExpense
        val level = if (spent >= cfg.limit) 2 else if (spent * 10 >= cfg.limit * 8) 1 else 0
        val key = "$s:$level"
        if (level > 0 && cfg.alertKey != key) {
            ctx.savePrefs { it[K.alertKey] = key }
            Notifier.show(ctx, 2000, Notifier.ALERT, if (level == 2) "Budget exceeded" else "Budget almost used up",
                "Spent ${Fmt.cny(spent)} of ${Fmt.cny(cfg.limit)} this period")
        }
    }

    fun csv(txs: List<Tx>, accs: Map<Long, Account>, cats: Map<Long, Category>, latest: Double, useLatest: Boolean): String {
        val f = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        val sb = StringBuilder("\uFEFFdate,type,account,category,merchant,source,amount,currency,amount_cny,amount_idr,note\n")
        txs.sortedBy { it.timestamp }.forEach { t ->
            val amt = if (t.currency == "IDR") t.amount.toString() else String.format(Locale.US, "%.2f", t.amount / 100.0)
            sb.append(listOf(f.format(Date(t.timestamp)), t.transactionType, q(accs[t.accountId]?.accountName ?: ""),
                q(t.categoryId?.let { cats[it]?.name } ?: ""), q(t.merchant), q(t.source), amt, t.currency,
                String.format(Locale.US, "%.2f", Calc.cny(t, latest, useLatest) / 100.0), Calc.idr(t, latest, useLatest), q(t.note)).joinToString(",")).append('\n')
        }
        return sb.toString()
    }

    suspend fun writeText(ctx: Context, uri: Uri, text: String) = withContext(Dispatchers.IO) {
        ctx.contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    suspend fun backup(ctx: Context, uri: Uri) = withContext(Dispatchers.IO) {
        ctx.contentResolver.openOutputStream(uri)!!.use { o -> ctx.getDatabasePath(AppDb.NAME).inputStream().use { it.copyTo(o) } }
    }

    suspend fun restore(ctx: Context, uri: Uri) {
        withContext(Dispatchers.IO) {
            val tmp = File(ctx.cacheDir, "restore.db")
            ctx.contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
            val head = ByteArray(16).also { b -> tmp.inputStream().use { it.read(b) } }
            if (String(head, Charsets.ISO_8859_1) != "SQLite format 3\u0000") bad("Not a valid Money Tracker backup file")
            AppDb.close()
            val f = ctx.getDatabasePath(AppDb.NAME)
            tmp.copyTo(f, overwrite = true)
            listOf("-wal", "-shm", "-journal").forEach { File(f.path + it).delete() }
        }
        restart(ctx)
    }

    suspend fun reset(ctx: Context) {
        withContext(Dispatchers.IO) { AppDb.get(ctx).clearAllTables() }
        ctx.ds.edit { it.clear() }
        seed(ctx)
    }

    private fun restart(ctx: Context) {
        val i = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ctx.startActivity(i)
        Runtime.getRuntime().exit(0)
    }
}

// ---------- Smart Payment processing ----------
object Processor {
    const val ALIPAY = "com.eg.android.AlipayGphone"
    const val WECHAT = "com.tencent.mm"
    private val lock = Mutex()

    private fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    suspend fun handle(ctx: Context, pkg: String, text: String, key: String, post: Long) {
        val cfg = ctx.cfg()
        if (!cfg.listenerOn) return
        val src = if (pkg == ALIPAY) "Alipay" else "WeChat Pay"
        if ((src == "Alipay" && !cfg.alipay) || (src == "WeChat Pay" && !cfg.wechat)) return
        val p = Parser.parse(text) // raw text is never stored
        if (!p.isPayment) return
        process(ctx, src, p, key, post, cfg)
    }

    private suspend fun process(ctx: Context, src: String, p: Parsed, key: String, post: Long, cfg: Cfg): Unit = lock.withLock<Unit> {
        val d = AppDb.get(ctx).dao()
        val ref = sha("$src|$key|$post")
        val content = sha("$src|${p.type}|${p.amountFen}|${p.merchant}")
        val now = System.currentTimeMillis()
        if (d.logCount(ref, 0) > 0 || d.logCount(content, now - 120_000) > 0) return@withLock // duplicate
        d.insertLog(DetectionLog(hash = ref, time = now, result = p.type))
        d.insertLog(DetectionLog(hash = content, time = now, result = p.type))

        if (p.type == "CANCELLED") {
            Bus.events.tryEmit(Ev("$src: payment cancelled/failed — not recorded"))
            return@withLock
        }
        val accType = if (src == "Alipay") "ALIPAY" else "WECHAT"
        val acc = d.accountsNow().firstOrNull { it.accountType == accType }
        val status = when {
            acc == null -> "NO_ACCOUNT"
            p.amountFen == null -> "NO_AMOUNT"
            p.type == "UNKNOWN" -> "UNKNOWN_TYPE"
            acc.currency != "CNY" -> "CURRENCY_MISMATCH"
            else -> "OK"
        }
        val merchant = p.merchant
        if (status != "OK" || !cfg.auto) {
            d.insertPending(Pending(source = src, detectedAmount = p.amountFen ?: 0, merchant = merchant, timestamp = post,
                detectionStatus = if (status == "OK") "AWAITING_CONFIRMATION" else status, detectedType = p.type, notificationReference = ref))
            Bus.events.tryEmit(Ev("$src payment needs your confirmation", "pending"))
            if (cfg.nDetected) Notifier.show(ctx, 1000 + (now % 1000).toInt(), Notifier.DETECT, "Transaction needs confirmation",
                "Source: $src\nAmount: ${p.amountFen?.let { Fmt.cny(it) } ?: "unknown"}\nTap to review", "pending")
            return@withLock
        }
        val fen = p.amountFen!!
        val cats = d.categoriesNow()
        val catId = if (p.type == "INCOME") null else Repo.autoCategory(merchant, cats)
        Repo.add(ctx, acc!!.id, p.type, fen, catId, merchant.ifBlank { "$src payment" }, src, post, "", ref)
        val rate = Repo.latestRate(ctx)
        val sign = if (p.type == "EXPENSE") -1 else 1
        val typeName = p.type.lowercase().replaceFirstChar { it.uppercase() }
        val idr = if (rate > 0) Fmt.idr(fenToIdr(fen, rate)) else "—"
        val body = "Source: $src\nType: $typeName\nAmount: ${Fmt.cny(sign * fen)}\nEstimated IDR: $idr\n" +
            "Category: ${cats.firstOrNull { it.id == catId }?.name ?: "-"}\nStatus: Successfully Recorded"
        Bus.events.tryEmit(Ev("$src · $typeName ${Fmt.cny(sign * fen)} recorded", "tx"))
        if (cfg.nDetected) {
            Notifier.show(ctx, 1000 + (now % 1000).toInt(), Notifier.DETECT, "TRANSACTION DETECTED", body, "tx", silent = true)
            Notifier.feedback(ctx, cfg)
        }
        Unit
    }
}

// ---------- Android components ----------
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.channels(this)
        CoroutineScope(Dispatchers.IO).launch { Repo.seed(this@App) }
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("rates", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RateWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }
}

class RateWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val ok = RateApi.refresh(ctx)
        val cfg = ctx.cfg()
        if (cfg.nRate) {
            val r = AppDb.get(ctx).dao().latestRate()
            if (ok) Notifier.show(ctx, 4000, Notifier.INFO, "Exchange rate updated", "1 CNY = ${Fmt.rate(r?.rate ?: 0.0)}", silent = true)
            else if (RateApi.status(r, true) == "Stale") Notifier.show(ctx, 4001, Notifier.INFO, "Exchange rate is stale", "Couldn't refresh for over 48 hours. Using the last saved rate.")
        }
        return Result.success()
    }
}

class ReminderWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        Notifier.show(applicationContext, 4100, Notifier.INFO, "Money Tracker", "Don't forget to record today's transactions.")
        return Result.success()
    }
}

suspend fun Repo.deleteGoal(ctx: Context, goalId: Long) {
    // Deposits go back to their accounts so no money disappears.
    val d = AppDb.get(ctx).dao()
    val accs = d.goalTxs(goalId).map { it.accountId }.toSet()
    d.goalTxs(goalId).forEach { d.deleteTx(it.id) }
    d.deleteGoal(goalId)
    accs.forEach { recompute(ctx, it) }
}
