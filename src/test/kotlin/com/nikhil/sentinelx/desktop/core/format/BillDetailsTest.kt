package com.nikhil.sentinelx.desktop.core.format

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

private fun assertTrue(message: String, value: Boolean) = kotlin.test.assertTrue(value, message)
private fun assertTrue(value: Boolean) = kotlin.test.assertTrue(value)
private fun assertFalse(value: Boolean) = kotlin.test.assertFalse(value)
private fun assertNull(message: String, value: Any?) = kotlin.test.assertNull(value, message)
private fun assertNull(value: Any?) = kotlin.test.assertNull(value)

/** The per-type bill engine: the JSON column, predictions, insights and the UPI link. Same file on phone and desktop. */
class BillDetailsTest {

    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).toBusinessDate()

    private fun bill(
        type: String, provider: String = "Co", ref: String? = "1", amount: Double = 100.0,
        due: Long = day(2026, 12, 10), paid: Boolean = false, id: Long = 1L, vararg details: Pair<String, String>
    ) = BillEntity(
        id = id, billType = type, provider = provider, refNo = ref, amount = amount, dueDate = due,
        status = if (paid) Bills.PAID else Bills.UNPAID, paidDate = if (paid) due else null,
        timestamp = 1L, details = encodeBillDetails(details.toMap())
    )

    // ── the column ───────────────────────────────────────────────────────────

    @Test
    fun `details round trip, sorted and without blanks`() {
        val raw = encodeBillDetails(mapOf("units" to " 245 ", "meterNo" to "", "load" to "5"))
        assertEquals("""{"load":"5","units":"245"}""", raw)
        assertEquals(mapOf("load" to "5", "units" to "245"), decodeBillDetails(raw))
        assertNull(encodeBillDetails(mapOf("units" to "  ")))
    }

    @Test
    fun `unreadable details are empty, never a crash`() {
        for (raw in listOf(null, "", "not json", "[1,2]", "null", """{"a":{"b":1}}""", """{"a":null}"""))
            assertTrue(raw.toString(), decodeBillDetails(raw).isEmpty())
    }

    @Test
    fun `saving drops another type's fields but keeps a newer app's`() {
        val typed = mapOf("units" to "245", "plan" to "Fiber", "repeat" to "1M", "fromTheFuture" to "x")
        assertEquals(setOf("units", "repeat", "fromTheFuture"), cleanBillDetails(Bills.TYPE_ELECTRICITY, typed).keys)
        assertEquals(setOf("plan", "repeat", "fromTheFuture"), cleanBillDetails(Bills.TYPE_WIFI, typed).keys)
    }

    @Test
    fun `every type has its own fields, and piped gas has no cylinders`() {
        val sets = Bills.TYPES.map { t -> t to BillProfiles.of(t).let { it.refLabel to it.fields.map { f -> f.key } } }
        assertEquals(Bills.TYPES.size, sets.map { it.second }.toSet().size)
        assertTrue(BillProfiles.fields(Bills.TYPE_GAS, emptyMap()).any { it.key == BillKeys.CYLINDERS })
        val piped = BillProfiles.fields(Bills.TYPE_GAS, mapOf(BillKeys.SUPPLY to BillProfiles.PIPED)).map { it.key }
        assertTrue(BillKeys.UNITS in piped && BillKeys.CYLINDERS !in piped)
        assertEquals(Bills.TYPE_OTHER, BillProfiles.of("SOMETHING NEW").type)
    }

    // ── reading a bill ───────────────────────────────────────────────────────

    @Test
    fun `each type sums itself up in its own terms`() {
        assertEquals("245 units · ₹8 a unit", bill(Bills.TYPE_ELECTRICITY, amount = 1960.0, details = arrayOf("units" to "245")).headline())
        assertEquals("Fiber 100 · 100 Mbps", bill(Bills.TYPE_WIFI, details = arrayOf("plan" to "Fiber 100", "speed" to "100")).headline())
        assertEquals("Mum · 98765 · Prepaid", bill(Bills.TYPE_PHONE, ref = "98765", details = arrayOf("who" to "Mum", "line" to "PREPAID")).headline())
        assertEquals("2 cylinders · 77", bill(Bills.TYPE_GAS, ref = "77", details = arrayOf("supply" to "CYLINDER", "cylinders" to "2")).headline())
        assertEquals("Flat 302 · with ₹2,000 maintenance", bill(Bills.TYPE_RENT, details = arrayOf("property" to "Flat 302", "maintenance" to "2000")).headline())
    }

    @Test
    fun `a bill from before details still says something`() {
        for (t in Bills.TYPES) {
            val old = BillEntity(id = 1, billType = t, provider = "X", amount = 5.0, dueDate = day(2026, 1, 1))
            assertTrue(old.headline().isNotBlank())
            assertFalse(old.isAutopay())
        }
    }

    @Test
    fun `change is told in units when both bills have them, else in money`() {
        val a = bill(Bills.TYPE_ELECTRICITY, amount = 1000.0, due = day(2026, 11, 10), details = arrayOf("units" to "200"))
        val b = bill(Bills.TYPE_ELECTRICITY, amount = 1300.0, id = 2, details = arrayOf("units" to "232"))
        assertEquals("32 units more than last time", b.changeFrom(b.previousIn(listOf(a, b))))
        assertEquals("₹300 more than last time", b.copy(details = null).changeFrom(a))
        assertNull(a.changeFrom(a.previousIn(listOf(a, b))))
    }

    // ── what comes next ──────────────────────────────────────────────────────

    @Test
    fun `the next bill keeps what stays and blanks what changes`() {
        val paid = bill(
            Bills.TYPE_ELECTRICITY, amount = 1960.0, due = day(2026, 1, 31), paid = true,
            details = arrayOf("units" to "245", "meterNo" to "M1", "autopay" to "ON", "repeat" to "1M")
        )
        val next = paid.draftNext()
        assertEquals(0L, next.id)
        assertEquals(day(2026, 2, 28), next.dueDate)
        assertEquals(0.0, next.amount, 0.0)
        assertFalse(next.isPaid())
        assertEquals(mapOf("meterNo" to "M1", "autopay" to "ON", "repeat" to "1M"), next.detailMap())
        assertEquals(799.0, bill(Bills.TYPE_WIFI, amount = 799.0).draftNext().amount, 0.0)
    }

    @Test
    fun `upcoming waits for the last bill to be paid and never repeats one already added`() {
        val today = day(2026, 12, 23)
        val dec = bill(Bills.TYPE_WIFI, amount = 799.0, due = day(2026, 12, 10), paid = true, details = arrayOf("repeat" to "1M"))
        assertEquals(day(2027, 1, 10), upcomingBills(listOf(dec), today).single().draft.dueDate)
        assertTrue(upcomingBills(listOf(dec.copy(status = Bills.UNPAID)), today).isEmpty())
        val jan = dec.copy(id = 2, dueDate = day(2027, 1, 10), status = Bills.UNPAID)
        assertTrue(upcomingBills(listOf(dec, jan), today).isEmpty())
        assertTrue(upcomingBills(listOf(dec.copy(details = """{"repeat":"NONE"}""")), today).isEmpty())
        // Closed long ago.
        assertTrue(upcomingBills(listOf(dec.copy(dueDate = day(2026, 6, 10))), today).isEmpty())
        // From before repeats existed: one bill proves nothing, two do.
        val old = dec.copy(details = null)
        assertTrue(upcomingBills(listOf(old), today).isEmpty())
        assertEquals(1, upcomingBills(listOf(old, old.copy(id = 3, dueDate = day(2026, 11, 10))), today).size)
    }

    @Test
    fun `two numbers with one operator are two connections`() {
        val a = bill(Bills.TYPE_PHONE, "Airtel", "9000000001", details = arrayOf("who" to "Me"))
        val b = bill(Bills.TYPE_PHONE, "Airtel", "9000000002", id = 2)
        val known = knownConnections(listOf(a, b, a.copy(id = 3, dueDate = day(2026, 11, 10))), Bills.TYPE_PHONE)
        assertEquals(setOf("Me", "…0002"), known.map { it.connectionTag() }.toSet())
    }

    // ── insights ─────────────────────────────────────────────────────────────

    @Test
    fun `insights speak the type's language and stop at three`() {
        val today = day(2026, 12, 23)
        val power = bill(Bills.TYPE_ELECTRICITY, amount = 1960.0, details = arrayOf("units" to "245"))
        assertEquals(listOf("245 units", "₹8", "₹1,960"), billInsights(Bills.TYPE_ELECTRICITY, listOf(power), today).map { it.value })
        val gas = listOf(day(2026, 12, 1), day(2026, 10, 2), day(2026, 8, 3)).mapIndexed { i, d ->
            bill(Bills.TYPE_GAS, due = d, id = i + 1L, details = arrayOf("supply" to "CYLINDER"))
        }
        assertEquals("60 days", billInsights(Bills.TYPE_GAS, gas, today).first { it.label == "LASTS ABOUT" }.value)
        val rent = bill(Bills.TYPE_RENT, amount = 15000.0, details = arrayOf("agreementEnds" to "02/01/2027"))
        assertEquals("10 days", billInsights(Bills.TYPE_RENT, listOf(rent), today).first { it.label == "AGREEMENT" }.value)
        assertTrue(billInsights(Bills.TYPE_WATER, listOf(rent), today).isEmpty())
        for (t in Bills.TYPES) assertTrue(billInsights(t, listOf(bill(t)), today).size in 1..3)
    }

    @Test
    fun `monthly totals include the empty months`() {
        val totals = monthlyTotals(listOf(bill(Bills.TYPE_WIFI, amount = 799.0)), day(2026, 12, 23), 3)
        assertEquals(listOf(0.0, 0.0, 799.0), totals.map { it.second })
    }

    // ── paying ───────────────────────────────────────────────────────────────

    @Test
    fun `a UPI ID or a scanned link gives the payee, anything else nothing`() {
        assertEquals("ravi.k-1@okaxis", parseUpiPayee(" ravi.k-1@okaxis ")?.id)
        val scanned = parseUpiPayee("upi://pay?pa=ravi@ybl&pn=Ravi%20Kumar&cu=INR")
        assertEquals("ravi@ybl" to "Ravi Kumar", scanned?.id to scanned?.name)
        for (bad in listOf("", "ravi", "ravi@gmail.com", "https://x.in?pa=ravi@ybl", "upi://pay?pn=Ravi", "upi://pay?pa=a@b&am=1&pa=")) 
            assertNull(bad, parseUpiPayee(bad))
    }

    @Test
    fun `the pay link carries this bill and cannot be bent by its text`() {
        val rent = bill(Bills.TYPE_RENT, "Ravi & Sons", amount = 15000.5, details = arrayOf("upiId" to "ravi@ybl"))
        assertEquals("upi://pay?pa=ravi@ybl&pn=Ravi%20%26%20Sons&am=15000.50&cu=INR&tn=Rent%20Dec%202026", rent.upiLink())
        assertNull(rent.copy(amount = 0.0).upiLink())
        assertNull(bill(Bills.TYPE_RENT).upiLink())
        assertNull(bill(Bills.TYPE_RENT, details = arrayOf("upiId" to "ravi@ybl&am=1")).upiLink())
    }

    @Test
    fun `only a clear answer from the UPI app counts`() {
        assertEquals(UpiOutcome.PAID, upiOutcome("txnId=1&responseCode=00&Status=SUCCESS&txnRef="))
        assertEquals(UpiOutcome.FAILED, upiOutcome("status=failure"))
        for (r in listOf(null, "", "txnId=1", "Status=SUBMITTED")) assertEquals(UpiOutcome.UNKNOWN, upiOutcome(r))
    }

    @Test
    fun `autopay warns when it will not pay by itself`() {
        val on = bill(Bills.TYPE_ELECTRICITY, amount = 2400.0, details = arrayOf("autopay" to "ON", "autopayLimit" to "2000"))
        assertTrue(on.autopayWarning()!!.contains("₹2,000"))
        assertNull(on.copy(amount = 1900.0).autopayWarning())
        assertNull(on.copy(status = Bills.PAID).autopayWarning())
        assertTrue(bill(Bills.TYPE_RENT, amount = 18000.0, details = arrayOf("autopay" to "ON")).autopayWarning()!!.contains("PIN"))
        assertNull(bill(Bills.TYPE_RENT, amount = 18000.0).autopayWarning())
    }
}
