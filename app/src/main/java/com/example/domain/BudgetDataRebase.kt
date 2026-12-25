package com.example.domain

import com.example.model.Account
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.Transaction
import java.time.Instant
import java.time.ZoneId

/**
 * Replays a ViewModel snapshot mutation onto the latest persisted [BudgetData]
 * so a stale in-memory write cannot erase concurrent Watchtower, Wear, DMZ, or tally changes.
 */
object BudgetDataRebase {

  fun rebase(
    latest: BudgetData,
    base: BudgetData,
    mutated: BudgetData,
  ): BudgetData {
    if (latest == base) return mutated
    if (mutated == base) return latest

    var working = replayTransactionDelta(latest = latest, base = base, mutated = mutated)
    working = working.copy(
      accounts = mergeAccounts(
        replayed = working.accounts,
        latest = latest.accounts,
        base = base.accounts,
        mutated = mutated.accounts,
      ),
      categories = mergeById(latest.categories, base.categories, mutated.categories) { it.id },
      settings = mergeSettings(latest.settings, base.settings, mutated.settings),
      favorites = mergeById(latest.favorites, base.favorites, mutated.favorites) { it.id },
      dmzItems = mergeById(latest.dmzItems, base.dmzItems, mutated.dmzItems) { it.id },
      tallyEntries = mergeById(latest.tallyEntries, base.tallyEntries, mutated.tallyEntries) { it.id },
      notificationRules = mergeById(latest.notificationRules, base.notificationRules, mutated.notificationRules) { it.id },
      caughtNotifications = mergeById(
        latest.caughtNotifications,
        base.caughtNotifications,
        mutated.caughtNotifications,
      ) { it.id },
      watchtowerHistory = mergeById(
        latest.watchtowerHistory,
        base.watchtowerHistory,
        mutated.watchtowerHistory,
      ) { it.id }
        .sortedByDescending { it.timestampMillis }
        .take(WatchtowerRuleEngine.MAX_HISTORY_ENTRIES),
    )
    return working
  }

  private fun replayTransactionDelta(
    latest: BudgetData,
    base: BudgetData,
    mutated: BudgetData,
  ): BudgetData {
    var working = latest
    val baseById = base.transactions.associateBy { it.id }
    val mutatedById = mutated.transactions.associateBy { it.id }

    for (tx in base.transactions) {
      if (tx.id !in mutatedById && working.transactions.any { it.id == tx.id }) {
        val deleted = HistoryEngine.deleteTransaction(working, tx.id)
        if (deleted is HistoryMutationResult.Success) {
          working = deleted.updatedData
        }
      }
    }

    for (tx in mutated.transactions) {
      val original = baseById[tx.id] ?: continue
      if (original != tx && working.transactions.any { it.id == tx.id }) {
        val edited = HistoryEngine.editTransaction(
          data = working,
          originalId = tx.id,
          updatedType = tx.type,
          updatedAmountCents = tx.amountCents,
          updatedAccountId = tx.accountId,
          updatedToAccountId = tx.toAccountId,
          updatedCategoryId = tx.categoryId,
          updatedTimestampEpochMillis = tx.timestampEpochMillis,
          updatedNote = tx.note,
        )
        if (edited is HistoryMutationResult.Success) {
          working = edited.updatedData
        }
      }
    }

    for (tx in mutated.transactions) {
      if (tx.id !in baseById && working.transactions.none { it.id == tx.id }) {
        working = applyAddedTransaction(working, tx)
      }
    }
    return working
  }

  private fun applyAddedTransaction(data: BudgetData, tx: Transaction): BudgetData {
    val date = Instant.ofEpochMilli(tx.timestampEpochMillis).atZone(ZoneId.systemDefault()).toLocalDate()
    val applied = BudgetEntryRules.applyTransaction(
      data = data,
      type = tx.type,
      amountCents = tx.amountCents,
      accountId = tx.accountId,
      toAccountId = tx.toAccountId,
      categoryId = tx.categoryId,
      timestampEpochMillis = tx.timestampEpochMillis,
      note = tx.note,
      today = date,
      transactionId = tx.id,
    )
    return if (applied is SaveTransactionResult.Success) applied.updatedData else data
  }

  private fun mergeAccounts(
    replayed: List<Account>,
    latest: List<Account>,
    base: List<Account>,
    mutated: List<Account>,
  ): List<Account> {
    val replayedById = replayed.associateBy { it.id }
    val latestById = latest.associateBy { it.id }
    val baseById = base.associateBy { it.id }
    val mutatedIds = mutated.map { it.id }.toSet()
    val merged = mutated.map { mutAcc ->
      val replayedAcc = replayedById[mutAcc.id] ?: latestById[mutAcc.id] ?: mutAcc
      val baseAcc = baseById[mutAcc.id] ?: return@map mutAcc.copy(
        currentBalanceCents = replayedAcc.currentBalanceCents,
        monthInflowCents = replayedAcc.monthInflowCents,
      )
      replayedAcc.copy(
        name = if (mutAcc.name != baseAcc.name) mutAcc.name else replayedAcc.name,
        role = if (mutAcc.role != baseAcc.role) mutAcc.role else replayedAcc.role,
        startOfMonthBalanceCents = if (mutAcc.startOfMonthBalanceCents != baseAcc.startOfMonthBalanceCents) {
          mutAcc.startOfMonthBalanceCents
        } else {
          replayedAcc.startOfMonthBalanceCents
        },
        monthInflowCents = if (
          mutAcc.monthInflowCents != baseAcc.monthInflowCents &&
          replayedAcc.monthInflowCents == baseAcc.monthInflowCents
        ) {
          mutAcc.monthInflowCents
        } else {
          replayedAcc.monthInflowCents
        },
      )
    }
    val concurrentAdds = latest.filter { it.id !in mutatedIds && it.id !in baseById }
    return merged + concurrentAdds
  }

  private fun mergeSettings(
    latest: AppSettings,
    base: AppSettings,
    mutated: AppSettings,
  ): AppSettings = latest.copy(
    onboardingComplete = pick(latest.onboardingComplete, base.onboardingComplete, mutated.onboardingComplete),
    activeMonthKey = pick(latest.activeMonthKey, base.activeMonthKey, mutated.activeMonthKey),
    wantsKeepPercent = pick(latest.wantsKeepPercent, base.wantsKeepPercent, mutated.wantsKeepPercent),
    themeMode = pick(latest.themeMode, base.themeMode, mutated.themeMode),
    accentPreset = pick(latest.accentPreset, base.accentPreset, mutated.accentPreset),
    cardStyle = pick(latest.cardStyle, base.cardStyle, mutated.cardStyle),
    cornerStyle = pick(latest.cornerStyle, base.cornerStyle, mutated.cornerStyle),
    amountFontStyle = pick(latest.amountFontStyle, base.amountFontStyle, mutated.amountFontStyle),
    dmzAlertsEnabled = pick(latest.dmzAlertsEnabled, base.dmzAlertsEnabled, mutated.dmzAlertsEnabled),
    dmzAlertThreeDaysBefore = pick(latest.dmzAlertThreeDaysBefore, base.dmzAlertThreeDaysBefore, mutated.dmzAlertThreeDaysBefore),
    dmzAlertDayOf = pick(latest.dmzAlertDayOf, base.dmzAlertDayOf, mutated.dmzAlertDayOf),
    dmzAlertHour = pick(latest.dmzAlertHour, base.dmzAlertHour, mutated.dmzAlertHour),
    dmzAlertMinute = pick(latest.dmzAlertMinute, base.dmzAlertMinute, mutated.dmzAlertMinute),
    navPillMode = pick(latest.navPillMode, base.navPillMode, mutated.navPillMode),
    masterNotificationToggle = pick(latest.masterNotificationToggle, base.masterNotificationToggle, mutated.masterNotificationToggle),
    watchtowerMatchNotificationMode = pick(
      latest.watchtowerMatchNotificationMode,
      base.watchtowerMatchNotificationMode,
      mutated.watchtowerMatchNotificationMode,
    ),
    watchtowerAlertSoundEnabled = pick(
      latest.watchtowerAlertSoundEnabled,
      base.watchtowerAlertSoundEnabled,
      mutated.watchtowerAlertSoundEnabled,
    ),
  )

  private fun <T> pick(latest: T, base: T, mutated: T): T = if (mutated != base) mutated else latest

  private fun <T> mergeById(
    latest: List<T>,
    base: List<T>,
    mutated: List<T>,
    idOf: (T) -> String,
  ): List<T> {
    val baseById = base.associateBy(idOf)
    val mutatedById = mutated.associateBy(idOf)
    val latestById = latest.associateBy(idOf)
    val orderedIds = LinkedHashSet<String>()
    latest.forEach { orderedIds.add(idOf(it)) }
    mutated.forEach { orderedIds.add(idOf(it)) }
    return orderedIds.mapNotNull { id ->
      val baseItem = baseById[id]
      val mutatedItem = mutatedById[id]
      val latestItem = latestById[id]
      when {
        mutatedItem == null && baseItem != null -> null
        mutatedItem != null && baseItem == null -> mutatedItem
        mutatedItem != null && baseItem != null && mutatedItem != baseItem -> mutatedItem
        else -> latestItem ?: mutatedItem
      }
    }
  }
}
