@file:OptIn(ExperimentalMaterial3Api::class)

package com.moneytracker

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.datastore.preferences.core.emptyPreferences
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.time.LocalDate
import java.time.ZoneId

// ---------- Budget & saving goals ----------
@Composable
fun BudgetScreen(vm: VM, env: Env) {
    val txs by vm.txs.collectAsState(); val cats by vm.cats.collectAsState(); val budgets by vm.budgets.collectAsState()
    val goals by vm.goals.collectAsState(); val cfg by vm.cfg.collectAsState()
    val now = System.currentTimeMillis()
    val (s, e) = Rng.dates(Period.MONTH, now, 0, cfg.startDay)
    val cur = Calc.inRange(txs, Rng.ms(s), Rng.ms(e))
    val sum = Calc.summarize(cur, env.rate, env.useLatest)
    val spentBy = Calc.byCategory(cur, env.rate, env.useLatest).toMap()
    val bMap = budgets.filter { it.month == s.monthValue && it.year == s.year }.associateBy { it.categoryId }
    var plan by remember { mutableStateOf(false) }
    var catEdit by remember { mutableStateOf<Category?>(null) }
    var newGoal by remember { mutableStateOf(false) }
    var depositTo by remember { mutableStateOf<SavingGoal?>(null) }

    ListPage {
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Title("Plan · ${s.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${s.year}"); Spacer(Modifier.weight(1f))
                    TextButton(onClick = { plan = true }) { Text("Edit") }
                }
                Text("Monthly income: ${Fmt.cny(cfg.income)}   (actual ${Fmt.cny(sum.income)})", fontSize = 13.sp)
                Text("Spending limit: ${if (cfg.limit > 0) Fmt.cny(cfg.limit) else "not set"}", fontSize = 13.sp)
                Text("Saving target: ${Fmt.cny(cfg.saveTarget)}   (saved ${Fmt.cny(sum.saved)})", fontSize = 13.sp)
                if (cfg.limit > 0) {
                    val used = sum.netExpense
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) { Text("Remaining ${Fmt.cny(cfg.limit - used)}", Modifier.weight(1f)); StatusChip(used, cfg.limit) }
                    LinearProgressIndicator(progress = (used.toFloat() / cfg.limit).coerceIn(0f, 1f),
                        color = if (used >= cfg.limit) ExpColor else if (used * 10 >= cfg.limit * 8) WarnColor else IncColor,
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)))
                    Text("${used * 100 / cfg.limit}% used", fontSize = 12.sp, color = dim)
                }
            }
        }
        item { Title("Category budgets") }
        items(cats, key = { it.id }) { c ->
            val spent = spentBy[c.id] ?: 0L; val b = bMap[c.id]
            Panel(onClick = { catEdit = c }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(catIcon(c), catColor(c)); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.name, fontWeight = FontWeight.Medium)
                        Amt(if (b != null) "${Fmt.cny(spent)} of ${Fmt.cny(b.budgetAmount)} · left ${Fmt.cny(b.budgetAmount - spent)}" else "${Fmt.cny(spent)} spent · tap to set budget", fontSize = 12.sp, color = dim)
                    }
                    if (b != null) StatusChip(spent, b.budgetAmount)
                }
                if (b != null) LinearProgressIndicator(progress = (spent.toFloat() / b.budgetAmount).coerceIn(0f, 1f),
                    color = if (spent >= b.budgetAmount) ExpColor else if (spent * 10 >= b.budgetAmount * 8) WarnColor else IncColor,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(6.dp).clip(RoundedCornerShape(3.dp)))
            }
        }
        item { Row(verticalAlignment = Alignment.CenterVertically) { Title("Saving goals"); Spacer(Modifier.weight(1f)); TextButton(onClick = { newGoal = true }) { Text("+ New goal") } } }
        if (goals.isEmpty()) item { Text("e.g. Emergency Fund, Gadget Fund, Education Fund, Personal Savings", color = dim) }
        items(goals, key = { it.id }) { g ->
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) { IconTile(Icons.Rounded.Savings, IncColor); Spacer(Modifier.width(12.dp)); Text(g.goalName, fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(8.dp))
                Text("${Fmt.cny(g.currentAmount)} of ${Fmt.cny(g.targetAmount)} · ${(g.currentAmount * 100 / g.targetAmount.coerceAtLeast(1))}%", fontSize = 13.sp)
                g.deadline?.let { Text("Deadline: ${java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()}", fontSize = 12.sp, color = dim) }
                LinearProgressIndicator(progress = (g.currentAmount.toFloat() / g.targetAmount.coerceAtLeast(1)).coerceIn(0f, 1f),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).height(8.dp).clip(RoundedCornerShape(4.dp)))
                Row {
                    Button(onClick = { depositTo = g }) { Text("Deposit") }
                    TextButton(onClick = { vm.go { Repo.deleteGoal(vm.app, g.id) } }) { Text("Delete (refund deposits)", color = ExpColor) }
                }
            }
        }
        item { Text("Deposits move money from an account into the goal. They are not counted as expenses.", fontSize = 12.sp, color = dim) }
    }

    if (plan) {
        var inc by remember { mutableStateOf(if (cfg.income > 0) minorToText(cfg.income, "CNY") else "") }
        var lim by remember { mutableStateOf(if (cfg.limit > 0) minorToText(cfg.limit, "CNY") else "") }
        var sv by remember { mutableStateOf(if (cfg.saveTarget > 0) minorToText(cfg.saveTarget, "CNY") else "") }
        AlertDialog(onDismissRequest = { plan = false }, title = { Text("Monthly plan (CNY)") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Monthly income", inc, { inc = it }, true); Field("Spending limit", lim, { lim = it }, true); Field("Saving target", sv, { sv = it }, true)
            }
        }, confirmButton = {
            TextButton(onClick = {
                val a = fenOrZero(inc); val b = fenOrZero(lim); val c = fenOrZero(sv)
                if (a == null || b == null || c == null) Bus.events.tryEmit(Ev("Enter valid amounts"))
                else { vm.pref { it[K.income] = a; it[K.limit] = b; it[K.saveTarget] = c }; plan = false }
            }) { Text("Save") }
        }, dismissButton = { TextButton(onClick = { plan = false }) { Text("Cancel") } })
    }
    catEdit?.let { c ->
        val b = bMap[c.id]
        var amt by remember { mutableStateOf(b?.let { minorToText(it.budgetAmount, "CNY") } ?: "") }
        AlertDialog(onDismissRequest = { catEdit = null }, title = { Text("${c.name} budget (CNY)") },
            text = { Field("Budget this period (blank = none)", amt, { amt = it }, true) },
            confirmButton = {
                TextButton(onClick = {
                    val v = fenOrZero(amt)
                    if (v == null) Bus.events.tryEmit(Ev("Enter a valid amount"))
                    else vm.go(onOk = { catEdit = null }) {
                        vm.dao.deleteBudget(c.id, s.monthValue, s.year)
                        if (v > 0) vm.dao.insertBudget(Budget(categoryId = c.id, budgetAmount = v, month = s.monthValue, year = s.year))
                    }
                }) { Text("Save") }
            }, dismissButton = { TextButton(onClick = { catEdit = null }) { Text("Cancel") } })
    }
    if (newGoal) {
        var name by remember { mutableStateOf("") }; var tgt by remember { mutableStateOf("") }; var dl by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { newGoal = false }, title = { Text("New saving goal") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Goal name", name, { name = it }); Field("Target amount (CNY)", tgt, { tgt = it }, true); Field("Deadline (optional, yyyy-MM-dd)", dl, { dl = it })
            }
        }, confirmButton = {
            TextButton(onClick = {
                vm.go(onOk = { newGoal = false }) {
                    if (name.isBlank()) throw IllegalArgumentException("Goal name is required")
                    val t = parseMinor(tgt, "CNY") ?: throw IllegalArgumentException("Enter a valid target amount")
                    val d = if (dl.isBlank()) null else try { Rng.ms(LocalDate.parse(dl.trim())) } catch (_: Exception) { throw IllegalArgumentException("Deadline must be yyyy-MM-dd") }
                    vm.dao.insertGoal(SavingGoal(goalName = name.trim(), targetAmount = t, deadline = d))
                }
            }) { Text("Create") }
        }, dismissButton = { TextButton(onClick = { newGoal = false }) { Text("Cancel") } })
    }
    depositTo?.let { g ->
        val accs by vm.accounts.collectAsState()
        var accId by remember { mutableStateOf<Long?>(accs.firstOrNull()?.id) }; var amt by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { depositTo = null }, title = { Text("Deposit to ${g.goalName}") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Pick("From account", accs.map { it.id as Long? to "${it.accountName} (${it.currency})" }, accId) { accId = it }
                Field("Amount (${accs.firstOrNull { it.id == accId }?.currency ?: "CNY"})", amt, { amt = it }, true)
            }
        }, confirmButton = {
            TextButton(onClick = { vm.go(onOk = { depositTo = null }) { Repo.deposit(vm.app, g.id, accId, amt) } }) { Text("Deposit") }
        }, dismissButton = { TextButton(onClick = { depositTo = null }) { Text("Cancel") } })
    }
}

// ---------- Reports ----------
@Composable
fun Reports(vm: VM, env: Env) {
    val txs by vm.txs.collectAsState(); val goals by vm.goals.collectAsState(); val cfg by vm.cfg.collectAsState()
    var period by rememberSaveable { mutableStateOf("MONTH") }
    var off by rememberSaveable { mutableStateOf(0) }
    var csvText by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.go { Repo.writeText(ctx, uri, csvText); Bus.events.tryEmit(Ev("CSV exported")) }
    }
    val p = Period.valueOf(period)
    val now = System.currentTimeMillis()
    val (s, e) = Rng.dates(p, now, off, cfg.startDay)
    val cur = Calc.inRange(txs, Rng.ms(s), Rng.ms(e))
    val sum = Calc.summarize(cur, env.rate, env.useLatest)
    val (ps, pe) = Rng.dates(p, now, off - 1, cfg.startDay)
    val prev = Calc.summarize(Calc.inRange(txs, Rng.ms(ps), Rng.ms(pe)), env.rate, env.useLatest)
    val months = (-5..0).map { o ->
        val (a, b) = Rng.dates(Period.MONTH, now, o, cfg.startDay)
        val m = Calc.summarize(Calc.inRange(txs, Rng.ms(a), Rng.ms(b)), env.rate, env.useLatest)
        Triple(a.month.name.take(3), m.income, m.netExpense.coerceAtLeast(0))
    }
    ListPage {
        item { Chips(periodChips, period) { period = it; off = 0 } }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { off-- }) { Icon(Icons.Rounded.ChevronLeft, "Previous") }
                Text("$s → ${e.minusDays(1)}", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                IconButton(onClick = { if (off < 0) off++ }) { Icon(Icons.Rounded.ChevronRight, "Next") }
            }
        }
        item {
            Panel {
                Row {
                    Column(Modifier.weight(1f)) { Text("Income", color = dim, fontSize = 12.sp); Text(Fmt.cny(sum.income), color = IncColor, fontWeight = FontWeight.Bold); if (env.rate > 0) Text("≈ " + Fmt.idr(fenToIdr(sum.income, env.rate)), fontSize = 11.sp, color = dim) }
                    Column(Modifier.weight(1f)) { Text("Expense", color = dim, fontSize = 12.sp); Text(Fmt.cny(sum.netExpense), color = ExpColor, fontWeight = FontWeight.Bold); if (env.rate > 0) Text("≈ " + Fmt.idr(fenToIdr(sum.netExpense, env.rate)), fontSize = 11.sp, color = dim) }
                }
                Spacer(Modifier.height(8.dp))
                val diff = sum.income - sum.netExpense
                Text("Difference: ${Fmt.cny(diff, plus = true)}", fontWeight = FontWeight.SemiBold)
                Text("Saved this period: ${Fmt.cny(sum.saved)} · all goals: ${Fmt.cny(goals.sumOf { it.currentAmount })}", fontSize = 13.sp)
                if (sum.refund > 0) Text("Refunds already deducted from expense: ${Fmt.cny(sum.refund)}", fontSize = 12.sp, color = dim)
                Text("Previous period: income ${Fmt.cny(prev.income)}, expense ${Fmt.cny(prev.netExpense)}", fontSize = 12.sp, color = dim)
            }
        }
        item { Panel { Title("Income vs expense"); Spacer(Modifier.height(8.dp)); BarChart(Calc.buckets(p, cur, s, e, env.rate, env.useLatest)) } }
        item { Panel { Title("By category"); CatBars(Calc.byCategory(cur, env.rate, env.useLatest), env) } }
        item {
            Panel {
                Title("By account")
                val rows = Calc.byAccount(cur, env.rate, env.useLatest)
                if (rows.isEmpty()) Text("No expenses", color = dim)
                rows.forEach { (id, v) -> Row(Modifier.padding(vertical = 3.dp)) { Text(env.accs[id]?.accountName ?: "?", Modifier.weight(1f)); Text(Fmt.cny(v)) } }
            }
        }
        item { Panel { Title("Last 6 periods (monthly)"); Spacer(Modifier.height(8.dp)); BarChart(months) } }
        item {
            Button(onClick = { csvText = Repo.csv(cur, env.accs, env.cats, env.rate, env.useLatest); csvLauncher.launch("money-tracker-$s.csv") }, Modifier.fillMaxWidth()) { Text("Export this report to CSV") }
        }
        item { Text(if (env.useLatest) "Amounts converted at the latest rate." else "Amounts use the rate saved at each transaction.", fontSize = 12.sp, color = dim) }
    }
}

// ---------- Settings ----------
@Composable
fun SettingsScreen(vm: VM, env: Env, go: (Page) -> Unit) {
    val cfg by vm.cfg.collectAsState(); val accs by vm.accounts.collectAsState(); val cats by vm.cats.collectAsState(); val txs by vm.txs.collectAsState()
    val ctx = LocalContext.current
    var accDlg by remember { mutableStateOf<Account?>(null) }; var accNew by remember { mutableStateOf(false) }
    var catDlg by remember { mutableStateOf<Category?>(null) }; var catNew by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }; var restoreUri by remember { mutableStateOf<Uri?>(null) }
    var startText by remember(cfg.startDay) { mutableStateOf(cfg.startDay.toString()) }
    var csvText by remember { mutableStateOf("") }
    val backupL = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u ->
        if (u != null) vm.go { Repo.backup(ctx, u); Bus.events.tryEmit(Ev("Backup saved")) } }
    val restoreL = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) restoreUri = u }
    val csvL = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { u ->
        if (u != null) vm.go { Repo.writeText(ctx, u, csvText); Bus.events.tryEmit(Ev("Data exported")) } }

    ListPage {
        item {
            Panel(onClick = { go(Page.Listener) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Rounded.Sensors, if (cfg.listenerOn) IncColor else Color.Gray); Spacer(Modifier.width(12.dp))
                    Column { Text("Smart Payment Listener", fontWeight = FontWeight.SemiBold); Text(if (cfg.listenerOn) "Enabled · tap to configure" else "Disabled · tap to set up", color = dim, fontSize = 13.sp) }
                }
            }
        }
        item {
            val prefs by ctx.ds.data.collectAsState(initial = emptyPreferences())
            val ttsOn = prefs[TtsK.on] ?: false
            val lang = prefs[TtsK.lang] ?: "id"
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Rounded.RecordVoiceOver, IncColor); Spacer(Modifier.width(12.dp))
                    Column { Text("Voice announcement", fontWeight = FontWeight.SemiBold); Text("Reads the amount aloud when a payment is detected", fontSize = 12.sp, color = dim) }
                }
                SwitchRow("Speak amount on detection", ttsOn) { v -> vm.pref { it[TtsK.on] = v } }
                Chips(listOf("id" to "Bahasa Indonesia", "en" to "English", "zh" to "中文"), lang) { v -> vm.pref { it[TtsK.lang] = v } }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { Speaker.speak(ctx, Voice.sample(lang), Voice.locale(lang)) { m -> Bus.events.tryEmit(Ev(m)) } }) {
                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Test voice")
                }
                Text("Uses Android's built-in offline text-to-speech. If a language is silent, install its voice data in Android Settings > Text-to-speech.", fontSize = 11.sp, color = dim)
            }
        }
        item {
            Panel {
                Title("Recording mode")
                Chips(listOf("AUTO" to "Auto Record", "CONFIRM" to "Confirmation"), if (cfg.auto) "AUTO" else "CONFIRM") { v -> vm.pref { it[K.auto] = v == "AUTO" } }
                Spacer(Modifier.height(12.dp)); Title("Theme")
                Chips(listOf("system" to "System", "light" to "Light", "dark" to "Dark"), cfg.theme) { v -> vm.pref { it[K.theme] = v } }
            }
        }
        item {
            Panel(onClick = { go(Page.Rate) }) {
                Title("Currency & exchange rate")
                Text("Primary: CNY (¥) · Secondary: IDR (Rp)", fontSize = 13.sp, color = dim)
                Text(env.rate.let { if (it > 0) "1 CNY = ${Fmt.rate(it)} · tap for details" else "No rate yet · tap for details" }, fontSize = 13.sp)
            }
        }
        item {
            Panel {
                Title("Reports use")
                Chips(listOf("TX" to "Rate at transaction", "LATEST" to "Latest rate"), if (cfg.useLatest) "LATEST" else "TX") { v -> vm.pref { it[K.useLatest] = v == "LATEST" } }
                Spacer(Modifier.height(8.dp))
                Field("Budget period starts on day (1-28)", startText, { t -> startText = t; t.toIntOrNull()?.takeIf { it in 1..28 }?.let { d -> vm.pref { it[K.startDay] = d } } }, true)
            }
        }
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) { Title("Accounts"); Spacer(Modifier.weight(1f)); TextButton(onClick = { accNew = true }) { Text("+ Add") } }
                accs.forEach { a -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { accDlg = a }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(accIcon(a.accountType), accColor(a.accountType)); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) { Text(a.accountName, fontWeight = FontWeight.Medium); Text(a.currency, fontSize = 12.sp, color = dim) }
                    Amt(if (a.currency == "CNY") Fmt.cny(a.currentBalance) else Fmt.idr(a.currentBalance), color = dim) } }
            }
        }
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) { Title("Categories"); Spacer(Modifier.weight(1f)); TextButton(onClick = { catNew = true }) { Text("+ Add") } }
                cats.forEach { c -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { catDlg = c }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(catIcon(c), catColor(c)); Spacer(Modifier.width(12.dp)); Text(c.name) } }
            }
        }
        item {
            Panel {
                Title("Notifications")
                SwitchRow("Payment detected / needs confirmation", cfg.nDetected) { v -> vm.pref { it[K.nDetected] = v } }
                SwitchRow("Budget warning / exceeded", cfg.nBudget) { v -> vm.pref { it[K.nBudget] = v } }
                SwitchRow("Saving goal reached", cfg.nGoal) { v -> vm.pref { it[K.nGoal] = v } }
                SwitchRow("Exchange rate updated / stale", cfg.nRate) { v -> vm.pref { it[K.nRate] = v } }
                SwitchRow("Daily reminder (20:00)", cfg.nReminder) { v -> vm.setReminder(v) }
                SwitchRow("Sound on detection", cfg.sound) { v -> vm.pref { it[K.sound] = v } }
                SwitchRow("Vibration on detection", cfg.vibrate) { v -> vm.pref { it[K.vibrate] = v } }
            }
        }
        item {
            Panel {
                Title("Backup & data")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { backupL.launch("money-tracker-backup.db") }) { Text("Backup") }
                    OutlinedButton(onClick = { restoreL.launch(arrayOf("*/*")) }) { Text("Restore") }
                    OutlinedButton(onClick = { csvText = Repo.csv(txs, env.accs, env.cats, env.rate, env.useLatest); csvL.launch("money-tracker-all.csv") }) { Text("Export CSV") }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { vm.clearDetectionHistory() }) { Text("Clear detection history & pending") }
                Spacer(Modifier.height(8.dp))
                Button(onClick = { confirmReset = true }, colors = ButtonDefaults.buttonColors(containerColor = ExpColor)) { Text("Reset app") }
            }
        }
        item { Text("Money Tracker 2.1 · offline-first · no login · no data leaves your phone except the public exchange-rate request.", fontSize = 12.sp, color = dim) }
    }

    if (accNew) AccountDialog(vm, null) { accNew = false }
    accDlg?.let { AccountDialog(vm, it) { accDlg = null } }
    if (catNew) CategoryDialog(vm, null) { catNew = false }
    catDlg?.let { CategoryDialog(vm, it) { catDlg = null } }
    if (confirmReset) AlertDialog(onDismissRequest = { confirmReset = false }, title = { Text("Reset app?") },
        text = { Text("All accounts, transactions, budgets and goals will be deleted. This cannot be undone.") },
        confirmButton = { TextButton(onClick = { confirmReset = false; vm.go { Repo.reset(vm.app); Bus.events.tryEmit(Ev("App reset")) } }) { Text("Reset", color = ExpColor) } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } })
    restoreUri?.let { u -> AlertDialog(onDismissRequest = { restoreUri = null }, title = { Text("Restore backup?") },
        text = { Text("Current data will be replaced and the app will restart.") },
        confirmButton = { TextButton(onClick = { restoreUri = null; vm.go { Repo.restore(vm.app, u) } }) { Text("Restore") } },
        dismissButton = { TextButton(onClick = { restoreUri = null }) { Text("Cancel") } }) }
}

@Composable
fun AccountDialog(vm: VM, a: Account?, onClose: () -> Unit) {
    var name by remember { mutableStateOf(a?.accountName ?: "") }
    var type by remember { mutableStateOf(a?.accountType ?: "BANK") }
    var cur by remember { mutableStateOf(a?.currency ?: "CNY") }
    var init by remember { mutableStateOf(a?.let { if (it.initialBalance == 0L) "" else minorToText(it.initialBalance, it.currency) } ?: "") }
    var confirm by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onClose, title = { Text(if (a == null) "Add account" else "Edit account") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Account name", name, { name = it })
            Chips(listOf("BANK" to "Bank", "EWALLET" to "E-wallet", "ALIPAY" to "Alipay", "WECHAT" to "WeChat Pay", "CASH" to "Cash"), type) { type = it }
            Text("Alipay / WeChat Pay types receive auto-detected payments.", fontSize = 11.sp, color = dim)
            Chips(listOf("CNY" to "CNY ¥", "IDR" to "IDR Rp"), cur) { cur = it }
            Field("Initial balance ($cur)", init, { init = it }, true)
        }
    }, confirmButton = { TextButton(onClick = { vm.go(onOk = onClose) { Repo.saveAccount(vm.app, a, name, type, cur, init) } }) { Text("Save") } },
        dismissButton = {
            Row {
                if (a != null) TextButton(onClick = { if (!confirm) confirm = true else vm.go(onOk = onClose) { Repo.deleteAccount(vm.app, a) } }) {
                    Text(if (confirm) "Tap again: delete + its transactions" else "Delete", color = ExpColor) }
                TextButton(onClick = onClose) { Text("Cancel") }
            }
        })
}

val palette = listOf(0xFFE67E22L, 0xFF3498DBL, 0xFF9B59B6L, 0xFF16A085L, 0xFFE74C3CL, 0xFF2C3E50L, 0xFFF39C12L, 0xFF27AE60L, 0xFF7F8C8DL)

@Composable
fun CategoryDialog(vm: VM, c: Category?, onClose: () -> Unit) {
    var name by remember { mutableStateOf(c?.name ?: "") }
    var icon by remember { mutableStateOf(iconKeyOf(c)) }
    var color by remember { mutableLongStateOf(c?.color ?: palette[0]) }
    var kw by remember { mutableStateOf(c?.keywords ?: "") }
    AlertDialog(onDismissRequest = onClose, title = { Text(if (c == null) "Add category" else "Edit category") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Name", name, { name = it })
            Text("Icon", fontSize = 12.sp, color = dim)
            iconSet.entries.chunked(5).forEach { rowItems ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowItems.forEach { (k, v) ->
                        Box(Modifier.clip(RoundedCornerShape(12.dp)).border(if (k == icon) 2.dp else 0.dp, Color(color), RoundedCornerShape(12.dp)).clickable { icon = k }) {
                            IconTile(v, Color(color))
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                palette.forEach { p -> Box(Modifier.size(28.dp).clip(CircleShape).background(Color(p))
                    .border(if (p == color) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape).clickable { color = p }) }
            }
            Field("Auto-rule keywords in merchant (comma separated)", kw, { kw = it })
        }
    }, confirmButton = {
        TextButton(onClick = {
            vm.go(onOk = onClose) {
                if (name.isBlank()) throw IllegalArgumentException("Category name is required")
                if (c == null) vm.dao.insertCategory(Category(name = name.trim(), icon = icon, color = color, keywords = kw))
                else vm.dao.updateCategory(c.copy(name = name.trim(), icon = icon, color = color, keywords = kw))
            }
        }) { Text("Save") }
    }, dismissButton = {
        Row {
            if (c != null) TextButton(onClick = { vm.go(onOk = onClose) { vm.dao.clearCategory(c.id); vm.dao.deleteBudgetsOfCategory(c.id); vm.dao.deleteCategory(c.id) } }) { Text("Delete", color = ExpColor) }
            TextButton(onClick = onClose) { Text("Cancel") }
        }
    })
}

// ---------- Smart Listener ----------
fun listenerGranted(ctx: Context) = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

@Composable
fun ListenerPage(vm: VM, onBack: () -> Unit) {
    val cfg by vm.cfg.collectAsState()
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(listenerGranted(ctx)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, ev -> if (ev == Lifecycle.Event.ON_RESUME) granted = listenerGranted(ctx) }
        owner.lifecycle.addObserver(o); onDispose { owner.lifecycle.removeObserver(o) }
    }
    var sample by remember { mutableStateOf("") }; var result by remember { mutableStateOf("") }
    PageScaffold("Smart Payment Listener", onBack) {
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning, null, tint = if (granted) IncColor else WarnColor)
                    Spacer(Modifier.width(8.dp)); Title(if (granted) "Notification Access granted" else "Notification Access not granted")
                }
                Text("Money Tracker reads only Alipay and WeChat Pay notifications, only on your phone. Raw notification text is never stored.", fontSize = 13.sp, color = dim)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text(if (granted) "Manage access" else "Grant access") }
                if (!granted) {
                    Spacer(Modifier.height(8.dp))
                    Text("Android 13+ blocks this for apps installed outside Play Store: open App info → ⋮ menu → “Allow restricted settings”, then grant access.", fontSize = 12.sp, color = WarnColor)
                    OutlinedButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text("Open App info") }
                }
            }
        }
        item {
            Panel {
                SwitchRow("Enable listener", cfg.listenerOn) { v -> vm.pref { it[K.listenerOn] = v } }
                SwitchRow("Watch Alipay", cfg.alipay) { v -> vm.pref { it[K.alipay] = v } }
                SwitchRow("Watch WeChat Pay", cfg.wechat) { v -> vm.pref { it[K.wechat] = v } }
                Spacer(Modifier.height(8.dp)); Title("Mode")
                Chips(listOf("AUTO" to "Auto Record", "CONFIRM" to "Confirmation"), if (cfg.auto) "AUTO" else "CONFIRM") { v -> vm.pref { it[K.auto] = v == "AUTO" } }
                Text(if (cfg.auto) "Valid payments are recorded immediately. Unclear ones go to Pending." else "Every detected payment waits in Pending until you confirm.", fontSize = 12.sp, color = dim)
            }
        }
        item {
            Panel {
                Title("Keep it running")
                Text("Some Chinese-ROM phones kill background apps. Set Money Tracker to “No restrictions” for battery and allow auto-start. If detection stops, tap Reconnect.", fontSize = 13.sp, color = dim)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text("Battery") }
                    OutlinedButton(onClick = { try { NotificationListenerService.requestRebind(ComponentName(ctx, PaymentListener::class.java)) } catch (_: Exception) { } }) { Text("Reconnect") }
                }
                Spacer(Modifier.height(8.dp))
                Text("If a payment isn't detected, record it manually with the + button.", fontSize = 12.sp, color = dim)
            }
        }
        item {
            Panel {
                Title("Test the parser")
                Text("Paste notification wording to see how it would be read. Nothing is saved.", fontSize = 12.sp, color = dim)
                Field("Sample text", sample, { sample = it })
                Button(onClick = {
                    val p = Parser.parse(sample)
                    result = if (!p.isPayment) "Not a payment → ignored"
                    else "Type: ${p.type}\nAmount: ${p.amountFen?.let { Fmt.cny(it) } ?: "not found → goes to Pending"}\nMerchant: ${p.merchant.ifBlank { "-" }}"
                }) { Text("Parse") }
                if (result.isNotEmpty()) Text(result, fontSize = 13.sp)
            }
        }
        item { OutlinedButton(onClick = { vm.clearDetectionHistory() }) { Text("Clear detection history") } }
    }
}

fun reason(s: String) = when (s) {
    "AWAITING_CONFIRMATION" -> "Waiting for your confirmation"; "NO_AMOUNT" -> "Amount not found in notification"
    "UNKNOWN_TYPE" -> "Couldn't tell if it's income, expense or refund"; "NO_ACCOUNT" -> "No Alipay/WeChat account set up"
    "CURRENCY_MISMATCH" -> "Linked account is not in CNY"; else -> s
}

@Composable
fun PendingPage(vm: VM, env: Env, onBack: () -> Unit) {
    val pend by vm.pending.collectAsState()
    var sel by remember { mutableStateOf<Pending?>(null) }
    PageScaffold("Pending Transactions", onBack) {
        item { Text("These don't affect balances until you confirm them.", color = dim, fontSize = 13.sp) }
        if (pend.isEmpty()) item { Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.CheckCircle, null, tint = IncColor); Spacer(Modifier.width(8.dp)); Text("Nothing to review") } }
        items(pend, key = { it.id }) { p ->
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val t = if (p.source == "Alipay") "ALIPAY" else "WECHAT"
                    IconTile(accIcon(t), accColor(t)); Spacer(Modifier.width(12.dp))
                    Text("${p.source} · ${p.detectedType.lowercase()}", fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(8.dp))
                Amt(if (p.detectedAmount > 0) Fmt.cny(p.detectedAmount) else "Amount unknown", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("${p.merchant.ifBlank { "Merchant unknown" }} · ${fmtDate(p.timestamp)}", fontSize = 13.sp, color = dim)
                Text(reason(p.detectionStatus), fontSize = 12.sp, color = WarnColor)
                Row { Button(onClick = { sel = p }) { Text("Review & confirm") }; TextButton(onClick = { vm.go { vm.dao.deletePending(p.id) } }) { Text("Reject", color = ExpColor) } }
            }
        }
    }
    sel?.let { TxDialog(vm, env, null, it) { sel = null } }
}

@Composable
fun AccountPage(vm: VM, env: Env, id: Long, onBack: () -> Unit) {
    val txs by vm.txs.collectAsState(); val accs by vm.accounts.collectAsState()
    val a = accs.firstOrNull { it.id == id }
    var editing by remember { mutableStateOf<Tx?>(null) }; var editAcc by remember { mutableStateOf(false) }
    PageScaffold(a?.accountName ?: "Account", onBack) {
        if (a != null) item {
            Panel {
                Text("${a.accountType} · ${a.currency}", fontSize = 12.sp, color = dim)
                Text(if (a.currency == "CNY") Fmt.cny(a.currentBalance) else Fmt.idr(a.currentBalance), fontSize = 30.sp, fontWeight = FontWeight.Bold)
                if (env.rate > 0) Text("≈ " + if (a.currency == "CNY") Fmt.idr(fenToIdr(a.currentBalance, env.rate)) else Fmt.cny(Calc.accountCny(a, env.rate)), color = dim)
                Text("Initial balance: " + if (a.currency == "CNY") Fmt.cny(a.initialBalance) else Fmt.idr(a.initialBalance), fontSize = 12.sp, color = dim)
                TextButton(onClick = { editAcc = true }) { Text("Edit account") }
            }
        }
        items(txs.filter { it.accountId == id }, key = { it.id }) { t -> TxRow(t, env) { editing = t } }
    }
    editing?.let { TxDialog(vm, env, it, null) { editing = null } }
    if (editAcc && a != null) AccountDialog(vm, a) { editAcc = false }
}

@Composable
fun RatePage(vm: VM, onBack: () -> Unit) {
    val rates by vm.rates.collectAsState(); val cfg by vm.cfg.collectAsState()
    val r = rates.firstOrNull()
    PageScaffold("Exchange Rate", onBack) {
        item {
            Panel {
                Text(if (r != null) "1 CNY = ${Fmt.rate(r.rate)}" else "No rate yet", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                if (r != null) { Text("Rate date: ${r.effectiveDate}"); Text("Last updated: ${fmtDateFull(r.lastUpdated)}"); Text("Source: ${r.source} (reference rate)") }
                val st = RateApi.status(r, cfg.rateFailed)
                Text("Status: $st", color = if (st == "Updated") IncColor else WarnColor, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { vm.refreshRate() }) { Text("Refresh now") }
            }
        }
        item { Text("This is a reference rate. It can differ from the rate used by your bank, Mastercard, Alipay or WeChat Pay. Original transaction amounts never change when the rate changes; if the rate can't be fetched, the last saved rate is used and the status is not shown as Updated.", fontSize = 12.sp, color = dim) }
        item { Title("Recent fetches") }
        items(rates, key = { it.id }) { x -> Text("${fmtDateFull(x.lastUpdated)} · ${Fmt.rate(x.rate)}", fontSize = 13.sp, color = dim) }
    }
}
