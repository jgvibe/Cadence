package com.example.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.NavPillMode
import com.example.ui.MainTab
import com.example.ui.navigation.FloatingNavPill
import com.example.ui.theme.CadenceTheme

@Composable
fun NavigationPillSectionCard(
  selectedMode: NavPillMode,
  onSelectMode: (NavPillMode) -> Unit,
  modifier: Modifier = Modifier,
) {
  val tokens = CadenceTheme.tokens
  val cs = MaterialTheme.colorScheme
  var expanded by remember { mutableStateOf(true) }
  // Local preview tab state; tapping preview tabs never mutates the real HorizontalPager.
  var previewPage by remember { mutableIntStateOf(MainTab.HOME.ordinal) }

  val modeLabelRes = when (selectedMode) {
    NavPillMode.ACTIVE_EXPANDED -> R.string.nav_pill_mode_active_expanded
    NavPillMode.ICONS_ONLY -> R.string.nav_pill_mode_icons_only
    NavPillMode.TITLE_ONLY -> R.string.nav_pill_mode_title_only
    NavPillMode.ICON_AND_TITLE -> R.string.nav_pill_mode_icon_and_title
    NavPillMode.LEGACY_DOTS -> R.string.nav_pill_mode_legacy_dots
  }

  Surface(
    shape = tokens.cardShape,
    color = tokens.cardColor,
    border = tokens.cardBorder(),
    modifier = modifier
      .fillMaxWidth()
      .testTag("nav_pill_settings_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      // Collapsible header row
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clickable { expanded = !expanded }
          .padding(horizontal = 16.dp, vertical = 14.dp)
          .testTag("nav_pill_header_toggle"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_nav_home),
            contentDescription = null,
            tint = cs.primary,
            modifier = Modifier.size(20.dp),
          )
          Text(
            text = stringResource(R.string.settings_section_nav_pill),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = cs.onSurface,
          )
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (!expanded) {
            Text(
              text = stringResource(modeLabelRes),
              style = MaterialTheme.typography.labelSmall,
              color = tokens.textTertiary,
            )
          }
          Icon(
            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = stringResource(
              if (expanded) R.string.cd_collapse_section else R.string.cd_expand_section,
            ),
            tint = tokens.textSecondary,
          )
        }
      }

      AnimatedVisibility(visible = expanded) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 14.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          HorizontalDivider(color = tokens.dividerColor, thickness = 0.5.dp)

          // Live interactive preview at the top of the section
          Surface(
            shape = tokens.smallShape,
            color = cs.background,
            border = tokens.chipBorder(selected = false),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("nav_pill_live_preview"),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .height(56.dp),
                contentAlignment = Alignment.Center,
              ) {
                FloatingNavPill(
                  currentPage = previewPage,
                  mode = selectedMode,
                  onSelectPage = { previewPage = it },
                  testTagPrefix = "nav_pill_preview",
                )
              }
              Text(
                text = stringResource(R.string.nav_pill_preview_hint),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = tokens.textTertiary,
              )
            }
          }

          Text(
            text = stringResource(R.string.nav_pill_mode_label),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = tokens.textSecondary,
          )

          // Single-select chip picker for the 5 display modes (3 + 2 neat rows, zero clipping)
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              NavPillModeChip(
                mode = NavPillMode.ACTIVE_EXPANDED,
                label = stringResource(R.string.nav_pill_mode_active_expanded),
                selected = selectedMode == NavPillMode.ACTIVE_EXPANDED,
                onSelect = onSelectMode,
                modifier = Modifier.weight(1.35f),
              )
              NavPillModeChip(
                mode = NavPillMode.ICONS_ONLY,
                label = stringResource(R.string.nav_pill_mode_icons_only),
                selected = selectedMode == NavPillMode.ICONS_ONLY,
                onSelect = onSelectMode,
                modifier = Modifier.weight(1f),
              )
              NavPillModeChip(
                mode = NavPillMode.TITLE_ONLY,
                label = stringResource(R.string.nav_pill_mode_title_only),
                selected = selectedMode == NavPillMode.TITLE_ONLY,
                onSelect = onSelectMode,
                modifier = Modifier.weight(1f),
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              NavPillModeChip(
                mode = NavPillMode.ICON_AND_TITLE,
                label = stringResource(R.string.nav_pill_mode_icon_and_title),
                selected = selectedMode == NavPillMode.ICON_AND_TITLE,
                onSelect = onSelectMode,
                modifier = Modifier.weight(1f),
              )
              NavPillModeChip(
                mode = NavPillMode.LEGACY_DOTS,
                label = stringResource(R.string.nav_pill_mode_legacy_dots),
                selected = selectedMode == NavPillMode.LEGACY_DOTS,
                onSelect = onSelectMode,
                modifier = Modifier.weight(1f),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun NavPillModeChip(
  mode: NavPillMode,
  label: String,
  selected: Boolean,
  onSelect: (NavPillMode) -> Unit,
  modifier: Modifier = Modifier,
) {
  val tokens = CadenceTheme.tokens
  val cs = MaterialTheme.colorScheme

  Surface(
    shape = tokens.chipShape,
    color = if (selected) cs.primaryContainer else cs.surfaceContainer,
    border = tokens.chipBorder(selected = selected),
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(tokens.chipShape)
      .semantics { this.selected = selected }
      .clickable(
        role = Role.RadioButton,
        onClick = { onSelect(mode) },
      )
      .testTag("nav_pill_mode_${mode.name.lowercase()}"),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
          color = if (selected) cs.primary else tokens.textSecondary,
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
