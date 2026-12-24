package com.example.util

object WizardWatchFormatter {
    fun formatRuleSentenceSummary(
        containsFilters: List<String>,
        excludesFilters: List<String>,
        requireDollarAmount: Boolean
    ): String {
        val containsStr = if (containsFilters.isNotEmpty()) {
            "that contains " + containsFilters.joinToString(" and ") { "\"$it\"" }
        } else {
            ""
        }
        val excludesStr = if (excludesFilters.isNotEmpty()) {
            "that doesn't contain " + excludesFilters.joinToString(" and ") { "\"$it\"" }
        } else {
            ""
        }
        val dollarStr = if (requireDollarAmount) "with dollar amount" else ""
        return listOf(containsStr, excludesStr, dollarStr).filter { it.isNotBlank() }.joinToString(" ")
            .ifEmpty { "any notification" }
    }

    fun stripSenderPrefix(title: String, body: String): String {
        if (title.isBlank()) return body
        val cleanedTitle = title.trim()
        val prefixes = listOf("$cleanedTitle:", "$cleanedTitle -", cleanedTitle)
        var result = body.trim()
        for (prefix in prefixes) {
            if (result.startsWith(prefix, ignoreCase = true)) {
                result = result.substring(prefix.length).trim()
                break
            }
        }
        return result
    }
}
