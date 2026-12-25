package com.example.wear

import android.content.Context
import android.os.Build
import androidx.annotation.VisibleForTesting
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.toArgb
import com.example.alerts.DmzDataChangeBus
import com.example.data.LocalJsonRepository
import com.example.domain.BudgetEntryRules
import com.example.domain.BudgetMathCalculator
import com.example.domain.HistoryEngine
import com.example.domain.HistoryMutationResult
import com.example.domain.SaveTransactionResult
import com.example.island.CadenceIslandService
import com.example.model.AccentPreset
import com.example.model.AccountRole
import com.example.model.BudgetData
import com.example.model.ThemeMode
import com.example.model.TransactionType
import com.example.util.CurrencyFormatter
import com.example.widget.WidgetUpdater
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import android.net.Uri
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await

data class WearSafeToSpendPayload(
  val amount: Double,
  val formatted: String,
  val syncedAtMillis: Long,
  val amountCents: Long = 0L,
  val isConfigured: Boolean = false,
  val favoritesJson: String = "[]",
  val themeMode: String = ThemeMode.OLED_BLACK.name,
  val accentPreset: String = AccentPreset.EMERALD.name,
  val dynamicPrimaryArgb: Int? = null,
  val dynamicOnPrimaryArgb: Int? = null,
  val dynamicContainerArgb: Int? = null,
  val dynamicOnContainerArgb: Int? = null,
)

/**
 * Wear OS Data Layer publisher and v4.0 wrist entry processor for the phone app.
 * Publishes authoritative Safe to Spend snapshots to `/cadence/sts`, processes queued wrist
 * batches on `/cadence/entries` with idempotent `clientEntryId` deduplication and `$0.00`
 * overdraft protection, handles `/cadence/undo_entry` reversals/tombstones, and publishes
 * `/cadence/ack` reconciliation state.
 */
object WearSyncManager {

  const val CAPABILITY_PHONE_APP = "cadence_phone_app"
  const val CAPABILITY_WATCH_APP = "cadence_watch_app"

  const val PATH_STS = "/cadence/sts"
  const val PATH_REQUEST_SYNC = "/cadence/request_sync"
  const val PATH_PING = "/cadence/ping"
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

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val mutationLock = Any()

  @VisibleForTesting
  @Volatile
  internal var dataPusherOverride: (suspend (Context, WearSafeToSpendPayload) -> Unit)? = null

  @VisibleForTesting
  @Volatile
  internal var ackPusherOverride: (suspend (Context, WearAckPayload) -> Unit)? = null

  @VisibleForTesting
  @Volatile
  internal var asyncRunnerOverride: (((() -> Unit) -> Unit))? = null

  @VisibleForTesting
  @Volatile
  internal var todayProvider: () -> LocalDate = { LocalDate.now() }

  @VisibleForTesting
  @Volatile
  internal var zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() }

  @VisibleForTesting
  @Volatile
  internal var clockProvider: () -> Long = { System.currentTimeMillis() }

  data class PhonePeerSnapshot(
    val connectedNodeIds: List<String>,
    val capableWatchNodeIds: List<String>,
  ) {
    val targetNodeIds: List<String>
      get() = if (capableWatchNodeIds.isNotEmpty()) capableWatchNodeIds else connectedNodeIds
  }

  suspend fun inspectWatchPeers(context: Context): PhonePeerSnapshot {
    val appContext = context.applicationContext ?: context
    val connected = runCatching {
      Wearable.getNodeClient(appContext).connectedNodes.await().map { it.id }
    }.onFailure {
      WearSyncDiagnostics.warn("phone_get_connected_nodes_failed", error = it)
    }.getOrDefault(emptyList())

    val capable = runCatching {
      Wearable.getCapabilityClient(appContext)
        .getCapability(CAPABILITY_WATCH_APP, CapabilityClient.FILTER_REACHABLE)
        .await()
        .nodes
        .map { it.id }
    }.onFailure {
      WearSyncDiagnostics.warn("phone_get_watch_capability_failed", error = it)
    }.getOrDefault(emptyList())

    WearSyncDiagnostics.info(
      "phone_peer_state",
      "connected=${connected.size} capableWatch=${capable.size} pkg=${appContext.packageName}",
    )
    return PhonePeerSnapshot(
      connectedNodeIds = connected,
      capableWatchNodeIds = capable,
    )
  }

  fun computeSafeToSpendSnapshot(
    data: BudgetData,
    today: LocalDate = todayProvider(),
    zoneId: ZoneId = zoneIdProvider(),
    syncedAtMillis: Long = clockProvider(),
  ): WearSafeToSpendPayload {
    val isConfigured = data.settings.onboardingComplete && data.accounts.isNotEmpty()
    val cents = if (!isConfigured) {
      0L
    } else {
      val snapshot = BudgetMathCalculator.buildBriefSnapshot(
        data = data,
        today = today,
        zoneId = zoneId,
      )
      val hasWants = data.accounts.any { it.role == AccountRole.WANTS }
      if (hasWants) snapshot.wantsRemainingTodayCents else snapshot.combinedBalanceCents
    }
    val syncedFavorites = if (!isConfigured) {
      emptyList()
    } else {
      val accountsById = data.accounts.associateBy { it.id }
      data.favorites
        .sortedBy { it.sortOrder }
        .mapNotNull { fav ->
          if (fav.amountCents <= 0L || fav.type == TransactionType.TRANSFER) return@mapNotNull null
          val account = accountsById[fav.accountId] ?: return@mapNotNull null
          val direction = if (fav.type == TransactionType.INCOME) {
            WatchEntryDirection.INCOME
          } else {
            WatchEntryDirection.EXPENSE
          }
          val bucket = if (account.role == AccountRole.NEEDS) {
            WatchEntryBucket.NEEDS
          } else {
            WatchEntryBucket.WANTS
          }
          WearSyncedFavorite(
            id = fav.id,
            label = fav.label,
            direction = direction,
            bucket = bucket,
            amountCents = fav.amountCents,
          )
        }
    }

    return WearSafeToSpendPayload(
      amount = cents / 100.0,
      formatted = CurrencyFormatter.formatCad(cents),
      syncedAtMillis = syncedAtMillis,
      amountCents = cents,
      isConfigured = isConfigured,
      favoritesJson = WearSyncCodec.encodeFavoritesJson(syncedFavorites),
      themeMode = data.settings.themeMode.name,
      accentPreset = data.settings.accentPreset.resolvedForUi().name,
    )
  }

  private fun withResolvedDynamicAccent(
    appContext: Context,
    data: BudgetData,
    payload: WearSafeToSpendPayload,
  ): WearSafeToSpendPayload {
    if (
      data.settings.accentPreset != AccentPreset.DYNAMIC_WALLPAPER ||
      Build.VERSION.SDK_INT < Build.VERSION_CODES.S
    ) {
      return payload
    }
    val isDark = when (data.settings.themeMode) {
      ThemeMode.OLED_BLACK, ThemeMode.SOFT_DARK -> true
      ThemeMode.LIGHT -> false
    }
    val scheme = if (isDark) dynamicDarkColorScheme(appContext) else dynamicLightColorScheme(appContext)
    return payload.copy(
      dynamicPrimaryArgb = scheme.primary.toArgb(),
      dynamicOnPrimaryArgb = scheme.onPrimary.toArgb(),
      dynamicContainerArgb = scheme.primaryContainer.toArgb(),
      dynamicOnContainerArgb = scheme.onPrimaryContainer.toArgb(),
    )
  }

  suspend fun pushSafeToSpend(context: Context) {
    val appContext = context.applicationContext ?: context
    val data = runCatching {
      LocalJsonRepository(
        storageDir = appContext.filesDir,
        onDataChanged = null,
      ).loadSync()
    }.onFailure {
      WearSyncDiagnostics.error("phone_load_budget_for_sts_failed", error = it)
    }.getOrNull() ?: return

    val payload = withResolvedDynamicAccent(
      appContext = appContext,
      data = data,
      payload = computeSafeToSpendSnapshot(data = data),
    )
    publishSafeToSpendPayload(appContext, payload)
  }

  private suspend fun publishSafeToSpendPayload(
    appContext: Context,
    payload: WearSafeToSpendPayload,
  ) {
    val override = dataPusherOverride
    if (override != null) {
      runCatching { override(appContext, payload) }
        .onFailure { WearSyncDiagnostics.error("phone_sts_override_failed", error = it) }
      return
    }

    runCatching {
      val request = PutDataMapRequest.create(PATH_STS).apply {
        dataMap.putDouble(KEY_AMOUNT, payload.amount)
        dataMap.putLong(KEY_AMOUNT_CENTS, payload.amountCents)
        dataMap.putString(KEY_FORMATTED, payload.formatted)
        dataMap.putLong(KEY_SYNCED_AT_MILLIS, payload.syncedAtMillis)
        dataMap.putBoolean(KEY_IS_CONFIGURED, payload.isConfigured)
        dataMap.putString(KEY_FAVORITES_JSON, payload.favoritesJson)
        dataMap.putString(KEY_THEME_MODE, payload.themeMode)
        dataMap.putString(KEY_ACCENT_PRESET, payload.accentPreset)
        payload.dynamicPrimaryArgb?.let { dataMap.putInt(KEY_DYNAMIC_PRIMARY_ARGB, it) }
        payload.dynamicOnPrimaryArgb?.let { dataMap.putInt(KEY_DYNAMIC_ON_PRIMARY_ARGB, it) }
        payload.dynamicContainerArgb?.let { dataMap.putInt(KEY_DYNAMIC_CONTAINER_ARGB, it) }
        payload.dynamicOnContainerArgb?.let { dataMap.putInt(KEY_DYNAMIC_ON_CONTAINER_ARGB, it) }
      }.asPutDataRequest().setUrgent()
      Wearable.getDataClient(appContext).putDataItem(request).await()
      WearSyncDiagnostics.info(
        "phone_sts_published",
        "formatted=${payload.formatted} configured=${payload.isConfigured} at=${payload.syncedAtMillis}",
      )
    }.onFailure {
      WearSyncDiagnostics.error(
        "phone_sts_publish_failed",
        "formatted=${payload.formatted} pkg=${appContext.packageName}",
        it,
      )
    }
  }

  suspend fun pushAck(
    context: Context,
    ack: WearAckPayload,
  ) {
    val appContext = context.applicationContext ?: context
    val override = ackPusherOverride
    if (override != null) {
      runCatching { override(appContext, ack) }
        .onFailure { WearSyncDiagnostics.error("phone_ack_override_failed", error = it) }
      return
    }

    val ackJson = WearSyncCodec.encodeAckJson(ack)
    runCatching {
      val request = PutDataMapRequest.create(PATH_ACK).apply {
        dataMap.putStringArrayList(KEY_ACCEPTED_IDS, ArrayList(ack.acceptedIds))
        dataMap.putStringArrayList(KEY_REJECTED_IDS, ArrayList(ack.rejectedIds))
        dataMap.putStringArrayList(KEY_UNDONE_IDS, ArrayList(ack.undoneIds))
        dataMap.putLong(KEY_SYNCED_AT_MILLIS, ack.syncedAtMillis)
        dataMap.putString(KEY_ACK_JSON, ackJson)
      }.asPutDataRequest().setUrgent()
      Wearable.getDataClient(appContext).putDataItem(request).await()
      WearSyncDiagnostics.info(
        "phone_ack_published",
        "accepted=${ack.acceptedIds.size} rejected=${ack.rejectedIds.size} undone=${ack.undoneIds.size}",
      )
    }.onFailure {
      WearSyncDiagnostics.error("phone_ack_dataitem_failed", error = it)
    }
  }

  /**
   * Atomically ingests a batch of queued watch entries against [LocalJsonRepository], enforcing
   * idempotent `clientEntryId` deduplication and [BudgetMathCalculator.canApplyOutgoing] hard-floor
   * rules, then publishes updated `/cadence/sts` and `/cadence/ack`.
   */
  suspend fun processEntriesBatch(
    context: Context,
    entries: List<IncomingWatchEntry>,
  ): WearAckPayload {
    val appContext = context.applicationContext ?: context
    val nowMillis = clockProvider()
    val today = todayProvider()
    val zoneId = zoneIdProvider()

    data class BatchOutcome(
      val stsPayload: WearSafeToSpendPayload,
      val ackPayload: WearAckPayload,
      val mutatedData: Boolean,
    )

    val outcome = synchronized(mutationLock) {
      val repo = LocalJsonRepository(
        storageDir = appContext.filesDir,
        onDataChanged = null,
      )
      val ledgerStore = WearSyncLedgerStore(storageDir = appContext.filesDir)
      val ledger = ledgerStore.loadSync()
      val previewData = repo.loadSync()

      val isConfigured = previewData.settings.onboardingComplete && previewData.accounts.isNotEmpty()
      if (!isConfigured) {
        WearSyncDiagnostics.warn(
          "phone_entries_deferred_unconfigured",
          "count=${entries.size} onboarding=${previewData.settings.onboardingComplete} accounts=${previewData.accounts.size}",
        )
        // Leave entries unacknowledged so the watch retains its offline queue until phone setup completes.
        return@synchronized BatchOutcome(
          stsPayload = computeSafeToSpendSnapshot(previewData, today, zoneId, nowMillis),
          ackPayload = WearAckPayload(
            acceptedIds = emptyList(),
            rejectedIds = emptyList(),
            undoneIds = emptyList(),
            syncedAtMillis = nowMillis,
          ),
          mutatedData = false,
        )
      }

      val acceptedIds = mutableListOf<String>()
      val rejectedIds = mutableListOf<String>()
      val undoneIds = mutableListOf<String>()
      val seenInBatch = mutableSetOf<String>()
      var mutatedData = false
      var mutatedLedger = false
      var deferredUnconfigured = false

      var workingData = repo.mutateSync { loaded ->
      var batchData = loaded
      if (!batchData.settings.onboardingComplete || batchData.accounts.isEmpty()) {
        deferredUnconfigured = true
        return@mutateSync loaded
      }

      for (entry in entries) {
        val id = entry.clientEntryId.trim()
        if (id.isEmpty() || !seenInBatch.add(id)) continue

        if (id in ledger.undoneIds) {
          acceptedIds.add(id)
          undoneIds.add(id)
          continue
        }

        val alreadyInTransactions = batchData.transactions.any { it.id == id }
        if (id in ledger.appliedIds || alreadyInTransactions) {
          ledger.recordApplied(id)
          mutatedLedger = true
          acceptedIds.add(id)
          continue
        }

        if (entry.amountCents <= 0L) {
          rejectedIds.add(id)
          continue
        }

        val txType = if (entry.direction == WatchEntryDirection.INCOME) {
          TransactionType.INCOME
        } else {
          TransactionType.EXPENSE
        }

        val matchedFav = entry.favoriteId?.let { favId ->
          batchData.favorites.firstOrNull { it.id == favId && it.type == txType }
        }
        val favAccount = matchedFav?.let { fav ->
          batchData.accounts.firstOrNull { it.id == fav.accountId }
        }
        val targetAccount = favAccount ?: when (entry.bucket) {
          WatchEntryBucket.NEEDS ->
            batchData.accounts.firstOrNull { it.role == AccountRole.NEEDS }
              ?: batchData.accounts.firstOrNull { it.role == AccountRole.WANTS }
              ?: batchData.accounts.first()

          WatchEntryBucket.WANTS ->
            batchData.accounts.firstOrNull { it.role == AccountRole.WANTS }
              ?: batchData.accounts.firstOrNull { it.role == AccountRole.NEEDS }
              ?: batchData.accounts.first()
        }

        if (
          txType == TransactionType.EXPENSE &&
          !BudgetMathCalculator.canApplyOutgoing(targetAccount.currentBalanceCents, entry.amountCents)
        ) {
          WearSyncDiagnostics.warn(
            "phone_entry_overdraft_rejected",
            "id=$id amountCents=${entry.amountCents} avail=${targetAccount.currentBalanceCents}",
          )
          rejectedIds.add(id)
          continue
        }

        val scopedCategories = BudgetEntryRules.scopedCategories(
          allCategories = batchData.categories,
          accountRole = targetAccount.role,
          transactionType = txType,
        )
        val trimmedLabel = entry.label.trim()
        val categoryId = matchedFav?.categoryId?.takeIf { cid -> scopedCategories.any { it.id == cid } }
          ?: scopedCategories.firstOrNull {
            it.parentId != null && it.name.equals(trimmedLabel, ignoreCase = true)
          }?.id
          ?: BudgetEntryRules.defaultCategoryId(
            allCategories = batchData.categories,
            accountRole = targetAccount.role,
            transactionType = txType,
          )

        val note = matchedFav?.note?.takeIf { it.isNotBlank() } ?: trimmedLabel
        val timestampMillis = if (entry.createdAtMillis > 0L) entry.createdAtMillis else nowMillis

        when (
          val saveResult = BudgetEntryRules.applyTransaction(
            data = batchData,
            type = txType,
            amountCents = entry.amountCents,
            accountId = targetAccount.id,
            toAccountId = null,
            categoryId = categoryId,
            timestampEpochMillis = timestampMillis,
            note = note,
            today = today,
            zoneId = zoneId,
            transactionId = id,
          )
        ) {
          is SaveTransactionResult.Success -> {
            batchData = saveResult.updatedData
            mutatedData = true
            ledger.recordApplied(id)
            mutatedLedger = true
            acceptedIds.add(id)
          }

          is SaveTransactionResult.OverdraftBlocked,
          SaveTransactionResult.InvalidAmount,
          SaveTransactionResult.InvalidTransferAccounts -> {
            rejectedIds.add(id)
          }
        }
      }
      batchData
      }

      if (deferredUnconfigured) {
        WearSyncDiagnostics.warn(
          "phone_entries_deferred_unconfigured",
          "count=${entries.size} onboarding=${workingData.settings.onboardingComplete} accounts=${workingData.accounts.size}",
        )
        return@synchronized BatchOutcome(
          stsPayload = computeSafeToSpendSnapshot(workingData, today, zoneId, nowMillis),
          ackPayload = WearAckPayload(
            acceptedIds = emptyList(),
            rejectedIds = emptyList(),
            undoneIds = emptyList(),
            syncedAtMillis = nowMillis,
          ),
          mutatedData = false,
        )
      }

      if (mutatedLedger) {
        ledgerStore.saveSync(ledger)
      }

      WearSyncDiagnostics.info(
        "phone_entries_processed",
        "in=${entries.size} accepted=${acceptedIds.size} rejected=${rejectedIds.size} undone=${undoneIds.size} mutated=$mutatedData",
      )

      BatchOutcome(
        stsPayload = computeSafeToSpendSnapshot(workingData, today, zoneId, nowMillis),
        ackPayload = WearAckPayload(
          acceptedIds = acceptedIds,
          rejectedIds = rejectedIds,
          undoneIds = undoneIds,
          syncedAtMillis = nowMillis,
        ),
        mutatedData = mutatedData,
      )
    }

    if (outcome.mutatedData) {
      notifyPhoneSurfacesUpdated(appContext)
    }
    publishSafeToSpendPayload(appContext, outcome.stsPayload)
    pushAck(appContext, outcome.ackPayload)
    return outcome.ackPayload
  }

  /**
   * Processes `/cadence/undo_entry` for [clientEntryId]:
   * - If not yet applied, records an `undoneIds` tombstone so any subsequent `/cadence/entries`
   *   delivery for [clientEntryId] is suppressed and acknowledged idempotently.
   * - If already applied in [LocalJsonRepository], reverses it via [HistoryEngine.deleteTransaction]
   *   (respecting the `$0.00` hard floor) and records the tombstone.
   */
  suspend fun processUndoEntry(
    context: Context,
    clientEntryId: String,
  ): WearAckPayload {
    val appContext = context.applicationContext ?: context
    val id = clientEntryId.trim()
    val nowMillis = clockProvider()
    val today = todayProvider()
    val zoneId = zoneIdProvider()

    if (id.isEmpty()) {
      return WearAckPayload(
        acceptedIds = emptyList(),
        rejectedIds = emptyList(),
        undoneIds = emptyList(),
        syncedAtMillis = nowMillis,
      )
    }

    data class UndoOutcome(
      val stsPayload: WearSafeToSpendPayload,
      val ackPayload: WearAckPayload,
      val mutatedData: Boolean,
    )

    val outcome = synchronized(mutationLock) {
      val repo = LocalJsonRepository(
        storageDir = appContext.filesDir,
        onDataChanged = null,
      )
      val ledgerStore = WearSyncLedgerStore(storageDir = appContext.filesDir)
      val ledger = ledgerStore.loadSync()
      var mutatedData = false
      val acceptedIds = mutableListOf<String>()
      val rejectedIds = mutableListOf<String>()
      val undoneIds = mutableListOf<String>()
      var missingOnDisk = false
      var deleteRejected = false

      val workingData = repo.mutateSync { loaded ->
        val existingTx = loaded.transactions.firstOrNull { it.id == id }
        if (existingTx == null) {
          missingOnDisk = true
          loaded
        } else {
          when (val delResult = HistoryEngine.deleteTransaction(loaded, id, zoneId)) {
            is HistoryMutationResult.Success -> {
              mutatedData = true
              delResult.updatedData
            }
            is HistoryMutationResult.OverdraftBlocked,
            HistoryMutationResult.InvalidAmount,
            HistoryMutationResult.InvalidTransferAccounts,
            HistoryMutationResult.NotFound -> {
              deleteRejected = true
              loaded
            }
          }
        }
      }

      if (missingOnDisk) {
        // Unapplied or already undone: record tombstone so late arrival cannot apply it.
        ledger.recordUndone(id)
        ledgerStore.saveSync(ledger)
        acceptedIds.add(id)
        undoneIds.add(id)
      } else if (mutatedData) {
        ledger.recordUndone(id)
        ledgerStore.saveSync(ledger)
        acceptedIds.add(id)
        undoneIds.add(id)
      } else if (deleteRejected) {
        rejectedIds.add(id)
      }

      UndoOutcome(
        stsPayload = computeSafeToSpendSnapshot(workingData, today, zoneId, nowMillis),
        ackPayload = WearAckPayload(
          acceptedIds = acceptedIds,
          rejectedIds = rejectedIds,
          undoneIds = undoneIds,
          syncedAtMillis = nowMillis,
        ),
        mutatedData = mutatedData,
      )
    }

    if (outcome.mutatedData) {
      notifyPhoneSurfacesUpdated(appContext)
    }
    publishSafeToSpendPayload(appContext, outcome.stsPayload)
    pushAck(appContext, outcome.ackPayload)
    WearSyncDiagnostics.info(
      "phone_undo_processed",
      "id=$id accepted=${outcome.ackPayload.acceptedIds.size} rejected=${outcome.ackPayload.rejectedIds.size}",
    )
    return outcome.ackPayload
  }

  /**
   * Reconciles a durable `/cadence/queue_flush` payload containing optional `undoIdsJson` and
   * `entriesJson` from the watch DataLayer fallback channel. Processes undo tombstones/reversals
   * first, then processes queued entries, and emits a single merged `/cadence/ack`.
   */
  suspend fun processQueueFlushPayload(
    context: Context,
    undoIdsJson: String,
    entriesJson: String,
  ): WearAckPayload {
    val appContext = context.applicationContext ?: context
    val undoIds = WearSyncCodec.decodeUndoIdsBatchJson(undoIdsJson)
    val entries = WearSyncCodec.decodeEntriesBatchJson(entriesJson)
    val nowMillis = clockProvider()

    if (undoIds.isEmpty() && entries.isEmpty()) {
      WearSyncDiagnostics.info("phone_queue_flush_empty")
      return WearAckPayload(
        acceptedIds = emptyList(),
        rejectedIds = emptyList(),
        undoneIds = emptyList(),
        syncedAtMillis = nowMillis,
      )
    }

    val mergedAccepted = linkedSetOf<String>()
    val mergedRejected = linkedSetOf<String>()
    val mergedUndone = linkedSetOf<String>()
    var latestSyncedAt = nowMillis

    for (undoId in undoIds) {
      val ack = processUndoEntry(appContext, undoId)
      mergedAccepted.addAll(ack.acceptedIds)
      mergedRejected.addAll(ack.rejectedIds)
      mergedUndone.addAll(ack.undoneIds)
      latestSyncedAt = maxOf(latestSyncedAt, ack.syncedAtMillis)
    }

    if (entries.isNotEmpty()) {
      val ack = processEntriesBatch(appContext, entries)
      mergedAccepted.addAll(ack.acceptedIds)
      mergedRejected.addAll(ack.rejectedIds)
      mergedUndone.addAll(ack.undoneIds)
      latestSyncedAt = maxOf(latestSyncedAt, ack.syncedAtMillis)
    }

    val combinedAck = WearAckPayload(
      acceptedIds = mergedAccepted.toList(),
      rejectedIds = (mergedRejected - mergedAccepted).toList(),
      undoneIds = mergedUndone.toList(),
      syncedAtMillis = latestSyncedAt,
    )
    if (undoIds.isNotEmpty() && entries.isNotEmpty()) {
      pushAck(appContext, combinedAck)
    }
    WearSyncDiagnostics.info(
      "phone_queue_flush_reconciled",
      "undos=${undoIds.size} entries=${entries.size} accepted=${combinedAck.acceptedIds.size} rejected=${combinedAck.rejectedIds.size}",
    )
    return combinedAck
  }

  /**
   * Sweeps any persisted `/cadence/queue_flush` DataItems already replicated by Play Services
   * while the phone process was cold, ensuring offline watch queues drain even if real-time
   * `MessageClient` packets were missed during Bluetooth handoff.
   */
  suspend fun sweepCachedWatchQueueFlushes(context: Context) {
    val appContext = context.applicationContext ?: context
    if (dataPusherOverride != null || ackPusherOverride != null) return
    runCatching {
      val buffer = Wearable.getDataClient(appContext)
        .getDataItems(Uri.parse("wear://*$PATH_QUEUE_FLUSH"))
        .await()
      try {
        for (item in buffer) {
          if (item.uri.path != PATH_QUEUE_FLUSH) continue
          val dataMap = DataMapItem.fromDataItem(item).dataMap
          val undoJson = dataMap.getString(KEY_UNDO_IDS_JSON).orEmpty()
          val entriesJson = dataMap.getString(KEY_ENTRIES_JSON).orEmpty()
          if (undoJson.isNotBlank() || entriesJson.isNotBlank()) {
            val sourceNodeId = item.uri.host.orEmpty()
            WearSyncDiagnostics.info(
              "phone_sweep_queue_flush_item",
              "host=$sourceNodeId",
            )
            val ack = processQueueFlushPayload(
              context = appContext,
              undoIdsJson = undoJson,
              entriesJson = entriesJson,
            )
            if (sourceNodeId.isNotBlank() && (ack.acceptedIds.isNotEmpty() || ack.rejectedIds.isNotEmpty() || ack.undoneIds.isNotEmpty())) {
              val ackBytes = WearSyncCodec.encodeAckJson(ack).toByteArray(Charsets.UTF_8)
              runCatching {
                Wearable.getMessageClient(appContext)
                  .sendMessage(sourceNodeId, PATH_ACK, ackBytes)
                  .await()
              }.onFailure {
                WearSyncDiagnostics.warn("phone_sweep_ack_msg_failed", "node=$sourceNodeId", it)
              }
            }
          }
        }
      } finally {
        buffer.release()
      }
    }.onFailure {
      WearSyncDiagnostics.warn("phone_sweep_queue_flushes_failed", error = it)
    }
  }

  private fun notifyPhoneSurfacesUpdated(appContext: Context) {
    runCatching { WidgetUpdater.refresh(appContext) }
    runCatching { CadenceIslandService.notifyBudgetDataChanged() }
    runCatching { DmzDataChangeBus.notifyExternalChange() }
  }

  fun pushSafeToSpendAsync(context: Context) {
    val appContext = context.applicationContext ?: context
    val runner = asyncRunnerOverride
    if (runner != null) {
      runner { runBlocking { pushSafeToSpend(appContext) } }
      return
    }
    scope.launch {
      inspectWatchPeers(appContext)
      pushSafeToSpend(appContext)
      sweepCachedWatchQueueFlushes(appContext)
    }
  }
}
