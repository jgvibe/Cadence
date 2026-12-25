package com.example.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.CardStyle
import com.example.model.NavPillMode
import com.example.ui.MainTab
import com.example.ui.theme.CadenceAppearance
import com.example.ui.theme.CadenceTheme

private data class NavPillTabSpec(
  val tab: MainTab,
  @StringRes val labelRes: Int,
  @DrawableRes val iconRes: Int,
  val tagSuffix: String,
)

private val NavPillTabs: List<NavPillTabSpec> = MainTab.entries.map { tab ->
  when (tab) {
    MainTab.DMZ -> NavPillTabSpec(
      tab = MainTab.DMZ,
      labelRes = R.string.nav_pill_dmz,
      iconRes = R.drawable.ic_nav_dmz,
      tagSuffix = "dmz",
    )
    MainTab.HOME -> NavPillTabSpec(
      tab = MainTab.HOME,
      labelRes = R.string.nav_home,
      iconRes = R.drawable.ic_nav_home,
      tagSuffix = "home",
    )
    MainTab.HISTORY -> NavPillTabSpec(
      tab = MainTab.HISTORY,
      labelRes = R.string.nav_history,
      iconRes = R.drawable.ic_nav_history,
      tagSuffix = "history",
    )
  }
}

/**
 * Floating bottom navigation dock bound directly to [MainTab.entries] page order.
 * Supports all 5 [NavPillMode] display modes, including the original 3-dot legacy indicator.
 * Also reused directly inside Settings for the live interactive preview.
 */
@Composable
fun FloatingNavPill(
  currentPage: Int,
  mode: NavPillMode,
  onSelectPage: (Int) -> Unit,
  modifier: Modifier = Modifier,
  testTagPrefix: String = "nav_pill",
) {
  if (mode == NavPillMode.LEGACY_DOTS) {
    LegacyPagerDotIndicator(
      currentPage = currentPage,
      onSelectPage = onSelectPage,
      modifier = modifier,
      testTagPrefix = testTagPrefix,
    )
    return
  }

  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val haptics = LocalHapticFeedback.current

  val shellBorderColor = if (tokens.appearance.cardStyle == CardStyle.OUTLINED_ACCENT) {
    cs.primary.copy(alpha = if (tokens.isDark) 0.35f else 0.45f)
  } else {
    cs.outline
  }

  Box(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 4.dp),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = CircleShape,
      color = cs.surfaceContainer,
      border = BorderStroke(1.dp, shellBorderColor),
      shadowElevation = if (tokens.isDark) 6.dp else 3.dp,
      modifier = Modifier
        .height(48.dp)
        .testTag("${testTagPrefix}_container"),
    ) {
      Row(
        modifier = Modifier
          .fillMaxHeight()
          .padding(horizontal = 4.dp)
          .animateContentSize(
            animationSpec = spring(
              dampingRatio = Spring.DampingRatioNoBouncy,
              stiffness = Spring.StiffnessMediumLow,
            ),
          ),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        NavPillTabs.forEach { spec ->
          val pageIndex = spec.tab.ordinal
          val isSelected = currentPage == pageIndex
          val label = stringResource(spec.labelRes)

          NavPillTabItem(
            label = label,
            iconRes = spec.iconRes,
            isSelected = isSelected,
            mode = mode,
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSelectPage(pageIndex)
            },
            modifier = Modifier.testTag("${testTagPrefix}_tab_${spec.tagSuffix}"),
          )
        }
      }
    }
  }
}

/**
 * Standalone Settings gear that sits outside the nav pill, using the same
 * surface, border, and elevation tokens as [FloatingNavPill].
 * [appearance] is applied so the circle fill, accent ring, and icon follow
 * the active theme wherever this button is composed.
 */
@Composable
fun SettingsGearButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  appearance: CadenceAppearance = CadenceTheme.tokens.appearance,
) {
  CadenceTheme(appearance = appearance) {
    val cs = MaterialTheme.colorScheme
    val tokens = CadenceTheme.tokens
    val haptics = LocalHapticFeedback.current
    val circleBorderColor = cs.primary.copy(alpha = if (tokens.isDark) 0.45f else 0.55f)

    Surface(
      shape = CircleShape,
      color = cs.surfaceContainer,
      contentColor = cs.primary,
      border = BorderStroke(1.dp, circleBorderColor),
      shadowElevation = if (tokens.isDark) 6.dp else 3.dp,
      modifier = modifier
        .size(48.dp)
        .testTag("home_settings_button"),
    ) {
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .fillMaxSize()
          .clip(CircleShape)
          .clickable(
            role = Role.Button,
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onClick()
            },
          ),
      ) {
        Icon(
          imageVector = Icons.Outlined.Settings,
          contentDescription = stringResource(R.string.nav_settings),
          tint = cs.primary,
          modifier = Modifier.size(22.dp),
        )
      }
    }
  }
}

@Composable
private fun NavPillTabItem(
  label: String,
  @DrawableRes iconRes: Int,
  isSelected: Boolean,
  mode: NavPillMode,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  val capsuleBg by animateColorAsState(
    targetValue = if (isSelected) cs.primaryContainer else Color.Transparent,
    animationSpec = tween(180),
    label = "nav_pill_capsule_bg",
  )
  val capsuleBorder by animateColorAsState(
    targetValue = if (isSelected) {
      cs.primary.copy(alpha = if (tokens.isDark) 0.42f else 0.30f)
    } else {
      Color.Transparent
    },
    animationSpec = tween(180),
    label = "nav_pill_capsule_border",
  )
  val contentTint by animateColorAsState(
    targetValue = if (isSelected) cs.primary else tokens.textTertiary,
    animationSpec = tween(180),
    label = "nav_pill_content_tint",
  )

  val horizontalPadding by animateDpAsState(
    targetValue = when (mode) {
      NavPillMode.ACTIVE_EXPANDED -> if (isSelected) 14.dp else 13.dp
      NavPillMode.ICONS_ONLY -> 15.dp
      NavPillMode.TITLE_ONLY -> 15.dp
      NavPillMode.ICON_AND_TITLE -> 11.dp
      NavPillMode.LEGACY_DOTS -> 12.dp
    },
    animationSpec = tween(180),
    label = "nav_pill_h_padding",
  )

  val showIcon = mode != NavPillMode.TITLE_ONLY
  val iconSize = if (mode == NavPillMode.ICON_AND_TITLE) 20.dp else 22.dp

  // Outer Box keeps a full 48dp vertical touch target inside the 48dp pill;
  // inner Box renders the sleek 40dp active capsule with 4dp top/bottom inset.
  Box(
    contentAlignment = Alignment.Center,
    modifier = modifier
      .fillMaxHeight()
      .widthIn(min = 50.dp)
      .clip(CircleShape)
      .semantics {
        contentDescription = label
        selected = isSelected
      }
      .clickable(
        role = Role.Tab,
        onClick = onClick,
      )
      .padding(vertical = 4.dp),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
      modifier = Modifier
        .fillMaxHeight()
        .clip(CircleShape)
        .background(capsuleBg)
        .border(1.dp, capsuleBorder, CircleShape)
        .padding(horizontal = horizontalPadding),
    ) {
      if (showIcon) {
        Icon(
          painter = painterResource(iconRes),
          contentDescription = null,
          tint = contentTint,
          modifier = Modifier.size(iconSize),
        )
      }

      when (mode) {
        NavPillMode.ACTIVE_EXPANDED -> {
          AnimatedVisibility(
            visible = isSelected,
            enter = fadeIn(tween(180)) + expandHorizontally(
              expandFrom = Alignment.Start,
              animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium,
              ),
            ),
            exit = fadeOut(tween(120)) + shrinkHorizontally(
              shrinkTowards = Alignment.Start,
              animationSpec = tween(150),
            ),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Spacer(modifier = Modifier.width(6.dp))
              NavPillLabel(text = label, color = contentTint, isSelected = isSelected)
            }
          }
        }

        NavPillMode.TITLE_ONLY -> {
          NavPillLabel(text = label, color = contentTint, isSelected = isSelected)
        }

        NavPillMode.ICON_AND_TITLE -> {
          Spacer(modifier = Modifier.width(5.dp))
          NavPillLabel(text = label, color = contentTint, isSelected = isSelected)
        }

        NavPillMode.ICONS_ONLY, NavPillMode.LEGACY_DOTS -> Unit
      }
    }
  }
}

@Composable
private fun NavPillLabel(
  text: String,
  color: Color,
  isSelected: Boolean,
) {
  Text(
    text = text,
    style = MaterialTheme.typography.labelMedium.copy(
      fontSize = 12.sp,
      fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
      color = color,
      letterSpacing = 0.1.sp,
    ),
    maxLines = 1,
    softWrap = false,
  )
}

@Composable
private fun LegacyPagerDotIndicator(
  currentPage: Int,
  onSelectPage: (Int) -> Unit,
  modifier: Modifier = Modifier,
  testTagPrefix: String = "nav_pill",
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val containerTag = if (testTagPrefix == "nav_pill") "pager_dot_indicator" else "${testTagPrefix}_dot_indicator"

  Row(
    modifier = modifier
      .fillMaxWidth()
      .height(20.dp)
      .testTag(containerTag),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    NavPillTabs.forEach { spec ->
      val pageIndex = spec.tab.ordinal
      val isSelected = currentPage == pageIndex
      val label = stringResource(
        when (spec.tab) {
          MainTab.DMZ -> R.string.nav_dmz
          MainTab.HOME -> R.string.nav_home
          MainTab.HISTORY -> R.string.nav_history
        },
      )
      val dotWidth by animateDpAsState(
        targetValue = if (isSelected) 18.dp else 6.dp,
        animationSpec = tween(180),
        label = "pager_dot_width",
      )
      val dotColor by animateColorAsState(
        targetValue = if (isSelected) cs.primary else tokens.textTertiary.copy(alpha = 0.35f),
        animationSpec = tween(180),
        label = "pager_dot_color",
      )
      val dotTag = if (testTagPrefix == "nav_pill") {
        "pager_dot_${spec.tagSuffix}"
      } else {
        "${testTagPrefix}_dot_${spec.tagSuffix}"
      }
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .width(48.dp)
          .fillMaxHeight()
          .semantics {
            contentDescription = label
            selected = isSelected
          }
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            role = Role.Tab,
            onClick = { onSelectPage(pageIndex) },
          )
          .testTag(dotTag),
      ) {
        Box(
          modifier = Modifier
            .width(dotWidth)
            .height(6.dp)
            .clip(CircleShape)
            .background(dotColor),
        )
      }
    }
  }
}
