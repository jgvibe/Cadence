package com.example.data

import android.content.Context
import com.example.domain.BudgetMathCalculator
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
import com.example.model.FavoriteEntry
import com.example.model.StarterCategories
import com.example.model.ThemeMode
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.widget.WidgetUpdater
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class LocalJsonRepository(
  private val storageDir: File,
  private val fileName: String = DEFAULT_FILE_NAME,
  private val onDataChanged: (() -> Unit)? = null,
) {

  constructor(context: Context) : this(
    storageDir = context.applicationContext.filesDir,
    onDataChanged = { WidgetUpdater.refresh(context.applicationContext) },
  )

  private val ioLock = Any()

  private val dataFile: File
    get() = File(storageDir, fileName)

  private val tempFile: File
    get() = File(storageDir, "$fileName.tmp")

  fun loadSync(): BudgetData = synchronized(ioLock) {
    if (!dataFile.exists()) {
      return@synchronized defaultBudgetData()
    }
    try {
      val jsonText = dataFile.readText(Charsets.UTF_8)
      val root = JSONObject(jsonText)
      decodeBudgetData(root)
    } catch (_: Exception) {
      defaultBudgetData()
    }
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
        decodeBudgetData(root)
      } catch (_: Exception) {
        val fallback = defaultBudgetData()
        saveInternal(fallback)
        fallback
      }
    }
  }

  suspend fun save(data: BudgetData) = withContext(Dispatchers.IO) {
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
        put("wantsKeepPercent", data.settings.wantsKeepPercent.coerceIn(0, 100))
        put("themeMode", data.settings.themeMode.name)
        put("accentPreset", data.settings.accentPreset.name)
        put("cardStyle", data.settings.cardStyle.name)
        put("cornerStyle", data.settings.cornerStyle.name)
        put("amountFontStyle", data.settings.amountFontStyle.name)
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
  }

  internal fun decodeBudgetData(root: JSONObject): BudgetData {
    val settingsJson = root.optJSONObject("settings")
    val settings = AppSettings(
      onboardingComplete = settingsJson?.optBoolean("onboardingComplete", false) ?: false,
      activeMonthKey = settingsJson?.optString("activeMonthKey")
        ?.takeIf { it.isNotBlank() }
        ?: BudgetMathCalculator.currentMonthKey(),
      wantsKeepPercent = (settingsJson?.optInt("wantsKeepPercent", 20) ?: 20).coerceIn(0, 100),
      themeMode = readOptionalEnum(settingsJson, "themeMode", ThemeMode.OLED_BLACK),
      accentPreset = readOptionalEnum(settingsJson, "accentPreset", AccentPreset.EMERALD),
      cardStyle = readOptionalEnum(settingsJson, "cardStyle", CardStyle.MINIMAL),
      cornerStyle = readOptionalEnum(settingsJson, "cornerStyle", CornerStyle.BALANCED),
      amountFontStyle = readOptionalEnum(settingsJson, "amountFontStyle", AmountFontStyle.TABULAR_MONO),
    )

    val accounts = mutableListOf<Account>()
    val accountsArray = root.optJSONArray("accounts") ?: JSONArray()
    for (i in 0 until accountsArray.length()) {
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

    return BudgetData(
      accounts = accounts,
      categories = if (categories.isEmpty()) StarterCategories.defaults() else categories,
      transactions = transactions,
      settings = settings,
      favorites = favorites.sortedBy { it.sortOrder },
    )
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
    if (!settingsJson.has("wantsKeepPercent")) {
      return BackupValidationResult.Invalid("Missing wantsKeepPercent in settings.")
    }
    val wantsKeepPercent = try {
      settingsJson.getInt("wantsKeepPercent")
    } catch (_: Exception) {
      return BackupValidationResult.Invalid("Invalid wantsKeepPercent value.")
    }
    if (wantsKeepPercent !in 0..100) {
      return BackupValidationResult.Invalid("wantsKeepPercent must be between 0 and 100.")
    }
    val onboardingComplete = settingsJson.optBoolean("onboardingComplete", true)
    val themeMode = readOptionalEnum(settingsJson, "themeMode", ThemeMode.OLED_BLACK)
    val accentPreset = readOptionalEnum(settingsJson, "accentPreset", AccentPreset.EMERALD)
    val cardStyle = readOptionalEnum(settingsJson, "cardStyle", CardStyle.MINIMAL)
    val cornerStyle = readOptionalEnum(settingsJson, "cornerStyle", CornerStyle.BALANCED)
    val amountFontStyle = readOptionalEnum(settingsJson, "amountFontStyle", AmountFontStyle.TABULAR_MONO)

    val accountsArray = root.optJSONArray("accounts")
      ?: return BackupValidationResult.Invalid("Missing accounts list.")
    if (accountsArray.length() == 0) {
      return BackupValidationResult.Invalid("Backup must contain at least one account.")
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
      "cat_needs" to CategoryKind.EXPENSE,
      "cat_wants" to CategoryKind.EXPENSE,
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
        ),
        favorites = favorites.sortedBy { it.sortOrder },
      ),
    )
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
    private const val SCHEMA_VERSION = 1
  }
}

sealed interface BackupValidationResult {
  data class Valid(val data: BudgetData) : BackupValidationResult
  data class Invalid(val reason: String) : BackupValidationResult
}
