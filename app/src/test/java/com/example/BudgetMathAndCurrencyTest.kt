package com.example

import com.example.domain.BudgetMathCalculator
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.model.WantsBudgetStatus
import com.example.util.CurrencyFormatter
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetMathAndCurrencyTest {

  private val zone = ZoneId.of("UTC")

  @Test
  fun `currency formatter always displays CAD with two decimals`() {
    assertEquals("$0.00", CurrencyFormatter.formatCad(0L))
    assertEquals("$12.50", CurrencyFormatter.formatCad(1250L))
    assertEquals("$1,000.00", CurrencyFormatter.formatCad(100000L))
    assertEquals("-$42.05", CurrencyFormatter.formatCad(-4205L))
  }

  @Test
  fun `parseCadToCents parses strictly without float rounding errors`() {
    assertEquals(0L, CurrencyFormatter.parseCadToCents(""))
    assertEquals(0L, CurrencyFormatter.parseCadToCents("0"))
    assertEquals(1250L, CurrencyFormatter.parseCadToCents("12.5"))
    assertEquals(1250L, CurrencyFormatter.parseCadToCents("12.50"))
    assertEquals(100000L, CurrencyFormatter.parseCadToCents("$1,000.00"))
    assertEquals(50L, CurrencyFormatter.parseCadToCents(".50"))
    assertEquals(1999L, CurrencyFormatter.parseCadToCents("19.99"))
    assertNull(CurrencyFormatter.parseCadToCents("-5.00"))
    assertNull(CurrencyFormatter.parseCadToCents("12.345"))
    assertNull(CurrencyFormatter.parseCadToCents("1.2.3"))
    assertNull(CurrencyFormatter.parseCadToCents("abc"))
  }

  @Test
  fun `days remaining uses exact calendar month lengths including leap years`() {
    // Non-leap February 2026 (28 days)
    assertEquals(28, BudgetMathCalculator.daysRemainingIncludingToday(LocalDate.of(2026, 2, 1)))
    assertEquals(1, BudgetMathCalculator.daysRemainingIncludingToday(LocalDate.of(2026, 2, 28)))

    // Leap February 2028 (29 days)
    assertEquals(29, BudgetMathCalculator.daysRemainingIncludingToday(LocalDate.of(2028, 2, 1)))
    assertEquals(2, BudgetMathCalculator.daysRemainingIncludingToday(LocalDate.of(2028, 2, 28)))
    assertEquals(1, BudgetMathCalculator.daysRemainingIncludingToday(LocalDate.of(2028, 2, 29)))

    // April (30 days)
    assertEquals(30, BudgetMathCalculator.daysRemainingIncludingToday(LocalDate.of(2026, 4, 1)))

    // December (31 days)
    assertEquals(12, BudgetMathCalculator.daysRemainingIncludingToday(LocalDate.of(2026, 12, 20)))
    assertEquals(1, BudgetMathCalculator.daysRemainingIncludingToday(LocalDate.of(2026, 12, 31)))
  }

  @Test
  fun `needs summary computes exact used and left percentages`() {
    val account = Account(
      id = "needs_1",
      name = "Needs",
      role = AccountRole.NEEDS,
      currentBalanceCents = 75000L, // $750.00 left
      startOfMonthBalanceCents = 100000L,
      monthInflowCents = 100000L,
    )
    val txThisMonth = Transaction(
      id = "tx1",
      type = TransactionType.EXPENSE,
      amountCents = 25000L, // $250.00 spent
      accountId = "needs_1",
      timestampEpochMillis = LocalDate.of(2026, 4, 10).atStartOfDay(zone).toInstant().toEpochMilli(),
    )
    val summary = BudgetMathCalculator.calculateNeedsSummary(
      account = account,
      transactions = listOf(txThisMonth),
      activeMonthKey = "2026-04",
      zoneId = zone,
    )
    assertEquals(100000L, summary.totalAvailableCents)
    assertEquals(25, summary.usedPercent)
    assertEquals(75, summary.leftPercent)
  }

  @Test
  fun `wants summary transitions cleanly between GREEN, AMBER, and RED`() {
    val today = LocalDate.of(2026, 4, 21) // 10 days left in April (21..30)
    val todayMillis = today.atStartOfDay(zone).toInstant().toEpochMilli()

    // Month inflow $1,000, keep 20% = $200 keep target, spendable pool = $800 -> $80/day
    val greenAccount = Account(
      id = "w1",
      name = "Wants",
      role = AccountRole.WANTS,
      currentBalanceCents = 95000L, // spent $50 today
      startOfMonthBalanceCents = 100000L,
      monthInflowCents = 100000L,
    )
    val greenTx = Transaction(
      id = "t1",
      type = TransactionType.EXPENSE,
      amountCents = 5000L,
      accountId = "w1",
      timestampEpochMillis = todayMillis,
    )
    val green = BudgetMathCalculator.calculateWantsSummary(
      account = greenAccount,
      transactions = listOf(greenTx),
      wantsKeepPercent = 20,
      today = today,
      activeMonthKey = "2026-04",
      zoneId = zone,
    )
    assertEquals(WantsBudgetStatus.GREEN, green.status)
    assertEquals(20000L, green.keepTargetCents)
    assertEquals(8000L, green.dailyBudgetTodayCents)
    assertEquals(3000L, green.remainingTodayCents)
    assertEquals(0L, green.dippedAmountCents)

    // AMBER: balance >= keep target ($200), but spent $100 today (> $80 daily budget)
    val amberAccount = greenAccount.copy(currentBalanceCents = 90000L)
    val amberTx = greenTx.copy(amountCents = 10000L)
    val amber = BudgetMathCalculator.calculateWantsSummary(
      account = amberAccount,
      transactions = listOf(amberTx),
      wantsKeepPercent = 20,
      today = today,
      activeMonthKey = "2026-04",
      zoneId = zone,
    )
    assertEquals(WantsBudgetStatus.AMBER, amber.status)
    assertEquals(-2000L, amber.remainingTodayCents)
    assertEquals(0L, amber.dippedAmountCents)

    // RED: balance below keep target ($150 < $200)
    val redAccount = greenAccount.copy(currentBalanceCents = 15000L)
    val red = BudgetMathCalculator.calculateWantsSummary(
      account = redAccount,
      transactions = emptyList(),
      wantsKeepPercent = 20,
      today = today,
      activeMonthKey = "2026-04",
      zoneId = zone,
    )
    assertEquals(WantsBudgetStatus.RED, red.status)
    assertEquals(5000L, red.dippedAmountCents)
  }

  @Test
  fun `hard floor rule prevents negative balances`() {
    assertTrue(BudgetMathCalculator.canApplyOutgoing(1000L, 1000L))
    assertEquals(0L, BudgetMathCalculator.applyOutgoingOrNull(1000L, 1000L))
    assertFalse(BudgetMathCalculator.canApplyOutgoing(1000L, 1001L))
    assertNull(BudgetMathCalculator.applyOutgoingOrNull(1000L, 1001L))
    assertFalse(BudgetMathCalculator.canApplyOutgoing(1000L, -50L))
  }
}
