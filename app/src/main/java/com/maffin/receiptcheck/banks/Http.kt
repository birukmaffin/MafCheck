package com.maffin.receiptcheck.banks

import android.text.Html
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed class Page {
    data class Text(val text: String) : Page()
    data class Fail(val fetch: Fetch) : Page()
}

/** Shared downloader: official host only, PDF or HTML in, plain text (one table cell per line) out. */
object Http {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()

    fun htmlToText(html: String): String {
        var s = html.replace(Regex("(?is)<(script|style).*?</\\1>"), " ")
        s = s.replace(Regex("(?i)</?(td|th)\\b[^>]*>"), "\n")
        s = s.replace(Regex("(?i)<br\\s*/?>|</(tr|p|div|li|h[1-6]|table)>"), "\n")
        s = s.replace(Regex("<[^>]+>"), " ")
        return Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString()
    }

    suspend fun getPage(url: String, isOfficial: (String) -> Boolean): Page = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").build()
            client.newCall(req).execute().use<Response, Page> { r ->
                if (!isOfficial(r.request.url.toString()))
                    return@use Page.Fail(Fetch.NotFound("Redirected away from the official site", true))
                if (r.code == 404 || r.code == 410)
                    return@use Page.Fail(Fetch.NotFound("Bank says no such receipt (${r.code})", true))
                if (!r.isSuccessful)
                    return@use Page.Fail(Fetch.NetError("Bank site refused or failed (${r.code}). Some bank pages block VPNs/foreign networks."))
                val bytes = r.body?.bytes() ?: return@use Page.Fail(Fetch.NotFound("Empty response", false))
                val text = if (bytes.size > 4 && String(bytes, 0, 4, Charsets.ISO_8859_1) == "%PDF") {
                    PDDocument.load(ByteArrayInputStream(bytes)).use { PDFTextStripper().apply { sortByPosition = true }.getText(it) }
                } else htmlToText(String(bytes, Charsets.UTF_8))
                Page.Text(text)
            }
        } catch (e: IOException) {
            Page.Fail(Fetch.NetError(e.message ?: "Network error"))
        } catch (e: Exception) {
            Page.Fail(Fetch.NotFound(e.message ?: "Parse error", false))
        }
    }
}
