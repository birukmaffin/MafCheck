package com.maffin.receiptcheck

import com.maffin.receiptcheck.banks.BoaParser
import com.maffin.receiptcheck.banks.LabelParser
import com.maffin.receiptcheck.banks.TelebirrParser
import com.maffin.receiptcheck.model.ReceiptData
import com.maffin.receiptcheck.verify.Verifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The page samples below are ASSUMED layouts. Replace with real receipts once available. */
class ParsersTest {
    private val teleText = "Payer Name\nAbebe Kebede\nPayer telebirr no.\n2519****1234\nCredited Party Name\nKibrom G\n" +
        "Credited party account no.\n2519****5678\nTransaction Status\nCompleted\nInvoice No.\nCHQ0FJ403O\n" +
        "Payment date\n12-07-2025 14:31:12\nSettled Amount\n100.00 Birr\nTotal Paid Amount\n100.50 Birr"

    @Test fun labelParserSameLineAndNextLine() {
        assertEquals("X", LabelParser.value("Name: X", "Name"))
        assertEquals("X", LabelParser.value("Name\nX", "Name"))
        assertEquals(null, LabelParser.value("Payer Name: X", "Payer"))
    }

    @Test fun telebirrOfficial() {
        val d = TelebirrParser.parseOfficial(teleText)!!
        assertEquals("CHQ0FJ403O", d.txId)
        assertEquals(100.0, d.amount!!, 0.001)
        assertEquals(100.5, d.totalAmount!!, 0.001)
        assertTrue(d.statusOk)
    }

    @Test fun telebirrLenientMatchAndEditedAmount() {
        val off = TelebirrParser.parseOfficial(teleText)!!
        val ok = TelebirrParser.parseScreenshot("Transaction number CHQ0FJ403O\nETB 100.00")!!
        assertTrue(Verifier.compare(ok, off, "5678", lenient = true).isEmpty())
        val edited = TelebirrParser.parseScreenshot("Transaction number CHQ0FJ403O\nETB 1000.00")!!
        assertTrue(Verifier.compare(edited, off, "5678", lenient = true).contains("Amount"))
        assertTrue(Verifier.compare(ok, off, "", lenient = true).isNotEmpty())
    }

    @Test fun boaId() {
        assertEquals("FT26123ABCDE", BoaParser.extractId("Ref: FT26123ABCDE ok"))
    }
}
