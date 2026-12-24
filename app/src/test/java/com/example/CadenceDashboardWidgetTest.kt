package com.example

import android.app.Application
import android.content.Context
import android.view.LayoutInflater
import android.widget.FrameLayout
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalJsonRepository
import com.example.domain.BudgetMathCalculator
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.DmzIntervalUnit
import com.example.model.DmzItem
import com.example.model.DmzItemType
import com.example.model.DmzSubTab
import com.example.model.FavoriteEntry
import com.example.model.StarterCategories
import com.example.model.TallyEntry
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.model.WantsBudgetStatus
import com.example.ui.BudgetUiState
import com.example.ui.BudgetViewModel
import com.example.ui.MainTab
import com.example.util.CurrencyFormatter
import com.example.widget.CadenceDashboardWidget
import com.example.widget.CadenceDashboardWidgetProvider
import com.example.widget.CadenceTallyWidget
import com.example.widget.CadenceTallyWidgetProvider
import com.example.widget.TallyWidgetMutations
import com.example.widget.TallyWidgetSnapshotBuilder
import com.example.widget.WidgetLaunchAction
import com.example.widget.WidgetLaunchContract
import com.example.widget.WidgetRolloverScheduler
import com.example.widget.WidgetSnapshotBuilder
import com.example.widget.WidgetTheme
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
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
    favorites: List<FavoriteEntry> = emptyList(),
    dmzItems: List<DmzItem> = emptyList(),
    tallyEntries: List<TallyEntry> = emptyList(),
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
    categories = TestCategoryFixtures.defaults(),
    transactions = transactions,
    settings = AppSettings(
      onboardingComplete = onboardingComplete,
      activeMonthKey = "2026-12",
      wantsKeepPercent = wantsKeepPercent,
    ),
    favorites = favorites,
    dmzItems = dmzItems,
    tallyEntries = tallyEntries,
  )

  @Test
  fun `snapshot builder matches BudgetMathCalculator 1-to-1 for GREEN AMBER and RED states`() {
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
    assertEquals("Needs $800", greenModel.compactNeedsText)
    assertEquals("Wants $500", greenModel.compactWantsText)
    assertFalse(greenModel.needsSummaryText.contains("% used"))
    assertTrue(greenModel.pacingSubtext.contains("left today"))
    assertNull(greenModel.nextDueBadge)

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

    val redData = sampleBudgetData(wantsBalanceCents = 90_00L, wantsInflowCents = 600_00L)
    val redBrief = BudgetMathCalculator.buildBriefSnapshot(redData, today, zoneUtc)
    val redModel = WidgetSnapshotBuilder.build(redData, today, zoneUtc)

    assertEquals(WantsBudgetStatus.RED, redBrief.wantsStatus)
    assertEquals(WantsBudgetStatus.RED, redModel.wantsStatus)
    assertEquals(100, redModel.wantsProgressPercent)
    assertTrue(redModel.pacingSubtext.contains("Dipped"))
  }

  @Test
  fun `snapshot builder computes compact next-due and BNPL micro-badge and hides when empty`() {
    assertNull(WidgetSnapshotBuilder.buildNextDueBadge(emptyList(), today))

    val upcomingBill = DmzItem(
      id = "bill_1",
      type = DmzItemType.BILL,
      name = "Internet",
      provider = "Rogers",
      accountId = "acc_needs",
      anchorDate = today.plusDays(3),
      nextDueDate = today.plusDays(3),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      baseAmountCents = 85_00L,
      currentDueAmountCents = 85_00L,
    )
    val billBadge = WidgetSnapshotBuilder.buildNextDueBadge(listOf(upcomingBill), today)
    assertNotNull(billBadge)
    assertEquals("Next: $85 in 3d", billBadge!!.text)
    assertFalse(billBadge.isUrgent)
    assertFalse(billBadge.isBnpl)

    val upcomingBnpl = DmzItem(
      id = "bnpl_1",
      type = DmzItemType.BNPL,
      name = "Headphones",
      provider = "Affirm",
      accountId = "acc_wants",
      anchorDate = today.plusDays(2),
      nextDueDate = today.plusDays(2),
      intervalCount = 2,
      intervalUnit = DmzIntervalUnit.WEEKS,
      baseAmountCents = 50_00L,
      currentDueAmountCents = 50_00L,
      remainingCount = 3,
      remainingTotalCents = 150_00L,
    )
    val bnplBadge = WidgetSnapshotBuilder.buildNextDueBadge(listOf(upcomingBill, upcomingBnpl), today)
    assertNotNull(bnplBadge)
    assertEquals("Next: $50 in 2d · 3 left", bnplBadge!!.text)
    assertTrue(bnplBadge.isBnpl)
    assertFalse(bnplBadge.isUrgent)

    val overdueBill = upcomingBill.copy(id = "bill_late", nextDueDate = today.minusDays(2))
    val overdueBadge = WidgetSnapshotBuilder.buildNextDueBadge(listOf(upcomingBnpl, overdueBill), today)
    assertNotNull(overdueBadge)
    assertTrue(overdueBadge!!.isOverdue)
    assertTrue(overdueBadge.isUrgent)
    assertEquals("Late: $85 (2d)", overdueBadge.text)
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
      categories = TestCategoryFixtures.defaults(),
      transactions = emptyList(),
      settings = AppSettings(onboardingComplete = false, activeMonthKey = "2026-12"),
    )
    val model = WidgetSnapshotBuilder.build(unconfigured, today, zoneUtc)

    assertFalse(model.isConfigured)
    assertFalse(model.hasNeedsAccount)
    assertFalse(model.hasWantsAccount)
    assertTrue(model.recentItems.isEmpty())
    assertTrue(model.quickLogFavorites.isEmpty())
    assertEquals("12 days left · Dec", model.daysRemainingText)
  }

  @Test
  fun `glance widget providers bind expected widgets and preview layouts inflate cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertTrue(CadenceDashboardWidgetProvider().glanceAppWidget is CadenceDashboardWidget)
    assertTrue(CadenceTallyWidgetProvider().glanceAppWidget is CadenceTallyWidget)

    val inflater = LayoutInflater.from(context)
    val dashboardPreview = inflater.inflate(R.layout.widget_cadence_dashboard, FrameLayout(context), false)
    val tallyPreview = inflater.inflate(R.layout.widget_cadence_tally, FrameLayout(context), false)
    assertNotNull(dashboardPreview)
    assertNotNull(tallyPreview)

    val palette = WidgetTheme.resolve()
    assertEquals(2.dp, palette.cardBorderWidth)
    assertEquals(1.5.dp, palette.pillBorderWidth)
    assertEquals(20.dp, palette.outerCornerRadius)
    assertEquals(18.dp, palette.innerCornerRadius)
  }

  @Test
  fun `safe to spend widget rounds compact Needs and Wants to whole dollars without altering balance math`() {
    assertEquals("$4", WidgetSnapshotBuilder.formatRoundedWholeDollars(4_32L))
    assertEquals("$5", WidgetSnapshotBuilder.formatRoundedWholeDollars(4_50L))
    assertEquals("$227", WidgetSnapshotBuilder.formatRoundedWholeDollars(227_49L))
    assertEquals("$1,235", WidgetSnapshotBuilder.formatRoundedWholeDollars(1_234_56L))
    assertEquals("-$4", WidgetSnapshotBuilder.formatRoundedWholeDollars(-4_32L))
    assertEquals("-$5", WidgetSnapshotBuilder.formatRoundedWholeDollars(-4_50L))
    assertEquals("$0", WidgetSnapshotBuilder.formatRoundedWholeDollars(-30L))
    assertEquals("$0", WidgetSnapshotBuilder.formatRoundedWholeDollars(0L))

    val data = sampleBudgetData(
      needsBalanceCents = 4_32L,
      needsInflowCents = 100_00L,
      wantsBalanceCents = 227_49L,
      wantsInflowCents = 300_00L,
    )
    val model = WidgetSnapshotBuilder.build(data, today, zoneUtc)
    assertEquals("Needs $4", model.compactNeedsText)
    assertEquals("Wants $227", model.compactWantsText)
    assertEquals("$4.32 available", model.needsSummaryText)
    assertTrue(model.wantsSummaryText.startsWith("$227.49"))
  }

  @Test
  fun `favorite editor numpad handoff prefills positive amount and mode only for new favorites`() {
    val incomePrefill = com.example.ui.favorites.resolveFavoriteEditorInitialValues(
      existingFavorite = null,
      initialType = TransactionType.INCOME,
      initialAmountCents = 1_250L,
      canTransfer = true,
    )
    assertEquals(TransactionType.INCOME, incomePrefill.type)
    assertEquals("12.50", incomePrefill.amountText)

    val transferPrefill = com.example.ui.favorites.resolveFavoriteEditorInitialValues(
      existingFavorite = null,
      initialType = TransactionType.TRANSFER,
      initialAmountCents = 5_000L,
      canTransfer = true,
    )
    assertEquals(TransactionType.TRANSFER, transferPrefill.type)
    assertEquals("50.00", transferPrefill.amountText)

    val zeroPrefill = com.example.ui.favorites.resolveFavoriteEditorInitialValues(
      existingFavorite = null,
      initialType = TransactionType.EXPENSE,
      initialAmountCents = 0L,
      canTransfer = true,
    )
    assertEquals(TransactionType.EXPENSE, zeroPrefill.type)
    assertEquals("", zeroPrefill.amountText)

    val existing = FavoriteEntry(
      id = "fav_1",
      label = "Coffee",
      type = TransactionType.EXPENSE,
      accountId = "acc_wants",
      categoryId = "cat_wants_online_shopping",
      amountCents = 6_75L,
      note = "Latte",
      sortOrder = 0,
    )
    val editGuard = com.example.ui.favorites.resolveFavoriteEditorInitialValues(
      existingFavorite = existing,
      initialType = TransactionType.INCOME,
      initialAmountCents = 99_99L,
      canTransfer = true,
    )
    assertEquals(TransactionType.EXPENSE, editGuard.type)
    assertEquals("6.75", editGuard.amountText)

    // Creating a favorite while numpad has entered amount/mode must not clear numpad state
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = LocalJsonRepository(app.applicationContext)
    runBlocking { repo.save(sampleBudgetData()) }
    val vm = BudgetViewModel(app)
    repeat(20) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      if (vm.uiState.value is BudgetUiState.Main) return@repeat
      Thread.sleep(15)
    }
    assertTrue(vm.uiState.value is BudgetUiState.Main)

    vm.selectTransactionType(TransactionType.INCOME)
    vm.onDigitPressed('1')
    vm.onDigitPressed('4')
    vm.onDecimalPressed()
    vm.onDigitPressed('7')
    vm.onDigitPressed('5')
    val prefillCents = CurrencyFormatter.parseCadToCents((vm.uiState.value as BudgetUiState.Main).rawExpression)
      ?.takeIf { it > 0L }
    assertEquals(14_75L, prefillCents)

    val result = vm.addFavorite(
      label = "Bonus",
      type = TransactionType.INCOME,
      accountId = "acc_wants",
      toAccountId = null,
      categoryId = "cat_income",
      amountCents = prefillCents!!,
      note = "",
    )
    assertTrue(result is com.example.domain.FavoriteMutationResult.Success)
    val mainAfterAdd = vm.uiState.value as BudgetUiState.Main
    assertEquals("14.75", mainAfterAdd.rawExpression)
    assertEquals(TransactionType.INCOME, mainAfterAdd.transactionType)
  }

  @Test
  fun `widget launch contract round trips all actions including favorite and tally custom deep links`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val actions = listOf(
      WidgetLaunchAction.OpenHome,
      WidgetLaunchAction.QuickAddNeeds,
      WidgetLaunchAction.QuickAddWants,
      WidgetLaunchAction.QuickAddTransfer,
      WidgetLaunchAction.OpenFavorites,
      WidgetLaunchAction.EditTransaction("tx_42"),
      WidgetLaunchAction.QuickLogFavorite("fav_coffee"),
      WidgetLaunchAction.OpenDmzBills,
      WidgetLaunchAction.OpenDmzTallies,
      WidgetLaunchAction.OpenDmzTallyCustom,
      WidgetLaunchAction.OpenDmzTallyHistory,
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
  fun `tally widget snapshot and isolated mutations enforce zero leakage and current-month-only undo`() = runTest {
    val tempDir = kotlin.io.path.createTempDirectory("cadence_tally_widget").toFile()
    try {
      val dec2026 = YearMonth.of(2026, 12)
      val nov2026 = YearMonth.of(2026, 11)
      val jan2027 = YearMonth.of(2027, 1)

      val seed = sampleBudgetData(
        needsBalanceCents = 800_00L,
        wantsBalanceCents = 500_00L,
        tallyEntries = listOf(
          TallyEntry(id = "past_1", yearMonth = "2026-11", amountCents = 25_00L, timestampEpochMillis = 1_000L),
        ),
      )
      val repo = LocalJsonRepository(storageDir = tempDir, onDataChanged = null)
      repo.save(seed)

      // Empty current month falls back to "$0.00" + "ready to log" with Undo hidden/disabled
      val emptyModel = TallyWidgetSnapshotBuilder.build(repo.load().tallyEntries, currentYearMonth = dec2026)
      assertEquals("December 2026", emptyModel.monthLabel)
      assertEquals("$0.00", emptyModel.formattedTotalUsd)
      assertTrue(emptyModel.isEmpty)
      assertEquals("ready to log", emptyModel.statusSubtext)
      assertFalse(emptyModel.canUndoCurrentMonth)

      // Undo when current month is empty must NOT touch past November entries
      assertFalse(TallyWidgetMutations.undoCurrentMonth(repo, currentYearMonth = dec2026))
      assertEquals(1, repo.load().tallyEntries.size)

      // Background quick-adds +$1, +$5, +$10 -> $16.00 in Dec 2026
      assertTrue(TallyWidgetMutations.appendQuickAdd(repo, 100L, dec2026, timestampEpochMillis = 2_000L))
      assertTrue(TallyWidgetMutations.appendQuickAdd(repo, 500L, dec2026, timestampEpochMillis = 3_000L))
      assertTrue(TallyWidgetMutations.appendQuickAdd(repo, 1_000L, dec2026, timestampEpochMillis = 4_000L))

      val afterAdds = repo.load()
      val activeModel = TallyWidgetSnapshotBuilder.build(afterAdds.tallyEntries, currentYearMonth = dec2026)
      assertEquals("$16.00", activeModel.formattedTotalUsd)
      assertFalse(activeModel.isEmpty)
      assertEquals(3, activeModel.entryCount)
      assertTrue(activeModel.canUndoCurrentMonth)

      // Zero leakage into live History, Needs, Wants, or Safe-to-Spend
      assertTrue(afterAdds.transactions.isEmpty())
      assertEquals(800_00L, afterAdds.accounts.first { it.id == "acc_needs" }.currentBalanceCents)
      assertEquals(500_00L, afterAdds.accounts.first { it.id == "acc_wants" }.currentBalanceCents)

      // Undo removes only the latest +$10 entry in Dec 2026 -> $6.00 left
      assertTrue(TallyWidgetMutations.undoCurrentMonth(repo, currentYearMonth = dec2026))
      val afterUndo = TallyWidgetSnapshotBuilder.build(repo.load().tallyEntries, currentYearMonth = dec2026)
      assertEquals("$6.00", afterUndo.formattedTotalUsd)
      assertEquals(2, afterUndo.entryCount)
      assertTrue(afterUndo.canUndoCurrentMonth)

      // Automatic YearMonth rollover to Jan 2027 resets displayed total to "$0.00 ready to log"
      val rolledModel = TallyWidgetSnapshotBuilder.build(repo.load().tallyEntries, currentYearMonth = jan2027)
      assertEquals("January 2027", rolledModel.monthLabel)
      assertEquals("$0.00", rolledModel.formattedTotalUsd)
      assertTrue(rolledModel.isEmpty)
      assertEquals("ready to log", rolledModel.statusSubtext)
      assertFalse(rolledModel.canUndoCurrentMonth)

      // Past November entry stays untouched throughout
      val novModel = TallyWidgetSnapshotBuilder.build(repo.load().tallyEntries, currentYearMonth = nov2026)
      assertEquals("$25.00", novModel.formattedTotalUsd)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun `quick-log favorite and tally custom deep links pre-fill cleanly in ViewModel without clobbering`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = LocalJsonRepository(app.applicationContext)
    val coffeeFav = FavoriteEntry(
      id = "fav_coffee",
      label = "Coffee",
      type = TransactionType.EXPENSE,
      accountId = "acc_wants",
      categoryId = "cat_wants_online_shopping",
      amountCents = 6_50L,
      note = "Latte",
      sortOrder = 0,
    )
    runBlocking {
      repo.save(sampleBudgetData(favorites = listOf(coffeeFav)))
    }

    val vm = BudgetViewModel(app)
    repeat(20) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      if (vm.uiState.value is BudgetUiState.Main) return@repeat
      Thread.sleep(15)
    }
    assertTrue(vm.uiState.value is BudgetUiState.Main)

    // 1-tap Favorite pill deep-link pre-selects Wants account pill, defaults to Expense, and pre-fills amount/note
    vm.handleWidgetLaunchAction(WidgetLaunchAction.QuickLogFavorite("fav_coffee"))
    var main = vm.uiState.value as BudgetUiState.Main
    assertEquals(MainTab.HOME, main.selectedTab)
    assertEquals("acc_wants", main.selectedPillId)
    assertEquals("acc_wants", main.loggingAccountId)
    assertEquals(TransactionType.EXPENSE, main.transactionType)
    assertEquals("6.50", main.rawExpression)
    assertEquals("Latte", main.noteText)

    // Tally + Custom deep-link routes to DMZ -> Tallies tab and triggers the custom-add modal request
    vm.handleWidgetLaunchAction(WidgetLaunchAction.OpenDmzTallyCustom)
    main = vm.uiState.value as BudgetUiState.Main
    assertEquals(MainTab.DMZ, main.selectedTab)
    assertEquals(DmzSubTab.TALLIES, main.dmzSubTab)
    assertTrue(main.openTallyCustomRequestId > 0L)

    vm.consumeOpenTallyCustomRequest()
    main = vm.uiState.value as BudgetUiState.Main
    assertEquals(0L, main.openTallyCustomRequestId)
  }

  @Test
  fun `midnight rollover scheduler targets 5 seconds past next local midnight`() {
    val zone = ZoneId.of("America/Toronto")
    val beforeMidnight = ZonedDateTime.of(2026, 12, 31, 23, 55, 0, 0, zone)
    val expected = ZonedDateTime.of(2027, 1, 1, 0, 0, 5, 0, zone).toInstant().toEpochMilli()
    assertEquals(expected, WidgetRolloverScheduler.nextMidnightEpochMillis(beforeMidnight))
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

      val initial = repo.loadSync()
      assertFalse(initial.settings.onboardingComplete)
      assertFalse(File(tempDir, LocalJsonRepository.DEFAULT_FILE_NAME).exists())
      assertEquals(0, refreshCount)

      val saved = sampleBudgetData(needsBalanceCents = 456_78L)
      repo.save(saved)
      assertEquals(1, refreshCount)

      val synced = repo.loadSync()
      assertTrue(synced.settings.onboardingComplete)
      assertEquals(456_78L, synced.accounts.first { it.id == "acc_needs" }.currentBalanceCents)

      repo.resetForOnboarding()
      assertEquals(2, refreshCount)
      assertFalse(repo.loadSync().settings.onboardingComplete)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun `widget theme aligns outer and inner concentric radii to system widget corner radius`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val systemRadius = WidgetTheme.resolveSystemCornerRadiusDp(context)
    assertTrue(systemRadius >= 16.dp && systemRadius <= 32.dp)

    val palette = WidgetTheme.resolve(
      systemCornerRadiusDp = 28.dp,
    )
    assertEquals(28.dp, palette.outerCornerRadius)
    assertEquals(26.dp, palette.innerCornerRadius)
  }

  @Test
  fun `custom tally add persists fresh current-month total and count with zero live budget leakage`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = LocalJsonRepository(app.applicationContext)
    val currentYm = YearMonth.now()
    val seed = sampleBudgetData(
      needsBalanceCents = 800_00L,
      wantsBalanceCents = 500_00L,
      tallyEntries = listOf(
        TallyEntry(
          id = "tally_seed_777",
          yearMonth = currentYm.toString(),
          amountCents = 7_77L,
          timestampEpochMillis = 1_000L,
        ),
      ),
    )
    runBlocking { repo.save(seed) }

    val vm = BudgetViewModel(app)
    repeat(20) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      if (vm.uiState.value is BudgetUiState.Main) return@repeat
      Thread.sleep(15)
    }
    assertTrue(vm.uiState.value is BudgetUiState.Main)

    // Simulate + Custom add of $12.23 on top of existing $7.77 -> $20.00 across 2 entries
    vm.addTallyEntry(12_23L)
    repeat(30) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      val diskEntries = LocalJsonRepository(app.applicationContext.filesDir, onDataChanged = null)
        .loadSync()
        .tallyEntries
      if (diskEntries.size == 2) return@repeat
      Thread.sleep(15)
    }

    val freshDisk = LocalJsonRepository(app.applicationContext.filesDir, onDataChanged = null).loadSync()
    val freshTallyModel = TallyWidgetSnapshotBuilder.build(freshDisk.tallyEntries, currentYearMonth = currentYm)
    assertEquals("$20.00", freshTallyModel.formattedTotalUsd)
    assertEquals(2, freshTallyModel.entryCount)
    assertEquals("2 entries", freshTallyModel.statusSubtext)
    assertTrue(freshTallyModel.canUndoCurrentMonth)

    // Strict DMZ isolation: live History, Needs, and Wants are completely untouched
    assertTrue(freshDisk.transactions.isEmpty())
    assertEquals(800_00L, freshDisk.accounts.first { it.id == "acc_needs" }.currentBalanceCents)
    assertEquals(500_00L, freshDisk.accounts.first { it.id == "acc_wants" }.currentBalanceCents)
    assertTrue(LocalJsonRepository.fileLastModifiedMillis(app.applicationContext) > 0L)

    // Verify remaining Glance ActionCallbacks retain public zero-arg constructors
    assertNotNull(com.example.widget.TallyQuickAddAction::class.java.getDeclaredConstructor().newInstance())
    assertNotNull(com.example.widget.TallyUndoAction::class.java.getDeclaredConstructor().newInstance())
  }

  @Test
  fun `tally widget deep links route to DMZ Tallies and consume history sheet flag once`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = LocalJsonRepository(app.applicationContext)
    runBlocking { repo.save(sampleBudgetData()) }

    val vm = BudgetViewModel(app)
    repeat(20) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      if (vm.uiState.value is BudgetUiState.Main) return@repeat
      Thread.sleep(15)
    }
    assertTrue(vm.uiState.value is BudgetUiState.Main)

    // Header/total tap opens DMZ -> Tallies default view without opening any sheet
    vm.handleWidgetLaunchAction(WidgetLaunchAction.OpenDmzTallies)
    var main = vm.uiState.value as BudgetUiState.Main
    assertEquals(MainTab.DMZ, main.selectedTab)
    assertEquals(DmzSubTab.TALLIES, main.dmzSubTab)
    assertEquals(0L, main.openTallyHistoryRequestId)
    assertEquals(0L, main.openTallyCustomRequestId)

    // "N entries ›" tap opens DMZ -> Tallies with active-month Tally History sheet requested
    vm.handleWidgetLaunchAction(WidgetLaunchAction.OpenDmzTallyHistory)
    main = vm.uiState.value as BudgetUiState.Main
    assertEquals(MainTab.DMZ, main.selectedTab)
    assertEquals(DmzSubTab.TALLIES, main.dmzSubTab)
    assertTrue(main.openTallyHistoryRequestId > 0L)

    // Consuming the deep-link flag clears it so tab switches or re-entry never re-open the sheet
    vm.consumeOpenTallyHistoryRequest()
    main = vm.uiState.value as BudgetUiState.Main
    assertEquals(0L, main.openTallyHistoryRequestId)

    vm.selectTab(MainTab.HOME)
    vm.selectTab(MainTab.DMZ)
    main = vm.uiState.value as BudgetUiState.Main
    assertEquals(0L, main.openTallyHistoryRequestId)
  }

  @Test
  fun `per-entry tally delete updates disk state triggers refreshTallyOnlySuspend and preserves isolation`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = LocalJsonRepository(app.applicationContext)
    val currentYm = YearMonth.now()
    val pastYm = currentYm.minusMonths(1)
    val seed = sampleBudgetData(
      needsBalanceCents = 800_00L,
      wantsBalanceCents = 500_00L,
      tallyEntries = listOf(
        TallyEntry(
          id = "tally_past",
          yearMonth = pastYm.toString(),
          amountCents = 25_00L,
          timestampEpochMillis = 1_000L,
        ),
        TallyEntry(
          id = "tally_cur_1",
          yearMonth = currentYm.toString(),
          amountCents = 5_00L,
          timestampEpochMillis = 2_000L,
        ),
        TallyEntry(
          id = "tally_cur_2",
          yearMonth = currentYm.toString(),
          amountCents = 7_77L,
          timestampEpochMillis = 3_000L,
        ),
      ),
    )
    runBlocking { repo.save(seed) }

    val tallyRefreshCalls = java.util.concurrent.atomic.AtomicInteger(0)
    com.example.widget.WidgetUpdater.onTallyRefreshListener = { tallyRefreshCalls.incrementAndGet() }
    try {
      val vm = BudgetViewModel(app)
      repeat(20) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        if (vm.uiState.value is BudgetUiState.Main) return@repeat
        Thread.sleep(15)
      }
      assertTrue(vm.uiState.value is BudgetUiState.Main)
      tallyRefreshCalls.set(0)

      // Deleting an archived past-month entry is a no-op and does not trigger refresh
      vm.deleteTallyEntry("tally_past")
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      assertEquals(0, tallyRefreshCalls.get())

      // Delete active-month entry tally_cur_1 ($5.00), leaving tally_cur_2 ($7.77)
      vm.deleteTallyEntry("tally_cur_1")
      repeat(50) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val diskCount = LocalJsonRepository(app.applicationContext.filesDir, onDataChanged = null)
          .loadSync()
          .tallyEntries
          .size
        if (diskCount == 2 && tallyRefreshCalls.get() >= 1) return@repeat
        Thread.sleep(15)
      }

      assertTrue(tallyRefreshCalls.get() >= 1)

      val main = vm.uiState.value as BudgetUiState.Main
      assertEquals(7_77L, main.tallySnapshot.currentMonthTotalCents)
      assertEquals(1, main.tallySnapshot.currentMonthEntryCount)
      assertEquals(listOf("tally_cur_2"), main.tallySnapshot.currentMonthEntries.map { it.id })
      assertEquals(listOf("tally_past"), main.tallySnapshot.pastMonths.first().entries.map { it.id })

      // Verify persisted disk snapshot matches and live budget accounts/transactions are untouched
      val freshDisk = LocalJsonRepository(app.applicationContext.filesDir, onDataChanged = null).loadSync()
      val freshTallyModel = TallyWidgetSnapshotBuilder.build(freshDisk.tallyEntries, currentYearMonth = currentYm)
      assertEquals("$7.77", freshTallyModel.formattedTotalUsd)
      assertEquals(1, freshTallyModel.entryCount)
      assertEquals("1 entry", freshTallyModel.statusSubtext)
      assertTrue(freshDisk.transactions.isEmpty())
      assertEquals(800_00L, freshDisk.accounts.first { it.id == "acc_needs" }.currentBalanceCents)
      assertEquals(500_00L, freshDisk.accounts.first { it.id == "acc_wants" }.currentBalanceCents)
    } finally {
      com.example.widget.WidgetUpdater.onTallyRefreshListener = null
    }
  }

  @Test
  fun `tally widget history pill hides cleanly when empty and hero font scales for large totals`() {
    val dec2026 = YearMonth.of(2026, 12)
    val emptyModel = TallyWidgetSnapshotBuilder.build(emptyList(), currentYearMonth = dec2026)
    assertNull(CadenceTallyWidget.resolveHistoryPillLabel(emptyModel))
    assertEquals("ready to log", emptyModel.statusSubtext)

    val singleModel = TallyWidgetSnapshotBuilder.build(
      listOf(TallyEntry("t1", "2026-12", 7_77L, 1_000L)),
      currentYearMonth = dec2026,
    )
    assertEquals("1 entry ›", CadenceTallyWidget.resolveHistoryPillLabel(singleModel))
    assertEquals(24, CadenceTallyWidget.resolveHeroFontSizeSp(singleModel.formattedTotalUsd))

    val largeEntries = (1..12).map { idx ->
      TallyEntry("t_$idx", "2026-12", 102_88L, idx * 1_000L)
    }
    val largeModel = TallyWidgetSnapshotBuilder.build(largeEntries, currentYearMonth = dec2026)
    assertEquals("12 entries ›", CadenceTallyWidget.resolveHistoryPillLabel(largeModel))
    assertEquals(21, CadenceTallyWidget.resolveHeroFontSizeSp(largeModel.formattedTotalUsd))
    assertEquals(18, CadenceTallyWidget.resolveHeroFontSizeSp("$12,345.67"))
  }
}
