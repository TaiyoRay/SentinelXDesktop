package com.nikhil.sentinelx.desktop.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.nikhil.sentinelx.desktop.core.format.*
import com.nikhil.sentinelx.desktop.ui.theme.*
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

// The desktop's half of the phone's ui/components/BillWidgets.kt: same pieces, wider.

private val shortDay = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val shortMonth = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

fun billAccent(type: String): Color = when (type.uppercase()) {
    Bills.TYPE_ELECTRICITY -> AmberWarn
    Bills.TYPE_WIFI -> CyanGlow
    Bills.TYPE_PHONE -> IncomeGreen
    Bills.TYPE_GAS -> ExpenseRed
    Bills.TYPE_WATER -> CyanSoft
    Bills.TYPE_RENT -> GoldTarnished
    Bills.TYPE_TV -> PurpleMystic
    else -> GoldBright
}

fun billIcon(type: String): ImageVector = when (type.uppercase()) {
    Bills.TYPE_ELECTRICITY -> Icons.Default.Bolt
    Bills.TYPE_WIFI -> Icons.Default.Wifi
    Bills.TYPE_PHONE -> Icons.Default.Phone
    Bills.TYPE_GAS -> Icons.Default.LocalFireDepartment
    Bills.TYPE_WATER -> Icons.Default.WaterDrop
    Bills.TYPE_RENT -> Icons.Default.Home
    Bills.TYPE_TV -> Icons.Default.Tv
    else -> Icons.Default.ReceiptLong
}

/** Black glass: rows, chips and cards sit on it. */
val BillGlass = Brush.linearGradient(listOf(ObsidianGlassTop, ObsidianGlassBottom))

/** Small engraved caps, the label voice of the bills screens. */
@Composable
fun BillCaps(text: String, color: Color, size: Int = 10, modifier: Modifier = Modifier) {
    Text(
        text, color = color, fontSize = size.sp, letterSpacing = 1.2.sp, modifier = modifier,
        fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun BillTypeBubble(type: String, size: Dp = 38.dp, dim: Boolean = false) {
    val accent = billAccent(type)
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.3f))
            .background(Brush.linearGradient(listOf(accent.copy(if (dim) 0.08f else 0.22f), accent.copy(0.05f))))
            .border(1.dp, accent.copy(if (dim) 0.16f else 0.34f), RoundedCornerShape(size * 0.3f)),
        contentAlignment = Alignment.Center
    ) { Icon(billIcon(type), null, tint = accent.copy(if (dim) 0.6f else 1f), modifier = Modifier.size(size * 0.5f)) }
}

/** A chip that is either on or off: filters, repeats, apps. */
@Composable
fun BillChip(label: String, active: Boolean, tint: Color, icon: ImageVector? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Row(
        Modifier
            .clip(shape)
            .background(if (active) Brush.linearGradient(listOf(tint.copy(0.22f), tint.copy(0.07f))) else BillGlass)
            .border(1.dp, if (active) tint.copy(0.6f) else GoldTarnished.copy(0.14f), shape)
            .clickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (active) tint else TextSubtle, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(6.dp))
        }
        BillCaps(label.uppercase(), if (active) tint else TextSubtle)
    }
}

// ── One type at a glance ─────────────────────────────────────────────────────

/** A type's own view opens with this: its figures on the left, what the last months cost on the right. */
@Composable
fun BillTypeHero(type: String, bills: List<BillEntity>, today: Long, modifier: Modifier = Modifier) {
    val accent = billAccent(type)
    val stats = remember(bills, type, today) { billInsights(type, bills, today) }
    val months = remember(bills, today) { monthlyTotals(bills, today, 12) }
    Box(
        modifier.fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(BillGlass)
            .background(Brush.radialGradient(listOf(accent.copy(0.15f), Color.Transparent), center = Offset(0f, 0f), radius = 620f))
            .moltenEdge(18.dp, rest = accent.copy(0.28f))
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BillTypeBubble(type, 42.dp)
                    Spacer(Modifier.width(13.dp))
                    Column {
                        Text(Bills.label(type), color = TextParchment, fontSize = 20.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.Bold)
                        val open = bills.count { !it.isPaid() }
                        Text(
                            "${bills.size} bill${if (bills.size == 1) "" else "s"}" + if (open > 0) " · $open to pay" else " · all paid",
                            color = if (open > 0) accent else TextSubtle, fontSize = 14.sp
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    stats.forEach { s ->
                        Column {
                            BillCaps(s.label, TextSubtle, 9)
                            Spacer(Modifier.height(3.dp))
                            Text(s.value, color = GoldIce, fontSize = 20.sp, maxLines = 1, fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            if (months.count { it.second > 0 } >= 2) {
                Spacer(Modifier.width(24.dp))
                Column(Modifier.width(360.dp)) { BillBars(months, accent) }
            }
        }
    }
}

/** Monthly totals as bars that rise into place, the newest one lit. */
@Composable
fun BillBars(months: List<Pair<YearMonth, Double>>, accent: Color) {
    val reduce = rememberReduceMotion()
    val rise = remember(months) { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(months) { rise.animateTo(1f, spring(dampingRatio = 1f, stiffness = 160f)) }
    val top = months.maxOf { it.second }.coerceAtLeast(1.0)
    val lit = months.indexOfLast { it.second > 0 }
    Canvas(Modifier.fillMaxWidth().height(74.dp)) {
        val slot = size.width / months.size
        val bar = (slot * 0.62f).coerceAtMost(30.dp.toPx())
        months.forEachIndexed { i, (_, total) ->
            val x = slot * i + (slot - bar) / 2
            val h = if (total <= 0) 2.dp.toPx() else ((total / top).toFloat() * size.height * rise.value).coerceAtLeast(4.dp.toPx())
            val on = i == lit
            drawRoundRect(
                if (total <= 0) Brush.verticalGradient(listOf(GoldTarnished.copy(0.14f), GoldTarnished.copy(0.14f)))
                else Brush.verticalGradient(
                    listOf(accent.copy(if (on) 0.95f else 0.42f), accent.copy(if (on) 0.35f else 0.10f)),
                    startY = size.height - h, endY = size.height
                ),
                topLeft = Offset(x, size.height - h), size = Size(bar, h), cornerRadius = CornerRadius(4.dp.toPx())
            )
        }
    }
    Spacer(Modifier.height(5.dp))
    Row(Modifier.fillMaxWidth()) {
        months.forEachIndexed { i, (m, _) ->
            Text(
                m.format(shortMonth),
                color = if (i == lit) accent else TextMuted, fontSize = 12.sp,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f), maxLines = 1
            )
        }
    }
}

/** This month split by type: one bar, one colour each, named underneath. */
@Composable
fun BillSplitBar(bills: List<BillEntity>, modifier: Modifier = Modifier) {
    val split = remember(bills) {
        bills.groupBy { BillProfiles.of(it.billType).type }.mapValues { (_, b) -> b.sumOf { it.amount } }
            .filterValues { it > 0 }.toList().sortedByDescending { it.second }
    }
    if (split.size < 2) return
    val total = split.sumOf { it.second }
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            split.forEach { (type, sum) ->
                Box(Modifier.weight((sum / total).toFloat().coerceAtLeast(0.02f)).fillMaxHeight().background(billAccent(type).copy(0.8f)))
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            split.forEach { (type, sum) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(billAccent(type)))
                    Spacer(Modifier.width(5.dp))
                    Text("${Bills.label(type)} ${billMoney(sum)}", color = TextSubtle, fontSize = 13.sp, maxLines = 1)
                }
            }
        }
    }
}

// ── Coming up ────────────────────────────────────────────────────────────────

/** A bill that has not come yet: a ghost of a row, dashed until it is real. */
@Composable
fun UpcomingBillCard(item: UpcomingBill, today: Long, modifier: Modifier = Modifier, onAdd: () -> Unit) {
    val bill = item.draft
    val accent = billAccent(bill.billType)
    Row(
        modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(0.03f))
            .drawBehind {
                drawRoundRect(
                    accent.copy(0.32f), cornerRadius = CornerRadius(14.dp.toPx()),
                    style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f)))
                )
            }
            .clickable { onAdd() }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BillTypeBubble(bill.billType, 34.dp, dim = true)
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                listOfNotNull(bill.provider, bill.connectionTag()).joinToString(" · "),
                color = TextParchment.copy(0.85f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            val late = bill.dueDate < today
            Text(
                (if (late) "Expected " else "Around ") + businessDateOf(bill.dueDate).format(shortDay) + " · usually ${billMoney(item.usual)}",
                color = TextSubtle, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        BillCaps("ADD", accent, 11)
    }
}

// ── Paying ───────────────────────────────────────────────────────────────────

/** [text] as a QR code, dark on parchment so any phone reads it. */
@Composable
fun QrCode(text: String, size: Dp) {
    val matrix: BitMatrix = remember(text) { qrMatrix(text) }
    Canvas(Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(Color(0xFFF6EFDD))) {
        // Whole pixels per module: a blurred edge is what makes a code hard to scan.
        val cell = kotlin.math.floor(this.size.minDimension / matrix.width)
        val pad = (this.size.minDimension - cell * matrix.width) / 2
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) if (matrix[x, y])
            drawRect(Color(0xFF0B0B10), Offset(pad + x * cell, pad + y * cell), Size(cell, cell))
    }
}

/** One cell per module, with the four-module quiet zone the standard asks for. */
internal fun qrMatrix(text: String): BitMatrix = QRCodeWriter().encode(
    text, BarcodeFormat.QR_CODE, 0, 0,
    mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 4, EncodeHintType.CHARACTER_SET to "UTF-8")
)

/**
 * Paying from a computer: the money moves on the phone. With a UPI ID the bill becomes a
 * QR code that any UPI app fills itself in from; without one, its number is here to copy.
 * AutoPay is set up in the UPI app too, and the bill only remembers that it is on.
 */
@Composable
fun BillPayDialog(bill: BillEntity, today: Long, onMarkPaid: () -> Unit, onAutopay: (String?) -> Unit, onEdit: () -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) { BillPaySheet(bill, today, onMarkPaid, onAutopay, onEdit, onDismiss) }
}

@Composable
fun BillPaySheet(bill: BillEntity, today: Long, onMarkPaid: () -> Unit, onAutopay: (String?) -> Unit, onEdit: () -> Unit, onDismiss: () -> Unit) {
    val accent = billAccent(bill.billType)
    val profile = BillProfiles.of(bill.billType)
    val details = bill.detailMap()
    val link = bill.upiLink()
    val on = bill.isAutopay()
    val company = bill.provider.ifBlank { Bills.label(bill.billType) }
    val refName = profile.refLabel.lowercase().replaceFirstChar { it.uppercase() }
    var autopayTab by remember { mutableStateOf(false) }

    Column(
        Modifier.width(480.dp)
            .courtGlass(RoundedCornerShape(20.dp))
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BillTypeBubble(bill.billType, 42.dp)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(company, color = TextParchment, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(dueInWords(bill.dueDate, today).replaceFirstChar { it.uppercase() }, color = if (bill.isOverdue(today)) ExpenseRed else TextSubtle, fontSize = 14.sp)
            }
            Text(billMoney(bill.amount), style = TextStyle(brush = GoldInscription), fontSize = 24.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BillChip("Pay now", !autopayTab, accent) { autopayTab = false }
            BillChip(if (on) "AutoPay is on" else "AutoPay", autopayTab, accent, Icons.Default.Autorenew) { autopayTab = true }
        }
        Spacer(Modifier.height(16.dp))

        if (!autopayTab) {
            if (link != null) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    QrCode(link, 232.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Scan with any UPI app. The amount is filled in: check the name it shows, then enter your PIN on the phone.",
                        color = TextSubtle, fontSize = 14.sp, lineHeight = 19.sp, textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(14.dp))
                PayCopyLine("UPI ID", details.getValue(BillKeys.UPI_ID))
            } else {
                Text(
                    if (profile.upiAutopay && bill.refNo != null) "Open the UPI app on your phone and pay $company from its Bills section, with this number."
                    else "Add a UPI ID to this bill and it becomes a QR code to scan with your phone.",
                    color = TextSubtle, fontSize = 14.sp, lineHeight = 20.sp
                )
                if (bill.refNo != null) { Spacer(Modifier.height(12.dp)); PayCopyLine(refName, bill.refNo) }
                Spacer(Modifier.height(10.dp))
                CourtTextAction("ADD A UPI ID", accent, onClick = onEdit)
            }
            PayFooter(onDismiss) { CourtPrimaryButton("MARK AS PAID", onClick = onMarkPaid) }
        } else if (on) {
            val where = details[BillKeys.AUTOPAY_APP]
            Text(
                "On" + (where?.let { " in $it" } ?: "") + (details[BillKeys.AUTOPAY_LIMIT]?.toDoubleOrNull()?.let { ", up to ${billMoney(it)}" } ?: "") + ".",
                color = IncomeGreen, fontSize = 17.sp, fontWeight = FontWeight.SemiBold
            )
            bill.autopayWarning()?.let { Spacer(Modifier.height(6.dp)); Text("$it.", color = AmberWarn, fontSize = 14.sp) }
            Spacer(Modifier.height(8.dp))
            Text(
                "This app can't see your payments, so after the due date it asks you whether it went through. Turning it off here doesn't stop the payments: cancel AutoPay ${where?.let { "in $it" } ?: "where you set it up"} too.",
                color = TextSubtle, fontSize = 14.sp, lineHeight = 20.sp
            )
            PayFooter(onDismiss) { CourtTextAction("TURN OFF HERE", ExpenseRed) { onAutopay(null) } }
        } else {
            if (profile.upiAutopay) {
                PayStep(1, "Open the UPI app on your phone and find AutoPay or Bills.")
                PayStep(2, "Pick ${Bills.label(bill.billType)}, then $company, and enter the number below.")
                PayStep(3, "Turn AutoPay on, set the most it may take, and approve it with your UPI PIN.")
                Text(
                    "Some companies start it from their own app or website instead. The request then shows up in your UPI app.",
                    color = TextMuted, fontSize = 13.sp, lineHeight = 18.sp
                )
                if (bill.refNo != null) { Spacer(Modifier.height(12.dp)); PayCopyLine(refName, bill.refNo) }
            } else Text(
                "UPI AutoPay is set up by companies, so it doesn't cover rent to a person. Your bank's app can send the same amount every month as a standing instruction. Set that up there, then turn this on so the bill knows.",
                color = TextSubtle, fontSize = 14.sp, lineHeight = 20.sp
            )
            PayFooter(onDismiss) { CourtPrimaryButton("IT'S ALREADY ON") { onAutopay(if (profile.upiAutopay) "" else "Bank") } }
        }
    }
}

@Composable
private fun PayFooter(onDismiss: () -> Unit, action: @Composable () -> Unit) {
    Spacer(Modifier.height(18.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        CourtTextAction("CLOSE", TextSubtle, onClick = onDismiss)
        Spacer(Modifier.weight(1f))
        action()
    }
}

@Composable
private fun PayStep(n: Int, text: String) {
    Row(Modifier.padding(bottom = 8.dp)) {
        Text("$n", color = MoltenGold, fontSize = 15.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
        Text(text, color = TextParchment, fontSize = 14.sp, lineHeight = 20.sp)
    }
}

@Composable
private fun PayCopyLine(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(11.dp)).background(BillGlass)
            .border(1.dp, GoldTarnished.copy(0.16f), RoundedCornerShape(11.dp))
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = TextSubtle, fontSize = 12.sp)
            Text(value, color = TextParchment, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CopyButton(value, label)
    }
}
