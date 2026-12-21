package com.example.ui.rollover

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.RolloverDialogState
import com.example.ui.theme.CadenceTheme
import com.example.util.CurrencyFormatter
import kotlin.math.roundToInt

@Composable
fun MonthRolloverDialog(
  state: RolloverDialogState,
  onKeepPercentChange: (Int) -> Unit,
  onMakeTransferFirst: () -> Unit,
  onConfirmStartMonth: () -> Unit,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val summary = state.summary

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(
      dismissOnBackPress = state.isPreview,
      dismissOnClickOutside = state.isPreview,
      usePlatformDefaultWidth = false,
    ),
  ) {
    Surface(
      shape = tokens.cardShape,
      color = cs.surface,
      border = tokens.cardBorder(),
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .testTag("month_rollover_dialog"),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        if (state.isPreview) {
          Surface(
            shape = CircleShape,
            color = tokens.statusAmberBg,
            border = BorderStroke(1.dp, tokens.statusAmberOnBg.copy(alpha = 0.4f)),
          ) {
            Text(
              text = stringResource(R.string.rollover_preview_badge),
              style = MaterialTheme.typography.labelSmall.copy(
                color = tokens.statusAmberOnBg,
                fontWeight = FontWeight.Bold,
              ),
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Box(
            modifier = Modifier
              .size(44.dp)
              .clip(tokens.smallShape)
              .background(cs.primaryContainer),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Outlined.CalendarMonth,
              contentDescription = null,
              tint = cs.primary,
              modifier = Modifier.size(24.dp),
            )
          }
          Column {
            Text(
              text = stringResource(R.string.rollover_title, summary.newMonthName),
              style = MaterialTheme.typography.titleLarge,
              color = cs.onSurface,
            )
            Text(
              text = stringResource(R.string.rollover_subtitle, summary.closingMonthName),
              style = MaterialTheme.typography.bodySmall,
              color = tokens.textSecondary,
            )
          }
        }

        // Closing Month Summary Cards
        if (summary.needsRows.isNotEmpty() || summary.wantsRows.isNotEmpty()) {
          Surface(
            shape = tokens.cardShape,
            color = cs.surfaceContainer,
            border = tokens.cardBorder(),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              summary.needsRows.forEach { row ->
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column {
                    Text(
                      text = row.accountName,
                      style = MaterialTheme.typography.titleSmall.copy(color = tokens.needsFg),
                    )
                    Text(
                      text = stringResource(R.string.needs_usage_format, row.usedPercent, row.leftPercent),
                      style = MaterialTheme.typography.labelSmall,
                      color = tokens.textTertiary,
                    )
                  }
                  Text(
                    text = CurrencyFormatter.formatCad(row.endingBalanceCents),
                    style = tokens.moneyBodyStyle.copy(
                      color = cs.onSurface,
                      fontWeight = FontWeight.SemiBold,
                    ),
                  )
                }
              }

              if (summary.needsRows.isNotEmpty() && summary.wantsRows.isNotEmpty()) {
                HorizontalDivider(color = tokens.dividerColor, thickness = 0.5.dp)
              }

              summary.wantsRows.forEach { row ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = row.accountName,
                      style = MaterialTheme.typography.titleSmall.copy(color = cs.primary),
                    )
                    Text(
                      text = CurrencyFormatter.formatCad(row.endingBalanceCents),
                      style = tokens.moneyBodyStyle.copy(
                        color = cs.onSurface,
                        fontWeight = FontWeight.SemiBold,
                      ),
                    )
                  }
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = "Keep target: ${CurrencyFormatter.formatCad(row.keepTargetCents)}",
                      style = MaterialTheme.typography.labelSmall,
                      color = tokens.textTertiary,
                    )
                    Surface(
                      shape = RoundedCornerShape(8.dp),
                      color = if (row.keepGoalMet) tokens.statusGreenBg else tokens.statusRedBg,
                    ) {
                      Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                      ) {
                        Icon(
                          imageVector = if (row.keepGoalMet) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                          contentDescription = null,
                          tint = if (row.keepGoalMet) tokens.statusGreen else tokens.statusRed,
                          modifier = Modifier.size(12.dp),
                        )
                        Text(
                          text = if (row.keepGoalMet) {
                            stringResource(R.string.rollover_keep_met)
                          } else {
                            stringResource(
                              R.string.rollover_keep_dipped_format,
                              CurrencyFormatter.formatCad(row.dippedAmountCents),
                            )
                          },
                          style = MaterialTheme.typography.labelSmall.copy(
                            color = if (row.keepGoalMet) tokens.statusGreenOnBg else tokens.statusRedOnBg,
                            fontWeight = FontWeight.SemiBold,
                          ),
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }

        // Inline Wants Keep Goal Slider
        Surface(
          shape = tokens.cardShape,
          color = cs.surfaceContainer,
          border = tokens.cardBorder(),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = stringResource(R.string.onboarding_step_2_title),
                style = MaterialTheme.typography.bodySmall.copy(color = tokens.textSecondary),
              )
              Text(
                text = "${state.selectedKeepPercent}%",
                style = tokens.moneyTitleStyle.copy(color = cs.primary),
              )
            }
            Slider(
              value = state.selectedKeepPercent.toFloat(),
              onValueChange = { onKeepPercentChange(it.roundToInt()) },
              valueRange = 0f..100f,
              steps = 99,
              colors = SliderDefaults.colors(
                thumbColor = cs.primary,
                activeTrackColor = cs.primary,
                inactiveTrackColor = cs.surfaceContainerHigh,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
              ),
              modifier = Modifier.testTag("rollover_keep_slider"),
            )
          }
        }

        Spacer(modifier = Modifier.height(2.dp))

        // Action Buttons
        Button(
          onClick = onConfirmStartMonth,
          shape = tokens.buttonShape,
          colors = ButtonDefaults.buttonColors(
            containerColor = cs.primary,
            contentColor = cs.onPrimary,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("rollover_start_month_button"),
        ) {
          Text(
            text = if (state.isPreview) {
              stringResource(R.string.rollover_close_preview)
            } else {
              stringResource(R.string.rollover_start_month_format, summary.newMonthName)
            },
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          )
        }

        if (!state.isPreview) {
          OutlinedButton(
            onClick = onMakeTransferFirst,
            shape = tokens.buttonShape,
            border = tokens.chipBorder(selected = false),
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("rollover_transfer_first_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.SwapHoriz,
              contentDescription = null,
              tint = cs.primary,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = "  ${stringResource(R.string.rollover_make_transfer_first)}",
              style = MaterialTheme.typography.labelLarge.copy(color = cs.onSurface),
            )
          }
        }
      }
    }
  }
}
