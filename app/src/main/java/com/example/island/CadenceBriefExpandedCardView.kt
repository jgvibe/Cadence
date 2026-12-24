package com.example.island

import android.content.Context
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.compose.ui.graphics.toArgb
import com.example.R
import com.example.model.TransactionType
import com.example.model.WantsBudgetStatus
import com.example.widget.WidgetCardBgColor
import com.example.widget.WidgetCardBorderColor
import com.example.widget.WidgetDashboardModel
import com.example.widget.WidgetDividerColor
import com.example.widget.WidgetDmzBlueBgColor
import com.example.widget.WidgetDmzBlueBorderColor
import com.example.widget.WidgetDmzBlueTextColor
import com.example.widget.WidgetDmzBnplBorderColor
import com.example.widget.WidgetEmeraldColor
import com.example.widget.WidgetEmeraldContainerColor
import com.example.widget.WidgetLaunchAction
import com.example.widget.WidgetOnEmeraldColor
import com.example.widget.WidgetOnEmeraldContainerColor
import com.example.widget.WidgetPillBgColor
import com.example.widget.WidgetPillBorderColor
import com.example.widget.WidgetStatusAmberBgColor
import com.example.widget.WidgetStatusAmberColor
import com.example.widget.WidgetStatusAmberTextColor
import com.example.widget.WidgetStatusRedBgColor
import com.example.widget.WidgetStatusRedColor
import com.example.widget.WidgetStatusRedTextColor
import com.example.widget.WidgetTextPrimaryColor
import com.example.widget.WidgetTextSecondaryColor
import com.example.widget.WidgetTextTertiaryColor
import com.example.widget.WidgetTransferSlateColor
import com.sameerasw.island.sdk.HostInfo
import kotlin.math.roundToInt

internal data class BriefCardTapTarget(
  val action: WidgetLaunchAction,
  val rowIndex: Int = 0,
)

/**
 * Lightweight Android View rendering the full Safe to Spend dashboard card inside
 * [android.view.SurfaceControlViewHost] for Essentials' expandable Brief page.
 *
 * Mirrors [com.example.widget.CadenceDashboardWidget] (4x3 parity):
 * 1. Top header row (`CADENCE · SAFE TO SPEND` + status pill)
 * 2. Hero Safe-to-Spend amount, days left + pacing subtext, Needs/Wants micro-stats,
 *    and optional DMZ next-due micro-badge
 * 3. Flexible Recent Activity section (adapts row count cleanly to host surface height)
 * 4. Pinned bottom Quick-Log / Favorites action strip
 *
 * Every text node enforces single-line ellipsizing so large system font scales never clip.
 */
internal class CadenceBriefExpandedCardView(
  context: Context,
) : LinearLayout(context) {

  internal class RecentRowHolder(
    val container: LinearLayout,
    val labelView: TextView,
    val dateView: TextView,
    val amountView: TextView,
  ) {
    var tapTarget: BriefCardTapTarget? = null
  }

  internal class ActionPillHolder(
    val textView: TextView,
  ) {
    var tapTarget: BriefCardTapTarget? = null
  }

  internal val headerTitleView: TextView
  internal val statusBadgeView: TextView
  internal val setupPromptView: TextView
  internal val unconfiguredDaysView: TextView
  internal val heroRow: LinearLayout
  internal val heroAmountView: TextView
  internal val daysRemainingView: TextView
  internal val pacingSubtextView: TextView
  internal val subtotalsRow: LinearLayout
  internal val needsColumn: LinearLayout
  internal val needsLabelView: TextView
  internal val needsAmountView: TextView
  internal val wantsColumn: LinearLayout
  internal val wantsLabelView: TextView
  internal val wantsAmountView: TextView
  internal val nextDueBadgeView: TextView
  internal val recentSection: LinearLayout
  internal val recentHeaderView: TextView
  internal val recentEmptyView: TextView
  internal val recentRows: List<RecentRowHolder>
  internal val compactSpacer: View
  internal val actionStripContainer: LinearLayout
  internal val actionPills: List<ActionPillHolder>

  private val cardBackgroundDrawable = GradientDrawable()
  private val hitRect = Rect()

  private var nextDueTapTarget: BriefCardTapTarget? = null
  private var actionClickListener: ((BriefCardTapTarget) -> Unit)? = null
  private var boundModel: WidgetDashboardModel? = null
  private var lastAvailableHeightPx: Int = 0

  init {
    orientation = VERTICAL
    isClickable = true
    isFocusable = true
    val padH = dp(12)
    val padV = dp(10)
    setPadding(padH, padV, padH, padV)
    clipToOutline = true

    applyCardChrome(
      borderColor = WidgetCardBorderColor.toArgb(),
      cornerRadiusPx = dpF(DEFAULT_CORNER_DP),
    )

    setOnClickListener {
      actionClickListener?.invoke(BriefCardTapTarget(WidgetLaunchAction.OpenHome))
    }

    // 1. TOP HEADER ROW: Title + Wants status badge
    val headerRow = LinearLayout(context).apply {
      orientation = HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
    }

    headerTitleView = createSingleLineText(
      sizeSp = 9f,
      color = WidgetTextTertiaryColor.toArgb(),
      typeface = Typeface.SANS_SERIF,
      style = Typeface.BOLD,
    ).apply {
      layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
    }

    statusBadgeView = createSingleLineText(
      sizeSp = 8f,
      color = WidgetOnEmeraldContainerColor.toArgb(),
      typeface = Typeface.SANS_SERIF,
      style = Typeface.BOLD,
    ).apply {
      layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
        marginStart = dp(6)
      }
      setPadding(dp(6), dp(2), dp(6), dp(2))
    }

    headerRow.addView(headerTitleView)
    headerRow.addView(statusBadgeView)
    addView(headerRow)

    // Unconfigured setup prompt + days remaining (shown only before onboarding completes)
    setupPromptView = createSingleLineText(
      sizeSp = 16f,
      color = WidgetTextPrimaryColor.toArgb(),
      typeface = Typeface.SANS_SERIF,
      style = Typeface.BOLD,
    ).apply {
      layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(4)
      }
      visibility = View.GONE
    }
    addView(setupPromptView)

    unconfiguredDaysView = createSingleLineText(
      sizeSp = 10f,
      color = WidgetTextSecondaryColor.toArgb(),
      typeface = Typeface.SANS_SERIF,
      style = Typeface.NORMAL,
    ).apply {
      layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(2)
      }
      visibility = View.GONE
    }
    addView(unconfiguredDaysView)

    // 2. HERO SAFE-TO-SPEND & PACING ROW
    heroRow = LinearLayout(context).apply {
      orientation = HORIZONTAL
      gravity = Gravity.BOTTOM
      layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(4)
      }
    }

    heroAmountView = createSingleLineText(
      sizeSp = 20f,
      color = WidgetTextPrimaryColor.toArgb(),
      typeface = Typeface.MONOSPACE,
      style = Typeface.BOLD,
    ).apply {
      layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
    }

    val rightPacingColumn = LinearLayout(context).apply {
      orientation = VERTICAL
      gravity = Gravity.END
      layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
        marginStart = dp(6)
      }
    }

    daysRemainingView = createSingleLineText(
      sizeSp = 10f,
      color = WidgetTextSecondaryColor.toArgb(),
      typeface = Typeface.SANS_SERIF,
      style = Typeface.NORMAL,
    ).apply {
      layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
      gravity = Gravity.END
    }

    pacingSubtextView = createSingleLineText(
      sizeSp = 10f,
      color = WidgetEmeraldColor.toArgb(),
      typeface = Typeface.SANS_SERIF,
      style = Typeface.BOLD,
    ).apply {
      layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(1)
      }
      gravity = Gravity.END
    }

    rightPacingColumn.addView(daysRemainingView)
    rightPacingColumn.addView(pacingSubtextView)
    heroRow.addView(heroAmountView)
    heroRow.addView(rightPacingColumn)
    addView(heroRow)

    // Needs / Wants micro-stats + optional DMZ Next-Due micro-badge
    subtotalsRow = LinearLayout(context).apply {
      orientation = HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(5)
      }
    }

    val totalsGroup = LinearLayout(context).apply {
      orientation = HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
    }

    needsLabelView = createSingleLineText(
      sizeSp = 9f,
      color = WidgetTextTertiaryColor.toArgb(),
      typeface = Typeface.SANS_SERIF,
      style = Typeface.BOLD,
    ).apply {
      text = context.getString(R.string.widget_subtotal_simplii_label)
      layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
    }
    needsAmountView = createSingleLineText(
      sizeSp = 12f,
      color = WidgetTextPrimaryColor.toArgb(),
      typeface = Typeface.SANS_SERIF,
      style = Typeface.BOLD,
    ).apply {
      layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
    }
    needsColumn = LinearLayout(context).apply {
      orientation = VERTICAL
      layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
      addView(needsLabelView)
      addView(needsAmountView)
    }

    wantsLabelView = createSingleLineText(
      sizeSp = 9f,
      color = WidgetTextTertiaryColor.toArgb(),
      typeface = Typeface.SANS_SERIF,
      style = Typeface.BOLD,
    ).apply {
      text = context.getString(R.string.widget_subtotal_tangerine_label)
      layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
    }
    wantsAmountView = createSingleLineText(
      sizeSp = 12f,
      color = WidgetTextPrimaryColor.toArgb(),
      typeface = Typeface.SANS_SERIF,
      style = Typeface.BOLD,
    ).apply {
      layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
    }
    wantsColumn = LinearLayout(context).apply {
      orientation = VERTICAL
      layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
        marginStart = dp(18)
      }
      addView(wantsLabelView)
      addView(wantsAmountView)
    }

    totalsGroup.addView(needsColumn)
    totalsGroup.addView(wantsColumn)

    nextDueBadgeView = createSingleLineText(
      sizeSp = 9f,
      color = WidgetDmzBlueTextColor.toArgb(),
      typeface = Typeface.SANS_SERIF,
      style = Typeface.BOLD,
    ).apply {
      layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
        marginStart = dp(8)
      }
      setPadding(dp(6), dp(2), dp(6), dp(2))
      visibility = View.GONE
      isClickable = true
      setOnClickListener {
        nextDueTapTarget?.let { target -> actionClickListener?.invoke(target) }
      }
    }

    subtotalsRow.addView(totalsGroup)
    subtotalsRow.addView(nextDueBadgeView)
    addView(subtotalsRow)

    // 3. FLEXIBLE MIDDLE SECTION: Recent Activity (matching 4x3 widget)
    recentSection = LinearLayout(context).apply {
      orientation = VERTICAL
      layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply {
        topMargin = dp(6)
      }
    }

    val recentDivider = View(context).apply {
      layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dpF(1.5f).roundToInt().coerceAtLeast(1))
      setBackgroundColor(WidgetDividerColor.toArgb())
    }
    recentSection.addView(recentDivider)

    recentHeaderView = createSingleLineText(
      sizeSp = 9f,
      color = WidgetTextTertiaryColor.toArgb(),
      typeface = Typeface.SANS_SERIF,
      style = Typeface.BOLD,
    ).apply {
      text = context.getString(R.string.widget_recent_activity_header)
      layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(5)
        bottomMargin = dp(3)
      }
    }
    recentSection.addView(recentHeaderView)

    recentEmptyView = createSingleLineText(
      sizeSp = 11f,
      color = WidgetTextTertiaryColor.toArgb(),
      typeface = Typeface.SANS_SERIF,
      style = Typeface.NORMAL,
    ).apply {
      text = context.getString(R.string.widget_recent_empty)
      layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
      visibility = View.GONE
    }
    recentSection.addView(recentEmptyView)

    recentRows = List(MAX_RECENT_ROWS) {
      createRecentRowHolder().also { holder ->
        recentSection.addView(holder.container)
      }
    }
    addView(recentSection)

    // Fallback spacer used when unconfigured or when the host constrains surface height
    compactSpacer = View(context).apply {
      layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
      visibility = View.GONE
    }
    addView(compactSpacer)

    // 4. PINNED BOTTOM SECTION: Divider + Quick-Log / Favorites strip
    val bottomDivider = View(context).apply {
      layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dpF(1.5f).roundToInt().coerceAtLeast(1)).apply {
        topMargin = dp(6)
        bottomMargin = dp(6)
      }
      setBackgroundColor(WidgetDividerColor.toArgb())
    }
    addView(bottomDivider)

    actionStripContainer = LinearLayout(context).apply {
      orientation = HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(ACTION_STRIP_HEIGHT_DP))
    }

    actionPills = List(MAX_ACTION_PILLS) {
      createActionPillHolder().also { holder ->
        actionStripContainer.addView(holder.textView)
      }
    }
    addView(actionStripContainer)
  }

  fun setOnBriefActionClickListener(listener: ((BriefCardTapTarget) -> Unit)?) {
    actionClickListener = listener
  }

  fun applyAvailableHeight(heightPx: Int) {
    if (heightPx <= 0) return
    lastAvailableHeightPx = heightPx
    boundModel?.let { updateRecentSectionVisibility(it, heightPx) }
  }

  override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
    super.onSizeChanged(w, h, oldw, oldh)
    if (h > 0 && h != lastAvailableHeightPx) {
      lastAvailableHeightPx = h
      boundModel?.let { updateRecentSectionVisibility(it, h) }
    }
  }

  fun bind(
    model: WidgetDashboardModel,
    hostInfo: HostInfo? = null,
    availableHeightPx: Int = lastAvailableHeightPx,
  ) {
    boundModel = model
    if (availableHeightPx > 0) {
      lastAvailableHeightPx = availableHeightPx
    }

    val cornerRadiusPx = hostInfo?.cornerPx?.takeIf { it > 0 }?.toFloat() ?: dpF(DEFAULT_CORNER_DP)
    val isKeepDipped = model.isConfigured && model.hasWantsAccount && model.wantsStatus == WantsBudgetStatus.RED
    applyCardChrome(
      borderColor = if (isKeepDipped) WidgetStatusRedColor.toArgb() else WidgetCardBorderColor.toArgb(),
      cornerRadiusPx = cornerRadiusPx,
    )

    headerTitleView.text = when {
      !model.isConfigured -> context.getString(R.string.widget_header_setup)
      model.hasWantsAccount -> context.getString(R.string.widget_header_default)
      else -> context.getString(R.string.widget_header_total)
    }

    bindStatusBadge(model)
    bindHeroAndSubtotals(model)
    bindRecentRows(model)
    bindQuickActionStrip(model)
    updateRecentSectionVisibility(model, lastAvailableHeightPx)
  }

  /**
   * Maps forwarded touch coordinates in root view space to the specific pill/row
   * target if hit, or falls back to [WidgetLaunchAction.OpenHome].
   */
  fun resolveTapTarget(x: Float, y: Float): BriefCardTapTarget {
    val ix = x.roundToInt()
    val iy = y.roundToInt()

    for (pill in actionPills) {
      val target = pill.tapTarget ?: continue
      if (isPointInsideDescendant(pill.textView, ix, iy)) {
        return target
      }
    }

    if (recentSection.visibility == View.VISIBLE) {
      for (row in recentRows) {
        val target = row.tapTarget ?: continue
        if (isPointInsideDescendant(row.container, ix, iy)) {
          return target
        }
      }
    }

    val dueTarget = nextDueTapTarget
    if (dueTarget != null && isPointInsideDescendant(nextDueBadgeView, ix, iy)) {
      return dueTarget
    }

    return BriefCardTapTarget(WidgetLaunchAction.OpenHome)
  }

  private fun isPointInsideDescendant(child: View, x: Int, y: Int): Boolean {
    if (child.visibility != View.VISIBLE || child.width <= 0 || child.height <= 0) return false
    hitRect.set(0, 0, child.width, child.height)
    return runCatching {
      offsetDescendantRectToMyCoords(child, hitRect)
      hitRect.contains(x, y)
    }.getOrDefault(false)
  }

  private fun bindStatusBadge(model: WidgetDashboardModel) {
    if (model.isConfigured && model.hasWantsAccount) {
      statusBadgeView.visibility = View.VISIBLE
      val style = when (model.wantsStatus) {
        WantsBudgetStatus.GREEN -> BadgeStyle(
          labelRes = R.string.widget_status_on_track,
          bgColor = WidgetEmeraldContainerColor.toArgb(),
          borderColor = WidgetEmeraldColor.toArgb(),
          textColor = WidgetOnEmeraldContainerColor.toArgb(),
        )
        WantsBudgetStatus.AMBER -> BadgeStyle(
          labelRes = R.string.widget_status_over_pace,
          bgColor = WidgetStatusAmberBgColor.toArgb(),
          borderColor = WidgetStatusAmberColor.toArgb(),
          textColor = WidgetStatusAmberTextColor.toArgb(),
        )
        WantsBudgetStatus.RED -> BadgeStyle(
          labelRes = R.string.widget_status_keep_dipped,
          bgColor = WidgetStatusRedBgColor.toArgb(),
          borderColor = WidgetStatusRedColor.toArgb(),
          textColor = WidgetStatusRedTextColor.toArgb(),
        )
      }
      statusBadgeView.text = context.getString(style.labelRes)
      statusBadgeView.setTextColor(style.textColor)
      statusBadgeView.background = createBorderedPillDrawable(
        fillColor = style.bgColor,
        strokeColor = style.borderColor,
        cornerRadiusPx = dpF(8),
      )
    } else {
      statusBadgeView.visibility = View.GONE
    }
  }

  private fun bindHeroAndSubtotals(model: WidgetDashboardModel) {
    if (!model.isConfigured) {
      setupPromptView.visibility = View.VISIBLE
      setupPromptView.text = context.getString(R.string.widget_setup_prompt)
      unconfiguredDaysView.visibility = View.VISIBLE
      unconfiguredDaysView.text = model.daysRemainingText
      heroRow.visibility = View.GONE
      subtotalsRow.visibility = View.GONE
      nextDueTapTarget = null
      return
    }

    setupPromptView.visibility = View.GONE
    unconfiguredDaysView.visibility = View.GONE
    heroRow.visibility = View.VISIBLE

    heroAmountView.text = model.heroAmountText
    heroAmountView.setTextColor(resolveHeroColor(model))
    daysRemainingView.text = model.daysRemainingText

    if (model.pacingSubtext.isNotEmpty()) {
      pacingSubtextView.visibility = View.VISIBLE
      pacingSubtextView.text = model.pacingSubtext
      pacingSubtextView.setTextColor(resolvePacingColor(model))
    } else {
      pacingSubtextView.visibility = View.GONE
    }

    val needsAmount = if (model.hasNeedsAccount) {
      model.compactNeedsText.removePrefix("Needs ").trim()
    } else {
      ""
    }
    val wantsAmount = if (model.hasWantsAccount) {
      model.compactWantsText.removePrefix("Wants ").trim()
    } else {
      ""
    }

    needsColumn.visibility = if (needsAmount.isNotEmpty()) View.VISIBLE else View.GONE
    needsAmountView.text = needsAmount

    wantsColumn.visibility = if (wantsAmount.isNotEmpty()) View.VISIBLE else View.GONE
    wantsAmountView.text = wantsAmount
    (wantsColumn.layoutParams as? MarginLayoutParams)?.let { params ->
      params.marginStart = if (needsAmount.isNotEmpty()) dp(18) else 0
      wantsColumn.layoutParams = params
    }

    val dueBadge = model.nextDueBadge
    if (dueBadge != null) {
      nextDueBadgeView.visibility = View.VISIBLE
      nextDueBadgeView.text = dueBadge.text
      nextDueTapTarget = BriefCardTapTarget(WidgetLaunchAction.OpenDmzBills)
      val bg = when {
        dueBadge.isOverdue -> WidgetStatusRedBgColor.toArgb()
        dueBadge.isUrgent -> WidgetStatusAmberBgColor.toArgb()
        else -> WidgetDmzBlueBgColor.toArgb()
      }
      val border = when {
        dueBadge.isOverdue -> WidgetStatusRedColor.toArgb()
        dueBadge.isUrgent -> WidgetStatusAmberColor.toArgb()
        dueBadge.isBnpl -> WidgetDmzBnplBorderColor.toArgb()
        else -> WidgetDmzBlueBorderColor.toArgb()
      }
      val fg = when {
        dueBadge.isOverdue -> WidgetStatusRedTextColor.toArgb()
        dueBadge.isUrgent -> WidgetStatusAmberTextColor.toArgb()
        else -> WidgetDmzBlueTextColor.toArgb()
      }
      nextDueBadgeView.setTextColor(fg)
      nextDueBadgeView.background = createBorderedPillDrawable(
        fillColor = bg,
        strokeColor = border,
        cornerRadiusPx = dpF(8),
      )
    } else {
      nextDueBadgeView.visibility = View.GONE
      nextDueTapTarget = null
    }

    subtotalsRow.visibility = if (needsAmount.isNotEmpty() || wantsAmount.isNotEmpty() || dueBadge != null) {
      View.VISIBLE
    } else {
      View.GONE
    }
  }

  private fun bindRecentRows(model: WidgetDashboardModel) {
    val items = model.recentItems.take(MAX_RECENT_ROWS)
    recentEmptyView.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE

    recentRows.forEachIndexed { index, holder ->
      val item = items.getOrNull(index)
      if (item == null) {
        holder.container.visibility = View.GONE
        holder.tapTarget = null
      } else {
        holder.container.visibility = View.VISIBLE
        holder.labelView.text = item.label
        holder.dateView.text = item.shortDate
        holder.amountView.text = item.formattedAmount
        holder.amountView.setTextColor(
          when (item.type) {
            TransactionType.INCOME -> WidgetEmeraldColor.toArgb()
            TransactionType.TRANSFER -> WidgetTransferSlateColor.toArgb()
            TransactionType.EXPENSE -> WidgetTextPrimaryColor.toArgb()
          },
        )
        holder.tapTarget = BriefCardTapTarget(
          action = WidgetLaunchAction.EditTransaction(item.transactionId),
          rowIndex = index,
        )
      }
    }
  }

  private fun updateRecentSectionVisibility(
    model: WidgetDashboardModel,
    availableHeightPx: Int,
  ) {
    if (!model.isConfigured) {
      recentSection.visibility = View.GONE
      compactSpacer.visibility = View.VISIBLE
      return
    }

    val density = resources.displayMetrics.density.takeIf { it > 0f } ?: 1f
    val fontScale = resources.configuration.fontScale.coerceAtLeast(1f)
    val heightDp = if (availableHeightPx > 0) availableHeightPx / density else Float.MAX_VALUE
    val effectiveMinRecentDp = MIN_RECENT_SECTION_HEIGHT_DP * (1f + (fontScale - 1f) * 0.35f)

    if (heightDp < effectiveMinRecentDp) {
      recentSection.visibility = View.GONE
      compactSpacer.visibility = View.VISIBLE
      return
    }

    recentSection.visibility = View.VISIBLE
    compactSpacer.visibility = View.GONE

    val maxVisibleRows = when {
      heightDp >= THREE_ROWS_MIN_HEIGHT_DP * (1f + (fontScale - 1f) * 0.35f) -> 3
      heightDp >= TWO_ROWS_MIN_HEIGHT_DP * (1f + (fontScale - 1f) * 0.35f) -> 2
      else -> 1
    }

    val items = model.recentItems.take(MAX_RECENT_ROWS)
    recentEmptyView.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    recentRows.forEachIndexed { index, holder ->
      holder.container.visibility = if (index < items.size && index < maxVisibleRows) {
        View.VISIBLE
      } else {
        View.GONE
      }
    }
  }

  private fun bindQuickActionStrip(model: WidgetDashboardModel) {
    val favorites = model.quickLogFavorites.take(3)
    val specs = if (favorites.isNotEmpty()) {
      buildList {
        favorites.forEachIndexed { index, fav ->
          add(
            ActionPillSpec(
              label = fav.label,
              isPrimaryEmerald = false,
              fixedWidthDp = null,
              tapTarget = BriefCardTapTarget(
                action = WidgetLaunchAction.QuickLogFavorite(fav.favoriteId),
                rowIndex = index,
              ),
            ),
          )
        }
        val defaultLogAction = if (model.hasWantsAccount) {
          WidgetLaunchAction.QuickAddWants
        } else {
          WidgetLaunchAction.QuickAddNeeds
        }
        add(
          ActionPillSpec(
            label = context.getString(R.string.widget_action_quick_log),
            isPrimaryEmerald = true,
            fixedWidthDp = QUICK_LOG_PILL_WIDTH_DP,
            tapTarget = BriefCardTapTarget(action = defaultLogAction),
          ),
        )
      }
    } else {
      listOf(
        ActionPillSpec(
          label = context.getString(R.string.widget_action_add_needs),
          isPrimaryEmerald = false,
          fixedWidthDp = null,
          tapTarget = BriefCardTapTarget(WidgetLaunchAction.QuickAddNeeds),
        ),
        ActionPillSpec(
          label = context.getString(R.string.widget_action_add_wants),
          isPrimaryEmerald = true,
          fixedWidthDp = null,
          tapTarget = BriefCardTapTarget(WidgetLaunchAction.QuickAddWants),
        ),
        ActionPillSpec(
          label = context.getString(R.string.widget_action_favorites),
          isPrimaryEmerald = false,
          fixedWidthDp = null,
          tapTarget = BriefCardTapTarget(WidgetLaunchAction.OpenFavorites),
        ),
      )
    }

    actionPills.forEachIndexed { index, holder ->
      val spec = specs.getOrNull(index)
      if (spec == null) {
        holder.textView.visibility = View.GONE
        holder.tapTarget = null
      } else {
        holder.textView.visibility = View.VISIBLE
        holder.textView.text = spec.label
        holder.tapTarget = spec.tapTarget
        val params = if (spec.fixedWidthDp != null) {
          LayoutParams(dp(spec.fixedWidthDp), LayoutParams.MATCH_PARENT)
        } else {
          LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
        }
        params.marginStart = if (index > 0) dp(5) else 0
        holder.textView.layoutParams = params

        if (spec.isPrimaryEmerald) {
          holder.textView.setTextColor(WidgetOnEmeraldColor.toArgb())
          holder.textView.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(WidgetEmeraldColor.toArgb())
            cornerRadius = dpF(PILL_CORNER_DP)
          }
        } else {
          holder.textView.setTextColor(WidgetTextPrimaryColor.toArgb())
          holder.textView.background = createBorderedPillDrawable(
            fillColor = WidgetPillBgColor.toArgb(),
            strokeColor = WidgetPillBorderColor.toArgb(),
            cornerRadiusPx = dpF(PILL_CORNER_DP),
          )
        }
      }
    }
  }

  private fun createRecentRowHolder(): RecentRowHolder {
    val row = LinearLayout(context).apply {
      orientation = HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
      setPadding(0, dp(2), 0, dp(2))
      visibility = View.GONE
      isClickable = true
    }

    val labelView = createSingleLineText(
      sizeSp = 11f,
      color = WidgetTextPrimaryColor.toArgb(),
      typeface = Typeface.SANS_SERIF,
      style = Typeface.NORMAL,
    ).apply {
      layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
    }

    val dateView = createSingleLineText(
      sizeSp = 10f,
      color = WidgetTextTertiaryColor.toArgb(),
      typeface = Typeface.SANS_SERIF,
      style = Typeface.NORMAL,
    ).apply {
      layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
        marginStart = dp(6)
      }
    }

    val amountView = createSingleLineText(
      sizeSp = 11f,
      color = WidgetTextPrimaryColor.toArgb(),
      typeface = Typeface.MONOSPACE,
      style = Typeface.BOLD,
    ).apply {
      layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
        marginStart = dp(6)
      }
    }

    row.addView(labelView)
    row.addView(dateView)
    row.addView(amountView)

    val holder = RecentRowHolder(
      container = row,
      labelView = labelView,
      dateView = dateView,
      amountView = amountView,
    )
    row.setOnClickListener {
      holder.tapTarget?.let { target -> actionClickListener?.invoke(target) }
    }
    return holder
  }

  private fun createActionPillHolder(): ActionPillHolder {
    val pill = createSingleLineText(
      sizeSp = 11f,
      color = WidgetTextPrimaryColor.toArgb(),
      typeface = Typeface.SANS_SERIF,
      style = Typeface.BOLD,
    ).apply {
      gravity = Gravity.CENTER
      setPadding(dp(6), 0, dp(6), 0)
      visibility = View.GONE
      isClickable = true
    }
    val holder = ActionPillHolder(pill)
    pill.setOnClickListener {
      holder.tapTarget?.let { target -> actionClickListener?.invoke(target) }
    }
    return holder
  }

  private fun createSingleLineText(
    sizeSp: Float,
    @ColorInt color: Int,
    typeface: Typeface,
    style: Int,
  ): TextView = TextView(context).apply {
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    setTextColor(color)
    setTypeface(typeface, style)
    isSingleLine = true
    maxLines = 1
    ellipsize = TextUtils.TruncateAt.END
    includeFontPadding = false
  }

  private fun applyCardChrome(
    @ColorInt borderColor: Int,
    cornerRadiusPx: Float,
  ) {
    cardBackgroundDrawable.shape = GradientDrawable.RECTANGLE
    cardBackgroundDrawable.setColor(WidgetCardBgColor.toArgb())
    cardBackgroundDrawable.cornerRadius = cornerRadiusPx
    cardBackgroundDrawable.setStroke(dp(2).coerceAtLeast(1), borderColor)
    background = cardBackgroundDrawable
  }

  private fun createBorderedPillDrawable(
    @ColorInt fillColor: Int,
    @ColorInt strokeColor: Int,
    cornerRadiusPx: Float,
  ): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    setColor(fillColor)
    cornerRadius = cornerRadiusPx
    setStroke(dpF(1.5f).roundToInt().coerceAtLeast(1), strokeColor)
  }

  @ColorInt
  private fun resolveHeroColor(model: WidgetDashboardModel): Int {
    if (!model.isConfigured || !model.hasWantsAccount) return WidgetTextPrimaryColor.toArgb()
    return when (model.wantsStatus) {
      WantsBudgetStatus.GREEN -> WidgetTextPrimaryColor.toArgb()
      WantsBudgetStatus.AMBER -> WidgetStatusAmberColor.toArgb()
      WantsBudgetStatus.RED -> WidgetStatusRedColor.toArgb()
    }
  }

  @ColorInt
  private fun resolvePacingColor(model: WidgetDashboardModel): Int {
    if (!model.hasWantsAccount) return WidgetTextSecondaryColor.toArgb()
    return when (model.wantsStatus) {
      WantsBudgetStatus.GREEN -> WidgetEmeraldColor.toArgb()
      WantsBudgetStatus.AMBER -> WidgetStatusAmberColor.toArgb()
      WantsBudgetStatus.RED -> WidgetStatusRedTextColor.toArgb()
    }
  }

  private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

  private fun dpF(value: Number): Float = value.toFloat() * resources.displayMetrics.density

  private data class BadgeStyle(
    val labelRes: Int,
    @ColorInt val bgColor: Int,
    @ColorInt val borderColor: Int,
    @ColorInt val textColor: Int,
  )

  private data class ActionPillSpec(
    val label: String,
    val isPrimaryEmerald: Boolean,
    val fixedWidthDp: Int?,
    val tapTarget: BriefCardTapTarget,
  )

  companion object {
    private const val DEFAULT_CORNER_DP = 20f
    private const val PILL_CORNER_DP = 12f
    private const val ACTION_STRIP_HEIGHT_DP = 34
    private const val QUICK_LOG_PILL_WIDTH_DP = 58
    private const val MAX_RECENT_ROWS = 3
    private const val MAX_ACTION_PILLS = 4
    private const val MIN_RECENT_SECTION_HEIGHT_DP = 182f
    private const val TWO_ROWS_MIN_HEIGHT_DP = 200f
    private const val THREE_ROWS_MIN_HEIGHT_DP = 222f
  }
}
