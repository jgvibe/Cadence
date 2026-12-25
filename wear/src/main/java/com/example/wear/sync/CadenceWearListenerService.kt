package com.example.wear.sync

import com.example.wear.data.WatchAckPayload
import com.example.wear.data.WatchSafeToSpendSnapshot
import com.example.wear.data.WatchSyncContract
import com.example.wear.data.WatchSyncDiagnostics
import com.example.wear.data.WatchWireCodec
import com.google.android.gms.wearable.CapabilityInfo
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService

/**
 * Background Wear OS Data Layer listener keeping `/cadence/sts` caching, `/cadence/ack`
 * reconciliation, capability-driven reconnect queue draining, and pong diagnostics alive
 * even when [com.example.wear.MainActivity] is not in the foreground.
 */
class CadenceWearListenerService : WearableListenerService() {

  override fun onDataChanged(dataEvents: DataEventBuffer) {
    val client = WearSyncClient.getInstance(applicationContext ?: this)
    try {
      for (event in dataEvents) {
        if (event.type != DataEvent.TYPE_CHANGED) continue
        val path = event.dataItem.uri.path
        val sts = if (path == WatchSyncContract.PATH_STS) {
          PlayServicesWearTransport.parseSafeToSpendItem(event.dataItem)
        } else {
          null
        }
        val ack = if (path == WatchSyncContract.PATH_ACK) {
          PlayServicesWearTransport.parseAckDataItem(event.dataItem)
        } else {
          null
        }
        CadenceWearPathDispatch.handleDataPath(
          path = path,
          snapshot = sts,
          ack = ack,
          client = client,
        )
      }
    } finally {
      dataEvents.release()
    }
  }

  override fun onMessageReceived(messageEvent: MessageEvent) {
    val client = WearSyncClient.getInstance(applicationContext ?: this)
    WatchSyncDiagnostics.info(
      "watch_bg_msg_received",
      "path=${messageEvent.path} node=${messageEvent.sourceNodeId} bytes=${messageEvent.data.size}",
    )
    CadenceWearPathDispatch.handleMessage(
      path = messageEvent.path,
      data = messageEvent.data,
      sourceNodeId = messageEvent.sourceNodeId,
      client = client,
    )
  }

  override fun onCapabilityChanged(capabilityInfo: CapabilityInfo) {
    val nodeIds = capabilityInfo.nodes.map { it.id }
    WatchSyncDiagnostics.info(
      "watch_bg_capability_changed",
      "cap=${capabilityInfo.name} nodes=${nodeIds.joinToString(",")}",
    )
    val client = WearSyncClient.getInstance(applicationContext ?: this)
    CadenceWearPathDispatch.handleCapability(
      capabilityName = capabilityInfo.name,
      nodeIds = nodeIds,
      client = client,
    )
  }
}

internal object CadenceWearPathDispatch {
  fun handleDataPath(
    path: String?,
    snapshot: WatchSafeToSpendSnapshot?,
    ack: WatchAckPayload?,
    client: WearSyncClient,
  ) {
    when (path) {
      WatchSyncContract.PATH_STS -> {
        if (snapshot != null) {
          WatchSyncDiagnostics.info(
            "watch_bg_sts_received",
            "formatted=${snapshot.formattedAmount} at=${snapshot.syncedAtMillis}",
          )
          client.handleIncomingSafeToSpend(
            snapshot = snapshot,
            fromBackgroundService = true,
          )
        } else {
          WatchSyncDiagnostics.warn("watch_bg_sts_parse_null", "path=$path")
        }
      }

      WatchSyncContract.PATH_ACK -> {
        if (ack != null) {
          WatchSyncDiagnostics.info(
            "watch_bg_ack_dataitem_received",
            "accepted=${ack.acceptedIds.size} rejected=${ack.rejectedIds.size} undone=${ack.undoneIds.size}",
          )
          client.handleIncomingAck(
            ack = ack,
            fromBackgroundService = true,
          )
        } else {
          WatchSyncDiagnostics.warn("watch_bg_ack_parse_null", "path=$path")
        }
      }
    }
  }

  fun handleMessage(
    path: String,
    data: ByteArray,
    sourceNodeId: String,
    client: WearSyncClient,
  ) {
    when (path) {
      WatchSyncContract.PATH_ACK -> {
        val ack = WatchWireCodec.decodeAckBytes(data)
        if (ack != null) {
          client.handleIncomingAck(
            ack = ack,
            fromBackgroundService = true,
          )
        } else {
          WatchSyncDiagnostics.warn(
            "watch_bg_ack_msg_decode_null",
            "node=$sourceNodeId bytes=${data.size}",
          )
        }
      }

      WatchSyncContract.PATH_PONG -> {
        val echoed = runCatching { data.toString(Charsets.UTF_8) }.getOrDefault("")
        WatchSyncDiagnostics.info(
          "watch_bg_pong_received",
          "node=$sourceNodeId ts=$echoed",
        )
        client.onReconnectDetected()
      }
    }
  }

  fun handleCapability(
    capabilityName: String,
    nodeIds: List<String>,
    client: WearSyncClient,
  ) {
    client.onCapabilityNodesChanged(capabilityName, nodeIds)
  }
}
