package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.model.AccountRole

/**
 * Shared semantic account color tokens for Simplii (purple) and Tangerine (orange).
 *
 * These colors are strictly gated by the co-presence rule: they render only when both
 * "Simplii" and "Tangerine" account identifiers are present together in the same rendered
 * element, group, card, or screen/area. Single-account or neutral views stay uncolored.
 */
object AccountSemanticColors {
  const val SIMPLII_LABEL = "Simplii"
  const val TANGERINE_LABEL = "Tangerine"

  // Simplii (Needs bucket) = Purple
  val SimpliiPurpleDark = Color(0xFFA855F7)
  val SimpliiPurpleBgDark = Color(0xFF2D124D)
  val SimpliiPurpleOnBgDark = Color(0xFFE9D5FF)

  val SimpliiPurpleLight = Color(0xFF7C3AED)
  val SimpliiPurpleBgLight = Color(0xFFEDE9FE)
  val SimpliiPurpleOnBgLight = Color(0xFF4C1D95)

  // Tangerine (Wants bucket) = Orange
  val TangerineOrangeDark = Color(0xFFFB923C)
  val TangerineOrangeBgDark = Color(0xFF431407)
  val TangerineOrangeOnBgDark = Color(0xFFFED7AA)

  val TangerineOrangeLight = Color(0xFFEA580C)
  val TangerineOrangeBgLight = Color(0xFFFFEDD5)
  val TangerineOrangeOnBgLight = Color(0xFF7C2D12)

  // Backwards-compatible aliases
  val NeedsPurpleDark = SimpliiPurpleDark
  val NeedsPurpleBgDark = SimpliiPurpleBgDark
  val NeedsPurpleOnBgDark = SimpliiPurpleOnBgDark
  val NeedsPurpleLight = SimpliiPurpleLight
  val NeedsPurpleBgLight = SimpliiPurpleBgLight
  val NeedsPurpleOnBgLight = SimpliiPurpleOnBgLight

  val WantsOrangeDark = TangerineOrangeDark
  val WantsOrangeBgDark = TangerineOrangeBgDark
  val WantsOrangeOnBgDark = TangerineOrangeOnBgDark
  val WantsOrangeLight = TangerineOrangeLight
  val WantsOrangeBgLight = TangerineOrangeBgLight
  val WantsOrangeOnBgLight = TangerineOrangeOnBgLight
}

@Immutable
data class AccountAccentColors(
  val foreground: Color,
  val background: Color,
  val onBackground: Color,
)

fun isSimpliiIdentifier(label: String?): Boolean =
  label?.trim()?.equals(AccountSemanticColors.SIMPLII_LABEL, ignoreCase = true) == true

fun isTangerineIdentifier(label: String?): Boolean =
  label?.trim()?.equals(AccountSemanticColors.TANGERINE_LABEL, ignoreCase = true) == true

fun hasCoPresentAccounts(hasNeeds: Boolean, hasWants: Boolean): Boolean = hasNeeds && hasWants

fun hasCoPresentAccountLabels(labels: Iterable<String>): Boolean {
  var hasSimplii = false
  var hasTangerine = false
  for (label in labels) {
    if (isSimpliiIdentifier(label)) hasSimplii = true
    if (isTangerineIdentifier(label)) hasTangerine = true
    if (hasSimplii && hasTangerine) return true
  }
  return false
}

fun hasCoPresentAccountRoles(roles: Iterable<AccountRole>): Boolean {
  var hasNeeds = false
  var hasWants = false
  for (role in roles) {
    when (role) {
      AccountRole.NEEDS -> hasNeeds = true
      AccountRole.WANTS -> hasWants = true
      AccountRole.OTHER -> Unit
    }
    if (hasNeeds && hasWants) return true
  }
  return false
}

fun resolveAccountLabelColors(
  label: String?,
  renderedLabels: Iterable<String>,
  isDark: Boolean,
  neutralForeground: Color,
  neutralBackground: Color,
  neutralOnBackground: Color = neutralForeground,
): AccountAccentColors {
  val bothPresent = hasCoPresentAccountLabels(renderedLabels)
  if (!bothPresent || label == null) {
    return AccountAccentColors(
      foreground = neutralForeground,
      background = neutralBackground,
      onBackground = neutralOnBackground,
    )
  }
  return when {
    isSimpliiIdentifier(label) -> resolveAccountRoleColors(
      role = AccountRole.NEEDS,
      bothAccountsPresent = true,
      isDark = isDark,
      neutralForeground = neutralForeground,
      neutralBackground = neutralBackground,
      neutralOnBackground = neutralOnBackground,
    )
    isTangerineIdentifier(label) -> resolveAccountRoleColors(
      role = AccountRole.WANTS,
      bothAccountsPresent = true,
      isDark = isDark,
      neutralForeground = neutralForeground,
      neutralBackground = neutralBackground,
      neutralOnBackground = neutralOnBackground,
    )
    else -> AccountAccentColors(
      foreground = neutralForeground,
      background = neutralBackground,
      onBackground = neutralOnBackground,
    )
  }
}

fun resolveAccountRoleColors(
  role: AccountRole?,
  bothAccountsPresent: Boolean,
  isDark: Boolean,
  neutralForeground: Color,
  neutralBackground: Color,
  neutralOnBackground: Color = neutralForeground,
): AccountAccentColors {
  if (!bothAccountsPresent) {
    return AccountAccentColors(
      foreground = neutralForeground,
      background = neutralBackground,
      onBackground = neutralOnBackground,
    )
  }
  return when (role) {
    AccountRole.NEEDS -> if (isDark) {
      AccountAccentColors(
        foreground = AccountSemanticColors.SimpliiPurpleDark,
        background = AccountSemanticColors.SimpliiPurpleBgDark,
        onBackground = AccountSemanticColors.SimpliiPurpleOnBgDark,
      )
    } else {
      AccountAccentColors(
        foreground = AccountSemanticColors.SimpliiPurpleLight,
        background = AccountSemanticColors.SimpliiPurpleBgLight,
        onBackground = AccountSemanticColors.SimpliiPurpleOnBgLight,
      )
    }
    AccountRole.WANTS -> if (isDark) {
      AccountAccentColors(
        foreground = AccountSemanticColors.TangerineOrangeDark,
        background = AccountSemanticColors.TangerineOrangeBgDark,
        onBackground = AccountSemanticColors.TangerineOrangeOnBgDark,
      )
    } else {
      AccountAccentColors(
        foreground = AccountSemanticColors.TangerineOrangeLight,
        background = AccountSemanticColors.TangerineOrangeBgLight,
        onBackground = AccountSemanticColors.TangerineOrangeOnBgLight,
      )
    }
    AccountRole.OTHER, null -> AccountAccentColors(
      foreground = neutralForeground,
      background = neutralBackground,
      onBackground = neutralOnBackground,
    )
  }
}

enum class AccountBucketKind {
  SIMPLII,
  TANGERINE,
  NEUTRAL,
}

@Immutable
data class AccountBucketPillStyle(
  val bucket: AccountBucketKind,
  val containerColor: Color,
  val contentColor: Color,
  val borderColor: Color,
  val glowColor: Color,
)

fun resolveAccountBucketKind(
  label: String?,
  role: AccountRole? = null,
): AccountBucketKind = when {
  isSimpliiIdentifier(label) -> AccountBucketKind.SIMPLII
  isTangerineIdentifier(label) -> AccountBucketKind.TANGERINE
  role == AccountRole.NEEDS -> AccountBucketKind.SIMPLII
  role == AccountRole.WANTS -> AccountBucketKind.TANGERINE
  else -> AccountBucketKind.NEUTRAL
}

/**
 * Resolves semantic bucket colors for the top account switcher pills on the expense entry screen:
 * - Simplii (or NEEDS bucket): semantic purple
 * - Tangerine (or WANTS bucket): semantic orange
 * - Combined (or OTHER/neutral): neutral white/gray
 *
 * The selected state receives a distinct high-contrast highlight border and glow color so active
 * selection clearly stands out from the normal semantic bucket colors.
 */
fun resolveAccountBucketPillStyle(
  label: String?,
  role: AccountRole?,
  selected: Boolean,
  isDark: Boolean,
  neutralUnselectedContainer: Color,
  neutralSelectedContainer: Color,
  neutralUnselectedContent: Color,
  neutralSelectedContent: Color,
  neutralUnselectedBorder: Color,
): AccountBucketPillStyle {
  val bucket = resolveAccountBucketKind(label = label, role = role)
  val activeHighlightBorder = if (isDark) Color(0xFFF3F5F7) else Color(0xFF11161C)

  return when (bucket) {
    AccountBucketKind.SIMPLII -> if (isDark) {
      AccountBucketPillStyle(
        bucket = bucket,
        containerColor = if (selected) {
          AccountSemanticColors.SimpliiPurpleBgDark
        } else {
          AccountSemanticColors.SimpliiPurpleBgDark.copy(alpha = 0.55f)
        },
        contentColor = if (selected) {
          AccountSemanticColors.SimpliiPurpleOnBgDark
        } else {
          AccountSemanticColors.SimpliiPurpleDark
        },
        borderColor = if (selected) {
          activeHighlightBorder
        } else {
          AccountSemanticColors.SimpliiPurpleDark.copy(alpha = 0.42f)
        },
        glowColor = AccountSemanticColors.SimpliiPurpleDark,
      )
    } else {
      AccountBucketPillStyle(
        bucket = bucket,
        containerColor = if (selected) {
          AccountSemanticColors.SimpliiPurpleBgLight
        } else {
          AccountSemanticColors.SimpliiPurpleBgLight.copy(alpha = 0.60f)
        },
        contentColor = if (selected) {
          AccountSemanticColors.SimpliiPurpleOnBgLight
        } else {
          AccountSemanticColors.SimpliiPurpleLight
        },
        borderColor = if (selected) {
          AccountSemanticColors.SimpliiPurpleOnBgLight
        } else {
          AccountSemanticColors.SimpliiPurpleLight.copy(alpha = 0.35f)
        },
        glowColor = AccountSemanticColors.SimpliiPurpleLight,
      )
    }

    AccountBucketKind.TANGERINE -> if (isDark) {
      AccountBucketPillStyle(
        bucket = bucket,
        containerColor = if (selected) {
          AccountSemanticColors.TangerineOrangeBgDark
        } else {
          AccountSemanticColors.TangerineOrangeBgDark.copy(alpha = 0.55f)
        },
        contentColor = if (selected) {
          AccountSemanticColors.TangerineOrangeOnBgDark
        } else {
          AccountSemanticColors.TangerineOrangeDark
        },
        borderColor = if (selected) {
          activeHighlightBorder
        } else {
          AccountSemanticColors.TangerineOrangeDark.copy(alpha = 0.42f)
        },
        glowColor = AccountSemanticColors.TangerineOrangeDark,
      )
    } else {
      AccountBucketPillStyle(
        bucket = bucket,
        containerColor = if (selected) {
          AccountSemanticColors.TangerineOrangeBgLight
        } else {
          AccountSemanticColors.TangerineOrangeBgLight.copy(alpha = 0.60f)
        },
        contentColor = if (selected) {
          AccountSemanticColors.TangerineOrangeOnBgLight
        } else {
          AccountSemanticColors.TangerineOrangeLight
        },
        borderColor = if (selected) {
          AccountSemanticColors.TangerineOrangeOnBgLight
        } else {
          AccountSemanticColors.TangerineOrangeLight.copy(alpha = 0.35f)
        },
        glowColor = AccountSemanticColors.TangerineOrangeLight,
      )
    }

    AccountBucketKind.NEUTRAL -> AccountBucketPillStyle(
      bucket = bucket,
      containerColor = if (selected) neutralSelectedContainer else neutralUnselectedContainer,
      contentColor = if (selected) neutralSelectedContent else neutralUnselectedContent,
      borderColor = if (selected) activeHighlightBorder else neutralUnselectedBorder,
      glowColor = if (isDark) Color(0xFFE2E8F0) else Color(0xFF4B5563),
    )
  }
}
