package com.keval.music.core

/**
 * Lays out a list in a grid of a few rows that scrolls sideways and fills column by column (the
 * way Compose's LazyHorizontalGrid does), so that each screenful reads like a page of a book: the
 * top row left to right, then the next row. Used for Listen again, newest first.
 */
object GridOrder {
    /**
     * For each slot in the grid's fill order (column by column, top to bottom), the index of the
     * item to show there. [columnsPerPage] is how many columns fit on the screen. The last page
     * may be narrower; when its item count is odd, only its last column is left half empty.
     */
    fun pagedRows(count: Int, columnsPerPage: Int, rows: Int = 2): List<Int> {
        if (count <= 0) return emptyList()
        val k = columnsPerPage.coerceAtLeast(1)
        val r = rows.coerceAtLeast(1)
        val out = ArrayList<Int>(count)
        var base = 0
        while (base < count) {
            val m = minOf(k * r, count - base)
            val cols = (m + r - 1) / r
            for (c in 0 until cols) for (row in 0 until r) {
                val at = row * cols + c
                if (at < m) out += base + at
            }
            base += m
        }
        return out
    }
}
