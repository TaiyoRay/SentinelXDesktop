package com.nikhil.sentinelx.desktop.ui.panes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nikhil.sentinelx.desktop.core.format.BillEntity
import com.nikhil.sentinelx.desktop.core.format.Bills
import com.nikhil.sentinelx.desktop.core.format.billFilenames
import com.nikhil.sentinelx.desktop.core.format.businessDateOf
import com.nikhil.sentinelx.desktop.core.format.isOverdue
import com.nikhil.sentinelx.desktop.core.format.isPaid
import com.nikhil.sentinelx.desktop.core.format.toBusinessDate
import com.nikhil.sentinelx.desktop.core.format.todayBusinessDate
import com.nikhil.sentinelx.desktop.ui.AppState
import com.nikhil.sentinelx.desktop.ui.PanelRequest
import com.nikhil.sentinelx.desktop.ui.Section
import com.nikhil.sentinelx.desktop.ui.components.*
import com.nikhil.sentinelx.desktop.ui.theme.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Household bills — electricity, Wi-Fi, phone and the rest — grouped by the
 * month they fall due, with paid/unpaid tracked per bill and the photographed
 * bill attached. The one-tap action is the checkmark: marking a bill paid
 * stamps today as the payment date.
 *
 * Deliberately not fed into the Ledger or Wealth Vision, the cash-book rule:
 * many bills are paid from tracked accounts and would double-count.
 */
@Composable
fun BillsPane(state: AppState) {
    val all = state.backup.bills
    var typeFilter by remember { mutableStateOf<String?>(null) }
    var statusFilter by remember { mutableStateOf<String?>(null) }  // null · UNPAID · PAID
    var query by remember { mutableStateOf("") }

    val today = todayBusinessDate()
    val filtered = remember(all, typeFilter, statusFilter, query) {
        val q = query.trim()
        all.asSequence()
            .filter { typeFilter == null || it.billType.equals(typeFilter, true) }
            .filter { statusFilter == null || it.status == statusFilter }
            .filter {
                q.isEmpty() || listOf(it.provider, Bills.label(it.billType), it.refNo.orEmpty(), it.notes.orEmpty())
                    .any { field -> field.contains(q, true) }
            }
            .sortedWith(compareByDescending<BillEntity> { businessDateOf(it.dueDate).let { d -> YearMonth.from(d) } }
                .thenBy { it.isPaid() }             // unpaid first within the month
                .thenByDescending { it.dueDate })
            .toList()
    }
    val byMonth = remember(filtered) {
        filtered.groupBy { YearMonth.from(businessDateOf(it.dueDate)) }
    }

    val unpaid = all.filterNot { it.isPaid() }
    val overdueCount = unpaid.count { it.isOverdue(today) }
    val thisMonth = YearMonth.from(businessDateOf(today))
    val paidThisMonth = all.filter {
        it.isPaid() && it.paidDate?.let { d -> YearMonth.from(businessDateOf(d)) == thisMonth } == true
    }.sumOf { it.amount }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            PaneHeader(
                "Bills",
                if (all.isEmpty()) "DUES, REMEMBERED"
                else "${all.size} BILLS · ${unpaid.size} UNPAID"
            ) { TransferActions(state, Section.BILLS) }

            if (all.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    EmptyState(
                        "ᛚ", "NO BILLS YET",
                        "Add the electricity, Wi-Fi and phone bills once — then just mark them paid each month"
                    )
                }
            } else {
                Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 32.dp)) {
                    // ── Summary tiles ────────────────────────────────────────
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        BillTile("UNPAID", formatMoney(unpaid.sumOf { it.amount }), "${unpaid.size} bills", AmberWarn, "ᛒ", 0f, Modifier.weight(1f))
                        BillTile(
                            "OVERDUE",
                            "$overdueCount",
                            if (overdueCount == 0) "nothing late" else "past their due date",
                            if (overdueCount == 0) IncomeGreen else ExpenseRed,
                            "ᚦ", 0.33f,
                            Modifier.weight(1f)
                        )
                        BillTile("PAID THIS MONTH", formatMoney(paidThisMonth), thisMonth.format(monthTitle), IncomeGreen, "ᛟ", 0.66f, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(14.dp))

                    // ── Filters ──────────────────────────────────────────────
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                            BillChip("ALL", typeFilter == null, GoldTarnished) { typeFilter = null }
                            Bills.TYPES.forEach { type ->
                                Spacer(Modifier.width(6.dp))
                                BillChip(Bills.label(type).uppercase(), typeFilter == type, billAccent(type)) {
                                    typeFilter = if (typeFilter == type) null else type
                                }
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        BillChip("UNPAID", statusFilter == Bills.UNPAID, AmberWarn) {
                            statusFilter = if (statusFilter == Bills.UNPAID) null else Bills.UNPAID
                        }
                        Spacer(Modifier.width(6.dp))
                        BillChip("PAID", statusFilter == Bills.PAID, IncomeGreen) {
                            statusFilter = if (statusFilter == Bills.PAID) null else Bills.PAID
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SearchField(query, { query = it }, "Search provider, number or note")
                    Spacer(Modifier.height(8.dp))

                    // ── The list ─────────────────────────────────────────────
                    if (filtered.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            EmptyState("ᛚ", "NO MATCHES", "Try a different filter")
                        }
                    } else {
                        LazyColumn(Modifier.weight(1f)) {
                            byMonth.forEach { (month, bills) ->
                                item(key = "month-$month") {
                                    // Engraved month: inscription-gold Cinzel, a rule that
                                    // fades toward the month's total.
                                    Row(
                                        Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            month.format(monthTitle).uppercase(),
                                            style = TextStyle(brush = GoldInscription),
                                            fontSize = 12.sp, fontFamily = CinzelFamily,
                                            fontWeight = FontWeight.Bold, letterSpacing = 3.sp
                                        )
                                        Spacer(Modifier.width(14.dp))
                                        Box(
                                            Modifier.weight(1f).height(1.dp).background(
                                                Brush.horizontalGradient(
                                                    listOf(GoldTarnished.copy(0.35f), GoldDark.copy(0.10f), Color.Transparent)
                                                )
                                            )
                                        )
                                        Spacer(Modifier.width(14.dp))
                                        Text(
                                            formatMoney(bills.sumOf { it.amount }),
                                            color = TextSubtle, fontSize = 11.sp,
                                            fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                items(bills, key = { it.id }) { bill ->
                                    BillRow(
                                        bill = bill,
                                        today = today,
                                        onTogglePaid = { state.setBillPaid(bill.id, !bill.isPaid()) },
                                        onClick = { state.panels.open(PanelRequest.Bill(bill)) }
                                    )
                                }
                            }
                            item { Spacer(Modifier.height(80.dp)) }
                        }
                    }
                }
            }
        }

        Box(Modifier.align(Alignment.BottomEnd).padding(28.dp)) {
            AddButton(onClick = { state.panels.open(PanelRequest.Bill(null)) })
        }
    }
}

private val monthTitle = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val dueFormat = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

internal fun billAccent(type: String): Color = when (type.uppercase()) {
    Bills.TYPE_ELECTRICITY -> AmberWarn
    Bills.TYPE_WIFI -> CyanGlow
    Bills.TYPE_PHONE -> IncomeGreen
    Bills.TYPE_GAS -> ExpenseRed
    Bills.TYPE_WATER -> CyanSoft
    Bills.TYPE_RENT -> GoldTarnished
    Bills.TYPE_TV -> PurpleMystic
    else -> GoldBright
}

internal fun billIcon(type: String): ImageVector = when (type.uppercase()) {
    Bills.TYPE_ELECTRICITY -> Icons.Default.Bolt
    Bills.TYPE_WIFI -> Icons.Default.Wifi
    Bills.TYPE_PHONE -> Icons.Default.Phone
    Bills.TYPE_GAS -> Icons.Default.LocalFireDepartment
    Bills.TYPE_WATER -> Icons.Default.WaterDrop
    Bills.TYPE_RENT -> Icons.Default.Home
    Bills.TYPE_TV -> Icons.Default.Tv
    else -> Icons.Default.ReceiptLong
}

/** Black glass — rows and chips sit on it; the tiles carry the molten edge. */
private val BillGlass = Brush.linearGradient(listOf(ObsidianGlassTop, ObsidianGlassBottom))

/** Summary value tile: black glass, a molten edge, the figure in Cinzel. */
@Composable
private fun BillTile(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    rune: String,
    edgeOffset: Float,
    modifier: Modifier = Modifier
) {
    ObsidianTile(label, modifier, rune = rune, edgeOffset = edgeOffset) {
        Text(
            value, color = accent, fontSize = 24.sp,
            fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold, maxLines = 1
        )
        Text(sub, color = TextSubtle, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun BillChip(label: String, active: Boolean, tint: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        Modifier
            .clip(shape)
            .background(
                if (active) Brush.linearGradient(listOf(tint.copy(0.20f), tint.copy(0.07f)))
                else BillGlass
            )
            .border(1.dp, if (active) tint.copy(0.55f) else GoldTarnished.copy(0.12f), shape)
            .clickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 7.dp)
    ) {
        Text(
            label, color = if (active) tint else TextSubtle,
            fontSize = 10.sp, fontFamily = CinzelFamily,
            fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp
        )
    }
}

@Composable
private fun BillRow(bill: BillEntity, today: Long, onTogglePaid: () -> Unit, onClick: () -> Unit) {
    val accent = billAccent(bill.billType)
    val overdue = bill.isOverdue(today)
    val paid = bill.isPaid()
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp)
            .clip(shape)
            .background(BillGlass)
            .rowSurface(false)
            // Static hairline — many rows on screen, so no sweeping edge here. An
            // overdue bill's hairline turns red so it reads before the chip does.
            .border(1.dp, if (overdue) ExpenseRed.copy(0.30f) else GoldTarnished.copy(0.12f), shape)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Paid toggle — the daily interaction.
        Box(
            Modifier.size(24.dp).clip(CircleShape)
                .background(if (paid) IncomeGreen else ObsidianInk)
                .border(
                    1.dp,
                    when {
                        paid -> IncomeGreen
                        overdue -> ExpenseRed.copy(0.55f)
                        else -> GoldTarnished.copy(0.35f)
                    },
                    CircleShape
                )
                .clickable { onTogglePaid() },
            contentAlignment = Alignment.Center
        ) {
            if (paid) Text("✓", color = BackgroundVoid, fontSize = 13.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(12.dp))

        Box(
            Modifier.size(32.dp).clip(RoundedCornerShape(10.dp))
                .background(accent.copy(0.12f))
                .border(1.dp, accent.copy(0.30f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(billIcon(bill.billType), contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    bill.provider.ifBlank { Bills.label(bill.billType) },
                    color = if (paid) TextSubtle else TextParchment,
                    fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1
                )
                if (bill.billFilenames().isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Text("🖼", fontSize = 10.sp)
                }
            }
            Text(
                listOfNotNull(
                    Bills.label(bill.billType),
                    bill.refNo?.takeIf { it.isNotBlank() }
                ).joinToString(" · "),
                color = TextSubtle, fontSize = 12.sp, maxLines = 1
            )
        }

        Column(horizontalAlignment = Alignment.End) {
            Text(
                formatMoney(bill.amount),
                color = when {
                    paid -> TextSubtle
                    overdue -> ExpenseRed
                    else -> GoldIce
                },
                fontSize = 14.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            // Status as a chip: green paid, red overdue, gold due — readable at a glance.
            when {
                paid -> Pill(
                    "PAID" + (bill.paidDate?.let { " · " + businessDateOf(it).format(dueFormat).uppercase() } ?: ""),
                    IncomeGreen
                )
                overdue -> Pill(
                    "OVERDUE · WAS DUE ${businessDateOf(bill.dueDate).format(dueFormat).uppercase()}",
                    ExpenseRed
                )
                else -> Pill(
                    "DUE ${businessDateOf(bill.dueDate).format(dueFormat).uppercase()}",
                    GoldTarnished
                )
            }
        }
    }
}

/**
 * Add / edit a bill. Provider names already in the vault come back as one-tap
 * chips per type — the same few billers recur every month.
 */
@Composable
fun BillEditor(state: AppState, existing: BillEntity?, onClose: () -> Unit) {
    var billType by remember { mutableStateOf(existing?.billType ?: Bills.TYPE_ELECTRICITY) }
    var provider by remember { mutableStateOf(existing?.provider ?: "") }
    var refNo by remember { mutableStateOf(existing?.refNo ?: "") }
    var amountText by remember { mutableStateOf(existing?.amount?.takeIf { it > 0 }?.toString() ?: "") }
    var dueText by remember {
        mutableStateOf(
            (existing?.dueDate?.let { businessDateOf(it) } ?: LocalDate.now())
                .format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
        )
    }
    var paid by remember { mutableStateOf(existing?.isPaid() ?: false) }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var images by remember { mutableStateOf(existing?.billFilenames() ?: emptyList()) }
    var confirmDelete by remember { mutableStateOf(false) }

    val parsedDue = remember(dueText) {
        listOf("d/M/uuuu", "d-M-uuuu", "d.M.uuuu").firstNotNullOfOrNull { pattern ->
            runCatching { LocalDate.parse(dueText.trim(), DateTimeFormatter.ofPattern(pattern)) }.getOrNull()
        }
    }
    val amount = remember(amountText) { amountText.replace(",", "").trim().toDoubleOrNull()?.takeIf { it > 0 } }

    val knownProviders = remember(state.backup.bills, billType) {
        state.backup.bills
            .filter { it.billType.equals(billType, true) && it.id != existing?.id }
            .map { it.provider }.filter { it.isNotBlank() }.distinct().take(5)
    }

    EditorDialog(
        title = if (existing == null) "New Bill" else "Edit Bill",
        canSave = provider.isNotBlank() && amount != null && parsedDue != null,
        onSave = {
            state.upsertBill(
                BillEntity(
                    id = existing?.id ?: 0L,
                    billType = billType,
                    provider = provider.trim(),
                    refNo = refNo.trim().ifBlank { null },
                    amount = amount!!,
                    dueDate = parsedDue!!.toBusinessDate(),
                    status = if (paid) Bills.PAID else Bills.UNPAID,
                    paidDate = when {
                        !paid -> null
                        existing?.isPaid() == true -> existing.paidDate  // already paid: keep the date
                        else -> todayBusinessDate()
                    },
                    billImageUris = images.joinToString(",").ifBlank { null },
                    notes = notes.trim().ifBlank { null },
                    timestamp = existing?.timestamp ?: 0L
                )
            )
            onClose()
        },
        onCancel = onClose,
        onDelete = existing?.let { { confirmDelete = true } },
        width = 600
    ) {
        BillEditorLabel("BILL TYPE")
        Bills.TYPES.chunked(4).forEach { row ->
            Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { type ->
                    val active = billType == type
                    val tint = billAccent(type)
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(
                                if (active) Brush.linearGradient(listOf(tint.copy(0.20f), tint.copy(0.07f)))
                                else BillGlass
                            )
                            .border(1.dp, if (active) tint.copy(0.6f) else GoldTarnished.copy(0.12f), RoundedCornerShape(9.dp))
                            .clickable { billType = type }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(billIcon(type), contentDescription = null, tint = if (active) tint else TextMuted,
                            modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            Bills.label(type).uppercase(),
                            color = if (active) tint else TextSubtle,
                            fontSize = 10.sp, fontFamily = CinzelFamily,
                            fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        EditorField(provider, { provider = it }, "Provider",
            placeholder = "MSEB, Airtel, the landlord…")
        if (knownProviders.isNotEmpty() && provider.isBlank()) {
            Row(Modifier.padding(start = 2.dp, bottom = 10.dp).offset(y = (-6).dp)) {
                knownProviders.forEach { name ->
                    Box(
                        Modifier.padding(end = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(BillGlass)
                            .border(1.dp, GoldTarnished.copy(0.28f), RoundedCornerShape(8.dp))
                            .clickable { provider = name }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) { Text(name, color = GoldBright, fontSize = 12.sp, maxLines = 1) }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) {
                EditorField(amountText, { amountText = it }, "Amount", placeholder = "0.00")
            }
            Box(Modifier.weight(1f)) {
                EditorField(dueText, { dueText = it }, "Due date", placeholder = "dd/MM/yyyy")
            }
        }
        if (dueText.isNotBlank() && parsedDue == null) {
            Text("Due date must be dd/MM/yyyy.", color = ExpenseRed, fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 8.dp))
        }

        EditorField(refNo, { refNo = it }, "Consumer / account no.", placeholder = "Optional — printed on the bill")

        // Paid toggle
        Row(
            Modifier
                .clip(RoundedCornerShape(9.dp))
                .clickable { paid = !paid }
                .padding(horizontal = 4.dp, vertical = 4.dp)
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(18.dp).clip(RoundedCornerShape(5.dp))
                    .background(if (paid) IncomeGreen else ObsidianInk)
                    .border(1.dp, if (paid) IncomeGreen else GoldTarnished.copy(0.35f), RoundedCornerShape(5.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (paid) Text("✓", color = BackgroundVoid, fontSize = 11.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.width(9.dp))
            Text(
                if (paid) "Paid" else "Not paid yet",
                color = if (paid) IncomeGreen else TextSubtle, fontSize = 13.sp
            )
        }

        EditorField(notes, { notes = it }, "Notes", singleLine = false, minLines = 2, placeholder = "Optional")

        BillEditorLabel("BILL PHOTO")
        Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            images.forEachIndexed { i, name ->
                ImageSlot("BILL", name, state, Modifier.weight(1f)) { changed ->
                    images = if (changed == null) images.filterIndexed { j, _ -> j != i }
                    else images.mapIndexed { j, old -> if (j == i) changed else old }
                }
            }
            if (images.size < 3) {
                ImageSlot("ADD", null, state, Modifier.weight(1f)) { added ->
                    if (added != null) images = images + added
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (confirmDelete && existing != null) {
        ConfirmDelete(
            itemName = existing.provider.ifBlank { Bills.label(existing.billType) },
            onConfirm = { state.deleteBill(existing.id); confirmDelete = false; onClose() },
            onDismiss = { confirmDelete = false }
        )
    }
}

/** Editor section eyebrow, Cinzel. */
@Composable
private fun BillEditorLabel(text: String) {
    Text(
        text, color = GoldTarnished, fontSize = 10.sp, fontFamily = CinzelFamily,
        fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp,
        modifier = Modifier.padding(start = 2.dp, bottom = 6.dp)
    )
}
