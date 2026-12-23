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
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nikhil.sentinelx.desktop.core.format.*
import com.nikhil.sentinelx.desktop.ui.AppState
import com.nikhil.sentinelx.desktop.ui.PanelRequest
import com.nikhil.sentinelx.desktop.ui.Section
import com.nikhil.sentinelx.desktop.ui.components.*
import com.nikhil.sentinelx.desktop.ui.theme.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val monthTitle = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val dueFormat = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val typedDate = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/**
 * Household bills. "All" is the month at a glance; picking a type opens that type's own
 * view, with its own figures. Below it: what to pay, soonest first; what is on its way;
 * then what is paid, by month.
 *
 * Deliberately not fed into the Ledger or Wealth Vision, the cash-book rule: bills paid
 * from tracked accounts would be counted twice.
 */
@Composable
fun BillsPane(state: AppState) {
    val all = state.backup.bills
    var typeFilter by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var payingId by remember { mutableStateOf<Long?>(null) }

    val today = todayBusinessDate()
    // Types the app has never heard of are shown and filtered as Other.
    fun BillEntity.kind() = BillProfiles.of(billType).type
    val counts = remember(all) { all.groupingBy { it.kind() }.eachCount() }
    val ofType = remember(all, typeFilter) { if (typeFilter == null) all else all.filter { it.kind() == typeFilter } }
    val filtered = remember(ofType, query) {
        val q = query.trim()
        if (q.isEmpty()) ofType else ofType.filter {
            // Details too: "Mum", "Fiber 100" and a meter number are what people remember.
            (listOf(it.provider, Bills.label(it.billType), it.refNo.orEmpty(), it.notes.orEmpty()) + it.detailMap().values)
                .any { field -> field.contains(q, true) }
        }
    }
    val toPay = remember(filtered) { filtered.filterNot { it.isPaid() }.sortedBy { it.dueDate } }
    val paidByMonth = remember(filtered) {
        filtered.filter { it.isPaid() }.sortedByDescending { it.dueDate }.groupBy { YearMonth.from(businessDateOf(it.dueDate)) }
    }
    val upcoming = remember(ofType, today, query) { if (query.isBlank()) upcomingBills(ofType, today) else emptyList() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            PaneHeader(
                "Bills",
                if (all.isEmpty()) "DUES, REMEMBERED"
                else "${all.size} BILLS · ${all.count { !it.isPaid() }} UNPAID"
            ) { TransferActions(state, Section.BILLS) }

            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 32.dp)) {
                // Types you have bills for come first.
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BillChip("All", typeFilter == null, GoldTarnished) { typeFilter = null }
                    Bills.TYPES.sortedBy { if (counts[it] != null) 0 else 1 }.forEach { type ->
                        BillChip(Bills.label(type), typeFilter == type, billAccent(type), billIcon(type)) {
                            typeFilter = if (typeFilter == type) null else type
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))

                if (ofType.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        EmptyState(
                            "ᛚ", typeFilter?.let { "NO ${Bills.label(it).uppercase()} BILLS YET" } ?: "NO BILLS YET",
                            "Add a bill once and mark it paid. The next one then shows up here, already filled in."
                        )
                    }
                } else LazyColumn(Modifier.weight(1f)) {
                    item(key = "glance") {
                        val type = typeFilter
                        if (type == null) BillOverview(all, today) else BillTypeHero(type, ofType, today)
                    }
                    item(key = "search") {
                        Spacer(Modifier.height(14.dp))
                        SearchField(query, { query = it }, "Search company, number, person or plan")
                    }
                    if (toPay.isNotEmpty()) {
                        item(key = "to-pay") { SectionTitle("TO PAY", toPay.sumOf { it.amount }) }
                        items(toPay, key = { it.id }) { bill ->
                            BillRow(
                                bill, remember(all, bill) { bill.changeFrom(bill.previousIn(all)) }, today,
                                onTogglePaid = { state.setBillPaid(bill.id, true) },
                                onPay = { payingId = bill.id },
                                onClick = { state.panels.open(PanelRequest.Bill(bill)) }
                            )
                        }
                    }
                    if (upcoming.isNotEmpty()) {
                        item(key = "upcoming") { SectionTitle("COMING UP", upcoming.sumOf { it.usual }) }
                        items(upcoming, key = { "up-" + it.draft.connection() }) { u ->
                            UpcomingBillCard(u, today, Modifier.padding(vertical = 3.dp)) { state.panels.open(PanelRequest.Bill(u.draft)) }
                        }
                    }
                    paidByMonth.forEach { (month, bills) ->
                        item(key = "month-$month") { SectionTitle(month.format(monthTitle).uppercase(), bills.sumOf { it.amount }) }
                        items(bills, key = { it.id }) { bill ->
                            BillRow(
                                bill, null, today,
                                onTogglePaid = { state.setBillPaid(bill.id, false) },
                                onPay = {},
                                onClick = { state.panels.open(PanelRequest.Bill(bill)) }
                            )
                        }
                    }
                    if (filtered.isEmpty()) item(key = "none") {
                        Text("Nothing matches \"${query.trim()}\".", color = TextSubtle, fontSize = 14.sp, modifier = Modifier.padding(vertical = 28.dp, horizontal = 4.dp))
                    }
                    item(key = "foot") { Spacer(Modifier.height(80.dp)) }
                }
            }
        }

        Box(Modifier.align(Alignment.BottomEnd).padding(28.dp)) {
            AddButton(onClick = { state.panels.open(PanelRequest.Bill(null, typeFilter)) })
        }
    }

    // Looked up live, so turning AutoPay on repaints the window; gone if the bill is.
    all.firstOrNull { it.id == payingId }?.let { bill ->
        BillPayDialog(
            bill, today,
            onMarkPaid = { state.setBillPaid(bill.id, true); payingId = null },
            onAutopay = { state.setBillAutopay(bill.id, it) },
            onEdit = { payingId = null; state.panels.open(PanelRequest.Bill(bill)) },
            onDismiss = { payingId = null }
        )
    }
}

/** Everything at once: what is owed, what is late, what is done, and where the month goes. */
@Composable
private fun BillOverview(all: List<BillEntity>, today: Long) {
    val unpaid = all.filterNot { it.isPaid() }
    val overdue = unpaid.count { it.isOverdue(today) }
    val month = YearMonth.from(businessDateOf(today))
    val paid = all.filter { b -> b.isPaid() && b.paidDate?.let { YearMonth.from(businessDateOf(it)) == month } == true }.sumOf { it.amount }
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            BillTile("TO PAY", formatMoney(unpaid.sumOf { it.amount }), "${unpaid.size} bill${if (unpaid.size == 1) "" else "s"}", AmberWarn, "ᛒ", 0f, Modifier.weight(1f))
            BillTile(
                "OVERDUE", "$overdue", if (overdue == 0) "nothing late" else "past their due date",
                if (overdue == 0) IncomeGreen else ExpenseRed, "ᚦ", 0.33f, Modifier.weight(1f)
            )
            BillTile("PAID THIS MONTH", formatMoney(paid), month.format(monthTitle), IncomeGreen, "ᛟ", 0.66f, Modifier.weight(1f))
        }
        BillSplitBar(all.filter { YearMonth.from(businessDateOf(it.dueDate)) == month }, Modifier.padding(top = 14.dp))
    }
}

/** Summary value tile: black glass, a molten edge, the figure in Cinzel. */
@Composable
private fun BillTile(
    label: String, value: String, sub: String, accent: Color, rune: String, edgeOffset: Float, modifier: Modifier = Modifier
) {
    ObsidianTile(label, modifier, rune = rune, edgeOffset = edgeOffset) {
        Text(value, color = accent, fontSize = 24.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(sub, color = TextSubtle, fontSize = 12.sp, maxLines = 1)
    }
}

/** Engraved title, a rule that fades toward the section's total. */
@Composable
private fun SectionTitle(title: String, total: Double) {
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = TextStyle(brush = GoldInscription), fontSize = 12.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
        Spacer(Modifier.width(14.dp))
        Box(Modifier.weight(1f).height(1.dp).background(Brush.horizontalGradient(listOf(GoldTarnished.copy(0.35f), GoldDark.copy(0.10f), Color.Transparent))))
        Spacer(Modifier.width(14.dp))
        Text(formatMoney(total), color = TextSubtle, fontSize = 11.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun BillRow(
    bill: BillEntity, change: String?, today: Long,
    onTogglePaid: () -> Unit, onPay: () -> Unit, onClick: () -> Unit
) {
    val accent = billAccent(bill.billType)
    val paid = bill.isPaid()
    val autopay = bill.isAutopay()
    val overdue = bill.isOverdue(today)
    // Past its date with AutoPay on, it has most likely been paid: ask, don't alarm.
    val check = overdue && autopay
    val warning = bill.autopayWarning()
    val shape = RoundedCornerShape(12.dp)
    val rail = when {
        check -> AmberWarn
        overdue -> ExpenseRed
        paid -> IncomeGreen.copy(0.55f)
        else -> accent.copy(0.55f)
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp)
            .clip(shape)
            .background(BillGlass)
            .rowSurface(false)
            .drawBehind { drawRect(rail, size = Size(3.dp.toPx(), size.height)) }
            .border(1.dp, if (overdue && !check) ExpenseRed.copy(0.30f) else GoldTarnished.copy(0.12f), shape)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Paid toggle: the everyday click.
        Box(
            Modifier.size(24.dp).clip(CircleShape)
                .background(if (paid) IncomeGreen else ObsidianInk)
                .border(1.dp, if (paid) IncomeGreen else if (overdue) rail.copy(0.55f) else GoldTarnished.copy(0.35f), CircleShape)
                .clickable { onTogglePaid() },
            contentAlignment = Alignment.Center
        ) {
            if (paid) Text("✓", color = BackgroundVoid, fontSize = 13.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(12.dp))
        BillTypeBubble(bill.billType, 34.dp, dim = paid)
        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Text(
                bill.provider.ifBlank { Bills.label(bill.billType) } + if (bill.billFilenames().isNotEmpty()) "  🖼" else "",
                color = if (paid) TextSubtle else TextParchment, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(bill.headline(), color = TextSubtle, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!paid) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = if (check) AmberWarn else if (overdue) ExpenseRed else TextParchment, fontWeight = FontWeight.SemiBold)) {
                        append(if (check) "Was due " + businessDateOf(bill.dueDate).format(dueFormat) else dueInWords(bill.dueDate, today).replaceFirstChar { it.uppercase() })
                    }
                    when {
                        check -> append(". Did autopay go through? Tick it if it did.")
                        warning != null -> withStyle(SpanStyle(color = AmberWarn)) { append(". $warning.") }
                        change != null -> append(" · " + change.replaceFirstChar { it.lowercase() })
                    }
                },
                color = TextSubtle, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(14.dp))
        }

        // Fixed widths here keep the due dates in one column down the list.
        Column(Modifier.widthIn(min = 110.dp), horizontalAlignment = Alignment.End) {
            Text(
                formatMoney(bill.amount), color = if (paid) TextSubtle else accent,
                fontSize = 15.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
            )
            if (paid) Text(
                "paid" + (bill.paidDate?.let { " " + businessDateOf(it).format(dueFormat) } ?: ""),
                color = IncomeGreen, fontSize = 12.sp
            )
        }
        if (!paid) {
            Spacer(Modifier.width(16.dp))
            val tint = if (autopay) IncomeGreen else accent
            Row(
                Modifier.width(104.dp).clip(RoundedCornerShape(9.dp))
                    .background(tint.copy(0.12f))
                    .border(1.dp, tint.copy(0.42f), RoundedCornerShape(9.dp))
                    .clickable { onPay() }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
            ) {
                if (autopay) {
                    Icon(Icons.Default.Autorenew, null, tint = tint, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(5.dp))
                }
                BillCaps(if (autopay) "AUTOPAY" else "PAY", tint, 10)
            }
        }
    }
}

/**
 * Add or edit a bill. The form is the type's own ([BillProfiles]): an electricity bill asks
 * for units and a meter, a phone bill whose number it is. A connection the vault has seen
 * before fills itself in, leaving only what changes from month to month.
 */
@Composable
fun BillEditor(state: AppState, existing: BillEntity?, onClose: () -> Unit, startType: String? = null) {
    val isNew = (existing?.id ?: 0L) == 0L     // a draft of the next bill arrives with id 0
    fun typed(amount: Double?) = amount?.takeIf { it > 0 }?.let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString() } ?: ""

    var billType by remember { mutableStateOf(existing?.billType ?: startType ?: Bills.TYPE_ELECTRICITY) }
    var provider by remember { mutableStateOf(existing?.provider ?: "") }
    var refNo by remember { mutableStateOf(existing?.refNo ?: "") }
    var amountText by remember { mutableStateOf(typed(existing?.amount)) }
    var dueText by remember { mutableStateOf((existing?.dueDate?.let { businessDateOf(it) } ?: LocalDate.now()).format(typedDate)) }
    var paid by remember { mutableStateOf(existing?.isPaid() ?: false) }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var images by remember { mutableStateOf(existing?.billFilenames() ?: emptyList()) }
    val details = remember { mutableStateMapOf<String, String>().apply { putAll(existing?.detailMap().orEmpty()) } }
    var confirmDelete by remember { mutableStateOf(false) }

    val profile = BillProfiles.of(billType)
    val accent = billAccent(billType)
    val fields = BillProfiles.fields(billType, details)
    val repeat = details[BillKeys.REPEAT] ?: profile.defaultRepeat
    val autopay = details[BillKeys.AUTOPAY] == BillKeys.ON
    val parsedDue = billDate(dueText.trim().replace('-', '/').replace('.', '/'))
    val amount = amountText.replace(",", "").trim().toDoubleOrNull()?.takeIf { it > 0 }
    val badUpi = details[BillKeys.UPI_ID]?.let { parseUpiPayee(it) == null } ?: false
    fun put(key: String, value: String) { if (value.isBlank()) details.remove(key) else details[key] = value }

    /** The bill as it stands. Copies [existing], so whatever this form does not show survives. */
    fun toBill(): BillEntity {
        // A choice nobody touched is shown on its first option, so that is what gets saved.
        val assumed = fields.mapNotNull { f -> f.options.firstOrNull()?.let { f.key to it.first } }.toMap()
        return (existing ?: BillEntity()).copy(
            billType = billType,
            provider = provider.trim(),
            refNo = refNo.trim().ifBlank { null },
            amount = amount ?: 0.0,
            dueDate = (parsedDue ?: LocalDate.now()).toBusinessDate(),
            status = if (paid) Bills.PAID else Bills.UNPAID,
            paidDate = when {
                !paid -> null
                existing?.isPaid() == true -> existing.paidDate  // already paid: keep the date
                else -> todayBusinessDate()
            },
            billImageUris = images.joinToString(",").ifBlank { null },
            notes = notes.trim().ifBlank { null },
            details = encodeBillDetails(cleanBillDetails(billType, assumed + details.toMap() + (BillKeys.REPEAT to repeat)))
        )
    }

    val known = remember(state.backup.bills, billType) { knownConnections(state.backup.bills, billType).take(6) }

    EditorDialog(
        title = if (isNew) "New Bill" else "Edit Bill",
        canSave = provider.isNotBlank() && amount != null && parsedDue != null && !badUpi,
        onSave = { state.upsertBill(toBill()); onClose() },
        onCancel = onClose,
        onDelete = if (isNew) null else ({ confirmDelete = true }),
        width = 620
    ) {
        BillEditorLabel("BILL TYPE")
        Bills.TYPES.chunked(4).forEach { row ->
            Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { type -> BillChip(Bills.label(type), billType == type, billAccent(type), billIcon(type)) { billType = type } }
            }
        }
        Spacer(Modifier.height(10.dp))

        if (isNew && provider.isBlank() && known.isNotEmpty()) {
            BillEditorLabel("FILL FROM LAST TIME")
            ChipLine {
                known.forEach { last ->
                    BillChip(listOfNotNull(last.provider, last.connectionTag()).joinToString(" · "), false, accent) {
                        val next = last.draftNext()
                        provider = next.provider
                        refNo = next.refNo ?: ""
                        if (amountText.isBlank()) amountText = typed(next.amount)
                        dueText = businessDateOf(next.dueDate).format(typedDate)
                        details.clear()
                        details.putAll(next.detailMap())
                    }
                }
            }
        }

        // Side by side, so the type's own fields are in view without scrolling.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) { EditorField(provider, { provider = it }, profile.providerLabel, placeholder = profile.providerHint) }
            Box(Modifier.weight(1f)) { EditorField(refNo, { refNo = it }, profile.refLabel, placeholder = profile.refHint) }
        }
        if (provider.isBlank() && known.isEmpty() && profile.companies.isNotEmpty()) {
            ChipLine { profile.companies.forEach { name -> BillChip(name, false, accent) { provider = name } } }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) { EditorField(amountText, { amountText = it }, "Amount (₹)", placeholder = "0") }
            Box(Modifier.weight(1f)) { EditorField(dueText, { dueText = it }, "Due date", placeholder = "dd/MM/yyyy") }
        }
        if (dueText.isNotBlank() && parsedDue == null) FieldNote("Due date must be dd/MM/yyyy.", ExpenseRed)

        BillEditorLabel("${Bills.label(billType).uppercase()} DETAILS")
        var i = 0
        while (i < fields.size) {
            val pair = if (fields[i].half && fields.getOrNull(i + 1)?.half == true) fields.subList(i, i + 2) else fields.subList(i, i + 1)
            i += pair.size
            key(pair.joinToString { it.key }) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { f ->
                        val value = details[f.key] ?: ""
                        Box(Modifier.weight(1f)) {
                            if (f.kind == BillFieldKind.CHOICE) ChipLine {
                                f.options.forEachIndexed { n, (code, label) ->
                                    BillChip(label, value == code || (value.isEmpty() && n == 0), accent) { put(f.key, code) }
                                }
                            } else EditorField(value, { put(f.key, it) }, f.label, placeholder = f.hint)
                        }
                    }
                }
            }
        }

        // What the numbers mean, as they are typed.
        val soFar = toBill()
        listOfNotNull(soFar.rateInWords().takeIf { soFar.amount > 0 }, soFar.changeFrom(soFar.previousIn(state.backup.bills)))
            .takeIf { it.isNotEmpty() }?.let { FieldNote(it.joinToString(" · "), accent) }

        BillEditorLabel("COMES EVERY")
        // The one already chosen leads, or it could sit out of sight at the end.
        val repeats = remember(billType) { BillRepeat.OPTIONS.sortedBy { if (it.first == repeat) 0 else 1 } }
        ChipLine { repeats.forEach { (code, label) -> BillChip(label, repeat == code, accent) { put(BillKeys.REPEAT, code) } } }

        EditorField(
            details[BillKeys.UPI_ID] ?: "",
            { typedId ->
                // A pasted upi:// link, off a QR code, gives its ID and name.
                val payee = if (typedId.contains("upi://", true)) parseUpiPayee(typedId) else null
                put(BillKeys.UPI_ID, payee?.id ?: typedId)
                if (provider.isBlank()) payee?.name?.let { provider = it }
            },
            "UPI ID", placeholder = if (billType == Bills.TYPE_RENT) "Landlord's, like name@okaxis" else "Optional, like name@okaxis"
        )
        if (badUpi) FieldNote("That isn't a full UPI ID yet.", AmberWarn)

        CheckLine(autopay, if (autopay) "AutoPay is on" else "Not on AutoPay") { put(BillKeys.AUTOPAY, if (autopay) "" else BillKeys.ON) }
        if (autopay) {
            ChipLine {
                AUTOPAY_APPS.forEach { app ->
                    val chosen = details[BillKeys.AUTOPAY_APP] == app
                    BillChip(app, chosen, IncomeGreen) { put(BillKeys.AUTOPAY_APP, if (chosen) "" else app) }
                }
            }
            EditorField(details[BillKeys.AUTOPAY_LIMIT] ?: "", { put(BillKeys.AUTOPAY_LIMIT, it) }, "Most it may take (₹)", placeholder = "Warns you when a bill is bigger")
        }
        CheckLine(paid, if (paid) "Paid" else "Not paid yet") { paid = !paid }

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

/** A row of chips that scrolls sideways when they don't fit. */
@Composable
private fun ChipLine(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), content = content
    )
}

@Composable
private fun FieldNote(text: String, color: Color) {
    Text(text, color = color, fontSize = 13.sp, modifier = Modifier.padding(start = 2.dp, bottom = 12.dp))
}

@Composable
private fun CheckLine(on: Boolean, label: String, onToggle: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(9.dp)).clickable { onToggle() }.padding(horizontal = 4.dp, vertical = 6.dp).padding(bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(18.dp).clip(RoundedCornerShape(5.dp))
                .background(if (on) IncomeGreen else ObsidianInk)
                .border(1.dp, if (on) IncomeGreen else GoldTarnished.copy(0.35f), RoundedCornerShape(5.dp)),
            contentAlignment = Alignment.Center
        ) { if (on) Text("✓", color = BackgroundVoid, fontSize = 11.sp, fontWeight = FontWeight.Black) }
        Spacer(Modifier.width(9.dp))
        Text(label, color = if (on) IncomeGreen else TextSubtle, fontSize = 13.sp)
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
