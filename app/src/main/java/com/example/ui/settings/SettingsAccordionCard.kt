package com.example.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.CadenceTheme

@Composable
fun SettingsAccordionCard(
  title: String,
  summary: String,
  expanded: Boolean,
  onToggleExpand: () -> Unit,
  cardTestTag: String,
  headerTestTag: String,
  modifier: Modifier = Modifier,
  iconVector: ImageVector? = null,
  iconPainter: Painter? = null,
  summaryTestTag: String? = null,
  bodyVerticalSpacing: Int = 12,
  content: @Composable ColumnScope.() -> Unit,
) {
  val tokens = CadenceTheme.tokens
  val cs = MaterialTheme.colorScheme
  val chevronRotation by animateFloatAsState(
    targetValue = if (expanded) 180f else 0f,
    animationSpec = tween(durationMillis = 200),
    label = "accordion_chevron_rotation",
  )

  Surface(
    shape = tokens.cardShape,
    color = tokens.cardColor,
    border = tokens.cardBorder(),
    modifier = modifier
      .fillMaxWidth()
      .animateContentSize()
      .testTag(cardTestTag),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .defaultMinSize(minHeight = 48.dp)
          .clickable(onClick = onToggleExpand)
          .padding(horizontal = 16.dp, vertical = 14.dp)
          .testTag(headerTestTag),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        when {
          iconVector != null -> Icon(
            imageVector = iconVector,
            contentDescription = null,
            tint = cs.primary,
            modifier = Modifier.size(20.dp),
          )
          iconPainter != null -> Icon(
            painter = iconPainter,
            contentDescription = null,
            tint = cs.primary,
            modifier = Modifier.size(20.dp),
          )
        }

        Row(
          modifier = Modifier.weight(1f),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (expanded || summary.isEmpty()) Modifier.weight(1f) else Modifier,
          )

          if (!expanded && summary.isNotEmpty()) {
            Text(
              text = summary,
              style = MaterialTheme.typography.labelSmall,
              color = tokens.textTertiary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              textAlign = TextAlign.End,
              modifier = Modifier
                .weight(1f)
                .then(if (summaryTestTag != null) Modifier.testTag(summaryTestTag) else Modifier),
            )
          }
        }

        Icon(
          imageVector = Icons.Outlined.ExpandMore,
          contentDescription = stringResource(
            if (expanded) R.string.cd_collapse_section else R.string.cd_expand_section,
          ),
          tint = tokens.textSecondary,
          modifier = Modifier
            .size(22.dp)
            .rotate(chevronRotation),
        )
      }

      AnimatedVisibility(visible = expanded) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 14.dp),
          verticalArrangement = Arrangement.spacedBy(bodyVerticalSpacing.dp),
        ) {
          HorizontalDivider(color = tokens.dividerColor, thickness = 0.5.dp)
          content()
        }
      }
    }
  }
}
