package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalJsonRepository
import com.example.model.AccentPreset
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.FavoriteEntry
import com.example.model.StarterCategories
import com.example.model.ThemeMode
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.wear.CadencePhoneWearListenerService
import com.example.wear.IncomingWatchEntry
import com.example.wear.WatchEntryBucket
import com.example.wear.WatchEntryDirection
import com.example.wear.WearAckPayload
import com.example.wear.WearSafeToSpendPayload
import com.example.wear.WearSyncCodec
import com.example.wear.WearSyncLedgerStore
import com.example.wear.WearSyncManager
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WearSyncManagerTest {

  private val zone = ZoneId.of("UTC")
  private val today = LocalDate.of(2026, 4, 21) // 10 days remaining in April (21..30)
  private val fixedClockMillis = 1_776_780_000_000L

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    File(context.filesDir, LocalJsonRepository.DEFAULT_FILE_NAME).delete()
    File(context.filesDir, WearSyncLedgerStore.FILE_NAME).delete()
    WearSyncManager.todayProvider = { today }
    WearSyncManager.zoneIdProvider = { zone }
    WearSyncManager.clockProvider = { fixedClockMillis }
    WearSyncManager.dataPusherOverride = null
    WearSyncManager.ackPusherOverride = null
    WearSyncManager.asyncRunnerOverride = { block -> block() }

    CadencePhoneWearListenerService.asyncRunnerOverride = { block -> block() }
    CadencePhoneWearListenerService.messageSenderOverride = null
    CadencePhoneWearListenerService.pingConfirmationOverride = null
    CadencePhoneWearListenerService.clockProvider = { fixedClockMillis }
  }

  @After
  fun tearDown() {
    WearSyncManager.dataPusherOverride = null
    WearSyncManager.ackPusherOverride = null
    WearSyncManager.asyncRunnerOverride = null
    WearSyncManager.todayProvider = { LocalDate.now() }
    WearSyncManager.zoneIdProvider = { ZoneId.systemDefault() }
    WearSyncManager.clockProvider = { System.currentTimeMillis() }

    CadencePhoneWearListenerService.asyncRunnerOverride = null
    CadencePhoneWearListenerService.messageSenderOverride = null
    CadencePhoneWearListenerService.pingConfirmationOverride = null
    CadencePhoneWearListenerService.clockProvider = { System.currentTimeMillis() }

    val context = ApplicationProvider.getApplicationContext<Context>()
    File(context.filesDir, LocalJsonRepository.DEFAULT_FILE_NAME).delete()
    File(context.filesDir, WearSyncLedgerStore.FILE_NAME).delete()
  }

  @Test
  fun `computeSafeToSpendSnapshot returns wants remaining today fallback and unconfigured zero`() {
    val todayMillis = today.atStartOfDay(zone).toInstant().toEpochMilli()

    // Unconfigured -> $0.00
    val unconfigured = BudgetData(
      accounts = emptyList(),
      categories = TestCategoryFixtures.defaults(),
      transactions = emptyList(),
      settings = AppSettings(
        onboardingComplete = false,
        activeMonthKey = "2026-04",
        wantsKeepPercent = 20,
      ),
    )
    val zeroPayload = WearSyncManager.computeSafeToSpendSnapshot(unconfigured)
    assertEquals(0.0, zeroPayload.amount, 0.0001)
    assertEquals("$0.00", zeroPayload.formatted)
    assertEquals(fixedClockMillis, zeroPayload.syncedAtMillis)
    assertFalse(zeroPayload.isConfigured)

    // Wants configured: inflow $304.38, keep 20% = $60.88, spendable = $243.50 / 10d = $24.35;
    // spent $4.35 today -> $20.00 remaining today
    val wantsAccount = Account(
      id = "wants_1",
      name = "Wants",
      role = AccountRole.WANTS,
      currentBalanceCents = 30003L,
      startOfMonthBalanceCents = 30438L,
      monthInflowCents = 30438L,
    )
    val wantsData = BudgetData(
      accounts = listOf(wantsAccount),
      categories = TestCategoryFixtures.defaults(),
      transactions = listOf(
        Transaction(
          id = "tx_coffee",
          type = TransactionType.EXPENSE,
          amountCents = 435L,
          accountId = "wants_1",
          timestampEpochMillis = todayMillis,
        ),
      ),
      favorites = listOf(
        FavoriteEntry(
          id = "fav_coffee",
          label = "Morning Coffee",
          type = TransactionType.EXPENSE,
          accountId = "wants_1",
          amountCents = 475L,
          sortOrder = 0,
        ),
      ),
      settings = AppSettings(
        onboardingComplete = true,
        activeMonthKey = "2026-04",
        wantsKeepPercent = 20,
      ),
    )
    val wantsPayload = WearSyncManager.computeSafeToSpendSnapshot(wantsData)
    assertEquals(20.0, wantsPayload.amount, 0.0001)
    assertEquals(2000L, wantsPayload.amountCents)
    assertEquals("$20.00", wantsPayload.formatted)
    assertEquals(fixedClockMillis, wantsPayload.syncedAtMillis)
    assertTrue(wantsPayload.isConfigured)
    val syncedFavs = WearSyncCodec.decodeFavoritesJson(wantsPayload.favoritesJson)
    assertEquals(1, syncedFavs.size)
    assertEquals("Morning Coffee", syncedFavs.single().label)
    assertEquals(475L, syncedFavs.single().amountCents)

    // Configured without Wants account -> combined balance fallback
    val needsOnlyData = BudgetData(
      accounts = listOf(
        Account(
          id = "needs_1",
          name = "Needs",
          role = AccountRole.NEEDS,
          currentBalanceCents = 51275L,
          startOfMonthBalanceCents = 51275L,
          monthInflowCents = 51275L,
        ),
      ),
      categories = TestCategoryFixtures.defaults(),
      transactions = emptyList(),
      settings = AppSettings(
        onboardingComplete = true,
        activeMonthKey = "2026-04",
        wantsKeepPercent = 20,
      ),
    )
    val fallbackPayload = WearSyncManager.computeSafeToSpendSnapshot(needsOnlyData)
    assertEquals(512.75, fallbackPayload.amount, 0.0001)
    assertEquals("$512.75", fallbackPayload.formatted)
  }

  @Test
  fun `repository save triggers WearSyncManager push with live safe to spend`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pushed = mutableListOf<WearSafeToSpendPayload>()
    WearSyncManager.dataPusherOverride = { _, payload -> pushed.add(payload) }

    val repo = LocalJsonRepository(context)
    val data = BudgetData(
      accounts = listOf(
        Account(
          id = "wants_1",
          name = "Wants",
          role = AccountRole.WANTS,
          currentBalanceCents = 30438L,
          startOfMonthBalanceCents = 30438L,
          monthInflowCents = 30438L,
        ),
      ),
      categories = TestCategoryFixtures.defaults(),
      transactions = emptyList(),
      settings = AppSettings(
        onboardingComplete = true,
        activeMonthKey = "2026-04",
        wantsKeepPercent = 20,
      ),
    )

    repo.saveSync(data)

    assertEquals(1, pushed.size)
    assertEquals(24.35, pushed.single().amount, 0.0001)
    assertEquals("$24.35", pushed.single().formatted)
    assertEquals(fixedClockMillis, pushed.single().syncedAtMillis)
  }

  @Test
  fun `phone listener handles request_sync and ping without mutating stored budget data`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pushed = mutableListOf<WearSafeToSpendPayload>()
    val sentMessages = mutableListOf<Triple<String, String, String>>()
    val confirmations = mutableListOf<String>()

    WearSyncManager.dataPusherOverride = { _, payload -> pushed.add(payload) }
    CadencePhoneWearListenerService.messageSenderOverride = { nodeId, path, bytes ->
      sentMessages.add(Triple(nodeId, path, bytes.toString(Charsets.UTF_8)))
    }
    CadencePhoneWearListenerService.pingConfirmationOverride = { message ->
      confirmations.add(message)
    }

    val initialData = seedDefaultAccounts(context)

    val service = Robolectric.buildService(CadencePhoneWearListenerService::class.java).create().get()

    service.handleMessage(WearSyncManager.PATH_REQUEST_SYNC, "watch_node_1")
    assertEquals(1, pushed.size)
    assertEquals("$24.35", pushed.single().formatted)

    service.handleMessage(WearSyncManager.PATH_PING, "watch_node_1")
    assertEquals(1, sentMessages.size)
    val (nodeId, path, payloadStr) = sentMessages.single()
    assertEquals("watch_node_1", nodeId)
    assertEquals(WearSyncManager.PATH_PONG, path)
    assertEquals(fixedClockMillis.toString(), payloadStr)
    assertEquals(listOf(CadencePhoneWearListenerService.PING_TOAST_MESSAGE), confirmations)

    val repo = LocalJsonRepository(storageDir = context.filesDir, onDataChanged = null)
    val afterData = repo.loadSync()
    assertEquals(initialData, afterData)
    assertTrue(afterData.transactions.isEmpty())
  }

  @Test
  fun `entries batch drains wants expense needs expense and income updating STS and emitting ack`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    seedDefaultAccounts(context)

    val pushedSts = mutableListOf<WearSafeToSpendPayload>()
    val pushedAcks = mutableListOf<WearAckPayload>()
    val sentMessages = mutableListOf<Triple<String, String, ByteArray>>()

    WearSyncManager.dataPusherOverride = { _, payload -> pushedSts.add(payload) }
    WearSyncManager.ackPusherOverride = { _, ack -> pushedAcks.add(ack) }
    CadencePhoneWearListenerService.messageSenderOverride = { nodeId, path, bytes ->
      sentMessages.add(Triple(nodeId, path, bytes))
    }

    val todayMillis = today.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
    val batchJson = WearSyncCodec.encodeEntriesBatch(
      entries = listOf(
        IncomingWatchEntry(
          clientEntryId = "w_wants_coffee",
          direction = WatchEntryDirection.EXPENSE,
          bucket = WatchEntryBucket.WANTS,
          amountCents = 435L,
          label = "Coffee",
          createdAtMillis = todayMillis,
        ),
        IncomingWatchEntry(
          clientEntryId = "w_needs_groceries",
          direction = WatchEntryDirection.EXPENSE,
          bucket = WatchEntryBucket.NEEDS,
          amountCents = 1_200L,
          label = "Groceries",
          createdAtMillis = todayMillis + 1_000L,
        ),
        IncomingWatchEntry(
          clientEntryId = "w_needs_income",
          direction = WatchEntryDirection.INCOME,
          bucket = WatchEntryBucket.NEEDS,
          amountCents = 5_000L,
          label = "PayPal",
          createdAtMillis = todayMillis + 2_000L,
        ),
      ),
      sentAtMillis = fixedClockMillis,
    )

    val service = Robolectric.buildService(CadencePhoneWearListenerService::class.java).create().get()
    service.handleMessage(
      path = WearSyncManager.PATH_ENTRIES,
      sourceNodeId = "watch_node_8",
      payload = batchJson.toByteArray(Charsets.UTF_8),
    )

    // Safe to Spend on Wants dropped from $24.35 to $20.00 after $4.35 coffee
    assertEquals(1, pushedSts.size)
    assertEquals("$20.00", pushedSts.single().formatted)
    assertEquals(2_000L, pushedSts.single().amountCents)

    // /cadence/ack pushed via DataClient AND replied via MessageClient
    assertEquals(1, pushedAcks.size)
    assertEquals(
      listOf("w_wants_coffee", "w_needs_groceries", "w_needs_income"),
      pushedAcks.single().acceptedIds,
    )
    assertTrue(pushedAcks.single().rejectedIds.isEmpty())
    assertEquals(fixedClockMillis, pushedAcks.single().syncedAtMillis)

    assertEquals(1, sentMessages.size)
    val (replyNode, replyPath, replyBytes) = sentMessages.single()
    assertEquals("watch_node_8", replyNode)
    assertEquals(WearSyncManager.PATH_ACK, replyPath)
    val decodedReplyAck = WearSyncCodec.decodeAckJson(replyBytes.toString(Charsets.UTF_8))
    assertNotNull(decodedReplyAck)
    assertEquals(
      listOf("w_wants_coffee", "w_needs_groceries", "w_needs_income"),
      decodedReplyAck!!.acceptedIds,
    )

    val repo = LocalJsonRepository(storageDir = context.filesDir, onDataChanged = null)
    val stored = repo.loadSync()
    assertEquals(3, stored.transactions.size)
    val wantsAcc = stored.accounts.first { it.role == AccountRole.WANTS }
    val needsAcc = stored.accounts.first { it.role == AccountRole.NEEDS }
    assertEquals(30_438L - 435L, wantsAcc.currentBalanceCents)
    assertEquals(50_000L - 1_200L + 5_000L, needsAcc.currentBalanceCents)
    assertEquals(50_000L + 5_000L, needsAcc.monthInflowCents)

    // Subcategory label matching mapped "Groceries" -> cat_needs_groceries and "PayPal" -> cat_income_paypal
    val groceriesTx = stored.transactions.first { it.id == "w_needs_groceries" }
    val incomeTx = stored.transactions.first { it.id == "w_needs_income" }
    assertEquals("cat_needs_groceries", groceriesTx.categoryId)
    assertEquals("cat_income_paypal", incomeTx.categoryId)
  }

  @Test
  fun `duplicate entries batch is idempotent by clientEntryId without double charging`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    seedDefaultAccounts(context)

    WearSyncManager.dataPusherOverride = { _, _ -> }
    WearSyncManager.ackPusherOverride = { _, _ -> }

    val todayMillis = today.atTime(11, 0).atZone(zone).toInstant().toEpochMilli()
    val entry1 = IncomingWatchEntry(
      clientEntryId = "w_dup_1",
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.WANTS,
      amountCents = 435L,
      label = "Coffee",
      createdAtMillis = todayMillis,
    )
    val entry2 = IncomingWatchEntry(
      clientEntryId = "w_dup_2",
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.WANTS,
      amountCents = 565L,
      label = "Snack",
      createdAtMillis = todayMillis + 500L,
    )

    // First delivery: only entry1
    val ack1 = WearSyncManager.processEntriesBatch(context, listOf(entry1))
    assertEquals(listOf("w_dup_1"), ack1.acceptedIds)

    // Second delivery (simulating dropped ack retry + newly queued entry2 + duplicate inside same batch)
    val ack2 = WearSyncManager.processEntriesBatch(context, listOf(entry1, entry1, entry2))
    assertEquals(listOf("w_dup_1", "w_dup_2"), ack2.acceptedIds)

    val stored = LocalJsonRepository(storageDir = context.filesDir, onDataChanged = null).loadSync()
    assertEquals(2, stored.transactions.size)
    val wantsAcc = stored.accounts.first { it.role == AccountRole.WANTS }
    assertEquals(30_438L - 435L - 565L, wantsAcc.currentBalanceCents)
  }

  @Test
  fun `undo_entry reverses applied entry and tombstones unapplied entry before late batch arrives`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    seedDefaultAccounts(context)

    val pushedSts = mutableListOf<WearSafeToSpendPayload>()
    WearSyncManager.dataPusherOverride = { _, payload -> pushedSts.add(payload) }
    WearSyncManager.ackPusherOverride = { _, _ -> }
    CadencePhoneWearListenerService.messageSenderOverride = { _, _, _ -> }

    val service = Robolectric.buildService(CadencePhoneWearListenerService::class.java).create().get()
    val todayMillis = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    val coffeeEntry = IncomingWatchEntry(
      clientEntryId = "w_undo_applied",
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.WANTS,
      amountCents = 435L,
      label = "Coffee",
      createdAtMillis = todayMillis,
    )

    // 1. Apply entry, verify balance & STS drop to $20.00
    service.handleMessage(
      path = WearSyncManager.PATH_ENTRIES,
      sourceNodeId = "watch_1",
      payload = WearSyncCodec.encodeEntriesBatch(listOf(coffeeEntry), fixedClockMillis).toByteArray(Charsets.UTF_8),
    )
    assertEquals("$20.00", pushedSts.last().formatted)

    // 2. Undo applied entry via /cadence/undo_entry -> balance & STS restored to $24.35
    service.handleMessage(
      path = WearSyncManager.PATH_UNDO_ENTRY,
      sourceNodeId = "watch_1",
      payload = WearSyncCodec.encodeUndoRequest("w_undo_applied", fixedClockMillis + 100L).toByteArray(Charsets.UTF_8),
    )
    assertEquals("$24.35", pushedSts.last().formatted)

    val repo = LocalJsonRepository(storageDir = context.filesDir, onDataChanged = null)
    assertTrue(repo.loadSync().transactions.isEmpty())
    assertEquals(30_438L, repo.loadSync().accounts.first { it.role == AccountRole.WANTS }.currentBalanceCents)

    // 3. Late duplicate /cadence/entries replay of w_undo_applied is suppressed by tombstone
    val replayAck = WearSyncManager.processEntriesBatch(context, listOf(coffeeEntry))
    assertEquals(listOf("w_undo_applied"), replayAck.acceptedIds)
    assertEquals(listOf("w_undo_applied"), replayAck.undoneIds)
    assertTrue(repo.loadSync().transactions.isEmpty())

    // 4. Out-of-order /cadence/undo_entry arriving BEFORE /cadence/entries ("still unapplied")
    val preUndoAck = WearSyncManager.processUndoEntry(context, "w_undo_prearrival")
    assertEquals(listOf("w_undo_prearrival"), preUndoAck.undoneIds)

    val lateEntry = IncomingWatchEntry(
      clientEntryId = "w_undo_prearrival",
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.WANTS,
      amountCents = 1_000L,
      label = "Cancelled Lunch",
      createdAtMillis = todayMillis + 5_000L,
    )
    val lateAck = WearSyncManager.processEntriesBatch(context, listOf(lateEntry))
    assertEquals(listOf("w_undo_prearrival"), lateAck.acceptedIds)
    assertEquals(listOf("w_undo_prearrival"), lateAck.undoneIds)
    assertTrue(repo.loadSync().transactions.isEmpty())
    assertEquals(30_438L, repo.loadSync().accounts.first { it.role == AccountRole.WANTS }.currentBalanceCents)
  }

  @Test
  fun `overdraft hard floor blocks excess watch expense and reports rejectedIds`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    seedDefaultAccounts(context)
    WearSyncManager.dataPusherOverride = { _, _ -> }
    WearSyncManager.ackPusherOverride = { _, _ -> }

    val todayMillis = today.atTime(14, 0).atZone(zone).toInstant().toEpochMilli()
    val ack = WearSyncManager.processEntriesBatch(
      context = context,
      entries = listOf(
        IncomingWatchEntry(
          clientEntryId = "w_too_big",
          direction = WatchEntryDirection.EXPENSE,
          bucket = WatchEntryBucket.WANTS,
          amountCents = 99_999L, // > $304.38 Wants balance
          label = "Overspend",
          createdAtMillis = todayMillis,
        ),
        IncomingWatchEntry(
          clientEntryId = "w_ok",
          direction = WatchEntryDirection.EXPENSE,
          bucket = WatchEntryBucket.WANTS,
          amountCents = 435L,
          label = "Coffee",
          createdAtMillis = todayMillis + 100L,
        ),
      ),
    )

    assertEquals(listOf("w_ok"), ack.acceptedIds)
    assertEquals(listOf("w_too_big"), ack.rejectedIds)

    val stored = LocalJsonRepository(storageDir = context.filesDir, onDataChanged = null).loadSync()
    assertEquals(1, stored.transactions.size)
    assertEquals("w_ok", stored.transactions.single().id)
    assertEquals(30_003L, stored.accounts.first { it.role == AccountRole.WANTS }.currentBalanceCents)
  }

  @Test
  fun `ledger store bounds appliedIds and undoneIds to 500 most recent entries`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = WearSyncLedgerStore(storageDir = context.filesDir)
    val state = WearSyncLedgerStore.LedgerState()
    for (i in 1..525) {
      state.recordApplied("app_$i")
      state.recordUndone("undo_$i")
    }
    store.saveSync(state)

    val reloaded = store.loadSync()
    assertEquals(500, reloaded.appliedIds.size)
    assertEquals(500, reloaded.undoneIds.size)
    assertFalse("app_25" in reloaded.appliedIds)
    assertTrue("app_26" in reloaded.appliedIds)
    assertTrue("app_525" in reloaded.appliedIds)
    assertFalse("undo_25" in reloaded.undoneIds)
    assertTrue("undo_525" in reloaded.undoneIds)
  }

  @Test
  fun `computeSafeToSpendSnapshot propagates phone themeMode and accentPreset`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val seeded = seedDefaultAccounts(context)
    val themed = seeded.copy(
      settings = seeded.settings.copy(
        themeMode = ThemeMode.SOFT_DARK,
        accentPreset = AccentPreset.VIOLET,
      ),
    )
    val payload = WearSyncManager.computeSafeToSpendSnapshot(themed)
    assertEquals(ThemeMode.SOFT_DARK.name, payload.themeMode)
    assertEquals(AccentPreset.VIOLET.name, payload.accentPreset)
  }

  @Test
  fun `durable queue_flush DataItem applies undo tombstones before queued entries and replies with ack`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    seedDefaultAccounts(context)

    val pushedSts = mutableListOf<WearSafeToSpendPayload>()
    val pushedAcks = mutableListOf<WearAckPayload>()
    val sentMessages = mutableListOf<Triple<String, String, ByteArray>>()

    WearSyncManager.dataPusherOverride = { _, payload -> pushedSts.add(payload) }
    WearSyncManager.ackPusherOverride = { _, ack -> pushedAcks.add(ack) }
    CadencePhoneWearListenerService.messageSenderOverride = { nodeId, path, bytes ->
      sentMessages.add(Triple(nodeId, path, bytes))
    }

    val todayMillis = today.atTime(15, 30).atZone(zone).toInstant().toEpochMilli()
    val entriesJson = WearSyncCodec.encodeEntriesBatch(
      entries = listOf(
        IncomingWatchEntry(
          clientEntryId = "w_flush_cancelled",
          direction = WatchEntryDirection.EXPENSE,
          bucket = WatchEntryBucket.WANTS,
          amountCents = 1_000L,
          label = "Cancelled Snack",
          createdAtMillis = todayMillis,
        ),
        IncomingWatchEntry(
          clientEntryId = "w_flush_valid",
          direction = WatchEntryDirection.EXPENSE,
          bucket = WatchEntryBucket.WANTS,
          amountCents = 435L,
          label = "Coffee",
          createdAtMillis = todayMillis + 500L,
        ),
      ),
      sentAtMillis = fixedClockMillis,
    )
    val undoIdsJson = "[\"w_flush_cancelled\"]"

    val service = Robolectric.buildService(CadencePhoneWearListenerService::class.java).create().get()
    service.handleQueueFlush(
      sourceNodeId = "watch_node_flush",
      undoIdsJson = undoIdsJson,
      entriesJson = entriesJson,
    )

    // Only the $4.35 Coffee applied; the $10.00 cancelled snack was tombstoned by undoIdsJson
    assertEquals("$20.00", pushedSts.last().formatted)
    val finalAck = pushedAcks.last()
    assertTrue("w_flush_valid" in finalAck.acceptedIds)
    assertTrue("w_flush_cancelled" in finalAck.undoneIds)

    assertEquals(1, sentMessages.size)
    assertEquals("watch_node_flush", sentMessages.single().first)
    assertEquals(WearSyncManager.PATH_ACK, sentMessages.single().second)

    val stored = LocalJsonRepository(storageDir = context.filesDir, onDataChanged = null).loadSync()
    assertEquals(1, stored.transactions.size)
    assertEquals("w_flush_valid", stored.transactions.single().id)
  }

  private fun seedDefaultAccounts(context: Context): BudgetData {
    val data = BudgetData(
      accounts = listOf(
        Account(
          id = "wants_1",
          name = "Wants",
          role = AccountRole.WANTS,
          currentBalanceCents = 30_438L,
          startOfMonthBalanceCents = 30_438L,
          monthInflowCents = 30_438L,
        ),
        Account(
          id = "needs_1",
          name = "Needs",
          role = AccountRole.NEEDS,
          currentBalanceCents = 50_000L,
          startOfMonthBalanceCents = 50_000L,
          monthInflowCents = 50_000L,
        ),
      ),
      categories = TestCategoryFixtures.defaults(),
      transactions = emptyList(),
      settings = AppSettings(
        onboardingComplete = true,
        activeMonthKey = "2026-04",
        wantsKeepPercent = 20,
      ),
    )
    LocalJsonRepository(storageDir = context.filesDir, onDataChanged = null).saveSync(data)
    return data
  }
}
