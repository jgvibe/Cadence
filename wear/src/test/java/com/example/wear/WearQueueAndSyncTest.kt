package com.example.wear

import com.example.wear.data.PendingWatchEntry
import com.example.wear.data.WatchAckPayload
import com.example.wear.data.WatchEntryBucket
import com.example.wear.data.WatchEntryDirection
import com.example.wear.data.WatchQueueStore
import com.example.wear.data.WatchSafeToSpendSnapshot
import com.example.wear.data.WatchThemeMode
import com.example.wear.data.WatchThemeSpec
import com.example.wear.data.WatchAccentPreset
import com.example.wear.data.WatchSyncContract
import com.example.wear.sync.WearConnectionState
import com.example.wear.sync.WearPeerResolution
import com.example.wear.sync.WearSyncClient
import com.example.wear.sync.WearTransport
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WearQueueAndSyncTest {

  private lateinit var tempDir: File

  @Before
  fun setUp() {
    tempDir = createTempDirectory("cadence_wear_test").toFile()
  }

  @After
  fun tearDown() {
    tempDir.deleteRecursively()
  }

  @Test
  fun `offline entries persist across WatchQueueStore restarts and drain automatically on reconnect`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val clientScope = TestScope(dispatcher)
    val transport = FakeWearTransport(connectedNodes = emptyList())
    val store1 = WatchQueueStore(storageDir = tempDir)

    val client1 = WearSyncClient(
      store = store1,
      transport = transport,
      scope = clientScope,
      undoGraceDelayMillis = 3_500L,
      clockProvider = { 1_776_780_000_000L },
    )

    client1.enqueueEntry(
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.WANTS,
      amountCents = 550L,
      label = "Coffee",
      clientEntryId = "w_off_1",
    )
    client1.enqueueEntry(
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.NEEDS,
      amountCents = 4_000L,
      label = "Groceries",
      clientEntryId = "w_off_2",
    )

    assertEquals(2, client1.uiState.value.pendingCount)
    assertEquals("w_off_2", client1.uiState.value.latestUndoableEntry?.clientEntryId)

    // Advance past 3.5s grace window while still offline -> entries remain persisted on disk.
    advanceTimeBy(4_000L)
    runCurrent()
    assertTrue(transport.sentMessages.isEmpty())
    assertEquals(2, store1.loadSync().pendingEntries.size)

    // Simulate watch app restart with a brand-new WatchQueueStore & WearSyncClient instance.
    val store2 = WatchQueueStore(storageDir = tempDir)
    val client2 = WearSyncClient(
      store = store2,
      transport = transport,
      scope = clientScope,
      undoGraceDelayMillis = 3_500L,
      clockProvider = { 1_776_780_010_000L },
    )
    assertEquals(2, client2.uiState.value.pendingCount)
    assertEquals("w_off_2", client2.uiState.value.latestUndoableEntry?.clientEntryId)

    // Reconnect phone -> triggers automatic drain of persisted offline queue.
    transport.connectedNodes = listOf("galaxy_s25_ultra")
    client2.onReconnectDetected()
    advanceUntilIdle()

    val entriesMessages = transport.sentMessages.filter { it.second == WatchSyncContract.PATH_ENTRIES }
    assertEquals(1, entriesMessages.size)
    val batchJson = JSONObject(entriesMessages.single().third.toString(Charsets.UTF_8))
    val arr = batchJson.getJSONArray("entries")
    assertEquals(2, arr.length())
    assertEquals("w_off_1", arr.getJSONObject(0).getString("clientEntryId"))
    assertEquals("w_off_2", arr.getJSONObject(1).getString("clientEntryId"))
  }

  @Test
  fun `queue deduplicates clientEntryId and ack reconciles accepted and rejected entries`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val clientScope = TestScope(dispatcher)
    val transport = FakeWearTransport(connectedNodes = listOf("galaxy_s25_ultra"))
    val store = WatchQueueStore(storageDir = tempDir)
    val backgroundAlerts = mutableListOf<Pair<Int, Int>>()

    // Client-side duplicate protection on WatchQueueStore
    val sampleEntry = PendingWatchEntry(
      clientEntryId = "w_same_id",
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.WANTS,
      amountCents = 500L,
      label = "Coffee",
      createdAtMillis = 1_000L,
    )
    store.enqueue(sampleEntry)
    store.enqueue(sampleEntry.copy(amountCents = 999L))
    assertEquals(1, store.loadSync().pendingEntries.size)
    assertEquals(500L, store.loadSync().pendingEntries.single().amountCents)

    val client = WearSyncClient(
      store = store,
      transport = transport,
      scope = clientScope,
      notifier = { accepted, rejected -> backgroundAlerts.add(accepted to rejected) },
      undoGraceDelayMillis = 0L,
      clockProvider = { 2_000L },
    )

    client.enqueueEntry(
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.NEEDS,
      amountCents = 1_500L,
      label = "Food",
      clientEntryId = "w_second",
    )
    client.enqueueEntry(
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.WANTS,
      amountCents = 80_000L,
      label = "Overdraft Item",
      clientEntryId = "w_rejected",
    )
    advanceUntilIdle()
    assertEquals(3, client.uiState.value.pendingCount)

    // Reconcile /cadence/ack accepting w_same_id, rejecting w_rejected, leaving w_second queued.
    client.handleIncomingAck(
      ack = WatchAckPayload(
        acceptedIds = listOf("w_same_id"),
        rejectedIds = listOf("w_rejected"),
        undoneIds = emptyList(),
        syncedAtMillis = 2_500L,
      ),
      fromBackgroundService = true,
    )

    assertEquals(1, client.uiState.value.pendingCount)
    assertEquals("w_second", client.uiState.value.latestUndoableEntry?.clientEntryId)
    assertEquals(listOf(1 to 1), backgroundAlerts)

    // Final ack reconciles remaining entry and Safe to Spend updates cleanly.
    client.handleIncomingSafeToSpend(
      snapshot = WatchSafeToSpendSnapshot(
        formattedAmount = "$19.35",
        amountCents = 1_935L,
        syncedAtMillis = 3_000L,
      ),
      fromBackgroundService = false,
      triggerDrain = false,
    )
    client.handleIncomingAck(
      ack = WatchAckPayload(
        acceptedIds = listOf("w_second"),
        syncedAtMillis = 3_000L,
      ),
      fromBackgroundService = false,
    )
    assertEquals(0, client.uiState.value.pendingCount)
    assertNull(client.uiState.value.latestUndoableEntry)
    assertEquals("$19.35", client.uiState.value.formattedAmount)
  }

  @Test
  fun `one-tap undo within pre-drain grace window cancels locally with zero network traffic`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val clientScope = TestScope(dispatcher)
    val transport = FakeWearTransport(connectedNodes = listOf("galaxy_s25_ultra"))
    val store = WatchQueueStore(storageDir = tempDir)

    val client = WearSyncClient(
      store = store,
      transport = transport,
      scope = clientScope,
      undoGraceDelayMillis = 3_500L,
      clockProvider = { 10_000L },
    )

    client.enqueueEntry(
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.WANTS,
      amountCents = 550L,
      label = "Coffee",
      clientEntryId = "w_grace_cancel",
    )
    assertEquals(1, client.uiState.value.pendingCount)
    assertEquals("w_grace_cancel", client.uiState.value.latestUndoableEntry?.clientEntryId)

    // User taps Undo after 1.2s (well before the 3.5s grace window elapses)
    advanceTimeBy(1_200L)
    runCurrent()
    assertTrue(transport.sentMessages.isEmpty())

    client.undoLatestEntry()
    advanceTimeBy(5_000L)
    advanceUntilIdle()

    assertEquals(0, client.uiState.value.pendingCount)
    assertNull(client.uiState.value.latestUndoableEntry)
    assertTrue(store.loadSync().pendingEntries.isEmpty())
    assertTrue(store.loadSync().pendingUndoIds.isEmpty())
    assertTrue(transport.sentMessages.isEmpty())
  }

  @Test
  fun `one-tap undo while drain is in-flight dispatches undo_entry and clears on ack`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val clientScope = TestScope(dispatcher)
    val transport = FakeWearTransport(connectedNodes = listOf("galaxy_s25_ultra"))
    val store = WatchQueueStore(storageDir = tempDir)

    val client = WearSyncClient(
      store = store,
      transport = transport,
      scope = clientScope,
      undoGraceDelayMillis = 3_500L,
      clockProvider = { 20_000L },
    )

    client.enqueueEntry(
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.WANTS,
      amountCents = 1_500L,
      label = "Lunch",
      clientEntryId = "w_inflight_undo",
    )

    // Let grace window expire so /cadence/entries transmits, but /cadence/ack has NOT arrived yet.
    advanceTimeBy(3_600L)
    advanceUntilIdle()

    assertEquals(
      listOf(WatchSyncContract.PATH_ENTRIES),
      transport.sentMessages.map { it.second },
    )
    // Entry is still unreconciled because ack hasn't arrived yet!
    assertEquals(1, client.uiState.value.pendingCount)
    assertEquals("w_inflight_undo", client.uiState.value.latestUndoableEntry?.clientEntryId)

    // User taps Undo while drain is still unreconciled -> sends /cadence/undo_entry
    client.undoLatestEntry()
    advanceUntilIdle()

    assertEquals(0, client.uiState.value.pendingCount)
    assertNull(client.uiState.value.latestUndoableEntry)
    assertTrue("w_inflight_undo" in store.loadSync().pendingUndoIds)

    val undoMessages = transport.sentMessages.filter { it.second == WatchSyncContract.PATH_UNDO_ENTRY }
    assertEquals(1, undoMessages.size)
    val undoJson = JSONObject(undoMessages.single().third.toString(Charsets.UTF_8))
    assertEquals("w_inflight_undo", undoJson.getString("clientEntryId"))

    // Phone replies with /cadence/ack confirming undoneIds -> pendingUndoIds clears cleanly
    client.handleIncomingAck(
      ack = WatchAckPayload(
        acceptedIds = listOf("w_inflight_undo"),
        undoneIds = listOf("w_inflight_undo"),
        syncedAtMillis = 25_000L,
      ),
      fromBackgroundService = false,
    )
    assertTrue(store.loadSync().pendingUndoIds.isEmpty())
  }

  @Test
  fun `synced phone theme persists across queue store reload and surfaces in WearUiState`() {
    val transport = FakeWearTransport(connectedNodes = emptyList())
    val store = WatchQueueStore(storageDir = tempDir)
    val client = WearSyncClient(
      store = store,
      transport = transport,
      clockProvider = { 5_000L },
    )

    val expectedTheme = WatchThemeSpec(
      themeMode = WatchThemeMode.LIGHT,
      accentPreset = WatchAccentPreset.DYNAMIC_WALLPAPER,
      dynamicPrimaryArgb = 0xFF123456.toInt(),
      dynamicOnPrimaryArgb = 0xFFFFFFFF.toInt(),
      dynamicContainerArgb = 0xFFABCDEF.toInt(),
      dynamicOnContainerArgb = 0xFF001122.toInt(),
    )

    client.handleIncomingSafeToSpend(
      snapshot = WatchSafeToSpendSnapshot(
        formattedAmount = "$25.00",
        amountCents = 2_500L,
        syncedAtMillis = 5_000L,
        theme = expectedTheme,
      ),
      fromBackgroundService = false,
      triggerDrain = false,
    )

    assertEquals(expectedTheme, client.uiState.value.theme)

    val reloadedStore = WatchQueueStore(storageDir = tempDir)
    assertEquals(expectedTheme, reloadedStore.loadSync().cachedSts?.theme)
  }

  @Test
  fun `capability resolution prioritizes capable phone node stages offline DataItem flush and survives send failures without blocking queue`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val clientScope = TestScope(dispatcher)
    val transport = FakeWearTransport(
      connectedNodes = listOf("tablet_node", "galaxy_s25_ultra"),
      capablePhoneNodes = listOf("galaxy_s25_ultra"),
      failSendMessages = true,
    )
    val store = WatchQueueStore(storageDir = tempDir)
    val client = WearSyncClient(
      store = store,
      transport = transport,
      scope = clientScope,
      undoGraceDelayMillis = 0L,
      clockProvider = { 50_000L },
    )

    // 1. Send fails over MessageClient, but queue remains intact and DataItem flush is staged.
    client.enqueueEntry(
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.WANTS,
      amountCents = 475L,
      label = "Coffee",
      clientEntryId = "w_cap_1",
    )
    advanceUntilIdle()

    assertEquals(1, client.uiState.value.pendingCount)
    assertEquals(WearConnectionState.CAPABLE_PHONE_READY, client.uiState.value.connectionState)
    assertTrue(client.uiState.value.lastSyncDiagnostic.orEmpty().contains("entries_msg_failed"))
    assertEquals(1, transport.stagedQueueFlushes.size)
    assertEquals(listOf("w_cap_1"), transport.stagedQueueFlushes.last().first.map { it.clientEntryId })
    // Targeted ONLY capable phone node, never unrelated connected node
    assertEquals(listOf("galaxy_s25_ultra"), transport.sentMessages.map { it.first })

    // 2. Subsequent entry enqueues cleanly without being blocked by the prior failed flush.
    transport.failSendMessages = false
    client.enqueueEntry(
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.NEEDS,
      amountCents = 1_200L,
      label = "Groceries",
      clientEntryId = "w_cap_2",
    )
    advanceUntilIdle()

    assertEquals(2, client.uiState.value.pendingCount)
    val lastEntriesMsg = transport.sentMessages.last { it.second == WatchSyncContract.PATH_ENTRIES }
    assertEquals("galaxy_s25_ultra", lastEntriesMsg.first)
    val arr = JSONObject(lastEntriesMsg.third.toString(Charsets.UTF_8)).getJSONArray("entries")
    assertEquals(2, arr.length())

    // 3. Reconciling ack clears both pending entries and deletes the staged DataItem snapshot.
    client.handleIncomingAck(
      ack = WatchAckPayload(
        acceptedIds = listOf("w_cap_1", "w_cap_2"),
        syncedAtMillis = 55_000L,
      ),
      fromBackgroundService = false,
    )
    advanceUntilIdle()

    assertEquals(0, client.uiState.value.pendingCount)
    assertTrue(transport.clearedQueueFlushes > 0)
  }

  private class FakeWearTransport(
    var connectedNodes: List<String>,
    var capablePhoneNodes: List<String>? = null,
    var failSendMessages: Boolean = false,
  ) : WearTransport {
    val sentMessages = mutableListOf<Triple<String, String, ByteArray>>()
    val stagedQueueFlushes = mutableListOf<Pair<List<PendingWatchEntry>, Set<String>>>()
    var clearedQueueFlushes = 0
    var cachedSts: WatchSafeToSpendSnapshot? = null
    var cachedAck: WatchAckPayload? = null

    override suspend fun getConnectedNodeIds(): List<String> = connectedNodes

    override suspend fun resolvePhonePeers(): WearPeerResolution = WearPeerResolution(
      connectedNodeIds = connectedNodes,
      capablePhoneNodeIds = capablePhoneNodes ?: connectedNodes,
    )

    override suspend fun sendMessage(nodeId: String, path: String, payload: ByteArray): Boolean {
      sentMessages.add(Triple(nodeId, path, payload))
      return !failSendMessages
    }

    override suspend fun publishQueueFlushSnapshot(
      entries: List<PendingWatchEntry>,
      undoIds: Collection<String>,
      sentAtMillis: Long,
    ): Boolean {
      stagedQueueFlushes.add(entries to undoIds.toSet())
      return true
    }

    override suspend fun clearQueueFlushSnapshot(): Boolean {
      clearedQueueFlushes += 1
      return true
    }

    override suspend fun fetchCachedSafeToSpend(): WatchSafeToSpendSnapshot? = cachedSts

    override suspend fun fetchCachedAck(): WatchAckPayload? = cachedAck

    override fun attachForegroundListeners(
      onSafeToSpendChanged: (WatchSafeToSpendSnapshot) -> Unit,
      onAckReceived: (WatchAckPayload) -> Unit,
      onPeerConnected: () -> Unit,
    ) = Unit

    override fun detachForegroundListeners() = Unit
  }
}
