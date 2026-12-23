package com.keval.music.core

import kotlin.test.assertEquals
import kotlin.test.Test

class GridOrderTest {
    /** Rebuilds what each row shows on screen from the fill order. */
    private fun rowsOnScreen(order: List<Int>, rows: Int = 2): List<List<Int>> =
        (0 until rows).map { r -> order.indices.filter { it % rows == r }.map { order[it] } }

    @Test fun fullPagesReadRowByRow() {
        val order = GridOrder.pagedRows(12, columnsPerPage = 3)
        assertEquals(listOf(0, 3, 1, 4, 2, 5, 6, 9, 7, 10, 8, 11), order)
        assertEquals(listOf(listOf(0, 1, 2, 6, 7, 8), listOf(3, 4, 5, 9, 10, 11)), rowsOnScreen(order))
    }

    @Test fun lastPageIsNarrowerAndOnlyItsLastSlotIsEmpty() {
        val order = GridOrder.pagedRows(9, columnsPerPage = 3)
        // Page 1: 0 1 2 / 3 4 5. Page 2 has three items: 6 7 / 8.
        assertEquals(listOf(0, 3, 1, 4, 2, 5, 6, 8, 7), order)
        assertEquals(9, order.toSet().size)
    }

    @Test fun everyItemOnceInAnyShape() {
        for (n in 0..40) for (k in 1..5) {
            val order = GridOrder.pagedRows(n, k)
            assertEquals((0 until n).toList(), order.sorted(), "n=$n k=$k")
        }
    }

    @Test fun oneRowKeepsTheListOrder() {
        assertEquals((0 until 7).toList(), GridOrder.pagedRows(7, columnsPerPage = 3, rows = 1))
    }
}
