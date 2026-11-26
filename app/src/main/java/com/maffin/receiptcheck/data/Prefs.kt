package com.maffin.receiptcheck.data

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    var bankId: String
        get() = sp.getString("bank", "cbe") ?: "cbe"
        set(v) { sp.edit().putString("bank", v).apply() }
    /** Last 4 digits of YOUR account (or phone, for Telebirr) per bank: deposits must go here. */
    fun last4(bank: String): String = sp.getString("last4_$bank", "") ?: ""
    fun setLast4(bank: String, v: String) { sp.edit().putString("last4_$bank", v).apply() }
    var autoCheck: Boolean
        get() = sp.getBoolean("auto", false)
        set(v) { sp.edit().putBoolean("auto", v).apply() }
    var bubbleOn: Boolean
        get() = sp.getBoolean("bubble", false)
        set(v) { sp.edit().putBoolean("bubble", v).apply() }
}
