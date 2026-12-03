@file:OptIn(ExperimentalMaterial3Api::class)

package com.moneytracker

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.font.FontWeight as FW

val Green = Color(0xFF14532D)
val SoftGreen = Color(0xFF86EFAC)
val IncColor = Color(0xFF2E9E5B)
val ExpColor = Color(0xFFE57373)
val WarnColor = Color(0xFFF0A63C)

val dim: Color @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)

@Composable
fun MTTheme(mode: String, content: @Composable () -> Unit) {
    val dark = when (mode) { "dark" -> true; "light" -> false; else -> androidx.compose.foundation.isSystemInDarkTheme() }
    val cs = if (dark) darkColorScheme(
        primary = SoftGreen, onPrimary = Color(0xFF0B1426), background = Color(0xFF0B1426), onBackground = Color(0xFFF1F5F9),
        surface = Color(0xFF111C33), onSurface = Color(0xFFF1F5F9), surfaceVariant = Color(0xFF1B2B4A),
        outlineVariant = Color(0xFF33445F), primaryContainer = Green, secondaryContainer = Color(0xFF1E3A2C), onSecondaryContainer = SoftGreen)
    else lightColorScheme(
        primary = Green, onPrimary = Color.White, background = Color(0xFFF6F8F7), onBackground = Color(0xFF0F1A14),
        surface = Color.White, onSurface = Color(0xFF0F1A14), surfaceVariant = Color(0xFFEAF0EC),
        outlineVariant = Color(0xFFCBD6CF), secondaryContainer = Color(0xFFD9F5E3), onSecondaryContainer = Green)
    MaterialTheme(colorScheme = cs) {
        // tabular figures everywhere so CNY / IDR columns line up
        ProvideTextStyle(MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"), content)
    }
}

/** Currency text with tabular figures. */
@Composable
fun Amt(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified,
        fontWeight: FontWeight? = null, textAlign: TextAlign? = null, maxLines: Int = Int.MAX_VALUE) {
    Text(text, modifier, color = color, fontSize = fontSize, fontWeight = fontWeight, textAlign = textAlign, maxLines = maxLines,
        style = TextStyle(fontFeatureSettings = "tnum"))
}

// ---------- vector icons (no emoji in the UI) ----------
val iconSet: LinkedHashMap<String, ImageVector> = linkedMapOf(
    "restaurant" to Icons.Rounded.Restaurant, "coffee" to Icons.Rounded.Coffee, "transit" to Icons.Rounded.DirectionsTransit,
    "flight" to Icons.Rounded.Flight, "bag" to Icons.Rounded.ShoppingBag, "basket" to Icons.Rounded.ShoppingBasket,
    "bolt" to Icons.Rounded.Bolt, "school" to Icons.Rounded.School, "movie" to Icons.Rounded.Movie, "games" to Icons.Rounded.SportsEsports,
    "health" to Icons.Rounded.MedicalServices, "fitness" to Icons.Rounded.FitnessCenter, "repeat" to Icons.Rounded.Autorenew,
    "home" to Icons.Rounded.Home, "work" to Icons.Rounded.Work, "pets" to Icons.Rounded.Pets, "savings" to Icons.Rounded.Savings,
    "category" to Icons.Rounded.Category
)
private val nameIcons = mapOf(
    "Food & Beverage" to "restaurant", "Transportation" to "transit", "Shopping" to "bag", "Necessities" to "basket",
    "Impulsive" to "bolt", "Education" to "school", "Entertainment" to "movie", "Health" to "health",
    "Subscription" to "repeat", "Other" to "category"
)
fun iconKeyOf(c: Category?): String = when {
    c == null -> "category"
    iconSet.containsKey(c.icon) -> c.icon
    else -> nameIcons[c.name] ?: "category"
}
fun catIcon(c: Category?): ImageVector = iconSet[iconKeyOf(c)] ?: Icons.Rounded.Category
fun catColor(c: Category?): Color = c?.let { Color(it.color) } ?: Color(0xFF95A5A6)

fun accIcon(t: String): ImageVector = when (t) {
    "ALIPAY" -> Icons.Rounded.QrCode2; "WECHAT" -> Icons.Rounded.ChatBubble; "CASH" -> Icons.Rounded.Payments
    "EWALLET" -> Icons.Rounded.AccountBalanceWallet; else -> Icons.Rounded.AccountBalance
}
fun accColor(t: String): Color = when (t) {
    "ALIPAY" -> Color(0xFF1677FF); "WECHAT" -> Color(0xFF07C160); "CASH" -> Color(0xFFF39C12)
    "EWALLET" -> Color(0xFF9B59B6); else -> Color(0xFF14804A)
}

/** 40dp rounded-square tile with a 12% tint of [tint]. */
@Composable
fun IconTile(icon: ImageVector, tint: Color, size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.55f))
    }
}

fun txIcon(t: Tx, c: Category?): ImageVector = when {
    t.goalId != null -> Icons.Rounded.Savings
    t.transactionType.startsWith("TRANSFER") -> Icons.Rounded.SwapHoriz
    t.transactionType == "INCOME" -> Icons.Rounded.ArrowDownward
    t.transactionType == "REFUND" -> Icons.Rounded.Replay
    else -> catIcon(c)
}
fun txTint(t: Tx, c: Category?): Color = when {
    t.goalId != null -> Color(0xFF14804A)
    t.transactionType.startsWith("TRANSFER") -> Color(0xFF6B7C93)
    t.transactionType == "INCOME" || t.transactionType == "REFUND" -> IncColor
    else -> catColor(c)
}

sealed interface Page {
    object Listener : Page
    object Pending : Page
    object Rate : Page
    data class Acc(val id: Long) : Page
}

class Env(val cats: Map<Long, Category>, val accs: Map<Long, Account>, val rate: Double, val useLatest: Boolean) {
    fun cat(id: Long?): Category? = id?.let { cats[it] }
}

@Composable
fun rememberEnv(vm: VM): Env {
    val c by vm.cats.collectAsState(); val a by vm.accounts.collectAsState()
    val r by vm.latest.collectAsState(); val cfg by vm.cfg.collectAsState()
    return remember(c, a, r, cfg.useLatest) { Env(c.associateBy { it.id }, a.associateBy { it.id }, r, cfg.useLatest) }
}

private val dtf = DateTimeFormatter.ofPattern("dd MMM HH:mm")
private val dtfFull = DateTimeFormatter.ofPattern("dd MMMM yyyy, HH:mm")
fun fmtDate(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(dtf)
fun fmtDateFull(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(dtfFull)
fun fenOrZero(t: String): Long? = if (t.isBlank()) 0L else parseMinor(t, "CNY")

// ---------- small building blocks ----------
@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    var m = modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surface)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f), shape)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Column(m.padding(16.dp), content = content)
}

@Composable fun Title(t: String) = Text(t, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f)); Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun StatusChip(used: Long, limit: Long) {
    val (label, color) = when {
        limit <= 0 -> "No limit" to Color.Gray
        used >= limit -> "Exceeded" to ExpColor
        used * 10 >= limit * 8 -> "Warning" to WarnColor
        else -> "Normal" to IncColor
    }
    Text(label, color = Color.White, fontSize = 12.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 10.dp, vertical = 2.dp))
}

@Composable
fun Pick(label: String, options: List<Pair<Long?, String>>, selected: Long?, modifier: Modifier = Modifier.fillMaxWidth(), onSel: (Long?) -> Unit) {
    var exp by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = exp, onExpandedChange = { exp = it }, modifier = modifier) {
        OutlinedTextField(value = options.firstOrNull { it.first == selected }?.second ?: "", onValueChange = {}, readOnly = true,
            label = { Text(label) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(exp) },
            modifier = Modifier.menuAnchor().fillMaxWidth())
        ExposedDropdownMenu(expanded = exp, onDismissRequest = { exp = false }) {
            options.forEach { (k, l) -> DropdownMenuItem(text = { Text(l) }, onClick = { onSel(k); exp = false }) }
        }
    }
}

@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit, number: Boolean = false, modifier: Modifier = Modifier.fillMaxWidth(), icon: ImageVector? = null) {
    OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true, modifier = modifier,
        leadingIcon = if (icon != null) ({ Icon(icon, null) }) else null, shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text))
}

@Composable
fun Chips(options: List<Pair<String, String>>, selected: String, onSel: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (k, l) -> FilterChip(selected = selected == k, onClick = { onSel(k) }, label = { Text(l) }) }
    }
}

val periodChips = listOf("DAY" to "Daily", "WEEK" to "Weekly", "MONTH" to "Monthly", "YEAR" to "Yearly")

@Composable
fun ListPage(content: LazyListScope.() -> Unit) = LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp), content = content)

@Composable
fun PageScaffold(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

fun signOf(t: Tx) = when (t.transactionType) { "INCOME", "REFUND", "TRANSFER_IN" -> 1L; else -> -1L }
fun txColor(t: Tx) = when (t.transactionType) { "INCOME", "REFUND" -> IncColor; "EXPENSE" -> ExpColor; else -> Color.Gray }

@Composable
fun TxRow(t: Tx, env: Env, onClick: () -> Unit) {
    val cat = env.cat(t.categoryId)
    val title = t.merchant.ifBlank { cat?.name ?: t.transactionType.lowercase().replaceFirstChar { it.uppercase() } }
    val cny = Calc.cny(t, env.rate, env.useLatest) * signOf(t)
    val idr = Calc.idr(t, env.rate, env.useLatest) * signOf(t)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconTile(txIcon(t, cat), txTint(t, cat)); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, maxLines = 1)
            Text("${cat?.name ?: t.transactionType} · ${env.accs[t.accountId]?.accountName ?: "?"} · ${fmtDate(t.timestamp)}",
                fontSize = 12.sp, color = dim, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            Amt(Fmt.cny(cny), color = txColor(t), fontWeight = FontWeight.SemiBold)
            Amt(Fmt.idr(idr), fontSize = 11.sp, color = dim)
        }
    }
}

@Composable
fun Legend(label: String, c: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(c)); Spacer(Modifier.width(6.dp)); Text(label, fontSize = 12.sp, color = dim)
    }
}

@Composable
fun BarChart(items: List<Triple<String, Long, Long>>) {
    val mx = (items.maxOfOrNull { maxOf(it.second, it.third) } ?: 0L).coerceAtLeast(1L)
    Column {
        Canvas(Modifier.fillMaxWidth().height(130.dp)) {
            val n = items.size.coerceAtLeast(1); val w = size.width / n
            items.forEachIndexed { i, b ->
                val bw = w * 0.38f
                val h1 = size.height * b.second / mx; val h2 = size.height * b.third / mx
                drawRect(IncColor, Offset(i * w + w * 0.08f, size.height - h1), Size(bw, h1))
                drawRect(ExpColor, Offset(i * w + w * 0.08f + bw, size.height - h2), Size(bw, h2))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            items.forEachIndexed { i, b ->
                Text(if (items.size > 12 && i % 5 != 0) "" else b.first, Modifier.weight(1f), fontSize = 9.sp, textAlign = TextAlign.Center, maxLines = 1, color = dim)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Legend("Income", IncColor); Legend("Expense", ExpColor)
        }
    }
}

@Composable
fun CatBars(rows: List<Pair<Long?, Long>>, env: Env) {
    val total = rows.sumOf { it.second }.coerceAtLeast(1L)
    if (rows.isEmpty()) Text("No expenses yet", color = dim)
    rows.forEach { (cid, v) ->
        val c = env.cat(cid)
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(catIcon(c), catColor(c))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row { Text(c?.name ?: "Uncategorized", Modifier.weight(1f)); Amt(Fmt.cny(v) + "  " + (v * 100 / total) + "%") }
                LinearProgressIndicator(progress = v.toFloat() / total, color = catColor(c),
                    trackColor = catColor(c).copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(5.dp).clip(RoundedCornerShape(3.dp)))
            }
        }
    }
}

// ---------- Add / edit / confirm transaction ----------
@Composable
fun TxDialog(vm: VM, env: Env, edit: Tx?, pend: Pending?, onClose: () -> Unit) {
    val accs by vm.accounts.collectAsState()
    val cats by vm.cats.collectAsState()
    val transferEdit = edit?.transactionType?.startsWith("TRANSFER") == true
    var type by remember { mutableStateOf(if (edit != null) (if (transferEdit) "TRANSFER" else edit.transactionType)
        else pend?.detectedType?.takeIf { it == "INCOME" || it == "REFUND" || it == "EXPENSE" } ?: "EXPENSE") }
    var accId by remember { mutableStateOf<Long?>(edit?.accountId
        ?: pend?.let { p -> accs.firstOrNull { it.accountType == (if (p.source == "Alipay") "ALIPAY" else "WECHAT") }?.id }
        ?: accs.firstOrNull()?.id) }
    var toId by remember { mutableStateOf<Long?>(null) }
    var amount by remember { mutableStateOf(edit?.let { minorToText(it.amount, it.currency) }
        ?: pend?.takeIf { it.detectedAmount > 0 }?.let { minorToText(it.detectedAmount, "CNY") } ?: "") }
    var catId by remember { mutableStateOf<Long?>(edit?.categoryId) }
    var merchant by remember { mutableStateOf(edit?.merchant ?: pend?.merchant ?: "") }
    var note by remember { mutableStateOf(edit?.note ?: "") }
    var ts by remember { mutableLongStateOf(edit?.timestamp ?: pend?.timestamp ?: System.currentTimeMillis()) }
    var showDate by remember { mutableStateOf(false) }
    val cur = accs.firstOrNull { it.id == accId }?.currency ?: "CNY"
    val accOpts = accs.map { it.id as Long? to "${it.accountName} (${it.currency})" }

    AlertDialog(onDismissRequest = onClose,
        title = { Text(if (pend != null) "Confirm detected payment" else if (edit != null) "Edit transaction" else "New transaction") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (transferEdit) {
                    Text("Transfers and savings deposits can't be edited. Delete it and create a new one if needed.")
                } else {
                    val types = listOf("EXPENSE" to "Expense", "INCOME" to "Income", "REFUND" to "Refund") + (if (pend == null) listOf("TRANSFER" to "Transfer") else emptyList())
                    if (edit == null) Chips(types, type) { type = it }
                    Pick(if (type == "INCOME") "Receiving account" else if (type == "TRANSFER") "From account" else "Account", accOpts, accId) { accId = it }
                    if (type == "TRANSFER") Pick("To account", accOpts.filter { it.first != accId }, toId) { toId = it }
                    Field("Amount ($cur)", amount, { amount = it }, number = true)
                    if (type == "EXPENSE" || type == "REFUND")
                        Pick("Category", listOf<Pair<Long?, String>>(null to "Auto (by merchant)") + cats.map { it.id as Long? to it.name }, catId) { catId = it }
                    if (type != "TRANSFER") Field(if (type == "INCOME") "Income source" else "Merchant", merchant, { merchant = it })
                    Field("Note", note, { note = it })
                    OutlinedButton(onClick = { showDate = true }) { Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(fmtDateFull(ts)) }
                }
            }
        },
        confirmButton = {
            if (!transferEdit) Button(onClick = {
                val t = type
                if (pend != null) vm.go(onOk = onClose) { Repo.confirmPending(vm.app, pend, t, accId, amount, catId, merchant, note, ts) }
                else vm.go(onOk = onClose) { Repo.saveTx(vm.app, edit, t, accId, toId, amount, catId, merchant, note, ts) }
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (edit != null) TextButton(onClick = { vm.go(onOk = onClose) { Repo.deleteTx(vm.app, edit) } }) { Text("Delete", color = ExpColor) }
                TextButton(onClick = onClose) { Text("Cancel") }
            }
        })

    if (showDate) {
        val zone = ZoneId.systemDefault()
        val init = Instant.ofEpochMilli(ts).atZone(zone).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val st = rememberDatePickerState(initialSelectedDateMillis = init)
        DatePickerDialog(onDismissRequest = { showDate = false }, confirmButton = {
            TextButton(onClick = {
                st.selectedDateMillis?.let { ms ->
                    val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                    val tm = Instant.ofEpochMilli(ts).atZone(zone).toLocalTime()
                    ts = d.atTime(tm).atZone(zone).toInstant().toEpochMilli()
                }
                showDate = false
            }) { Text("OK") }
        }) { DatePicker(state = st) }
    }
}

// ---------- Root / navigation ----------
@Composable
fun Root(vm: VM, openPage: MutableState<String?>) {
    val cfg by vm.cfg.collectAsState()
    MTTheme(cfg.theme) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { AppScaffold(vm, openPage) } }
}

@Composable
fun AppScaffold(vm: VM, openPage: MutableState<String?>) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var page by remember { mutableStateOf<Page?>(null) }
    var adding by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val env = rememberEnv(vm)

    LaunchedEffect(openPage.value) {
        when (openPage.value) { "pending" -> page = Page.Pending; "tx" -> { page = null; tab = 1 } }
        openPage.value = null
    }
    LaunchedEffect(Unit) {
        Bus.events.collect { ev ->
            val r = snack.showSnackbar(ev.msg, actionLabel = if (ev.action != null) "View" else null, duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) { if (ev.action == "pending") page = Page.Pending else { page = null; tab = 1 } }
        }
    }
    BackHandler(page != null) { page = null }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            if (page == null) NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                val navs = listOf(
                    Triple("Home", Icons.Rounded.Home, Icons.Outlined.Home),
                    Triple("Transactions", Icons.Rounded.Receipt, Icons.Outlined.Receipt),
                    Triple("Budget", Icons.Rounded.PieChart, Icons.Outlined.PieChart),
                    Triple("Reports", Icons.Rounded.BarChart, Icons.Outlined.BarChart),
                    Triple("Settings", Icons.Rounded.Settings, Icons.Outlined.Settings))
                navs.forEachIndexed { i, (l, filled, outlined) ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i }, alwaysShowLabel = true,
                        icon = { Icon(if (tab == i) filled else outlined, contentDescription = l) },
                        label = { Text(l, fontSize = 10.sp, maxLines = 1) })
                }
            }
        },
        floatingActionButton = {
            if (page == null) FloatingActionButton(onClick = { adding = true }, shape = RoundedCornerShape(16.dp),
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                Icon(Icons.Rounded.Add, contentDescription = "Add transaction")
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (val p = page) {
                Page.Listener -> ListenerPage(vm) { page = null }
                Page.Pending -> PendingPage(vm, env) { page = null }
                Page.Rate -> RatePage(vm) { page = null }
                is Page.Acc -> AccountPage(vm, env, p.id) { page = null }
                null -> when (tab) {
                    0 -> Home(vm, env) { page = it }
                    1 -> Transactions(vm, env)
                    2 -> BudgetScreen(vm, env)
                    3 -> Reports(vm, env)
                    else -> SettingsScreen(vm, env) { page = it }
                }
            }
        }
    }
    if (adding) TxDialog(vm, env, null, null) { adding = false }
}

// ---------- Home ----------
@Composable
fun Home(vm: VM, env: Env, go: (Page) -> Unit) {
    val accs by vm.accounts.collectAsState(); val txs by vm.txs.collectAsState(); val goals by vm.goals.collectAsState()
    val pend by vm.pending.collectAsState(); val rates by vm.rates.collectAsState(); val cfg by vm.cfg.collectAsState()
    var period by rememberSaveable { mutableStateOf("MONTH") }
    var editing by remember { mutableStateOf<Tx?>(null) }
    val now = System.currentTimeMillis()
    val p = Period.valueOf(period)

    val total = accs.sumOf { Calc.accountCny(it, env.rate) }
    val (ps, pe) = Rng.dates(p, now, 0, cfg.startDay)
    val cur = Calc.inRange(txs, Rng.ms(ps), Rng.ms(pe))
    val (ms, me) = Rng.dates(Period.MONTH, now, 0, cfg.startDay)
    val msum = Calc.summarize(Calc.inRange(txs, Rng.ms(ms), Rng.ms(me)), env.rate, env.useLatest)
    val (prs, pre) = Rng.dates(Period.MONTH, now, -1, cfg.startDay)
    val prevNet = Calc.summarize(Calc.inRange(txs, Rng.ms(prs), Rng.ms(pre)), env.rate, env.useLatest).netExpense
    val savings = goals.sumOf { it.currentAmount }
    val used = msum.netExpense
    val rate0 = rates.firstOrNull()

    ListPage {
        item {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
                Text("Total balance", fontSize = 13.sp, color = dim)
                Amt(Fmt.cny(total), fontSize = 40.sp, fontWeight = FontWeight.Bold)
                Amt(if (env.rate > 0) "≈ " + Fmt.idr(fenToIdr(total, env.rate)) else "Waiting for exchange rate", fontSize = 15.sp, color = dim)
                if (savings > 0) Amt("${Fmt.cny(savings)} in savings goals not included", fontSize = 12.sp, color = dim)
            }
        }
        item {
            Panel {
                accs.forEach { a ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { go(Page.Acc(a.id)) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconTile(accIcon(a.accountType), accColor(a.accountType)); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) { Text(a.accountName, fontWeight = FontWeight.Medium); Text(a.currency, fontSize = 12.sp, color = dim) }
                        Column(horizontalAlignment = Alignment.End) {
                            Amt(if (a.currency == "CNY") Fmt.cny(a.currentBalance) else Fmt.idr(a.currentBalance), fontWeight = FontWeight.Medium)
                            if (env.rate > 0) Amt("≈ " + (if (a.currency == "CNY") Fmt.idr(fenToIdr(a.currentBalance, env.rate)) else Fmt.cny(Calc.accountCny(a, env.rate))), fontSize = 11.sp, color = dim)
                        }
                    }
                }
            }
        }
        item {
            Panel {
                Title("Monthly overview")
                Spacer(Modifier.height(6.dp))
                Row {
                    Column(Modifier.weight(1f)) { Text("Income", color = dim, fontSize = 12.sp); Amt(Fmt.cny(msum.income), color = IncColor, fontWeight = FontWeight.SemiBold) }
                    Column(Modifier.weight(1f)) { Text("Expense", color = dim, fontSize = 12.sp); Amt(Fmt.cny(msum.netExpense), color = ExpColor, fontWeight = FontWeight.SemiBold) }
                    Column(Modifier.weight(1f)) { Text("Saved", color = dim, fontSize = 12.sp); Amt(Fmt.cny(msum.saved), fontWeight = FontWeight.SemiBold) }
                }
                Spacer(Modifier.height(10.dp))
                if (cfg.limit > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Budget left: ${Fmt.cny(cfg.limit - used)}", Modifier.weight(1f)); StatusChip(used, cfg.limit)
                    }
                    LinearProgressIndicator(progress = (used.toFloat() / cfg.limit).coerceIn(0f, 1f),
                        color = if (used >= cfg.limit) ExpColor else if (used * 10 >= cfg.limit * 8) WarnColor else IncColor,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(8.dp).clip(RoundedCornerShape(4.dp)))
                    Text("${used * 100 / cfg.limit}% of budget used", fontSize = 12.sp, color = dim)
                } else Text("Set a monthly spending limit in Budget to track usage.", color = dim, fontSize = 13.sp)
            }
        }
        item {
            Panel {
                Chips(periodChips, period) { period = it }
                Spacer(Modifier.height(10.dp))
                BarChart(Calc.buckets(p, cur, ps, pe, env.rate, env.useLatest))
                Spacer(Modifier.height(10.dp))
                Title("Spending by category")
                CatBars(Calc.byCategory(cur, env.rate, env.useLatest), env)
                Spacer(Modifier.height(8.dp))
                val diff = used - prevNet
                Text("This month ${Fmt.cny(used)} vs last month ${Fmt.cny(prevNet)} (" +
                    (if (diff > 0) "▲ " else if (diff < 0) "▼ " else "") + Fmt.cny(kotlin.math.abs(diff)) + ")", fontSize = 13.sp, color = dim)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Panel(Modifier.weight(1f), onClick = { go(Page.Listener) }) {
                    IconTile(Icons.Rounded.Sensors, if (cfg.listenerOn) IncColor else Color.Gray); Spacer(Modifier.height(10.dp))
                    Text("Smart Listener", fontWeight = FontWeight.SemiBold); Text(if (cfg.listenerOn) "On" else "Off", color = dim, fontSize = 13.sp)
                }
                Panel(Modifier.weight(1f), onClick = { go(Page.Pending) }) {
                    IconTile(Icons.Rounded.HourglassEmpty, if (pend.isEmpty()) Color.Gray else WarnColor); Spacer(Modifier.height(10.dp))
                    Text("Pending", fontWeight = FontWeight.SemiBold); Text("${pend.size} to review", color = if (pend.isEmpty()) dim else WarnColor, fontSize = 13.sp)
                }
            }
        }
        item { Title("Recent transactions") }
        if (txs.isEmpty()) item { Text("No transactions yet. Tap + to add one.", color = dim) }
        items(txs.take(6), key = { it.id }) { t -> TxRow(t, env) { editing = t } }
        item {
            Panel(onClick = { go(Page.Rate) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val st = RateApi.status(rate0, cfg.rateFailed)
                    IconTile(Icons.Rounded.CurrencyExchange, if (st == "Updated") IncColor else WarnColor); Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Exchange rate", fontSize = 12.sp, color = dim)
                        Amt(if (rate0 != null) "1 CNY = ${Fmt.rate(rate0.rate)}" else "No rate yet", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        if (rate0 != null) Text("Last updated: ${fmtDateFull(rate0.lastUpdated)}", fontSize = 12.sp, color = dim)
                        Text("Status: $st", fontSize = 12.sp, color = if (st == "Updated") IncColor else WarnColor)
                    }
                }
            }
        }
    }
    editing?.let { TxDialog(vm, env, it, null) { editing = null } }
}

// ---------- Transactions ----------
@Composable
fun Transactions(vm: VM, env: Env) {
    val txs by vm.txs.collectAsState(); val accs by vm.accounts.collectAsState(); val cats by vm.cats.collectAsState()
    var q by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf("ALL") }
    var dateF by rememberSaveable { mutableStateOf("ALL") }
    var catF by rememberSaveable { mutableStateOf<Long?>(null) }
    var accF by rememberSaveable { mutableStateOf<Long?>(null) }
    var editing by remember { mutableStateOf<Tx?>(null) }
    val list = remember(txs, q, type, dateF, catF, accF, env) {
        val now = System.currentTimeMillis()
        val from = when (dateF) {
            "TODAY" -> Rng.ms(LocalDate.now()); "7D" -> now - 7 * 86_400_000L
            "MONTH" -> Rng.ms(LocalDate.now().withDayOfMonth(1)); else -> 0L
        }
        txs.filter {
            it.timestamp >= from &&
                (type == "ALL" || (type == "TRANSFER" && it.transactionType.startsWith("TRANSFER")) || it.transactionType == type) &&
                (catF == null || it.categoryId == catF) && (accF == null || it.accountId == accF) &&
                (q.isBlank() || it.merchant.contains(q, true) || it.note.contains(q, true) || (env.cat(it.categoryId)?.name?.contains(q, true) == true))
        }
    }
    ListPage {
        item { Field("Search merchant, note, category", q, { q = it }, icon = Icons.Rounded.Search) }
        item { Chips(listOf("ALL" to "All", "EXPENSE" to "Expense", "INCOME" to "Income", "REFUND" to "Refund", "TRANSFER" to "Transfer"), type) { type = it } }
        item { Chips(listOf("ALL" to "Any date", "TODAY" to "Today", "7D" to "7 days", "MONTH" to "This month"), dateF) { dateF = it } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pick("Category", listOf<Pair<Long?, String>>(null to "All categories") + cats.map { it.id as Long? to it.name }, catF, Modifier.weight(1f)) { catF = it }
                Pick("Account", listOf<Pair<Long?, String>>(null to "All accounts") + accs.map { it.id as Long? to it.accountName }, accF, Modifier.weight(1f)) { accF = it }
            }
        }
        item { Text("${list.size} transactions", color = dim, fontSize = 12.sp) }
        items(list, key = { it.id }) { t -> TxRow(t, env) { editing = t } }
    }
    editing?.let { TxDialog(vm, env, it, null) { editing = null } }
}
