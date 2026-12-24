package com.example.wear.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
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

/**
 * One-shot first-open Wear OS permission screen requesting only `POST_NOTIFICATIONS` for
 * background sync and alert notifications, with a non-nagging skip and manual recheck path.
 */
@Composable
fun PermissionGateScreen(
  isManualRecheck: Boolean,
  onAllowClick: () -> Unit,
  onOpenSystemSettingsClick: () -> Unit,
  onRecheckClick: () -> Unit,
  onSkipOrBackClick: () -> Unit,
) {
  val columnState = rememberTransformingLazyColumnState()
  val transformationSpec = rememberTransformationSpec()
  val scrollCaptureInProgress = LocalScrollCaptureInProgress.current
  val cs = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  ScreenScaffold(
    scrollState = columnState,
    scrollIndicator = {
      if (!scrollCaptureInProgress) {
        ScrollIndicator(
          state = columnState,
          modifier = Modifier.align(Alignment.CenterEnd),
        )
      }
    },
  ) { contentPadding ->
    TransformingLazyColumn(
      state = columnState,
      contentPadding = contentPadding,
    ) {
      item(key = "perm_header") {
        ListHeader(
          modifier = Modifier
            .fillMaxWidth()
            .minimumVerticalContentPadding(ListHeaderDefaults.minimumTopListContentPadding)
            .transformedHeight(this, transformationSpec),
          transformation = SurfaceTransformation(transformationSpec),
        ) {
          Text(
            text = stringResource(R.string.wear_perm_header),
            textAlign = TextAlign.Center,
          )
        }
      }

      item(key = "perm_body") {
        Text(
          text = stringResource(R.string.wear_perm_body),
          style = typography.bodySmall,
          color = cs.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier
            .fillMaxWidth()
            .transformedHeight(this, transformationSpec),
        )
      }

      item(key = "perm_allow") {
        Button(
          onClick = onAllowClick,
          modifier = Modifier
            .fillMaxWidth()
            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)
            .transformedHeight(this, transformationSpec),
          transformation = SurfaceTransformation(transformationSpec),
          label = {
            Text(
              text = stringResource(R.string.wear_perm_allow),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          },
        )
      }

      if (isManualRecheck) {
        item(key = "perm_recheck_now") {
          FilledTonalButton(
            onClick = onRecheckClick,
            modifier = Modifier
              .fillMaxWidth()
              .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)
              .transformedHeight(this, transformationSpec),
            transformation = SurfaceTransformation(transformationSpec),
            label = {
              Text(
                text = stringResource(R.string.wear_perm_recheck_now),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            },
          )
        }

        item(key = "perm_settings") {
          FilledTonalButton(
            onClick = onOpenSystemSettingsClick,
            modifier = Modifier
              .fillMaxWidth()
              .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)
              .transformedHeight(this, transformationSpec),
            transformation = SurfaceTransformation(transformationSpec),
            label = {
              Text(
                text = stringResource(R.string.wear_perm_settings),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            },
          )
        }
      }

      item(key = "perm_skip") {
        OutlinedButton(
          onClick = onSkipOrBackClick,
          modifier = Modifier
            .fillMaxWidth()
            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)
            .transformedHeight(this, transformationSpec),
          transformation = SurfaceTransformation(transformationSpec),
          label = {
            Text(
              text = stringResource(
                if (isManualRecheck) R.string.wear_perm_back else R.string.wear_perm_skip,
              ),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          },
        )
      }
    }
  }
}
