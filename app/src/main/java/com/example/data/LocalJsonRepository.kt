package com.example.data

import android.content.Context
import com.example.domain.BudgetMathCalculator
import com.example.domain.TallyEngine
import com.example.model.AccentPreset
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AmountFontStyle
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.CardStyle
import com.example.model.Category
import com.example.model.CategoryKind
import com.example.model.CornerStyle
import com.example.model.DmzIntervalUnit
import com.example.model.DmzItem
import com.example.model.DmzItemType
import com.example.model.FavoriteEntry
import com.example.model.NavPillMode
import com.example.model.StarterCategories
import com.example.model.TallyEntry
import com.example.model.ThemeMode
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.model.WatchtowerMatchNotificationMode
import com.example.island.CadenceIslandService
import com.example.wear.WearSyncManager
import com.example.widget.WidgetUpdater
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Legacy wire names that are persisted or synced.
 * Must NOT be changed to preserve data integrity and backward compatibility.
 */
internal object LegacyWireNames {
  const val WANTS_KEEP_PERCENT = "wantsKeepPercent"
  const val CAT_NEEDS = "cat_needs"
  const val CAT_WANTS = "cat_wants"
}

class LocalJsonRepository(
  private val storageDir: File,
  private val fileName: String = DEFAULT_FILE_NAME,
  private val onDataChanged: (() -> Unit)? = null,
) {

  constructor(context: Context) : this(
    storageDir = context.applicationContext.filesDir,
    onDataChanged = {
      val appContext = context.applicationContext
      WidgetUpdater.refresh(appContext)
      CadenceIslandService.notifyBudgetDataChanged()
      WearSyncManager.pushSafeToSpendAsync(appContext)
    },
  )

  private val ioLock: Any
    get() = GLOBAL_IO_LOCK

  private val dataFile: File
    get() = File(storageDir, fileName)

  private val tempFile: File
    get() = File(storageDir, "$fileName.tmp")

  fun loadSync(): BudgetData = synchronized(ioLock) {
    loadUnlocked()
  }

  suspend fun load(): BudgetData = withContext(Dispatchers.IO) {
    synchronized(ioLock) {
      if (!dataFile.exists()) {
        val initial = defaultBudgetData()
        saveInternal(initial)
        return@synchronized initial
      }
      try {
        val jsonText = dataFile.readText(Charsets.UTF_8)
        val root = JSONObject(jsonText)
        val decoded = decodeBudgetData(root)
        if (root.optInt("schemaVersion", 1) < SCHEMA_VERSION) {
          saveInternal(decoded)
        }
        decoded
      } catch (_: Exception) {
        preserveCorruptBudgetFileLocked()
        val fallback = defaultBudgetData()
        if (!dataFile.exists()) {
          saveInternal(fallback)
        }
        fallback
      }
    }
  }

  /**
   * Serializes a read-modify-write against [GLOBAL_IO_LOCK] so concurrent ViewModel,
   * Watchtower, Wear, DMZ, and tally writers cannot persist a stale snapshot.
   */
  fun mutateSync(transform: (BudgetData) -> BudgetData): BudgetData {
    var wrote = false
    val result = synchronized(ioLock) {
      val current = loadUnlocked()
      val next = transform(current)
      if (next != current || !dataFile.exists()) {
        saveInternal(next)
        wrote = true
      }
      next
    }
    if (wrote) {
      runCatching { onDataChanged?.invoke() }
    }
    return result
  }

  suspend fun mutate(transform: (BudgetData) -> BudgetData): BudgetData = withContext(Dispatchers.IO) {
    mutateSync(transform)
  }

  private fun loadUnlocked(): BudgetData {
    if (!dataFile.exists()) {
      return defaultBudgetData()
    }
    return try {
      val jsonText = dataFile.readText(Charsets.UTF_8)
      val root = JSONObject(jsonText)
      decodeBudgetData(root)
    } catch (_: Exception) {
      preserveCorruptBudgetFileLocked()
      defaultBudgetData()
    }
  }

  /**
   * Moves a corrupt [dataFile] aside so a later [saveSync] cannot silently replace the
   * unreadable payload with empty defaults. The live path is then free for a fresh write.
   */
  private fun preserveCorruptBudgetFileLocked() {
    if (!dataFile.exists()) return
    val preserved = File(storageDir, "$fileName.corrupt")
    val target = if (preserved.exists()) {
      File(storageDir, "$fileName.corrupt.${System.currentTimeMillis()}")
    } else {
      preserved
    }
    if (!dataFile.renameTo(target)) {
      runCatching {
        dataFile.copyTo(target, overwrite = false)
        dataFile.delete()
      }
    }
  }

  suspend fun save(data: BudgetData) = withContext(Dispatchers.IO) {
    saveSync(data)
  }

  fun saveSync(data: BudgetData) {
    synchronized(ioLock) {
      saveInternal(data)
    }
    runCatching { onDataChanged?.invoke() }
  }

  suspend fun resetForOnboarding(): BudgetData = withContext(Dispatchers.IO) {
    val resetData = synchronized(ioLock) {
      val data = defaultBudgetData()
      saveInternal(data)
      data
    }
    runCatching { onDataChanged?.invoke() }
    resetData
  }

  fun defaultBudgetData(): BudgetData = BudgetData(
    accounts = emptyList(),
    categories = StarterCategories.defaults(),
    transactions = emptyList(),
    settings = AppSettings(
      onboardingComplete = false,
      activeMonthKey = BudgetMathCalculator.currentMonthKey(),
      wantsKeepPercent = 20,
    ),
  )

  private fun saveInternal(data: BudgetData) {
    require(data.accounts.size <= MAX_ACCOUNTS) {
      "Cannot persist ${data.accounts.size} accounts; maximum allowed is $MAX_ACCOUNTS."
    }
    if (!storageDir.exists()) {
      storageDir.mkdirs()
    }
    val json = encodeBudgetData(data).toString(2)
    tempFile.writeText(json, Charsets.UTF_8)
    if (dataFile.exists()) {
      dataFile.delete()
    }
    if (!tempFile.renameTo(dataFile)) {
      dataFile.writeText(json, Charsets.UTF_8)
      tempFile.delete()
    }
  }

  internal fun encodeBudgetData(data: BudgetData): JSONObject = JSONObject().apply {
    put("schemaVersion", SCHEMA_VERSION)
    put(
      "settings",
      JSONObject().apply {
        put("onboardingComplete", data.settings.onboardingComplete)
        put("activeMonthKey", data.settings.activeMonthKey)
        put(LegacyWireNames.WANTS_KEEP_PERCENT, data.settings.wantsKeepPercent.coerceIn(0, 100))
        put("themeMode", data.settings.themeMode.name)
        put("accentPreset", data.settings.accentPreset.name)
        put("cardStyle", data.settings.cardStyle.name)
        put("cornerStyle", data.settings.cornerStyle.name)
        put("amountFontStyle", data.settings.amountFontStyle.name)
        put("dmzAlertsEnabled", data.settings.dmzAlertsEnabled)
        put("dmzAlertThreeDaysBefore", data.settings.dmzAlertThreeDaysBefore)
        put("dmzAlertDayOf", data.settings.dmzAlertDayOf)
        put("dmzAlertHour", data.settings.dmzAlertHour.coerceIn(0, 23))
        put("dmzAlertMinute", data.settings.dmzAlertMinute.coerceIn(0, 59))
        put("navPillMode", data.settings.navPillMode.name)
        put("masterNotificationToggle", data.settings.masterNotificationToggle)
        put("watchtowerMatchNotificationMode", data.settings.watchtowerMatchNotificationMode.name)
        put("watchtowerAlertSoundEnabled", data.settings.watchtowerAlertSoundEnabled)
      },
    )
    put(
      "accounts",
      JSONArray().apply {
        data.accounts.forEach { account ->
          put(
            JSONObject().apply {
              put("id", account.id)
              put("name", account.name)
              put("role", account.role.name)
              put("currentBalanceCents", account.currentBalanceCents)
              put("startOfMonthBalanceCents", account.startOfMonthBalanceCents)
              put("monthInflowCents", account.monthInflowCents)
            },
          )
        }
      },
    )
    put(
      "categories",
      JSONArray().apply {
        data.categories.forEach { category ->
          put(
            JSONObject().apply {
              put("id", category.id)
              put("name", category.name)
              put("kind", category.kind.name)
              if (category.parentId != null) {
                put("parentId", category.parentId)
              } else {
                put("parentId", JSONObject.NULL)
              }
            },
          )
        }
      },
    )
    put(
      "transactions",
      JSONArray().apply {
        data.transactions.forEach { tx ->
          put(
            JSONObject().apply {
              put("id", tx.id)
              put("type", tx.type.name)
              put("amountCents", tx.amountCents)
              put("accountId", tx.accountId)
              if (tx.toAccountId != null) put("toAccountId", tx.toAccountId) else put("toAccountId", JSONObject.NULL)
              if (tx.categoryId != null) put("categoryId", tx.categoryId) else put("categoryId", JSONObject.NULL)
              put("timestampEpochMillis", tx.timestampEpochMillis)
              put("note", tx.note)
            },
          )
        }
      },
    )
    put(
      "favorites",
      JSONArray().apply {
        data.favorites.sortedBy { it.sortOrder }.forEach { fav ->
          put(
            JSONObject().apply {
              put("id", fav.id)
              put("label", fav.label)
              put("type", fav.type.name)
              put("accountId", fav.accountId)
              if (fav.toAccountId != null) put("toAccountId", fav.toAccountId) else put("toAccountId", JSONObject.NULL)
              if (fav.categoryId != null) put("categoryId", fav.categoryId) else put("categoryId", JSONObject.NULL)
              put("amountCents", fav.amountCents)
              put("note", fav.note)
              put("sortOrder", fav.sortOrder)
            },
          )
        }
      },
    )
    put(
      "dmzItems",
      JSONArray().apply {
        data.dmzItems.forEach { item ->
          put(
            JSONObject().apply {
              put("id", item.id)
              put("type", item.type.name)
              put("name", item.name)
              put("provider", item.provider)
              put("accountId", item.accountId)
              if (item.categoryId != null) put("categoryId", item.categoryId) else put("categoryId", JSONObject.NULL)
              put("anchorDate", item.anchorDate.toString())
              put("nextDueDate", item.nextDueDate.toString())
              put("intervalCount", item.intervalCount)
              put("intervalUnit", item.intervalUnit.name)
              put("baseAmountCents", item.baseAmountCents)
              put("currentDueAmountCents", item.currentDueAmountCents)
              put("stackedCount", item.stackedCount)
              if (item.remainingCount != null) put("remainingCount", item.remainingCount) else put("remainingCount", JSONObject.NULL)
              if (item.remainingTotalCents != null) put("remainingTotalCents", item.remainingTotalCents) else put("remainingTotalCents", JSONObject.NULL)
              put("hasInterest", item.hasInterest)
              if (item.customRegularPaymentCents != null) {
                put("customRegularPaymentCents", item.customRegularPaymentCents)
              } else {
                put("customRegularPaymentCents", JSONObject.NULL)
              }
            },
          )
        }
      },
    )
    // Group Tally entries strictly by YearMonth so calendar rollover preserves each month's
    // timestamped entry list alongside its derived summary total and entry count.
    put(
      "tallyMonths",
      JSONArray().apply {
        val grouped = linkedMapOf<String, MutableList<TallyEntry>>()
        data.tallyEntries.forEach { entry ->
          if (entry.amountCents > 0L && TallyEngine.parseYearMonthKey(entry.yearMonth) != null) {
            grouped.getOrPut(entry.yearMonth) { mutableListOf() }.add(entry)
          }
        }
        grouped.entries
          .sortedBy { it.key }
          .forEach { (yearMonth, monthEntries) ->
            put(
              JSONObject().apply {
                put("yearMonth", yearMonth)
                put("totalCents", monthEntries.sumOf { it.amountCents })
                put("entryCount", monthEntries.size)
                put(
                  "entries",
                  JSONArray().apply {
                    monthEntries.forEach { entry ->
                      put(
                        JSONObject().apply {
                          put("id", entry.id)
                          put("amountCents", entry.amountCents)
                          put("timestampEpochMillis", entry.timestampEpochMillis)
                        },
                      )
                    }
                  },
                )
              },
            )
          }
      },
    )
    put(
      "notificationRules",
      JSONArray().apply {
        data.notificationRules.forEach { rule ->
          put(
            JSONObject().apply {
              put("id", rule.id)
              put("enabled", rule.enabled)
              if (rule.packageName != null) put("packageName", rule.packageName) else put("packageName", JSONObject.NULL)
              if (rule.appLabel != null) put("appLabel", rule.appLabel) else put("appLabel", JSONObject.NULL)
              put("packageNames", JSONArray().apply { rule.effectivePackageNames().forEach { put(it) } })
              put("appLabels", JSONArray().apply { rule.effectiveAppLabels().forEach { put(it) } })
              put("containsFilters", JSONArray().apply { rule.containsFilters.forEach { put(it) } })
              put("excludesFilters", JSONArray().apply { rule.excludesFilters.forEach { put(it) } })
              put("requireDollarAmount", rule.requireDollarAmount)
              put("actionType", rule.actionType.name)
              if (rule.defaultAccountId != null) put("defaultAccountId", rule.defaultAccountId) else put("defaultAccountId", JSONObject.NULL)
              if (rule.defaultCategoryId != null) put("defaultCategoryId", rule.defaultCategoryId) else put("defaultCategoryId", JSONObject.NULL)
              put("createdAtMillis", rule.createdAtMillis)
            }
          )
        }
      }
    )
    put(
      "caughtNotifications",
      JSONArray().apply {
        data.caughtNotifications.forEach { cn ->
          put(
            JSONObject().apply {
              put("id", cn.id)
              put("ruleId", cn.ruleId)
              put("packageName", cn.packageName)
              put("appLabel", cn.appLabel)
              put("rawTitle", cn.rawTitle)
              put("rawBody", cn.rawBody)
              if (cn.parsedAmount != null) put("parsedAmount", cn.parsedAmount) else put("parsedAmount", JSONObject.NULL)
              put("suggestedLabel", cn.suggestedLabel)
              put("actionType", cn.actionType.name)
              if (cn.defaultAccountId != null) put("defaultAccountId", cn.defaultAccountId) else put("defaultAccountId", JSONObject.NULL)
              if (cn.defaultCategoryId != null) put("defaultCategoryId", cn.defaultCategoryId) else put("defaultCategoryId", JSONObject.NULL)
              put("timestampMillis", cn.timestampMillis)
              put("handled", cn.handled)
              put("origin", cn.origin.name)
              if (cn.parkReason != null) put("parkReason", cn.parkReason) else put("parkReason", JSONObject.NULL)
            }
          )
        }
      }
    )
    put(
      "watchtowerHistory",
      JSONArray().apply {
        data.watchtowerHistory
          .filter { it.outcome != com.example.model.WatchtowerOutcome.SKIPPED }
          .take(com.example.domain.WatchtowerRuleEngine.MAX_HISTORY_ENTRIES)
          .forEach { entry ->
            put(
              JSONObject().apply {
                put("id", entry.id)
                put("packageName", entry.packageName)
                put("appLabel", entry.appLabel)
                put("title", entry.title)
                put("body", entry.body)
                put("timestampMillis", entry.timestampMillis)
                if (entry.matchedRuleId != null) put("matchedRuleId", entry.matchedRuleId) else put("matchedRuleId", JSONObject.NULL)
                put("outcome", entry.outcome.name)
                if (entry.parsedAmount != null) put("parsedAmount", entry.parsedAmount) else put("parsedAmount", JSONObject.NULL)
              }
            )
          }
      }
    )
  }

  internal fun decodeBudgetData(root: JSONObject): BudgetData {
    val settingsJson = root.optJSONObject("settings")
    val settings = AppSettings(
      onboardingComplete = settingsJson?.optBoolean("onboardingComplete", false) ?: false,
      activeMonthKey = settingsJson?.optString("activeMonthKey")
        ?.takeIf { it.isNotBlank() }
        ?: BudgetMathCalculator.currentMonthKey(),
      wantsKeepPercent = (settingsJson?.optInt(LegacyWireNames.WANTS_KEEP_PERCENT, 20) ?: 20).coerceIn(0, 100),
      themeMode = readThemeMode(settingsJson),
      accentPreset = readAccentPreset(settingsJson),
      cardStyle = readOptionalEnum(settingsJson, "cardStyle", CardStyle.MINIMAL),
      cornerStyle = readOptionalEnum(settingsJson, "cornerStyle", CornerStyle.BALANCED),
      amountFontStyle = readOptionalEnum(settingsJson, "amountFontStyle", AmountFontStyle.TABULAR_MONO),
      dmzAlertsEnabled = settingsJson?.optBoolean("dmzAlertsEnabled", false) ?: false,
      dmzAlertThreeDaysBefore = settingsJson?.optBoolean("dmzAlertThreeDaysBefore", true) ?: true,
      dmzAlertDayOf = settingsJson?.optBoolean("dmzAlertDayOf", true) ?: true,
      dmzAlertHour = (settingsJson?.optInt("dmzAlertHour", 9) ?: 9).coerceIn(0, 23),
      dmzAlertMinute = (settingsJson?.optInt("dmzAlertMinute", 0) ?: 0).coerceIn(0, 59),
      navPillMode = readOptionalEnum(settingsJson, "navPillMode", NavPillMode.ACTIVE_EXPANDED),
      masterNotificationToggle = settingsJson?.optBoolean("masterNotificationToggle", true) ?: true,
      watchtowerMatchNotificationMode = readOptionalEnum(
        settingsJson,
        "watchtowerMatchNotificationMode",
        WatchtowerMatchNotificationMode.SHOW,
      ),
      watchtowerAlertSoundEnabled = settingsJson?.optBoolean("watchtowerAlertSoundEnabled", false) ?: false,
    )

    val accounts = mutableListOf<Account>()
    val accountsArray = root.optJSONArray("accounts") ?: JSONArray()
    val maxToRead = minOf(accountsArray.length(), MAX_ACCOUNTS)
    for (i in 0 until maxToRead) {
      val obj = accountsArray.optJSONObject(i) ?: continue
      val role = runCatching { AccountRole.valueOf(obj.getString("role")) }
        .getOrDefault(AccountRole.OTHER)
      accounts.add(
        Account(
          id = obj.getString("id"),
          name = obj.getString("name"),
          role = role,
          currentBalanceCents = obj.getLong("currentBalanceCents"),
          startOfMonthBalanceCents = obj.optLong("startOfMonthBalanceCents", obj.getLong("currentBalanceCents")),
          monthInflowCents = obj.optLong("monthInflowCents", obj.getLong("currentBalanceCents")),
        ),
      )
    }

    val categories = mutableListOf<Category>()
    val categoriesArray = root.optJSONArray("categories") ?: JSONArray()
    for (i in 0 until categoriesArray.length()) {
      val obj = categoriesArray.optJSONObject(i) ?: continue
      val kind = runCatching { CategoryKind.valueOf(obj.getString("kind")) }
        .getOrDefault(CategoryKind.EXPENSE)
      val parentId = if (obj.isNull("parentId")) null else obj.optString("parentId").takeIf { it.isNotBlank() }
      categories.add(
        Category(
          id = obj.getString("id"),
          name = obj.getString("name"),
          kind = kind,
          parentId = parentId,
        ),
      )
    }

    val transactions = mutableListOf<Transaction>()
    val transactionsArray = root.optJSONArray("transactions") ?: JSONArray()
    for (i in 0 until transactionsArray.length()) {
      val obj = transactionsArray.optJSONObject(i) ?: continue
      val type = runCatching { TransactionType.valueOf(obj.getString("type")) }
        .getOrDefault(TransactionType.EXPENSE)
      val toAccountId = if (obj.isNull("toAccountId")) null else obj.optString("toAccountId").takeIf { it.isNotBlank() }
      val categoryId = if (obj.isNull("categoryId")) null else obj.optString("categoryId").takeIf { it.isNotBlank() }
      transactions.add(
        Transaction(
          id = obj.getString("id"),
          type = type,
          amountCents = obj.getLong("amountCents"),
          accountId = obj.getString("accountId"),
          toAccountId = toAccountId,
          categoryId = categoryId,
          timestampEpochMillis = obj.getLong("timestampEpochMillis"),
          note = obj.optString("note", ""),
        ),
      )
    }

    val favorites = mutableListOf<FavoriteEntry>()
    val favoritesArray = root.optJSONArray("favorites") ?: JSONArray()
    for (i in 0 until favoritesArray.length()) {
      val obj = favoritesArray.optJSONObject(i) ?: continue
      val id = obj.optString("id", "").trim()
      val label = obj.optString("label", "").trim()
      val accountId = obj.optString("accountId", "").trim()
      if (id.isEmpty() || label.isEmpty() || accountId.isEmpty()) continue
      val type = runCatching { TransactionType.valueOf(obj.getString("type")) }
        .getOrDefault(TransactionType.EXPENSE)
      val toAccountId = if (obj.isNull("toAccountId")) null else obj.optString("toAccountId").takeIf { it.isNotBlank() }
      val categoryId = if (obj.isNull("categoryId")) null else obj.optString("categoryId").takeIf { it.isNotBlank() }
      val amountCents = obj.optLong("amountCents", 0L)
      if (amountCents <= 0L) continue
      favorites.add(
        FavoriteEntry(
          id = id,
          label = label,
          type = type,
          accountId = accountId,
          toAccountId = if (type == TransactionType.TRANSFER) toAccountId else null,
          categoryId = if (type == TransactionType.TRANSFER) null else categoryId,
          amountCents = amountCents,
          note = obj.optString("note", ""),
          sortOrder = obj.optInt("sortOrder", i),
        ),
      )
    }

    val dmzItems = decodeDmzItemsLenient(root.optJSONArray("dmzItems"))
    val tallyEntries = decodeTallyRecordsLenient(root)
    val notificationRules = decodeNotificationRulesLenient(root.optJSONArray("notificationRules"))
    val caughtNotifications = decodeCaughtNotificationsLenient(root.optJSONArray("caughtNotifications"))
    val watchtowerHistory = decodeWatchtowerHistoryLenient(root.optJSONArray("watchtowerHistory"))

    val schemaVersion = root.optInt("schemaVersion", 1)
    val shouldResetCategories = schemaVersion < SCHEMA_VERSION

    return BudgetData(
      accounts = accounts,
      categories = if (shouldResetCategories) emptyList() else categories,
      transactions = if (shouldResetCategories) transactions.map { it.copy(categoryId = null) } else transactions,
      settings = settings,
      favorites = (if (shouldResetCategories) favorites.map { it.copy(categoryId = null) } else favorites).sortedBy { it.sortOrder },
      dmzItems = if (shouldResetCategories) dmzItems.map { it.copy(categoryId = null) } else dmzItems,
      tallyEntries = tallyEntries,
      notificationRules = if (shouldResetCategories) notificationRules.map { it.copy(defaultCategoryId = null) } else notificationRules,
      caughtNotifications = if (shouldResetCategories) caughtNotifications.map { it.copy(defaultCategoryId = null) } else caughtNotifications,
      watchtowerHistory = watchtowerHistory,
    )
  }

  /**
   * Decodes grouped per-YearMonth `"tallyMonths"` records when present, or migrates legacy flat
   * `"tallyEntries"` JSON seamlessly. If the tally payload is malformed or incompatible, resets
   * tally state cleanly to empty without crashing or affecting live budget data.
   */
  private fun decodeTallyRecordsLenient(root: JSONObject): List<TallyEntry> {
    return runCatching {
      if (root.has("tallyMonths") && !root.isNull("tallyMonths")) {
        val monthsArray = root.optJSONArray("tallyMonths") ?: return@runCatching emptyList()
        val entries = mutableListOf<TallyEntry>()
        val seenIds = mutableSetOf<String>()
        for (i in 0 until monthsArray.length()) {
          val monthObj = monthsArray.optJSONObject(i) ?: continue
          val yearMonth = monthObj.optString("yearMonth", "").trim()
          if (TallyEngine.parseYearMonthKey(yearMonth) == null) continue
          val monthEntriesArray = monthObj.optJSONArray("entries") ?: continue
          for (j in 0 until monthEntriesArray.length()) {
            val obj = monthEntriesArray.optJSONObject(j) ?: continue
            val id = obj.optString("id", "").trim()
            if (id.isEmpty() || !seenIds.add(id)) continue
            val amountCents = obj.optLong("amountCents", 0L)
            if (amountCents <= 0L) continue
            val timestampEpochMillis = obj.optLong("timestampEpochMillis", 0L)
            entries.add(
              TallyEntry(
                id = id,
                yearMonth = yearMonth,
                amountCents = amountCents,
                timestampEpochMillis = timestampEpochMillis,
              ),
            )
          }
        }
        entries
      } else {
        decodeLegacyTallyEntriesLenient(root.optJSONArray("tallyEntries"))
      }
    }.getOrDefault(emptyList())
  }

  private fun decodeLegacyTallyEntriesLenient(array: JSONArray?): List<TallyEntry> {
    if (array == null) return emptyList()
    val entries = mutableListOf<TallyEntry>()
    val seenIds = mutableSetOf<String>()
    for (i in 0 until array.length()) {
      val obj = array.optJSONObject(i) ?: continue
      val id = obj.optString("id", "").trim()
      val yearMonth = obj.optString("yearMonth", "").trim()
      if (id.isEmpty() || !seenIds.add(id) || TallyEngine.parseYearMonthKey(yearMonth) == null) continue
      val amountCents = obj.optLong("amountCents", 0L)
      if (amountCents <= 0L) continue
      val timestampEpochMillis = obj.optLong("timestampEpochMillis", 0L)
      entries.add(
        TallyEntry(
          id = id,
          yearMonth = yearMonth,
          amountCents = amountCents,
          timestampEpochMillis = timestampEpochMillis,
        ),
      )
    }
    return entries
  }

  private fun decodeDmzItemsLenient(array: JSONArray?): List<DmzItem> {
    if (array == null) return emptyList()
    val items = mutableListOf<DmzItem>()
    for (i in 0 until array.length()) {
      val obj = array.optJSONObject(i) ?: continue
      val id = obj.optString("id", "").trim()
      val name = obj.optString("name", "").trim()
      val accountId = obj.optString("accountId", "").trim()
      if (id.isEmpty() || name.isEmpty() || accountId.isEmpty()) continue

      val type = runCatching { DmzItemType.valueOf(obj.getString("type")) }
        .getOrDefault(DmzItemType.BILL)
      val provider = obj.optString("provider", "").trim().ifEmpty {
        if (type == DmzItemType.BILL) "Bill" else "BNPL"
      }
      val categoryId = if (obj.isNull("categoryId")) null else obj.optString("categoryId").takeIf { it.isNotBlank() }
      val nextDueDate = runCatching { LocalDate.parse(obj.getString("nextDueDate")) }.getOrNull() ?: continue
      val anchorDate = runCatching { LocalDate.parse(obj.optString("anchorDate", "")) }.getOrNull() ?: nextDueDate
      val intervalCount = obj.optInt("intervalCount", 1).coerceAtLeast(1)
      val intervalUnit = runCatching { DmzIntervalUnit.valueOf(obj.getString("intervalUnit")) }
        .getOrDefault(DmzIntervalUnit.MONTHS)
      val baseAmountCents = obj.optLong("baseAmountCents", 0L)
      if (baseAmountCents <= 0L) continue
      val currentDueAmountCents = obj.optLong("currentDueAmountCents", baseAmountCents).coerceAtLeast(1L)
      val stackedCount = obj.optInt("stackedCount", 1).coerceAtLeast(1)
      val remainingCount = if (type == DmzItemType.BNPL) {
        if (obj.has("remainingCount") && !obj.isNull("remainingCount")) {
          obj.optInt("remainingCount", 1).coerceAtLeast(1)
        } else {
          1
        }
      } else {
        null
      }
      val remainingTotalCents = if (type == DmzItemType.BNPL) {
        if (obj.has("remainingTotalCents") && !obj.isNull("remainingTotalCents")) {
          obj.optLong("remainingTotalCents", currentDueAmountCents).coerceAtLeast(1L)
        } else {
          (baseAmountCents * (remainingCount ?: 1).toLong()).coerceAtLeast(currentDueAmountCents)
        }
      } else {
        null
      }
      val hasInterest = decodeLegacyHasInterest(obj, type)
      val customRegularPaymentCents = if (
        type == DmzItemType.BNPL &&
        obj.has("customRegularPaymentCents") &&
        !obj.isNull("customRegularPaymentCents")
      ) {
        obj.optLong("customRegularPaymentCents", 0L).takeIf { it > 0L }
      } else {
        null
      }

      items.add(
        DmzItem(
          id = id,
          type = type,
          name = name,
          provider = provider,
          accountId = accountId,
          categoryId = categoryId,
          anchorDate = anchorDate,
          nextDueDate = nextDueDate,
          intervalCount = intervalCount,
          intervalUnit = intervalUnit,
          baseAmountCents = baseAmountCents,
          currentDueAmountCents = currentDueAmountCents,
          stackedCount = stackedCount,
          remainingCount = remainingCount,
          remainingTotalCents = remainingTotalCents,
          hasInterest = hasInterest,
          customRegularPaymentCents = customRegularPaymentCents,
        ),
      )
    }
    return items
  }

  private fun decodeNotificationRulesLenient(array: JSONArray?): List<com.example.model.NotificationRule> {
    if (array == null) return emptyList()
    val rules = mutableListOf<com.example.model.NotificationRule>()
    for (i in 0 until array.length()) {
      val obj = array.optJSONObject(i) ?: continue
      val id = obj.optString("id", "").trim()
      if (id.isEmpty()) continue
      val actionType = runCatching { com.example.model.NotificationActionType.valueOf(obj.getString("actionType")) }
        .getOrDefault(com.example.model.NotificationActionType.EXPENSE)
      val containsFilters = mutableListOf<String>()
      val containsArray = obj.optJSONArray("containsFilters")
      if (containsArray != null) {
        for (j in 0 until containsArray.length()) {
          containsFilters.add(containsArray.getString(j))
        }
      }
      val excludesFilters = mutableListOf<String>()
      val excludesArray = obj.optJSONArray("excludesFilters")
      if (excludesArray != null) {
        for (j in 0 until excludesArray.length()) {
          excludesFilters.add(excludesArray.getString(j))
        }
      }
      val singlePackage = if (obj.isNull("packageName")) null else obj.optString("packageName").takeIf { it.isNotBlank() }
      val singleLabel = if (obj.isNull("appLabel")) null else obj.optString("appLabel").takeIf { it.isNotBlank() }
      val packageNames = mutableListOf<String>()
      val packageNamesArray = obj.optJSONArray("packageNames")
      if (packageNamesArray != null) {
        for (j in 0 until packageNamesArray.length()) {
          val pkg = packageNamesArray.optString(j, "").trim()
          if (pkg.isNotEmpty()) packageNames.add(pkg)
        }
      } else if (singlePackage != null) {
        packageNames.add(singlePackage)
      }
      val appLabels = mutableListOf<String>()
      val appLabelsArray = obj.optJSONArray("appLabels")
      if (appLabelsArray != null) {
        for (j in 0 until appLabelsArray.length()) {
          val lbl = appLabelsArray.optString(j, "").trim()
          if (lbl.isNotEmpty()) appLabels.add(lbl)
        }
      } else if (singleLabel != null) {
        appLabels.add(singleLabel)
      }
      rules.add(
        com.example.model.NotificationRule(
          id = id,
          enabled = obj.optBoolean("enabled", true),
          packageName = singlePackage ?: packageNames.firstOrNull(),
          appLabel = singleLabel ?: appLabels.firstOrNull(),
          packageNames = packageNames,
          appLabels = appLabels,
          containsFilters = containsFilters,
          excludesFilters = excludesFilters,
          requireDollarAmount = obj.optBoolean("requireDollarAmount", false),
          actionType = actionType,
          defaultAccountId = if (obj.isNull("defaultAccountId")) null else obj.optString("defaultAccountId").takeIf { it.isNotBlank() },
          defaultCategoryId = if (obj.isNull("defaultCategoryId")) null else obj.optString("defaultCategoryId").takeIf { it.isNotBlank() },
          createdAtMillis = obj.optLong("createdAtMillis", 0L),
        )
      )
    }
    return rules
  }

  private fun decodeWatchtowerHistoryLenient(array: JSONArray?): List<com.example.model.WatchtowerHistoryEntry> {
    if (array == null) return emptyList()
    val entries = mutableListOf<com.example.model.WatchtowerHistoryEntry>()
    val seenIds = mutableSetOf<String>()
    for (i in 0 until array.length()) {
      val obj = array.optJSONObject(i) ?: continue
      val id = obj.optString("id", "").trim()
      val pkg = obj.optString("packageName", "").trim()
      if (id.isEmpty() || pkg.isEmpty() || !seenIds.add(id)) continue
      val outcome = runCatching { com.example.model.WatchtowerOutcome.valueOf(obj.getString("outcome")) }
        .getOrDefault(com.example.model.WatchtowerOutcome.INBOX)
      if (outcome == com.example.model.WatchtowerOutcome.SKIPPED) continue
      val matchedRuleId = if (obj.isNull("matchedRuleId")) null else obj.optString("matchedRuleId").takeIf { it.isNotBlank() }
      val parsedAmount = if (obj.has("parsedAmount") && !obj.isNull("parsedAmount")) {
        obj.optDouble("parsedAmount").takeIf { it.isFinite() }
      } else {
        null
      }
      entries.add(
        com.example.model.WatchtowerHistoryEntry(
          id = id,
          packageName = pkg,
          appLabel = obj.optString("appLabel", "").trim().ifBlank { pkg },
          title = obj.optString("title", ""),
          body = obj.optString("body", ""),
          timestampMillis = obj.optLong("timestampMillis", 0L),
          matchedRuleId = matchedRuleId,
          outcome = outcome,
          parsedAmount = parsedAmount,
        )
      )
    }
    return entries.take(com.example.domain.WatchtowerRuleEngine.MAX_HISTORY_ENTRIES)
  }

  private fun decodeCaughtNotificationsLenient(array: JSONArray?): List<com.example.model.CaughtNotification> {
    if (array == null) return emptyList()
    val notifications = mutableListOf<com.example.model.CaughtNotification>()
    for (i in 0 until array.length()) {
      val obj = array.optJSONObject(i) ?: continue
      val id = obj.optString("id", "").trim()
      if (id.isEmpty()) continue
      val actionType = runCatching { com.example.model.NotificationActionType.valueOf(obj.getString("actionType")) }
        .getOrDefault(com.example.model.NotificationActionType.EXPENSE)
      val parsedAmount = if (obj.has("parsedAmount") && !obj.isNull("parsedAmount")) {
        obj.optDouble("parsedAmount").takeIf { it.isFinite() }
      } else {
        null
      }
      val origin = readOptionalEnum(
        obj,
        "origin",
        com.example.model.CaughtNotificationOrigin.RULE_INBOX,
      )
      val parkReason = if (obj.has("parkReason") && !obj.isNull("parkReason")) {
        obj.optString("parkReason", "").trim().takeIf { it.isNotEmpty() }
      } else {
        null
      }
      notifications.add(
        com.example.model.CaughtNotification(
          id = id,
          ruleId = obj.optString("ruleId", ""),
          packageName = obj.optString("packageName", ""),
          appLabel = obj.optString("appLabel", ""),
          rawTitle = obj.optString("rawTitle", ""),
          rawBody = obj.optString("rawBody", ""),
          parsedAmount = parsedAmount,
          suggestedLabel = obj.optString("suggestedLabel", ""),
          actionType = actionType,
          defaultAccountId = if (obj.isNull("defaultAccountId")) null else obj.optString("defaultAccountId").takeIf { it.isNotBlank() },
          defaultCategoryId = if (obj.isNull("defaultCategoryId")) null else obj.optString("defaultCategoryId").takeIf { it.isNotBlank() },
          timestampMillis = obj.optLong("timestampMillis", 0L),
          handled = obj.optBoolean("handled", false),
          origin = origin,
          parkReason = parkReason,
        )
      )
    }
    return notifications
  }

  fun exportJsonString(data: BudgetData): String = encodeBudgetData(data).toString(2)

  /**
   * Strictly validates an imported backup JSON string before touching local storage.
   * Ensures required structure, non-empty valid accounts, the 3 built-in parent categories,
   * and transaction references to existing accounts and categories.
   */
  fun parseAndValidateBackup(rawJson: String): BackupValidationResult {
    if (rawJson.isBlank()) {
      return BackupValidationResult.Invalid("Backup file is empty.")
    }
    val root = try {
      JSONObject(rawJson)
    } catch (_: Exception) {
      return BackupValidationResult.Invalid("File is not valid JSON.")
    }

    val settingsJson = root.optJSONObject("settings")
      ?: return BackupValidationResult.Invalid("Missing settings section.")
    val activeMonthKey = settingsJson.optString("activeMonthKey", "")
    if (!Regex("""^\d{4}-(0[1-9]|1[0-2])$""").matches(activeMonthKey)) {
      return BackupValidationResult.Invalid("Invalid active month key in settings.")
    }
    if (!settingsJson.has(LegacyWireNames.WANTS_KEEP_PERCENT)) {
      return BackupValidationResult.Invalid("Missing wantsKeepPercent in settings.")
    }
    val wantsKeepPercent = try {
      settingsJson.getInt(LegacyWireNames.WANTS_KEEP_PERCENT)
    } catch (_: Exception) {
      return BackupValidationResult.Invalid("Invalid wantsKeepPercent value.")
    }
    if (wantsKeepPercent !in 0..100) {
      return BackupValidationResult.Invalid("wantsKeepPercent must be between 0 and 100.")
    }
    val onboardingComplete = settingsJson.optBoolean("onboardingComplete", true)
    val themeMode = readThemeMode(settingsJson)
    val accentPreset = readAccentPreset(settingsJson)
    val cardStyle = readOptionalEnum(settingsJson, "cardStyle", CardStyle.MINIMAL)
    val cornerStyle = readOptionalEnum(settingsJson, "cornerStyle", CornerStyle.BALANCED)
    val amountFontStyle = readOptionalEnum(settingsJson, "amountFontStyle", AmountFontStyle.TABULAR_MONO)
    val dmzAlertsEnabled = settingsJson.optBoolean("dmzAlertsEnabled", false)
    val dmzAlertThreeDaysBefore = settingsJson.optBoolean("dmzAlertThreeDaysBefore", true)
    val dmzAlertDayOf = settingsJson.optBoolean("dmzAlertDayOf", true)
    val dmzAlertHour = settingsJson.optInt("dmzAlertHour", 9).coerceIn(0, 23)
    val dmzAlertMinute = settingsJson.optInt("dmzAlertMinute", 0).coerceIn(0, 59)
    val navPillMode = readOptionalEnum(settingsJson, "navPillMode", NavPillMode.ACTIVE_EXPANDED)

    val accountsArray = root.optJSONArray("accounts")
      ?: return BackupValidationResult.Invalid("Missing accounts list.")
    if (accountsArray.length() == 0) {
      return BackupValidationResult.Invalid("Backup must contain at least one account.")
    }
    if (accountsArray.length() > MAX_ACCOUNTS) {
      return BackupValidationResult.Invalid("Backup cannot contain more than $MAX_ACCOUNTS accounts.")
    }

    val accounts = mutableListOf<Account>()
    val accountIds = mutableSetOf<String>()
    for (i in 0 until accountsArray.length()) {
      val obj = accountsArray.optJSONObject(i)
        ?: return BackupValidationResult.Invalid("Invalid account entry at index $i.")
      val id = obj.optString("id", "").trim()
      val name = obj.optString("name", "").trim()
      if (id.isEmpty() || name.isEmpty()) {
        return BackupValidationResult.Invalid("Account at index $i is missing id or name.")
      }
      if (!accountIds.add(id)) {
        return BackupValidationResult.Invalid("Duplicate account id found: $id.")
      }
      val role = try {
        AccountRole.valueOf(obj.getString("role"))
      } catch (_: Exception) {
        return BackupValidationResult.Invalid("Invalid account role for '$name'.")
      }
      val currentBalance = readStrictLong(obj, "currentBalanceCents")
        ?: return BackupValidationResult.Invalid("Invalid balance for account '$name'.")
      val startBalance = if (obj.has("startOfMonthBalanceCents")) {
        readStrictLong(obj, "startOfMonthBalanceCents")
          ?: return BackupValidationResult.Invalid("Invalid start-of-month balance for '$name'.")
      } else {
        currentBalance
      }
      val inflow = if (obj.has("monthInflowCents")) {
        readStrictLong(obj, "monthInflowCents")
          ?: return BackupValidationResult.Invalid("Invalid month inflow for '$name'.")
      } else {
        currentBalance
      }
      if (currentBalance < 0L) {
        return BackupValidationResult.Invalid("Account '$name' has a negative balance.")
      }
      accounts.add(
        Account(
          id = id,
          name = name,
          role = role,
          currentBalanceCents = currentBalance,
          startOfMonthBalanceCents = startBalance,
          monthInflowCents = inflow,
        ),
      )
    }

    val categoriesArray = root.optJSONArray("categories")
      ?: return BackupValidationResult.Invalid("Missing categories list.")
    val categories = mutableListOf<Category>()
    val categoryIds = mutableSetOf<String>()
    for (i in 0 until categoriesArray.length()) {
      val obj = categoriesArray.optJSONObject(i)
        ?: return BackupValidationResult.Invalid("Invalid category entry at index $i.")
      val id = obj.optString("id", "").trim()
      val name = obj.optString("name", "").trim()
      if (id.isEmpty() || name.isEmpty()) {
        return BackupValidationResult.Invalid("Category at index $i is missing id or name.")
      }
      if (!categoryIds.add(id)) {
        return BackupValidationResult.Invalid("Duplicate category id found: $id.")
      }
      val kind = try {
        CategoryKind.valueOf(obj.getString("kind"))
      } catch (_: Exception) {
        return BackupValidationResult.Invalid("Invalid category kind for '$name'.")
      }
      val parentId = if (obj.isNull("parentId")) null else obj.optString("parentId").takeIf { it.isNotBlank() }
      categories.add(
        Category(
          id = id,
          name = name,
          kind = kind,
          parentId = parentId,
        ),
      )
    }

    // Verify all 3 built-in parent categories exist with exact expected roles
    val expectedParents = mapOf(
      LegacyWireNames.CAT_NEEDS to CategoryKind.EXPENSE,
      LegacyWireNames.CAT_WANTS to CategoryKind.EXPENSE,
      "cat_income" to CategoryKind.INCOME,
    )
    for ((parentId, expectedKind) in expectedParents) {
      val match = categories.firstOrNull { it.id == parentId }
      if (match == null || match.parentId != null || match.kind != expectedKind) {
        return BackupValidationResult.Invalid("Backup is missing required parent category '$parentId'.")
      }
    }

    val transactionsArray = root.optJSONArray("transactions")
      ?: return BackupValidationResult.Invalid("Missing transactions list.")
    val transactions = mutableListOf<Transaction>()
    val txIds = mutableSetOf<String>()
    for (i in 0 until transactionsArray.length()) {
      val obj = transactionsArray.optJSONObject(i)
        ?: return BackupValidationResult.Invalid("Invalid transaction at index $i.")
      val id = obj.optString("id", "").trim()
      if (id.isEmpty() || !txIds.add(id)) {
        return BackupValidationResult.Invalid("Invalid or duplicate transaction id at index $i.")
      }
      val type = try {
        TransactionType.valueOf(obj.getString("type"))
      } catch (_: Exception) {
        return BackupValidationResult.Invalid("Invalid transaction type for '$id'.")
      }
      val amountCents = readStrictLong(obj, "amountCents")
        ?: return BackupValidationResult.Invalid("Invalid amount for transaction '$id'.")
      if (amountCents <= 0L) {
        return BackupValidationResult.Invalid("Transaction '$id' must have a positive amount.")
      }
      val accountId = obj.optString("accountId", "").trim()
      if (accountId !in accountIds) {
        return BackupValidationResult.Invalid("Transaction '$id' references unknown account '$accountId'.")
      }
      val toAccountId = if (obj.isNull("toAccountId")) null else obj.optString("toAccountId").takeIf { it.isNotBlank() }
      if (type == TransactionType.TRANSFER) {
        if (toAccountId == null || toAccountId !in accountIds || toAccountId == accountId) {
          return BackupValidationResult.Invalid("Transfer '$id' has invalid destination account.")
        }
      }
      val categoryId = if (obj.isNull("categoryId")) null else obj.optString("categoryId").takeIf { it.isNotBlank() }
      if (categoryId != null && categoryId !in categoryIds) {
        return BackupValidationResult.Invalid("Transaction '$id' references unknown category '$categoryId'.")
      }
      val timestamp = readStrictLong(obj, "timestampEpochMillis")
        ?: return BackupValidationResult.Invalid("Invalid timestamp for transaction '$id'.")
      val note = obj.optString("note", "")

      transactions.add(
        Transaction(
          id = id,
          type = type,
          amountCents = amountCents,
          accountId = accountId,
          toAccountId = if (type == TransactionType.TRANSFER) toAccountId else null,
          categoryId = if (type == TransactionType.TRANSFER) null else categoryId,
          timestampEpochMillis = timestamp,
          note = note,
        ),
      )
    }

    // Optional favorites section (legacy backups omitting "favorites" load cleanly as empty list)
    val favorites = mutableListOf<FavoriteEntry>()
    if (root.has("favorites") && !root.isNull("favorites")) {
      val favoritesArray = root.optJSONArray("favorites")
        ?: return BackupValidationResult.Invalid("Invalid favorites list.")
      val favIds = mutableSetOf<String>()
      for (i in 0 until favoritesArray.length()) {
        val obj = favoritesArray.optJSONObject(i)
          ?: return BackupValidationResult.Invalid("Invalid favorite entry at index $i.")
        val id = obj.optString("id", "").trim()
        if (id.isEmpty() || !favIds.add(id)) {
          return BackupValidationResult.Invalid("Invalid or duplicate favorite id at index $i.")
        }
        val label = obj.optString("label", "").trim()
        if (label.isEmpty()) {
          return BackupValidationResult.Invalid("Favorite '$id' is missing a label.")
        }
        val type = try {
          TransactionType.valueOf(obj.getString("type"))
        } catch (_: Exception) {
          return BackupValidationResult.Invalid("Invalid transaction type for favorite '$label'.")
        }
        val amountCents = readStrictLong(obj, "amountCents")
          ?: return BackupValidationResult.Invalid("Invalid amount for favorite '$label'.")
        if (amountCents <= 0L) {
          return BackupValidationResult.Invalid("Favorite '$label' must have a positive amount.")
        }
        val accountId = obj.optString("accountId", "").trim()
        if (accountId !in accountIds) {
          return BackupValidationResult.Invalid("Favorite '$label' references unknown account '$accountId'.")
        }
        val toAccountId = if (obj.isNull("toAccountId")) null else obj.optString("toAccountId").takeIf { it.isNotBlank() }
        if (type == TransactionType.TRANSFER) {
          if (toAccountId == null || toAccountId !in accountIds || toAccountId == accountId) {
            return BackupValidationResult.Invalid("Transfer favorite '$label' has invalid destination account.")
          }
        }
        val categoryId = if (obj.isNull("categoryId")) null else obj.optString("categoryId").takeIf { it.isNotBlank() }
        if (categoryId != null && categoryId !in categoryIds) {
          return BackupValidationResult.Invalid("Favorite '$label' references unknown category '$categoryId'.")
        }
        val note = obj.optString("note", "")
        val sortOrder = obj.optInt("sortOrder", i)
        favorites.add(
          FavoriteEntry(
            id = id,
            label = label,
            type = type,
            accountId = accountId,
            toAccountId = if (type == TransactionType.TRANSFER) toAccountId else null,
            categoryId = if (type == TransactionType.TRANSFER) null else categoryId,
            amountCents = amountCents,
            note = note,
            sortOrder = sortOrder,
          ),
        )
      }
    }

    // Optional dmzItems section (legacy backups omitting "dmzItems" load cleanly as empty list)
    val dmzItems = mutableListOf<DmzItem>()
    if (root.has("dmzItems") && !root.isNull("dmzItems")) {
      val dmzArray = root.optJSONArray("dmzItems")
        ?: return BackupValidationResult.Invalid("Invalid DMZ items list.")
      val dmzIds = mutableSetOf<String>()
      for (i in 0 until dmzArray.length()) {
        val obj = dmzArray.optJSONObject(i)
          ?: return BackupValidationResult.Invalid("Invalid DMZ item at index $i.")
        val id = obj.optString("id", "").trim()
        if (id.isEmpty() || !dmzIds.add(id)) {
          return BackupValidationResult.Invalid("Invalid or duplicate DMZ item id at index $i.")
        }
        val name = obj.optString("name", "").trim()
        if (name.isEmpty()) {
          return BackupValidationResult.Invalid("DMZ item '$id' is missing a name.")
        }
        val type = try {
          DmzItemType.valueOf(obj.getString("type"))
        } catch (_: Exception) {
          return BackupValidationResult.Invalid("Invalid type for DMZ item '$name'.")
        }
        val provider = obj.optString("provider", "").trim().ifEmpty {
          if (type == DmzItemType.BILL) "Bill" else "BNPL"
        }
        val accountId = obj.optString("accountId", "").trim()
        if (accountId !in accountIds) {
          return BackupValidationResult.Invalid("DMZ item '$name' references unknown account '$accountId'.")
        }
        val categoryId = if (obj.isNull("categoryId")) null else obj.optString("categoryId").takeIf { it.isNotBlank() }
        if (categoryId != null && categoryId !in categoryIds) {
          return BackupValidationResult.Invalid("DMZ item '$name' references unknown category '$categoryId'.")
        }
        val nextDueDate = runCatching { LocalDate.parse(obj.getString("nextDueDate")) }.getOrNull()
          ?: return BackupValidationResult.Invalid("Invalid nextDueDate for DMZ item '$name'.")
        val anchorDate = runCatching { LocalDate.parse(obj.optString("anchorDate", "")) }.getOrNull() ?: nextDueDate
        val intervalCount = obj.optInt("intervalCount", 1)
        if (intervalCount < 1) {
          return BackupValidationResult.Invalid("Invalid intervalCount for DMZ item '$name'.")
        }
        val intervalUnit = try {
          DmzIntervalUnit.valueOf(obj.getString("intervalUnit"))
        } catch (_: Exception) {
          return BackupValidationResult.Invalid("Invalid intervalUnit for DMZ item '$name'.")
        }
        val baseAmountCents = readStrictLong(obj, "baseAmountCents")
          ?: return BackupValidationResult.Invalid("Invalid baseAmountCents for DMZ item '$name'.")
        if (baseAmountCents <= 0L) {
          return BackupValidationResult.Invalid("DMZ item '$name' must have a positive base amount.")
        }
        val currentDueAmountCents = readStrictLong(obj, "currentDueAmountCents")
          ?: return BackupValidationResult.Invalid("Invalid currentDueAmountCents for DMZ item '$name'.")
        if (currentDueAmountCents <= 0L) {
          return BackupValidationResult.Invalid("DMZ item '$name' must have a positive due amount.")
        }
        val stackedCount = obj.optInt("stackedCount", 1).coerceAtLeast(1)
        val remainingCount = if (type == DmzItemType.BNPL) {
          val rc = obj.optInt("remainingCount", -1)
          if (rc < 1) return BackupValidationResult.Invalid("BNPL item '$name' must have remainingCount >= 1.")
          rc
        } else {
          null
        }
        val remainingTotalCents = if (type == DmzItemType.BNPL) {
          val rt = readStrictLong(obj, "remainingTotalCents")
            ?: return BackupValidationResult.Invalid("BNPL item '$name' is missing remainingTotalCents.")
          if (rt <= 0L) return BackupValidationResult.Invalid("BNPL item '$name' must have positive remainingTotalCents.")
          rt
        } else {
          null
        }
        val hasInterest = decodeLegacyHasInterest(obj, type)
        val customRegularPaymentCents = if (
          type == DmzItemType.BNPL &&
          obj.has("customRegularPaymentCents") &&
          !obj.isNull("customRegularPaymentCents")
        ) {
          val custom = readStrictLong(obj, "customRegularPaymentCents")
            ?: return BackupValidationResult.Invalid("Invalid customRegularPaymentCents for DMZ item '$name'.")
          if (custom <= 0L) {
            return BackupValidationResult.Invalid("BNPL item '$name' must have positive customRegularPaymentCents.")
          }
          custom
        } else {
          null
        }
        dmzItems.add(
          DmzItem(
            id = id,
            type = type,
            name = name,
            provider = provider,
            accountId = accountId,
            categoryId = categoryId,
            anchorDate = anchorDate,
            nextDueDate = nextDueDate,
            intervalCount = intervalCount,
            intervalUnit = intervalUnit,
            baseAmountCents = baseAmountCents,
            currentDueAmountCents = currentDueAmountCents,
            stackedCount = stackedCount,
            remainingCount = remainingCount,
            remainingTotalCents = remainingTotalCents,
            hasInterest = hasInterest,
            customRegularPaymentCents = customRegularPaymentCents,
          ),
        )
      }
    }

    // Optional grouped tallyMonths section (or legacy flat tallyEntries section)
    val tallyEntries = mutableListOf<TallyEntry>()
    if (root.has("tallyMonths") && !root.isNull("tallyMonths")) {
      val monthsArray = root.optJSONArray("tallyMonths")
        ?: return BackupValidationResult.Invalid("Invalid tally months list.")
      val seenMonths = mutableSetOf<String>()
      val tallyIds = mutableSetOf<String>()
      for (i in 0 until monthsArray.length()) {
        val monthObj = monthsArray.optJSONObject(i)
          ?: return BackupValidationResult.Invalid("Invalid tally month entry at index $i.")
        val yearMonth = monthObj.optString("yearMonth", "").trim()
        if (TallyEngine.parseYearMonthKey(yearMonth) == null || !seenMonths.add(yearMonth)) {
          return BackupValidationResult.Invalid("Invalid or duplicate yearMonth in tallyMonths at index $i.")
        }
        val monthEntriesArray = monthObj.optJSONArray("entries")
          ?: return BackupValidationResult.Invalid("Missing entries list for tally month '$yearMonth'.")
        for (j in 0 until monthEntriesArray.length()) {
          val obj = monthEntriesArray.optJSONObject(j)
            ?: return BackupValidationResult.Invalid("Invalid tally entry in '$yearMonth' at index $j.")
          val id = obj.optString("id", "").trim()
          if (id.isEmpty() || !tallyIds.add(id)) {
            return BackupValidationResult.Invalid("Invalid or duplicate tally entry id in '$yearMonth' at index $j.")
          }
          val amountCents = readStrictLong(obj, "amountCents")
            ?: return BackupValidationResult.Invalid("Invalid amount for tally entry '$id'.")
          if (amountCents <= 0L) {
            return BackupValidationResult.Invalid("Tally entry '$id' must have a positive amount.")
          }
          val timestampEpochMillis = readStrictLong(obj, "timestampEpochMillis")
            ?: return BackupValidationResult.Invalid("Invalid timestamp for tally entry '$id'.")
          tallyEntries.add(
            TallyEntry(
              id = id,
              yearMonth = yearMonth,
              amountCents = amountCents,
              timestampEpochMillis = timestampEpochMillis,
            ),
          )
        }
      }
    } else if (root.has("tallyEntries") && !root.isNull("tallyEntries")) {
      val tallyArray = root.optJSONArray("tallyEntries")
        ?: return BackupValidationResult.Invalid("Invalid tally entries list.")
      val tallyIds = mutableSetOf<String>()
      for (i in 0 until tallyArray.length()) {
        val obj = tallyArray.optJSONObject(i)
          ?: return BackupValidationResult.Invalid("Invalid tally entry at index $i.")
        val id = obj.optString("id", "").trim()
        if (id.isEmpty() || !tallyIds.add(id)) {
          return BackupValidationResult.Invalid("Invalid or duplicate tally entry id at index $i.")
        }
        val yearMonth = obj.optString("yearMonth", "").trim()
        if (TallyEngine.parseYearMonthKey(yearMonth) == null) {
          return BackupValidationResult.Invalid("Invalid yearMonth for tally entry '$id'.")
        }
        val amountCents = readStrictLong(obj, "amountCents")
          ?: return BackupValidationResult.Invalid("Invalid amount for tally entry '$id'.")
        if (amountCents <= 0L) {
          return BackupValidationResult.Invalid("Tally entry '$id' must have a positive amount.")
        }
        val timestampEpochMillis = readStrictLong(obj, "timestampEpochMillis")
          ?: return BackupValidationResult.Invalid("Invalid timestamp for tally entry '$id'.")
        tallyEntries.add(
          TallyEntry(
            id = id,
            yearMonth = yearMonth,
            amountCents = amountCents,
            timestampEpochMillis = timestampEpochMillis,
          ),
        )
      }
    }

    val notificationRules = decodeNotificationRulesLenient(root.optJSONArray("notificationRules"))
    val caughtNotifications = decodeCaughtNotificationsLenient(root.optJSONArray("caughtNotifications"))
    val watchtowerHistory = decodeWatchtowerHistoryLenient(root.optJSONArray("watchtowerHistory"))

    return BackupValidationResult.Valid(
      BudgetData(
        accounts = accounts,
        categories = categories,
        transactions = transactions,
        settings = AppSettings(
          onboardingComplete = onboardingComplete,
          activeMonthKey = activeMonthKey,
          wantsKeepPercent = wantsKeepPercent,
          themeMode = themeMode,
          accentPreset = accentPreset,
          cardStyle = cardStyle,
          cornerStyle = cornerStyle,
          amountFontStyle = amountFontStyle,
          dmzAlertsEnabled = dmzAlertsEnabled,
          dmzAlertThreeDaysBefore = dmzAlertThreeDaysBefore,
          dmzAlertDayOf = dmzAlertDayOf,
          dmzAlertHour = dmzAlertHour,
          dmzAlertMinute = dmzAlertMinute,
          navPillMode = navPillMode,
          masterNotificationToggle = settingsJson.optBoolean("masterNotificationToggle", true),
          watchtowerMatchNotificationMode = readOptionalEnum(
            settingsJson,
            "watchtowerMatchNotificationMode",
            WatchtowerMatchNotificationMode.SHOW,
          ),
          watchtowerAlertSoundEnabled = settingsJson.optBoolean("watchtowerAlertSoundEnabled", false),
        ),
        favorites = favorites.sortedBy { it.sortOrder },
        dmzItems = dmzItems,
        tallyEntries = tallyEntries,
        notificationRules = notificationRules,
        caughtNotifications = caughtNotifications,
        watchtowerHistory = watchtowerHistory,
      ),
    )
  }

  private fun decodeLegacyHasInterest(obj: JSONObject, type: DmzItemType): Boolean {
    if (type != DmzItemType.BNPL) return false
    if (obj.optBoolean("hasInterest", false)) return true
    val legacyKeys = listOf("aprPercent", "apr", "apy")
    for (key in legacyKeys) {
      if (!obj.has(key) || obj.isNull(key)) continue
      val parsed = when (val raw = obj.opt(key)) {
        is Number -> raw.toDouble()
        is String -> raw.trim().toDoubleOrNull()
        else -> null
      }
      if (parsed != null && parsed.isFinite() && parsed > 0.0) {
        return true
      }
    }
    return false
  }

  private inline fun <reified T : Enum<T>> readOptionalEnum(
    obj: JSONObject?,
    key: String,
    default: T,
  ): T {
    if (obj == null || !obj.has(key) || obj.isNull(key)) return default
    val raw = obj.optString(key, "").trim()
    return if (raw.isEmpty()) default else runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
  }

  private fun readThemeMode(settingsJson: JSONObject?): ThemeMode {
    if (settingsJson == null || !settingsJson.has("themeMode") || settingsJson.isNull("themeMode")) {
      return ThemeMode.OLED_BLACK
    }
    val raw = settingsJson.optString("themeMode", "").trim()
    if (raw.isEmpty() || raw.equals("SYSTEM", ignoreCase = true)) {
      return ThemeMode.OLED_BLACK
    }
    return runCatching { ThemeMode.valueOf(raw) }.getOrDefault(ThemeMode.OLED_BLACK)
  }

  private fun readAccentPreset(settingsJson: JSONObject?): AccentPreset =
    readOptionalEnum(settingsJson, "accentPreset", AccentPreset.EMERALD).resolvedForUi()

  private fun readStrictLong(obj: JSONObject, key: String): Long? {
    if (!obj.has(key) || obj.isNull(key)) return null
    val raw = obj.get(key)
    return when (raw) {
      is Long -> raw
      is Int -> raw.toLong()
      is Number -> {
        val d = raw.toDouble()
        if (d % 1.0 == 0.0 && d >= Long.MIN_VALUE && d <= Long.MAX_VALUE) d.toLong() else null
      }
      else -> null
    }
  }

  companion object {
    const val DEFAULT_FILE_NAME = "cadence_budget.json"
    const val MAX_ACCOUNTS = 2
    private const val SCHEMA_VERSION = 2
    private val GLOBAL_IO_LOCK = Any()

    fun fileLastModifiedMillis(
      context: Context,
      fileName: String = DEFAULT_FILE_NAME,
    ): Long {
      val file = File(context.applicationContext.filesDir, fileName)
      return if (file.exists()) file.lastModified() else 0L
    }
  }
}

sealed interface BackupValidationResult {
  data class Valid(val data: BudgetData) : BackupValidationResult
  data class Invalid(val reason: String) : BackupValidationResult
}
