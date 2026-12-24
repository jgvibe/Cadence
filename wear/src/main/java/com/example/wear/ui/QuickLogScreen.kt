package com.example.wear.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.example.wear.R
import com.example.wear.data.WatchCurrencyFormatter
import com.example.wear.data.WatchEntryBucket
import com.example.wear.data.WatchEntryDirection
import com.example.wear.data.WatchFavoriteTemplate

private enum class QuickLogStep {
  TYPE,
  AMOUNT,
  CATEGORY,
}

data class QuickLogSubmission(
  val direction: WatchEntryDirection,
  val bucket: WatchEntryBucket,
  val amountCents: Long,
  val label: String,
  val favoriteId: String? = null,
)

private val NeedsPurple = Color(0xFFA855F7)
private val NeedsPurpleBg = Color(0xFF2D124D)
private val Tangerine = Color(0xFFFB923C)
private val TangerineBg = Color(0xFF431407)

/**
 * Standardized 4-step Quick Log flow for Wear OS:
 * 1. Entry screen: two primary, balanced buttons ("Income" and "Expense").
 * 2. Account/Bucket step: vertical list of raw account display names ("Tangerine", "Simplii").
 * 3. Amount step: numeric keypad entry returning the exact entered value.
 * 4. Category step: categories matching the selected transaction type (including "None"),
 *    then submit/sync and return cleanly to the entry view.
 */
@Composable
fun QuickLogScreen(
  favorites: List<WatchFavoriteTemplate>,
  onSubmitEntry: (QuickLogSubmission) -> Unit,
) {
  var currentStep by remember { mutableStateOf(QuickLogStep.TYPE) }
  var selectedDirection by remember { mutableStateOf(WatchEntryDirection.EXPENSE) }
  var selectedBucket by remember { mutableStateOf(WatchEntryBucket.WANTS) }
  var enteredAmountCents by remember { mutableLongStateOf(0L) }

  BackHandler(enabled = currentStep != QuickLogStep.TYPE) {
    currentStep = when (currentStep) {
      QuickLogStep.CATEGORY -> QuickLogStep.AMOUNT
      QuickLogStep.AMOUNT -> QuickLogStep.TYPE
      QuickLogStep.TYPE -> QuickLogStep.TYPE
    }
  }

  when (currentStep) {
    QuickLogStep.TYPE -> {
      QuickLogTypeStep(
        onSelectDirection = { direction ->
          selectedDirection = direction
          selectedBucket = defaultBucketFor(direction)
          currentStep = QuickLogStep.AMOUNT
        },
      )
    }

    QuickLogStep.AMOUNT -> {
      CustomNumericEntryScreen(
        direction = selectedDirection,
        bucket = selectedBucket,
        onConfirmCents = { amountCents ->
          enteredAmountCents = amountCents
          currentStep = QuickLogStep.CATEGORY
        },
        onCancel = { currentStep = QuickLogStep.TYPE },
      )
    }

    QuickLogStep.CATEGORY -> {
      val categories = remember(selectedDirection, selectedBucket) {
        categoryOptionsFor(selectedDirection, selectedBucket)
      }
      QuickLogCategoryStep(
        direction = selectedDirection,
        bucket = selectedBucket,
        amountCents = enteredAmountCents,
        categories = categories,
        onSelectCategory = { category ->
          onSubmitEntry(
            QuickLogSubmission(
              direction = selectedDirection,
              bucket = selectedBucket,
              amountCents = enteredAmountCents,
              label = category,
              favoriteId = null,
            ),
          )
          enteredAmountCents = 0L
          currentStep = QuickLogStep.TYPE
        },
        onBack = { currentStep = QuickLogStep.AMOUNT },
      )
    }
  }
}

@Composable
private fun QuickLogTypeStep(
  onSelectDirection: (WatchEntryDirection) -> Unit,
) {
  val columnState = rememberTransformingLazyColumnState()
  val transformationSpec = rememberTransformationSpec()
  val scrollCaptureInProgress = LocalScrollCaptureInProgress.current
  val isRound = LocalConfiguration.current.isScreenRound
  val layoutDirection = LocalLayoutDirection.current
  val cs = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  ScreenScaffold(
    scrollState = columnState,
    scrollIndicator = { ScrollIndicator(state = columnState) },
  ) { contentPadding ->
    val horizontalSafe = if (isRound) 16.dp else 8.dp
    val mergedPadding = PaddingValues(
      start = contentPadding.calculateStartPadding(layoutDirection) + horizontalSafe,
      top = contentPadding.calculateTopPadding() + 6.dp,
      end = contentPadding.calculateEndPadding(layoutDirection) + horizontalSafe,
      bottom = contentPadding.calculateBottomPadding() + 24.dp,
    )

    TransformingLazyColumn(
      state = columnState,
      contentPadding = mergedPadding,
      verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
      modifier = Modifier
        .fillMaxSize()
        .scrollable(
          state = columnState,
          orientation = Orientation.Vertical,
          enabled = !scrollCaptureInProgress,
          overscrollEffect = rememberOverscrollEffect(),
        ),
    ) {
      item(key = "type_income") {
        Button(
          onClick = { onSelectDirection(WatchEntryDirection.INCOME) },
          colors = ButtonDefaults.buttonColors(
            containerColor = Color(0xFF14532D),
            contentColor = Color(0xFFDCFCE7),
          ),
          modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .transformedHeight(this, transformationSpec),
          transformation = SurfaceTransformation(transformationSpec),
          label = {
            Text(
              text = stringResource(R.string.wear_mode_income),
              style = typography.titleSmall,
              fontWeight = FontWeight.Bold,
              textAlign = TextAlign.Center,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.fillMaxWidth(),
            )
          },
        )
      }

      item(key = "type_expense") {
        Button(
          onClick = { onSelectDirection(WatchEntryDirection.EXPENSE) },
          colors = ButtonDefaults.buttonColors(
            containerColor = Color(0xFF7F1D1D),
            contentColor = Color(0xFFFEE2E2),
          ),
          modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .transformedHeight(this, transformationSpec),
          transformation = SurfaceTransformation(transformationSpec),
          label = {
            Text(
              text = stringResource(R.string.wear_mode_expense),
              style = typography.titleSmall,
              fontWeight = FontWeight.Bold,
              textAlign = TextAlign.Center,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.fillMaxWidth(),
            )
          },
        )
      }
    }
  }
}

@Composable
private fun QuickLogAccountStep(
  onSelectBucket: (WatchEntryBucket) -> Unit,
  onBack: () -> Unit,
) {
  val columnState = rememberTransformingLazyColumnState()
  val transformationSpec = rememberTransformationSpec()
  val scrollCaptureInProgress = LocalScrollCaptureInProgress.current
  val isRound = LocalConfiguration.current.isScreenRound
  val layoutDirection = LocalLayoutDirection.current
  val cs = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val buckets = listOf(WatchEntryBucket.WANTS, WatchEntryBucket.NEEDS)

  ScreenScaffold(
    scrollState = columnState,
    scrollIndicator = { ScrollIndicator(state = columnState) },
  ) { contentPadding ->
    val horizontalSafe = if (isRound) 16.dp else 8.dp
    val mergedPadding = PaddingValues(
      start = contentPadding.calculateStartPadding(layoutDirection) + horizontalSafe,
      top = contentPadding.calculateTopPadding() + 6.dp,
      end = contentPadding.calculateEndPadding(layoutDirection) + horizontalSafe,
      bottom = contentPadding.calculateBottomPadding() + 24.dp,
    )

    TransformingLazyColumn(
      state = columnState,
      contentPadding = mergedPadding,
      verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
      modifier = Modifier
        .fillMaxSize()
        .scrollable(
          state = columnState,
          orientation = Orientation.Vertical,
          enabled = !scrollCaptureInProgress,
          overscrollEffect = rememberOverscrollEffect(),
        ),
    ) {
      item(key = "account_header") {
        ListHeader(
          modifier = Modifier
            .fillMaxWidth()
            .transformedHeight(this, transformationSpec),
          transformation = SurfaceTransformation(transformationSpec),
          contentPadding = ListHeaderDefaults.ContentPadding,
        ) {
          Text(
            text = stringResource(R.string.wear_step_account),
            style = typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = cs.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }

      items(buckets, key = { it.name }) { bucket ->
        val (containerColor, contentColor) = when (bucket) {
          WatchEntryBucket.WANTS -> TangerineBg to Tangerine
          WatchEntryBucket.NEEDS -> NeedsPurpleBg to NeedsPurple
        }
        Button(
          onClick = { onSelectBucket(bucket) },
          colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .transformedHeight(this, transformationSpec),
          transformation = SurfaceTransformation(transformationSpec),
          label = {
            Text(
              text = bucketDisplayLabel(bucket),
              style = typography.titleSmall,
              fontWeight = FontWeight.Bold,
              textAlign = TextAlign.Center,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.fillMaxWidth(),
            )
          },
        )
      }

      item(key = "account_back") {
        OutlinedButton(
          onClick = onBack,
          modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .transformedHeight(this, transformationSpec),
          transformation = SurfaceTransformation(transformationSpec),
          label = {
            Text(
              text = stringResource(R.string.wear_confirm_cancel),
              style = typography.labelMedium,
              textAlign = TextAlign.Center,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.fillMaxWidth(),
            )
          },
        )
      }
    }
  }
}

@Composable
private fun CustomNumericEntryScreen(
  direction: WatchEntryDirection,
  bucket: WatchEntryBucket,
  onConfirmCents: (Long) -> Unit,
  onCancel: () -> Unit,
) {
  var rawInput by remember { mutableStateOf("") }
  val parsedCents = parseWatchInputToCents(rawInput)

  val cs = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val isRound = LocalConfiguration.current.isScreenRound
  val horizontalSafe = if (isRound) 16.dp else 8.dp

  val formattedPreview = if (rawInput.isEmpty()) {
    "$0.00"
  } else if (parsedCents > 0L) {
    WatchCurrencyFormatter.formatSigned(direction, parsedCents)
  } else {
    "$$rawInput"
  }

  ScreenScaffold { contentPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(contentPadding)
        .padding(horizontal = horizontalSafe),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
      Text(
        text = formattedPreview,
        style = typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = if (direction == WatchEntryDirection.INCOME) cs.secondary else cs.onBackground,
        maxLines = 1,
      )

      val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf(".", "0", "⌫"),
      )

      rows.forEach { rowKeys ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          rowKeys.forEach { key ->
            KeypadButton(
              key = key,
              modifier = Modifier.weight(1f),
              onClick = {
                rawInput = applyKeypadKey(rawInput, key)
              },
            )
          }
        }
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(
            top = 4.dp,
            bottom = if (isRound) 10.dp else 2.dp,
          ),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        CompactButton(
          onClick = onCancel,
          colors = ButtonDefaults.outlinedButtonColors(),
          contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
          modifier = Modifier.weight(1f).height(36.dp),
        ) {
          Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = stringResource(R.string.wear_confirm_cancel),
              style = typography.labelSmall,
              textAlign = TextAlign.Center,
              maxLines = 1,
              softWrap = false,
            )
          }
        }
        CompactButton(
          onClick = { if (parsedCents > 0L) onConfirmCents(parsedCents) },
          enabled = parsedCents > 0L,
          colors = ButtonDefaults.buttonColors(
            containerColor = Color(0xFF16A34A),
            contentColor = Color.White,
            disabledContainerColor = Color(0xFF14532D),
            disabledContentColor = Color(0xFF86EFAC).copy(alpha = 0.55f),
          ),
          contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
          modifier = Modifier.weight(1f).height(36.dp),
        ) {
          Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = stringResource(R.string.wear_confirm_next),
              style = typography.labelSmall,
              fontWeight = FontWeight.Bold,
              textAlign = TextAlign.Center,
              maxLines = 1,
              softWrap = false,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun KeypadButton(
  key: String,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  val colors = when (key) {
    "⌫" -> ButtonDefaults.buttonColors(
      containerColor = Color(0xFF7F1D1D),
      contentColor = Color(0xFFFCA5A5),
    )
    "." -> ButtonDefaults.buttonColors(
      containerColor = Color(0xFF1E3A8A),
      contentColor = Color(0xFF93C5FD),
    )
    else -> ButtonDefaults.filledTonalButtonColors()
  }
  FilledTonalButton(
    onClick = onClick,
    colors = colors,
    contentPadding = PaddingValues(0.dp),
    modifier = modifier.height(26.dp),
  ) {
    Box(
      modifier = Modifier.fillMaxWidth(),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = key,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
      )
    }
  }
}

private fun applyKeypadKey(current: String, key: String): String {
  return when (key) {
    "⌫" -> if (current.isNotEmpty()) current.dropLast(1) else ""
    "." -> if (current.contains(".")) current else if (current.isEmpty()) "0." else "$current."
    else -> {
      val dotIndex = current.indexOf('.')
      if (dotIndex >= 0 && current.length - dotIndex > 2) {
        current
      } else if (current.length >= 7) {
        current
      } else if (current == "0") {
        key
      } else {
        current + key
      }
    }
  }
}

private fun parseWatchInputToCents(raw: String): Long {
  if (raw.isBlank()) return 0L
  val value = raw.toDoubleOrNull() ?: return 0L
  if (value <= 0.0) return 0L
  return kotlin.math.round(value * 100.0).toLong()
}

@Composable
private fun QuickLogCategoryStep(
  direction: WatchEntryDirection,
  bucket: WatchEntryBucket,
  amountCents: Long,
  categories: List<String>,
  onSelectCategory: (String) -> Unit,
  onBack: () -> Unit,
) {
  val columnState = rememberTransformingLazyColumnState()
  val transformationSpec = rememberTransformationSpec()
  val scrollCaptureInProgress = LocalScrollCaptureInProgress.current
  val isRound = LocalConfiguration.current.isScreenRound
  val layoutDirection = LocalLayoutDirection.current
  val cs = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  ScreenScaffold(
    scrollState = columnState,
    scrollIndicator = { ScrollIndicator(state = columnState) },
  ) { contentPadding ->
    val horizontalSafe = if (isRound) 16.dp else 8.dp
    val mergedPadding = PaddingValues(
      start = contentPadding.calculateStartPadding(layoutDirection) + horizontalSafe,
      top = contentPadding.calculateTopPadding() + 6.dp,
      end = contentPadding.calculateEndPadding(layoutDirection) + horizontalSafe,
      bottom = contentPadding.calculateBottomPadding() + 24.dp,
    )

    TransformingLazyColumn(
      state = columnState,
      contentPadding = mergedPadding,
      verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
      modifier = Modifier
        .fillMaxSize()
        .scrollable(
          state = columnState,
          orientation = Orientation.Vertical,
          enabled = !scrollCaptureInProgress,
          overscrollEffect = rememberOverscrollEffect(),
        ),
    ) {
      item(key = "category_header") {
        ListHeader(
          modifier = Modifier
            .fillMaxWidth()
            .transformedHeight(this, transformationSpec),
          transformation = SurfaceTransformation(transformationSpec),
          contentPadding = ListHeaderDefaults.ContentPadding,
        ) {
          Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Text(
              text = stringResource(R.string.wear_step_category),
              style = typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = cs.onBackground,
              textAlign = TextAlign.Center,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "${bucketDisplayLabel(bucket)} · ${WatchCurrencyFormatter.formatSigned(direction, amountCents)}",
              style = typography.labelSmall,
              color = cs.onSurfaceVariant,
              textAlign = TextAlign.Center,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }

      items(categories, key = { it }) { category ->
        Button(
          onClick = { onSelectCategory(category) },
          colors = ButtonDefaults.buttonColors(
            containerColor = cs.primaryContainer,
            contentColor = cs.onPrimaryContainer,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .transformedHeight(this, transformationSpec),
          transformation = SurfaceTransformation(transformationSpec),
          label = {
            Text(
              text = category,
              style = typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              textAlign = TextAlign.Center,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.fillMaxWidth(),
            )
          },
        )
      }

      item(key = "category_back") {
        OutlinedButton(
          onClick = onBack,
          modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .transformedHeight(this, transformationSpec),
          transformation = SurfaceTransformation(transformationSpec),
          label = {
            Text(
              text = stringResource(R.string.wear_confirm_cancel),
              style = typography.labelMedium,
              textAlign = TextAlign.Center,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.fillMaxWidth(),
            )
          },
        )
      }
    }
  }
}

private fun defaultBucketFor(direction: WatchEntryDirection): WatchEntryBucket = when (direction) {
  WatchEntryDirection.INCOME -> WatchEntryBucket.WANTS
  WatchEntryDirection.EXPENSE -> WatchEntryBucket.WANTS
}

private fun bucketDisplayLabel(bucket: WatchEntryBucket): String = when (bucket) {
  WatchEntryBucket.NEEDS -> "Simplii"
  WatchEntryBucket.WANTS -> "Tangerine"
}

private fun categoryOptionsFor(
  direction: WatchEntryDirection,
  bucket: WatchEntryBucket,
): List<String> = listOf("None")
