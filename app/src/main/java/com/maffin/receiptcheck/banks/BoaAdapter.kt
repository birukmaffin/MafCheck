package com.maffin.receiptcheck.banks

import com.maffin.receiptcheck.model.ReceiptData
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * BETA: Bank of Abyssinia slips are assumed to live at https://cs.bankofabyssinia.com/slip/?trx=...
 * (from third-party docs). Layout/labels are guesses until checked against a real slip.
 */
class BoaAdapter : BankAdapter {
    override val id = "boa"
    override val name = "Bank of Abyssinia"
    override val beta = true
    override val supportsIdLookup = true

    override fun isOfficialUrl(url: String): Boolean {
        val u = url.toHttpUrlOrNull() ?: return false
        return u.scheme == "https" && u.host == BoaParser.HOST
    }

    override suspend fun fetchFromQr(url: String): Fetch = fetch(url)

    override suspend fun fetchById(id: String): Fetch {
        if (!Regex("FT[A-Z0-9]{8,}").matches(id)) return Fetch.NotFound("Bad reference", false)
        return fetch("https://${BoaParser.HOST}/slip/?trx=$id")
    }

    private suspend fun fetch(url: String): Fetch = when (val p = Http.getPage(url) { isOfficialUrl(it) }) {
        is Page.Fail -> p.fetch
        is Page.Text -> BoaParser.parseOfficial(p.text)?.let { Fetch.Ok(it) }
            ?: Fetch.NotFound("Could not read the BOA slip", false)
    }

    override fun parseScreenshot(ocrText: String): ReceiptData? = BoaParser.parseScreenshot(ocrText)
    override fun extractId(ocrText: String): String? = BoaParser.extractId(ocrText)
}

object BoaParser {
    const val HOST = "cs.bankofabyssinia.com"

    fun extractId(s: String): String? = Regex("\\bFT[0-9A-Z]{8,}\\b").find(s)?.value

    fun parseOfficial(t: String): ReceiptData? {
        val labelled = LabelParser.value(t, "Transaction Reference", "Reference No", "Reference Number",
            "Reference", "Transaction ID", "FT Reference", "Trx Ref")
        val id = labelled?.let { extractId(it.uppercase()) } ?: extractId(t) ?: return null
        val amount = LabelParser.amount(LabelParser.value(t, "Transaction Amount", "Amount", "Debit Amount",
            "Amount Debited", "Transferred Amount")) ?: return null
        val status = LabelParser.value(t, "Transaction Status", "Status")
        return ReceiptData(
            txId = id,
            amount = amount,
            sender = LabelParser.value(t, "Sender Name", "Debit Account Name", "Payer Name", "Payer", "Ordering Customer", "From"),
            receiver = LabelParser.value(t, "Beneficiary Name", "Credit Account Name", "Receiver Name", "Beneficiary", "To"),
            senderAcct = LabelParser.value(t, "Debit Account", "Sender Account", "From Account", "Payer Account"),
            receiverAcct = LabelParser.value(t, "Credit Account", "Beneficiary Account", "Receiver Account", "To Account"),
            dateTimeMs = LabelParser.date(LabelParser.value(t, "Transaction Date", "Payment Date", "Value Date", "Date")),
            statusOk = status == null || Regex("success|complete", RegexOption.IGNORE_CASE).containsMatchIn(status),
            totalAmount = LabelParser.amount(LabelParser.value(t, "Total Amount", "Total Debited", "Total Amount Debited"))
        )
    }

    fun parseScreenshot(ocr: String): ReceiptData? {
        val id = extractId(ocr)
        val amts = LabelParser.amountsIn(ocr)
        if (id == null && amts.isEmpty()) return null
        return ReceiptData(id, amts.firstOrNull(), null, null, null, null, null, amounts = amts)
    }
}
