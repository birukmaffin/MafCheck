package com.maffin.receiptcheck.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.maffin.receiptcheck.model.Status

data class HistoryRow(
    val txId: String?, val bank: String, val status: String,
    val amount: Double?, val receiver: String?, val checkedAt: Long
)

/** Every check is logged. A transaction ID that was VERIFIED once is "used": a repeat is a duplicate. */
class ReceiptStore(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "receipts.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE history(id INTEGER PRIMARY KEY AUTOINCREMENT, tx_id TEXT, bank TEXT, status TEXT, amount REAL, receiver TEXT, checked_at INTEGER)")
        db.execSQL("CREATE INDEX idx_tx ON history(tx_id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun verifiedAt(txId: String): Long? =
        readableDatabase.rawQuery(
            "SELECT checked_at FROM history WHERE tx_id=? AND status='VERIFIED' ORDER BY id LIMIT 1",
            arrayOf(txId)
        ).use { if (it.moveToFirst()) it.getLong(0) else null }

    fun add(txId: String?, bank: String, status: Status, amount: Double?, receiver: String?) {
        val cv = ContentValues().apply {
            put("tx_id", txId); put("bank", bank); put("status", status.name)
            put("amount", amount); put("receiver", receiver)
            put("checked_at", System.currentTimeMillis())
        }
        writableDatabase.insert("history", null, cv)
    }

    fun recent(n: Int): List<HistoryRow> =
        readableDatabase.rawQuery(
            "SELECT tx_id, bank, status, amount, receiver, checked_at FROM history ORDER BY id DESC LIMIT $n", null
        ).use { c ->
            val out = mutableListOf<HistoryRow>()
            while (c.moveToNext()) {
                out += HistoryRow(
                    c.getString(0), c.getString(1), c.getString(2),
                    if (c.isNull(3)) null else c.getDouble(3), c.getString(4), c.getLong(5)
                )
            }
            out
        }
}
