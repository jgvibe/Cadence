package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import com.example.model.AccountRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountColorsTest {

  private val neutralFg = Color(0xFFA0AAB4)
  private val neutralBg = Color(0xFF191919)

  @Test
  fun hasCoPresentAccounts_requiresBothNeedsAndWants() {
    assertFalse(hasCoPresentAccounts(hasNeeds = false, hasWants = false))
    assertFalse(hasCoPresentAccounts(hasNeeds = true, hasWants = false))
    assertFalse(hasCoPresentAccounts(hasNeeds = false, hasWants = true))
    assertTrue(hasCoPresentAccounts(hasNeeds = true, hasWants = true))
  }

  @Test
  fun hasCoPresentAccountLabels_requiresBothSimpliiAndTangerine() {
    assertFalse(hasCoPresentAccountLabels(emptyList()))
    assertFalse(hasCoPresentAccountLabels(listOf("Simplii")))
    assertFalse(hasCoPresentAccountLabels(listOf("Tangerine")))
    assertFalse(hasCoPresentAccountLabels(listOf("Simplii", "Income")))
    assertFalse(hasCoPresentAccountLabels(listOf("Tangerine", "Income")))
    assertFalse(hasCoPresentAccountLabels(listOf("Needs", "Wants")))
    assertFalse(hasCoPresentAccountLabels(listOf("Checking", "Tangerine")))
    assertTrue(hasCoPresentAccountLabels(listOf("Simplii", "Tangerine")))
    assertTrue(hasCoPresentAccountLabels(listOf("tangerine", "simplii", "Income")))
  }

  @Test
  fun resolveAccountLabelColors_colorsSimpliiPurpleAndTangerineOrangeOnlyWhenCoPresent() {
    val coPresentGroup = listOf("Tangerine", "Simplii", "Income")

    val simpliiDark = resolveAccountLabelColors(
      label = "Simplii",
      renderedLabels = coPresentGroup,
      isDark = true,
      neutralForeground = neutralFg,
      neutralBackground = neutralBg,
    )
    assertEquals(AccountSemanticColors.SimpliiPurpleDark, simpliiDark.foreground)
    assertEquals(AccountSemanticColors.SimpliiPurpleBgDark, simpliiDark.background)

    val tangerineDark = resolveAccountLabelColors(
      label = "Tangerine",
      renderedLabels = coPresentGroup,
      isDark = true,
      neutralForeground = neutralFg,
      neutralBackground = neutralBg,
    )
    assertEquals(AccountSemanticColors.TangerineOrangeDark, tangerineDark.foreground)
    assertEquals(AccountSemanticColors.TangerineOrangeBgDark, tangerineDark.background)

    val incomeInCoPresentGroup = resolveAccountLabelColors(
      label = "Income",
      renderedLabels = coPresentGroup,
      isDark = true,
      neutralForeground = neutralFg,
      neutralBackground = neutralBg,
    )
    assertEquals(neutralFg, incomeInCoPresentGroup.foreground)
    assertEquals(neutralBg, incomeInCoPresentGroup.background)

    // Single-account views stay strictly neutral
    val singleTangerine = resolveAccountLabelColors(
      label = "Tangerine",
      renderedLabels = listOf("Tangerine", "Income"),
      isDark = true,
      neutralForeground = neutralFg,
      neutralBackground = neutralBg,
    )
    assertEquals(neutralFg, singleTangerine.foreground)
    assertEquals(neutralBg, singleTangerine.background)

    val singleSimplii = resolveAccountLabelColors(
      label = "Simplii",
      renderedLabels = listOf("Simplii", "Income"),
      isDark = false,
      neutralForeground = neutralFg,
      neutralBackground = neutralBg,
    )
    assertEquals(neutralFg, singleSimplii.foreground)
    assertEquals(neutralBg, singleSimplii.background)
  }

  @Test
  fun hasCoPresentAccountRoles_ignoresOtherRole() {
    assertFalse(hasCoPresentAccountRoles(emptyList()))
    assertFalse(hasCoPresentAccountRoles(listOf(AccountRole.NEEDS, AccountRole.OTHER)))
    assertFalse(hasCoPresentAccountRoles(listOf(AccountRole.WANTS, AccountRole.OTHER)))
    assertTrue(hasCoPresentAccountRoles(listOf(AccountRole.NEEDS, AccountRole.WANTS, AccountRole.OTHER)))
  }

  @Test
  fun resolveAccountRoleColors_returnsNeutralWhenNotCoPresent() {
    val needsAlone = resolveAccountRoleColors(
      role = AccountRole.NEEDS,
      bothAccountsPresent = false,
      isDark = true,
      neutralForeground = neutralFg,
      neutralBackground = neutralBg,
    )
    assertEquals(neutralFg, needsAlone.foreground)
    assertEquals(neutralBg, needsAlone.background)

    val wantsAlone = resolveAccountRoleColors(
      role = AccountRole.WANTS,
      bothAccountsPresent = false,
      isDark = false,
      neutralForeground = neutralFg,
      neutralBackground = neutralBg,
    )
    assertEquals(neutralFg, wantsAlone.foreground)
    assertEquals(neutralBg, wantsAlone.background)
  }

  @Test
  fun resolveAccountRoleColors_returnsPurpleForNeedsAndOrangeForWantsWhenCoPresent() {
    val needsDark = resolveAccountRoleColors(
      role = AccountRole.NEEDS,
      bothAccountsPresent = true,
      isDark = true,
      neutralForeground = neutralFg,
      neutralBackground = neutralBg,
    )
    assertEquals(AccountSemanticColors.NeedsPurpleDark, needsDark.foreground)
    assertEquals(AccountSemanticColors.NeedsPurpleBgDark, needsDark.background)

    val wantsDark = resolveAccountRoleColors(
      role = AccountRole.WANTS,
      bothAccountsPresent = true,
      isDark = true,
      neutralForeground = neutralFg,
      neutralBackground = neutralBg,
    )
    assertEquals(AccountSemanticColors.WantsOrangeDark, wantsDark.foreground)
    assertEquals(AccountSemanticColors.WantsOrangeBgDark, wantsDark.background)

    val needsLight = resolveAccountRoleColors(
      role = AccountRole.NEEDS,
      bothAccountsPresent = true,
      isDark = false,
      neutralForeground = neutralFg,
      neutralBackground = neutralBg,
    )
    assertEquals(AccountSemanticColors.NeedsPurpleLight, needsLight.foreground)

    val wantsLight = resolveAccountRoleColors(
      role = AccountRole.WANTS,
      bothAccountsPresent = true,
      isDark = false,
      neutralForeground = neutralFg,
      neutralBackground = neutralBg,
    )
    assertEquals(AccountSemanticColors.WantsOrangeLight, wantsLight.foreground)
  }

  @Test
  fun resolveAccountRoleColors_returnsNeutralForOtherOrNull() {
    val other = resolveAccountRoleColors(
      role = AccountRole.OTHER,
      bothAccountsPresent = true,
      isDark = true,
      neutralForeground = neutralFg,
      neutralBackground = neutralBg,
    )
    assertEquals(neutralFg, other.foreground)
    assertEquals(neutralBg, other.background)

    val missing = resolveAccountRoleColors(
      role = null,
      bothAccountsPresent = true,
      isDark = true,
      neutralForeground = neutralFg,
      neutralBackground = neutralBg,
    )
    assertEquals(neutralFg, missing.foreground)
    assertEquals(neutralBg, missing.background)
  }

  @Test
  fun resolveAccountBucketPillStyle_appliesSemanticPurpleOrangeAndNeutralWithDistinctActiveBorder() {
    val neutralUnselectedBg = Color(0xFF0A0A0A)
    val neutralSelectedBg = Color(0xFF222222)
    val neutralUnselectedFg = Color(0xFFA0AAB4)
    val neutralSelectedFg = Color(0xFFF3F5F7)
    val neutralBorder = Color(0xFF383838)

    val simpliiSelected = resolveAccountBucketPillStyle(
      label = "Simplii",
      role = AccountRole.NEEDS,
      selected = true,
      isDark = true,
      neutralUnselectedContainer = neutralUnselectedBg,
      neutralSelectedContainer = neutralSelectedBg,
      neutralUnselectedContent = neutralUnselectedFg,
      neutralSelectedContent = neutralSelectedFg,
      neutralUnselectedBorder = neutralBorder,
    )
    val simpliiUnselected = resolveAccountBucketPillStyle(
      label = "Simplii",
      role = AccountRole.NEEDS,
      selected = false,
      isDark = true,
      neutralUnselectedContainer = neutralUnselectedBg,
      neutralSelectedContainer = neutralSelectedBg,
      neutralUnselectedContent = neutralUnselectedFg,
      neutralSelectedContent = neutralSelectedFg,
      neutralUnselectedBorder = neutralBorder,
    )
    assertEquals(AccountBucketKind.SIMPLII, simpliiSelected.bucket)
    assertEquals(AccountSemanticColors.SimpliiPurpleBgDark, simpliiSelected.containerColor)
    assertEquals(AccountSemanticColors.SimpliiPurpleOnBgDark, simpliiSelected.contentColor)
    assertEquals(AccountSemanticColors.SimpliiPurpleDark, simpliiUnselected.contentColor)
    assertEquals(AccountSemanticColors.SimpliiPurpleDark, simpliiSelected.glowColor)
    assertTrue(simpliiSelected.borderColor != simpliiUnselected.borderColor)
    assertTrue(simpliiSelected.borderColor != AccountSemanticColors.SimpliiPurpleDark)

    val tangerineSelected = resolveAccountBucketPillStyle(
      label = "Tangerine",
      role = AccountRole.WANTS,
      selected = true,
      isDark = true,
      neutralUnselectedContainer = neutralUnselectedBg,
      neutralSelectedContainer = neutralSelectedBg,
      neutralUnselectedContent = neutralUnselectedFg,
      neutralSelectedContent = neutralSelectedFg,
      neutralUnselectedBorder = neutralBorder,
    )
    val tangerineUnselected = resolveAccountBucketPillStyle(
      label = "Tangerine",
      role = AccountRole.WANTS,
      selected = false,
      isDark = true,
      neutralUnselectedContainer = neutralUnselectedBg,
      neutralSelectedContainer = neutralSelectedBg,
      neutralUnselectedContent = neutralUnselectedFg,
      neutralSelectedContent = neutralSelectedFg,
      neutralUnselectedBorder = neutralBorder,
    )
    assertEquals(AccountBucketKind.TANGERINE, tangerineSelected.bucket)
    assertEquals(AccountSemanticColors.TangerineOrangeBgDark, tangerineSelected.containerColor)
    assertEquals(AccountSemanticColors.TangerineOrangeOnBgDark, tangerineSelected.contentColor)
    assertEquals(AccountSemanticColors.TangerineOrangeDark, tangerineUnselected.contentColor)
    assertEquals(AccountSemanticColors.TangerineOrangeDark, tangerineSelected.glowColor)
    assertTrue(tangerineSelected.borderColor != tangerineUnselected.borderColor)
    assertTrue(tangerineSelected.borderColor != AccountSemanticColors.TangerineOrangeDark)

    val combinedSelected = resolveAccountBucketPillStyle(
      label = "Combined",
      role = null,
      selected = true,
      isDark = true,
      neutralUnselectedContainer = neutralUnselectedBg,
      neutralSelectedContainer = neutralSelectedBg,
      neutralUnselectedContent = neutralUnselectedFg,
      neutralSelectedContent = neutralSelectedFg,
      neutralUnselectedBorder = neutralBorder,
    )
    val combinedUnselected = resolveAccountBucketPillStyle(
      label = "Combined",
      role = null,
      selected = false,
      isDark = true,
      neutralUnselectedContainer = neutralUnselectedBg,
      neutralSelectedContainer = neutralSelectedBg,
      neutralUnselectedContent = neutralUnselectedFg,
      neutralSelectedContent = neutralSelectedFg,
      neutralUnselectedBorder = neutralBorder,
    )
    assertEquals(AccountBucketKind.NEUTRAL, combinedSelected.bucket)
    assertEquals(neutralSelectedBg, combinedSelected.containerColor)
    assertEquals(neutralSelectedFg, combinedSelected.contentColor)
    assertEquals(neutralUnselectedBg, combinedUnselected.containerColor)
    assertEquals(neutralUnselectedFg, combinedUnselected.contentColor)
    assertTrue(combinedSelected.borderColor != combinedUnselected.borderColor)
  }
}
