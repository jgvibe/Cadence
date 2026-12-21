package com.example

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalJsonRepository
import com.example.domain.BudgetMathCalculator
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.StarterCategories
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.model.WantsBudgetStatus
import com.example.util.CurrencyFormatter
import com.example.widget.CadenceDashboardWidgetProvider
import com.example.widget.WidgetLaunchAction
import com.example.widget.WidgetLaunchContract
import com.example.widget.WidgetSnapshotBuilder
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CadenceDashboardWidgetTest {

  private val zoneUtc = ZoneOffset.UTC
  private val today = LocalDate.of(2026, 12, 20) // 12 days left in Dec (20..31 inclusive)

  private fun epochAt(date: LocalDate, hour: Int = 12): Long =
    date.atTime(hour, 0).toInstant(zoneUtc).toEpochMilli()

  private fun sampleBudgetData(
    needsBalanceCents: Long = 800_00L,
    needsInflowCents: Long = 1000_00L,
    wantsBalanceCents: Long = 500_00L,
    wantsInflowCents: Long = 600_00L,
    wantsKeepPercent: Int = 20,
    transactions: List<Transaction> = emptyList(),
    onboardingComplete: Boolean = true,
  ): BudgetData = BudgetData(
    accounts = listOf(
      Account(
        id = "acc_needs",
        name = "Needs",
        role = AccountRole.NEEDS,
        currentBalanceCents = needsBalanceCents,
        startOfMonthBalanceCents = needsInflowCents,
        monthInflowCents = needsInflowCents,
      ),
      Account(
        id = "acc_wants",
        name = "Wants",
        role = AccountRole.WANTS,
        currentBalanceCents = wantsBalanceCents,
        startOfMonthBalanceCents = wantsInflowCents,
        monthInflowCents = wantsInflowCents,
      ),
    ),
    categories = StarterCategories.defaults(),
    transactions = transactions,
    settings = AppSettings(
      onboardingComplete = onboardingComplete,
      activeMonthKey = "2026-12",
      wantsKeepPercent = wantsKeepPercent,
    ),
  )

  @Test
  fun `snapshot builder matches BudgetMathCalculator 1-to-1 for GREEN AMBER and RED states`() {
    // GREEN: Wants balance $500, inflow $600, keep 20% = $120, spent $10 today -> daily budget = ($510 - $120)/12 = $32.50
    val greenTx = listOf(
      Transaction(
        id = "tx_1",
        type = TransactionType.EXPENSE,
        amountCents = 200_00L,
        accountId = "acc_needs",
        categoryId = "cat_needs_groceries",
        timestampEpochMillis = epochAt(today.minusDays(2), 10),
      ),
      Transaction(
        id = "tx_2",
        type = TransactionType.EXPENSE,
        amountCents = 10_00L,
        accountId = "acc_wants",
        categoryId = "cat_wants_online_shopping",
        timestampEpochMillis = epochAt(today, 9),
      ),
    )
    val greenData = sampleBudgetData(transactions = greenTx)
    val greenBrief = BudgetMathCalculator.buildBriefSnapshot(greenData, today, zoneUtc)
    val greenModel = WidgetSnapshotBuilder.build(greenData, today, zoneUtc)

    assertTrue(greenModel.isConfigured)
    assertEquals(WantsBudgetStatus.GREEN, greenBrief.wantsStatus)
    assertEquals(greenBrief.wantsStatus, greenModel.wantsStatus)
    assertEquals("${CurrencyFormatter.formatCad(greenBrief.wantsDailyBudgetCents)}/day", greenModel.heroAmountText)
    assertEquals("12 days left · Dec", greenModel.daysRemainingText)
    assertEquals("${CurrencyFormatter.formatCad(greenBrief.needsBalanceCents)} available", greenModel.needsSummaryText)
    assertFalse(greenModel.needsSummaryText.contains("% used"))
    assertTrue(greenModel.pacingSubtext.contains("left today"))

    // AMBER: Spent $60 today from Wants (exceeds today's daily budget, still above $120 keep target)
    val amberTx = listOf(
      Transaction(
        id = "tx_amber",
        type = TransactionType.EXPENSE,
        amountCents = 60_00L,
        accountId = "acc_wants",
        categoryId = "cat_wants_online_shopping",
        timestampEpochMillis = epochAt(today, 11),
      ),
    )
    val amberData = sampleBudgetData(wantsBalanceCents = 240_00L, wantsInflowCents = 600_00L, transactions = amberTx)
    val amberBrief = BudgetMathCalculator.buildBriefSnapshot(amberData, today, zoneUtc)
    val amberModel = WidgetSnapshotBuilder.build(amberData, today, zoneUtc)

    assertEquals(WantsBudgetStatus.AMBER, amberBrief.wantsStatus)
    assertEquals(WantsBudgetStatus.AMBER, amberModel.wantsStatus)
    assertEquals("${CurrencyFormatter.formatCad(amberBrief.wantsDailyBudgetCents)}/day", amberModel.heroAmountText)
    assertTrue(amberModel.pacingSubtext.contains("over pace"))

    // RED: Wants balance dipped below $120 keep target ($90 < $120)
    val redData = sampleBudgetData(wantsBalanceCents = 90_00L, wantsInflowCents = 600_00L)
    val redBrief = BudgetMathCalculator.buildBriefSnapshot(redData, today, zoneUtc)
    val redModel = WidgetSnapshotBuilder.build(redData, today, zoneUtc)

    assertEquals(WantsBudgetStatus.RED, redBrief.wantsStatus)
    assertEquals(WantsBudgetStatus.RED, redModel.wantsStatus)
    assertEquals(100, redModel.wantsProgressPercent)
    assertTrue(redModel.pacingSubtext.contains("Dipped"))
  }

  @Test
  fun `snapshot builder orders top 3 recent items newest first with subcategory transfer and note labels`() {
    val txs = listOf(
      Transaction(
        id = "tx_oldest",
        type = TransactionType.EXPENSE,
        amountCents = 5_00L,
        accountId = "acc_needs",
        categoryId = "cat_needs_food",
        timestampEpochMillis = epochAt(today.minusDays(5), 8),
      ),
      Transaction(
        id = "tx_note_only",
        type = TransactionType.INCOME,
        amountCents = 150_00L,
        accountId = "acc_needs",
        categoryId = "cat_income",
        timestampEpochMillis = epochAt(today.minusDays(2), 14),
        note = "Side gig",
      ),
      Transaction(
        id = "tx_transfer",
        type = TransactionType.TRANSFER,
        amountCents = 75_00L,
        accountId = "acc_needs",
        toAccountId = "acc_wants",
        timestampEpochMillis = epochAt(today.minusDays(1), 16),
      ),
      Transaction(
        id = "tx_newest",
        type = TransactionType.EXPENSE,
        amountCents = 42_50L,
        accountId = "acc_needs",
        categoryId = "cat_needs_groceries",
        timestampEpochMillis = epochAt(today, 18),
      ),
    )

    val model = WidgetSnapshotBuilder.build(sampleBudgetData(transactions = txs), today, zoneUtc)

    assertEquals(3, model.recentItems.size)
    assertEquals("tx_newest", model.recentItems[0].transactionId)
    assertEquals("Groceries", model.recentItems[0].label)
    assertEquals("Today", model.recentItems[0].shortDate)
    assertEquals("−$42.50", model.recentItems[0].formattedAmount)

    assertEquals("tx_transfer", model.recentItems[1].transactionId)
    assertEquals("Needs → Wants", model.recentItems[1].label)
    assertEquals("Yest", model.recentItems[1].shortDate)
    assertEquals("$75.00", model.recentItems[1].formattedAmount)

    assertEquals("tx_note_only", model.recentItems[2].transactionId)
    assertEquals("Side gig", model.recentItems[2].label)
    assertEquals("+$150.00", model.recentItems[2].formattedAmount)
  }

  @Test
  fun `snapshot builder handles unconfigured state cleanly`() {
    val unconfigured = BudgetData(
      accounts = emptyList(),
      categories = StarterCategories.defaults(),
      transactions = emptyList(),
      settings = AppSettings(onboardingComplete = false, activeMonthKey = "2026-12"),
    )
    val model = WidgetSnapshotBuilder.build(unconfigured, today, zoneUtc)

    assertFalse(model.isConfigured)
    assertFalse(model.hasNeedsAccount)
    assertFalse(model.hasWantsAccount)
    assertTrue(model.recentItems.isEmpty())
    assertEquals("12 days left · Dec", model.daysRemainingText)
  }

  @Test
  fun `remote views inflate cleanly and toggle recent rows and status progress bars`() {
    val context = ApplicationProvider.getApplicationContext<Context>()

    // Case 1: Zero transactions + GREEN status
    val emptyData = sampleBudgetData(transactions = emptyList())
    val emptyRv = CadenceDashboardWidgetProvider.buildRemoteViews(context, emptyData, today, zoneUtc)
    val emptyRoot = emptyRv.apply(context, FrameLayout(context))

    assertEquals(View.VISIBLE, emptyRoot.findViewById<View>(R.id.widget_needs_row).visibility)
    assertEquals("$800.00 available", emptyRoot.findViewById<TextView>(R.id.widget_needs_summary).text.toString())
    assertEquals(View.VISIBLE, emptyRoot.findViewById<View>(R.id.widget_recent_empty).visibility)
    assertEquals(View.GONE, emptyRoot.findViewById<View>(R.id.widget_recent_row_0).visibility)
    assertEquals(View.GONE, emptyRoot.findViewById<View>(R.id.widget_recent_row_1).visibility)
    assertEquals(View.GONE, emptyRoot.findViewById<View>(R.id.widget_recent_row_2).visibility)
    assertEquals(View.VISIBLE, emptyRoot.findViewById<ProgressBar>(R.id.widget_wants_progress_green).visibility)
    assertEquals(View.GONE, emptyRoot.findViewById<ProgressBar>(R.id.widget_wants_progress_amber).visibility)
    assertEquals(View.GONE, emptyRoot.findViewById<ProgressBar>(R.id.widget_wants_progress_red).visibility)

    // Case 2: Single transaction + RED status
    val singleTx = listOf(
      Transaction(
        id = "tx_only",
        type = TransactionType.EXPENSE,
        amountCents = 19_99L,
        accountId = "acc_needs",
        categoryId = "cat_needs_bills",
        timestampEpochMillis = epochAt(today, 10),
      ),
    )
    val redData = sampleBudgetData(wantsBalanceCents = 80_00L, wantsInflowCents = 600_00L, transactions = singleTx)
    val redRv = CadenceDashboardWidgetProvider.buildRemoteViews(context, redData, today, zoneUtc)
    val redRoot = redRv.apply(context, FrameLayout(context))

    assertEquals(View.GONE, redRoot.findViewById<View>(R.id.widget_recent_empty).visibility)
    assertEquals(View.VISIBLE, redRoot.findViewById<View>(R.id.widget_recent_row_0).visibility)
    assertEquals(View.GONE, redRoot.findViewById<View>(R.id.widget_recent_row_1).visibility)
    assertEquals(View.GONE, redRoot.findViewById<View>(R.id.widget_recent_row_2).visibility)
    assertEquals("Bills", redRoot.findViewById<TextView>(R.id.widget_recent_label_0).text.toString())
    assertEquals("−$19.99", redRoot.findViewById<TextView>(R.id.widget_recent_amount_0).text.toString())
    assertEquals(View.GONE, redRoot.findViewById<ProgressBar>(R.id.widget_wants_progress_green).visibility)
    assertEquals(View.GONE, redRoot.findViewById<ProgressBar>(R.id.widget_wants_progress_amber).visibility)
    assertEquals(View.VISIBLE, redRoot.findViewById<ProgressBar>(R.id.widget_wants_progress_red).visibility)
  }

  @Test
  fun `widget launch contract round trips all actions and clears consumed extras`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val actions = listOf(
      WidgetLaunchAction.OpenHome,
      WidgetLaunchAction.QuickAddNeeds,
      WidgetLaunchAction.QuickAddWants,
      WidgetLaunchAction.QuickAddTransfer,
      WidgetLaunchAction.OpenFavorites,
      WidgetLaunchAction.EditTransaction("tx_42"),
    )

    actions.forEachIndexed { index, expected ->
      val intent = WidgetLaunchContract.createLaunchIntent(context, expected, rowIndex = index)
      val parsed = WidgetLaunchContract.parseLaunchAction(intent)
      assertEquals(expected, parsed)

      val pending = WidgetLaunchContract.createPendingIntent(
        context = context,
        action = expected,
        requestCode = 4200 + index,
        rowIndex = index,
      )
      assertNotNull(pending)

      WidgetLaunchContract.clearLaunchExtras(intent)
      assertNull(WidgetLaunchContract.parseLaunchAction(intent))
    }
  }

  @Test
  fun `repository triggers onDataChanged on save and reset and loadSync reads without creating file`() = runTest {
    val tempDir = kotlin.io.path.createTempDirectory("cadence_widget_repo").toFile()
    try {
      var refreshCount = 0
      val repo = LocalJsonRepository(
        storageDir = tempDir,
        onDataChanged = { refreshCount++ },
      )

      // loadSync before any file exists returns default unconfigured state without mutating disk
      val initial = repo.loadSync()
      assertFalse(initial.settings.onboardingComplete)
      assertFalse(File(tempDir, LocalJsonRepository.DEFAULT_FILE_NAME).exists())
      assertEquals(0, refreshCount)

      // save triggers refresh callback and loadSync reads the saved values
      val saved = sampleBudgetData(needsBalanceCents = 456_78L)
      repo.save(saved)
      assertEquals(1, refreshCount)

      val synced = repo.loadSync()
      assertTrue(synced.settings.onboardingComplete)
      assertEquals(456_78L, synced.accounts.first { it.id == "acc_needs" }.currentBalanceCents)

      // resetForOnboarding triggers refresh callback
      repo.resetForOnboarding()
      assertEquals(2, refreshCount)
      assertFalse(repo.loadSync().settings.onboardingComplete)
    } finally {
      tempDir.deleteRecursively()
    }
  }
}
