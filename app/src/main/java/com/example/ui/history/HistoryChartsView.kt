package com.example.ui.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PieChartOutline
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.AccountBucketBreakdown
import com.example.domain.AccountBucketBreakdownItem
import com.example.domain.AnalyticsCalculator
import com.example.domain.AnalyticsGroup
import com.example.domain.AnalyticsPeriod
import com.example.domain.DailyWantsBar
import com.example.domain.DailyWantsPaceChart
import com.example.domain.SubcategoryBreakdown
import com.example.domain.SubcategoryBreakdownItem
import com.example.model.AccountRole
import com.example.model.BudgetData
import com.example.model.Category
import com.example.model.CornerStyle
import com.example.model.WantsBudgetStatus
import com.example.ui.theme.AccountAccentColors
import com.example.ui.theme.CadenceTheme
import com.example.ui.theme.hasCoPresentAccountLabels
import com.example.ui.theme.isSimpliiIdentifier
import com.example.ui.theme.isTangerineIdentifier
import com.example.ui.theme.resolveAccountLabelColors
import com.example.util.CurrencyFormatter
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val tooltipDateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.CANADA)

// Non-account categorical hues (excludes purple and orange so category slices never mimic Simplii/Tangerine)
private val DecoupledCategoryPaletteDark = listOf(
  Color(0xFF34D399), // Emerald
  Color(0xFF22D3EE), // Cyan
  Color(0xFFFBBF24), // Yellow
  Color(0xFFFB7185), // Coral
  Color(0xFF60A5FA), // Sky Blue
  Color(0xFFA3E635), // Lime
)

private val DecoupledCategoryPaletteLight = listOf(
  Color(0xFF059669), // Emerald
  Color(0xFF0891B2), // Cyan
  Color(0xFFCA8A04), // Yellow
  Color(0xFFE11D48), // Coral
  Color(0xFF2563EB), // Sky Blue
  Color(0xFF65A30D), // Lime
)

@Composable
fun HistoryChartsContent(
  data: BudgetData,
  period: AnalyticsPeriod,
  group: AnalyticsGroup,
  onSelectPeriod: (AnalyticsPeriod) -> Unit,
  onSelectGroup: (AnalyticsGroup) -> Unit,
  onSubcategoryClick: (String, AnalyticsGroup, AnalyticsPeriod) -> Unit,
  modifier: Modifier = Modifier,
) {
  val today = remember { LocalDate.now() }
  val availableGroups = remember(data) {
    AnalyticsCalculator.availableAnalyticsGroups(data)
  }
  val effectiveGroup = if (group in availableGroups) group else availableGroups.first()

  val accountBreakdown = remember(data, period, today) {
    AnalyticsCalculator.calculateAccountBucketBreakdown(
      data = data,
      period = period,
      today = today,
    )
  }
  val breakdown = remember(data, effectiveGroup, period, today) {
    AnalyticsCalculator.calculateSubcategoryBreakdown(
      data = data,
      group = effectiveGroup,
      period = period,
      today = today,
    )
  }
  val targetMonth = remember(period, today) {
    AnalyticsCalculator.resolveYearMonth(period, today)
  }
  val dailyPaceChart = remember(data, targetMonth, today) {
    targetMonth?.let { ym ->
      AnalyticsCalculator.calculateDailyWantsPace(
        data = data,
        yearMonth = ym,
        today = today,
      )
    }
  }
  val tangerineBucketLabel = remember(data.accounts) {
    AnalyticsCalculator.resolveAccountBucketLabel(AccountRole.WANTS, data.accounts)
  }

  var selectedBarDate by remember(targetMonth) { mutableStateOf<LocalDate?>(null) }

  LazyColumn(
    modifier = modifier
      .fillMaxWidth()
      .testTag("history_charts_container"),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item(key = "period_selector") {
      PeriodSelectorRow(
        selectedPeriod = period,
        onSelectPeriod = onSelectPeriod,
      )
    }

    if (accountBreakdown.items.isNotEmpty()) {
      item(key = "account_spending_summary_card") {
        AccountBucketSummaryCard(
          breakdown = accountBreakdown,
          onBucketClick = { bucketItem ->
            val targetGroup = when (bucketItem.role) {
              AccountRole.WANTS -> AnalyticsGroup.WANTS
              AccountRole.NEEDS -> AnalyticsGroup.NEEDS
              AccountRole.OTHER -> null
            }
            if (targetGroup != null) {
              onSubcategoryClick("", targetGroup, period)
            }
          },
        )
      }
    }

    item(key = "subcategory_breakdown_card") {
      val incomeLabel = stringResource(R.string.charts_group_income)
      val groupOptions = remember(availableGroups, data.accounts, incomeLabel) {
        availableGroups.map { grp ->
          grp to AnalyticsCalculator.resolveAnalyticsGroupLabel(grp, data.accounts, incomeLabel)
        }
      }
      CategoryBreakdownCard(
        breakdown = breakdown,
        allCategories = data.categories,
        groupOptions = groupOptions,
        selectedGroup = effectiveGroup,
        onSelectGroup = onSelectGroup,
        onSubcategoryClick = { categoryId ->
          onSubcategoryClick(categoryId, effectiveGroup, period)
        },
      )
    }

    if (dailyPaceChart != null) {
      item(key = "daily_wants_pace_card") {
        DailyWantsPaceCard(
          chart = dailyPaceChart,
          bucketLabel = tangerineBucketLabel,
          selectedDate = selectedBarDate,
          onSelectDate = { date ->
            selectedBarDate = if (selectedBarDate == date) null else date
          },
        )
      }
    }

    item(key = "charts_bottom_spacer") {
      Spacer(modifier = Modifier.height(10.dp))
    }
  }
}

@Composable
private fun PeriodSelectorRow(
  selectedPeriod: AnalyticsPeriod,
  onSelectPeriod: (AnalyticsPeriod) -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("charts_period_row"),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    val options = listOf(
      AnalyticsPeriod.THIS_MONTH to stringResource(R.string.charts_period_this_month),
      AnalyticsPeriod.LAST_MONTH to stringResource(R.string.charts_period_last_month),
      AnalyticsPeriod.ALL_TIME to stringResource(R.string.charts_period_all_time),
    )
    options.forEach { (period, label) ->
      SelectableChartChip(
        label = label,
        selected = period == selectedPeriod,
        semanticAccent = null,
        onClick = { onSelectPeriod(period) },
        modifier = Modifier
          .weight(1f)
          .testTag("charts_period_${period.name.lowercase()}"),
      )
    }
  }
}

@Composable
private fun SelectableChartChip(
  label: String,
  selected: Boolean,
  semanticAccent: AccountAccentColors?,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  val containerColor = when {
    selected && semanticAccent != null -> semanticAccent.background
    selected -> cs.surfaceContainerHigh
    else -> tokens.cardColor
  }
  val labelColor = when {
    semanticAccent != null -> semanticAccent.foreground
    selected -> cs.onSurface
    else -> tokens.textSecondary
  }
  val border = when {
    selected && semanticAccent != null -> BorderStroke(1.dp, semanticAccent.foreground.copy(alpha = 0.7f))
    selected -> BorderStroke(1.dp, tokens.outlineStrong)
    else -> tokens.chipBorder(selected = false)
  }

  Surface(
    shape = tokens.chipShape,
    color = containerColor,
    border = border,
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(tokens.chipShape)
      .clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
      horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (semanticAccent != null) {
        Box(
          modifier = Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(semanticAccent.foreground),
        )
      }
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(
          color = labelColor,
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun AccountBucketSummaryCard(
  breakdown: AccountBucketBreakdown,
  onBucketClick: (AccountBucketBreakdownItem) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val renderedLabels = remember(breakdown.items) { breakdown.items.map { it.label } }
  val coPresent = remember(renderedLabels) { hasCoPresentAccountLabels(renderedLabels) }
  val barShape = when (tokens.appearance.cornerStyle) {
    CornerStyle.SHARP -> androidx.compose.foundation.shape.RoundedCornerShape(2.dp)
    CornerStyle.BALANCED -> androidx.compose.foundation.shape.RoundedCornerShape(5.dp)
    CornerStyle.PILL -> CircleShape
  }

  Surface(
    shape = tokens.cardShape,
    color = tokens.cardColor,
    border = tokens.cardBorder(),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("charts_account_summary_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 11.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Outlined.AccountBalanceWallet,
            contentDescription = null,
            tint = tokens.textSecondary,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = stringResource(R.string.charts_account_spending_title),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Text(
          text = CurrencyFormatter.formatCad(breakdown.totalSpentCents),
          style = tokens.moneyBodyStyle.copy(
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurface,
          ),
          modifier = Modifier.testTag("charts_account_summary_total"),
        )
      }

      if (breakdown.totalSpentCents > 0L) {
        val nonZeroItems = breakdown.items.filter { it.amountCents > 0L }
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(barShape)
            .background(cs.surfaceContainerHigh),
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          nonZeroItems.forEach { item ->
            val accent = resolveAccountLabelColors(
              label = item.label,
              renderedLabels = renderedLabels,
              isDark = tokens.isDark,
              neutralForeground = tokens.textSecondary,
              neutralBackground = cs.surfaceContainerHigh,
            )
            Box(
              modifier = Modifier
                .weight(item.fraction.coerceAtLeast(0.02f))
                .fillMaxHeight()
                .background(accent.foreground),
            )
          }
        }
      } else {
        Text(
          text = stringResource(R.string.charts_account_spending_empty),
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textTertiary,
        )
      }

      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        breakdown.items.forEach { item ->
          val accent = resolveAccountLabelColors(
            label = item.label,
            renderedLabels = renderedLabels,
            isDark = tokens.isDark,
            neutralForeground = tokens.textSecondary,
            neutralBackground = cs.surfaceContainerHigh,
          )
          val isSemanticColored = coPresent &&
            (isSimpliiIdentifier(item.label) || isTangerineIdentifier(item.label))
          val clickable = item.role == AccountRole.WANTS || item.role == AccountRole.NEEDS

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(tokens.smallShape)
              .then(if (clickable) Modifier.clickable { onBucketClick(item) } else Modifier)
              .padding(horizontal = 4.dp, vertical = 4.dp)
              .testTag("charts_account_bucket_row_${item.role.name.lowercase()}"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(7.dp),
              modifier = Modifier.weight(1f),
            ) {
              Box(
                modifier = Modifier
                  .size(8.dp)
                  .clip(CircleShape)
                  .background(accent.foreground),
              )
              Text(
                text = item.label,
                style = MaterialTheme.typography.bodyMedium.copy(
                  fontWeight = FontWeight.Medium,
                  color = if (isSemanticColored) accent.foreground else cs.onSurface,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              val entriesText = if (item.entryCount == 1) {
                stringResource(R.string.charts_entries_singular)
              } else {
                stringResource(R.string.charts_entries_plural, item.entryCount)
              }
              Text(
                text = "· $entriesText",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textTertiary,
                maxLines = 1,
              )
            }

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = "${item.percentage}%",
                style = tokens.moneyBodyStyle.copy(
                  fontSize = 12.sp,
                  color = tokens.textSecondary,
                ),
              )
              Text(
                text = CurrencyFormatter.formatCad(item.amountCents),
                style = tokens.moneyBodyStyle.copy(
                  fontSize = 13.sp,
                  fontWeight = FontWeight.SemiBold,
                  color = cs.onSurface,
                ),
              )
              if (clickable) {
                Icon(
                  imageVector = Icons.Outlined.ChevronRight,
                  contentDescription = null,
                  tint = tokens.textSecondary,
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CategoryBreakdownCard(
  breakdown: SubcategoryBreakdown,
  allCategories: List<Category>,
  groupOptions: List<Pair<AnalyticsGroup, String>>,
  selectedGroup: AnalyticsGroup,
  onSelectGroup: (AnalyticsGroup) -> Unit,
  onSubcategoryClick: (String) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val palette = if (tokens.isDark) DecoupledCategoryPaletteDark else DecoupledCategoryPaletteLight
  val neutralCategoryColor = tokens.textSecondary
  val categoryColorMap = remember(allCategories, palette) {
    buildStableCategoryColorMap(
      categories = allCategories,
      palette = palette,
    )
  }
  val sliceColors = remember(breakdown.items, categoryColorMap, palette, neutralCategoryColor) {
    breakdown.items.map { item ->
      if (item.isGeneralBucket) {
        neutralCategoryColor
      } else {
        categoryColorMap[item.categoryId]
          ?: palette[(item.categoryId.hashCode() and 0x7FFFFFFF) % palette.size]
      }
    }
  }

  val renderedGroupLabels = remember(groupOptions) { groupOptions.map { it.second } }
  val groupCoPresent = remember(renderedGroupLabels) {
    hasCoPresentAccountLabels(renderedGroupLabels)
  }

  val totalLabel = if (selectedGroup == AnalyticsGroup.INCOME) {
    stringResource(R.string.charts_breakdown_total_earned)
  } else {
    stringResource(R.string.charts_breakdown_total_spent)
  }

  Surface(
    shape = tokens.cardShape,
    color = tokens.cardColor,
    border = tokens.cardBorder(),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("charts_breakdown_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      // Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.DonutLarge,
          contentDescription = null,
          tint = tokens.textSecondary,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = stringResource(R.string.charts_breakdown_title),
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = cs.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      // Decoupled Bucket Selector Chips (e.g. Tangerine / Simplii / Income)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("charts_group_row"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        groupOptions.forEach { (grp, label) ->
          val isAccountLabel = isSimpliiIdentifier(label) || isTangerineIdentifier(label)
          val semanticAccent = if (groupCoPresent && isAccountLabel) {
            resolveAccountLabelColors(
              label = label,
              renderedLabels = renderedGroupLabels,
              isDark = tokens.isDark,
              neutralForeground = tokens.textSecondary,
              neutralBackground = cs.surfaceContainerHigh,
            )
          } else {
            null
          }
          SelectableChartChip(
            label = label,
            selected = grp == selectedGroup,
            semanticAccent = semanticAccent,
            onClick = { onSelectGroup(grp) },
            modifier = Modifier
              .weight(1f)
              .testTag("charts_group_${grp.name.lowercase()}"),
          )
        }
      }

      val selectedGroupLabel = groupOptions.firstOrNull { it.first == selectedGroup }?.second
        ?: stringResource(R.string.charts_group_income)

      if (breakdown.totalCents == 0L || breakdown.items.isEmpty()) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 22.dp, horizontal = 12.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.PieChartOutline,
            contentDescription = null,
            tint = tokens.textTertiary,
            modifier = Modifier.size(32.dp),
          )
          Text(
            text = stringResource(R.string.charts_breakdown_empty_title),
            style = MaterialTheme.typography.titleSmall,
            color = cs.onSurface,
            textAlign = TextAlign.Center,
          )
          Text(
            text = stringResource(R.string.charts_breakdown_empty_subtitle, selectedGroupLabel),
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textTertiary,
            textAlign = TextAlign.Center,
          )
        }
      } else {
        // Donut Ring Summary
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
          contentAlignment = Alignment.Center,
        ) {
          SubcategoryDonutRing(
            items = breakdown.items,
            totalCents = breakdown.totalCents,
            totalLabel = totalLabel,
            sliceColors = sliceColors,
            trackColor = cs.surfaceContainerHigh,
            modifier = Modifier
              .size(112.dp)
              .testTag("charts_donut_ring"),
          )
        }

        HorizontalDivider(color = tokens.dividerColor, thickness = 0.5.dp)

        // Ranked Horizontal Bars (empty-safe: uncategorized entries render cleanly as "None")
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          breakdown.items.forEachIndexed { index, item ->
            val categoryColor = sliceColors[index]
            SubcategoryBarRow(
              item = item,
              categoryColor = categoryColor,
              onClick = { onSubcategoryClick(item.categoryId) },
            )
          }
        }

        Text(
          text = stringResource(R.string.charts_tap_row_hint),
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
          color = tokens.textSecondary.copy(alpha = 0.88f),
        )
      }

      Text(
        text = stringResource(R.string.charts_transfers_excluded_note),
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
        color = tokens.textSecondary.copy(alpha = 0.82f),
      )
    }
  }
}

@Composable
private fun SubcategoryDonutRing(
  items: List<SubcategoryBreakdownItem>,
  totalCents: Long,
  totalLabel: String,
  sliceColors: List<Color>,
  trackColor: Color,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  Box(modifier = modifier, contentAlignment = Alignment.Center) {
    Canvas(modifier = Modifier.matchParentSize()) {
      val strokeWidth = 13.dp.toPx()
      val diameter = size.minDimension - strokeWidth
      val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
      val arcSize = Size(diameter, diameter)

      drawArc(
        color = trackColor,
        startAngle = 0f,
        sweepAngle = 360f,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
      )

      val gapDegrees = if (items.size > 1) 2.2f else 0f
      var startAngle = -90f
      items.forEachIndexed { index, item ->
        val rawSweep = item.fraction * 360f
        if (rawSweep > 0.3f) {
          val sweep = (rawSweep - gapDegrees).coerceAtLeast(1.2f)
          drawArc(
            color = sliceColors[index % sliceColors.size],
            startAngle = startAngle + (gapDegrees / 2f),
            sweepAngle = sweep,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
          )
        }
        startAngle += rawSweep
      }
    }

    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(1.dp),
      modifier = Modifier.padding(horizontal = 14.dp),
    ) {
      Text(
        text = totalLabel,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
        color = tokens.textSecondary,
        maxLines = 1,
      )
      Text(
        text = CurrencyFormatter.formatCad(totalCents),
        style = tokens.moneyTitleStyle.copy(
          color = cs.onSurface,
          fontSize = if (totalCents >= 100_000_00L) 12.sp else 14.sp,
          fontWeight = FontWeight.SemiBold,
        ),
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun SubcategoryBarRow(
  item: SubcategoryBreakdownItem,
  categoryColor: Color,
  onClick: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val trackColor = cs.surfaceContainerHigh
  val barRadiusDp = when (tokens.appearance.cornerStyle) {
    CornerStyle.SHARP -> 2.dp
    CornerStyle.BALANCED -> 5.dp
    CornerStyle.PILL -> 6.dp
  }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(tokens.smallShape)
      .clickable(onClick = onClick)
      .padding(horizontal = 4.dp, vertical = 4.dp)
      .testTag("charts_subcategory_row_${item.categoryId}"),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = Modifier.weight(1f),
      ) {
        Box(
          modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(categoryColor),
        )
        Text(
          text = item.name,
          style = MaterialTheme.typography.bodyMedium.copy(
            fontWeight = FontWeight.Medium,
            color = if (item.isGeneralBucket) tokens.textSecondary else cs.onSurface,
          ),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Spacer(modifier = Modifier.size(8.dp))

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "${item.percentage}%",
          style = tokens.moneyBodyStyle.copy(
            fontSize = 12.sp,
            color = tokens.textSecondary,
          ),
        )
        Text(
          text = CurrencyFormatter.formatCad(item.amountCents),
          style = tokens.moneyBodyStyle.copy(
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurface,
          ),
        )
        Icon(
          imageVector = Icons.Outlined.ChevronRight,
          contentDescription = null,
          tint = tokens.textSecondary,
          modifier = Modifier.size(16.dp),
        )
      }
    }

    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(7.dp),
    ) {
      val radius = CornerRadius(barRadiusDp.toPx(), barRadiusDp.toPx())
      drawRoundRect(
        color = trackColor,
        topLeft = Offset.Zero,
        size = size,
        cornerRadius = radius,
      )
      val fillWidth = (size.width * item.fraction).coerceIn(0f, size.width)
      if (fillWidth > 0f) {
        drawRoundRect(
          color = categoryColor,
          topLeft = Offset.Zero,
          size = Size(fillWidth.coerceAtLeast(4.dp.toPx()), size.height),
          cornerRadius = radius,
        )
      }
    }
  }
}

@Composable
private fun DailyWantsPaceCard(
  chart: DailyWantsPaceChart,
  bucketLabel: String,
  selectedDate: LocalDate?,
  onSelectDate: (LocalDate) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val monthName = chart.yearMonth.month.getDisplayName(TextStyle.FULL, Locale.CANADA)
  val selectedBar = selectedDate?.let { d -> chart.days.firstOrNull { it.date == d } }

  // Single-account card (only Tangerine is shown here, without Simplii) -> header & summary pill stay neutral
  Surface(
    shape = tokens.cardShape,
    color = tokens.cardColor,
    border = tokens.cardBorder(),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("charts_daily_wants_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      // Header + Neutral Pace badge
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Outlined.BarChart,
            contentDescription = null,
            tint = tokens.textSecondary,
            modifier = Modifier.size(18.dp),
          )
          Column {
            Text(
              text = stringResource(R.string.charts_daily_bucket_title_format, bucketLabel),
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
              color = cs.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "$monthName ${chart.yearMonth.year}",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
              color = tokens.textTertiary,
            )
          }
        }

        if (chart.hasWantsAccount) {
          Surface(
            shape = tokens.chipShape,
            color = cs.surfaceContainerHigh,
            border = BorderStroke(1.dp, tokens.outlineStrong),
          ) {
            Text(
              text = if (chart.isCurrentMonth) {
                stringResource(
                  R.string.charts_today_pill_format,
                  CurrencyFormatter.formatCad(chart.dailyPaceReferenceCents),
                )
              } else {
                stringResource(
                  R.string.charts_avg_pill_format,
                  CurrencyFormatter.formatCad(chart.dailyPaceReferenceCents),
                )
              },
              style = tokens.moneyBodyStyle.copy(
                fontSize = 11.sp,
                color = cs.onSurface,
                fontWeight = FontWeight.SemiBold,
              ),
              modifier = Modifier
                .padding(horizontal = 9.dp, vertical = 4.dp)
                .testTag("charts_daily_pill"),
            )
          }
        }
      }

      if (!chart.hasWantsAccount) {
        Text(
          text = stringResource(R.string.charts_daily_no_wants_account),
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textSecondary,
          modifier = Modifier.padding(vertical = 12.dp),
        )
      } else {
        // Interactive tooltip callout (or hint)
        DailyBarTooltipRow(
          selectedBar = selectedBar,
          bucketLabel = bucketLabel,
          isCurrentMonth = chart.isCurrentMonth,
          emptyMonth = chart.totalSpentCents == 0L,
          monthName = monthName,
        )

        DailyWantsBarCanvas(
          chart = chart,
          selectedDate = selectedDate,
          onSelectDate = onSelectDate,
        )

        // Legend (status colors for pacing thresholds — independent of account coloring)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          LegendDotItem(color = tokens.statusGreen, label = stringResource(R.string.charts_legend_on_pace))
          LegendDotItem(color = tokens.statusAmber, label = stringResource(R.string.charts_legend_over_pace))
          LegendDotItem(color = tokens.statusRed, label = stringResource(R.string.charts_legend_below_keep))
        }
      }
    }
  }
}

@Composable
private fun DailyBarTooltipRow(
  selectedBar: DailyWantsBar?,
  bucketLabel: String,
  isCurrentMonth: Boolean,
  emptyMonth: Boolean,
  monthName: String,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  if (selectedBar != null) {
    val isUpcoming = isCurrentMonth && selectedBar.isFutureDay
    val (statusIcon, statusColor, statusBg, statusLabel) = when {
      isUpcoming -> Quad(
        Icons.Outlined.BarChart,
        tokens.textSecondary,
        cs.surfaceContainerHigh,
        stringResource(R.string.charts_daily_status_upcoming),
      )
      selectedBar.status == WantsBudgetStatus.GREEN -> Quad(
        Icons.Outlined.CheckCircle,
        tokens.statusGreen,
        tokens.statusGreenBg,
        stringResource(R.string.charts_daily_status_on_pace),
      )
      selectedBar.status == WantsBudgetStatus.AMBER -> Quad(
        Icons.Outlined.WarningAmber,
        tokens.statusAmber,
        tokens.statusAmberBg,
        stringResource(R.string.charts_daily_status_over_pace),
      )
      else -> Quad(
        Icons.Outlined.ErrorOutline,
        tokens.statusRed,
        tokens.statusRedBg,
        stringResource(R.string.charts_daily_status_below_keep),
      )
    }

    val dateStr = selectedBar.date.format(tooltipDateFormatter)
    val tooltipText = if (isCurrentMonth && !isUpcoming) {
      stringResource(
        R.string.charts_daily_tooltip_with_limit_format,
        dateStr,
        CurrencyFormatter.formatCad(selectedBar.spentCents),
        CurrencyFormatter.formatCad(selectedBar.dailyLimitCents),
      )
    } else {
      stringResource(
        R.string.charts_daily_tooltip_format,
        dateStr,
        CurrencyFormatter.formatCad(selectedBar.spentCents),
      )
    }

    Surface(
      shape = tokens.smallShape,
      color = statusBg,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("charts_daily_tooltip"),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = tooltipText,
          style = tokens.moneyBodyStyle.copy(
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurface,
          ),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.size(8.dp))
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(
            imageVector = statusIcon,
            contentDescription = null,
            tint = statusColor,
            modifier = Modifier.size(14.dp),
          )
          Text(
            text = statusLabel,
            style = MaterialTheme.typography.labelSmall.copy(
              color = statusColor,
              fontWeight = FontWeight.SemiBold,
            ),
            maxLines = 1,
          )
        }
      }
    }
  } else {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = if (emptyMonth) {
          stringResource(R.string.charts_daily_bucket_empty_month_format, bucketLabel, monthName)
        } else {
          stringResource(R.string.charts_tap_bar_hint)
        },
        style = MaterialTheme.typography.labelSmall,
        color = tokens.textTertiary,
      )
    }
  }
}

@Composable
private fun DailyWantsBarCanvas(
  chart: DailyWantsPaceChart,
  selectedDate: LocalDate?,
  onSelectDate: (LocalDate) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val textMeasurer = rememberTextMeasurer()

  val todayMarkerLabel = stringResource(R.string.charts_today_marker)
  val axisLabelStyle = MaterialTheme.typography.labelSmall.copy(
    fontSize = 10.sp,
    color = tokens.textTertiary,
    fontFeatureSettings = "tnum",
  )
  val todayLabelStyle = MaterialTheme.typography.labelSmall.copy(
    fontSize = 9.sp,
    fontWeight = FontWeight.SemiBold,
    color = tokens.textSecondary,
  )
  val baselineColor = tokens.outlineStrong.copy(alpha = 0.55f)
  val zeroTickColor = tokens.outlineStrong.copy(alpha = 0.35f)
  val dashedLineColor = tokens.textSecondary.copy(alpha = 0.78f)
  val avgLineColor = tokens.textSecondary.copy(alpha = 0.55f)
  val todayMarkerLineColor = tokens.textSecondary.copy(alpha = 0.45f)
  val selectedHighlightColor = cs.onSurface.copy(alpha = 0.08f)
  val barCornerDp = when (tokens.appearance.cornerStyle) {
    CornerStyle.SHARP -> 1.dp
    CornerStyle.BALANCED -> 3.dp
    CornerStyle.PILL -> 4.dp
  }

  val days = chart.days
  val dayCount = days.size.coerceAtLeast(1)
  val markerDays = remember(dayCount) {
    listOf(1, 8, 15, 22, dayCount).distinct()
  }

  val plotBackdropColor = cs.surfaceContainerLow.copy(alpha = if (tokens.isDark) 0.55f else 0.70f)

  Canvas(
    modifier = Modifier
      .fillMaxWidth()
      .height(148.dp)
      .pointerInput(days) {
        detectTapGestures { offset ->
          val slotWidth = size.width.toFloat() / dayCount.toFloat()
          if (slotWidth <= 0f) return@detectTapGestures
          val index = (offset.x / slotWidth).toInt().coerceIn(0, days.lastIndex)
          onSelectDate(days[index].date)
        }
      }
      .testTag("charts_daily_wants_canvas"),
  ) {
    val topPadding = 18.dp.toPx()
    val bottomAxisHeight = 18.dp.toPx()
    val plotHeight = (size.height - topPadding - bottomAxisHeight).coerceAtLeast(1f)
    val baselineY = topPadding + plotHeight
    val slotWidth = size.width / dayCount.toFloat()
    val barWidth = (slotWidth * 0.64f).coerceAtLeast(3.dp.toPx())
    val cornerRadius = CornerRadius(barCornerDp.toPx(), barCornerDp.toPx())

    val maxSpent = days.maxOfOrNull { it.spentCents } ?: 0L
    val scaleMax = (maxOf(maxSpent, chart.dailyPaceReferenceCents, 100L) * 1.15f).coerceAtLeast(1f)

    // Subtle plot area backdrop so the full 0-to-ceiling frame is clearly visible
    drawRoundRect(
      color = plotBackdropColor,
      topLeft = Offset(0f, topPadding - 2.dp.toPx()),
      size = Size(size.width, plotHeight + 2.dp.toPx()),
      cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
    )

    // Subtle mid gridline
    drawLine(
      color = baselineColor.copy(alpha = 0.25f),
      start = Offset(0f, topPadding + plotHeight * 0.5f),
      end = Offset(size.width, topPadding + plotHeight * 0.5f),
      strokeWidth = 0.75.dp.toPx(),
    )

    // Today vertical dashed marker + top label (This Month only)
    val todayIndex = if (chart.isCurrentMonth && chart.todayDayOfMonth != null) {
      (chart.todayDayOfMonth - 1).coerceIn(0, dayCount - 1)
    } else {
      null
    }
    if (todayIndex != null) {
      val todayCenterX = slotWidth * todayIndex + slotWidth / 2f
      drawLine(
        color = todayMarkerLineColor,
        start = Offset(todayCenterX, topPadding - 2.dp.toPx()),
        end = Offset(todayCenterX, baselineY),
        strokeWidth = 1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f),
      )

      val measuredToday = textMeasurer.measure(text = todayMarkerLabel, style = todayLabelStyle)
      val todayTextX = (todayCenterX - measuredToday.size.width / 2f)
        .coerceIn(0f, (size.width - measuredToday.size.width).coerceAtLeast(0f))
      drawText(
        textLayoutResult = measuredToday,
        topLeft = Offset(todayTextX, 2.dp.toPx()),
      )
    }

    // Draw each calendar day bar
    days.forEachIndexed { index, bar ->
      val centerX = slotWidth * index + slotWidth / 2f
      val isSelected = selectedDate == bar.date

      if (isSelected) {
        drawRoundRect(
          color = selectedHighlightColor,
          topLeft = Offset(slotWidth * index, topPadding - 2.dp.toPx()),
          size = Size(slotWidth, plotHeight + 2.dp.toPx()),
          cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
        )
      }

      val baseColor = when (bar.status) {
        WantsBudgetStatus.GREEN -> tokens.statusGreen
        WantsBudgetStatus.AMBER -> tokens.statusAmber
        WantsBudgetStatus.RED -> tokens.statusRed
      }
      val alpha = when {
        selectedDate == null || isSelected -> 1f
        else -> 0.42f
      }

      if (bar.spentCents > 0L) {
        val rawHeight = (bar.spentCents.toFloat() / scaleMax) * plotHeight
        val clampedHeight = rawHeight.coerceIn(4.dp.toPx(), plotHeight)
        val topY = baselineY - clampedHeight
        drawRoundRect(
          color = baseColor.copy(alpha = alpha),
          topLeft = Offset(centerX - barWidth / 2f, topY),
          size = Size(barWidth, clampedHeight),
          cornerRadius = cornerRadius,
        )
      } else {
        // Minimal baseline tick so zero-spend days remain clearly readable & tappable
        val tickColor = if (bar.isBelowKeepGoal) {
          tokens.statusRed.copy(alpha = if (isSelected) 0.9f else 0.55f)
        } else {
          zeroTickColor.copy(alpha = if (isSelected) 0.9f else 0.5f)
        }
        val tickHeight = if (bar.isBelowKeepGoal) 3.dp.toPx() else 2.dp.toPx()
        drawRoundRect(
          color = tickColor,
          topLeft = Offset(centerX - barWidth / 2f, baselineY - tickHeight),
          size = Size(barWidth, tickHeight),
          cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
        )
      }
    }

    // Bottom baseline
    drawLine(
      color = baselineColor,
      start = Offset(0f, baselineY),
      end = Offset(size.width, baselineY),
      strokeWidth = 1.dp.toPx(),
    )

    // Horizontal dashed reference line:
    // - This Month: forward-only from Today through end of month (remaining runway)
    // - Last Month: subtle full-month daily average line
    if (chart.dailyPaceReferenceCents > 0L) {
      val lineY = (baselineY - (chart.dailyPaceReferenceCents.toFloat() / scaleMax) * plotHeight)
        .coerceIn(topPadding, baselineY - 2.dp.toPx())
      if (todayIndex != null) {
        val startX = slotWidth * todayIndex + slotWidth / 2f
        drawLine(
          color = dashedLineColor,
          start = Offset(startX, lineY),
          end = Offset(size.width, lineY),
          strokeWidth = 1.4.dp.toPx(),
          pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f),
        )
      } else {
        drawLine(
          color = avgLineColor,
          start = Offset(0f, lineY),
          end = Offset(size.width, lineY),
          strokeWidth = 1.2.dp.toPx(),
          pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
        )
      }
    }

    // Bottom axis day markers (1, 8, 15, 22, end-of-month)
    markerDays.forEach { day ->
      val index = (day - 1).coerceIn(0, dayCount - 1)
      val centerX = slotWidth * index + slotWidth / 2f
      val measured = textMeasurer.measure(text = day.toString(), style = axisLabelStyle)
      val textX = (centerX - measured.size.width / 2f)
        .coerceIn(0f, (size.width - measured.size.width).coerceAtLeast(0f))
      drawText(
        textLayoutResult = measured,
        topLeft = Offset(textX, baselineY + 5.dp.toPx()),
      )
    }
  }
}

@Composable
private fun LegendDotItem(
  color: Color,
  label: String,
) {
  val tokens = CadenceTheme.tokens
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    Box(
      modifier = Modifier
        .size(8.dp)
        .clip(CircleShape)
        .background(color),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
      color = tokens.textSecondary,
    )
  }
}

/**
 * Assigns a stable, collision-free non-account categorical color per category ID across all
 * user categories, decoupled from legacy parent category groups and active UI accent presets.
 */
private fun buildStableCategoryColorMap(
  categories: List<Category>,
  palette: List<Color>,
): Map<String, Color> {
  val sorted = categories.sortedBy { it.id }
  return buildMap {
    sorted.forEachIndexed { index, category ->
      put(category.id, palette[index % palette.size])
    }
  }
}

private data class Quad<A, B, C, D>(
  val first: A,
  val second: B,
  val third: C,
  val fourth: D,
)
