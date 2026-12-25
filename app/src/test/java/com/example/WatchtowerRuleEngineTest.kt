package com.example

import com.example.domain.SettingsManager
import com.example.domain.WatchtowerCategorizationResult
import com.example.domain.WatchtowerEvaluationResult
import com.example.domain.WatchtowerMatchStage
import com.example.domain.WatchtowerRuleEngine
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.NotificationActionType
import com.example.model.NotificationRule
import com.example.model.RecentNotificationItem
import com.example.model.TransactionType
import com.example.model.WatchtowerHistoryEntry
import com.example.model.WatchtowerOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchtowerRuleEngineTest {

  private fun sampleBudgetData(rules: List<NotificationRule> = emptyList()): BudgetData {
    val accounts = listOf(
      Account(
        id = "acc_needs",
        name = "Needs Checking",
        role = AccountRole.NEEDS,
        currentBalanceCents = 200_000L,
        startOfMonthBalanceCents = 200_000L,
        monthInflowCents = 200_000L,
      ),
      Account(
        id = "acc_wants",
        name = "Wants Spending",
        role = AccountRole.WANTS,
        currentBalanceCents = 100_000L,
        startOfMonthBalanceCents = 100_000L,
        monthInflowCents = 100_000L,
      ),
    )
    return BudgetData(
      accounts = accounts,
      categories = TestCategoryFixtures.defaults(),
      transactions = emptyList(),
      settings = AppSettings(activeMonthKey = "2026-12"),
      notificationRules = rules,
    )
  }

  @Test
  fun appMatch_anyAppAndMultiAppCaseInsensitive() {
    val anyAppRule = NotificationRule(
      id = "r1",
      enabled = true,
      actionType = NotificationActionType.INBOX,
    )
    assertTrue(WatchtowerRuleEngine.matches(anyAppRule, "com.bank.app", "Alert", "Spent $5.00"))

    val multiAppRule = NotificationRule(
      id = "r2",
      enabled = true,
      packageNames = listOf("com.bank.one", "com.bank.two"),
      actionType = NotificationActionType.INBOX,
    )
    assertTrue(WatchtowerRuleEngine.matches(multiAppRule, "COM.BANK.TWO", "Alert", "Spent $5.00"))
    assertFalse(WatchtowerRuleEngine.matches(multiAppRule, "com.other.app", "Alert", "Spent $5.00"))
  }

  @Test
  fun stackableFilters_combineDollarAmountContainsAndExcludes_inStrictOrder() {
    val rule = NotificationRule(
      id = "r_stacked",
      enabled = true,
      packageNames = listOf("com.simplii.mobile"),
      containsFilters = listOf("spent, starbucks"),
      excludesFilters = listOf("refund, declined", "verification code"),
      requireDollarAmount = true,
      actionType = NotificationActionType.EXPENSE,
    )

    // Verify comma-separated and multi-chip phrase normalization
    assertEquals(listOf("spent", "starbucks"), rule.effectiveContainsFilters())
    assertEquals(listOf("refund", "declined", "verification code"), rule.effectiveExcludesFilters())
    assertEquals(listOf("$1,250.00"), NotificationRule.splitFilterPhrase("$1,250.00"))

    // 1. App mismatch short-circuits FIRST (even when currency is missing, contains is missing, and excludes matches)
    assertEquals(
      WatchtowerMatchStage.APP_MISMATCH,
      WatchtowerRuleEngine.evaluateMatchStage(
        rule = rule,
        packageName = "com.other.app",
        title = "Refund",
        body = "No money here",
      ),
    )

    // 2. Currency / dollar-amount check runs SECOND (before contains and excludes)
    assertEquals(
      WatchtowerMatchStage.MISSING_CURRENCY_AMOUNT,
      WatchtowerRuleEngine.evaluateMatchStage(
        rule = rule,
        packageName = "com.simplii.mobile",
        title = "Refund",
        body = "Rewards update without dollar amount",
      ),
    )

    // 3. Case-insensitive contains check runs THIRD (before excludes)
    assertEquals(
      WatchtowerMatchStage.MISSING_CONTAINS,
      WatchtowerRuleEngine.evaluateMatchStage(
        rule = rule,
        packageName = "com.simplii.mobile",
        title = "Refund",
        body = "You spent $6.50 at Grocery Store refund",
      ),
    )

    // 4. Case-insensitive excludes check runs FOURTH — any excluded phrase blocks rule trigger
    assertEquals(
      WatchtowerMatchStage.BLOCKED_BY_EXCLUDES,
      WatchtowerRuleEngine.evaluateMatchStage(
        rule = rule,
        packageName = "com.simplii.mobile",
        title = "Card Notice",
        body = "You SPENT $6.50 at STARBUCKS - REFUND processed",
      ),
    )
    assertFalse(
      WatchtowerRuleEngine.matches(
        rule = rule,
        packageName = "com.simplii.mobile",
        title = "Card Notice",
        body = "You SPENT $6.50 at STARBUCKS (DECLINED)",
      ),
    )

    // 5. All conditions satisfied (case-insensitive) -> MATCHED
    assertEquals(
      WatchtowerMatchStage.MATCHED,
      WatchtowerRuleEngine.evaluateMatchStage(
        rule = rule,
        packageName = "COM.SIMPLII.MOBILE",
        title = "Card Purchase",
        body = "You SPENT CAD 6.50 at STARBUCKS Reserve",
      ),
    )
    assertTrue(
      WatchtowerRuleEngine.matches(
        rule = rule,
        packageName = "com.simplii.mobile",
        title = "Card Purchase",
        body = "You spent $6.50 at Starbucks",
      ),
    )
  }

  @Test
  fun actionRouting_expenseIncomeInboxIgnoreAndSkipped_deduplicatesInboxMatches() {
    val rules = listOf(
      NotificationRule(
        id = "r_expense",
        enabled = true,
        containsFilters = listOf("spent"),
        requireDollarAmount = true,
        actionType = NotificationActionType.EXPENSE,
      ),
      NotificationRule(
        id = "r_income",
        enabled = true,
        containsFilters = listOf("deposited"),
        requireDollarAmount = true,
        actionType = NotificationActionType.INCOME,
      ),
      NotificationRule(
        id = "r_inbox",
        enabled = true,
        containsFilters = listOf("review"),
        actionType = NotificationActionType.INBOX,
      ),
      NotificationRule(
        id = "r_ignore",
        enabled = true,
        containsFilters = listOf("promo"),
        actionType = NotificationActionType.IGNORE,
      ),
    )

    val initial = sampleBudgetData(rules)

    // Expense
    val (afterExpense, resExp) = WatchtowerRuleEngine.applyNotification(
      initial, "com.bank", "Bank", "Card Alert", "You spent $12.34 at Loblaws", 1_700_000_000_000L
    )
    assertEquals(WatchtowerOutcome.EXPENSE, resExp.outcome)
    assertEquals(1, afterExpense.transactions.size)
    assertEquals(TransactionType.EXPENSE, afterExpense.transactions.first().type)
    assertEquals(1234L, afterExpense.transactions.first().amountCents)
    assertEquals("Loblaws", afterExpense.transactions.first().note)
    assertEquals("cat_needs_groceries", afterExpense.transactions.first().categoryId)
    assertEquals(1, afterExpense.watchtowerHistory.size)

    // Income
    val (afterIncome, resInc) = WatchtowerRuleEngine.applyNotification(
      afterExpense, "com.bank", "Bank", "PayPal", "PayPal transfer deposited $500.00", 1_700_000_001_000L
    )
    assertEquals(WatchtowerOutcome.INCOME, resInc.outcome)
    assertEquals(2, afterIncome.transactions.size)
    assertEquals(TransactionType.INCOME, afterIncome.transactions.last().type)
    assertEquals("cat_income_paypal", afterIncome.transactions.last().categoryId)

    // Inbox (and duplicate Inbox arrival does not stack duplicate unhandled CaughtNotification rows)
    val (afterInbox1, resInb1) = WatchtowerRuleEngine.applyNotification(
      afterIncome, "com.bank", "Bank", "Notice", "Please review statement", 1_700_000_002_000L
    )
    assertEquals(WatchtowerOutcome.INBOX, resInb1.outcome)
    assertEquals(1, afterInbox1.caughtNotifications.size)

    val (afterInboxDup, _) = WatchtowerRuleEngine.applyNotification(
      afterInbox1, "com.bank", "Bank", "Notice", "Please review statement", 1_700_000_002_500L
    )
    assertEquals(1, afterInboxDup.caughtNotifications.size)

    // Ignore
    val (afterIgnore, resIgn) = WatchtowerRuleEngine.applyNotification(
      afterInboxDup, "com.bank", "Bank", "Offer", "Special promo inside", 1_700_000_003_000L
    )
    assertEquals(WatchtowerOutcome.IGNORED, resIgn.outcome)
    assertEquals(2, afterIgnore.transactions.size)
    assertEquals(1, afterIgnore.caughtNotifications.size)

    // Skipped
    val (afterSkip, resSkip) = WatchtowerRuleEngine.applyNotification(
      afterIgnore, "com.other", "Other", "Hello", "Nothing matches", 1_700_000_004_000L
    )
    assertEquals(WatchtowerOutcome.SKIPPED, resSkip.outcome)
    assertEquals(6, afterSkip.watchtowerHistory.size)
  }

  @Test
  fun sharedAutoCategorizer_resolvesNeedsWantsIncomeFallback_andGuardsStaleCategoryIds() {
    val data = sampleBudgetData()

    // 1. Needs expense: Groceries + generic alert title merchant extraction
    val groceries = WatchtowerRuleEngine.categorizeNotification(
      accounts = data.accounts,
      categories = data.categories,
      packageName = "com.simplii.mobile",
      appLabel = "Simplii",
      title = "Purchase Alert",
      body = "You spent $84.20 at Loblaws Supermarket on card ending 4321",
    )
    assertEquals(TransactionType.EXPENSE, groceries.transactionType)
    assertEquals(8420L, groceries.amountCents)
    assertEquals("Loblaws Supermarket", groceries.normalizedMerchantOrSender)
    assertEquals("acc_needs", groceries.targetAccountId)
    assertEquals("cat_needs_groceries", groceries.targetCategoryId)

    // 2. Needs expense: Bills
    val bills = WatchtowerRuleEngine.categorizeNotification(
      accounts = data.accounts,
      categories = data.categories,
      packageName = "com.simplii.mobile",
      appLabel = "Simplii",
      title = "Hydro One",
      body = "Pre-authorized electricity bill payment of CAD 112.40",
    )
    assertEquals(TransactionType.EXPENSE, bills.transactionType)
    assertEquals("acc_needs", bills.targetAccountId)
    assertEquals("cat_needs_bills", bills.targetCategoryId)

    // 3. Needs expense: Car / Fuel
    val car = WatchtowerRuleEngine.categorizeNotification(
      accounts = data.accounts,
      categories = data.categories,
      packageName = "com.google.android.apps.walletnfcrel",
      appLabel = "Google Wallet",
      title = "Tap payment",
      body = "Spent $52.10 at Petro-Canada fuel",
    )
    assertEquals(TransactionType.EXPENSE, car.transactionType)
    assertEquals("acc_needs", car.targetAccountId)
    assertEquals("cat_needs_car", car.targetCategoryId)

    // 4. Wants expense: Online Shopping + "credit card" must NOT misclassify as Income
    val shopping = WatchtowerRuleEngine.categorizeNotification(
      accounts = data.accounts,
      categories = data.categories,
      packageName = "com.tangerine.clients",
      appLabel = "Tangerine",
      title = "Credit Card Alert",
      body = "Charged $39.99 to your credit card at Amazon.ca checkout",
    )
    assertEquals(TransactionType.EXPENSE, shopping.transactionType)
    assertEquals("Amazon.ca", shopping.normalizedMerchantOrSender)
    assertEquals("acc_wants", shopping.targetAccountId)
    assertEquals("cat_wants_online_shopping", shopping.targetCategoryId)

    // 5. Income: PayPal & Benefits
    val paypalIncome = WatchtowerRuleEngine.categorizeNotification(
      accounts = data.accounts,
      categories = data.categories,
      packageName = "com.paypal.android.p2pmobile",
      appLabel = "PayPal",
      title = "PayPal",
      body = "You received USD 75.00 from Jordan",
    )
    assertEquals(TransactionType.INCOME, paypalIncome.transactionType)
    assertEquals(7500L, paypalIncome.amountCents)
    assertEquals("acc_needs", paypalIncome.targetAccountId)
    assertEquals("cat_income_paypal", paypalIncome.targetCategoryId)

    val benefitIncome = WatchtowerRuleEngine.categorizeNotification(
      accounts = data.accounts,
      categories = data.categories,
      packageName = "com.simplii.mobile",
      appLabel = "Simplii",
      title = "Direct Deposit",
      body = "Canada GST tax credit benefit deposited $162.50",
    )
    assertEquals(TransactionType.INCOME, benefitIncome.transactionType)
    assertEquals("acc_needs", benefitIncome.targetAccountId)
    assertEquals("cat_income_benefits", benefitIncome.targetCategoryId)

    // 6. Deterministic fallback when no strong keyword matches
    val fallback = WatchtowerRuleEngine.categorizeNotification(
      accounts = data.accounts,
      categories = data.categories,
      packageName = "com.tangerine.clients",
      appLabel = "Tangerine",
      title = "ZQ99 Enterprises",
      body = "Paid $23.00",
    )
    assertEquals(TransactionType.EXPENSE, fallback.transactionType)
    assertEquals("acc_wants", fallback.targetAccountId)
    assertEquals(SettingsManager.CATEGORY_PARENT_WANTS_ID, fallback.targetCategoryId)

    // 7. Stale / deleted preferredCategoryId and preferredAccountId guard
    val staleGuarded = WatchtowerRuleEngine.categorizeNotification(
      accounts = data.accounts,
      categories = data.categories,
      packageName = "com.tangerine.clients",
      appLabel = "Tangerine",
      title = "Amazon Order",
      body = "Spent $29.00 at Amazon",
      preferredAccountId = "acc_deleted_ghost",
      preferredCategoryId = "cat_deleted_ghost",
    )
    assertNotNull(staleGuarded.targetAccountId)
    assertTrue(data.accounts.any { it.id == staleGuarded.targetAccountId })
    assertEquals("cat_wants_online_shopping", staleGuarded.targetCategoryId)
  }

  @Test
  fun autoLogOverdraft_parksExpenseToInboxWithoutWritingTransaction() {
    val lowBalance = sampleBudgetData(
      rules = listOf(
        NotificationRule(
          id = "r_expense",
          enabled = true,
          requireDollarAmount = true,
          actionType = NotificationActionType.EXPENSE,
          defaultAccountId = "acc_needs",
        ),
      ),
    ).let { data ->
      data.copy(
        accounts = data.accounts.map { account ->
          if (account.id == "acc_needs") {
            account.copy(currentBalanceCents = 500L, startOfMonthBalanceCents = 500L, monthInflowCents = 500L)
          } else {
            account
          }
        },
      )
    }

    val (after, result) = WatchtowerRuleEngine.applyNotification(
      lowBalance,
      "com.bank",
      "Bank",
      "Card Alert",
      "You spent $12.34 at Loblaws",
      1_700_000_000_000L,
    )

    assertEquals(WatchtowerOutcome.INBOX, result.outcome)
    assertTrue(after.transactions.isEmpty())
    assertEquals(500L, after.accounts.first { it.id == "acc_needs" }.currentBalanceCents)
    assertEquals(1, after.caughtNotifications.size)
    assertEquals("r_expense", after.caughtNotifications.single().ruleId)
    assertEquals(WatchtowerOutcome.INBOX, after.watchtowerHistory.single().outcome)
    assertFalse(after.caughtNotifications.single().handled)
  }

  @Test
  fun autoLogInvalidAmount_parksExpenseToInboxWithoutWritingTransaction() {
    val rule = NotificationRule(
      id = "r_expense",
      enabled = true,
      requireDollarAmount = true,
      actionType = NotificationActionType.EXPENSE,
      defaultAccountId = "acc_needs",
    )
    val history = WatchtowerHistoryEntry(
      id = "hist_invalid_amount",
      packageName = "com.bank",
      appLabel = "Bank",
      title = "Card Alert",
      body = "You spent $12.34 at Loblaws",
      timestampMillis = 1_700_000_000_000L,
      matchedRuleId = rule.id,
      outcome = WatchtowerOutcome.EXPENSE,
      parsedAmount = 12.34,
    )
    val data = sampleBudgetData(rules = listOf(rule)).copy(watchtowerHistory = listOf(history))
    val categorization = WatchtowerCategorizationResult(
      parsedAmount = 12.34,
      amountCents = 1_234L,
      transactionType = TransactionType.EXPENSE,
      inferredActionType = NotificationActionType.EXPENSE,
      normalizedMerchantOrSender = "Loblaws",
      targetAccountId = "missing_account",
      targetCategoryId = "cat_needs_groceries",
    )

    val (after, result) = WatchtowerRuleEngine.applyMatchedAutoLog(
      data = data,
      rule = rule,
      result = WatchtowerEvaluationResult(rule, 12.34, WatchtowerOutcome.EXPENSE),
      packageName = "com.bank",
      appLabel = "Bank",
      title = "Card Alert",
      body = "You spent $12.34 at Loblaws",
      categorization = categorization,
      timestampMillis = 1_700_000_000_000L,
      transactionType = TransactionType.EXPENSE,
    )

    assertEquals(WatchtowerOutcome.INBOX, result.outcome)
    assertTrue(after.transactions.isEmpty())
    assertEquals(1, after.caughtNotifications.size)
    assertEquals("r_expense", after.caughtNotifications.single().ruleId)
    assertEquals(WatchtowerOutcome.INBOX, after.watchtowerHistory.single().outcome)
    assertFalse(after.caughtNotifications.single().handled)
  }

  @Test
  fun autoLogInvalidTransferAccounts_parksToInboxWithoutWritingTransaction() {
    val rule = NotificationRule(
      id = "r_transfer",
      enabled = true,
      requireDollarAmount = true,
      actionType = NotificationActionType.EXPENSE,
      defaultAccountId = "acc_needs",
    )
    val history = WatchtowerHistoryEntry(
      id = "hist_invalid_transfer",
      packageName = "com.bank",
      appLabel = "Bank",
      title = "Transfer Alert",
      body = "Moved $20.00",
      timestampMillis = 1_700_000_000_000L,
      matchedRuleId = rule.id,
      outcome = WatchtowerOutcome.EXPENSE,
      parsedAmount = 20.00,
    )
    val data = sampleBudgetData(rules = listOf(rule)).copy(watchtowerHistory = listOf(history))
    val categorization = WatchtowerCategorizationResult(
      parsedAmount = 20.00,
      amountCents = 2_000L,
      transactionType = TransactionType.TRANSFER,
      inferredActionType = NotificationActionType.EXPENSE,
      normalizedMerchantOrSender = "Transfer",
      targetAccountId = "acc_needs",
      targetCategoryId = null,
    )

    val (after, result) = WatchtowerRuleEngine.applyMatchedAutoLog(
      data = data,
      rule = rule,
      result = WatchtowerEvaluationResult(rule, 20.00, WatchtowerOutcome.EXPENSE),
      packageName = "com.bank",
      appLabel = "Bank",
      title = "Transfer Alert",
      body = "Moved $20.00",
      categorization = categorization,
      timestampMillis = 1_700_000_000_000L,
      transactionType = TransactionType.TRANSFER,
      toAccountId = null,
    )

    assertEquals(WatchtowerOutcome.INBOX, result.outcome)
    assertTrue(after.transactions.isEmpty())
    assertEquals(1, after.caughtNotifications.size)
    assertEquals(WatchtowerOutcome.INBOX, after.watchtowerHistory.single().outcome)
    assertFalse(after.caughtNotifications.single().handled)
  }

  @Test
  fun savedRuleReplay_matchesUnhandledHistoryAndLogsOnOriginalTimestamp() {
    val rule = NotificationRule(
      id = "rule_himmel",
      enabled = true,
      packageNames = listOf("com.simplii.mobile"),
      containsFilters = listOf("himmel"),
      requireDollarAmount = true,
      actionType = NotificationActionType.EXPENSE,
      defaultAccountId = "acc_needs",
    )
    val older = RecentNotificationItem(
      id = "recent_old",
      packageName = "com.simplii.mobile",
      appLabel = "Simplii",
      title = "Purchase",
      body = "You spent $8.40 at Himmel",
      timestampMillis = 1_700_000_000_000L,
      parsedAmount = 8.40,
    )
    val newer = older.copy(
      id = "recent_new",
      body = "You spent $11.10 at Himmel",
      timestampMillis = 1_700_086_400_000L,
      parsedAmount = 11.10,
    )
    val alreadyHandled = older.copy(
      id = "recent_done",
      body = "You spent $3.00 at Himmel",
      parsedAmount = 3.00,
      ruleHandled = true,
    )
    val skipped = older.copy(
      id = "recent_other",
      body = "You spent $9.00 at Metro",
      parsedAmount = 9.00,
    )
    val preview = WatchtowerRuleEngine.replayPreview(
      rule = rule,
      items = listOf(newer, alreadyHandled, skipped, older),
    )
    assertEquals(2, preview.matchCount)
    assertEquals(1950L, preview.totalAmountCents)
    assertEquals(listOf("recent_old", "recent_new"), preview.itemIds)

    var data = sampleBudgetData(rules = listOf(rule))
    data = WatchtowerRuleEngine.applySavedRuleToRecentItem(data, rule, older).first
    data = WatchtowerRuleEngine.applySavedRuleToRecentItem(data, rule, newer).first
    assertEquals(2, data.transactions.size)
    assertEquals(840L, data.transactions[0].amountCents)
    assertEquals(1_700_000_000_000L, data.transactions[0].timestampEpochMillis)
    assertEquals(1110L, data.transactions[1].amountCents)
    assertEquals(1_700_086_400_000L, data.transactions[1].timestampEpochMillis)
  }
}
