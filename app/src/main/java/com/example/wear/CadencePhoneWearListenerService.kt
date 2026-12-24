package com.example.wear

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import com.google.android.gms.wearable.CapabilityInfo
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await

/**
 * Wear OS Data Layer listener service on the phone.
 * Routes `/cadence/entries` and `/cadence/undo_entry` to [WearSyncManager] and replies with
 * `/cadence/ack`, while keeping `/cadence/request_sync` and `/cadence/ping` mutation-free.
 */
class CadencePhoneWearListenerService : WearableListenerService() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

  override fun onMessageReceived(messageEvent: MessageEvent) {
    WearSyncDiagnostics.info(
      "phone_msg_received",
      "path=${messageEvent.path} node=${messageEvent.sourceNodeId} bytes=${messageEvent.data.size}",
    )
    handleMessageAsync(
      path = messageEvent.path,
      sourceNodeId = messageEvent.sourceNodeId,
      payload = messageEvent.data,
    )
  }

  override fun onDataChanged(dataEvents: DataEventBuffer) {
    val flushPayloads = mutableListOf<Triple<String, String, String>>()
    try {
      for (event in dataEvents) {
        if (event.type != DataEvent.TYPE_CHANGED) continue
        if (event.dataItem.uri.path == WearSyncManager.PATH_QUEUE_FLUSH) {
          val hostNodeId = event.dataItem.uri.host.orEmpty()
          val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap
          val undoJson = dataMap.getString(WearSyncManager.KEY_UNDO_IDS_JSON).orEmpty()
          val entriesJson = dataMap.getString(WearSyncManager.KEY_ENTRIES_JSON).orEmpty()
          flushPayloads.add(Triple(hostNodeId, undoJson, entriesJson))
        }
      }
    } finally {
      dataEvents.release()
    }

    for ((sourceNodeId, undoJson, entriesJson) in flushPayloads) {
      handleQueueFlushAsync(
        sourceNodeId = sourceNodeId,
        undoIdsJson = undoJson,
        entriesJson = entriesJson,
      )
    }
  }

  override fun onCapabilityChanged(capabilityInfo: CapabilityInfo) {
    val nodeIds = capabilityInfo.nodes.map { it.id }
    WearSyncDiagnostics.info(
      "phone_capability_changed",
      "cap=${capabilityInfo.name} nodes=${nodeIds.joinToString(",")}",
    )
    if (nodeIds.isNotEmpty()) {
      val appContext = applicationContext ?: this
      val runner = asyncRunnerOverride
      if (runner != null) {
        runner {
          runBlocking {
            WearSyncManager.pushSafeToSpend(appContext)
            WearSyncManager.sweepCachedWatchQueueFlushes(appContext)
          }
        }
      } else {
        serviceScope.launch {
          WearSyncManager.pushSafeToSpend(appContext)
          WearSyncManager.sweepCachedWatchQueueFlushes(appContext)
        }
      }
    }
  }

  override fun onDestroy() {
    serviceScope.cancel()
    super.onDestroy()
  }

  @VisibleForTesting
  internal fun handleMessageAsync(
    path: String,
    sourceNodeId: String,
    payload: ByteArray = ByteArray(0),
  ) {
    val runner = asyncRunnerOverride
    if (runner != null) {
      runner {
        runBlocking {
          handleMessage(
            path = path,
            sourceNodeId = sourceNodeId,
            payload = payload,
          )
        }
      }
      return
    }
    serviceScope.launch {
      handleMessage(
        path = path,
        sourceNodeId = sourceNodeId,
        payload = payload,
      )
    }
  }

  @VisibleForTesting
  internal fun handleQueueFlushAsync(
    sourceNodeId: String,
    undoIdsJson: String,
    entriesJson: String,
  ) {
    val runner = asyncRunnerOverride
    if (runner != null) {
      runner {
        runBlocking {
          handleQueueFlush(
            sourceNodeId = sourceNodeId,
            undoIdsJson = undoIdsJson,
            entriesJson = entriesJson,
          )
        }
      }
      return
    }
    serviceScope.launch {
      handleQueueFlush(
        sourceNodeId = sourceNodeId,
        undoIdsJson = undoIdsJson,
        entriesJson = entriesJson,
      )
    }
  }

  @VisibleForTesting
  internal suspend fun handleQueueFlush(
    sourceNodeId: String,
    undoIdsJson: String,
    entriesJson: String,
  ) {
    val appContext = applicationContext ?: this
    WearSyncDiagnostics.info(
      "phone_queue_flush_received",
      "node=$sourceNodeId undoLen=${undoIdsJson.length} entriesLen=${entriesJson.length}",
    )
    val ack = WearSyncManager.processQueueFlushPayload(
      context = appContext,
      undoIdsJson = undoIdsJson,
      entriesJson = entriesJson,
    )
    if (
      sourceNodeId.isNotBlank() &&
      (ack.acceptedIds.isNotEmpty() || ack.rejectedIds.isNotEmpty() || ack.undoneIds.isNotEmpty())
    ) {
      val ackBytes = WearSyncCodec.encodeAckJson(ack).toByteArray(Charsets.UTF_8)
      sendMessageToWatch(
        context = appContext,
        sourceNodeId = sourceNodeId,
        path = WearSyncManager.PATH_ACK,
        payload = ackBytes,
      )
    }
  }

  @VisibleForTesting
  internal suspend fun handleMessage(
    path: String,
    sourceNodeId: String,
    payload: ByteArray = ByteArray(0),
  ) {
    val appContext = applicationContext ?: this
    when (path) {
      WearSyncManager.PATH_REQUEST_SYNC -> {
        WearSyncManager.pushSafeToSpend(appContext)
        WearSyncManager.sweepCachedWatchQueueFlushes(appContext)
      }

      WearSyncManager.PATH_PING -> {
        val timestampBytes = clockProvider().toString().toByteArray(Charsets.UTF_8)
        sendMessageToWatch(
          context = appContext,
          sourceNodeId = sourceNodeId,
          path = WearSyncManager.PATH_PONG,
          payload = timestampBytes,
        )
        showPingConfirmation(appContext)
      }

      WearSyncManager.PATH_ENTRIES -> {
        val entries = WearSyncCodec.decodeEntriesBatch(payload)
        if (entries.isEmpty() && payload.isNotEmpty()) {
          WearSyncDiagnostics.warn(
            "phone_entries_decode_empty",
            "node=$sourceNodeId payloadBytes=${payload.size}",
          )
        }
        val ack = WearSyncManager.processEntriesBatch(
          context = appContext,
          entries = entries,
        )
        val ackBytes = WearSyncCodec.encodeAckJson(ack).toByteArray(Charsets.UTF_8)
        sendMessageToWatch(
          context = appContext,
          sourceNodeId = sourceNodeId,
          path = WearSyncManager.PATH_ACK,
          payload = ackBytes,
        )
      }

      WearSyncManager.PATH_UNDO_ENTRY -> {
        val request = WearSyncCodec.decodeUndoRequest(payload)
        if (request == null) {
          WearSyncDiagnostics.warn(
            "phone_undo_decode_null",
            "node=$sourceNodeId payloadBytes=${payload.size}",
          )
          return
        }
        val ack = WearSyncManager.processUndoEntry(
          context = appContext,
          clientEntryId = request.clientEntryId,
        )
        val ackBytes = WearSyncCodec.encodeAckJson(ack).toByteArray(Charsets.UTF_8)
        sendMessageToWatch(
          context = appContext,
          sourceNodeId = sourceNodeId,
          path = WearSyncManager.PATH_ACK,
          payload = ackBytes,
        )
      }

      else -> {
        WearSyncDiagnostics.warn("phone_unknown_message_path", "path=$path node=$sourceNodeId")
      }
    }
  }

  private suspend fun sendMessageToWatch(
    context: Context,
    sourceNodeId: String,
    path: String,
    payload: ByteArray,
  ) {
    val override = messageSenderOverride
    if (override != null) {
      runCatching { override(sourceNodeId, path, payload) }
        .onFailure { WearSyncDiagnostics.error("phone_send_override_failed", "path=$path", it) }
      return
    }
    runCatching {
      Wearable.getMessageClient(context)
        .sendMessage(sourceNodeId, path, payload)
        .await()
      WearSyncDiagnostics.info(
        "phone_msg_sent",
        "node=$sourceNodeId path=$path bytes=${payload.size}",
      )
    }.onFailure {
      WearSyncDiagnostics.error(
        "phone_msg_send_failed",
        "node=$sourceNodeId path=$path bytes=${payload.size}",
        it,
      )
    }
  }

  private fun showPingConfirmation(context: Context) {
    val override = pingConfirmationOverride
    if (override != null) {
      runCatching { override(PING_TOAST_MESSAGE) }
      return
    }
    runCatching {
      mainHandler.post {
        Toast.makeText(context, PING_TOAST_MESSAGE, Toast.LENGTH_SHORT).show()
      }
    }
  }

  companion object {
    internal const val PING_TOAST_MESSAGE = "Cadence Watch pinged!"

    @VisibleForTesting
    @Volatile
    internal var asyncRunnerOverride: (((() -> Unit) -> Unit))? = null

    @VisibleForTesting
    @Volatile
    internal var messageSenderOverride: (suspend (String, String, ByteArray) -> Unit)? = null

    @VisibleForTesting
    @Volatile
    internal var pingConfirmationOverride: ((String) -> Unit)? = null

    @VisibleForTesting
    @Volatile
    internal var clockProvider: () -> Long = { System.currentTimeMillis() }
  }
}
