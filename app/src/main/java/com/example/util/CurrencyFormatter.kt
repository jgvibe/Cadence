package com.example.util

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Exact integer-cent CAD formatting and strict decimal string parsing.
 * Avoids Float/Double representation errors when parsing user money input.
 */
object CurrencyFormatter {

  private val cadSymbols = DecimalFormatSymbols(Locale.CANADA).apply {
    groupingSeparator = ','
    decimalSeparator = '.'
  }

  /**
   * Formats integer cents as CAD currency with 2 decimal places:
   * 0L -> "$0.00"
   * 1250L -> "$12.50"
   * 100000L -> "$1,000.00"
   * -1250L -> "-$12.50"
   */
  fun formatCad(cents: Long): String {
    val isNegative = cents < 0L
    val absCents = if (cents == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(cents)
    val dollars = absCents / 100L
    val remainderCents = absCents % 100L
    val groupedDollars = DecimalFormat("#,##0", cadSymbols).format(dollars)
    val centsStr = remainderCents.toString().padStart(2, '0')
    return if (isNegative) "-$$groupedDollars.$centsStr" else "$$groupedDollars.$centsStr"
  }

  /**
   * Formats integer cents as a plain editable input string without '$' or grouping commas:
   * 0L -> "0.00", 1250L -> "12.50".
   */
  fun formatEditable(cents: Long): String {
    if (cents == 0L) return ""
    val dollars = cents / 100L
    val remainder = kotlin.math.abs(cents % 100L)
    return if (remainder == 0L) {
      dollars.toString()
    } else {
      "$dollars.${remainder.toString().padStart(2, '0')}"
    }
  }

  /**
   * Formats live keypad entry text as CAD currency:
   * - Empty/blank -> "$0.00"
   * - Committed (e.g. prefilled from Favorite) -> always 2 trailing decimals via [formatCad]
   * - In-progress typing -> groups integer dollars with commas while preserving typed dot/cents
   */
  fun formatLiveEntryDisplay(raw: String, isCommitted: Boolean): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return "$0.00"
    if (isCommitted) {
      val cents = parseCadToCents(trimmed)
      if (cents != null) return formatCad(cents)
    }
    val parts = trimmed.split('.')
    val intPart = parts[0].ifEmpty { "0" }
    val grouped = intPart.toLongOrNull()?.let { DecimalFormat("#,##0", cadSymbols).format(it) } ?: intPart
    return if (parts.size == 2) "$$grouped.${parts[1]}" else "$$grouped"
  }

  /**
   * Parses a user-entered non-negative CAD decimal string strictly into integer Long cents.
   * Empty or blank input returns 0L.
   * Rejects negative values, > 2 fractional digits, multiple dots, invalid chars, or overflow.
   */
  fun parseCadToCents(rawInput: String): Long? {
    val cleaned = rawInput
      .trim()
      .removePrefix("$")
      .replace(",", "")
      .trim()

    if (cleaned.isEmpty()) return 0L
    if (cleaned.startsWith("-") || cleaned.startsWith("+")) return null

    val parts = cleaned.split('.')
    if (parts.size > 2) return null

    val dollarsPart = parts[0]
    val centsPart = if (parts.size == 2) parts[1] else ""

    if (dollarsPart.isEmpty() && centsPart.isEmpty()) return null
    if (dollarsPart.any { !it.isDigit() } || centsPart.any { !it.isDigit() }) return null
    if (centsPart.length > 2) return null

    // Guard against unrealistically large input causing Long overflow (max ~$90T)
    val normalizedDollars = dollarsPart.trimStart('0').ifEmpty { "0" }
    if (normalizedDollars.length > 13) return null

    val dollars = normalizedDollars.toLongOrNull() ?: return null
    val cents = when (centsPart.length) {
      0 -> 0L
      1 -> centsPart.toLong() * 10L
      2 -> centsPart.toLong()
      else -> return null
    }

    return try {
      Math.addExact(Math.multiplyExact(dollars, 100L), cents)
    } catch (_: ArithmeticException) {
      null
    }
  }
}
