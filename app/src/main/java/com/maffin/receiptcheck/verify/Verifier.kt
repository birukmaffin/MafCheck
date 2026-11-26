package com.maffin.receiptcheck.verify

import com.maffin.receiptcheck.model.ReceiptData
import kotlin.math.abs

object Verifier {
    private fun idNorm(s: String?) = s?.uppercase()
        ?.replace('O', '0')?.replace('I', '1')
        ?.replace(Regex("[^A-Z0-9]"), "")

    private fun last4(s: String?) = s?.filter { it.isDigit() }?.takeLast(4)?.takeIf { it.length == 4 }

    /**
     * shot = what the customer's image says (OCR). off = what the bank says (trusted).
     * Returns the list of problems; empty list = everything matches.
     * Anything unreadable on the screenshot counts as a problem (fail-safe).
     */
    fun compare(shot: ReceiptData, off: ReceiptData, myLast4: String?, lenient: Boolean = false): List<String> {
        val bad = mutableListOf<String>()
        // lenient (beta banks): fields the OCR could not read are skipped, except ID and amount
        fun chk(name: String, shotVal: Any?, ok: Boolean, optional: Boolean = false) {
            if (shotVal == null) { if (!(lenient && optional)) bad += "$name (unreadable on screenshot)" }
            else if (!ok) bad += name
        }
        fun masked(a: String?, b: String?) = lenient && (a?.contains('*') == true || b?.contains('*') == true)
        chk("Transaction ID", shot.txId, idNorm(shot.txId) == idNorm(off.txId))
        val offAmts = listOfNotNull(off.amount, off.totalAmount)
        val shotAmts = shot.amounts.ifEmpty { listOfNotNull(shot.amount) }
        chk("Amount", shotAmts.firstOrNull(), shotAmts.any { s -> offAmts.any { abs(s - it) < 0.005 } })
        chk("Sender name", shot.sender, masked(shot.sender, off.sender) || NameMatcher.similar(shot.sender, off.sender), true)
        chk("Receiver name", shot.receiver, masked(shot.receiver, off.receiver) || NameMatcher.similar(shot.receiver, off.receiver), true)
        chk("Sender account", shot.senderAcct,
            last4(shot.senderAcct) != null && last4(shot.senderAcct) == last4(off.senderAcct), true)
        chk("Receiver account", shot.receiverAcct,
            last4(shot.receiverAcct) != null && last4(shot.receiverAcct) == last4(off.receiverAcct), true)
        chk("Date/Time", shot.dateTimeMs,
            shot.dateTimeMs != null && off.dateTimeMs != null &&
                shot.dateTimeMs / 60000 == off.dateTimeMs / 60000, true)
        if (!off.statusOk) bad += "Bank status is not COMPLETED"
        if (!myLast4.isNullOrBlank()) {
            if (last4(off.receiverAcct) != myLast4.trim()) bad += "Money went to a different account than yours"
        } else if (lenient) {
            bad += "Enter your account/phone last 4 digits in the app, so the receiver can be confirmed"
        }
        return bad
    }
}
