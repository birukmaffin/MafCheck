package com.maffin.receiptcheck.banks

import com.maffin.receiptcheck.model.ReceiptData

sealed class Fetch {
    data class Ok(val data: ReceiptData) : Fetch()
    /** definitive = the bank itself says this receipt does not exist */
    data class NotFound(val why: String, val definitive: Boolean) : Fetch()
    data class NetError(val why: String) : Fetch()
}

interface BankAdapter {
    val id: String
    val name: String
    /** beta = format guessed from third-party docs, not yet confirmed on real receipts */
    val beta: Boolean get() = false
    /** true if the bank's receipt page can be fetched from a transaction ID alone (no QR) */
    val supportsIdLookup: Boolean get() = false
    fun isOfficialUrl(url: String): Boolean
    suspend fun fetchFromQr(url: String): Fetch
    fun parseScreenshot(ocrText: String): ReceiptData?
    suspend fun fetchById(id: String): Fetch = Fetch.NotFound("ID lookup not supported", false)
    fun extractId(ocrText: String): String? = null
}

object BankRegistry {
    // Add new banks here (Telebirr, Awash, ...) by writing one more BankAdapter.
    val all: List<BankAdapter> = listOf(CbeAdapter(), TelebirrAdapter(), BoaAdapter())
    fun byId(id: String): BankAdapter = all.firstOrNull { it.id == id } ?: all.first()
}
