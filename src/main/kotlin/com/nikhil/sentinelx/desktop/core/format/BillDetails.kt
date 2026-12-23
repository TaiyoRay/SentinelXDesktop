package com.nikhil.sentinelx.desktop.core.format

// Mirrored line for line between the phone (data/BillDetails.kt) and the desktop
// (core/format/BillDetails.kt), in SentinelX and Sentinel Cloud. Only the package differs.

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.TreeMap

/**
 * What each type of bill knows about itself.
 *
 * An electricity bill has units and a meter; a phone bill has a number, a plan and a
 * person; rent has a flat and an agreement that runs out. [BillProfiles] says which
 * fields a type has and what they are called, and both apps draw their editor and
 * list from it, so adding a field here adds it everywhere.
 *
 * The values live in one nullable JSON column, [BillEntity.details]: a flat map of
 * strings. A build that predates it drops the key and still reads the bill.
 */
object BillKeys {
    const val REPEAT = "repeat"
    const val UNITS = "units"
    const val READING = "reading"
    const val METER = "meterNo"
    const val LOAD = "load"
    const val PLAN = "plan"
    const val SPEED = "speed"
    const val MOBILE = "mobile"
    const val LINE = "line"
    const val WHO = "who"
    const val SUPPLY = "supply"
    const val CYLINDERS = "cylinders"
    const val VALID_TILL = "validTill"
    const val PROPERTY = "property"
    const val MAINTENANCE = "maintenance"
    const val AGREEMENT_ENDS = "agreementEnds"
    const val PURPOSE = "purpose"

    const val UPI_ID = "upiId"
    const val AUTOPAY = "autopay"
    const val AUTOPAY_APP = "autopayApp"
    const val AUTOPAY_LIMIT = "autopayLimit"
    const val ON = "ON"

    /** Keys every type may carry, whatever its profile says. */
    val COMMON = setOf(REPEAT, UPI_ID, AUTOPAY, AUTOPAY_APP, AUTOPAY_LIMIT)
}

enum class BillFieldKind { TEXT, NUMBER, PHONE, DATE, CHOICE }

class BillField(
    val key: String,
    val label: String,
    val hint: String = "",
    val kind: BillFieldKind = BillFieldKind.TEXT,
    /** Stored value to shown label, for [BillFieldKind.CHOICE]. The first is assumed when unset. */
    val options: List<Pair<String, String>> = emptyList(),
    /** True when next month's bill has the same value (a meter number); false for a reading. */
    val carries: Boolean = true,
    /** Two of these in a row share a line in the editor. */
    val half: Boolean = true,
    /** Shown only while another field holds this value: cylinders make no sense on piped gas. */
    val onlyWhen: Pair<String, String>? = null
)

class BillProfile(
    val type: String,
    val providerLabel: String,
    val providerHint: String,
    /** Offered as chips until the vault has bills of its own to suggest from. */
    val companies: List<String>,
    val refLabel: String,
    val refHint: String,
    val fields: List<BillField>,
    val defaultRepeat: String,
    /** The amount is the same every time, so the next bill can be filled in with it. */
    val fixedAmount: Boolean,
    /** What [BillKeys.UNITS] counts: "units", "kL". Null when the type has no meter. */
    val unit: String? = null,
    /** UPI AutoPay is a request from a company; a landlord cannot send one. */
    val upiAutopay: Boolean = true
)

object BillRepeat {
    const val ONCE = "NONE"
    const val MONTHLY = "1M"

    val OPTIONS = listOf(
        MONTHLY to "Monthly", "2M" to "2 months", "3M" to "3 months", "6M" to "6 months",
        "12M" to "Yearly", "28D" to "28 days", "56D" to "56 days", "84D" to "84 days", ONCE to "One time"
    )

    fun label(code: String): String = OPTIONS.firstOrNull { it.first == code }?.second ?: "Monthly"

    /** The date one cycle after [from], or null when it does not repeat. */
    fun next(from: LocalDate, code: String): LocalDate? {
        val n = code.dropLast(1).toLongOrNull()?.takeIf { it > 0 } ?: return null
        return when (code.last()) {
            'M' -> from.plusMonths(n)
            'D' -> from.plusDays(n)
            else -> null
        }
    }

    /** How many cycles fit in a year; 0 for a one-time bill. */
    fun perYear(code: String): Double {
        val n = code.dropLast(1).toDoubleOrNull()?.takeIf { it > 0 } ?: return 0.0
        return when (code.last()) { 'M' -> 12 / n; 'D' -> 365 / n; else -> 0.0 }
    }
}

object BillProfiles {
    const val POSTPAID = "POSTPAID"
    const val PREPAID = "PREPAID"
    const val CYLINDER = "CYLINDER"
    const val PIPED = "PIPED"

    private val number = BillFieldKind.NUMBER

    private val all = listOf(
        BillProfile(
            Bills.TYPE_ELECTRICITY, "ELECTRICITY COMPANY", "AVVNL, JVVNL, BSES…",
            listOf("AVVNL", "JVVNL", "JdVVNL", "BSES", "Tata Power", "MSEDCL"),
            "K NO. / CONSUMER NO.", "Printed at the top of the bill",
            listOf(
                BillField(BillKeys.UNITS, "UNITS USED", "kWh", number, carries = false),
                BillField(BillKeys.READING, "METER READING", "This month", number, carries = false),
                BillField(BillKeys.METER, "METER NO.", "Optional"),
                BillField(BillKeys.LOAD, "LOAD (KW)", "Optional", number)
            ),
            BillRepeat.MONTHLY, fixedAmount = false, unit = "units"
        ),
        BillProfile(
            Bills.TYPE_WIFI, "INTERNET COMPANY", "Airtel, JioFiber, BSNL…",
            listOf("Airtel Xstream", "JioFiber", "BSNL Fiber", "ACT", "Excitel"),
            "ACCOUNT / USER ID", "The ID you sign in or recharge with",
            listOf(
                BillField(BillKeys.PLAN, "PLAN", "Fiber 100"),
                BillField(BillKeys.SPEED, "SPEED (MBPS)", "100", number),
                BillField(BillKeys.MOBILE, "REGISTERED MOBILE", "Gets the OTP", BillFieldKind.PHONE),
                BillField(BillKeys.VALID_TILL, "PLAN ENDS", "dd/MM/yyyy", BillFieldKind.DATE, carries = false)
            ),
            BillRepeat.MONTHLY, fixedAmount = true
        ),
        BillProfile(
            Bills.TYPE_PHONE, "OPERATOR", "Airtel, Jio, Vi…",
            listOf("Airtel", "Jio", "Vi", "BSNL"),
            "MOBILE NUMBER", "10 digits",
            listOf(
                BillField(
                    BillKeys.LINE, "CONNECTION", kind = BillFieldKind.CHOICE, half = false,
                    options = listOf(POSTPAID to "Postpaid", PREPAID to "Prepaid")
                ),
                BillField(BillKeys.WHO, "WHOSE NUMBER", "Me, Mum, office…"),
                BillField(BillKeys.PLAN, "PLAN", "1.5 GB a day"),
                BillField(
                    BillKeys.VALID_TILL, "RECHARGE ENDS", "dd/MM/yyyy", BillFieldKind.DATE,
                    carries = false, half = false, onlyWhen = BillKeys.LINE to PREPAID
                )
            ),
            BillRepeat.MONTHLY, fixedAmount = true
        ),
        BillProfile(
            Bills.TYPE_GAS, "GAS COMPANY", "Indane, HP Gas, IGL…",
            listOf("Indane", "HP Gas", "Bharat Gas", "IGL", "Adani Gas"),
            "LPG ID / CUSTOMER NO.", "On the gas book or the bill",
            listOf(
                BillField(
                    BillKeys.SUPPLY, "SUPPLY", kind = BillFieldKind.CHOICE, half = false,
                    options = listOf(CYLINDER to "Cylinder", PIPED to "Piped gas")
                ),
                BillField(BillKeys.CYLINDERS, "CYLINDERS", "1", number, onlyWhen = BillKeys.SUPPLY to CYLINDER),
                BillField(BillKeys.MOBILE, "BOOKING MOBILE", "Books the refill", BillFieldKind.PHONE, onlyWhen = BillKeys.SUPPLY to CYLINDER),
                BillField(BillKeys.UNITS, "GAS USED (SCM)", "From the bill", number, carries = false, onlyWhen = BillKeys.SUPPLY to PIPED),
                BillField(BillKeys.METER, "METER NO.", "Optional", onlyWhen = BillKeys.SUPPLY to PIPED)
            ),
            BillRepeat.MONTHLY, fixedAmount = false, unit = "SCM"
        ),
        BillProfile(
            Bills.TYPE_WATER, "WATER BOARD", "PHED, Jal Board…",
            listOf("PHED", "Jal Board", "Municipal Corporation"),
            "CONNECTION NO.", "Printed on the bill",
            listOf(
                BillField(BillKeys.UNITS, "WATER USED (KL)", "From the bill", number, carries = false),
                BillField(BillKeys.READING, "METER READING", "This time", number, carries = false),
                BillField(BillKeys.METER, "METER NO.", "Optional", half = false)
            ),
            "2M", fixedAmount = false, unit = "kL"
        ),
        BillProfile(
            Bills.TYPE_RENT, "LANDLORD", "Who the rent goes to", emptyList(),
            "LANDLORD'S PHONE", "Optional",
            listOf(
                BillField(BillKeys.PROPERTY, "FLAT / SHOP", "Flat 302, the godown…", half = false),
                BillField(BillKeys.MAINTENANCE, "MAINTENANCE (₹)", "If it's in the rent", number),
                BillField(BillKeys.AGREEMENT_ENDS, "AGREEMENT ENDS", "dd/MM/yyyy", BillFieldKind.DATE)
            ),
            BillRepeat.MONTHLY, fixedAmount = true, upiAutopay = false
        ),
        BillProfile(
            Bills.TYPE_TV, "TV COMPANY", "Tata Play, Dish TV…",
            listOf("Tata Play", "Airtel Digital TV", "Dish TV", "d2h", "Sun Direct"),
            "SUBSCRIBER ID", "On the set-top box or in the app",
            listOf(
                BillField(BillKeys.PLAN, "PACK", "Hindi HD Family"),
                BillField(BillKeys.MOBILE, "REGISTERED MOBILE", "Optional", BillFieldKind.PHONE),
                BillField(BillKeys.VALID_TILL, "RECHARGE ENDS", "dd/MM/yyyy", BillFieldKind.DATE, carries = false, half = false)
            ),
            BillRepeat.MONTHLY, fixedAmount = true
        ),
        BillProfile(
            Bills.TYPE_OTHER, "WHO IT GOES TO", "School, society, gym…", emptyList(),
            "REFERENCE NO.", "Optional",
            listOf(BillField(BillKeys.PURPOSE, "WHAT IT'S FOR", "Fees, membership, repair…", half = false)),
            BillRepeat.ONCE, fixedAmount = false
        )
    )

    /** The type's profile; free text and types from a newer app read as OTHER. */
    fun of(type: String): BillProfile = all.firstOrNull { it.type.equals(type, true) } ?: all.last()

    /** Every key some profile owns, so a key nobody here knows can be told apart and kept. */
    val KNOWN_KEYS: Set<String> = all.flatMap { p -> p.fields.map { it.key } }.toSet() + BillKeys.COMMON

    /** The fields to show given what is filled in so far. */
    fun fields(type: String, values: Map<String, String>): List<BillField> {
        val fields = of(type).fields
        return fields.filter { f ->
            val (key, wanted) = f.onlyWhen ?: return@filter true
            val assumed = fields.firstOrNull { it.key == key }?.options?.firstOrNull()?.first
            (values[key]?.ifBlank { null } ?: assumed) == wanted
        }
    }
}

// ── The JSON column ──────────────────────────────────────────────────────────

/** Decodes [BillEntity.details]. Never throws: anything unreadable is an empty map. */
fun decodeBillDetails(raw: String?): Map<String, String> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
        JsonParser.parseString(raw).asJsonObject.entrySet()
            .filter { it.value.isJsonPrimitive }
            .associate { it.key to it.value.asString }
            .filterValues { it.isNotBlank() }
    }.getOrDefault(emptyMap())
}

/** Sorted and without blanks, so the same details are the same string on every device. */
fun encodeBillDetails(values: Map<String, String>): String? {
    val kept = TreeMap(values.mapValues { it.value.trim() }.filterValues { it.isNotEmpty() })
    if (kept.isEmpty()) return null
    return JsonObject().apply { kept.forEach { (k, v) -> addProperty(k, v) } }.toString()
}

/**
 * What to save for [type]: its own visible fields and the common ones. Values typed
 * under another type are dropped; keys this build has never heard of are kept, because
 * a newer app wrote them.
 */
fun cleanBillDetails(type: String, values: Map<String, String>): Map<String, String> {
    val mine = BillProfiles.fields(type, values).map { it.key }.toSet() + BillKeys.COMMON
    return values.filterKeys { it in mine || it !in BillProfiles.KNOWN_KEYS }
}

fun BillEntity.detailMap(): Map<String, String> = decodeBillDetails(details)

fun BillEntity.withDetails(values: Map<String, String>): BillEntity =
    copy(details = encodeBillDetails(cleanBillDetails(billType, values)))

private fun Map<String, String>.num(key: String): Double? =
    get(key)?.replace(",", "")?.trim()?.toDoubleOrNull()?.takeIf { it > 0 }

private val typedDate = DateTimeFormatter.ofPattern("d/M/uuuu")
private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val monthYear = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)

/** A dd/MM/yyyy detail as a date, or null while it is half typed. */
fun billDate(text: String?): LocalDate? =
    text?.trim()?.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it, typedDate) }.getOrNull() }

/** ₹1,240 — no paise unless there are some below ₹100, where they matter (₹7.64 a unit). */
fun billMoney(amount: Double): String =
    if (amount < 100 && amount != Math.floor(amount)) "₹" + String.format(Locale.ENGLISH, "%.2f", amount)
    else "₹" + String.format(Locale.ENGLISH, "%,.0f", amount)

private fun plain(n: Double): String =
    if (n == Math.floor(n)) String.format(Locale.ENGLISH, "%,.0f", n) else String.format(Locale.ENGLISH, "%,.1f", n)

// ── Reading a bill ───────────────────────────────────────────────────────────

fun BillEntity.repeatCode(): String =
    detailMap()[BillKeys.REPEAT] ?: BillProfiles.of(billType).defaultRepeat

fun BillEntity.isAutopay(): Boolean = detailMap()[BillKeys.AUTOPAY] == BillKeys.ON

/** Rupees per unit, for a metered bill with its units filled in. */
fun BillEntity.unitRate(): Double? {
    if (BillProfiles.of(billType).unit == null) return null
    return detailMap().num(BillKeys.UNITS)?.let { amount / it }
}

/** "₹7.81 a unit", "₹22.89 a kL". */
fun BillEntity.rateInWords(): String? =
    unitRate()?.let { "${billMoney(it)} a ${BillProfiles.of(billType).unit?.removeSuffix("s")}" }

/** The one line that sums this bill up, in its own type's terms. Never blank. */
fun BillEntity.headline(): String {
    val d = detailMap()
    val units = d.num(BillKeys.UNITS)
    val parts: List<String?> = when (billType.uppercase()) {
        Bills.TYPE_ELECTRICITY, Bills.TYPE_WATER -> listOf(
            units?.let { "${plain(it)} ${BillProfiles.of(billType).unit}" },
            rateInWords(),
            refNo.takeIf { units == null }
        )
        Bills.TYPE_WIFI -> listOf(d[BillKeys.PLAN], d[BillKeys.SPEED]?.let { "$it Mbps" }, refNo.takeIf { d[BillKeys.PLAN] == null })
        Bills.TYPE_PHONE -> listOf(
            d[BillKeys.WHO], refNo,
            when (d[BillKeys.LINE]) { BillProfiles.PREPAID -> "Prepaid"; BillProfiles.POSTPAID -> "Postpaid"; else -> null }
        )
        Bills.TYPE_GAS -> when (d[BillKeys.SUPPLY]) {
            BillProfiles.PIPED -> listOf("Piped", units?.let { "${plain(it)} SCM" }, refNo.takeIf { units == null })
            BillProfiles.CYLINDER -> {
                val n = d.num(BillKeys.CYLINDERS) ?: 1.0
                listOf("${plain(n)} cylinder" + if (n > 1) "s" else "", refNo)
            }
            else -> listOf(refNo)
        }
        Bills.TYPE_RENT -> listOf(
            d[BillKeys.PROPERTY],
            d.num(BillKeys.MAINTENANCE)?.let { "with ${billMoney(it)} maintenance" },
            refNo.takeIf { d[BillKeys.PROPERTY] == null }
        )
        Bills.TYPE_TV -> listOf(d[BillKeys.PLAN], refNo)
        else -> listOf(d[BillKeys.PURPOSE], refNo)
    }
    val line = parts.filterNot { it.isNullOrBlank() }.joinToString(" · ")
    return line.ifBlank { Bills.label(billType) }
}

/** "due tomorrow", "3 days late": how far off a due date is, in words while it is near. */
fun dueInWords(due: Long, today: Long = todayBusinessDate()): String {
    val days = ChronoUnit.DAYS.between(businessDateOf(today), businessDateOf(due))
    return when {
        days == 0L -> "due today"
        days == 1L -> "due tomorrow"
        days in 2L..7L -> "due in $days days"
        days == -1L -> "1 day late"
        days < 0 -> "${-days} days late"
        else -> "due " + businessDateOf(due).format(shortDate)
    }
}

// ── A connection: the same meter, line or flat, month after month ────────────

private fun norm(s: String?) = s.orEmpty().trim().lowercase()

/** Same type, company and number: the previous and next bills of one connection. */
fun BillEntity.connection(): String = "${norm(billType)}|${norm(provider)}|${norm(refNo)}"

/** The bill before this one on the same connection. */
fun BillEntity.previousIn(all: List<BillEntity>): BillEntity? =
    all.filter { it.id != id && it.connection() == connection() && it.dueDate < dueDate }.maxByOrNull { it.dueDate }

/** "32 units more than last time", or the money when there is no meter. Null when there is nothing to compare. */
fun BillEntity.changeFrom(previous: BillEntity?): String? {
    previous ?: return null
    val unit = BillProfiles.of(billType).unit
    val now = detailMap().num(BillKeys.UNITS)
    val then = previous.detailMap().num(BillKeys.UNITS)
    if (unit != null && now != null && then != null) {
        val diff = now - then
        return if (diff == 0.0) "Same $unit as last time"
        else "${plain(Math.abs(diff))} $unit ${if (diff > 0) "more" else "less"} than last time"
    }
    if (amount <= 0 || previous.amount <= 0) return null
    val diff = amount - previous.amount
    return if (Math.abs(diff) < 1) "Same as last time"
    else "${billMoney(Math.abs(diff))} ${if (diff > 0) "more" else "less"} than last time"
}

/** The latest bill of every connection of [type], newest first: what the editor offers to repeat. */
fun knownConnections(all: List<BillEntity>, type: String): List<BillEntity> =
    all.filter { it.billType.equals(type, true) && it.provider.isNotBlank() }
        .groupBy { it.connection() }.values.map { g -> g.maxBy { it.dueDate } }
        .sortedByDescending { it.dueDate }

/** What tells two connections with one company apart: whose it is, else the last digits. */
fun BillEntity.connectionTag(): String? {
    val d = detailMap()
    return d[BillKeys.WHO] ?: d[BillKeys.PROPERTY] ?: refNo?.trim()?.takeIf { it.isNotEmpty() }?.let { "…" + it.takeLast(4) }
}

/**
 * The next bill on this connection, not yet saved: everything that stays the same is
 * filled in, everything that changes (units, reading, a metered amount) is blank.
 */
fun BillEntity.draftNext(): BillEntity {
    val profile = BillProfiles.of(billType)
    val changing = profile.fields.filterNot { it.carries }.map { it.key }.toSet()
    val due = businessDateOf(dueDate)
    val kept = detailMap() - changing
    // Built, not copied: in Sentinel Cloud a copy would carry this bill's sync id along.
    return BillEntity(
        billType = billType, provider = provider, refNo = refNo,
        amount = if (profile.fixedAmount) amount else 0.0,
        dueDate = (BillRepeat.next(due, repeatCode()) ?: due.plusMonths(1)).toBusinessDate(),
        details = encodeBillDetails(kept + (BillKeys.REPEAT to repeatCode()))
    )
}

/** A bill that should be on its way: [draft] is ready to open, [usual] is what it tends to cost. */
class UpcomingBill(val draft: BillEntity, val usual: Double)

/**
 * Bills to expect in the next month: each connection's latest bill is paid, it repeats,
 * and the next one has not been added. A bill saved before repeats existed only counts
 * once there are two of it. Nothing is written until the user opens one and saves it.
 */
fun upcomingBills(all: List<BillEntity>, today: Long = todayBusinessDate()): List<UpcomingBill> {
    val now = businessDateOf(today)
    return all.filter { it.provider.isNotBlank() }.groupBy { it.connection() }.values.mapNotNull { bills ->
        val last = bills.maxBy { it.dueDate }
        val known = last.detailMap()[BillKeys.REPEAT] != null || bills.size >= 2
        if (!known || !last.isPaid() || last.repeatCode() == BillRepeat.ONCE) return@mapNotNull null
        val draft = last.draftNext()
        val away = ChronoUnit.DAYS.between(now, businessDateOf(draft.dueDate))
        if (away !in -45L..31L) return@mapNotNull null   // long past: the connection was closed
        val recent = bills.sortedByDescending { it.dueDate }.take(6)
        UpcomingBill(draft, recent.sumOf { it.amount } / recent.size)
    }.sortedBy { it.draft.dueDate }
}

// ── A type at a glance ───────────────────────────────────────────────────────

class BillStat(val label: String, val value: String)

/** What the last [months] months cost, oldest first, empty months included. */
fun monthlyTotals(bills: List<BillEntity>, today: Long = todayBusinessDate(), months: Int = 8): List<Pair<YearMonth, Double>> {
    val sums = bills.groupBy { YearMonth.from(businessDateOf(it.dueDate)) }.mapValues { (_, b) -> b.sumOf { it.amount } }
    val newest = maxOf(YearMonth.from(businessDateOf(today)), sums.keys.maxOrNull() ?: YearMonth.from(businessDateOf(today)))
    return (months - 1 downTo 0).map { newest.minusMonths(it.toLong()) }.map { it to (sums[it] ?: 0.0) }
}

/** Up to three figures worth knowing about [type], from bills of that type only. */
fun billInsights(type: String, all: List<BillEntity>, today: Long = todayBusinessDate()): List<BillStat> {
    val bills = all.filter { it.billType.equals(type, true) }.sortedByDescending { it.dueDate }
    if (bills.isEmpty()) return emptyList()
    val now = businessDateOf(today)
    val latest = knownConnections(all, type)
    val last = bills.first()
    val year = bills.filter { businessDateOf(it.dueDate).year == now.year }.sumOf { it.amount }
    fun usual() = bills.take(6).let { b -> b.sumOf { it.amount } / b.size }
    fun yearly() = latest.sumOf { it.amount * BillRepeat.perYear(it.repeatCode()) }
    fun next(key: String) = latest.mapNotNull { billDate(it.detailMap()[key]) }.filter { !it.isBefore(now) }.minOrNull()
    fun ends(date: LocalDate): String {
        val days = ChronoUnit.DAYS.between(now, date)
        return if (days <= 60) (if (days == 0L) "today" else "$days days") else date.format(monthYear)
    }
    val yearStat = BillStat("IN ${now.year}", billMoney(year)).takeIf { year > 0 }
    val stats: List<BillStat?> = when (type.uppercase()) {
        Bills.TYPE_ELECTRICITY, Bills.TYPE_WATER -> {
            val metered = bills.firstOrNull { it.unitRate() != null }
            listOf(
                metered?.let { BillStat("LAST USED", "${plain(it.detailMap().num(BillKeys.UNITS)!!)} ${BillProfiles.of(type).unit}") },
                metered?.unitRate()?.let { BillStat("PER UNIT", billMoney(it)) },
                BillStat("USUAL BILL", billMoney(usual())), yearStat
            )
        }
        Bills.TYPE_GAS -> {
            val refills = bills.filter { it.detailMap()[BillKeys.SUPPLY] == BillProfiles.CYLINDER }
            val gaps = refills.zipWithNext { a, b -> ChronoUnit.DAYS.between(businessDateOf(b.dueDate), businessDateOf(a.dueDate)) }.filter { it > 0 }
            listOf(
                refills.firstOrNull()?.let { BillStat("LAST REFILL", businessDateOf(it.dueDate).format(shortDate)) },
                gaps.takeIf { it.isNotEmpty() }?.let { BillStat("LASTS ABOUT", "${Math.round(it.average())} days") },
                last.unitRate()?.let { BillStat("PER SCM", billMoney(it)) },
                BillStat("USUAL BILL", billMoney(usual())), yearStat
            )
        }
        Bills.TYPE_WIFI, Bills.TYPE_TV -> listOf(
            last.detailMap()[BillKeys.SPEED]?.let { BillStat("SPEED", "$it Mbps") },
            next(BillKeys.VALID_TILL)?.let { BillStat("PLAN ENDS", ends(it)) },
            yearly().takeIf { it > 0 }?.let { BillStat("COSTS A YEAR", billMoney(it)) }, yearStat
        )
        Bills.TYPE_PHONE -> listOf(
            BillStat("NUMBERS", "${latest.size}"),
            next(BillKeys.VALID_TILL)?.let { BillStat("RECHARGE ENDS", ends(it)) },
            yearly().takeIf { it > 0 }?.let { BillStat("COSTS A MONTH", billMoney(it / 12)) }, yearStat
        )
        Bills.TYPE_RENT -> listOf(
            BillStat("RENT", billMoney(latest.sumOf { it.amount })),
            next(BillKeys.AGREEMENT_ENDS)?.let { BillStat("AGREEMENT", ends(it)) }, yearStat
        )
        else -> listOf(BillStat("BILLS", "${bills.size}"), BillStat("LAST", billMoney(last.amount)), yearStat)
    }
    return stats.filterNotNull().take(3)
}

// ── Paying ───────────────────────────────────────────────────────────────────
//
// SentinelX never moves money and never goes online to do it. It hands the UPI app a
// link with the payee and amount filled in, and the user approves it there with their
// PIN. AutoPay is set up in the UPI app too; the bill only remembers that it is on.

/** Who to pay: from a typed `name@bank`, or a whole `upi://pay?…` link off a QR code. */
class UpiPayee(val id: String, val name: String?)

private val upiId = Regex("[A-Za-z0-9._-]{2,256}@[A-Za-z][A-Za-z0-9]{1,63}")

fun parseUpiPayee(text: String): UpiPayee? {
    val t = text.trim()
    if (upiId.matches(t)) return UpiPayee(t, null)
    if (!t.startsWith("upi://", true)) return null
    val query = t.substringAfter('?', "").split('&').mapNotNull {
        val (k, v) = it.split('=', limit = 2).takeIf { p -> p.size == 2 } ?: return@mapNotNull null
        k.lowercase() to runCatching { URLDecoder.decode(v, "UTF-8") }.getOrDefault(v)
    }.toMap()
    val id = query["pa"]?.trim()?.takeIf { upiId.matches(it) } ?: return null
    return UpiPayee(id, query["pn"]?.trim()?.ifEmpty { null })
}

/** The link that opens a UPI app with this bill filled in; null without a UPI ID or an amount. */
fun BillEntity.upiLink(): String? {
    val payee = detailMap()[BillKeys.UPI_ID]?.let(::parseUpiPayee) ?: return null
    if (amount <= 0) return null
    fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    val name = provider.trim().ifEmpty { payee.name ?: payee.id }
    val note = "${Bills.label(billType).replace(" / ", " ")} ${businessDateOf(dueDate).format(monthYear)}"
    return "upi://pay?pa=${payee.id}&pn=${enc(name)}&am=${String.format(Locale.ENGLISH, "%.2f", amount)}&cu=INR&tn=${enc(note)}"
}

enum class UpiOutcome { PAID, FAILED, UNKNOWN }

/**
 * What a UPI app says when it closes: `txnId=…&Status=SUCCESS&…`. Apps differ and some
 * say nothing, so this only words the question the user is asked; it never marks a bill paid.
 */
fun upiOutcome(response: String?): UpiOutcome {
    val status = response?.split('&')?.firstOrNull { it.startsWith("status=", true) }?.substringAfter('=')?.trim()?.uppercase()
    return when (status) {
        "SUCCESS" -> UpiOutcome.PAID
        "FAILURE", "FAILED" -> UpiOutcome.FAILED
        else -> UpiOutcome.UNKNOWN
    }
}

/** Above this, Google Pay asks for the PIN on every AutoPay debit instead of paying by itself. */
const val AUTOPAY_NO_PIN_LIMIT = 15_000.0

/** Where AutoPay can live. Names only: stored as typed, shown as is. */
val AUTOPAY_APPS = listOf("Google Pay", "PhonePe", "Paytm", "BHIM", "Card", "Bank", "Company's app")

/** Why AutoPay may not pay this one by itself, or null when nothing stands in its way. */
fun BillEntity.autopayWarning(): String? {
    if (!isAutopay() || isPaid()) return null
    val limit = detailMap().num(BillKeys.AUTOPAY_LIMIT)
    return when {
        limit != null && amount > limit -> "Over your ${billMoney(limit)} autopay limit, so pay this one yourself"
        amount > AUTOPAY_NO_PIN_LIMIT -> "Over ${billMoney(AUTOPAY_NO_PIN_LIMIT)}, so your UPI app will ask for your PIN"
        else -> null
    }
}
