package com.example.wear.sync

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.wear.MainActivity
import com.example.wear.R
import com.example.wear.data.PendingWatchEntry
import com.example.wear.data.UndoQueueResult
import com.example.wear.data.WatchAckPayload
import com.example.wear.data.WatchCurrencyFormatter
import com.example.wear.data.WatchAccentPreset
import com.example.wear.data.WatchEntryBucket
import com.example.wear.data.WatchEntryDirection
import com.example.wear.data.WatchFavoriteTemplate
import com.example.wear.data.WatchPersistedState
import com.example.wear.data.WatchQueueStore
import com.example.wear.data.WatchSafeToSpendSnapshot
import com.example.wear.data.WatchStarterFavorites
import com.example.wear.data.WatchSyncContract
import com.example.wear.data.WatchSyncDiagnostics
import com.example.wear.data.WatchThemeMode
import com.example.wear.data.WatchThemeSpec
import com.example.wear.data.WatchWireCodec
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.CapabilityInfo
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

enum class WearConnectionState {
  UNKNOWN,
  DISCONNECTED,
  CONNECTED_NO_PHONE_APP,
  CAPABLE_PHONE_READY,
}

data class WearPeerResolution(
  val connectedNodeIds: List<String>,
  val capablePhoneNodeIds: List<String> = emptyList(),
) {
  val targetNodeIds: List<String>
    get() = if (capablePhoneNodeIds.isNotEmpty()) capablePhoneNodeIds else connectedNodeIds

  val connectionState: WearConnectionState
    get() = when {
      capablePhoneNodeIds.isNotEmpty() -> WearConnectionState.CAPABLE_PHONE_READY
      connectedNodeIds.isNotEmpty() -> WearConnectionState.CONNECTED_NO_PHONE_APP
      else -> WearConnectionState.DISCONNECTED
    }
}

data class WearUiState(
  val formattedAmount: String? = null,
  val amountCents: Long? = null,
  val syncedAtMillis: Long? = null,
  val favorites: List<WatchFavoriteTemplate> = WatchStarterFavorites.defaults(),
  val pendingCount: Int = 0,
  val latestUndoableEntry: PendingWatchEntry? = null,
  val isDraining: Boolean = false,
  val syncBannerMessage: String? = null,
  val permissionGateCompleted: Boolean = false,
  val theme: WatchThemeSpec = WatchThemeSpec(),
  val connectionState: WearConnectionState = WearConnectionState.UNKNOWN,
  val lastSyncDiagnostic: String? = null,
)

interface WearTransport {
  suspend fun getConnectedNodeIds(): List<String>
  suspend fun resolvePhonePeers(): WearPeerResolution {
    val connected = getConnectedNodeIds()
    return WearPeerResolution(
      connectedNodeIds = connected,
      capablePhoneNodeIds = connected,
    )
  }
  suspend fun sendMessage(nodeId: String, path: String, payload: ByteArray): Boolean
  suspend fun publishQueueFlushSnapshot(
    entries: List<PendingWatchEntry>,
    undoIds: Collection<String>,
    sentAtMillis: Long,
  ): Boolean = false
  suspend fun clearQueueFlushSnapshot(): Boolean = false
  suspend fun fetchCachedSafeToSpend(): WatchSafeToSpendSnapshot?
  suspend fun fetchCachedAck(): WatchAckPayload?
  fun attachForegroundListeners(
    onSafeToSpendChanged: (WatchSafeToSpendSnapshot) -> Unit,
    onAckReceived: (WatchAckPayload) -> Unit,
    onPeerConnected: () -> Unit,
  )
  fun detachForegroundListeners()
}

fun interface WatchAlertNotifier {
  fun notifyBackgroundSyncOutcome(acceptedCount: Int, rejectedCount: Int)
}

/**
 * Standard OS notification publisher for background sync outcomes on Wear OS.
 * Uses default system alert channel behavior with zero custom vibration patterns or haptics.
 */
class SystemWatchAlertNotifier(
  private val context: Context,
) : WatchAlertNotifier {

  override fun notifyBackgroundSyncOutcome(acceptedCount: Int, rejectedCount: Int) {
    if (acceptedCount <= 0 && rejectedCount <= 0) return
    if (
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
      PackageManager.PERMISSION_GRANTED
    ) {
      return
    }

    runCatching {
      val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      val channel = NotificationChannel(
        CHANNEL_ID,
        context.getString(R.string.wear_sync_channel_name),
        NotificationManager.IMPORTANCE_DEFAULT,
      ).apply {
        description = context.getString(R.string.wear_sync_channel_desc)
      }
      manager.createNotificationChannel(channel)

      val openIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
      val pendingIntent = PendingIntent.getActivity(
        context,
        NOTIFICATION_ID,
        openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

      val title: String
      val body: String
      when {
        acceptedCount > 0 && rejectedCount > 0 -> {
          title = context.getString(R.string.wear_notif_mixed_title)
          body = context.getString(R.string.wear_notif_mixed_body, acceptedCount, rejectedCount)
        }
        rejectedCount > 0 -> {
          title = context.getString(R.string.wear_notif_blocked_title)
          body = context.getString(R.string.wear_notif_blocked_body, rejectedCount)
        }
        else -> {
          title = context.getString(R.string.wear_notif_synced_title)
          body = context.getString(R.string.wear_notif_synced_body, acceptedCount)
        }
      }

      val notification = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_launcher_wear)
        .setContentTitle(title)
        .setContentText(body)
        .setContentIntent(pendingIntent)
        .setAutoCancel(true)
        .setOnlyAlertOnce(true)
        .build()

      manager.notify(NOTIFICATION_ID, notification)
    }
  }

  companion object {
    const val CHANNEL_ID = "cadence_wear_sync_default"
    private const val NOTIFICATION_ID = 4001
  }
}

class PlayServicesWearTransport(
  context: Context,
) : WearTransport {

  private val appContext = context.applicationContext ?: context
  private val dataClient by lazy { Wearable.getDataClient(appContext) }
  private val messageClient by lazy { Wearable.getMessageClient(appContext) }
  private val nodeClient by lazy { Wearable.getNodeClient(appContext) }
  private val capabilityClient by lazy { Wearable.getCapabilityClient(appContext) }

  private var dataListener: DataClient.OnDataChangedListener? = null
  private var messageListener: MessageClient.OnMessageReceivedListener? = null
  private var capabilityListener: CapabilityClient.OnCapabilityChangedListener? = null

  override suspend fun getConnectedNodeIds(): List<String> =
    runCatching { nodeClient.connectedNodes.await().map { it.id } }
      .onFailure { WatchSyncDiagnostics.warn("watch_get_connected_nodes_failed", error = it) }
      .getOrDefault(emptyList())

  override suspend fun resolvePhonePeers(): WearPeerResolution {
    val connected = getConnectedNodeIds()
    val capable = runCatching {
      capabilityClient
        .getCapability(WatchSyncContract.CAPABILITY_PHONE_APP, CapabilityClient.FILTER_REACHABLE)
        .await()
        .nodes
        .map { it.id }
    }.onFailure {
      WatchSyncDiagnostics.warn("watch_get_phone_capability_failed", error = it)
    }.getOrDefault(emptyList())

    val resolution = WearPeerResolution(
      connectedNodeIds = connected,
      capablePhoneNodeIds = capable,
    )
    WatchSyncDiagnostics.info(
      "watch_peer_resolution",
      "state=${resolution.connectionState} connected=${connected.size} capablePhone=${capable.size} pkg=${appContext.packageName}",
    )
    if (connected.isNotEmpty() && capable.isEmpty()) {
      WatchSyncDiagnostics.warn(
        "watch_phone_capability_missing",
        "Phone node(s) ${connected.joinToString(",")} connected without '${WatchSyncContract.CAPABILITY_PHONE_APP}'; falling back to direct node messaging",
      )
    }
    return resolution
  }

  override suspend fun sendMessage(nodeId: String, path: String, payload: ByteArray): Boolean =
    runCatching {
      messageClient.sendMessage(nodeId, path, payload).await()
      WatchSyncDiagnostics.info(
        "watch_msg_sent",
        "node=$nodeId path=$path bytes=${payload.size}",
      )
      true
    }.onFailure {
      WatchSyncDiagnostics.warn(
        "watch_msg_send_failed",
        "node=$nodeId path=$path bytes=${payload.size}",
        it,
      )
    }.getOrDefault(false)

  override suspend fun publishQueueFlushSnapshot(
    entries: List<PendingWatchEntry>,
    undoIds: Collection<String>,
    sentAtMillis: Long,
  ): Boolean {
    if (entries.isEmpty() && undoIds.isEmpty()) {
      return clearQueueFlushSnapshot()
    }
    return runCatching {
      val entriesJson = if (entries.isEmpty()) "" else WatchWireCodec.encodeEntriesBatchJson(entries, sentAtMillis)
      val undoIdsJson = if (undoIds.isEmpty()) "" else WatchWireCodec.encodeUndoIdsBatchJson(undoIds)
      val request = PutDataMapRequest.create(WatchSyncContract.PATH_QUEUE_FLUSH).apply {
        dataMap.putString(WatchSyncContract.KEY_ENTRIES_JSON, entriesJson)
        dataMap.putString(WatchSyncContract.KEY_UNDO_IDS_JSON, undoIdsJson)
        dataMap.putLong(WatchSyncContract.KEY_SENT_AT_MILLIS, sentAtMillis)
      }.asPutDataRequest().setUrgent()
      dataClient.putDataItem(request).await()
      WatchSyncDiagnostics.info(
        "watch_queue_flush_dataitem_staged",
        "entries=${entries.size} undos=${undoIds.size} at=$sentAtMillis",
      )
      true
    }.onFailure {
      WatchSyncDiagnostics.warn(
        "watch_queue_flush_dataitem_failed",
        "entries=${entries.size} undos=${undoIds.size}",
        it,
      )
    }.getOrDefault(false)
  }

  override suspend fun clearQueueFlushSnapshot(): Boolean = runCatching {
    val deleted = dataClient
      .deleteDataItems(Uri.parse("wear://*${WatchSyncContract.PATH_QUEUE_FLUSH}"))
      .await()
    if (deleted > 0) {
      WatchSyncDiagnostics.info("watch_queue_flush_dataitem_cleared", "deleted=$deleted")
    }
    true
  }.onFailure {
    WatchSyncDiagnostics.warn("watch_queue_flush_clear_failed", error = it)
  }.getOrDefault(false)

  override suspend fun fetchCachedSafeToSpend(): WatchSafeToSpendSnapshot? = runCatching {
    val buffer = dataClient.getDataItems(Uri.parse("wear://*${WatchSyncContract.PATH_STS}")).await()
    try {
      var latest: WatchSafeToSpendSnapshot? = null
      for (item in buffer) {
        if (item.uri.path == WatchSyncContract.PATH_STS) {
          val parsed = parseSafeToSpendItem(item) ?: continue
          if (latest == null || parsed.syncedAtMillis >= latest.syncedAtMillis) {
            latest = parsed
          }
        }
      }
      latest
    } finally {
      buffer.release()
    }
  }.onFailure {
    WatchSyncDiagnostics.warn("watch_fetch_cached_sts_failed", error = it)
  }.getOrNull()

  override suspend fun fetchCachedAck(): WatchAckPayload? = runCatching {
    val buffer = dataClient.getDataItems(Uri.parse("wear://*${WatchSyncContract.PATH_ACK}")).await()
    try {
      var latest: WatchAckPayload? = null
      for (item in buffer) {
        if (item.uri.path == WatchSyncContract.PATH_ACK) {
          val parsed = parseAckDataItem(item) ?: continue
          if (latest == null || parsed.syncedAtMillis >= latest.syncedAtMillis) {
            latest = parsed
          }
        }
      }
      latest
    } finally {
      buffer.release()
    }
  }.onFailure {
    WatchSyncDiagnostics.warn("watch_fetch_cached_ack_failed", error = it)
  }.getOrNull()

  override fun attachForegroundListeners(
    onSafeToSpendChanged: (WatchSafeToSpendSnapshot) -> Unit,
    onAckReceived: (WatchAckPayload) -> Unit,
    onPeerConnected: () -> Unit,
  ) {
    detachForegroundListeners()

    val dListener = DataClient.OnDataChangedListener { events: DataEventBuffer ->
      try {
        for (event in events) {
          if (event.type != DataEvent.TYPE_CHANGED) continue
          when (event.dataItem.uri.path) {
            WatchSyncContract.PATH_STS -> parseSafeToSpendItem(event.dataItem)?.let(onSafeToSpendChanged)
            WatchSyncContract.PATH_ACK -> parseAckDataItem(event.dataItem)?.let(onAckReceived)
          }
        }
      } finally {
        events.release()
      }
    }
    val mListener = MessageClient.OnMessageReceivedListener { event: MessageEvent ->
      when (event.path) {
        WatchSyncContract.PATH_ACK -> WatchWireCodec.decodeAckBytes(event.data)?.let(onAckReceived)
        WatchSyncContract.PATH_PONG -> {
          WatchSyncDiagnostics.info("watch_fg_pong_received", "node=${event.sourceNodeId}")
          onPeerConnected()
        }
      }
    }
    val cListener = CapabilityClient.OnCapabilityChangedListener { info: CapabilityInfo ->
      WatchSyncDiagnostics.info(
        "watch_fg_capability_changed",
        "cap=${info.name} nodes=${info.nodes.size}",
      )
      if (info.nodes.isNotEmpty()) {
        onPeerConnected()
      }
    }

    dataListener = dListener
    messageListener = mListener
    capabilityListener = cListener

    runCatching { dataClient.addListener(dListener) }
      .onFailure { WatchSyncDiagnostics.warn("watch_add_data_listener_failed", error = it) }
    runCatching { messageClient.addListener(mListener) }
      .onFailure { WatchSyncDiagnostics.warn("watch_add_msg_listener_failed", error = it) }
    runCatching {
      capabilityClient.addListener(
        cListener,
        WatchSyncContract.CAPABILITY_PHONE_APP,
      )
    }.onFailure {
      WatchSyncDiagnostics.warn("watch_add_cap_listener_failed", error = it)
    }
  }

  override fun detachForegroundListeners() {
    dataListener?.let { runCatching { dataClient.removeListener(it) } }
    messageListener?.let { runCatching { messageClient.removeListener(it) } }
    capabilityListener?.let { runCatching { capabilityClient.removeListener(it) } }
    dataListener = null
    messageListener = null
    capabilityListener = null
  }

  companion object {
    fun parseSafeToSpendItem(item: DataItem): WatchSafeToSpendSnapshot? {
      val dataMap = DataMapItem.fromDataItem(item).dataMap
      val formatted = dataMap.getString(WatchSyncContract.KEY_FORMATTED)?.takeIf { it.isNotBlank() }
        ?: return null
      val syncedAt = dataMap.getLong(WatchSyncContract.KEY_SYNCED_AT_MILLIS, 0L)
      val amountCents = if (dataMap.containsKey(WatchSyncContract.KEY_AMOUNT_CENTS)) {
        dataMap.getLong(WatchSyncContract.KEY_AMOUNT_CENTS, 0L)
      } else {
        (dataMap.getDouble(WatchSyncContract.KEY_AMOUNT, 0.0) * 100.0).roundToLong()
      }
      val isConfigured = dataMap.getBoolean(WatchSyncContract.KEY_IS_CONFIGURED, true)
      val favoritesJson = dataMap.getString(WatchSyncContract.KEY_FAVORITES_JSON, "[]")
      val themeMode = runCatching {
        WatchThemeMode.valueOf(
          dataMap.getString(WatchSyncContract.KEY_THEME_MODE) ?: WatchThemeMode.OLED_BLACK.name,
        )
      }.getOrDefault(WatchThemeMode.OLED_BLACK)
      val accentPreset = WatchAccentPreset.parse(
        dataMap.getString(WatchSyncContract.KEY_ACCENT_PRESET) ?: WatchAccentPreset.EMERALD.name,
      )
      val theme = WatchThemeSpec(
        themeMode = themeMode,
        accentPreset = accentPreset,
        dynamicPrimaryArgb = if (dataMap.containsKey(WatchSyncContract.KEY_DYNAMIC_PRIMARY_ARGB)) {
          dataMap.getInt(WatchSyncContract.KEY_DYNAMIC_PRIMARY_ARGB)
        } else {
          null
        },
        dynamicOnPrimaryArgb = if (dataMap.containsKey(WatchSyncContract.KEY_DYNAMIC_ON_PRIMARY_ARGB)) {
          dataMap.getInt(WatchSyncContract.KEY_DYNAMIC_ON_PRIMARY_ARGB)
        } else {
          null
        },
        dynamicContainerArgb = if (dataMap.containsKey(WatchSyncContract.KEY_DYNAMIC_CONTAINER_ARGB)) {
          dataMap.getInt(WatchSyncContract.KEY_DYNAMIC_CONTAINER_ARGB)
        } else {
          null
        },
        dynamicOnContainerArgb = if (dataMap.containsKey(WatchSyncContract.KEY_DYNAMIC_ON_CONTAINER_ARGB)) {
          dataMap.getInt(WatchSyncContract.KEY_DYNAMIC_ON_CONTAINER_ARGB)
        } else {
          null
        },
      )
      return WatchSafeToSpendSnapshot(
        formattedAmount = formatted,
        amountCents = amountCents,
        syncedAtMillis = syncedAt,
        isConfigured = isConfigured,
        favorites = WatchWireCodec.decodeFavoritesJson(favoritesJson),
        theme = theme,
      )
    }

    fun parseAckDataItem(item: DataItem): WatchAckPayload? {
      val dataMap = DataMapItem.fromDataItem(item).dataMap
      val rawJson = dataMap.getString(WatchSyncContract.KEY_ACK_JSON).orEmpty()
      if (rawJson.isNotBlank()) {
        WatchWireCodec.decodeAckJson(rawJson)?.let { return it }
      }
      val accepted = dataMap.getStringArrayList(WatchSyncContract.KEY_ACCEPTED_IDS)?.toList().orEmpty()
      val rejected = dataMap.getStringArrayList(WatchSyncContract.KEY_REJECTED_IDS)?.toList().orEmpty()
      val undone = dataMap.getStringArrayList(WatchSyncContract.KEY_UNDONE_IDS)?.toList().orEmpty()
      val syncedAt = dataMap.getLong(WatchSyncContract.KEY_SYNCED_AT_MILLIS, 0L)
      return WatchAckPayload(
        acceptedIds = accepted,
        rejectedIds = rejected,
        undoneIds = undone,
        syncedAtMillis = syncedAt,
      )
    }
  }
}

/**
 * Process-wide Wear OS sync coordinator managing the offline wrist queue, 3.5s pre-drain Undo
 * grace window, reconnect draining, `/cadence/ack` reconciliation, and foreground/background
 * lifecycle transitions.
 */
class WearSyncClient(
  private val store: WatchQueueStore,
  private val transport: WearTransport,
  private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
  private val notifier: WatchAlertNotifier = WatchAlertNotifier { _, _ -> },
  private val undoGraceDelayMillis: Long = DEFAULT_UNDO_GRACE_MILLIS,
  private val clockProvider: () -> Long = { System.currentTimeMillis() },
) {

  private val drainMutex = Mutex()
  private val queueLock = Any()
  private val foregroundClients = AtomicInteger(0)

  private val _uiState = MutableStateFlow(buildUiState(store.loadSync()))
  val uiState: StateFlow<WearUiState> = _uiState.asStateFlow()

  private var graceDrainJob: Job? = null

  val isInForeground: Boolean
    get() = foregroundClients.get() > 0

  fun onForegroundStart() {
    if (foregroundClients.incrementAndGet() == 1) {
      transport.attachForegroundListeners(
        onSafeToSpendChanged = { snapshot ->
          handleIncomingSafeToSpend(snapshot, fromBackgroundService = false)
        },
        onAckReceived = { ack ->
          handleIncomingAck(ack, fromBackgroundService = false)
        },
        onPeerConnected = {
          onReconnectDetected()
        },
      )
    }
    syncUiFromStore(store.loadSync())
  }

  fun onForegroundResume() {
    syncUiFromStore(store.loadSync())
    scope.launch {
      transport.fetchCachedSafeToSpend()?.let { cachedSts ->
        handleIncomingSafeToSpend(cachedSts, fromBackgroundService = false, triggerDrain = false)
      }
      transport.fetchCachedAck()?.let { cachedAck ->
        handleIncomingAck(cachedAck, fromBackgroundService = false)
      }
      requestFreshSyncFromPhone()
      if (graceDrainJob?.isActive != true) {
        drainNow(notifyInBackground = false)
      }
    }
  }

  fun onForegroundStop() {
    val remaining = foregroundClients.decrementAndGet().coerceAtLeast(0)
    foregroundClients.set(remaining)
    if (remaining == 0) {
      transport.detachForegroundListeners()
    }
  }

  fun onReconnectDetected() {
    WatchSyncDiagnostics.info("watch_reconnect_detected", "fg=$isInForeground")
    scope.launch {
      requestFreshSyncFromPhone()
      if (graceDrainJob?.isActive != true) {
        drainNow(notifyInBackground = !isInForeground)
      }
    }
  }

  fun onCapabilityNodesChanged(
    capabilityName: String,
    nodeIds: List<String>,
  ) {
    val nextState = if (nodeIds.isNotEmpty()) {
      WearConnectionState.CAPABLE_PHONE_READY
    } else {
      WearConnectionState.DISCONNECTED
    }
    _uiState.update {
      it.copy(
        connectionState = nextState,
        lastSyncDiagnostic = "capability=$capabilityName nodes=${nodeIds.size}",
      )
    }
    if (nodeIds.isNotEmpty()) {
      onReconnectDetected()
    }
  }

  fun markPermissionGateCompleted() {
    val updated = store.markPermissionGateCompleted()
    syncUiFromStore(updated)
  }

  /**
   * Queues a wrist transaction atomically on disk, exposes it immediately for one-tap Undo and
   * pending badge display, and schedules queue drain after [undoGraceDelayMillis].
   */
  fun enqueueEntry(
    direction: WatchEntryDirection,
    bucket: WatchEntryBucket,
    amountCents: Long,
    label: String,
    favoriteId: String? = null,
    clientEntryId: String = "w_${UUID.randomUUID()}",
  ): PendingWatchEntry {
    val entry = PendingWatchEntry(
      clientEntryId = clientEntryId,
      direction = direction,
      bucket = bucket,
      amountCents = amountCents,
      label = label.trim().ifEmpty {
        if (direction == WatchEntryDirection.INCOME) "Income" else "Expense"
      },
      createdAtMillis = clockProvider(),
      favoriteId = favoriteId,
    )
    synchronized(queueLock) {
      val updated = store.enqueue(entry)
      syncUiFromStore(updated, clearBanner = true)
    }

    graceDrainJob?.cancel()
    graceDrainJob = scope.launch {
      if (undoGraceDelayMillis > 0L) {
        delay(undoGraceDelayMillis)
      }
      drainNow(notifyInBackground = !isInForeground)
    }
    return entry
  }

  /**
   * Cancels the most recently queued/unreconciled wrist entry before drain completes.
   * - If never transmitted yet, removes it locally with zero phone mutations.
   * - If a transmission attempt already began, removes it locally, persists `pendingUndoIds`,
   *   and dispatches `/cadence/undo_entry` to the phone.
   */
  fun undoLatestEntry() {
    graceDrainJob?.cancel()
    graceDrainJob = null

    val result = synchronized(queueLock) {
      store.undoLatestUnreconciled()
    }
    when (result) {
      is UndoQueueResult.NothingToUndo -> {
        syncUiFromStore(result.state)
      }

      is UndoQueueResult.Undone -> {
        val signed = WatchCurrencyFormatter.formatSigned(
          result.removedEntry.direction,
          result.removedEntry.amountCents,
        )
        syncUiFromStore(
          persisted = result.updatedState,
          bannerOverride = "Undid ${result.removedEntry.label} ($signed)",
        )
        if (
          result.requiresRemoteUndo ||
          result.updatedState.pendingEntries.isNotEmpty() ||
          result.updatedState.pendingUndoIds.isNotEmpty()
        ) {
          scope.launch {
            drainNow(notifyInBackground = false)
          }
        } else {
          scope.launch {
            drainMutex.withLock {
              restageQueueFlushFromStore(published = null)
            }
          }
        }
      }
    }
  }

  /**
   * Immediately attempts to replay any `pendingUndoIds` and transmit all `pendingEntries` in a
   * single `/cadence/entries` batch over `MessageClient`, while also staging a durable
   * `/cadence/queue_flush` `DataItem` so Play Services delivers offline entries on reconnect even
   * if real-time message delivery drops or no peer node is currently reachable.
   */
  suspend fun drainNow(notifyInBackground: Boolean = false): Boolean = drainMutex.withLock {
    val initial = synchronized(queueLock) {
      val current = store.loadSync()
      // Mark queued entries as in-flight before staging DataLayer/Message transmissions so that an
      // Undo tapped during an offline or delayed flush still records a remote undo tombstone.
      if (current.pendingEntries.isNotEmpty()) {
        store.markEntriesSent(current.pendingEntries.map { it.clientEntryId })
      }
      store.loadSync()
    }
    if (initial.pendingEntries.isEmpty() && initial.pendingUndoIds.isEmpty()) {
      transport.clearQueueFlushSnapshot()
      _uiState.update { it.copy(isDraining = false) }
      return@withLock false
    }

    val now = clockProvider()
    val peers = transport.resolvePhonePeers()
    val nodes = peers.targetNodeIds
    val flushSnapshot = synchronized(queueLock) { store.loadSync() }
    val stagedDataItem = transport.publishQueueFlushSnapshot(
      entries = flushSnapshot.pendingEntries,
      undoIds = flushSnapshot.pendingUndoIds,
      sentAtMillis = now,
    )

    if (nodes.isEmpty()) {
      restageQueueFlushFromStore(published = flushSnapshot)
      val diag = "drain_deferred_offline: entries=${flushSnapshot.pendingEntries.size} undos=${flushSnapshot.pendingUndoIds.size} dataItemStaged=$stagedDataItem"
      WatchSyncDiagnostics.warn("watch_drain_no_peers", diag)
      _uiState.update {
        it.copy(
          isDraining = false,
          connectionState = peers.connectionState,
          lastSyncDiagnostic = diag,
        )
      }
      return@withLock false
    }

    _uiState.update {
      it.copy(
        connectionState = peers.connectionState,
      )
    }

    var sentAny = false

    // 1. Replay any pending remote undo requests first so cancellations win cleanly.
    val undoIds = synchronized(queueLock) { store.loadSync().pendingUndoIds }
    for (undoId in undoIds) {
      val payload = WatchWireCodec.encodeUndoRequest(
        clientEntryId = undoId,
        requestedAtMillis = clockProvider(),
      )
      var undoDelivered = false
      for (nodeId in nodes) {
        if (transport.sendMessage(nodeId, WatchSyncContract.PATH_UNDO_ENTRY, payload)) {
          undoDelivered = true
          sentAny = true
        }
      }
      if (!undoDelivered) {
        WatchSyncDiagnostics.warn(
          "watch_undo_msg_undelivered",
          "id=$undoId nodes=${nodes.joinToString(",")} dataItemStaged=$stagedDataItem",
        )
      }
    }

    // 2. Transmit remaining pending entries batch.
    val latest = synchronized(queueLock) { store.loadSync() }
    val entriesToSend = latest.pendingEntries
    if (entriesToSend.isEmpty()) {
      restageQueueFlushFromStore(published = flushSnapshot)
      _uiState.update {
        it.copy(
          isDraining = false,
          lastSyncDiagnostic = "undo_flushed: nodes=${nodes.size} sent=$sentAny",
        )
      }
      return@withLock sentAny
    }

    _uiState.update { it.copy(isDraining = true) }
    synchronized(queueLock) {
      store.markEntriesSent(entriesToSend.map { it.clientEntryId })
    }

    val batchSentAt = clockProvider()
    val batchPayload = WatchWireCodec.encodeEntriesBatch(
      entries = entriesToSend,
      sentAtMillis = batchSentAt,
    )
    var batchDelivered = false
    for (nodeId in nodes) {
      if (transport.sendMessage(nodeId, WatchSyncContract.PATH_ENTRIES, batchPayload)) {
        batchDelivered = true
        sentAny = true
      }
    }

    restageQueueFlushFromStore(published = flushSnapshot)

    if (!batchDelivered) {
      val diag = "entries_msg_failed: count=${entriesToSend.size} nodes=${nodes.joinToString(",")} dataItemStaged=$stagedDataItem"
      WatchSyncDiagnostics.warn("watch_entries_batch_msg_failed", diag)
      _uiState.update {
        it.copy(
          isDraining = false,
          lastSyncDiagnostic = diag,
        )
      }
    } else {
      val diag = "entries_batch_sent: count=${entriesToSend.size} nodes=${nodes.size} bg=$notifyInBackground"
      WatchSyncDiagnostics.info("watch_entries_batch_sent", diag)
      _uiState.update { it.copy(lastSyncDiagnostic = diag) }
    }
    return@withLock sentAny
  }

  private suspend fun restageQueueFlushFromStore(published: WatchPersistedState?) {
    val current = synchronized(queueLock) { store.loadSync() }
    val unchanged = published != null &&
      current.pendingEntries.map { it.clientEntryId } == published.pendingEntries.map { it.clientEntryId } &&
      current.pendingUndoIds == published.pendingUndoIds
    if (unchanged) return
    if (current.pendingEntries.isEmpty() && current.pendingUndoIds.isEmpty()) {
      transport.clearQueueFlushSnapshot()
    } else {
      transport.publishQueueFlushSnapshot(
        entries = current.pendingEntries,
        undoIds = current.pendingUndoIds,
        sentAtMillis = clockProvider(),
      )
    }
  }

  fun handleIncomingSafeToSpend(
    snapshot: WatchSafeToSpendSnapshot,
    fromBackgroundService: Boolean,
    triggerDrain: Boolean = true,
  ) {
    val updated = store.updateCachedSafeToSpend(snapshot)
    syncUiFromStore(updated)
    if (
      triggerDrain &&
      graceDrainJob?.isActive != true &&
      (updated.pendingEntries.isNotEmpty() || updated.pendingUndoIds.isNotEmpty())
    ) {
      scope.launch {
        drainNow(notifyInBackground = fromBackgroundService && !isInForeground)
      }
    }
  }

  fun handleIncomingAck(
    ack: WatchAckPayload,
    fromBackgroundService: Boolean,
  ) {
    val result = store.reconcileAck(ack)
    WatchSyncDiagnostics.info(
      "watch_ack_reconciled",
      "accepted=${result.acceptedCount} rejected=${result.rejectedCount} undone=${result.undoneAckCount} remaining=${result.updatedState.pendingEntries.size}",
    )
    val banner = when {
      result.rejectedCount > 0 -> "Blocked by $0.00 balance floor"
      else -> null
    }
    _uiState.update { current ->
      buildUiState(
        persisted = result.updatedState,
        previous = current.copy(
          isDraining = false,
          lastSyncDiagnostic = "ack: accepted=${result.acceptedCount} rejected=${result.rejectedCount} remaining=${result.updatedState.pendingEntries.size}",
        ),
        bannerOverride = banner ?: current.syncBannerMessage,
      )
    }

    if (result.updatedState.pendingEntries.isEmpty() && result.updatedState.pendingUndoIds.isEmpty()) {
      scope.launch {
        transport.clearQueueFlushSnapshot()
      }
    } else if (
      (result.acceptedCount > 0 || result.rejectedCount > 0 || result.undoneAckCount > 0) &&
      graceDrainJob?.isActive != true
    ) {
      // Partial reconciliation or newly queued entries while an ack was in flight: re-stage / flush remainder.
      scope.launch {
        drainNow(notifyInBackground = fromBackgroundService && !isInForeground)
      }
    }

    if ((fromBackgroundService || !isInForeground) && (result.acceptedCount > 0 || result.rejectedCount > 0)) {
      notifier.notifyBackgroundSyncOutcome(
        acceptedCount = result.acceptedCount,
        rejectedCount = result.rejectedCount,
      )
    }
  }

  suspend fun requestFreshSyncFromPhone(): Boolean {
    val peers = transport.resolvePhonePeers()
    val nodes = peers.targetNodeIds
    if (nodes.isEmpty()) {
      WatchSyncDiagnostics.info("watch_request_sync_skipped_offline")
      _uiState.update {
        it.copy(
          connectionState = peers.connectionState,
          lastSyncDiagnostic = "request_sync_offline",
        )
      }
      return false
    }
    var sent = false
    for (nodeId in nodes) {
      if (transport.sendMessage(nodeId, WatchSyncContract.PATH_REQUEST_SYNC, ByteArray(0))) {
        sent = true
      }
    }
    _uiState.update {
      it.copy(
        connectionState = peers.connectionState,
        lastSyncDiagnostic = if (sent) "request_sync_sent:${nodes.size}" else "request_sync_failed:${nodes.size}",
      )
    }
    return sent
  }

  private fun syncUiFromStore(
    persisted: WatchPersistedState,
    clearBanner: Boolean = false,
    bannerOverride: String? = null,
  ) {
    _uiState.update { current ->
      val resolvedBanner = when {
        bannerOverride != null -> bannerOverride
        clearBanner -> null
        else -> current.syncBannerMessage
      }
      buildUiState(
        persisted = persisted,
        previous = current,
        bannerOverride = resolvedBanner,
      )
    }
  }

  companion object {
    const val DEFAULT_UNDO_GRACE_MILLIS = 3_500L

    @Volatile
    private var instance: WearSyncClient? = null

    fun getInstance(context: Context): WearSyncClient {
      val existing = instance
      if (existing != null) return existing
      return synchronized(this) {
        instance ?: run {
          val appContext = context.applicationContext ?: context
          WearSyncClient(
            store = WatchQueueStore(storageDir = appContext.filesDir),
            transport = PlayServicesWearTransport(appContext),
            notifier = SystemWatchAlertNotifier(appContext),
          ).also { instance = it }
        }
      }
    }

    private fun buildUiState(
      persisted: WatchPersistedState,
      previous: WearUiState? = null,
      bannerOverride: String? = previous?.syncBannerMessage,
    ): WearUiState {
      val sts = persisted.cachedSts
      val resolvedFavorites = sts?.favorites?.takeIf { it.isNotEmpty() }
        ?: WatchStarterFavorites.defaults()
      return WearUiState(
        formattedAmount = sts?.formattedAmount,
        amountCents = sts?.amountCents,
        syncedAtMillis = sts?.syncedAtMillis?.takeIf { it > 0L },
        favorites = resolvedFavorites,
        pendingCount = persisted.pendingEntries.size,
        latestUndoableEntry = persisted.pendingEntries.lastOrNull(),
        isDraining = (previous?.isDraining == true) && persisted.pendingEntries.isNotEmpty(),
        syncBannerMessage = bannerOverride,
        permissionGateCompleted = persisted.permissionGateCompleted,
        theme = sts?.theme ?: WatchThemeSpec(),
        connectionState = previous?.connectionState ?: WearConnectionState.UNKNOWN,
        lastSyncDiagnostic = previous?.lastSyncDiagnostic,
      )
    }
  }
}
