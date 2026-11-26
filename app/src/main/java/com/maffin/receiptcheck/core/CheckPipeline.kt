package com.maffin.receiptcheck.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.maffin.receiptcheck.banks.BankRegistry
import com.maffin.receiptcheck.banks.Fetch
import com.maffin.receiptcheck.data.Prefs
import com.maffin.receiptcheck.data.ReceiptStore
import com.maffin.receiptcheck.model.CheckResult
import com.maffin.receiptcheck.model.ReceiptData
import com.maffin.receiptcheck.model.Status
import com.maffin.receiptcheck.verify.Verifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** image -> QR + OCR -> official bank record -> field-by-field comparison -> verdict */
object CheckPipeline {

    suspend fun run(ctx: Context, uri: Uri): CheckResult {
        val app = ctx.applicationContext
        val prefs = Prefs(app)
        val bank = BankRegistry.byId(prefs.bankId)
        val store = ReceiptStore(app)

        val bmp = withContext(Dispatchers.IO) { loadBitmap(app, uri) }
            ?: return CheckResult(Status.ERROR, listOf("Could not open the image."), isReceipt = false)
        val image = InputImage.fromBitmap(bmp, 0)
        val qrs = scanQr(image)
        val ocr = ocrText(image)
        val looksLikeReceipt = qrs.isNotEmpty() ||
            Regex("ETB|Commercial Bank|Telebirr", RegexOption.IGNORE_CASE).containsMatchIn(ocr)
        fun result(s: Status, l: List<String>) = CheckResult(s, l, looksLikeReceipt)

        val qrUrl = qrs.firstOrNull { bank.isOfficialUrl(it) }
        val txId = if (qrUrl == null) bank.extractId(ocr) else null
        var viaId = false
        val fetched: Fetch
        if (qrUrl != null) {
            fetched = bank.fetchFromQr(qrUrl)
        } else if (txId != null && bank.supportsIdLookup) {
            viaId = true
            fetched = bank.fetchById(txId)
        } else if (qrs.isEmpty()) {
            return result(Status.UNVERIFIED, listOf(
                if (bank.supportsIdLookup) "No QR code and no transaction ID found on this image."
                else "No QR code found on this image.",
                "Don't release money until it shows in your own balance/SMS."
            ))
        } else if (qrs.none { it.startsWith("http", ignoreCase = true) }) {
            return result(Status.UNVERIFIED, listOf(
                "The QR code is not a web link, so it can't be checked here.",
                "Check your own balance/SMS."
            ))
        } else {
            store.add(null, bank.name, Status.FAKE, null, null)
            return result(Status.FAKE, listOf(
                "The QR code does not point to the official ${bank.name} site.",
                "QR says: ${qrs.first().take(70)}"
            ))
        }

        val off: ReceiptData = when (val f = fetched) {
            is Fetch.Ok -> f.data
            is Fetch.NetError -> return result(Status.ERROR, listOf(
                "No connection to ${bank.name}: ${f.why}", "Try again with internet."
            ))
            is Fetch.NotFound -> {
                return if (f.definitive) {
                    store.add(null, bank.name, Status.FAKE, null, null)
                    result(Status.FAKE, listOf("${bank.name} has no such receipt (${f.why})."))
                } else {
                    result(Status.UNVERIFIED, listOf(
                        "Couldn't read ${bank.name}'s answer (${f.why}).",
                        "Check your balance manually."
                    ))
                }
            }
        }

        val shot = bank.parseScreenshot(ocr) ?: ReceiptData(null, null, null, null, null, null, null)
        val bad = Verifier.compare(shot, off, prefs.last4(bank.id), bank.beta)

        if (bad.isNotEmpty()) {
            store.add(off.txId, bank.name, Status.MISMATCH, off.amount, off.receiver)
            return result(Status.MISMATCH,
                listOf("Image does not match ${bank.name}'s record:") + bad.map { "• $it" } +
                    listOf("", "Official record:", summary(off)))
        }

        val prev = off.txId?.let { store.verifiedAt(it) }
        if (prev != null) {
            store.add(off.txId, bank.name, Status.DUPLICATE, off.amount, off.receiver)
            return result(Status.DUPLICATE, listOf(
                "This receipt was already accepted on ${fmt(prev)}.",
                "Do not credit it again.", "", summary(off)
            ))
        }

        store.add(off.txId, bank.name, Status.VERIFIED, off.amount, off.receiver)
        val notes = buildList {
            if (viaId) add("Looked up by transaction ID (no QR).")
            if (bank.beta) add("Beta bank: the screenshot is only partly compared. Also check your balance.")
        }
        return result(Status.VERIFIED, listOf("Confirmed by ${bank.name}:", summary(off)) + notes)
    }

    private fun fmt(ms: Long): String =
        SimpleDateFormat("MMM d, yyyy h:mm a", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("Africa/Addis_Ababa") }.format(Date(ms))

    private fun summary(d: ReceiptData): String {
        val amt = d.amount?.let { String.format(Locale.US, "%.2f", it) } ?: "?"
        return "ETB $amt\nFrom: ${d.sender} (…${d.senderAcct?.takeLast(4)})\n" +
            "To: ${d.receiver} (…${d.receiverAcct?.takeLast(4)})\n" +
            "${d.dateTimeMs?.let { fmt(it) } ?: "?"}\nID: ${d.txId}"
    }

    private fun loadBitmap(ctx: Context, uri: Uri): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2600) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }.getOrNull()

    private suspend fun scanQr(image: InputImage): List<String> {
        val client = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        )
        return try {
            client.process(image).await().mapNotNull { it.rawValue }
        } catch (e: Exception) {
            emptyList()
        } finally {
            client.close()
        }
    }

    private suspend fun ocrText(image: InputImage): String {
        val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            rec.process(image).await().text
        } catch (e: Exception) {
            ""
        } finally {
            rec.close()
        }
    }
}
