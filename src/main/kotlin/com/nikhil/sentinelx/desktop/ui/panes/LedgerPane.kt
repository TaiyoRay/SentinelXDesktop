package com.nikhil.sentinelx.desktop.ui.panes

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nikhil.sentinelx.desktop.core.format.AccountEntity
import com.nikhil.sentinelx.desktop.core.format.CsvExport
import com.nikhil.sentinelx.desktop.core.format.TransactionEntity
import com.nikhil.sentinelx.desktop.ui.AppState
import com.nikhil.sentinelx.desktop.ui.PanelRequest
import com.nikhil.sentinelx.desktop.ui.Section
import com.nikhil.sentinelx.desktop.ui.components.*
import com.nikhil.sentinelx.desktop.ui.theme.*
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private val money: NumberFormat = NumberFormat.getNumberInstance(Locale.forLanguageTag("en-IN")).apply {
    maximumFractionDigits = 2
    minimumFractionDigits = 2
}
private val shortDate = SimpleDateFormat("d MMM", Locale.getDefault())

fun formatMoney(amount: Double): String = "₹${money.format(abs(amount))}"

/**
 * Finance. Accounts down the left, transactions and analytics on the right.
 *
 * The phone shows one account's ledger at a time behind a navigation step. Here the
 * account list, running balance, category breakdown and full history are on screen
 * together, which is the difference between recording spending and understanding it.
 */
@Composable
fun LedgerPane(state: AppState) {
    var query by remember { mutableStateOf("") }
    var accountId by remember { mutableStateOf<Long?>(null) }

    val accounts = state.backup.accounts
    val allTx = state.backup.ledger

    // Null means "all accounts" — a view the phone cannot show at all.
    val active = accountId
    val transactions = remember(allTx, active, query) {
        allTx.filter { tx ->
            (active == null || tx.accountId == active) &&
                (query.isBlank() || tx.title.contains(query, true) || tx.category.contains(query, true))
        }.sortedByDescending { it.timestamp }
    }

    var exportCsv by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        PaneHeader("Ledger", "${allTx.size} transactions across ${accounts.size} accounts") {
            if (transactions.isNotEmpty()) {
                TextButton(onClick = { exportCsv = true }) {
                    Text("EXPORT CSV", color = TextSubtle, fontSize = 11.sp, letterSpacing = 1.sp)
                }
            }
            TransferActions(state, Section.LEDGER)
            TextButton(onClick = { state.panels.open(PanelRequest.Account(null)) }) {
                Text("+ ACCOUNT", color = GoldTarnished, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            }
        }

        Row(Modifier.fillMaxSize()) {
            Column(
                Modifier.width(276.dp).fillMaxHeight()
                    .background(BackgroundVoid.copy(0.5f))
                    // Engraved edge between the rail and the ledger, as on the sidebar.
                    .drawBehind {
                        drawLine(
                            GoldTarnished.copy(0.12f),
                            Offset(size.width - 0.5f, 0f), Offset(size.width - 0.5f, size.height), 1f
                        )
                    }
                    .padding(horizontal = 16.dp)
            ) {
                AccountRow(
                    name = "All Accounts",
                    balance = allTx.netBalance(),
                    selected = active == null,
                    accent = GoldTarnished
                ) { accountId = null }

                Spacer(Modifier.height(12.dp))
                RailEyebrow("ACCOUNTS")
                Spacer(Modifier.height(6.dp))

                LazyColumn(Modifier.fillMaxSize()) {
                    items(accounts, key = { it.id }) { account ->
                        AccountRow(
                            name = account.name,
                            balance = allTx.filter { it.accountId == account.id }.netBalance(),
                            selected = active == account.id,
                            accent = account.color(),
                            onEdit = { state.panels.open(PanelRequest.Account(account)) }
                        ) { accountId = account.id }
                    }
                    item { Spacer(Modifier.height(20.dp)) }
                }
            }

            Column(Modifier.weight(1f).fillMaxHeight().padding(24.dp)) {
                if (allTx.isEmpty()) {
                    EmptyState("ᚢ", "NO TRANSACTIONS", "Import a Migration Seal to begin")
                } else {
                    // NET/IN/OUT and the search box stay pinned; the transaction list and
                    // the category breakdown live in the scroll region below them.
                    //
                    // The list MUST be weight(1f), never fillMaxSize(): an unweighted
                    // "fill" child in a Column is handed the whole column height and gets
                    // placed *after* the summary, so its entire body falls off the bottom
                    // of the window — which is why only the summary and category card were
                    // visible. weight(1f) gives it exactly the space that remains.
                    LedgerSummaryTiles(transactions)
                    Spacer(Modifier.height(16.dp))
                    SearchField(query, { query = it }, "Search transactions")
                    Spacer(Modifier.height(12.dp))
                    if (transactions.isEmpty()) {
                        EmptyState("ᚢ", "NO MATCHES", "Try a different search")
                    } else {
                        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                            item {
                                BalanceTrendGraph(transactions)
                                Spacer(Modifier.height(12.dp))
                            }
                            item { CategoryBreakdown(transactions) }
                            items(transactions, key = { it.id }) { tx ->
                                TransactionRow(tx) { state.panels.open(PanelRequest.Transaction(tx, active)) }
                            }
                            item { Spacer(Modifier.height(20.dp)) }
                        }
                    }
                }
            }
        }
    }

        if (accounts.isNotEmpty()) {
            Box(Modifier.align(Alignment.BottomEnd).padding(28.dp)) {
                AddButton(onClick = { state.panels.open(PanelRequest.Transaction(null, active)) })
            }
        }
    }

    if (exportCsv) {
        CsvExportDialog(transactions, accounts) { exportCsv = false }
    }
}


/**
 * Confirms a CSV export, stating plainly that the file is NOT encrypted.
 *
 * Everything else this app writes is sealed. Letting a user drop their entire
 * financial history into Downloads as readable text without saying so would be a
 * failure of the software, not of the user.
 */
@Composable
private fun CsvExportDialog(
    transactions: List<TransactionEntity>,
    accounts: List<AccountEntity>,
    onClose: () -> Unit
) {
    var done by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onClose,
        containerColor = ObsidianGlassBottom,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.border(1.dp, GoldTarnished.copy(0.22f), RoundedCornerShape(18.dp)),
        title = {
            Text(
                if (done == null) "EXPORT CSV" else "EXPORTED",
                style = TextStyle(brush = GoldInscription),
                fontFamily = CinzelFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, letterSpacing = 3.sp
            )
        },
        text = {
            Column(Modifier.width(400.dp)) {
                if (done != null) {
                    Text("Saved to:", color = TextSubtle, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(done!!, color = GoldIce, fontSize = 12.sp)
                } else {
                    Text(
                        "${transactions.size} transaction(s) will be written as plain text.",
                        color = TextSubtle, fontSize = 13.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "\u26a0 This file is NOT encrypted. Anyone with access to it can read " +
                            "your full transaction history. Only the ledger is exportable \u2014 " +
                            "passwords and card secrets are never written to CSV.",
                        color = AmberWarn, fontSize = 12.sp, lineHeight = 17.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(AmberWarn.copy(0.07f))
                            .border(1.dp, AmberWarn.copy(0.25f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                    failure?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = ExpenseRed, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            if (done != null) {
                TextButton(onClick = onClose) {
                    Text("DONE", color = GoldTarnished, fontFamily = CinzelFamily, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                }
            } else {
                TextButton(onClick = {
                    val dialog = FileDialog(null as Frame?, "Save CSV", FileDialog.SAVE)
                    dialog.file = "sentinelx_ledger_${System.currentTimeMillis()}.csv"
                    dialog.isVisible = true
                    val dir = dialog.directory
                    val name = dialog.file
                    if (dir != null && name != null) {
                        val target = File(dir, if (name.endsWith(".csv")) name else "$name.csv")
                        runCatching { CsvExport.ledger(target, transactions, accounts) }
                            .onSuccess { done = target.absolutePath }
                            .onFailure { failure = it.message ?: "Could not write the file." }
                    }
                }) {
                    Text(
                        "CHOOSE LOCATION\u2026", color = GoldTarnished,
                        fontFamily = CinzelFamily, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp
                    )
                }
            }
        },
        dismissButton = {
            if (done == null) TextButton(onClick = onClose) {
                Text("CANCEL", color = TextMuted, fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
            }
        }
    )
}

private fun List<TransactionEntity>.netBalance(): Double =
    sumOf { if (it.isIncoming) it.amount else -it.amount }

private fun AccountEntity.color(): Color = runCatching {
    Color(colorHex.removePrefix("#").toLong(16) or 0xFF000000)
}.getOrDefault(GoldTarnished)

/** Black glass for the rows. Tiles and cards carry the molten edge; rows stay static. */
private val LedgerGlass = Brush.linearGradient(listOf(ObsidianGlassTop, ObsidianGlassBottom))

/** Rail eyebrow: Cinzel, wide-tracked, with a rule that fades out. */
@Composable
private fun RailEyebrow(label: String) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label, color = GoldTarnished.copy(0.7f), fontSize = 10.sp,
            fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold, letterSpacing = 3.sp
        )
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier.weight(1f).height(1.dp).background(
                Brush.horizontalGradient(listOf(GoldTarnished.copy(0.25f), Color.Transparent))
            )
        )
    }
}

@Composable
private fun AccountRow(
    name: String,
    balance: Double,
    selected: Boolean,
    accent: Color,
    onEdit: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(
            Modifier.fillMaxWidth()
                .clip(shape)
                // Gold wash when selected, a softer one on hover.
                .rowSurface(selected)
                .then(if (selected) Modifier.border(1.dp, GoldTarnished.copy(0.16f), shape) else Modifier)
                .clickable { onClick() }
                .padding(start = 16.dp, end = 12.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // The account's colour as a lit bead with a halo, not a flat fill.
            Box(
                Modifier.size(14.dp).clip(CircleShape).background(accent.copy(0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
            }
            Spacer(Modifier.width(10.dp))
            Text(
                name,
                color = if (selected) GoldIce else TextParchment,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 1
            )
            Text(
                formatMoney(balance),
                color = if (balance < 0) ExpenseRed else IncomeGreen,
                fontSize = 12.sp,
                fontFamily = CinzelFamily,
                fontWeight = FontWeight.SemiBold
            )
            if (onEdit != null && selected) {
                Spacer(Modifier.width(6.dp))
                Text(
                    "✎",
                    color = TextSubtle,
                    fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onEdit() }.padding(horizontal = 3.dp)
                )
            }
        }
        if (selected) {
            // The 3 dp gold rail. matchParentSize so it follows the row, never drives it.
            Box(Modifier.matchParentSize().padding(vertical = 9.dp)) {
                Box(
                    Modifier.width(3.dp).fillMaxHeight()
                        .clip(RoundedCornerShape(2.dp))
                        .background(Brush.verticalGradient(listOf(MoltenGold, GoldDark)))
                )
            }
        }
    }
}

/** NET / IN / OUT tiles. Pinned above the scrolling transaction list. */
@Composable
private fun LedgerSummaryTiles(transactions: List<TransactionEntity>) {
    val income = transactions.filter { it.isIncoming }.sumOf { it.amount }
    val expense = transactions.filter { !it.isIncoming }.sumOf { it.amount }
    val net = income - expense

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SummaryTile("NET", net, if (net < 0) ExpenseRed else IncomeGreen, "ᛟ", 0f, Modifier.weight(1f))
        SummaryTile("IN", income, IncomeGreen, "ᚠ", 0.33f, Modifier.weight(1f))
        SummaryTile("OUT", expense, ExpenseRed, "ᛚ", 0.66f, Modifier.weight(1f))
    }
}

/**
 * Category breakdown across the visible transactions — the phone's Wealth Vision
 * is cramped into a phone width; here the bars are actually comparable.
 *
 * Lives inside the transaction LazyColumn as its first item, so it scrolls with the
 * list rather than competing with it for fixed vertical space.
 */
@Composable
private fun CategoryBreakdown(transactions: List<TransactionEntity>) {
    val expense = transactions.filter { !it.isIncoming }.sumOf { it.amount }
    val byCategory = transactions.filter { !it.isIncoming }
        .groupBy { it.category.ifBlank { "MISC" } }
        .mapValues { (_, txs) -> txs.sumOf { it.amount } }
        .entries.sortedByDescending { it.value }
        .take(6)

    // Bars grow in once when the card appears — a one-shot, never a loop.
    val reduce = rememberReduceMotion()
    val grow = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) {
        grow.animateTo(1f, tween(700, delayMillis = 150, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)))
    }

    if (byCategory.isNotEmpty() && expense > 0) {
        Column {
            GemCard(accent = AmberWarn, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "SPENDING BY CATEGORY",
                    color = AmberWarn, fontSize = 10.sp, fontFamily = CinzelFamily,
                    letterSpacing = 2.5.sp, fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(14.dp))
                byCategory.forEach { (category, amount) ->
                    val fraction = (amount / expense).toFloat().coerceIn(0f, 1f)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 9.dp)) {
                        Text(
                            category, color = TextSubtle, fontSize = 10.sp, fontFamily = CinzelFamily,
                            fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, maxLines = 1,
                            modifier = Modifier.width(120.dp)
                        )
                        Box(
                            Modifier.weight(1f).height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(ObsidianInk)
                                .border(1.dp, GoldTarnished.copy(0.08f), RoundedCornerShape(3.dp))
                        ) {
                            Box(
                                Modifier.fillMaxWidth(fraction * grow.value).fillMaxHeight()
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Brush.horizontalGradient(listOf(AmberWarn, MoltenGold)))
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            formatMoney(amount),
                            color = TextParchment, fontSize = 11.sp,
                            fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.End, maxLines = 1,
                            modifier = Modifier.width(104.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Value tile: black glass, molten edge, a faint rune, the money in Cinzel. */
@Composable
private fun SummaryTile(
    label: String,
    amount: Double,
    accent: Color,
    rune: String,
    edgeOffset: Float,
    modifier: Modifier = Modifier
) {
    ObsidianTile(label, modifier, rune = rune, edgeOffset = edgeOffset) {
        Text(
            formatMoney(amount), color = accent, fontSize = 22.sp,
            fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold, maxLines = 1
        )
    }
}

@Composable
private fun TransactionRow(tx: TransactionEntity, onEdit: () -> Unit) {
    val accent = if (tx.isIncoming) IncomeGreen else ExpenseRed
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp)
            .clip(shape)
            .background(LedgerGlass)
            .rowSurface(false)
            .border(1.dp, GoldTarnished.copy(0.12f), shape)
            .clickable { onEdit() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape)
                .background(accent.copy(0.10f))
                .border(1.dp, accent.copy(0.30f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (tx.isIncoming) "+" else "−", color = accent, fontSize = 15.sp,
                fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                tx.title.ifBlank { "Untitled" }, color = TextParchment,
                fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1
            )
            Text(
                "${tx.category} · ${shortDate.format(Date(tx.timestamp))}",
                color = TextSubtle, fontSize = 12.sp, maxLines = 1
            )
        }
        if (tx.isSettled) {
            Pill("SETTLED", CyanSoft)
            Spacer(Modifier.width(10.dp))
        }
        Text(
            (if (tx.isIncoming) "+" else "−") + formatMoney(tx.amount),
            color = accent, fontSize = 13.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
        )
    }
}
