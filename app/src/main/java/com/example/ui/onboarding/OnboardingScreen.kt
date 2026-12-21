package com.example.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AccountRole
import com.example.ui.BudgetUiState
import com.example.ui.OnboardingAccountDraft
import com.example.ui.theme.CadenceTheme
import com.example.util.CurrencyFormatter
import kotlin.math.roundToInt

@Composable
fun OnboardingScreen(
  state: BudgetUiState.Onboarding,
  onUpdateName: (String, String) -> Unit,
  onUpdateBalance: (String, String) -> Unit,
  onUpdateRole: (String, AccountRole) -> Unit,
  onAddAccount: () -> Unit,
  onRemoveAccount: (String) -> Unit,
  onContinue: () -> Unit,
  onBack: () -> Unit,
  onUpdateKeepPercent: (Int) -> Unit,
  onFinish: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  BackHandler(enabled = state.step == 2) {
    onBack()
  }

  val glowColor = cs.primary.copy(alpha = if (tokens.isDark) 0.09f else 0.05f)

  Scaffold(
    containerColor = cs.background,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    modifier = Modifier
      .fillMaxSize()
      .drawBehind {
        drawCircle(
          brush = Brush.radialGradient(
            colors = listOf(glowColor, Color.Transparent),
            center = Offset(size.width * 0.85f, size.height * 0.08f),
            radius = size.width * 0.9f,
          ),
          radius = size.width * 0.9f,
          center = Offset(size.width * 0.85f, size.height * 0.08f),
        )
      },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .statusBarsPadding()
        .navigationBarsPadding()
        .imePadding(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 600.dp),
      ) {
        OnboardingHeader(step = state.step, onBack = onBack)

        AnimatedContent(
          targetState = state.step,
          transitionSpec = {
            if (targetState > initialState) {
              (slideInHorizontally { it / 3 } + fadeIn()) togetherWith
                (slideOutHorizontally { -it / 3 } + fadeOut())
            } else {
              (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith
                (slideOutHorizontally { it / 3 } + fadeOut())
            }
          },
          label = "onboarding_step_transition",
          modifier = Modifier.weight(1f),
        ) { step ->
          if (step == 1) {
            OnboardingStepOneContent(
              drafts = state.drafts,
              onUpdateName = onUpdateName,
              onUpdateBalance = onUpdateBalance,
              onUpdateRole = onUpdateRole,
              onAddAccount = onAddAccount,
              onRemoveAccount = onRemoveAccount,
            )
          } else {
            OnboardingStepTwoContent(
              state = state,
              onUpdateKeepPercent = onUpdateKeepPercent,
            )
          }
        }

        // Bottom CTA bar
        Surface(
          color = cs.background.copy(alpha = 0.94f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 20.dp, vertical = 14.dp),
          ) {
            if (state.step == 1) {
              Button(
                onClick = onContinue,
                modifier = Modifier
                  .fillMaxWidth()
                  .height(54.dp)
                  .testTag("onboarding_continue_button"),
                shape = tokens.buttonShape,
                colors = ButtonDefaults.buttonColors(
                  containerColor = cs.primary,
                  contentColor = cs.onPrimary,
                ),
              ) {
                Text(
                  text = stringResource(R.string.onboarding_continue),
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                  imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
              }
            } else {
              Button(
                onClick = onFinish,
                enabled = !state.isSaving,
                modifier = Modifier
                  .fillMaxWidth()
                  .height(54.dp)
                  .testTag("onboarding_finish_button"),
                shape = tokens.buttonShape,
                colors = ButtonDefaults.buttonColors(
                  containerColor = cs.primary,
                  contentColor = cs.onPrimary,
                ),
              ) {
                if (state.isSaving) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = cs.onPrimary,
                  )
                } else {
                  Text(
                    text = stringResource(R.string.onboarding_finish),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun OnboardingHeader(
  step: Int,
  onBack: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 20.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (step == 2) {
        IconButton(
          onClick = onBack,
          modifier = Modifier.testTag("onboarding_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(R.string.onboarding_back),
            tint = cs.onBackground,
          )
        }
        Spacer(modifier = Modifier.width(4.dp))
      }
      Text(
        text = stringResource(
          if (step == 1) R.string.onboarding_step_1_badge else R.string.onboarding_step_2_badge,
        ),
        style = MaterialTheme.typography.labelSmall.copy(
          fontWeight = FontWeight.SemiBold,
          color = cs.primary,
        ),
      )
    }

    Row(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier = Modifier
          .width(if (step == 1) 28.dp else 10.dp)
          .height(6.dp)
          .clip(CircleShape)
          .background(cs.primary),
      )
      Box(
        modifier = Modifier
          .width(if (step == 2) 28.dp else 10.dp)
          .height(6.dp)
          .clip(CircleShape)
          .background(if (step == 2) cs.primary else cs.surfaceContainerHigh),
      )
    }
  }
}

@Composable
private fun OnboardingStepOneContent(
  drafts: List<OnboardingAccountDraft>,
  onUpdateName: (String, String) -> Unit,
  onUpdateBalance: (String, String) -> Unit,
  onUpdateRole: (String, AccountRole) -> Unit,
  onAddAccount: () -> Unit,
  onRemoveAccount: (String) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Column(modifier = Modifier.padding(bottom = 6.dp)) {
        Text(
          text = stringResource(R.string.onboarding_step_1_title),
          style = MaterialTheme.typography.headlineLarge,
          color = cs.onBackground,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = stringResource(R.string.onboarding_step_1_subtitle),
          style = MaterialTheme.typography.bodyMedium,
          color = tokens.textSecondary,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.Lock,
            contentDescription = stringResource(R.string.cd_offline_badge),
            tint = tokens.textTertiary,
            modifier = Modifier.size(14.dp),
          )
          Text(
            text = stringResource(R.string.settings_local_storage_note),
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textTertiary,
          )
        }
      }
    }

    itemsIndexed(
      items = drafts,
      key = { _, item -> item.id },
    ) { index, draft ->
      AccountDraftCard(
        index = index,
        draft = draft,
        canRemove = drafts.size > 1,
        onUpdateName = { onUpdateName(draft.id, it) },
        onUpdateBalance = { onUpdateBalance(draft.id, it) },
        onUpdateRole = { onUpdateRole(draft.id, it) },
        onRemove = { onRemoveAccount(draft.id) },
      )
    }

    item {
      OutlinedButton(
        onClick = onAddAccount,
        modifier = Modifier
          .fillMaxWidth()
          .height(50.dp)
          .testTag("add_account_button"),
        shape = tokens.buttonShape,
        border = BorderStroke(1.dp, tokens.outlineStrong),
        colors = ButtonDefaults.outlinedButtonColors(
          contentColor = cs.primary,
        ),
      ) {
        Icon(
          imageVector = Icons.Outlined.Add,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = stringResource(R.string.onboarding_add_account),
          style = MaterialTheme.typography.labelLarge,
        )
      }
      if (drafts.size == 1) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = stringResource(R.string.onboarding_min_account_note),
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textTertiary,
          modifier = Modifier.padding(horizontal = 4.dp),
        )
      }
      Spacer(modifier = Modifier.height(8.dp))
    }
  }
}

@Composable
private fun AccountDraftCard(
  index: Int,
  draft: OnboardingAccountDraft,
  canRemove: Boolean,
  onUpdateName: (String) -> Unit,
  onUpdateBalance: (String) -> Unit,
  onUpdateRole: (AccountRole) -> Unit,
  onRemove: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val roleAccent = when (draft.role) {
    AccountRole.NEEDS -> tokens.needsFg
    AccountRole.WANTS -> cs.primary
    AccountRole.OTHER -> tokens.otherFg
  }

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("account_draft_card_$index"),
    shape = tokens.cardShape,
    colors = CardDefaults.cardColors(containerColor = tokens.cardColor),
    border = tokens.cardBorder(),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Box(
            modifier = Modifier
              .size(32.dp)
              .clip(tokens.smallShape)
              .background(
                when (draft.role) {
                  AccountRole.NEEDS -> tokens.needsBg
                  AccountRole.WANTS -> cs.primaryContainer
                  AccountRole.OTHER -> tokens.otherBg
                },
              ),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = when (draft.role) {
                AccountRole.NEEDS -> Icons.Outlined.Shield
                AccountRole.WANTS -> Icons.Outlined.AutoAwesome
                AccountRole.OTHER -> Icons.Outlined.AccountBalanceWallet
              },
              contentDescription = null,
              tint = roleAccent,
              modifier = Modifier.size(18.dp),
            )
          }
          Text(
            text = stringResource(
              when (draft.role) {
                AccountRole.NEEDS -> R.string.role_needs
                AccountRole.WANTS -> R.string.role_wants
                AccountRole.OTHER -> R.string.role_other
              },
            ),
            style = MaterialTheme.typography.titleSmall.copy(color = roleAccent),
          )
        }

        if (canRemove) {
          IconButton(
            onClick = onRemove,
            modifier = Modifier.testTag("remove_account_button_$index"),
          ) {
            Icon(
              imageVector = Icons.Outlined.DeleteOutline,
              contentDescription = stringResource(R.string.onboarding_remove_account),
              tint = tokens.textSecondary,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }

      OutlinedTextField(
        value = draft.name,
        onValueChange = onUpdateName,
        label = { Text(stringResource(R.string.onboarding_account_name_label)) },
        singleLine = true,
        isError = draft.nameError,
        supportingText = if (draft.nameError) {
          { Text(stringResource(R.string.onboarding_name_error)) }
        } else {
          null
        },
        keyboardOptions = KeyboardOptions(
          capitalization = KeyboardCapitalization.Words,
          imeAction = ImeAction.Next,
        ),
        shape = tokens.smallShape,
        colors = OutlinedTextFieldDefaults.colors(
          focusedBorderColor = cs.primary,
          unfocusedBorderColor = cs.outline,
          focusedContainerColor = cs.surfaceContainer,
          unfocusedContainerColor = cs.surfaceContainer,
          focusedLabelColor = cs.primary,
          unfocusedLabelColor = tokens.textSecondary,
        ),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("account_name_input_$index"),
      )

      OutlinedTextField(
        value = draft.balanceInput,
        onValueChange = onUpdateBalance,
        label = { Text(stringResource(R.string.onboarding_balance_label)) },
        placeholder = { Text("0.00", style = tokens.moneyBodyStyle, color = tokens.textTertiary) },
        prefix = { Text("$ ", style = tokens.moneyBodyStyle, color = tokens.textSecondary) },
        textStyle = tokens.moneyBodyStyle.copy(color = cs.onSurface),
        singleLine = true,
        isError = draft.balanceError,
        supportingText = if (draft.balanceError) {
          { Text(stringResource(R.string.onboarding_balance_error)) }
        } else {
          null
        },
        keyboardOptions = KeyboardOptions(
          keyboardType = KeyboardType.Decimal,
          imeAction = ImeAction.Done,
        ),
        shape = tokens.smallShape,
        colors = OutlinedTextFieldDefaults.colors(
          focusedBorderColor = cs.primary,
          unfocusedBorderColor = cs.outline,
          focusedContainerColor = cs.surfaceContainer,
          unfocusedContainerColor = cs.surfaceContainer,
          focusedLabelColor = cs.primary,
          unfocusedLabelColor = tokens.textSecondary,
        ),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("account_balance_input_$index"),
      )

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = stringResource(R.string.onboarding_role_label),
          style = MaterialTheme.typography.labelSmall,
          color = tokens.textTertiary,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          AccountRole.entries.forEach { role ->
            val selected = draft.role == role
            FilterChip(
              selected = selected,
              onClick = { onUpdateRole(role) },
              label = {
                Text(
                  text = stringResource(
                    when (role) {
                      AccountRole.NEEDS -> R.string.role_needs
                      AccountRole.WANTS -> R.string.role_wants
                      AccountRole.OTHER -> R.string.role_other
                    },
                  ),
                  style = MaterialTheme.typography.labelMedium,
                )
              },
              shape = tokens.chipShape,
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = when (role) {
                  AccountRole.NEEDS -> tokens.needsBg
                  AccountRole.WANTS -> cs.primaryContainer
                  AccountRole.OTHER -> tokens.otherBg
                },
                selectedLabelColor = when (role) {
                  AccountRole.NEEDS -> tokens.needsFg
                  AccountRole.WANTS -> cs.primary
                  AccountRole.OTHER -> tokens.otherFg
                },
                containerColor = cs.surfaceContainer,
                labelColor = tokens.textSecondary,
              ),
              border = FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = selected,
                borderColor = cs.outline,
                selectedBorderColor = when (role) {
                  AccountRole.NEEDS -> tokens.needsFg.copy(alpha = 0.5f)
                  AccountRole.WANTS -> cs.primary.copy(alpha = 0.6f)
                  AccountRole.OTHER -> tokens.otherFg.copy(alpha = 0.5f)
                },
              ),
              modifier = Modifier
                .weight(1f)
                .testTag("role_chip_${index}_${role.name.lowercase()}"),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun OnboardingStepTwoContent(
  state: BudgetUiState.Onboarding,
  onUpdateKeepPercent: (Int) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(20.dp),
  ) {
    if (!state.hasWantsAccount) {
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = tokens.cardShape,
        colors = CardDefaults.cardColors(containerColor = tokens.cardColor),
        border = tokens.cardBorder(),
      ) {
        Column(
          modifier = Modifier.padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Box(
            modifier = Modifier
              .size(52.dp)
              .clip(CircleShape)
              .background(cs.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Outlined.Info,
              contentDescription = null,
              tint = tokens.textSecondary,
              modifier = Modifier.size(26.dp),
            )
          }
          Text(
            text = stringResource(R.string.onboarding_no_wants_title),
            style = MaterialTheme.typography.titleLarge,
            color = cs.onSurface,
          )
          Text(
            text = stringResource(R.string.onboarding_no_wants_body),
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.textSecondary,
          )
        }
      }
      return
    }

    Column {
      Text(
        text = stringResource(R.string.onboarding_step_2_title),
        style = MaterialTheme.typography.headlineLarge,
        color = cs.onBackground,
      )
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = stringResource(R.string.onboarding_step_2_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = tokens.textSecondary,
      )
    }

    // Slider Card
    Card(
      modifier = Modifier.fillMaxWidth(),
      shape = tokens.cardShape,
      colors = CardDefaults.cardColors(containerColor = tokens.cardColor),
      border = tokens.cardBorder(),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.Bottom,
        ) {
          Text(
            text = stringResource(R.string.onboarding_keep_percent_label),
            style = MaterialTheme.typography.titleMedium,
            color = tokens.textSecondary,
          )
          Text(
            text = "${state.wantsKeepPercent}%",
            style = tokens.moneyDisplayStyle.copy(color = cs.primary),
            modifier = Modifier.testTag("keep_percent_value"),
          )
        }

        Slider(
          value = state.wantsKeepPercent.toFloat(),
          onValueChange = { onUpdateKeepPercent(it.roundToInt()) },
          valueRange = 0f..100f,
          steps = 99,
          colors = SliderDefaults.colors(
            thumbColor = cs.primary,
            activeTrackColor = cs.primary,
            inactiveTrackColor = cs.surfaceContainerHigh,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("keep_percent_slider"),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("0%", style = tokens.moneyBodyStyle.copy(color = tokens.textTertiary))
          Text("50%", style = tokens.moneyBodyStyle.copy(color = tokens.textTertiary))
          Text("100%", style = tokens.moneyBodyStyle.copy(color = tokens.textTertiary))
        }
      }
    }

    // Live Preview Card
    val preview = state.wantsPreview
    if (preview != null) {
      Card(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("wants_preview_card"),
        shape = tokens.cardShape,
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.25f)),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Text(
            text = stringResource(R.string.onboarding_preview_heading).uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
              color = cs.primary,
              fontWeight = FontWeight.SemiBold,
            ),
          )

          PreviewRow(
            label = stringResource(R.string.onboarding_preview_keep_target),
            value = CurrencyFormatter.formatCad(preview.keepTargetCents),
            valueColor = cs.onSurface,
          )

          PreviewRow(
            label = stringResource(R.string.onboarding_preview_spendable_pool),
            value = CurrencyFormatter.formatCad(preview.spendablePoolForTodayCents.coerceAtLeast(0L)),
            valueColor = cs.onSurface,
          )

          HorizontalDivider(color = tokens.dividerColor)

          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = stringResource(R.string.onboarding_preview_safe_per_day),
              style = MaterialTheme.typography.bodyMedium,
              color = tokens.textSecondary,
            )
            Text(
              text = stringResource(
                R.string.onboarding_preview_per_day_format,
                CurrencyFormatter.formatCad(preview.dailyBudgetTodayCents),
              ),
              style = tokens.moneyTitleStyle.copy(color = cs.primary),
              modifier = Modifier.testTag("preview_daily_budget"),
            )
            Text(
              text = if (state.daysRemainingInMonth == 1) {
                stringResource(R.string.home_day_left_singular_format, state.activeMonthName)
              } else {
                stringResource(
                  R.string.home_days_left_format,
                  state.daysRemainingInMonth,
                  state.activeMonthName,
                )
              },
              style = MaterialTheme.typography.bodySmall,
              color = tokens.textTertiary,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun PreviewRow(
  label: String,
  value: String,
  valueColor: Color,
) {
  val tokens = CadenceTheme.tokens

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = tokens.textSecondary,
    )
    Text(
      text = value,
      style = tokens.moneyBodyStyle.copy(
        fontWeight = FontWeight.SemiBold,
        color = valueColor,
      ),
    )
  }
}
