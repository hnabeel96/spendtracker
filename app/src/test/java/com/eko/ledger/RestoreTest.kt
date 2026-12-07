package com.eko.ledger

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RestoreTest {
    private fun row(json: String) = Tx.fromSheetJson(JSONObject(json))

    @Test fun parsesSheetRow() {
        val t = row("""{"id":"sms_f84f","ts":1760023200000,"amount":540,"type":"debit","category":"Living + Food + Subscriptions",
            "merchant":"madurai pandiyan","account":"XX962","ref":628217731896,"note":"","mode":"upi","paid_by":"",
            "source":"scan","sms":"ICICI…","synced_at":1760054400000,"subcategory":"Eating Out"}""")!!
        assertEquals("sms_f84f", t.id); assertEquals(1760023200000L, t.ts); assertEquals(540.0, t.amount, 0.001)
        assertEquals("628217731896", t.ref); assertEquals("Eating Out", t.subcategory)
        assertTrue(t.synced); assertFalse(t.dirty)
    }

    @Test fun refAsDoubleKeepsDigits() {
        assertEquals("628217731896", row("""{"id":"a","ts":1,"amount":1,"ref":6.28217731896E11}""")!!.ref)
    }

    @Test fun stringDatesAndAmounts() {
        val t = row("""{"id":"a","ts":"2026-10-09 20:50","amount":"1,178.82"}""")!!
        assertEquals(1178.82, t.amount, 0.001); assertTrue(t.ts > 0)
    }

    @Test fun skipsRowsWithoutId() { assertNull(row("""{"id":"","ts":1}""")) }

    @Test fun mergeSheetWinsUnlessEditedOrDeleted() {
        val scanned = Tx("a", 1, 10.0, "debit")                       // re-scanned after reinstall, no category
        val edited = Tx("b", 2, 20.0, "debit", note = "mine", dirty = true)
        val local = listOf(scanned, edited)
        val sheet = listOf(
            Tx("a", 1, 10.0, "debit", category = "Food", synced = true),
            Tx("b", 2, 20.0, "debit", category = "X", synced = true),
            Tx("c", 3, 30.0, "debit", synced = true),
            Tx("d", 4, 40.0, "debit", synced = true),
        )
        val r = Tx.mergeFromSheet(local, sheet, deleted = setOf("d"))
        val m = r.txs.associateBy { it.id }
        assertEquals("Food", m["a"]!!.category); assertTrue(m["a"]!!.synced)
        assertEquals("mine", m["b"]!!.note)
        assertTrue("c" in m); assertFalse("d" in m)
        assertEquals(1, r.added); assertEquals(1, r.updated)
    }
}
