package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalJsonRepository
import com.example.data.RecentNotificationStore
import com.example.domain.Stage1FinanceSignal
import com.example.domain.WatchtowerRuleEngine
import com.example.domain.WatchtowerStage1Helper
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.CaughtNotificationOrigin
import com.example.model.NotificationActionType
import com.example.model.NotificationRule
import com.example.model.RecentNotificationItem
import com.example.model.TransactionType
import com.example.model.WatchtowerOutcome
import com.example.ui.BudgetUiState
import com.example.ui.BudgetViewModel
import com.example.ui.MainTab
import com.example.ui.settings.NotificationRulesScreen
import com.example.ui.theme.CadenceTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class WatchtowerStage1AndHistoryTest {

  @get:Rule
  val composeRule = createComposeRule()

  @After
  fun restoreStage1Flag() {
    WatchtowerStage1Helper.isEnabled = WatchtowerStage1Helper.DEFAULT_ENABLED
  }

  private fun seedBudgetData(rules: List<NotificationRule> = emptyList()): BudgetData {
    return BudgetData(
      accounts = listOf(
        Account(
          id = "acc_needs",
          name = "Simplii Needs",
          role = AccountRole.NEEDS,
          currentBalanceCents = 200_000L,
          startOfMonthBalanceCents = 200_000L,
          monthInflowCents = 200_000L,
        ),
        Account(
          id = "acc_wants",
          name = "Tangerine Wants",
          role = AccountRole.WANTS,
          currentBalanceCents = 100_000L,
          startOfMonthBalanceCents = 100_000L,
          monthInflowCents = 100_000L,
        ),
      ),
      categories = TestCategoryFixtures.defaults(),
      transactions = emptyList(),
      settings = AppSettings(
        onboardingComplete = true,
        activeMonthKey = "2026-12",
        wantsKeepPercent = 20,
        masterNotificationToggle = true,
      ),
      notificationRules = rules,
    )
  }

  @Test
  fun rollingRecentHistory_evictsPastCap_andPreservesFlagsAcrossDiskReloadAndShadeMerge() {
    val tempDir = kotlin.io.path.createTempDirectory("watchtower_recent_cap").toFile()
    try {
      val cap = RecentNotificationStore.MAX_RECENT_ITEMS
      assertEquals(10_000, cap)

      val seeded = (1..cap).map { idx ->
        RecentNotificationItem(
          id = "item_$idx",
          notificationKey = "key_$idx",
          packageName = "com.chat.app",
          appLabel = "Chat",
          title = "Contact $idx",
          body = "Hello number $idx",
          timestampMillis = idx * 1_000L,
          ruleHandled = (idx == cap),
          matchedRuleId = if (idx == cap) "rule_1" else null,
          nearMatchCandidate = (idx == cap - 1),
        )
      }
      RecentNotificationStore.replaceAllInDir(tempDir, seeded, publishToGlobalFlow = false)
      for (idx in (cap + 1)..(cap + 7)) {
        RecentNotificationStore.recordLiveInDir(
          storageDir = tempDir,
          item = RecentNotificationItem(
            id = "item_$idx",
            notificationKey = "key_$idx",
            packageName = "com.chat.app",
            appLabel = "Chat",
            title = "Contact $idx",
            body = "Hello number $idx",
            timestampMillis = idx * 1_000L,
          ),
          publishToGlobalFlow = false,
        )
      }

      val reloaded = RecentNotificationStore.loadFromDir(tempDir, publishToGlobalFlow = false)
      assertEquals(cap, reloaded.size)
      assertEquals("item_${cap + 7}", reloaded.first().id)
      assertEquals("item_8", reloaded.last().id)
      assertTrue(reloaded.none { it.id in listOf("item_1", "item_7") })

      // Verify persisted ruleHandled and nearMatchCandidate flags survive disk round-trip
      val newestHandled = reloaded.first { it.id == "item_$cap" }
      assertTrue(newestHandled.ruleHandled)
      assertEquals("rule_1", newestHandled.matchedRuleId)
      assertFalse(newestHandled.nearMatchCandidate)

      val near = reloaded.first { it.id == "item_${cap - 1}" }
      assertTrue(near.nearMatchCandidate)
      assertFalse(near.nearMatchDismissed)

      // Active-shade hydration with identical content signature must NOT wipe ruleHandled=true
      val afterShadeMerge = RecentNotificationStore.mergeActiveShadeInDir(
        storageDir = tempDir,
        shadeItems = listOf(
          RecentNotificationItem(
            id = "shade_dup",
            notificationKey = "key_$cap",
            packageName = "com.chat.app",
            appLabel = "Chat",
            title = "Contact $cap",
            body = "Hello number $cap",
            timestampMillis = cap * 1_000L,
            ruleHandled = false,
          ),
        ),
        publishToGlobalFlow = false,
      )
      assertEquals(cap, afterShadeMerge.size)
      assertTrue(afterShadeMerge.first { it.title == "Contact $cap" }.ruleHandled)

      // Dismissing near-match prompt persists cleanly without removing item from rolling history
      val afterDismiss = RecentNotificationStore.dismissNearMatchInDir(
        storageDir = tempDir,
        itemId = "item_${cap - 1}",
        publishToGlobalFlow = false,
      )
      assertEquals(cap, afterDismiss.size)
      assertTrue(afterDismiss.first { it.id == "item_${cap - 1}" }.nearMatchDismissed)

      val afterHandled = RecentNotificationStore.markHandledInDir(
        storageDir = tempDir,
        itemId = "item_8",
        matchedRuleId = "rule_catchup",
        publishToGlobalFlow = false,
      )
      assertTrue(afterHandled.first { it.id == "item_8" }.ruleHandled)
      assertEquals("rule_catchup", afterHandled.first { it.id == "item_8" }.matchedRuleId)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun parkedQueue_isIsolatedFromRollingEviction_andListenerKeepsEvaluatingPastCap() {
    val budgetDir = kotlin.io.path.createTempDirectory("watchtower_park_budget").toFile()
    val recentDir = kotlin.io.path.createTempDirectory("watchtower_park_recent").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = budgetDir)
      repo.saveSync(seedBudgetData())
      val cooldown = mutableMapOf<String, Long>()
      val watermark = 1_000L

      // 1. Incoming strong unhandled finance candidate #1 -> auto-parked
      val firstRes = WatchtowerRuleEngine.processListenerNotification(
        recentStorageDir = recentDir,
        publishRecentToGlobalFlow = false,
        repository = repo,
        notificationKey = "k_fin_1",
        packageName = "com.simplii.mobile",
        appLabel = "Simplii",
        title = "Purchase Alert",
        body = "You spent $42.80 at Grocery Mart",
        postTimeMillis = 2_000L,
        messageTimestampMillis = 2_000L,
        watermarkMillis = watermark,
        cooldownMap = cooldown,
        nowMillis = 2_000L,
      )
      assertFalse(firstRes.ruleHandled)
      assertEquals(Stage1FinanceSignal.STRONG_AUTO_PARK, firstRes.stage1Signal)
      assertNotNull(firstRes.autoParkedItem)

      // 2. Incoming near-match #2 -> flagged for prompt, then manually parked by user
      val secondRes = WatchtowerRuleEngine.processListenerNotification(
        recentStorageDir = recentDir,
        publishRecentToGlobalFlow = false,
        repository = repo,
        notificationKey = "k_near_2",
        packageName = "com.tangerine.clients",
        appLabel = "Tangerine",
        title = "Statement Ready",
        body = "Your monthly credit card statement is available",
        postTimeMillis = 3_000L,
        messageTimestampMillis = 3_000L,
        watermarkMillis = watermark,
        cooldownMap = cooldown,
        nowMillis = 3_000L,
      )
      assertEquals(Stage1FinanceSignal.NEAR_MATCH_PROMPT, secondRes.stage1Signal)
      assertEquals(1, repo.loadSync().activeParkedNotifications.size) // Not auto-parked!

      val nearRecentItem = secondRes.recentSnapshot.first { it.title == "Statement Ready" }
      assertTrue(
        WatchtowerStage1Helper.shouldOfferNearMatchPrompt(
          nearRecentItem,
          repo.loadSync().activeParkedNotifications,
        )
      )
      val manuallyParkedData = WatchtowerStage1Helper.parkFromRecentItem(
        data = repo.loadSync(),
        item = nearRecentItem,
        origin = CaughtNotificationOrigin.STAGE1_NEAR_MATCH,
      )
      repo.saveSync(manuallyParkedData)
      assertEquals(2, repo.loadSync().activeParkedNotifications.size)

      // 3. Fill Recent History past the cap so both early items are evicted from the rolling store
      val cap = RecentNotificationStore.MAX_RECENT_ITEMS
      val flood = (1..(cap + 10)).map { i ->
        RecentNotificationItem(
          id = "chat_$i",
          notificationKey = "k_chat_$i",
          packageName = "com.whatsapp",
          appLabel = "WhatsApp",
          title = "Friend",
          body = "Casual message number $i",
          timestampMillis = 10_000L + i * 1_000L,
        )
      }
      RecentNotificationStore.replaceAllInDir(recentDir, flood, publishToGlobalFlow = false)

      val rollingAfterFlood = RecentNotificationStore.loadFromDir(recentDir, publishToGlobalFlow = false)
      assertEquals(cap, rollingAfterFlood.size)
      assertTrue(rollingAfterFlood.none { it.packageName == "com.simplii.mobile" })
      assertTrue(rollingAfterFlood.none { it.packageName == "com.tangerine.clients" })

      // Parked queue MUST still retain both parked items untouched
      val parkedAfterFlood = repo.loadSync().activeParkedNotifications
      assertEquals(2, parkedAfterFlood.size)
      assertTrue(parkedAfterFlood.any { it.rawBody.contains("$42.80") })
      assertTrue(parkedAfterFlood.any { it.rawTitle == "Statement Ready" })

      // 4. Listener continues evaluating a later finance notification past the history cap
      val lateFinanceRes = WatchtowerRuleEngine.processListenerNotification(
        recentStorageDir = recentDir,
        publishRecentToGlobalFlow = false,
        repository = repo,
        notificationKey = "k_fin_late",
        packageName = "com.google.android.apps.walletnfcrel",
        appLabel = "Google Wallet",
        title = "Tap payment",
        body = "CAD 15.25 at Pharmacy",
        postTimeMillis = 90_000L,
        messageTimestampMillis = 90_000L,
        watermarkMillis = watermark,
        cooldownMap = cooldown,
        nowMillis = 90_000L,
      )
      assertEquals(Stage1FinanceSignal.STRONG_AUTO_PARK, lateFinanceRes.stage1Signal)
      assertEquals(3, repo.loadSync().activeParkedNotifications.size)
      assertEquals(RecentNotificationStore.MAX_RECENT_ITEMS, RecentNotificationStore.loadFromDir(recentDir, publishToGlobalFlow = false).size)
    } finally {
      budgetDir.deleteRecursively()
      recentDir.deleteRecursively()
    }
  }

  @Test
  fun nearMatchAndStage1Helper_distinguishesStrongNearMatchNoise_andRespectsDisableFlag() {
    // Strong candidates
    assertEquals(
      Stage1FinanceSignal.STRONG_AUTO_PARK,
      WatchtowerStage1Helper.evaluateUnhandled(
        packageName = "com.google.android.apps.messaging",
        appLabel = "Messages",
        title = "Bank Alert",
        body = "You spent $27.50 at Bistro",
      ).signal,
    )
    assertEquals(
      Stage1FinanceSignal.STRONG_AUTO_PARK,
      WatchtowerStage1Helper.evaluateUnhandled(
        packageName = "com.google.android.apps.walletnfcrel",
        appLabel = "Google Wallet",
        title = "Starbucks",
        body = "$6.45",
      ).signal,
    )

    // Near-match candidates (partial signals)
    assertEquals(
      Stage1FinanceSignal.NEAR_MATCH_PROMPT,
      WatchtowerStage1Helper.evaluateUnhandled(
        packageName = "com.whatsapp",
        appLabel = "WhatsApp",
        title = "Sam",
        body = "Can you send $20.00 for pizza?",
      ).signal,
    )
    assertEquals(
      Stage1FinanceSignal.NEAR_MATCH_PROMPT,
      WatchtowerStage1Helper.evaluateUnhandled(
        packageName = "com.simplii.mobile",
        appLabel = "Simplii",
        title = "Account Notice",
        body = "Your monthly statement is ready to view",
      ).signal,
    )
    assertEquals(
      Stage1FinanceSignal.NEAR_MATCH_PROMPT,
      WatchtowerStage1Helper.evaluateUnhandled(
        packageName = "com.ubercab.eats",
        appLabel = "Uber Eats",
        title = "Uber",
        body = "Your order receipt is ready",
      ).signal,
    )

    // Non-finance & OTP noise
    assertEquals(
      Stage1FinanceSignal.NONE,
      WatchtowerStage1Helper.evaluateUnhandled(
        packageName = "com.simplii.mobile",
        appLabel = "Simplii",
        title = "Security",
        body = "Your verification code is 582910",
      ).signal,
    )
    assertEquals(
      Stage1FinanceSignal.NONE,
      WatchtowerStage1Helper.evaluateUnhandled(
        packageName = "com.whatsapp",
        appLabel = "WhatsApp",
        title = "Mom",
        body = "See you at 6pm!",
      ).signal,
    )

    // Stage-1 isolated flag disabled -> cleanly suppresses both auto-park and near-match
    assertEquals(
      Stage1FinanceSignal.NONE,
      WatchtowerStage1Helper.evaluateUnhandled(
        packageName = "com.simplii.mobile",
        appLabel = "Simplii",
        title = "Purchase",
        body = "You spent $99.00 at Store",
        enabled = false,
      ).signal,
    )
    assertEquals(
      Stage1FinanceSignal.NONE,
      WatchtowerStage1Helper.evaluateUnhandled(
        packageName = "com.simplii.mobile",
        appLabel = "Simplii",
        title = "Notice",
        body = "Your monthly statement is ready",
        enabled = false,
      ).signal,
    )
  }

  @Test
  fun strictRuleFirstGate_shortCircuitsAutoParkAndNearMatchForAllActiveRules() {
    val budgetDir = kotlin.io.path.createTempDirectory("watchtower_rule_first_budget").toFile()
    val recentDir = kotlin.io.path.createTempDirectory("watchtower_rule_first_recent").toFile()
    try {
      val rules = listOf(
        NotificationRule(
          id = "rule_starbucks_exp",
          enabled = true,
          containsFilters = listOf("Starbucks"),
          requireDollarAmount = true,
          actionType = NotificationActionType.EXPENSE,
          defaultAccountId = "acc_wants",
        ),
        NotificationRule(
          id = "rule_payroll_inc",
          enabled = true,
          containsFilters = listOf("Payroll"),
          requireDollarAmount = true,
          actionType = NotificationActionType.INCOME,
          defaultAccountId = "acc_needs",
        ),
        NotificationRule(
          id = "rule_hydro_inbox",
          enabled = true,
          containsFilters = listOf("Hydro"),
          actionType = NotificationActionType.INBOX,
          defaultAccountId = "acc_needs",
        ),
        NotificationRule(
          id = "rule_promo_ignore",
          enabled = true,
          containsFilters = listOf("Bonus Promo"),
          actionType = NotificationActionType.IGNORE,
        ),
        NotificationRule(
          id = "rule_disabled_coffee",
          enabled = false,
          containsFilters = listOf("Roasters"),
          actionType = NotificationActionType.EXPENSE,
        ),
      )

      val repo = LocalJsonRepository(storageDir = budgetDir)
      repo.saveSync(seedBudgetData(rules))
      val cooldown = mutableMapOf<String, Long>()
      val watermark = 1_000L

      // 1. Active EXPENSE rule matches strong finance notification -> logs once, NEVER parks or near-matches
      val expRes = WatchtowerRuleEngine.processListenerNotification(
        recentStorageDir = recentDir,
        publishRecentToGlobalFlow = false,
        repository = repo,
        notificationKey = "k1",
        packageName = "com.simplii.mobile",
        appLabel = "Simplii",
        title = "Card Purchase",
        body = "You spent $6.75 at Starbucks",
        postTimeMillis = 5_000L,
        messageTimestampMillis = 5_000L,
        watermarkMillis = watermark,
        cooldownMap = cooldown,
        nowMillis = 5_000L,
      )
      assertTrue(expRes.ruleHandled)
      assertEquals("rule_starbucks_exp", expRes.matchedRuleId)
      assertEquals(WatchtowerOutcome.EXPENSE, expRes.outcome)
      assertEquals(Stage1FinanceSignal.NONE, expRes.stage1Signal)
      assertNull(expRes.autoParkedItem)
      assertTrue(repo.loadSync().activeParkedNotifications.isEmpty())
      assertEquals(1, repo.loadSync().transactions.size)
      assertEquals(675L, repo.loadSync().transactions.single().amountCents)

      val expRecent = expRes.recentSnapshot.first()
      assertTrue(expRecent.ruleHandled)
      assertFalse(expRecent.nearMatchCandidate)
      assertFalse(WatchtowerStage1Helper.shouldOfferNearMatchPrompt(expRecent, repo.loadSync().activeParkedNotifications))

      // 2. Active INCOME rule matches strong finance notification -> logs once, NEVER parks
      val incRes = WatchtowerRuleEngine.processListenerNotification(
        recentStorageDir = recentDir,
        publishRecentToGlobalFlow = false,
        repository = repo,
        notificationKey = "k2",
        packageName = "com.simplii.mobile",
        appLabel = "Simplii",
        title = "Direct Deposit",
        body = "Payroll deposited CAD 1,500.00",
        postTimeMillis = 6_000L,
        messageTimestampMillis = 6_000L,
        watermarkMillis = watermark,
        cooldownMap = cooldown,
        nowMillis = 6_000L,
      )
      assertTrue(incRes.ruleHandled)
      assertEquals(WatchtowerOutcome.INCOME, incRes.outcome)
      assertTrue(repo.loadSync().activeParkedNotifications.isEmpty())
      assertEquals(2, repo.loadSync().transactions.size)

      // 3. Active INBOX rule matches near-match/finance notification -> rule-handled, NOT copied to Parked queue
      val inboxRes = WatchtowerRuleEngine.processListenerNotification(
        recentStorageDir = recentDir,
        publishRecentToGlobalFlow = false,
        repository = repo,
        notificationKey = "k3",
        packageName = "com.tangerine.clients",
        appLabel = "Tangerine",
        title = "Hydro Bill",
        body = "Your Hydro statement of $88.00 is ready",
        postTimeMillis = 7_000L,
        messageTimestampMillis = 7_000L,
        watermarkMillis = watermark,
        cooldownMap = cooldown,
        nowMillis = 7_000L,
      )
      assertTrue(inboxRes.ruleHandled)
      assertEquals(WatchtowerOutcome.INBOX, inboxRes.outcome)
      assertNotNull(inboxRes.inboxAlertItem)
      assertTrue("Rule-matched INBOX alert must not enter Stage-1 Parked queue", repo.loadSync().activeParkedNotifications.isEmpty())
      assertFalse(inboxRes.recentSnapshot.first().nearMatchCandidate)

      // 4. Active IGNORE rule matches notification with $50 -> rule-handled, NOT parked or near-matched
      val ignRes = WatchtowerRuleEngine.processListenerNotification(
        recentStorageDir = recentDir,
        publishRecentToGlobalFlow = false,
        repository = repo,
        notificationKey = "k4",
        packageName = "com.simplii.mobile",
        appLabel = "Simplii",
        title = "Bonus Promo",
        body = "Spend $50.00 this week to earn points",
        postTimeMillis = 8_000L,
        messageTimestampMillis = 8_000L,
        watermarkMillis = watermark,
        cooldownMap = cooldown,
        nowMillis = 8_000L,
      )
      assertTrue(ignRes.ruleHandled)
      assertEquals(WatchtowerOutcome.IGNORED, ignRes.outcome)
      assertTrue(repo.loadSync().activeParkedNotifications.isEmpty())
      assertFalse(ignRes.recentSnapshot.first().nearMatchCandidate)

      // 5. Disabled rule does NOT trigger rule-first short-circuit -> unhandled finance candidate auto-parks
      val disabledRuleRes = WatchtowerRuleEngine.processListenerNotification(
        recentStorageDir = recentDir,
        publishRecentToGlobalFlow = false,
        repository = repo,
        notificationKey = "k5",
        packageName = "com.simplii.mobile",
        appLabel = "Simplii",
        title = "Purchase",
        body = "You spent $5.25 at Roasters",
        postTimeMillis = 9_000L,
        messageTimestampMillis = 9_000L,
        watermarkMillis = watermark,
        cooldownMap = cooldown,
        nowMillis = 9_000L,
      )
      assertFalse(disabledRuleRes.ruleHandled)
      assertEquals(Stage1FinanceSignal.STRONG_AUTO_PARK, disabledRuleRes.stage1Signal)
      assertEquals(1, repo.loadSync().activeParkedNotifications.size)
    } finally {
      budgetDir.deleteRecursively()
      recentDir.deleteRecursively()
    }
  }

  @Test
  fun viewModelOneTimeActionHandoff_prefillsHomeKeypadWithoutCreatingRule_andClearsParkedOnSave() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = LocalJsonRepository(app)
    val base = seedBudgetData()
    val parkedItem = WatchtowerStage1Helper.buildParkedNotification(
      data = base,
      packageName = "com.simplii.mobile",
      appLabel = "Simplii",
      title = "Bakery Cafe",
      body = "You spent $14.50 at Bakery Cafe",
      parsedAmount = 14.50,
      timestampMillis = java.time.LocalDate.of(2026, 12, 11)
        .atTime(15, 4)
        .atZone(java.time.ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli(),
      origin = CaughtNotificationOrigin.STAGE1_AUTO_PARK,
      parkReason = "Unhandled finance transaction",
    )
    runBlocking {
      repo.save(base.copy(caughtNotifications = listOf(parkedItem)))
    }
    RecentNotificationStore.recordLive(
      context = app,
      item = RecentNotificationItem(
        id = "recent_bakery_1",
        packageName = parkedItem.packageName,
        appLabel = parkedItem.appLabel,
        title = parkedItem.rawTitle,
        body = parkedItem.rawBody,
        timestampMillis = parkedItem.timestampMillis,
        parsedAmount = parkedItem.parsedAmount,
      ),
    )

    val vm = BudgetViewModel(app)
    val deadline = System.currentTimeMillis() + 5_000L
    while (vm.uiState.value !is BudgetUiState.Main && System.currentTimeMillis() < deadline) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(20)
    }

    val initialMain = vm.uiState.value as BudgetUiState.Main
    assertEquals(1, initialMain.data.activeParkedNotifications.size)
    assertTrue(initialMain.data.notificationRules.isEmpty())

    // Open Watchtower then trigger One-Time Action on the parked item
    vm.openSettings()
    vm.openNotificationRules()
    shadowOf(Looper.getMainLooper()).idle()

    vm.startOneTimeActionFromParked(parkedItem)
    shadowOf(Looper.getMainLooper()).idle()

    val handedOff = vm.uiState.value as BudgetUiState.Main
    assertEquals(MainTab.HOME, handedOff.selectedTab)
    assertFalse(handedOff.isSettingsOpen)
    assertFalse(handedOff.isNotificationRulesOpen)
    assertEquals("14.50", handedOff.rawExpression)
    assertEquals(TransactionType.EXPENSE, handedOff.transactionType)
    assertEquals("acc_wants", handedOff.loggingAccountId)
    assertEquals("Bakery Cafe", handedOff.noteText)
    assertEquals(parkedItem.id, handedOff.activeCaughtNotificationId)
    assertEquals(java.time.LocalDate.of(2026, 12, 11), handedOff.selectedDate)
    assertTrue("One-Time Action must not create a Watchtower rule", handedOff.data.notificationRules.isEmpty())

    // Saving on Home keypad logs the transaction and clears the parked item
    vm.saveEntry()
    val saveDeadline = System.currentTimeMillis() + 5_000L
    while (
      (
        (vm.uiState.value as BudgetUiState.Main).data.transactions.isEmpty() ||
          (vm.uiState.value as BudgetUiState.Main).data.activeParkedNotifications.isNotEmpty()
        ) && System.currentTimeMillis() < saveDeadline
    ) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(20)
    }
    shadowOf(Looper.getMainLooper()).idle()

    val afterSave = vm.uiState.value as BudgetUiState.Main
    assertEquals(
      "save feedback=${afterSave.feedbackDialog} inline=${afterSave.inlineError} snackbar=${afterSave.snackbarEvent}",
      1,
      afterSave.data.transactions.size,
    )
    assertEquals(1450L, afterSave.data.transactions.single().amountCents)
    assertEquals(
      java.time.LocalDate.of(2026, 12, 11),
      java.time.Instant.ofEpochMilli(afterSave.data.transactions.single().timestampEpochMillis)
        .atZone(java.time.ZoneId.systemDefault())
        .toLocalDate(),
    )
    assertTrue("Parked item should be cleared once one-time transaction is saved", afterSave.data.activeParkedNotifications.isEmpty())
    assertNull(afterSave.activeCaughtNotificationId)
    assertTrue(afterSave.isNotificationRulesOpen)
    val handledRecent = RecentNotificationStore.loadSync(app).first { it.id == "recent_bakery_1" }
    assertTrue(handledRecent.ruleHandled)
  }

  @Test
  fun watchtowerUi_rendersParkedAndRollingHistoryWithUnifiedActionsAndNearMatchPrompt() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = LocalJsonRepository(app)
    val base = seedBudgetData()
    val parkedItem = WatchtowerStage1Helper.buildParkedNotification(
      data = base,
      packageName = "com.simplii.mobile",
      appLabel = "Simplii",
      title = "Grocery Mart",
      body = "You spent $32.10 at Grocery Mart",
      parsedAmount = 32.10,
      timestampMillis = 50_000L,
      origin = CaughtNotificationOrigin.STAGE1_AUTO_PARK,
      parkReason = "Unhandled finance transaction",
    )
    runBlocking {
      repo.save(base.copy(caughtNotifications = listOf(parkedItem)))
    }
    RecentNotificationStore.recordLive(
      context = app,
      item = RecentNotificationItem(
        id = "near_ui_1",
        packageName = "com.tangerine.clients",
        appLabel = "Tangerine",
        title = "Statement Notice",
        body = "Your monthly credit card statement is ready",
        timestampMillis = 60_000L,
        nearMatchCandidate = true,
      ),
    )

    val vm = BudgetViewModel(app)
    composeRule.setContent {
      val state by vm.uiState.collectAsStateWithLifecycle()
      CadenceTheme {
        val main = state as? BudgetUiState.Main
        if (main != null) {
          NotificationRulesScreen(
            state = main,
            viewModel = vm,
            onBack = {},
          )
        }
      }
    }

    composeRule.waitUntil(timeoutMillis = 5_000L) {
      composeRule.onAllNodesWithText("Review (2)").fetchSemanticsNodes().isNotEmpty()
    }

    // Switch to Review tab -> verify parked item + maybe prompt + Create Rule / One-Time Action / Dismiss
    composeRule.onNodeWithText("Review (2)").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithText("Possible finance alert · Park for later?").assertIsDisplayed()
    composeRule.onNodeWithText("Dismiss").assertIsDisplayed()
    assertTrue(composeRule.onAllNodesWithText("Create Rule").fetchSemanticsNodes().isNotEmpty())
    assertTrue(composeRule.onAllNodesWithText("One-Time Action").fetchSemanticsNodes().isNotEmpty())

    // Switch to History tab -> expand a collapsed row, then Create Rule launches Watchtower Rule Wizard
    composeRule.onNodeWithText("History", substring = true).performClick()
    composeRule.waitForIdle()
    composeRule.onAllNodesWithContentDescription("Expand")[0].performClick()
    composeRule.waitForIdle()

    composeRule.onAllNodesWithText("Create Rule")[0].performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("watchtower_rule_wizard").assertIsDisplayed()
  }

  @Test
  fun splitRowRuleCard_independentlyTogglesSwitchAndEditsStackableFiltersInPlace() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = LocalJsonRepository(app)
    val existingRule = NotificationRule(
      id = "rule_split_1",
      enabled = true,
      packageName = "com.simplii.mobile",
      appLabel = "Simplii",
      packageNames = listOf("com.simplii.mobile"),
      appLabels = listOf("Simplii"),
      containsFilters = listOf("Starbucks"),
      excludesFilters = emptyList(),
      requireDollarAmount = false,
      actionType = NotificationActionType.EXPENSE,
      defaultAccountId = "acc_wants",
    )
    runBlocking {
      repo.save(seedBudgetData(rules = listOf(existingRule)))
    }

    val vm = BudgetViewModel(app)
    composeRule.setContent {
      val state by vm.uiState.collectAsStateWithLifecycle()
      CadenceTheme {
        val main = state as? BudgetUiState.Main
        if (main != null) {
          NotificationRulesScreen(
            state = main,
            viewModel = vm,
            onBack = {},
          )
        }
      }
    }

    composeRule.waitUntil(timeoutMillis = 5_000L) {
      composeRule.onAllNodesWithText("When I get a notification", substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    // Verify split-row structure: left edit region, vertical divider, and right toggle region
    composeRule.onNodeWithTag("watchtower_rule_card_rule_split_1").assertIsDisplayed()
    composeRule.onNodeWithTag("watchtower_rule_edit_rule_split_1").assertIsDisplayed()
    composeRule.onNodeWithTag("watchtower_rule_divider_rule_split_1").assertIsDisplayed()
    composeRule.onNodeWithTag("watchtower_rule_toggle_rule_split_1").assertIsDisplayed()

    // 1. Clicking right-side toggle flips enabled=false WITHOUT opening the rule editor
    composeRule.onNodeWithTag("watchtower_rule_toggle_rule_split_1").performClick()
    composeRule.waitUntil(timeoutMillis = 5_000L) {
      val main = vm.uiState.value as? BudgetUiState.Main
      main?.data?.notificationRules?.singleOrNull()?.enabled == false
    }
    assertTrue(composeRule.onAllNodesWithText("Edit rule").fetchSemanticsNodes().isEmpty())

    // 2. Clicking left-side edit region opens "Edit rule" in place WITHOUT toggling enabled back to true
    composeRule.onNodeWithTag("watchtower_rule_edit_rule_split_1").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Edit rule").assertIsDisplayed()
    assertFalse((vm.uiState.value as BudgetUiState.Main).data.notificationRules.single().enabled)

    // 3. Stack dollar-amount + comma-separated excludes in place on the existing rule and save
    composeRule.onNodeWithTag("builder_toggle_dollar_amount").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("builder_add_excludes_chip").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("builder_inline_filter_input").performTextInput("refund, declined")
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("builder_inline_filter_add").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithText("Save rule").performClick()
    composeRule.waitUntil(timeoutMillis = 5_000L) {
      val main = vm.uiState.value as? BudgetUiState.Main
      main?.data?.notificationRules?.singleOrNull()?.requireDollarAmount == true
    }

    val updatedRules = (vm.uiState.value as BudgetUiState.Main).data.notificationRules
    assertEquals("Should edit rule in place without creating a second rule", 1, updatedRules.size)
    val saved = updatedRules.single()
    assertEquals("rule_split_1", saved.id)
    assertFalse("Editing in place must preserve disabled toggle state", saved.enabled)
    assertTrue(saved.requireDollarAmount)
    assertEquals(listOf("Starbucks"), saved.containsFilters)
    assertEquals(listOf("refund", "declined"), saved.excludesFilters)
  }

  @Test
  fun oneTimeHandoff_autoSelectsScopedCategoryGuardsDeletedCategoryId_andRemainsEditableBeforeSave() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = LocalJsonRepository(app)
    val base = seedBudgetData()
    // Parked notification carries a stale/deleted category ID ("cat_deleted_stale")
    val parkedWithStaleCat = WatchtowerStage1Helper.buildParkedNotification(
      data = base,
      packageName = "com.tangerine.clients",
      appLabel = "Tangerine",
      title = "Order Charged",
      body = "You spent $34.99 at Amazon.ca checkout",
      parsedAmount = 34.99,
      timestampMillis = 70_000L,
      origin = CaughtNotificationOrigin.STAGE1_AUTO_PARK,
      parkReason = "Unhandled finance transaction",
    ).copy(defaultCategoryId = "cat_deleted_stale")

    runBlocking {
      repo.save(base.copy(caughtNotifications = listOf(parkedWithStaleCat)))
    }

    val vm = BudgetViewModel(app)
    val deadline = System.currentTimeMillis() + 5_000L
    while (vm.uiState.value !is BudgetUiState.Main && System.currentTimeMillis() < deadline) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(20)
    }

    // Hand off parked item -> stale category ID is replaced by auto-matched "cat_wants_online_shopping"
    vm.startOneTimeActionFromParked(parkedWithStaleCat)
    shadowOf(Looper.getMainLooper()).idle()

    val handedOff = vm.uiState.value as BudgetUiState.Main
    assertEquals("acc_wants", handedOff.loggingAccountId)
    assertEquals("cat_wants_online_shopping", handedOff.selectedCategoryId)
    assertEquals("34.99", handedOff.rawExpression)

    // User can still freely edit the pre-filled category before tapping Save
    vm.selectCategory("cat_wants")
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("cat_wants", (vm.uiState.value as BudgetUiState.Main).selectedCategoryId)

    vm.saveEntry()
    val saveDeadline = System.currentTimeMillis() + 5_000L
    while ((vm.uiState.value as BudgetUiState.Main).data.transactions.isEmpty() && System.currentTimeMillis() < saveDeadline) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(20)
    }
    shadowOf(Looper.getMainLooper()).idle()

    val afterSave = vm.uiState.value as BudgetUiState.Main
    assertEquals(1, afterSave.data.transactions.size)
    assertEquals("cat_wants", afterSave.data.transactions.single().categoryId)
    assertTrue(afterSave.data.activeParkedNotifications.isEmpty())
  }

  @Test
  fun ruleAndParkedInteraction_reconcilesDuplicateSignatureAndPreventsDoubleConfirmation() {
    val budgetDir = kotlin.io.path.createTempDirectory("watchtower_overlap_budget").toFile()
    val recentDir = kotlin.io.path.createTempDirectory("watchtower_overlap_recent").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = budgetDir)
      repo.saveSync(seedBudgetData())
      val cooldown = mutableMapOf<String, Long>()

      // 1. Before any rule exists, unhandled finance alert auto-parks once (and duplicate arrival updates in place)
      WatchtowerRuleEngine.processListenerNotification(
        recentStorageDir = recentDir,
        publishRecentToGlobalFlow = false,
        repository = repo,
        notificationKey = "k_dup_1",
        packageName = "com.simplii.mobile",
        appLabel = "Simplii",
        title = "Metro",
        body = "You spent $22.00 at Metro",
        postTimeMillis = 2_000L,
        messageTimestampMillis = 2_000L,
        watermarkMillis = 1_000L,
        cooldownMap = cooldown,
        nowMillis = 2_000L,
      )
      // Simulate later arrival outside cooldown with identical content signature -> still 1 parked item
      WatchtowerRuleEngine.processListenerNotification(
        recentStorageDir = recentDir,
        publishRecentToGlobalFlow = false,
        repository = repo,
        notificationKey = "k_dup_2",
        packageName = "com.simplii.mobile",
        appLabel = "Simplii",
        title = "Metro",
        body = "You spent $22.00 at Metro",
        postTimeMillis = 90_000L,
        messageTimestampMillis = 90_000L,
        watermarkMillis = 1_000L,
        cooldownMap = cooldown,
        nowMillis = 90_000L,
      )
      assertEquals(1, repo.loadSync().activeParkedNotifications.size)
      assertEquals("cat_needs_groceries", repo.loadSync().activeParkedNotifications.single().defaultCategoryId)

      // 2. User now adds an active rule for Metro; next identical notification is handled by rule and reconciles parked
      val metroRule = NotificationRule(
        id = "r_metro",
        enabled = true,
        containsFilters = listOf("Metro"),
        requireDollarAmount = true,
        actionType = NotificationActionType.EXPENSE,
      )
      repo.saveSync(repo.loadSync().copy(notificationRules = listOf(metroRule)))

      val ruleRes = WatchtowerRuleEngine.processListenerNotification(
        recentStorageDir = recentDir,
        publishRecentToGlobalFlow = false,
        repository = repo,
        notificationKey = "k_dup_3",
        packageName = "com.simplii.mobile",
        appLabel = "Simplii",
        title = "Metro",
        body = "You spent $22.00 at Metro",
        postTimeMillis = 180_000L,
        messageTimestampMillis = 180_000L,
        watermarkMillis = 1_000L,
        cooldownMap = cooldown,
        nowMillis = 180_000L,
      )
      assertTrue(ruleRes.ruleHandled)
      assertEquals(1, repo.loadSync().transactions.size)
      assertTrue("Reconciled notification must not remain duplicated in Stage-1 Parked queue", repo.loadSync().activeParkedNotifications.isEmpty())
    } finally {
      budgetDir.deleteRecursively()
      recentDir.deleteRecursively()
    }
  }

  @Test
  fun matchNotificationMode_showSilentOff_routesAndPersistsCleanly() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = LocalJsonRepository(app)
    val base = seedBudgetData()

    runBlocking {
      repo.save(base.copy(settings = base.settings.copy(watchtowerMatchNotificationMode = com.example.model.WatchtowerMatchNotificationMode.SHOW)))
    }

    val vm = BudgetViewModel(app)
    val deadline = System.currentTimeMillis() + 5_000L
    while (vm.uiState.value !is BudgetUiState.Main && System.currentTimeMillis() < deadline) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(20)
    }
    assertEquals(com.example.model.WatchtowerMatchNotificationMode.SHOW, (vm.uiState.value as BudgetUiState.Main).data.settings.watchtowerMatchNotificationMode)

    vm.updateWatchtowerMatchNotificationMode(com.example.model.WatchtowerMatchNotificationMode.SILENT)
    val silentDeadline = System.currentTimeMillis() + 5_000L
    while ((((vm.uiState.value as? BudgetUiState.Main)?.data?.settings?.watchtowerMatchNotificationMode) != com.example.model.WatchtowerMatchNotificationMode.SILENT) && System.currentTimeMillis() < silentDeadline) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(20)
    }
    assertEquals(com.example.model.WatchtowerMatchNotificationMode.SILENT, (vm.uiState.value as BudgetUiState.Main).data.settings.watchtowerMatchNotificationMode)
    assertEquals(com.example.model.WatchtowerMatchNotificationMode.SILENT, repo.loadSync().settings.watchtowerMatchNotificationMode)

    vm.updateWatchtowerMatchNotificationMode(com.example.model.WatchtowerMatchNotificationMode.OFF)
    val offDeadline = System.currentTimeMillis() + 5_000L
    while ((((vm.uiState.value as? BudgetUiState.Main)?.data?.settings?.watchtowerMatchNotificationMode) != com.example.model.WatchtowerMatchNotificationMode.OFF) && System.currentTimeMillis() < offDeadline) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(20)
    }
    assertEquals(com.example.model.WatchtowerMatchNotificationMode.OFF, (vm.uiState.value as BudgetUiState.Main).data.settings.watchtowerMatchNotificationMode)
    assertEquals(com.example.model.WatchtowerMatchNotificationMode.OFF, repo.loadSync().settings.watchtowerMatchNotificationMode)

    // Verify postAlertNotification with OFF mode returns without posting to NotificationManager
    val caught = com.example.model.CaughtNotification(
      id = "c_mode_test",
      ruleId = "r_mode_test",
      packageName = "com.test.bank",
      appLabel = "Test Bank",
      rawTitle = "Card Purchase",
      rawBody = "Spent $10.00 at Store",
      parsedAmount = 10.00,
      suggestedLabel = "Store",
      actionType = NotificationActionType.EXPENSE,
      defaultAccountId = "acc_needs",
      defaultCategoryId = "cat_needs_groceries",
      timestampMillis = System.currentTimeMillis(),
      handled = false,
    )

    com.aistudio.cadence.mxbqkp.services.CadenceNotificationListenerService.postAlertNotification(app, caught)
    val nm = app.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
    val postedNotifs = nm.activeNotifications
    assertTrue("OFF mode must skip posting alert notifications", postedNotifs.none { it.id == (caught.timestampMillis % Int.MAX_VALUE).toInt() })
  }

  @Test
  fun selfPackageIgnore_andSingleFireDeduplication_preventsRedundantAlerts() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val selfPkg = app.packageName
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
      shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    val notification = android.app.Notification()
    val user = android.os.Process.myUserHandle()
    val sbn = android.service.notification.StatusBarNotification(
      selfPkg,
      selfPkg,
      1,
      "tag",
      1000,
      1000,
      0,
      notification,
      user,
      System.currentTimeMillis()
    )

    assertTrue("Self package notification must be ignored to prevent loops",
      com.aistudio.cadence.mxbqkp.services.CadenceNotificationListenerService.shouldIgnoreStatusBarNotification(selfPkg, sbn)
    )

    // Test single-fire deduplication: post twice for same caught notification signature
    val repo = LocalJsonRepository(app)
    repo.saveSync(seedBudgetData().copy(settings = seedBudgetData().settings.copy(watchtowerMatchNotificationMode = com.example.model.WatchtowerMatchNotificationMode.SHOW)))

    val caught = com.example.model.CaughtNotification(
      id = "c_dedupe_1",
      ruleId = "r_dedupe_1",
      packageName = "com.simplii.mobile",
      appLabel = "Simplii",
      rawTitle = "Metro",
      rawBody = "You spent $22.00 at Metro",
      parsedAmount = 22.00,
      suggestedLabel = "Metro",
      actionType = NotificationActionType.EXPENSE,
      defaultAccountId = "acc_needs",
      defaultCategoryId = "cat_needs_groceries",
      timestampMillis = 500_000L,
      handled = false,
    )

    com.aistudio.cadence.mxbqkp.services.CadenceNotificationListenerService.postAlertNotification(app, caught)
    val nm = app.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
    val notifId = (caught.timestampMillis % Int.MAX_VALUE).toInt()
    val initialCount = nm.activeNotifications.count { it.id == notifId }
    assertEquals(1, initialCount)

    // Second call for duplicate signature must be deduplicated
    com.aistudio.cadence.mxbqkp.services.CadenceNotificationListenerService.postAlertNotification(app, caught)
    val afterSecondCallCount = nm.activeNotifications.count { it.id == notifId }
    assertEquals("Single-fire deduplication must prevent duplicate alert firing", 1, afterSecondCallCount)
  }

  @Test
  fun watchtowerChannels_configureReviewHighAndAutoLogDefaultWithSound() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    com.example.alerts.WatchtowerAlertNotifier.ensureChannels(app)

    val nm = app.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
    val review = nm.getNotificationChannel(com.example.alerts.WatchtowerAlertNotifier.REVIEW_CHANNEL_ID)
    val autoLog = nm.getNotificationChannel(com.example.alerts.WatchtowerAlertNotifier.AUTOLOG_CHANNEL_ID)
    assertNotNull(review)
    assertNotNull(autoLog)
    assertEquals(android.app.NotificationManager.IMPORTANCE_HIGH, review.importance)
    assertEquals(android.app.NotificationManager.IMPORTANCE_DEFAULT, autoLog.importance)
    assertNotNull(review.sound)
    assertNotNull(autoLog.sound)
    assertTrue(review.shouldVibrate())
    assertTrue(autoLog.shouldVibrate())
    assertNull(nm.getNotificationChannel("cadence_detected_alerts"))
  }

  @Test
  fun showMode_postsAudibleReviewAlert_silentModePostsQuietly_offSkips() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
      shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    val repo = LocalJsonRepository(app)
    val nm = app.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager

    fun caught(id: String, stamp: Long) = com.example.model.CaughtNotification(
      id = id,
      ruleId = "r_alert_mode",
      packageName = "com.simplii.mobile",
      appLabel = "Simplii",
      rawTitle = "Card Purchase $id",
      rawBody = "Spent $10.00 at Store $id",
      parsedAmount = 10.00,
      suggestedLabel = "Store",
      actionType = NotificationActionType.INBOX,
      defaultAccountId = "acc_needs",
      defaultCategoryId = "cat_needs_groceries",
      timestampMillis = stamp,
      handled = false,
    )

    repo.saveSync(seedBudgetData().copy(settings = seedBudgetData().settings.copy(watchtowerMatchNotificationMode = com.example.model.WatchtowerMatchNotificationMode.SHOW)))
    val showCaught = caught("c_show", 610_000L)
    com.aistudio.cadence.mxbqkp.services.CadenceNotificationListenerService.postAlertNotification(app, showCaught)
    val showId = (showCaught.timestampMillis % Int.MAX_VALUE).toInt()
    val showPosted = nm.activeNotifications.firstOrNull { it.id == showId }
    assertNotNull(showPosted)
    assertEquals(com.example.alerts.WatchtowerAlertNotifier.REVIEW_CHANNEL_ID, showPosted!!.notification.channelId)

    repo.saveSync(seedBudgetData().copy(settings = seedBudgetData().settings.copy(watchtowerMatchNotificationMode = com.example.model.WatchtowerMatchNotificationMode.SILENT)))
    val silentCaught = caught("c_silent", 620_000L)
    com.aistudio.cadence.mxbqkp.services.CadenceNotificationListenerService.postAlertNotification(app, silentCaught)
    val silentId = (silentCaught.timestampMillis % Int.MAX_VALUE).toInt()
    assertNotNull(nm.activeNotifications.firstOrNull { it.id == silentId })

    repo.saveSync(seedBudgetData().copy(settings = seedBudgetData().settings.copy(watchtowerMatchNotificationMode = com.example.model.WatchtowerMatchNotificationMode.OFF)))
    val offCaught = caught("c_off", 630_000L)
    com.aistudio.cadence.mxbqkp.services.CadenceNotificationListenerService.postAlertNotification(app, offCaught)
    val offId = (offCaught.timestampMillis % Int.MAX_VALUE).toInt()
    assertTrue(nm.activeNotifications.none { it.id == offId })
  }

  @Test
  fun autoLogAndStage1Park_postWatchtowerAlertsOnShow() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
      shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    val repo = LocalJsonRepository(app)
    repo.saveSync(seedBudgetData().copy(settings = seedBudgetData().settings.copy(watchtowerMatchNotificationMode = com.example.model.WatchtowerMatchNotificationMode.SHOW)))
    val nm = app.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager

    com.example.alerts.WatchtowerAlertNotifier.postAutoLogAlert(
      context = app,
      outcome = WatchtowerOutcome.EXPENSE,
      packageName = "com.simplii.mobile",
      appLabel = "Simplii",
      title = "Auto-log Metro",
      body = "You spent $22.00 at Auto-log Metro",
      parsedAmount = 22.00,
      timestampMillis = 700_000L,
    )
    val autoLogId = 80_000_000 + ((700_000L % 10_000_000L).toInt())
    val autoLogPosted = nm.activeNotifications.firstOrNull { it.id == autoLogId }
    assertNotNull(autoLogPosted)
    assertEquals(com.example.alerts.WatchtowerAlertNotifier.AUTOLOG_CHANNEL_ID, autoLogPosted!!.notification.channelId)

    val parked = com.example.model.CaughtNotification(
      id = "c_park_alert",
      ruleId = "",
      packageName = "com.paypal.android.p2pmobile",
      appLabel = "PayPal",
      rawTitle = "You paid",
      rawBody = "You paid $18.00",
      parsedAmount = 18.00,
      suggestedLabel = "PayPal",
      actionType = NotificationActionType.EXPENSE,
      defaultAccountId = "acc_needs",
      defaultCategoryId = "cat_needs_groceries",
      timestampMillis = 710_000L,
      handled = false,
      origin = CaughtNotificationOrigin.STAGE1_AUTO_PARK,
    )
    com.example.alerts.WatchtowerAlertNotifier.postReviewAlert(app, parked)
    val parkId = (parked.timestampMillis % Int.MAX_VALUE).toInt()
    val parkPosted = nm.activeNotifications.firstOrNull { it.id == parkId }
    assertNotNull(parkPosted)
    assertEquals(com.example.alerts.WatchtowerAlertNotifier.REVIEW_CHANNEL_ID, parkPosted!!.notification.channelId)
  }

  @Test
  fun savingRule_offersHistoryReplayPreview_andConfirmLogsPastMatches() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = LocalJsonRepository(app)
    val base = seedBudgetData()
    runBlocking { repo.save(base) }

    val olderTs = java.time.LocalDate.of(2026, 12, 10)
      .atTime(9, 15)
      .atZone(java.time.ZoneId.systemDefault())
      .toInstant()
      .toEpochMilli()
    val newerTs = java.time.LocalDate.of(2026, 12, 12)
      .atTime(18, 40)
      .atZone(java.time.ZoneId.systemDefault())
      .toInstant()
      .toEpochMilli()
    RecentNotificationStore.replaceAllInDir(
      storageDir = app.filesDir,
      items = listOf(
        RecentNotificationItem(
          id = "replay_1",
          packageName = "com.simplii.mobile",
          appLabel = "Simplii",
          title = "Purchase",
          body = "You spent $8.40 at Himmel",
          timestampMillis = olderTs,
          parsedAmount = 8.40,
        ),
        RecentNotificationItem(
          id = "replay_2",
          packageName = "com.simplii.mobile",
          appLabel = "Simplii",
          title = "Purchase",
          body = "You spent $11.10 at Himmel",
          timestampMillis = newerTs,
          parsedAmount = 11.10,
        ),
        RecentNotificationItem(
          id = "replay_skip",
          packageName = "com.simplii.mobile",
          appLabel = "Simplii",
          title = "Purchase",
          body = "You spent $4.00 at Metro",
          timestampMillis = newerTs,
          parsedAmount = 4.00,
        ),
      ),
      publishToGlobalFlow = true,
    )

    val vm = BudgetViewModel(app)
    val readyDeadline = System.currentTimeMillis() + 5_000L
    while (vm.uiState.value !is BudgetUiState.Main && System.currentTimeMillis() < readyDeadline) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(20)
    }

    vm.saveNotificationRule(
      NotificationRule(
        id = "rule_himmel_replay",
        enabled = true,
        packageNames = listOf("com.simplii.mobile"),
        containsFilters = listOf("himmel"),
        requireDollarAmount = true,
        actionType = NotificationActionType.EXPENSE,
        defaultAccountId = "acc_needs",
      ),
      offerHistoryReplay = true,
    )
    val previewDeadline = System.currentTimeMillis() + 5_000L
    while (
      (vm.uiState.value as? BudgetUiState.Main)?.ruleReplayPreview == null &&
      System.currentTimeMillis() < previewDeadline
    ) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(20)
    }
    val previewState = vm.uiState.value as BudgetUiState.Main
    assertEquals(2, previewState.ruleReplayPreview?.matchCount)
    assertEquals(1950L, previewState.ruleReplayPreview?.totalAmountCents)

    vm.confirmRuleReplay()
    val applyDeadline = System.currentTimeMillis() + 5_000L
    while (
      (vm.uiState.value as BudgetUiState.Main).data.transactions.size < 2 &&
      System.currentTimeMillis() < applyDeadline
    ) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(20)
    }
    shadowOf(Looper.getMainLooper()).idle()

    val after = vm.uiState.value as BudgetUiState.Main
    assertEquals(2, after.data.transactions.size)
    assertEquals(
      listOf(java.time.LocalDate.of(2026, 12, 10), java.time.LocalDate.of(2026, 12, 12)),
      after.data.transactions.map {
        java.time.Instant.ofEpochMilli(it.timestampEpochMillis)
          .atZone(java.time.ZoneId.systemDefault())
          .toLocalDate()
      },
    )
    assertNull(after.ruleReplayPreview)
    assertEquals(2, after.historyFiltered.size)
    assertEquals(2, after.historySummary.entryCount)
    assertEquals(1950L, after.historySummary.totalExpensesCents)
    assertEquals(
      198_050L,
      after.accountCards.first { it.account.id == "acc_needs" }.account.currentBalanceCents,
    )
    val recent = RecentNotificationStore.loadSync(app)
    assertTrue(recent.first { it.id == "replay_1" }.ruleHandled)
    assertTrue(recent.first { it.id == "replay_2" }.ruleHandled)
    assertFalse(recent.first { it.id == "replay_skip" }.ruleHandled)
  }
}
