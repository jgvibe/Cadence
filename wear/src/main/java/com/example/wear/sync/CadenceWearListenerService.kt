package com.example.wear.sync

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
 * reconciliation, capability-driven reconnect queue draining, and ping/pong diagnostics alive
 * even when [com.example.wear.MainActivity] is not in the foreground.
 */
class CadenceWearListenerService : WearableListenerService() {

  override fun onDataChanged(dataEvents: DataEventBuffer) {
    val client = WearSyncClient.getInstance(applicationContext ?: this)
    try {
      for (event in dataEvents) {
        if (event.type != DataEvent.TYPE_CHANGED) continue
        when (event.dataItem.uri.path) {
          WatchSyncContract.PATH_STS -> {
            val snapshot = PlayServicesWearTransport.parseSafeToSpendItem(event.dataItem)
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
              WatchSyncDiagnostics.warn("watch_bg_sts_parse_null", "uri=${event.dataItem.uri}")
            }
          }

          WatchSyncContract.PATH_ACK -> {
            val ack = PlayServicesWearTransport.parseAckDataItem(event.dataItem)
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
              WatchSyncDiagnostics.warn("watch_bg_ack_parse_null", "uri=${event.dataItem.uri}")
            }
          }
        }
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
    when (messageEvent.path) {
      WatchSyncContract.PATH_ACK -> {
        val ack = WatchWireCodec.decodeAckBytes(messageEvent.data)
        if (ack != null) {
          client.handleIncomingAck(
            ack = ack,
            fromBackgroundService = true,
          )
        } else {
          WatchSyncDiagnostics.warn(
            "watch_bg_ack_msg_decode_null",
            "node=${messageEvent.sourceNodeId} bytes=${messageEvent.data.size}",
          )
        }
      }

      WatchSyncContract.PATH_PONG -> {
        val echoed = runCatching { messageEvent.data.toString(Charsets.UTF_8) }.getOrDefault("")
        WatchSyncDiagnostics.info(
          "watch_bg_pong_received",
          "node=${messageEvent.sourceNodeId} ts=$echoed",
        )
        client.onReconnectDetected()
      }
    }
  }

  override fun onCapabilityChanged(capabilityInfo: CapabilityInfo) {
    val nodeIds = capabilityInfo.nodes.map { it.id }
    WatchSyncDiagnostics.info(
      "watch_bg_capability_changed",
      "cap=${capabilityInfo.name} nodes=${nodeIds.joinToString(",")}",
    )
    val client = WearSyncClient.getInstance(applicationContext ?: this)
    client.onCapabilityNodesChanged(capabilityInfo.name, nodeIds)
  }
}
