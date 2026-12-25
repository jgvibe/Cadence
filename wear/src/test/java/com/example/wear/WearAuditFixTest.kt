package com.example.wear

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.wear.data.PendingWatchEntry
import com.example.wear.data.WatchAccentPreset
import com.example.wear.data.WatchAckPayload
import com.example.wear.data.WatchEntryBucket
import com.example.wear.data.WatchEntryDirection
import com.example.wear.data.WatchQueueStore
import com.example.wear.data.WatchSafeToSpendSnapshot
import com.example.wear.data.WatchSyncContract
import com.example.wear.data.WatchThemeSpec
import com.example.wear.sync.CadenceWearPathDispatch
import com.example.wear.sync.SystemWatchAlertNotifier
import com.example.wear.sync.WearPeerResolution
import com.example.wear.sync.WearSyncClient
import com.example.wear.sync.WearTransport
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WearAuditFixTest {

  private lateinit var tempDir: File

  @Before
  fun setUp() {
    tempDir = createTempDirectory("cadence_wear_audit").toFile()
  }

  @After
  fun tearDown() {
    tempDir.deleteRecursively()
  }

  @Test
  fun `corrupt watch state is renamed to a sidecar before a later save`() {
    val store = WatchQueueStore(storageDir = tempDir)
    store.enqueue(
      PendingWatchEntry(
        clientEntryId = "w_keep",
        direction = WatchEntryDirection.EXPENSE,
        bucket = WatchEntryBucket.WANTS,
        amountCents = 550L,
        label = "Coffee",
        createdAtMillis = 1_000L,
      ),
    )
    val stateFile = File(tempDir, WatchQueueStore.FILE_NAME)
    val corruptPayload = "{not-valid-json"
    stateFile.writeText(corruptPayload, Charsets.UTF_8)

    val loaded = store.loadSync()
    assertTrue(loaded.pendingEntries.isEmpty())
    val sidecar = File(tempDir, "${WatchQueueStore.FILE_NAME}.corrupt")
    assertTrue(sidecar.exists())
    assertEquals(corruptPayload, sidecar.readText(Charsets.UTF_8))
    assertFalse(stateFile.exists())

    store.enqueue(
      PendingWatchEntry(
        clientEntryId = "w_after",
        direction = WatchEntryDirection.EXPENSE,
        bucket = WatchEntryBucket.NEEDS,
        amountCents = 1_200L,
        label = "Groceries",
        createdAtMillis = 2_000L,
      ),
    )
    assertEquals(corruptPayload, sidecar.readText(Charsets.UTF_8))
    assertEquals("w_after", store.loadSync().pendingEntries.single().clientEntryId)
  }

  @Test
  fun `stale safe to spend is ignored and equal timestamp overwrites`() {
    val store = WatchQueueStore(storageDir = tempDir)
    store.updateCachedSafeToSpend(
      WatchSafeToSpendSnapshot(
        formattedAmount = "$20.00",
        amountCents = 2_000L,
        syncedAtMillis = 100L,
      ),
    )
    store.updateCachedSafeToSpend(
      WatchSafeToSpendSnapshot(
        formattedAmount = "$9.00",
        amountCents = 900L,
        syncedAtMillis = 50L,
      ),
    )
    assertEquals("$20.00", store.loadSync().cachedSts?.formattedAmount)
    assertEquals(100L, store.loadSync().cachedSts?.syncedAtMillis)

    store.updateCachedSafeToSpend(
      WatchSafeToSpendSnapshot(
        formattedAmount = "$21.00",
        amountCents = 2_100L,
        syncedAtMillis = 100L,
      ),
    )
    assertEquals("$21.00", store.loadSync().cachedSts?.formattedAmount)
    assertEquals(2_100L, store.loadSync().cachedSts?.amountCents)
  }

  @Test
  fun `crash safe save replaces prior state and leaves no temp file`() {
    val store = WatchQueueStore(storageDir = tempDir)
    store.enqueue(
      PendingWatchEntry(
        clientEntryId = "w_first",
        direction = WatchEntryDirection.EXPENSE,
        bucket = WatchEntryBucket.WANTS,
        amountCents = 550L,
        label = "Coffee",
        createdAtMillis = 1_000L,
      ),
    )
    val stateFile = File(tempDir, WatchQueueStore.FILE_NAME)
    val firstPayload = stateFile.readText(Charsets.UTF_8)
    assertTrue(firstPayload.contains("w_first"))

    store.enqueue(
      PendingWatchEntry(
        clientEntryId = "w_second",
        direction = WatchEntryDirection.EXPENSE,
        bucket = WatchEntryBucket.NEEDS,
        amountCents = 1_200L,
        label = "Groceries",
        createdAtMillis = 2_000L,
      ),
    )
    assertTrue(stateFile.exists())
    val secondPayload = stateFile.readText(Charsets.UTF_8)
    assertTrue(secondPayload.contains("w_first"))
    assertTrue(secondPayload.contains("w_second"))
    assertFalse(File(tempDir, "${WatchQueueStore.FILE_NAME}.tmp").exists())
    assertEquals(2, WatchQueueStore(storageDir = tempDir).loadSync().pendingEntries.size)
  }

  @Test
  fun `undo during drain restages flush without the cancelled entry`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val clientScope = TestScope(dispatcher)
    val transport = FakeWearTransport(connectedNodes = listOf("galaxy_s25_ultra"))
    transport.holdPublish = true
    val store = WatchQueueStore(storageDir = tempDir)
    val client = WearSyncClient(
      store = store,
      transport = transport,
      scope = clientScope,
      undoGraceDelayMillis = 0L,
      clockProvider = { 30_000L },
    )

    client.enqueueEntry(
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.WANTS,
      amountCents = 1_500L,
      label = "Lunch",
      clientEntryId = "w_race_undo",
    )
    runCurrent()
    assertTrue(transport.publishStarted.isCompleted)

    client.undoLatestEntry()
    transport.releasePublish()
    advanceUntilIdle()

    assertTrue(store.loadSync().pendingEntries.isEmpty())
    assertTrue("w_race_undo" in store.loadSync().pendingUndoIds)
    val lastFlush = transport.stagedQueueFlushes.last()
    assertTrue(lastFlush.first.none { it.clientEntryId == "w_race_undo" })
    assertTrue("w_race_undo" in lastFlush.second)
    assertTrue(transport.sentMessages.none { message ->
      message.second == WatchSyncContract.PATH_ENTRIES &&
        message.third.toString(Charsets.UTF_8).contains("w_race_undo")
    })
  }

  @Test
  fun `cobalt magenta lime accents persist and unknown names fall back to emerald`() {
    val store = WatchQueueStore(storageDir = tempDir)
    val client = WearSyncClient(
      store = store,
      transport = FakeWearTransport(connectedNodes = emptyList()),
      clockProvider = { 5_000L },
    )

    listOf(
      WatchAccentPreset.COBALT,
      WatchAccentPreset.MAGENTA,
      WatchAccentPreset.LIME,
    ).forEachIndexed { index, preset ->
      client.handleIncomingSafeToSpend(
        snapshot = WatchSafeToSpendSnapshot(
          formattedAmount = "$10.00",
          amountCents = 1_000L,
          syncedAtMillis = 10L + index,
          theme = WatchThemeSpec(accentPreset = preset),
        ),
        fromBackgroundService = false,
        triggerDrain = false,
      )
      assertEquals(preset, client.uiState.value.theme.accentPreset)
      assertEquals(preset, WatchQueueStore(storageDir = tempDir).loadSync().cachedSts?.theme?.accentPreset)
    }

    assertEquals(WatchAccentPreset.EMERALD, WatchAccentPreset.parse("NEON_PINK"))
    assertEquals(WatchAccentPreset.COBALT, WatchAccentPreset.parse("COBALT"))
    assertEquals(
      Color(0xFF3B82F6),
      resolveWearAccent(WatchThemeSpec(accentPreset = WatchAccentPreset.COBALT), isDark = true).primary,
    )
    assertEquals(
      Color(0xFFC026D3),
      resolveWearAccent(WatchThemeSpec(accentPreset = WatchAccentPreset.MAGENTA), isDark = false).primary,
    )
    assertEquals(
      Color(0xFFA3E635),
      resolveWearAccent(WatchThemeSpec(accentPreset = WatchAccentPreset.LIME), isDark = true).primary,
    )
  }

  @Test
  fun `mixed ack notification reports both accepted and rejected counts`() {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    shadowOf(context as android.app.Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    val notifier = SystemWatchAlertNotifier(context)
    notifier.notifyBackgroundSyncOutcome(acceptedCount = 2, rejectedCount = 1)

    val manager = context.getSystemService(NotificationManager::class.java)
    val posted = shadowOf(manager).allNotifications
    assertEquals(1, posted.size)
    val notification = posted.single()
    assertEquals("Cadence sync update", notification.extras.getString(Notification.EXTRA_TITLE))
    assertEquals(
      "Synced 2, blocked 1 wrist entry(s).",
      notification.extras.getString(Notification.EXTRA_TEXT),
    )
  }

  @Test
  fun `listener path dispatch applies sts ack pong and capability`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val clientScope = TestScope(dispatcher)
    val transport = FakeWearTransport(connectedNodes = listOf("galaxy_s25_ultra"))
    val store = WatchQueueStore(storageDir = tempDir)
    val client = WearSyncClient(
      store = store,
      transport = transport,
      scope = clientScope,
      undoGraceDelayMillis = 0L,
      clockProvider = { 40_000L },
    )

    CadenceWearPathDispatch.handleDataPath(
      path = WatchSyncContract.PATH_STS,
      snapshot = WatchSafeToSpendSnapshot(
        formattedAmount = "$18.00",
        amountCents = 1_800L,
        syncedAtMillis = 40_000L,
        theme = WatchThemeSpec(accentPreset = WatchAccentPreset.LIME),
      ),
      ack = null,
      client = client,
    )
    assertEquals("$18.00", client.uiState.value.formattedAmount)
    assertEquals(WatchAccentPreset.LIME, client.uiState.value.theme.accentPreset)

    store.enqueue(
      PendingWatchEntry(
        clientEntryId = "w_ack_path",
        direction = WatchEntryDirection.EXPENSE,
        bucket = WatchEntryBucket.WANTS,
        amountCents = 550L,
        label = "Coffee",
        createdAtMillis = 40_000L,
      ),
    )
    CadenceWearPathDispatch.handleDataPath(
      path = WatchSyncContract.PATH_ACK,
      snapshot = null,
      ack = WatchAckPayload(
        acceptedIds = listOf("w_ack_path"),
        syncedAtMillis = 40_100L,
      ),
      client = client,
    )
    assertTrue(store.loadSync().pendingEntries.isEmpty())

    CadenceWearPathDispatch.handleMessage(
      path = WatchSyncContract.PATH_ACK,
      data = """{"acceptedIds":[],"rejectedIds":[],"undoneIds":[],"syncedAtMillis":40100}""".toByteArray(),
      sourceNodeId = "galaxy_s25_ultra",
      client = client,
    )

    CadenceWearPathDispatch.handleMessage(
      path = WatchSyncContract.PATH_PONG,
      data = "40".toByteArray(),
      sourceNodeId = "galaxy_s25_ultra",
      client = client,
    )
    CadenceWearPathDispatch.handleCapability(
      capabilityName = WatchSyncContract.CAPABILITY_PHONE_APP,
      nodeIds = listOf("galaxy_s25_ultra"),
      client = client,
    )
    advanceUntilIdle()
    assertTrue(transport.sentMessages.any { it.second == WatchSyncContract.PATH_REQUEST_SYNC })

    CadenceWearPathDispatch.handleDataPath(
      path = "/cadence/unknown",
      snapshot = WatchSafeToSpendSnapshot(
        formattedAmount = "$1.00",
        amountCents = 100L,
        syncedAtMillis = 99_000L,
      ),
      ack = null,
      client = client,
    )
    assertEquals("$18.00", client.uiState.value.formattedAmount)
  }

  private class FakeWearTransport(
    var connectedNodes: List<String>,
  ) : WearTransport {
    val sentMessages = mutableListOf<Triple<String, String, ByteArray>>()
    val stagedQueueFlushes = mutableListOf<Pair<List<PendingWatchEntry>, Set<String>>>()
    var holdPublish = false
    val publishStarted = CompletableDeferred<Unit>()
    private val publishRelease = CompletableDeferred<Unit>()

    fun releasePublish() {
      if (!publishRelease.isCompleted) publishRelease.complete(Unit)
    }

    override suspend fun getConnectedNodeIds(): List<String> = connectedNodes

    override suspend fun resolvePhonePeers(): WearPeerResolution = WearPeerResolution(
      connectedNodeIds = connectedNodes,
      capablePhoneNodeIds = connectedNodes,
    )

    override suspend fun sendMessage(nodeId: String, path: String, payload: ByteArray): Boolean {
      sentMessages.add(Triple(nodeId, path, payload))
      return true
    }

    override suspend fun publishQueueFlushSnapshot(
      entries: List<PendingWatchEntry>,
      undoIds: Collection<String>,
      sentAtMillis: Long,
    ): Boolean {
      if (!publishStarted.isCompleted) publishStarted.complete(Unit)
      if (holdPublish) publishRelease.await()
      stagedQueueFlushes.add(entries to undoIds.toSet())
      return true
    }

    override suspend fun clearQueueFlushSnapshot(): Boolean = true

    override suspend fun fetchCachedSafeToSpend(): WatchSafeToSpendSnapshot? = null

    override suspend fun fetchCachedAck(): WatchAckPayload? = null

    override fun attachForegroundListeners(
      onSafeToSpendChanged: (WatchSafeToSpendSnapshot) -> Unit,
      onAckReceived: (WatchAckPayload) -> Unit,
      onPeerConnected: () -> Unit,
    ) = Unit

    override fun detachForegroundListeners() = Unit
  }
}
