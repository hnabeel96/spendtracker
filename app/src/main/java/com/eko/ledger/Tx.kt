package com.eko.ledger

import org.json.JSONObject

/** One money movement. Field names match the Sheet's column headers. */
data class Tx(
    val id: String,
    val ts: Long,
    val amount: Double,
    val type: String,            // "debit" | "credit"
    val category: String = "",
    val subcategory: String = "",
    val merchant: String = "",
    val account: String = "",
    val ref: String = "",
    val note: String = "",
    val mode: String = "",
    val paidBy: String = "",
    val source: String = "sms",  // sms | scan | manual
    val sms: String = "",
    val synced: Boolean = false,
    val dirty: Boolean = false,  // edited after it was synced → send as an update
) {
    val isDebit get() = type == "debit"

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("ts", ts).put("amount", amount).put("type", type)
        .put("category", category).put("subcategory", subcategory).put("merchant", merchant).put("account", account)
        .put("ref", ref).put("note", note).put("mode", mode).put("paid_by", paidBy)
        .put("source", source).put("sms", sms).put("synced", synced).put("dirty", dirty)

    /** Payload for the Sheet (no local-only flags). */
    fun toSheetJson(): JSONObject = toJson().apply {
        remove("synced"); remove("dirty")
        if (dirty) put("op", "update")
    }

    companion object {
        /** Tolerant: every field optional with a default, so older saved data always loads. */
        fun fromJson(o: JSONObject) = Tx(
            id = o.optString("id"),
            ts = o.optLong("ts", System.currentTimeMillis()),
            amount = o.optDouble("amount", 0.0),
            type = o.optString("type", "debit"),
            category = o.optString("category"),
            subcategory = o.optString("subcategory"),
            merchant = o.optString("merchant"),
            account = o.optString("account"),
            ref = o.optString("ref"),
            note = o.optString("note"),
            mode = o.optString("mode"),
            paidBy = o.optString("paid_by"),
            source = o.optString("source", "sms"),
            sms = o.optString("sms"),
            synced = o.optBoolean("synced", false),
            dirty = o.optBoolean("dirty", false),
        )

        /**
         * A row from the Sheet's `list` action. Dates arrive as epoch millis; numbers-only
         * cells (ref, amount) may arrive as JSON numbers. Returns null for rows without an id.
         */
        fun fromSheetJson(o: JSONObject): Tx? {
            val id = text(o, "id")
            if (id.isEmpty()) return null
            return Tx(
                id = id,
                ts = sheetTime(o.opt("ts")) ?: return null,
                amount = sheetAmount(o.opt("amount")),
                type = text(o, "type").lowercase().ifEmpty { "debit" },
                category = text(o, "category"),
                subcategory = text(o, "subcategory"),
                merchant = text(o, "merchant"),
                account = text(o, "account"),
                ref = text(o, "ref"),
                note = text(o, "note"),
                mode = text(o, "mode"),
                paidBy = text(o, "paid_by"),
                source = text(o, "source").ifEmpty { "sms" },
                sms = text(o, "sms"),
                synced = true,
                dirty = false,
            )
        }

        private fun text(o: JSONObject, k: String): String = when (val v = o.opt(k)) {
            null, JSONObject.NULL -> ""
            is Double -> if (v == Math.floor(v) && !v.isInfinite() && Math.abs(v) < 1e15) v.toLong().toString() else v.toString()
            is Number -> v.toString()
            else -> v.toString().trim()
        }

        private fun sheetAmount(v: Any?): Double = when (v) {
            is Number -> v.toDouble()
            is String -> v.replace(",", "").replace("₹", "").trim().toDoubleOrNull() ?: 0.0
            else -> 0.0
        }

        private fun sheetTime(v: Any?): Long? = when (v) {
            is Number -> v.toLong().takeIf { it > 0 }
            is String -> v.trim().toLongOrNull() ?: listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd'T'HH:mm:ss.SSSX", "yyyy-MM-dd").firstNotNullOfOrNull { f ->
                try { java.text.SimpleDateFormat(f, java.util.Locale.US).apply { isLenient = false }.parse(v.trim())?.time } catch (_: Exception) { null }
            }
            else -> null
        }

        /**
         * Merge Sheet rows into what's on the phone. The Sheet wins for any entry the phone
         * hasn't edited since its last sync (so re-scanned SMS get their categories back);
         * local edits waiting to sync, and entries deleted on the phone, are left alone.
         */
        fun mergeFromSheet(local: List<Tx>, sheet: List<Tx>, deleted: Set<String>): MergeResult {
            val byId = LinkedHashMap<String, Tx>().apply { local.forEach { put(it.id, it) } }
            var added = 0; var updated = 0
            sheet.forEach { s ->
                if (s.id in deleted) return@forEach
                val cur = byId[s.id]
                when {
                    cur == null -> { byId[s.id] = s; added++ }
                    cur.dirty -> {}
                    cur != s -> { byId[s.id] = s; updated++ }
                }
            }
            return MergeResult(byId.values.toList(), added, updated)
        }
    }
}

data class MergeResult(val txs: List<Tx>, val added: Int, val updated: Int)
