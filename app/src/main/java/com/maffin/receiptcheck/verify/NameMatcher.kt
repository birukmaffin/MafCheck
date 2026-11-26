package com.maffin.receiptcheck.verify

object NameMatcher {
    private fun norm(s: String) = s.lowercase()
        .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
        .split(" ").filter { it.isNotBlank() }.sorted().joinToString(" ")

    fun similar(a: String?, b: String?): Boolean {
        if (a == null || b == null) return false
        val x = norm(a); val y = norm(b)
        if (x.isEmpty() || y.isEmpty()) return false
        if (x == y) return true
        return 1.0 - lev(x, y).toDouble() / maxOf(x.length, y.length) >= 0.90
    }

    private fun lev(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev[b.length]
    }
}
