package com.example.ui.settings

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AccentPreset
import com.example.model.AmountFontStyle
import com.example.model.AppSettings
import com.example.model.CardStyle
import com.example.model.CornerStyle
import com.example.model.ThemeMode
import com.example.ui.theme.CadenceTheme
import com.example.ui.theme.SwatchAmber
import com.example.ui.theme.SwatchCrimson
import com.example.ui.theme.SwatchCyan
import com.example.ui.theme.SwatchEmerald
import com.example.ui.theme.SwatchViolet

@Composable
fun AppearanceSectionCard(
  settings: AppSettings,
  onSelectThemeMode: (ThemeMode) -> Unit,
  onSelectAccentPreset: (AccentPreset) -> Unit,
  onSelectCardStyle: (CardStyle) -> Unit,
  onSelectCornerStyle: (CornerStyle) -> Unit,
  onSelectAmountFontStyle: (AmountFontStyle) -> Unit,
  onResetAppearance: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val tokens = CadenceTheme.tokens
  val cs = MaterialTheme.colorScheme
  var expanded by remember { mutableStateOf(true) }

  Surface(
    shape = tokens.cardShape,
    color = tokens.cardColor,
    border = tokens.cardBorder(),
    modifier = modifier
      .fillMaxWidth()
      .testTag("appearance_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      // Header row (collapsible)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clickable { expanded = !expanded }
          .padding(horizontal = 16.dp, vertical = 14.dp)
          .testTag("appearance_header_toggle"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.Palette,
            contentDescription = null,
            tint = cs.primary,
            modifier = Modifier.size(20.dp),
          )
          Text(
            text = stringResource(R.string.settings_section_appearance),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = cs.onSurface,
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

      // Always-visible compact live preview strip
      AppearanceLivePreviewStrip(
        modifier = Modifier.padding(horizontal = 16.dp),
      )
      Spacer(modifier = Modifier.height(12.dp))

      AnimatedVisibility(visible = expanded) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 12.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          HorizontalDivider(color = tokens.dividerColor, thickness = 0.5.dp)

          // Theme Mode
          AppearanceControlLabel(text = stringResource(R.string.appearance_theme_mode))
          SegmentedOptionRow(
            options = listOf(
              ThemeMode.OLED_BLACK to stringResource(R.string.theme_oled_black),
              ThemeMode.SOFT_DARK to stringResource(R.string.theme_soft_dark),
              ThemeMode.LIGHT to stringResource(R.string.theme_light),
              ThemeMode.SYSTEM to stringResource(R.string.theme_system),
            ),
            selected = settings.themeMode,
            onSelect = onSelectThemeMode,
            tagPrefix = "theme_mode",
          )

          // Accent Color Swatches
          AppearanceControlLabel(text = stringResource(R.string.appearance_accent_color))
          AccentSwatchRow(
            selected = settings.accentPreset,
            onSelect = onSelectAccentPreset,
          )

          // Card Style
          AppearanceControlLabel(text = stringResource(R.string.appearance_card_style))
          SegmentedOptionRow(
            options = listOf(
              CardStyle.MINIMAL to stringResource(R.string.card_style_minimal),
              CardStyle.OUTLINED_ACCENT to stringResource(R.string.card_style_outlined_accent),
              CardStyle.TONAL to stringResource(R.string.card_style_tonal),
            ),
            selected = settings.cardStyle,
            onSelect = onSelectCardStyle,
            tagPrefix = "card_style",
          )

          // Corner Style
          AppearanceControlLabel(text = stringResource(R.string.appearance_corner_style))
          SegmentedOptionRow(
            options = listOf(
              CornerStyle.SHARP to stringResource(R.string.corner_sharp),
              CornerStyle.BALANCED to stringResource(R.string.corner_balanced),
              CornerStyle.PILL to stringResource(R.string.corner_pill),
            ),
            selected = settings.cornerStyle,
            onSelect = onSelectCornerStyle,
            tagPrefix = "corner_style",
          )

          // Amount Readout Font
          AppearanceControlLabel(text = stringResource(R.string.appearance_amount_font))
          SegmentedOptionRow(
            options = listOf(
              AmountFontStyle.TABULAR_MONO to stringResource(R.string.font_tabular_mono),
              AmountFontStyle.CLEAN_SANS to stringResource(R.string.font_clean_sans),
            ),
            selected = settings.amountFontStyle,
            onSelect = onSelectAmountFontStyle,
            tagPrefix = "amount_font",
          )

          // Reset Appearance button
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
          ) {
            TextButton(
              onClick = onResetAppearance,
              modifier = Modifier.testTag("reset_appearance_button"),
            ) {
              Text(
                text = stringResource(R.string.appearance_reset),
                style = MaterialTheme.typography.labelMedium,
                color = tokens.textSecondary,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AppearanceLivePreviewStrip(
  modifier: Modifier = Modifier,
) {
  val tokens = CadenceTheme.tokens
  val cs = MaterialTheme.colorScheme

  Surface(
    shape = tokens.smallShape,
    color = cs.surfaceContainer,
    border = tokens.chipBorder(selected = false),
    modifier = modifier
      .fillMaxWidth()
      .testTag("appearance_live_preview"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = stringResource(R.string.appearance_preview_label),
          style = MaterialTheme.typography.labelSmall,
          color = tokens.textTertiary,
        )
        Text(
          text = stringResource(R.string.appearance_preview_amount),
          style = tokens.moneyTitleStyle.copy(color = cs.onSurface),
          maxLines = 1,
        )
      }

      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        // Semantic GREEN status pill (independent from accent color)
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = tokens.statusGreenBg,
          border = BorderStroke(1.dp, tokens.statusGreen.copy(alpha = 0.45f)),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.CheckCircle,
              contentDescription = null,
              tint = tokens.statusGreen,
              modifier = Modifier.size(11.dp),
            )
            Text(
              text = stringResource(R.string.status_green),
              style = MaterialTheme.typography.labelSmall.copy(
                color = tokens.statusGreenOnBg,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
              ),
            )
          }
        }

        // Sample accent button
        Surface(
          shape = tokens.buttonShape,
          color = cs.primary,
        ) {
          Text(
            text = stringResource(R.string.appearance_preview_button),
            style = MaterialTheme.typography.labelSmall.copy(
              color = cs.onPrimary,
              fontWeight = FontWeight.Bold,
            ),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun AppearanceControlLabel(text: String) {
  Text(
    text = text,
    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
    color = CadenceTheme.tokens.textSecondary,
  )
}

@Composable
private fun <T : Enum<T>> SegmentedOptionRow(
  options: List<Pair<T, String>>,
  selected: T,
  onSelect: (T) -> Unit,
  tagPrefix: String,
) {
  val tokens = CadenceTheme.tokens
  val cs = MaterialTheme.colorScheme

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    options.forEach { (value, label) ->
      val isSelected = value == selected
      Surface(
        shape = tokens.chipShape,
        color = if (isSelected) cs.primaryContainer else cs.surfaceContainer,
        border = tokens.chipBorder(selected = isSelected),
        modifier = Modifier
          .weight(1f)
          .minimumInteractiveComponentSize()
          .clip(tokens.chipShape)
          .clickable { onSelect(value) }
          .testTag("${tagPrefix}_${value.name.lowercase()}"),
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
        ) {
          Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
              fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
              color = if (isSelected) cs.primary else tokens.textSecondary,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun AccentSwatchRow(
  selected: AccentPreset,
  onSelect: (AccentPreset) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val dynamicSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

  val swatches = listOf(
    Triple(AccentPreset.EMERALD, SwatchEmerald, R.string.accent_emerald),
    Triple(AccentPreset.CRIMSON, SwatchCrimson, R.string.accent_crimson),
    Triple(AccentPreset.CYAN, SwatchCyan, R.string.accent_cyan),
    Triple(AccentPreset.VIOLET, SwatchViolet, R.string.accent_violet),
    Triple(AccentPreset.AMBER, SwatchAmber, R.string.accent_amber),
    Triple(AccentPreset.DYNAMIC_WALLPAPER, cs.primary, R.string.accent_dynamic),
  )

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    swatches.forEach { (preset, swatchColor, labelRes) ->
      val isSelected = selected == preset
      val isDynamic = preset == AccentPreset.DYNAMIC_WALLPAPER
      val label = stringResource(labelRes)

      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .clip(RoundedCornerShape(10.dp))
          .clickable { onSelect(preset) }
          .padding(horizontal = 2.dp, vertical = 2.dp)
          .testTag("accent_swatch_${preset.name.lowercase()}"),
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .then(
              if (isSelected) {
                Modifier.border(2.dp, cs.onSurface, CircleShape)
              } else {
                Modifier.border(1.dp, tokens.cardBorderColor, CircleShape)
              },
            )
            .padding(3.dp),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .size(30.dp)
              .clip(CircleShape)
              .then(
                if (isDynamic) {
                  Modifier.background(
                    brush = Brush.sweepGradient(
                      colors = listOf(
                        SwatchEmerald,
                        SwatchCyan,
                        SwatchViolet,
                        SwatchCrimson,
                        SwatchAmber,
                        SwatchEmerald,
                      ),
                    ),
                  )
                } else {
                  Modifier.background(swatchColor)
                },
              ),
          ) {
            when {
              isSelected -> Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = stringResource(R.string.cd_accent_selected),
                tint = if (preset == AccentPreset.CRIMSON || preset == AccentPreset.VIOLET) {
                  Color.White
                } else {
                  Color(0xFF0A0A0A)
                },
                modifier = Modifier.size(16.dp),
              )
              isDynamic && dynamicSupported -> Icon(
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(14.dp),
              )
            }
          }
        }
        Text(
          text = label,
          style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 10.sp,
            color = if (isSelected) cs.onSurface else tokens.textTertiary,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
          ),
          maxLines = 1,
        )
      }
    }
  }
}
