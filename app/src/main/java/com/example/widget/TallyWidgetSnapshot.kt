package com.example.widget

import com.example.domain.TallyEngine
import com.example.model.TallyEntry
import com.example.util.CurrencyFormatter
import java.time.YearMonth
import java.util.Locale

data class TallyWidgetModel(
  val yearMonthKey: String,
  val monthLabel: String,
  val formattedTotalUsd: String,
  val isEmpty: Boolean,
  val statusSubtext: String,
  val entryCount: Int,
  val canUndoCurrentMonth: Boolean,
)

/**
 * Pure snapshot builder for the isolated DMZ Tally Glance widget.
 * Reuses [TallyEngine.buildSnapshot] directly so YearMonth rollover math stays 1-to-1
 * with in-app DMZ Tallies and never touches live History, Needs, Wants, or Safe-to-Spend.
 */
object TallyWidgetSnapshotBuilder {

  fun build(
    entries: List<TallyEntry>,
    currentYearMonth: YearMonth = YearMonth.now(),
    locale: Locale = Locale.US,
  ): TallyWidgetModel {
    val snapshot = TallyEngine.buildSnapshot(
      entries = entries,
      currentYearMonth = currentYearMonth,
      locale = locale,
    )
    val isEmpty = snapshot.currentMonthEntryCount == 0
    val formattedTotal = CurrencyFormatter.formatCad(snapshot.currentMonthTotalCents)
    val subtext = when {
      isEmpty -> "ready to log"
      snapshot.currentMonthEntryCount == 1 -> "1 entry"
      else -> "${snapshot.currentMonthEntryCount} entries"
    }
    return TallyWidgetModel(
      yearMonthKey = snapshot.currentYearMonthKey,
      monthLabel = snapshot.currentMonthLabel,
      formattedTotalUsd = formattedTotal,
      isEmpty = isEmpty,
      statusSubtext = subtext,
      entryCount = snapshot.currentMonthEntryCount,
      canUndoCurrentMonth = snapshot.canUndoCurrentMonth,
    )
  }
}
