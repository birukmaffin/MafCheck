package com.maffin.receiptcheck.model

data class ReceiptData(
    val txId: String?,
    val amount: Double?,
    val sender: String?,
    val receiver: String?,
    val senderAcct: String?,
    val receiverAcct: String?,
    val dateTimeMs: Long?,
    val statusOk: Boolean = true,
    val totalAmount: Double? = null,
    val amounts: List<Double> = emptyList()
)

enum class Status(val label: String, val color: Int) {
    VERIFIED("✅ Verified", 0xFF2E7D32.toInt()),
    MISMATCH("⚠️ Mismatch", 0xFFE65100.toInt()),
    DUPLICATE("🔁 Already used", 0xFF6A1B9A.toInt()),
    FAKE("❌ Fake", 0xFFC62828.toInt()),
    UNVERIFIED("❔ Can't verify", 0xFF455A64.toInt()),
    ERROR("📡 Error", 0xFF455A64.toInt())
}

data class CheckResult(
    val status: Status,
    val lines: List<String>,
    val isReceipt: Boolean = true
)
