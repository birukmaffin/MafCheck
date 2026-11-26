package com.maffin.receiptcheck.banks

import com.maffin.receiptcheck.model.ReceiptData
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Pure parsing logic (no Android classes) so it can be unit tested. */
object CbeParser {
    const val HOST = "mbreciept.cbe.com.et" // CBE's own spelling

    fun parseDate(raw: String): Long? = runCatching {
        val s = raw.replace(",", " ").replace(Regex("\\s+"), " ").trim()
        SimpleDateFormat("MMM d yyyy h:mm a", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Africa/Addis_Ababa")
            isLenient = false
        }.parse(s)!!.time
    }.getOrNull()

    /** Text of CBE's official PDF/page. */
    fun parseOfficial(t: String): ReceiptData? {
        fun f(re: String) = Regex(re, RegexOption.IGNORE_CASE).find(t)?.groupValues?.get(1)?.trim()
        val ref = f("Reference No\\.?\\s*\\(VAT Invoice No\\)\\s*:\\s*([A-Z0-9]+)") ?: return null
        val accts = Regex("Account:\\s*([0-9*]+)").findAll(t).map { it.groupValues[1] }.toList()
        return ReceiptData(
            txId = ref,
            amount = f("Transferred Amount:\\s*([\\d,]+\\.?\\d*)")?.replace(",", "")?.toDoubleOrNull(),
            sender = f("Payer:\\s*([^\\n]+)"),
            receiver = f("Receiver:\\s*([^\\n]+)"),
            senderAcct = accts.getOrNull(0),
            receiverAcct = accts.getOrNull(1),
            dateTimeMs = f("Payment Date\\s*&\\s*Time:\\s*([^\\n]+)")?.let { parseDate(it) },
            statusOk = Regex("Status:\\s*COMPLETED", RegexOption.IGNORE_CASE).containsMatchIn(t)
        )
    }

    /** OCR text of the customer's in-app "Thank you / Success" screenshot. */
    fun parseScreenshot(ocr: String): ReceiptData? {
        val t = ocr.replace(Regex("\\s+"), " ")
        val tx = Regex("\\bFT[0-9A-Z]{8,}\\b").find(t)?.value
        val amt = Regex("ETB\\s?([\\d,]+\\.\\d{2}) has been debited", RegexOption.IGNORE_CASE)
            .find(t)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()
        val m = Regex(
            "debited from (.+?) ETB\\s*[-–]\\s*(\\d{4}) for (.+?) ETB\\s*[-–]\\s*(\\d{4}) on (.+?) with transaction ID:?\\s*([A-Z0-9]{8,})",
            RegexOption.IGNORE_CASE
        ).find(t)
        if (m == null) {
            return if (tx != null || amt != null) ReceiptData(tx, amt, null, null, null, null, null) else null
        }
        val g = m.groupValues
        return ReceiptData(
            txId = g[6].uppercase(),
            amount = amt,
            sender = g[1].trim(),
            receiver = g[3].trim(),
            senderAcct = g[2],
            receiverAcct = g[4],
            dateTimeMs = parseDate(g[5])
        )
    }
}
