package com.example.wear

import android.util.Log
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

object WearSyncDiagnostics {
  const val TAG = "CadenceWearSync"

  fun info(event: String, detail: String = "") {
    val msg = if (detail.isBlank()) event else "$event | $detail"
    runCatching { Log.i(TAG, msg) }
  }

  fun warn(event: String, detail: String = "", error: Throwable? = null) {
    val msg = if (detail.isBlank()) event else "$event | $detail"
    runCatching {
      if (error != null) Log.w(TAG, msg, error) else Log.w(TAG, msg)
    }
  }

  fun error(event: String, detail: String = "", error: Throwable? = null) {
    val msg = if (detail.isBlank()) event else "$event | $detail"
    runCatching {
      if (error != null) Log.e(TAG, msg, error) else Log.e(TAG, msg)
    }
  }
}

enum class WatchEntryDirection {
  EXPENSE,
  INCOME,
}

/**
 * Wire-stable. Constant names are persisted and synced. Do not rename.
 * User-facing account copy is Simplii for NEEDS and Tangerine for WANTS.
 */
enum class WatchEntryBucket {
  NEEDS,
  WANTS,
}

data class IncomingWatchEntry(
  val clientEntryId: String,
  val direction: WatchEntryDirection,
  val bucket: WatchEntryBucket,
  val amountCents: Long,
  val label: String,
  val createdAtMillis: Long,
  val favoriteId: String? = null,
)

data class WearSyncedFavorite(
  val id: String,
  val label: String,
  val direction: WatchEntryDirection,
  val bucket: WatchEntryBucket,
  val amountCents: Long,
)

data class WearAckPayload(
  val acceptedIds: List<String>,
  val rejectedIds: List<String> = emptyList(),
  val undoneIds: List<String> = emptyList(),
  val syncedAtMillis: Long,
)

data class WearUndoRequest(
  val clientEntryId: String,
  val requestedAtMillis: Long,
)

object WearSyncCodec {
  const val SCHEMA_VERSION = 4

  fun encodeEntriesBatch(
    entries: List<IncomingWatchEntry>,
    sentAtMillis: Long,
  ): String = JSONObject().apply {
    put("schemaVersion", SCHEMA_VERSION)
    put("sentAtMillis", sentAtMillis)
    put(
      "entries",
      JSONArray().apply {
        entries.forEach { entry ->
          put(
            JSONObject().apply {
              put("clientEntryId", entry.clientEntryId)
              put("direction", entry.direction.name)
              put("bucket", entry.bucket.name)
              put("amountCents", entry.amountCents)
              put("label", entry.label)
              put("createdAtMillis", entry.createdAtMillis)
              if (!entry.favoriteId.isNullOrBlank()) {
                put("favoriteId", entry.favoriteId)
              } else {
                put("favoriteId", JSONObject.NULL)
              }
            },
          )
        }
      },
    )
  }.toString()

  fun decodeEntriesBatch(bytes: ByteArray): List<IncomingWatchEntry> {
    if (bytes.isEmpty()) return emptyList()
    val raw = runCatching { bytes.toString(Charsets.UTF_8).trim() }
      .onFailure { WearSyncDiagnostics.warn("decode_entries_utf8_failed", error = it) }
      .getOrDefault("")
    if (raw.isEmpty()) return emptyList()
    return decodeEntriesBatchJson(raw)
  }

  fun decodeEntriesBatchJson(raw: String): List<IncomingWatchEntry> {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return emptyList()

    return runCatching {
      val array = if (trimmed.startsWith("[")) {
        JSONArray(trimmed)
      } else {
        JSONObject(trimmed).optJSONArray("entries") ?: JSONArray()
      }
      val result = mutableListOf<IncomingWatchEntry>()
      for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val clientEntryId = obj.optString("clientEntryId", "").trim()
        if (clientEntryId.isEmpty()) continue
        val direction = runCatching {
          WatchEntryDirection.valueOf(obj.optString("direction", "EXPENSE").trim())
        }.getOrDefault(WatchEntryDirection.EXPENSE)
        val bucket = runCatching {
          WatchEntryBucket.valueOf(obj.optString("bucket", WatchEntryBucket.WANTS.name).trim())
        }.getOrDefault(WatchEntryBucket.WANTS)
        val amountCents = obj.optLong("amountCents", 0L)
        val label = obj.optString("label", "").trim().ifEmpty {
          if (direction == WatchEntryDirection.INCOME) "Watch Income" else "Watch Expense"
        }
        val createdAtMillis = obj.optLong("createdAtMillis", 0L)
        val favoriteId = if (obj.isNull("favoriteId")) {
          null
        } else {
          obj.optString("favoriteId", "").trim().takeIf { it.isNotEmpty() }
        }
        result.add(
          IncomingWatchEntry(
            clientEntryId = clientEntryId,
            direction = direction,
            bucket = bucket,
            amountCents = amountCents,
            label = label,
            createdAtMillis = createdAtMillis,
            favoriteId = favoriteId,
          ),
        )
      }
      result
    }.onFailure {
      WearSyncDiagnostics.warn("decode_entries_json_failed", "len=${trimmed.length}", it)
    }.getOrDefault(emptyList())
  }

  fun encodeUndoRequest(
    clientEntryId: String,
    requestedAtMillis: Long,
  ): String = JSONObject().apply {
    put("schemaVersion", SCHEMA_VERSION)
    put("clientEntryId", clientEntryId)
    put("requestedAtMillis", requestedAtMillis)
  }.toString()

  fun decodeUndoRequest(bytes: ByteArray): WearUndoRequest? {
    if (bytes.isEmpty()) return null
    val raw = runCatching { bytes.toString(Charsets.UTF_8).trim() }
      .onFailure { WearSyncDiagnostics.warn("decode_undo_utf8_failed", error = it) }
      .getOrDefault("")
    return decodeUndoRequestJson(raw)
  }

  fun decodeUndoRequestJson(raw: String): WearUndoRequest? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    return runCatching {
      if (trimmed.startsWith("{")) {
        val obj = JSONObject(trimmed)
        val id = obj.optString("clientEntryId", "").trim()
        if (id.isEmpty()) null else WearUndoRequest(id, obj.optLong("requestedAtMillis", 0L))
      } else {
        WearUndoRequest(trimmed, 0L)
      }
    }.onFailure {
      WearSyncDiagnostics.warn("decode_undo_json_failed", "len=${trimmed.length}", it)
    }.getOrNull()
  }

  fun encodeAckJson(ack: WearAckPayload): String = JSONObject().apply {
    put("schemaVersion", SCHEMA_VERSION)
    put("acceptedIds", JSONArray().apply { ack.acceptedIds.forEach { put(it) } })
    put("rejectedIds", JSONArray().apply { ack.rejectedIds.forEach { put(it) } })
    put("undoneIds", JSONArray().apply { ack.undoneIds.forEach { put(it) } })
    put("syncedAtMillis", ack.syncedAtMillis)
  }.toString()

  fun decodeAckJson(raw: String): WearAckPayload? {
    if (raw.isBlank()) return null
    return runCatching {
      val obj = JSONObject(raw)
      WearAckPayload(
        acceptedIds = readStringList(obj.optJSONArray("acceptedIds")),
        rejectedIds = readStringList(obj.optJSONArray("rejectedIds")),
        undoneIds = readStringList(obj.optJSONArray("undoneIds")),
        syncedAtMillis = obj.optLong("syncedAtMillis", 0L),
      )
    }.getOrNull()
  }

  fun encodeFavoritesJson(favorites: List<WearSyncedFavorite>): String = JSONArray().apply {
    favorites.forEach { fav ->
      put(
        JSONObject().apply {
          put("id", fav.id)
          put("label", fav.label)
          put("direction", fav.direction.name)
          put("bucket", fav.bucket.name)
          put("amountCents", fav.amountCents)
        },
      )
    }
  }.toString()

  fun decodeFavoritesJson(raw: String): List<WearSyncedFavorite> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
      val array = JSONArray(raw)
      val list = mutableListOf<WearSyncedFavorite>()
      for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val id = obj.optString("id", "").trim()
        val label = obj.optString("label", "").trim()
        val amountCents = obj.optLong("amountCents", 0L)
        if (id.isEmpty() || label.isEmpty() || amountCents <= 0L) continue
        val direction = runCatching {
          WatchEntryDirection.valueOf(obj.optString("direction", "EXPENSE"))
        }.getOrDefault(WatchEntryDirection.EXPENSE)
        val bucket = runCatching {
          WatchEntryBucket.valueOf(obj.optString("bucket", WatchEntryBucket.WANTS.name))
        }.getOrDefault(WatchEntryBucket.WANTS)
        list.add(
          WearSyncedFavorite(
            id = id,
            label = label,
            direction = direction,
            bucket = bucket,
            amountCents = amountCents,
          ),
        )
      }
      list
    }.getOrDefault(emptyList())
  }

  fun decodeUndoIdsBatchJson(raw: String): List<String> {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return emptyList()
    return runCatching {
      if (trimmed.startsWith("[")) {
        readStringList(JSONArray(trimmed))
      } else if (trimmed.startsWith("{")) {
        val obj = JSONObject(trimmed)
        val fromArray = readStringList(obj.optJSONArray("undoIds"))
        if (fromArray.isNotEmpty()) {
          fromArray
        } else {
          obj.optString("clientEntryId", "").trim().takeIf { it.isNotEmpty() }?.let(::listOf).orEmpty()
        }
      } else {
        listOf(trimmed)
      }
    }.onFailure {
      WearSyncDiagnostics.warn("decode_undo_batch_failed", "len=${trimmed.length}", it)
    }.getOrDefault(emptyList())
  }

  private fun readStringList(array: JSONArray?): List<String> {
    if (array == null) return emptyList()
    val items = mutableListOf<String>()
    for (i in 0 until array.length()) {
      val v = array.optString(i, "").trim()
      if (v.isNotEmpty()) items.add(v)
    }
    return items
  }
}

/**
 * Atomic sidecar store (`cadence_wear_sync_ledger.json`) persisting bounded `appliedIds` and
 * `undoneIds` tombstones (up to [MAX_LEDGER_IDS] each) so idempotent deduplication and pre-arrival
 * undo cancellation survive process restarts without altering `cadence_budget.json`.
 */
class WearSyncLedgerStore(
  private val storageDir: File,
  private val fileName: String = FILE_NAME,
) {

  data class LedgerState(
    val appliedIds: LinkedHashSet<String> = linkedSetOf(),
    val undoneIds: LinkedHashSet<String> = linkedSetOf(),
  ) {
    fun recordApplied(id: String) {
      if (id.isBlank() || id in undoneIds) return
      appliedIds.remove(id)
      appliedIds.add(id)
      trimInPlace(appliedIds)
    }

    fun recordUndone(id: String) {
      if (id.isBlank()) return
      appliedIds.remove(id)
      undoneIds.remove(id)
      undoneIds.add(id)
      trimInPlace(undoneIds)
    }

    private fun trimInPlace(set: LinkedHashSet<String>) {
      while (set.size > MAX_LEDGER_IDS) {
        val oldest = set.iterator().next()
        set.remove(oldest)
      }
    }
  }

  private val ioLock = Any()

  private val ledgerFile: File
    get() = File(storageDir, fileName)

  private val tempFile: File
    get() = File(storageDir, "$fileName.tmp")

  fun loadSync(): LedgerState = synchronized(ioLock) {
    if (!ledgerFile.exists()) return@synchronized LedgerState()
    runCatching {
      val root = JSONObject(ledgerFile.readText(Charsets.UTF_8))
      val applied = linkedSetOf<String>()
      val appliedArr = root.optJSONArray("appliedIds") ?: JSONArray()
      for (i in 0 until appliedArr.length()) {
        val id = appliedArr.optString(i, "").trim()
        if (id.isNotEmpty()) applied.add(id)
      }
      val undone = linkedSetOf<String>()
      val undoneArr = root.optJSONArray("undoneIds") ?: JSONArray()
      for (i in 0 until undoneArr.length()) {
        val id = undoneArr.optString(i, "").trim()
        if (id.isNotEmpty()) undone.add(id)
      }
      LedgerState(appliedIds = applied, undoneIds = undone).also {
        while (it.appliedIds.size > MAX_LEDGER_IDS) {
          it.appliedIds.remove(it.appliedIds.iterator().next())
        }
        while (it.undoneIds.size > MAX_LEDGER_IDS) {
          it.undoneIds.remove(it.undoneIds.iterator().next())
        }
      }
    }.onFailure {
      WearSyncDiagnostics.error("ledger_load_failed", "file=${ledgerFile.name}", it)
    }.getOrDefault(LedgerState())
  }

  fun saveSync(state: LedgerState) = synchronized(ioLock) {
    if (!storageDir.exists()) {
      storageDir.mkdirs()
    }
    val json = JSONObject().apply {
      put("schemaVersion", WearSyncCodec.SCHEMA_VERSION)
      put("appliedIds", JSONArray().apply { state.appliedIds.forEach { put(it) } })
      put("undoneIds", JSONArray().apply { state.undoneIds.forEach { put(it) } })
    }.toString(2)

    tempFile.writeText(json, Charsets.UTF_8)
    if (ledgerFile.exists()) {
      ledgerFile.delete()
    }
    if (!tempFile.renameTo(ledgerFile)) {
      ledgerFile.writeText(json, Charsets.UTF_8)
      tempFile.delete()
    }
  }

  companion object {
    const val FILE_NAME = "cadence_wear_sync_ledger.json"
    const val MAX_LEDGER_IDS = 500
  }
}
