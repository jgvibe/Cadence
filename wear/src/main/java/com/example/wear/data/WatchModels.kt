package com.example.wear.data

import android.util.Log
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

object WatchSyncDiagnostics {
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

object WatchSyncContract {
  const val SCHEMA_VERSION = 4

  const val CAPABILITY_PHONE_APP = "cadence_phone_app"

  const val PATH_STS = "/cadence/sts"
  const val PATH_REQUEST_SYNC = "/cadence/request_sync"
  const val PATH_PONG = "/cadence/pong"
  const val PATH_ENTRIES = "/cadence/entries"
  const val PATH_QUEUE_FLUSH = "/cadence/queue_flush"
  const val PATH_UNDO_ENTRY = "/cadence/undo_entry"
  const val PATH_ACK = "/cadence/ack"

  const val KEY_AMOUNT = "amount"
  const val KEY_AMOUNT_CENTS = "amountCents"
  const val KEY_FORMATTED = "formatted"
  const val KEY_SYNCED_AT_MILLIS = "syncedAtMillis"
  const val KEY_IS_CONFIGURED = "isConfigured"
  const val KEY_FAVORITES_JSON = "favoritesJson"
  const val KEY_THEME_MODE = "themeMode"
  const val KEY_ACCENT_PRESET = "accentPreset"
  const val KEY_DYNAMIC_PRIMARY_ARGB = "dynamicPrimaryArgb"
  const val KEY_DYNAMIC_ON_PRIMARY_ARGB = "dynamicOnPrimaryArgb"
  const val KEY_DYNAMIC_CONTAINER_ARGB = "dynamicContainerArgb"
  const val KEY_DYNAMIC_ON_CONTAINER_ARGB = "dynamicOnContainerArgb"

  const val KEY_ACCEPTED_IDS = "acceptedIds"
  const val KEY_REJECTED_IDS = "rejectedIds"
  const val KEY_UNDONE_IDS = "undoneIds"
  const val KEY_ACK_JSON = "ackJson"
  const val KEY_ENTRIES_JSON = "entriesJson"
  const val KEY_UNDO_IDS_JSON = "undoIdsJson"
  const val KEY_SENT_AT_MILLIS = "sentAtMillis"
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

data class PendingWatchEntry(
  val clientEntryId: String,
  val direction: WatchEntryDirection,
  val bucket: WatchEntryBucket,
  val amountCents: Long,
  val label: String,
  val createdAtMillis: Long,
  val favoriteId: String? = null,
)

data class WatchFavoriteTemplate(
  val id: String,
  val label: String,
  val direction: WatchEntryDirection,
  val bucket: WatchEntryBucket,
  val amountCents: Long,
  val isBuiltInFallback: Boolean = false,
)

enum class WatchThemeMode {
  OLED_BLACK,
  SOFT_DARK,
  LIGHT,
  SYSTEM,
}

enum class WatchAccentPreset {
  EMERALD,
  CRIMSON,
  CYAN,
  VIOLET,
  AMBER,
  COBALT,
  MAGENTA,
  LIME,
  DYNAMIC_WALLPAPER,
  ;

  companion object {
    fun parse(raw: String?): WatchAccentPreset {
      val name = raw?.trim().orEmpty()
      if (name.isEmpty()) return EMERALD
      return entries.firstOrNull { it.name == name } ?: run {
        WatchSyncDiagnostics.warn("watch_unknown_accent", "name=$name")
        EMERALD
      }
    }
  }
}

data class WatchThemeSpec(
  val themeMode: WatchThemeMode = WatchThemeMode.OLED_BLACK,
  val accentPreset: WatchAccentPreset = WatchAccentPreset.EMERALD,
  val dynamicPrimaryArgb: Int? = null,
  val dynamicOnPrimaryArgb: Int? = null,
  val dynamicContainerArgb: Int? = null,
  val dynamicOnContainerArgb: Int? = null,
)

data class WatchSafeToSpendSnapshot(
  val formattedAmount: String,
  val amountCents: Long,
  val syncedAtMillis: Long,
  val isConfigured: Boolean = true,
  val favorites: List<WatchFavoriteTemplate> = emptyList(),
  val theme: WatchThemeSpec = WatchThemeSpec(),
)

data class WatchAckPayload(
  val acceptedIds: List<String>,
  val rejectedIds: List<String> = emptyList(),
  val undoneIds: List<String> = emptyList(),
  val syncedAtMillis: Long,
)

object WatchStarterFavorites {
  fun defaults(): List<WatchFavoriteTemplate> = listOf(
    WatchFavoriteTemplate(
      id = "starter_coffee",
      label = "Coffee",
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.WANTS,
      amountCents = 550L,
      isBuiltInFallback = true,
    ),
    WatchFavoriteTemplate(
      id = "starter_lunch",
      label = "Food",
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.WANTS,
      amountCents = 1_500L,
      isBuiltInFallback = true,
    ),
    WatchFavoriteTemplate(
      id = "starter_groceries",
      label = "Groceries",
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.NEEDS,
      amountCents = 4_000L,
      isBuiltInFallback = true,
    ),
    WatchFavoriteTemplate(
      id = "starter_car",
      label = "Car",
      direction = WatchEntryDirection.EXPENSE,
      bucket = WatchEntryBucket.NEEDS,
      amountCents = 2_500L,
      isBuiltInFallback = true,
    ),
    WatchFavoriteTemplate(
      id = "starter_income",
      label = "Misc",
      direction = WatchEntryDirection.INCOME,
      bucket = WatchEntryBucket.WANTS,
      amountCents = 2_500L,
      isBuiltInFallback = true,
    ),
  )
}

object WatchCurrencyFormatter {
  private val cadSymbols = DecimalFormatSymbols(Locale.CANADA).apply {
    groupingSeparator = ','
    decimalSeparator = '.'
  }

  fun formatCad(cents: Long): String {
    val isNegative = cents < 0L
    val absCents = if (cents == Long.MIN_VALUE) Long.MAX_VALUE else abs(cents)
    val dollars = absCents / 100L
    val remainder = absCents % 100L
    val grouped = DecimalFormat("#,##0", cadSymbols).format(dollars)
    val centsStr = remainder.toString().padStart(2, '0')
    return if (isNegative) "-$$grouped.$centsStr" else "$$grouped.$centsStr"
  }

  fun formatSigned(direction: WatchEntryDirection, amountCents: Long): String {
    val formatted = formatCad(abs(amountCents))
    return if (direction == WatchEntryDirection.INCOME) "+$formatted" else "-$formatted"
  }
}

object WatchWireCodec {

  fun encodeEntriesBatchJson(
    entries: List<PendingWatchEntry>,
    sentAtMillis: Long,
  ): String = JSONObject().apply {
    put("schemaVersion", WatchSyncContract.SCHEMA_VERSION)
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

  fun encodeEntriesBatch(
    entries: List<PendingWatchEntry>,
    sentAtMillis: Long,
  ): ByteArray = encodeEntriesBatchJson(entries, sentAtMillis).toByteArray(Charsets.UTF_8)

  fun encodeUndoIdsBatchJson(undoIds: Collection<String>): String = JSONArray().apply {
    undoIds.map { it.trim() }.filter { it.isNotEmpty() }.forEach { put(it) }
  }.toString()

  fun encodeUndoRequest(
    clientEntryId: String,
    requestedAtMillis: Long,
  ): ByteArray = JSONObject().apply {
    put("schemaVersion", WatchSyncContract.SCHEMA_VERSION)
    put("clientEntryId", clientEntryId)
    put("requestedAtMillis", requestedAtMillis)
  }.toString().toByteArray(Charsets.UTF_8)

  fun decodeAckBytes(bytes: ByteArray): WatchAckPayload? {
    if (bytes.isEmpty()) return null
    val raw = runCatching { bytes.toString(Charsets.UTF_8).trim() }
      .onFailure { WatchSyncDiagnostics.warn("watch_decode_ack_utf8_failed", error = it) }
      .getOrDefault("")
    return decodeAckJson(raw)
  }

  fun decodeAckJson(raw: String): WatchAckPayload? {
    if (raw.isBlank()) return null
    return runCatching {
      val obj = JSONObject(raw)
      WatchAckPayload(
        acceptedIds = readStringList(obj.optJSONArray("acceptedIds")),
        rejectedIds = readStringList(obj.optJSONArray("rejectedIds")),
        undoneIds = readStringList(obj.optJSONArray("undoneIds")),
        syncedAtMillis = obj.optLong("syncedAtMillis", 0L),
      )
    }.onFailure {
      WatchSyncDiagnostics.warn("watch_decode_ack_json_failed", "len=${raw.length}", it)
    }.getOrNull()
  }

  fun encodeFavoritesJson(favorites: List<WatchFavoriteTemplate>): String = JSONArray().apply {
    favorites.forEach { fav ->
      put(
        JSONObject().apply {
          put("id", fav.id)
          put("label", fav.label)
          put("direction", fav.direction.name)
          put("bucket", fav.bucket.name)
          put("amountCents", fav.amountCents)
          put("isBuiltInFallback", fav.isBuiltInFallback)
        },
      )
    }
  }.toString()

  fun decodeFavoritesJson(raw: String): List<WatchFavoriteTemplate> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
      val array = JSONArray(raw)
      val list = mutableListOf<WatchFavoriteTemplate>()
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
        val isFallback = obj.optBoolean("isBuiltInFallback", false)
        list.add(
          WatchFavoriteTemplate(
            id = id,
            label = label,
            direction = direction,
            bucket = bucket,
            amountCents = amountCents,
            isBuiltInFallback = isFallback,
          ),
        )
      }
      list
    }.getOrDefault(emptyList())
  }

  private fun readStringList(array: JSONArray?): List<String> {
    if (array == null) return emptyList()
    val items = mutableListOf<String>()
    for (i in 0 until array.length()) {
      val item = array.optString(i, "").trim()
      if (item.isNotEmpty()) items.add(item)
    }
    return items
  }
}
