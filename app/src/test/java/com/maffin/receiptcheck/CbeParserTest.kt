package com.maffin.receiptcheck

import com.maffin.receiptcheck.banks.CbeParser
import com.maffin.receiptcheck.verify.NameMatcher
import com.maffin.receiptcheck.verify.Verifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CbeParserTest {
    private val officialText = """
        Status: COMPLETED
        VAT Receipt No: FT262968TDRK
        Payer: Biruk Haregewein G/medhin
        Account: 1****0316
        Receiver: Kibrom Guesh Mebrahtu
        Account: 1****7682
        Payment Type: A2A
        Payment Date & Time: Oct 23, 2026, 10:16 AM
        Reference No. (VAT Invoice No): FT262968TDRK
        Transferred Amount: 1.00 ETB
    """.trimIndent()

    private val ocrText = "ETB 1.00 has been debited from Biruk\nHaregewein G/medhin ETB-0316 for Kibrom\n" +
        "Guesh Mebrahtu ETB-7682 on Oct 23, 2026\n10:16 AM with transaction ID: FT262968TDRK.\nReason: MB Transfer"

    @Test fun officialParses() {
        val d = CbeParser.parseOfficial(officialText)!!
        assertEquals("FT262968TDRK", d.txId)
        assertEquals(1.0, d.amount!!, 0.001)
        assertEquals("Kibrom Guesh Mebrahtu", d.receiver)
        assertEquals("1****7682", d.receiverAcct)
        assertTrue(d.statusOk)
    }

    @Test fun realReceiptMatches() {
        val off = CbeParser.parseOfficial(officialText)!!
        val shot = CbeParser.parseScreenshot(ocrText)!!
        assertEquals(off.dateTimeMs, shot.dateTimeMs)
        assertTrue(Verifier.compare(shot, off, "7682").isEmpty())
    }

    @Test fun alteredAmountIsCaught() {
        val off = CbeParser.parseOfficial(officialText)!!
        val shot = CbeParser.parseScreenshot(ocrText.replace("ETB 1.00", "ETB 1000.00"))!!
        assertTrue(Verifier.compare(shot, off, null).contains("Amount"))
    }

    @Test fun wrongReceiverAccountIsCaught() {
        val off = CbeParser.parseOfficial(officialText)!!
        val shot = CbeParser.parseScreenshot(ocrText)!!
        assertTrue(Verifier.compare(shot, off, "9999").isNotEmpty())
    }

    @Test fun names() {
        assertTrue(NameMatcher.similar("Kibrom Guesh Mebrahtu", "KIBROM GUESH  MEBRAHTU"))
        assertFalse(NameMatcher.similar("Kibrom Guesh Mebrahtu", "Abebe Kebede Alemu"))
    }
}
