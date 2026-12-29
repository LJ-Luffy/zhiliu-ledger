package dev.shisui.ledger

import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class BudgetScopesTest {
    private val month = YearMonth.of(2024, 4)
    private val previous = month.minusMonths(1)
    private val next = month.plusMonths(1)

    @Test fun changingAndDisablingDefaultNeverRemoveAnException() {
        val start = Profile(budget = 120000L).withBudget(month, 80000L).withBudget(previous, 0L)
        val edited = start.withBudget(null, 70000L)
        assertEquals(start.budgets, edited.budgets)
        assertEquals(0L, edited.limit(previous))
        assertEquals(80000L, edited.limit(month))
        assertEquals(70000L, edited.limit(next))
        assertEquals(80000L, edited.withBudget(null, 0L).limit(month))
        assertEquals(120000L, start.budget)
    }

    @Test fun suspensionIsDistinctFromRestoringTheDefault() {
        val original = Profile(budget = 620000L).withBudget(previous, 820000L)
        val suspended = original.withBudget(month, 0L)
        assertEquals(0L, suspended.limit(month))
        assertEquals(620000L, suspended.limit(next))
        assertEquals(original, suspended.restoreBudget(month))
        assertThrows(IllegalArgumentException::class.java) { suspended.withBudget(null, -1L) }
        assertThrows(IllegalArgumentException::class.java) { suspended.withBudget(month, LIMIT_FEN + 1L) }
    }
}
