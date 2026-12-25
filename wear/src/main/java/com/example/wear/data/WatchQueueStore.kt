package com.example.wear.data

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.json.JSONArray
import org.json.JSONObject

data class WatchPersistedState(
  val pendingEntries: List<PendingWatchEntry> = emptyList(),
  val sentAttemptIds: Set<String> = emptySet(),
  val pendingUndoIds: Set<String> = emptySet(),
  val cachedSts: WatchSafeToSpendSnapshot? = null,
  val permissionGateCompleted: Boolean = false,
)

sealed interface UndoQueueResult {
  data class NothingToUndo(val state: WatchPersistedState) : UndoQueueResult
  data class Undone(
    val removedEntry: PendingWatchEntry,
    val requiresRemoteUndo: Boolean,
    val updatedState: WatchPersistedState,
  ) : UndoQueueResult
}

data class ReconcileAckResult(
  val updatedState: WatchPersistedState,
  val acceptedCount: Int,
  val rejectedCount: Int,
  val undoneAckCount: Int,
)

/**
 * Atomic JSON store (`cadence_watch_state.json`) persisting the offline wrist queue, in-flight
 * transmission markers, pending remote undo tombstones, cached Safe to Spend snapshot, and
 * one-shot permission gate flag.
 */
class WatchQueueStore(
  private val storageDir: File,
  private val fileName: String = FILE_NAME,
) {

  private val ioLock = Any()

  private val stateFile: File
    get() = File(storageDir, fileName)

  private val tempFile: File
    get() = File(storageDir, "$fileName.tmp")

  fun loadSync(): WatchPersistedState = synchronized(ioLock) {
    loadInternal()
  }

  fun enqueue(entry: PendingWatchEntry): WatchPersistedState = synchronized(ioLock) {
    val current = loadInternal()
    val id = entry.clientEntryId.trim()
    if (id.isEmpty() || entry.amountCents <= 0L) return@synchronized current
    if (current.pendingEntries.any { it.clientEntryId == id } || id in current.pendingUndoIds) {
      return@synchronized current
    }
    val updated = current.copy(
      pendingEntries = current.pendingEntries + entry.copy(
        clientEntryId = id,
        label = entry.label.trim().ifEmpty {
          if (entry.direction == WatchEntryDirection.INCOME) "Income" else "Expense"
        },
      ),
    )
    saveInternal(updated)
    updated
  }

  fun markEntriesSent(ids: Collection<String>): WatchPersistedState = synchronized(ioLock) {
    val current = loadInternal()
    val activePendingIds = current.pendingEntries.map { it.clientEntryId }.toSet()
    val validSent = ids.map { it.trim() }.filter { it in activePendingIds }.toSet()
    if (validSent.isEmpty()) return@synchronized current
    val updated = current.copy(
      sentAttemptIds = (current.sentAttemptIds intersect activePendingIds) + validSent,
    )
    saveInternal(updated)
    updated
  }

  fun undoLatestUnreconciled(): UndoQueueResult = synchronized(ioLock) {
    val current = loadInternal()
    val latest = current.pendingEntries.lastOrNull()
      ?: return@synchronized UndoQueueResult.NothingToUndo(current)

    val requiresRemoteUndo = latest.clientEntryId in current.sentAttemptIds
    val remainingEntries = current.pendingEntries.dropLast(1)
    val remainingIds = remainingEntries.map { it.clientEntryId }.toSet()
    val nextUndoIds = if (requiresRemoteUndo) {
      trimOrderedSet(current.pendingUndoIds + latest.clientEntryId, MAX_PENDING_UNDOS)
    } else {
      current.pendingUndoIds
    }

    val updated = current.copy(
      pendingEntries = remainingEntries,
      sentAttemptIds = current.sentAttemptIds intersect remainingIds,
      pendingUndoIds = nextUndoIds,
    )
    saveInternal(updated)
    UndoQueueResult.Undone(
      removedEntry = latest,
      requiresRemoteUndo = requiresRemoteUndo,
      updatedState = updated,
    )
  }

  fun reconcileAck(ack: WatchAckPayload): ReconcileAckResult = synchronized(ioLock) {
    val current = loadInternal()
    val acceptedSet = ack.acceptedIds.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    val rejectedSet = ack.rejectedIds.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    val undoneSet = ack.undoneIds.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    val allReconciled = acceptedSet + rejectedSet + undoneSet

    if (allReconciled.isEmpty()) {
      return@synchronized ReconcileAckResult(
        updatedState = current,
        acceptedCount = 0,
        rejectedCount = 0,
        undoneAckCount = 0,
      )
    }

    val pendingIdsBefore = current.pendingEntries.map { it.clientEntryId }.toSet()
    val acceptedPendingCount = pendingIdsBefore.count { it in acceptedSet && it !in undoneSet }
    val rejectedPendingCount = pendingIdsBefore.count { it in rejectedSet }
    val undoneAckCount = current.pendingUndoIds.count { it in allReconciled }

    val remainingEntries = current.pendingEntries.filterNot { it.clientEntryId in allReconciled }
    val remainingIds = remainingEntries.map { it.clientEntryId }.toSet()
    val remainingUndos = current.pendingUndoIds - allReconciled

    val updated = current.copy(
      pendingEntries = remainingEntries,
      sentAttemptIds = current.sentAttemptIds intersect remainingIds,
      pendingUndoIds = remainingUndos,
    )
    saveInternal(updated)
    ReconcileAckResult(
      updatedState = updated,
      acceptedCount = acceptedPendingCount,
      rejectedCount = rejectedPendingCount,
      undoneAckCount = undoneAckCount,
    )
  }

  fun updateCachedSafeToSpend(snapshot: WatchSafeToSpendSnapshot): WatchPersistedState = synchronized(ioLock) {
    val current = loadInternal()
    val prev = current.cachedSts
    if (prev != null && snapshot.syncedAtMillis < prev.syncedAtMillis) {
      return@synchronized current
    }
    val updated = current.copy(cachedSts = snapshot)
    saveInternal(updated)
    updated
  }

  fun markPermissionGateCompleted(): WatchPersistedState = synchronized(ioLock) {
    val current = loadInternal()
    if (current.permissionGateCompleted) return@synchronized current
    val updated = current.copy(permissionGateCompleted = true)
    saveInternal(updated)
    updated
  }

  private fun trimOrderedSet(set: Set<String>, max: Int): Set<String> {
    if (set.size <= max) return set
    return set.toList().takeLast(max).toCollection(linkedSetOf())
  }

  private fun loadInternal(): WatchPersistedState {
    if (!stateFile.exists()) return WatchPersistedState()
    return runCatching {
      val root = JSONObject(stateFile.readText(Charsets.UTF_8))
      val entries = mutableListOf<PendingWatchEntry>()
      val seenIds = mutableSetOf<String>()
      val entriesArr = root.optJSONArray("pendingEntries") ?: JSONArray()
      for (i in 0 until entriesArr.length()) {
        val obj = entriesArr.optJSONObject(i) ?: continue
        val id = obj.optString("clientEntryId", "").trim()
        val amountCents = obj.optLong("amountCents", 0L)
        if (id.isEmpty() || amountCents <= 0L || !seenIds.add(id)) continue
        val direction = runCatching {
          WatchEntryDirection.valueOf(obj.optString("direction", "EXPENSE"))
        }.getOrDefault(WatchEntryDirection.EXPENSE)
        val bucket = runCatching {
          WatchEntryBucket.valueOf(obj.optString("bucket", WatchEntryBucket.WANTS.name))
        }.getOrDefault(WatchEntryBucket.WANTS)
        val label = obj.optString("label", "").trim().ifEmpty { "Quick Entry" }
        val createdAtMillis = obj.optLong("createdAtMillis", 0L)
        val favoriteId = if (obj.isNull("favoriteId")) {
          null
        } else {
          obj.optString("favoriteId", "").trim().takeIf { it.isNotEmpty() }
        }
        entries.add(
          PendingWatchEntry(
            clientEntryId = id,
            direction = direction,
            bucket = bucket,
            amountCents = amountCents,
            label = label,
            createdAtMillis = createdAtMillis,
            favoriteId = favoriteId,
          ),
        )
      }

      val sentIds = readStringSet(root.optJSONArray("sentAttemptIds")) intersect seenIds
      val undoIds = readStringSet(root.optJSONArray("pendingUndoIds")) - seenIds

      val cachedSts = root.optJSONObject("cachedSts")?.let { stsObj ->
        val formatted = stsObj.optString("formattedAmount", "").trim()
        if (formatted.isEmpty()) {
          null
        } else {
          val themeMode = runCatching {
            WatchThemeMode.valueOf(stsObj.optString("themeMode", WatchThemeMode.OLED_BLACK.name))
          }.getOrDefault(WatchThemeMode.OLED_BLACK)
          val accentPreset = WatchAccentPreset.parse(
            stsObj.optString("accentPreset", WatchAccentPreset.EMERALD.name),
          )
          val theme = WatchThemeSpec(
            themeMode = themeMode,
            accentPreset = accentPreset,
            dynamicPrimaryArgb = if (stsObj.has("dynamicPrimaryArgb") && !stsObj.isNull("dynamicPrimaryArgb")) {
              stsObj.optInt("dynamicPrimaryArgb")
            } else {
              null
            },
            dynamicOnPrimaryArgb = if (stsObj.has("dynamicOnPrimaryArgb") && !stsObj.isNull("dynamicOnPrimaryArgb")) {
              stsObj.optInt("dynamicOnPrimaryArgb")
            } else {
              null
            },
            dynamicContainerArgb = if (stsObj.has("dynamicContainerArgb") && !stsObj.isNull("dynamicContainerArgb")) {
              stsObj.optInt("dynamicContainerArgb")
            } else {
              null
            },
            dynamicOnContainerArgb = if (stsObj.has("dynamicOnContainerArgb") && !stsObj.isNull("dynamicOnContainerArgb")) {
              stsObj.optInt("dynamicOnContainerArgb")
            } else {
              null
            },
          )
          WatchSafeToSpendSnapshot(
            formattedAmount = formatted,
            amountCents = stsObj.optLong("amountCents", 0L),
            syncedAtMillis = stsObj.optLong("syncedAtMillis", 0L),
            isConfigured = stsObj.optBoolean("isConfigured", true),
            favorites = WatchWireCodec.decodeFavoritesJson(stsObj.optString("favoritesJson", "[]")),
            theme = theme,
          )
        }
      }

      WatchPersistedState(
        pendingEntries = entries,
        sentAttemptIds = sentIds,
        pendingUndoIds = undoIds,
        cachedSts = cachedSts,
        permissionGateCompleted = root.optBoolean("permissionGateCompleted", false),
      )
    }.onFailure {
      preserveCorruptStateFile()
      WatchSyncDiagnostics.error("watch_queue_load_failed", "file=${stateFile.name}", it)
    }.getOrDefault(WatchPersistedState())
  }

  /**
   * Moves an unreadable [stateFile] aside so a later [saveInternal] cannot replace the
   * payload with empty defaults. The live path is then free for a fresh write.
   */
  private fun preserveCorruptStateFile() {
    if (!stateFile.exists()) return
    val preserved = File(storageDir, "$fileName.corrupt")
    val target = if (preserved.exists()) {
      File(storageDir, "$fileName.corrupt.${System.currentTimeMillis()}")
    } else {
      preserved
    }
    if (!stateFile.renameTo(target)) {
      runCatching {
        stateFile.copyTo(target, overwrite = false)
        stateFile.delete()
      }
    }
  }

  private fun saveInternal(state: WatchPersistedState) {
    if (!storageDir.exists()) {
      storageDir.mkdirs()
    }
    val json = JSONObject().apply {
      put("schemaVersion", WatchSyncContract.SCHEMA_VERSION)
      put("permissionGateCompleted", state.permissionGateCompleted)
      put(
        "pendingEntries",
        JSONArray().apply {
          state.pendingEntries.forEach { entry ->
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
      put("sentAttemptIds", JSONArray().apply { state.sentAttemptIds.forEach { put(it) } })
      put("pendingUndoIds", JSONArray().apply { state.pendingUndoIds.forEach { put(it) } })
      if (state.cachedSts != null) {
        put(
          "cachedSts",
          JSONObject().apply {
            put("formattedAmount", state.cachedSts.formattedAmount)
            put("amountCents", state.cachedSts.amountCents)
            put("syncedAtMillis", state.cachedSts.syncedAtMillis)
            put("isConfigured", state.cachedSts.isConfigured)
            put("favoritesJson", WatchWireCodec.encodeFavoritesJson(state.cachedSts.favorites))
            put("themeMode", state.cachedSts.theme.themeMode.name)
            put("accentPreset", state.cachedSts.theme.accentPreset.name)
            state.cachedSts.theme.dynamicPrimaryArgb?.let { put("dynamicPrimaryArgb", it) }
            state.cachedSts.theme.dynamicOnPrimaryArgb?.let { put("dynamicOnPrimaryArgb", it) }
            state.cachedSts.theme.dynamicContainerArgb?.let { put("dynamicContainerArgb", it) }
            state.cachedSts.theme.dynamicOnContainerArgb?.let { put("dynamicOnContainerArgb", it) }
          },
        )
      } else {
        put("cachedSts", JSONObject.NULL)
      }
    }.toString(2)

    val payload = json.toByteArray(Charsets.UTF_8)
    Files.write(tempFile.toPath(), payload)
    try {
      Files.move(
        tempFile.toPath(),
        stateFile.toPath(),
        StandardCopyOption.REPLACE_EXISTING,
        StandardCopyOption.ATOMIC_MOVE,
      )
    } catch (_: AtomicMoveNotSupportedException) {
      replaceStateFilePreservingPrior(payload)
    } catch (_: Exception) {
      replaceStateFilePreservingPrior(payload)
    }
  }

  /**
   * Replaces [stateFile] only after the new payload is fully written. The previous file stays
   * in place until the replacement succeeds.
   */
  private fun replaceStateFilePreservingPrior(payload: ByteArray) {
    try {
      Files.move(
        tempFile.toPath(),
        stateFile.toPath(),
        StandardCopyOption.REPLACE_EXISTING,
      )
    } catch (_: Exception) {
      val staging = File(storageDir, "$fileName.next")
      Files.write(staging.toPath(), payload)
      Files.move(
        staging.toPath(),
        stateFile.toPath(),
        StandardCopyOption.REPLACE_EXISTING,
      )
      tempFile.delete()
    }
  }

  private fun readStringSet(array: JSONArray?): LinkedHashSet<String> {
    val set = linkedSetOf<String>()
    if (array == null) return set
    for (i in 0 until array.length()) {
      val v = array.optString(i, "").trim()
      if (v.isNotEmpty()) set.add(v)
    }
    return set
  }

  companion object {
    const val FILE_NAME = "cadence_watch_state.json"
    private const val MAX_PENDING_UNDOS = 200
  }
}
