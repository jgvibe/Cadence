package com.example.domain

import com.example.model.MonthlyTallySummary
import com.example.model.TallyEntry
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

data class TallySnapshot(
  val currentYearMonthKey: String,
  val currentMonthLabel: String,
  val currentMonthTotalCents: Long,
  val currentMonthEntryCount: Int,
  val pastMonths: List<MonthlyTallySummary>,
  val currentMonthEntries: List<TallyEntry> = emptyList(),
) {
  val canUndoCurrentMonth: Boolean
    get() = currentMonthEntryCount > 0

  fun entriesForYearMonth(yearMonthKey: String): List<TallyEntry> =
    if (yearMonthKey == currentYearMonthKey) {
      currentMonthEntries
    } else {
      pastMonths.firstOrNull { it.yearMonth == yearMonthKey }?.entries.orEmpty()
    }
}

/**
 * Pure Kotlin domain engine for The DMZ isolated monthly Tallies tracker.
 *
 * Rollover is derived automatically by matching each entry's "yyyy-MM" key against
 * the current local [YearMonth] rather than using any background reset scheduler.
 * All amounts use exact integer cents (never negative), and each YearMonth preserves
 * its full timestamped entry list for hidden-by-default history inspection.
 */
object TallyEngine {

  private val yearMonthKeyFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM", Locale.ROOT)

  private val monthDisplayFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)

  private val entryTimestampFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d · h:mm a", Locale.US)

  val YEAR_MONTH_REGEX: Regex = Regex("""^\d{4}-(0[1-9]|1[0-2])$""")

  fun formatYearMonthKey(yearMonth: YearMonth): String =
    yearMonth.format(yearMonthKeyFormatter)

  fun parseYearMonthKey(raw: String): YearMonth? {
    val trimmed = raw.trim()
    if (!YEAR_MONTH_REGEX.matches(trimmed)) return null
    return runCatching { YearMonth.parse(trimmed, yearMonthKeyFormatter) }.getOrNull()
  }

  fun formatMonthDisplayLabel(
    yearMonth: YearMonth,
    locale: Locale = Locale.US,
  ): String = yearMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))

  fun formatEntryTimestamp(
    timestampEpochMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.US,
  ): String {
    val formatter = if (locale == Locale.US) {
      entryTimestampFormatter
    } else {
      DateTimeFormatter.ofPattern("EEE, MMM d · h:mm a", locale)
    }
    return Instant.ofEpochMilli(timestampEpochMillis)
      .atZone(zoneId)
      .format(formatter)
  }

  /**
   * Appends a positive tally increment for [currentYearMonth].
   * Ignores zero or negative amounts so totals can never become negative.
   */
  fun addEntry(
    entries: List<TallyEntry>,
    amountCents: Long,
    currentYearMonth: YearMonth = YearMonth.now(),
    timestampEpochMillis: Long = System.currentTimeMillis(),
    id: String = "tally_${UUID.randomUUID()}",
  ): List<TallyEntry> {
    if (amountCents <= 0L) return entries
    val entry = TallyEntry(
      id = id,
      yearMonth = formatYearMonthKey(currentYearMonth),
      amountCents = amountCents,
      timestampEpochMillis = timestampEpochMillis,
    )
    return entries + entry
  }

  /**
   * Removes ONLY the most recent entry belonging to [currentYearMonth].
   * - If [currentYearMonth] has no entries, returns [entries] unchanged.
   * - Never touches entries from past months.
   * - Breaks timestamp ties by preferring the later-appended entry.
   */
  fun undoLastInMonth(
    entries: List<TallyEntry>,
    currentYearMonth: YearMonth = YearMonth.now(),
  ): List<TallyEntry> {
    val currentKey = formatYearMonthKey(currentYearMonth)
    val targetIndex = entries.indices
      .filter { entries[it].yearMonth == currentKey && entries[it].amountCents > 0L }
      .maxWithOrNull(compareBy<Int> { entries[it].timestampEpochMillis }.thenBy { it })
      ?: return entries

    return entries.filterIndexed { index, _ -> index != targetIndex }
  }

  /**
   * Deletes a specific entry by [entryId] ONLY if it belongs to [currentYearMonth].
   * Archived entries in past months are strictly read-only and never mutated.
   */
  fun deleteEntryInMonth(
    entries: List<TallyEntry>,
    entryId: String,
    currentYearMonth: YearMonth = YearMonth.now(),
  ): List<TallyEntry> {
    if (entryId.isBlank()) return entries
    val currentKey = formatYearMonthKey(currentYearMonth)
    val targetIndex = entries.indexOfFirst { it.id == entryId && it.yearMonth == currentKey }
    if (targetIndex < 0) return entries
    return entries.filterIndexed { index, _ -> index != targetIndex }
  }

  /**
   * Returns valid positive entries belonging to [yearMonth], ordered newest-first
   * (with later-appended entries breaking identical timestamp ties).
   */
  fun entriesForMonthNewestFirst(
    entries: List<TallyEntry>,
    yearMonth: YearMonth,
  ): List<TallyEntry> {
    val key = formatYearMonthKey(yearMonth)
    return entries.withIndex()
      .filter { (_, entry) -> entry.yearMonth == key && entry.amountCents > 0L }
      .sortedWith(
        compareByDescending<IndexedValue<TallyEntry>> { it.value.timestampEpochMillis }
          .thenByDescending { it.index },
      )
      .map { it.value }
  }

  fun currentMonthTotalCents(
    entries: List<TallyEntry>,
    currentYearMonth: YearMonth = YearMonth.now(),
  ): Long = entriesForMonthNewestFirst(entries, currentYearMonth).sumOf { it.amountCents }

  fun currentMonthEntryCount(
    entries: List<TallyEntry>,
    currentYearMonth: YearMonth = YearMonth.now(),
  ): Int = entriesForMonthNewestFirst(entries, currentYearMonth).size

  fun canUndoCurrentMonth(
    entries: List<TallyEntry>,
    currentYearMonth: YearMonth = YearMonth.now(),
  ): Boolean = currentMonthEntryCount(entries, currentYearMonth) > 0

  /**
   * Computes past monthly summaries strictly before [currentYearMonth],
   * sorted newest-first, omitting zero-total months, and preserving each month's
   * archived timestamped entries ordered newest-first.
   */
  fun pastMonthlySummaries(
    entries: List<TallyEntry>,
    currentYearMonth: YearMonth = YearMonth.now(),
    locale: Locale = Locale.US,
  ): List<MonthlyTallySummary> {
    val grouped = linkedMapOf<YearMonth, MutableList<IndexedValue<TallyEntry>>>()
    entries.forEachIndexed { index, entry ->
      if (entry.amountCents <= 0L) return@forEachIndexed
      val entryYm = parseYearMonthKey(entry.yearMonth) ?: return@forEachIndexed
      if (!entryYm.isBefore(currentYearMonth)) return@forEachIndexed
      grouped.getOrPut(entryYm) { mutableListOf() }.add(IndexedValue(index, entry))
    }

    return grouped.entries
      .mapNotNull { (ym, indexedEntries) ->
        val sortedEntries = indexedEntries
          .sortedWith(
            compareByDescending<IndexedValue<TallyEntry>> { it.value.timestampEpochMillis }
              .thenByDescending { it.index },
          )
          .map { it.value }
        val total = sortedEntries.sumOf { it.amountCents }
        if (total <= 0L) {
          null
        } else {
          MonthlyTallySummary(
            yearMonth = formatYearMonthKey(ym),
            monthLabel = ym.format(
              if (locale == Locale.US) monthDisplayFormatter else DateTimeFormatter.ofPattern("MMMM yyyy", locale),
            ),
            totalCents = total,
            entryCount = sortedEntries.size,
            entries = sortedEntries,
          )
        }
      }
      .sortedByDescending { it.yearMonth }
  }

  fun buildSnapshot(
    entries: List<TallyEntry>,
    currentYearMonth: YearMonth = YearMonth.now(),
    locale: Locale = Locale.US,
  ): TallySnapshot {
    val activeEntries = entriesForMonthNewestFirst(entries, currentYearMonth)
    return TallySnapshot(
      currentYearMonthKey = formatYearMonthKey(currentYearMonth),
      currentMonthLabel = formatMonthDisplayLabel(currentYearMonth, locale),
      currentMonthTotalCents = activeEntries.sumOf { it.amountCents },
      currentMonthEntryCount = activeEntries.size,
      pastMonths = pastMonthlySummaries(entries, currentYearMonth, locale),
      currentMonthEntries = activeEntries,
    )
  }
}
