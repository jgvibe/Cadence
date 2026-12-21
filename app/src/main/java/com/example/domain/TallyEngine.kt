package com.example.domain

import com.example.model.MonthlyTallySummary
import com.example.model.TallyEntry
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

data class TallySnapshot(
  val currentYearMonthKey: String,
  val currentMonthLabel: String,
  val currentMonthTotalCents: Long,
  val currentMonthEntryCount: Int,
  val pastMonths: List<MonthlyTallySummary>,
) {
  val canUndoCurrentMonth: Boolean
    get() = currentMonthEntryCount > 0
}

/**
 * Pure Kotlin domain engine for The DMZ isolated monthly Tallies tracker.
 *
 * Rollover is derived automatically by matching each entry's "yyyy-MM" key against
 * the current local [YearMonth] rather than using any background reset scheduler.
 * All amounts use exact integer cents (never negative).
 */
object TallyEngine {

  private val yearMonthKeyFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM", Locale.ROOT)

  private val monthDisplayFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)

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
      .filter { entries[it].yearMonth == currentKey }
      .maxWithOrNull(compareBy<Int> { entries[it].timestampEpochMillis }.thenBy { it })
      ?: return entries

    return entries.filterIndexed { index, _ -> index != targetIndex }
  }

  fun currentMonthTotalCents(
    entries: List<TallyEntry>,
    currentYearMonth: YearMonth = YearMonth.now(),
  ): Long {
    val currentKey = formatYearMonthKey(currentYearMonth)
    return entries
      .asSequence()
      .filter { it.yearMonth == currentKey && it.amountCents > 0L }
      .sumOf { it.amountCents }
  }

  fun currentMonthEntryCount(
    entries: List<TallyEntry>,
    currentYearMonth: YearMonth = YearMonth.now(),
  ): Int {
    val currentKey = formatYearMonthKey(currentYearMonth)
    return entries.count { it.yearMonth == currentKey && it.amountCents > 0L }
  }

  fun canUndoCurrentMonth(
    entries: List<TallyEntry>,
    currentYearMonth: YearMonth = YearMonth.now(),
  ): Boolean = currentMonthEntryCount(entries, currentYearMonth) > 0

  /**
   * Computes past monthly totals strictly before [currentYearMonth],
   * sorted newest-first and omitting zero-total months.
   */
  fun pastMonthlySummaries(
    entries: List<TallyEntry>,
    currentYearMonth: YearMonth = YearMonth.now(),
    locale: Locale = Locale.US,
  ): List<MonthlyTallySummary> {
    val grouped = linkedMapOf<YearMonth, MutableList<TallyEntry>>()
    for (entry in entries) {
      if (entry.amountCents <= 0L) continue
      val entryYm = parseYearMonthKey(entry.yearMonth) ?: continue
      if (!entryYm.isBefore(currentYearMonth)) continue
      grouped.getOrPut(entryYm) { mutableListOf() }.add(entry)
    }

    return grouped.entries
      .mapNotNull { (ym, monthEntries) ->
        val total = monthEntries.sumOf { it.amountCents }
        if (total <= 0L) {
          null
        } else {
          MonthlyTallySummary(
            yearMonth = formatYearMonthKey(ym),
            monthLabel = ym.format(
              if (locale == Locale.US) monthDisplayFormatter else DateTimeFormatter.ofPattern("MMMM yyyy", locale),
            ),
            totalCents = total,
            entryCount = monthEntries.size,
          )
        }
      }
      .sortedByDescending { it.yearMonth }
  }

  fun buildSnapshot(
    entries: List<TallyEntry>,
    currentYearMonth: YearMonth = YearMonth.now(),
    locale: Locale = Locale.US,
  ): TallySnapshot = TallySnapshot(
    currentYearMonthKey = formatYearMonthKey(currentYearMonth),
    currentMonthLabel = formatMonthDisplayLabel(currentYearMonth, locale),
    currentMonthTotalCents = currentMonthTotalCents(entries, currentYearMonth),
    currentMonthEntryCount = currentMonthEntryCount(entries, currentYearMonth),
    pastMonths = pastMonthlySummaries(entries, currentYearMonth, locale),
  )
}
