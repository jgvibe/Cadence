package com.example.data

import android.content.Context
import com.example.model.RecentNotificationItem
import java.io.File
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Process-safe atomic store for the rolling Recent History across ALL apps.
 *
 * Completely independent from Watchtower rules, [LocalJsonRepository] (`cadence_budget.json`),
 * and rule-matched history so live notification arrivals and active-shade hydration never
 * collide with foreground budget edits or trigger widget/Wear sync churn.
 */
object RecentNotificationStore {

  const val MAX_RECENT_ITEMS = 10_000
  const val DEFAULT_FILE_NAME = "cadence_recent_notifications.json"

  private val lock = Any()
  private val _items = MutableStateFlow<List<RecentNotificationItem>>(emptyList())
  val items: StateFlow<List<RecentNotificationItem>> = _items.asStateFlow()

  @Volatile
  private var initializedDirPath: String? = null

  fun observe(context: Context): StateFlow<List<RecentNotificationItem>> {
    ensureLoaded(context.applicationContext.filesDir)
    return items
  }

  fun loadSync(context: Context): List<RecentNotificationItem> =
    loadFromDir(context.applicationContext.filesDir)

  fun reloadFromDisk(context: Context): List<RecentNotificationItem> =
    reloadFromDir(context.applicationContext.filesDir)

  fun recordLive(context: Context, item: RecentNotificationItem): List<RecentNotificationItem> =
    recordLiveInDir(context.applicationContext.filesDir, item, publishToGlobalFlow = true)

  fun mergeActiveShadeSnapshot(
    context: Context,
    shadeItems: List<RecentNotificationItem>,
  ): List<RecentNotificationItem> =
    mergeActiveShadeInDir(context.applicationContext.filesDir, shadeItems, publishToGlobalFlow = true)

  fun dismissNearMatch(
    context: Context,
    itemId: String,
  ): List<RecentNotificationItem> =
    dismissNearMatchInDir(context.applicationContext.filesDir, itemId, publishToGlobalFlow = true)

  internal fun loadFromDir(
    storageDir: File,
    fileName: String = DEFAULT_FILE_NAME,
    publishToGlobalFlow: Boolean = true,
  ): List<RecentNotificationItem> = synchronized(lock) {
    val decoded = readDiskLocked(storageDir, fileName)
    if (publishToGlobalFlow) {
      initializedDirPath = storageDir.absolutePath
      _items.value = decoded
    }
    decoded
  }

  internal fun reloadFromDir(
    storageDir: File,
    fileName: String = DEFAULT_FILE_NAME,
    publishToGlobalFlow: Boolean = true,
  ): List<RecentNotificationItem> = loadFromDir(storageDir, fileName, publishToGlobalFlow)

  internal fun recordLiveInDir(
    storageDir: File,
    item: RecentNotificationItem,
    fileName: String = DEFAULT_FILE_NAME,
    publishToGlobalFlow: Boolean = false,
  ): List<RecentNotificationItem> = synchronized(lock) {
    val existing = currentItemsLocked(storageDir, fileName)
    val merged = upsertItems(existing, listOf(item), preferIncomingTimestamp = true)
    writeDiskLocked(storageDir, fileName, merged)
    if (publishToGlobalFlow) {
      initializedDirPath = storageDir.absolutePath
      _items.value = merged
    }
    merged
  }

  internal fun mergeActiveShadeInDir(
    storageDir: File,
    shadeItems: List<RecentNotificationItem>,
    fileName: String = DEFAULT_FILE_NAME,
    publishToGlobalFlow: Boolean = false,
  ): List<RecentNotificationItem> = synchronized(lock) {
    val existing = currentItemsLocked(storageDir, fileName)
    if (shadeItems.isEmpty()) {
      if (publishToGlobalFlow) {
        initializedDirPath = storageDir.absolutePath
        _items.value = existing
      }
      return@synchronized existing
    }
    val merged = upsertItems(existing, shadeItems, preferIncomingTimestamp = false)
    if (merged != existing) {
      writeDiskLocked(storageDir, fileName, merged)
    }
    if (publishToGlobalFlow) {
      initializedDirPath = storageDir.absolutePath
      _items.value = merged
    }
    merged
  }

  fun markHandled(
    context: Context,
    itemId: String? = null,
    packageName: String? = null,
    title: String? = null,
    body: String? = null,
    matchedRuleId: String? = null,
  ): List<RecentNotificationItem> =
    markHandledInDir(
      storageDir = context.applicationContext.filesDir,
      itemId = itemId,
      packageName = packageName,
      title = title,
      body = body,
      matchedRuleId = matchedRuleId,
      publishToGlobalFlow = true,
    )

  fun markHandledIds(
    context: Context,
    itemIds: Collection<String>,
    matchedRuleId: String? = null,
  ): List<RecentNotificationItem> =
    markHandledIdsInDir(
      storageDir = context.applicationContext.filesDir,
      itemIds = itemIds,
      matchedRuleId = matchedRuleId,
      publishToGlobalFlow = true,
    )

  internal fun markHandledInDir(
    storageDir: File,
    itemId: String? = null,
    packageName: String? = null,
    title: String? = null,
    body: String? = null,
    matchedRuleId: String? = null,
    fileName: String = DEFAULT_FILE_NAME,
    publishToGlobalFlow: Boolean = false,
  ): List<RecentNotificationItem> = synchronized(lock) {
    val existing = currentItemsLocked(storageDir, fileName)
    val signature = if (!packageName.isNullOrBlank() && title != null && body != null) {
      contentSignature(packageName, title, body)
    } else {
      null
    }
    var changed = false
    val updated = existing.map { item ->
      val idMatch = !itemId.isNullOrBlank() && item.id == itemId
      val sigMatch = signature != null && contentSignature(item) == signature
      if ((idMatch || sigMatch) && !item.ruleHandled) {
        changed = true
        item.copy(
          ruleHandled = true,
          matchedRuleId = matchedRuleId ?: item.matchedRuleId,
          nearMatchCandidate = false,
        )
      } else {
        item
      }
    }
    if (changed) {
      writeDiskLocked(storageDir, fileName, updated)
    }
    if (publishToGlobalFlow) {
      initializedDirPath = storageDir.absolutePath
      _items.value = updated
    }
    updated
  }

  internal fun markHandledIdsInDir(
    storageDir: File,
    itemIds: Collection<String>,
    matchedRuleId: String? = null,
    fileName: String = DEFAULT_FILE_NAME,
    publishToGlobalFlow: Boolean = false,
  ): List<RecentNotificationItem> = synchronized(lock) {
    val idSet = itemIds.filter { it.isNotBlank() }.toSet()
    val existing = currentItemsLocked(storageDir, fileName)
    if (idSet.isEmpty()) {
      if (publishToGlobalFlow) {
        initializedDirPath = storageDir.absolutePath
        _items.value = existing
      }
      return@synchronized existing
    }
    var changed = false
    val updated = existing.map { item ->
      if (item.id in idSet && !item.ruleHandled) {
        changed = true
        item.copy(
          ruleHandled = true,
          matchedRuleId = matchedRuleId ?: item.matchedRuleId,
          nearMatchCandidate = false,
        )
      } else {
        item
      }
    }
    if (changed) {
      writeDiskLocked(storageDir, fileName, updated)
    }
    if (publishToGlobalFlow) {
      initializedDirPath = storageDir.absolutePath
      _items.value = updated
    }
    updated
  }

  internal fun dismissNearMatchInDir(
    storageDir: File,
    itemId: String,
    fileName: String = DEFAULT_FILE_NAME,
    publishToGlobalFlow: Boolean = false,
  ): List<RecentNotificationItem> = synchronized(lock) {
    val existing = currentItemsLocked(storageDir, fileName)
    var changed = false
    val updated = existing.map { item ->
      if (item.id == itemId && !item.nearMatchDismissed) {
        changed = true
        item.copy(nearMatchDismissed = true)
      } else {
        item
      }
    }
    if (changed) {
      writeDiskLocked(storageDir, fileName, updated)
    }
    if (publishToGlobalFlow) {
      initializedDirPath = storageDir.absolutePath
      _items.value = updated
    }
    updated
  }

  private fun ensureLoaded(storageDir: File) {
    if (initializedDirPath == storageDir.absolutePath) return
    loadFromDir(storageDir, DEFAULT_FILE_NAME, publishToGlobalFlow = true)
  }

  internal fun upsertItems(
    existing: List<RecentNotificationItem>,
    incoming: List<RecentNotificationItem>,
    preferIncomingTimestamp: Boolean,
  ): List<RecentNotificationItem> {
    val bySignature = linkedMapOf<String, RecentNotificationItem>()

    for (item in existing) {
      if (!isMeaningful(item)) continue
      val sig = contentSignature(item)
      val current = bySignature[sig]
      if (current == null || item.timestampMillis > current.timestampMillis) {
        bySignature[sig] = item
      }
    }

    for (raw in incoming) {
      if (!isMeaningful(raw)) continue
      val clean = raw.copy(
        packageName = raw.packageName.trim(),
        appLabel = raw.appLabel.trim().ifBlank { raw.packageName.trim() },
        title = raw.title.trim(),
        body = raw.body.trim().take(300),
      )
      val sig = contentSignature(clean)
      val prev = bySignature[sig]
      if (prev == null) {
        bySignature[sig] = if (clean.ruleHandled) {
          clean.copy(nearMatchCandidate = false)
        } else {
          clean
        }
      } else {
        val updatedTs = if (preferIncomingTimestamp) {
          maxOf(prev.timestampMillis, clean.timestampMillis)
        } else {
          maxOf(prev.timestampMillis, clean.timestampMillis)
        }
        val mergedRuleHandled = clean.ruleHandled || prev.ruleHandled
        bySignature[sig] = prev.copy(
          notificationKey = clean.notificationKey.ifBlank { prev.notificationKey },
          appLabel = clean.appLabel.ifBlank { prev.appLabel },
          timestampMillis = updatedTs,
          parsedAmount = clean.parsedAmount ?: prev.parsedAmount,
          ruleHandled = mergedRuleHandled,
          matchedRuleId = clean.matchedRuleId ?: prev.matchedRuleId,
          nearMatchCandidate = if (mergedRuleHandled) false else (clean.nearMatchCandidate || prev.nearMatchCandidate),
          nearMatchDismissed = clean.nearMatchDismissed || prev.nearMatchDismissed,
        )
      }
    }

    return bySignature.values
      .sortedByDescending { it.timestampMillis }
      .take(MAX_RECENT_ITEMS)
  }

  internal fun replaceAllInDir(
    storageDir: File,
    items: List<RecentNotificationItem>,
    fileName: String = DEFAULT_FILE_NAME,
    publishToGlobalFlow: Boolean = false,
  ): List<RecentNotificationItem> = synchronized(lock) {
    val merged = upsertItems(emptyList(), items, preferIncomingTimestamp = true)
    writeDiskLocked(storageDir, fileName, merged)
    if (publishToGlobalFlow) {
      initializedDirPath = storageDir.absolutePath
      _items.value = merged
    }
    merged
  }

  private fun currentItemsLocked(storageDir: File, fileName: String): List<RecentNotificationItem> {
    if (fileName == DEFAULT_FILE_NAME && initializedDirPath == storageDir.absolutePath) {
      return _items.value
    }
    return readDiskLocked(storageDir, fileName)
  }

  private fun isMeaningful(item: RecentNotificationItem): Boolean =
    item.packageName.isNotBlank() && (item.title.isNotBlank() || item.body.isNotBlank())

  private fun contentSignature(item: RecentNotificationItem): String =
    contentSignature(item.packageName, item.title, item.body)

  internal fun contentSignature(packageName: String, title: String, body: String): String {
    val pkg = packageName.trim().lowercase(Locale.ROOT)
    val cleanTitle = title.trim()
    val cleanBody = body.trim()
    return "$pkg|$cleanTitle|$cleanBody"
  }

  private fun readDiskLocked(storageDir: File, fileName: String): List<RecentNotificationItem> {
    val file = File(storageDir, fileName)
    if (!file.exists()) return emptyList()
    return runCatching {
      val root = JSONObject(file.readText(Charsets.UTF_8))
      val array = root.optJSONArray("items") ?: JSONArray()
      val parsed = mutableListOf<RecentNotificationItem>()
      for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val id = obj.optString("id", "").trim()
        val pkg = obj.optString("packageName", "").trim()
        if (id.isEmpty() || pkg.isEmpty()) continue
        val title = obj.optString("title", "").trim()
        val body = obj.optString("body", "").trim()
        if (title.isEmpty() && body.isEmpty()) continue
        val amount = if (obj.has("parsedAmount") && !obj.isNull("parsedAmount")) {
          obj.optDouble("parsedAmount").takeIf { it.isFinite() }
        } else {
          null
        }
        val ruleHandled = obj.optBoolean("ruleHandled", false)
        val matchedRuleId = if (obj.has("matchedRuleId") && !obj.isNull("matchedRuleId")) {
          obj.optString("matchedRuleId", "").trim().takeIf { it.isNotEmpty() }
        } else {
          null
        }
        parsed.add(
          RecentNotificationItem(
            id = id,
            notificationKey = obj.optString("notificationKey", ""),
            packageName = pkg,
            appLabel = obj.optString("appLabel", "").trim().ifBlank { pkg },
            title = title,
            body = body,
            timestampMillis = obj.optLong("timestampMillis", 0L),
            parsedAmount = amount,
            ruleHandled = ruleHandled,
            matchedRuleId = matchedRuleId,
            nearMatchCandidate = if (ruleHandled) false else obj.optBoolean("nearMatchCandidate", false),
            nearMatchDismissed = obj.optBoolean("nearMatchDismissed", false),
          ),
        )
      }
      parsed
        .sortedByDescending { it.timestampMillis }
        .take(MAX_RECENT_ITEMS)
    }.getOrDefault(emptyList())
  }

  private fun writeDiskLocked(
    storageDir: File,
    fileName: String,
    items: List<RecentNotificationItem>,
  ) {
    if (!storageDir.exists()) {
      storageDir.mkdirs()
    }
    val dataFile = File(storageDir, fileName)
    val tempFile = File(storageDir, "$fileName.tmp")
    val root = JSONObject().apply {
      put("version", 1)
      put(
        "items",
        JSONArray().apply {
          items.take(MAX_RECENT_ITEMS).forEach { item ->
            put(
              JSONObject().apply {
                put("id", item.id)
                put("notificationKey", item.notificationKey)
                put("packageName", item.packageName)
                put("appLabel", item.appLabel)
                put("title", item.title)
                put("body", item.body)
                put("timestampMillis", item.timestampMillis)
                if (item.parsedAmount != null) {
                  put("parsedAmount", item.parsedAmount)
                } else {
                  put("parsedAmount", JSONObject.NULL)
                }
                put("ruleHandled", item.ruleHandled)
                if (item.matchedRuleId != null) {
                  put("matchedRuleId", item.matchedRuleId)
                } else {
                  put("matchedRuleId", JSONObject.NULL)
                }
                put("nearMatchCandidate", !item.ruleHandled && item.nearMatchCandidate)
                put("nearMatchDismissed", item.nearMatchDismissed)
              },
            )
          }
        },
      )
    }
    val json = root.toString()
    tempFile.writeText(json, Charsets.UTF_8)
    if (dataFile.exists()) {
      dataFile.delete()
    }
    if (!tempFile.renameTo(dataFile)) {
      dataFile.writeText(json, Charsets.UTF_8)
      tempFile.delete()
    }
  }
}
