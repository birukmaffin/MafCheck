package com.maffin.receiptcheck.banks

import android.text.Html
import com.maffin.receiptcheck.model.ReceiptData
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

class CbeAdapter : BankAdapter {
    override val id = "cbe"
    override val name = "CBE"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** Strict: https + exact official host. Lookalike domains are rejected. */
    override fun isOfficialUrl(url: String): Boolean {
        val u = url.toHttpUrlOrNull() ?: return false
        return u.scheme == "https" && u.host == CbeParser.HOST
    }

    override suspend fun fetchFromQr(url: String): Fetch = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").build()
            client.newCall(req).execute().use<Response, Fetch> { r ->
                if (!isOfficialUrl(r.request.url.toString()))
                    return@use Fetch.NotFound("Redirected away from CBE", true)
                if (r.code == 404 || r.code == 410) return@use Fetch.NotFound("CBE answered ${r.code}", true)
                if (r.code in 400..499) return@use Fetch.NetError("CBE refused the request (${r.code})")
                if (!r.isSuccessful) return@use Fetch.NetError("CBE server error ${r.code}")
                val bytes = r.body?.bytes() ?: return@use Fetch.NotFound("Empty response", false)
                val text = if (bytes.size > 4 && String(bytes, 0, 4, Charsets.ISO_8859_1) == "%PDF") {
                    PDDocument.load(ByteArrayInputStream(bytes)).use { doc ->
                        PDFTextStripper().apply { sortByPosition = true }.getText(doc)
                    }
                } else {
                    Html.fromHtml(String(bytes, Charsets.UTF_8), Html.FROM_HTML_MODE_LEGACY).toString()
                }
                val data = CbeParser.parseOfficial(text)
                if (data == null) Fetch.NotFound("Could not read CBE's response", false) else Fetch.Ok(data)
            }
        } catch (e: IOException) {
            Fetch.NetError(e.message ?: "Network error")
        } catch (e: Exception) {
            Fetch.NotFound(e.message ?: "Parse error", false)
        }
    }

    override fun parseScreenshot(ocrText: String): ReceiptData? = CbeParser.parseScreenshot(ocrText)
}
