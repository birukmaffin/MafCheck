package com.maffin.receiptcheck.banks

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Pure helpers for reading "Label: value" or "Label / value on next line" receipt text. */
object LabelParser {
    fun lines(text: String): List<String> =
        text.split('\n').map { it.replace('\u00a0', ' ').trim() }.filter { it.isNotEmpty() }

    /** First matching label wins (list the most specific labels first). Exact label match only. */
    fun value(text: String, vararg labels: String): String? {
        val ls = lines(text)
        for (label in labels) {
            val re = Regex("^" + Regex.escape(label) + "\\s*(?:[:\\-]\\s*(.*))?$", RegexOption.IGNORE_CASE)
            for ((i, line) in ls.withIndex()) {
                val m = re.find(line) ?: continue
                val same = m.groupValues[1].trim()
                if (same.isNotEmpty()) return same
                ls.getOrNull(i + 1)?.let { return it }
            }
        }
        return null
    }

    fun amount(s: String?): Double? =
        s?.let { Regex("[\\d,]+(?:\\.\\d+)?").find(it)?.value?.replace(",", "")?.toDoubleOrNull() }

    /** All "ETB 12.00" / "12.00 Birr" style amounts found in free text (OCR). */
    fun amountsIn(text: String): List<Double> {
        val t = text.replace(Regex("\\s+"), " ")
        val re = Regex("(?:ETB|Birr)\\s*([\\d,]+\\.\\d{2})|([\\d,]+\\.\\d{2})\\s*(?:ETB|Birr)", RegexOption.IGNORE_CASE)
        return re.findAll(t).mapNotNull {
            (it.groupValues[1].ifEmpty { it.groupValues[2] }).replace(",", "").toDoubleOrNull()
        }.toList()
    }

    private val formats = listOf(
        "dd-MM-yyyy HH:mm:ss", "dd/MM/yyyy HH:mm:ss", "dd-MM-yyyy HH:mm", "dd/MM/yyyy HH:mm",
        "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss", "yyyy/MM/dd HH:mm:ss",
        "MMM d, yyyy h:mm a", "MMM d yyyy h:mm a", "dd MMM yyyy HH:mm:ss", "dd MMM yyyy HH:mm"
    )

    fun date(raw: String?): Long? {
        val s = raw?.trim()?.replace(Regex("\\s+"), " ") ?: return null
        for (f in formats) {
            val r = runCatching {
                SimpleDateFormat(f, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("Africa/Addis_Ababa"); isLenient = false
                }.parse(s)?.time
            }.getOrNull()
            if (r != null) return r
        }
        return null
    }
}
