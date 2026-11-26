package com.maffin.receiptcheck.banks

import com.maffin.receiptcheck.model.ReceiptData
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * BETA: receipt page layout is assumed (label based) from third-party documentation.
 * Receipt = https://transactioninfo.ethiotelecom.et/receipt/{transaction number}
 */
class TelebirrAdapter : BankAdapter {
    override val id = "telebirr"
    override val name = "Telebirr"
    override val beta = true
    override val supportsIdLookup = true

    override fun isOfficialUrl(url: String): Boolean {
        val u = url.toHttpUrlOrNull() ?: return false
        return u.scheme == "https" && u.host == TelebirrParser.HOST
    }

    override suspend fun fetchFromQr(url: String): Fetch = fetch(url)

    override suspend fun fetchById(id: String): Fetch {
        if (!Regex("[A-Z0-9]{8,14}").matches(id)) return Fetch.NotFound("Bad transaction number", false)
        return fetch("https://${TelebirrParser.HOST}/receipt/$id")
    }

    private suspend fun fetch(url: String): Fetch = when (val p = Http.getPage(url) { isOfficialUrl(it) }) {
        is Page.Fail -> p.fetch
        is Page.Text -> TelebirrParser.parseOfficial(p.text)?.let { Fetch.Ok(it) }
            ?: Fetch.NotFound("Could not read the Telebirr receipt page", false)
    }

    override fun parseScreenshot(ocrText: String): ReceiptData? = TelebirrParser.parseScreenshot(ocrText)
    override fun extractId(ocrText: String): String? = TelebirrParser.extractId(ocrText)
}

object TelebirrParser {
    const val HOST = "transactioninfo.ethiotelecom.et"

    fun parseOfficial(t: String): ReceiptData? {
        val idRaw = LabelParser.value(t, "Invoice No.", "Invoice No", "Receipt No.", "Receipt No",
            "Transaction Number", "Transaction No", "Transaction ID")
        val id = idRaw?.uppercase()?.let { Regex("[A-Z0-9]{8,14}").find(it)?.value } ?: return null
        val amount = LabelParser.amount(LabelParser.value(t, "Settled Amount", "Amount")) ?: return null
        val status = LabelParser.value(t, "Transaction Status", "Status")
        return ReceiptData(
            txId = id,
            amount = amount,
            sender = LabelParser.value(t, "Payer Name", "Payer", "Sender Name"),
            receiver = LabelParser.value(t, "Credited Party Name", "Receiver Name", "Beneficiary Name"),
            senderAcct = LabelParser.value(t, "Payer telebirr no.", "Payer telebirr no", "Payer Account", "Payer Phone"),
            receiverAcct = LabelParser.value(t, "Credited party account no.", "Credited party account no",
                "Credited Party Account", "Receiver Account"),
            dateTimeMs = LabelParser.date(LabelParser.value(t, "Payment date", "Payment Date", "Date")),
            statusOk = status == null || Regex("success|complete", RegexOption.IGNORE_CASE).containsMatchIn(status),
            totalAmount = LabelParser.amount(LabelParser.value(t, "Total Paid Amount", "Total Amount"))
        )
    }

    fun extractId(ocr: String): String? {
        val t = ocr.replace(Regex("\\s+"), " ")
        Regex("(?i:transaction|receipt|invoice)\\s*(?i:no\\.?|number|id)?\\s*[:#]?\\s*((?=[A-Z0-9]*\\d)[A-Z0-9]{8,14})\\b")
            .find(t)?.groupValues?.get(1)?.let { return it }
        return Regex("\\b(?=[A-Z0-9]*\\d)(?=[A-Z0-9]*[A-Z])[A-Z0-9]{10}\\b").find(t)?.value
    }

    fun parseScreenshot(ocr: String): ReceiptData? {
        val id = extractId(ocr)
        val amts = LabelParser.amountsIn(ocr)
        if (id == null && amts.isEmpty()) return null
        return ReceiptData(id, amts.firstOrNull(), null, null, null, null, null, amounts = amts)
    }
}
