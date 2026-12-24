package com.example.ui.favorites

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.FavoritesManager
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.Category
import com.example.model.FavoriteEntry
import com.example.model.TransactionType
import com.example.ui.theme.CadenceTheme
import com.example.util.CurrencyFormatter

@Composable
fun SettingsFavoritesSection(
  favorites: List<FavoriteEntry>,
  accounts: List<Account>,
  categories: List<Category>,
  onAdd: () -> Unit,
  onEdit: (FavoriteEntry) -> Unit,
  onMoveUp: (FavoriteEntry) -> Unit,
  onMoveDown: (FavoriteEntry) -> Unit,
  onDelete: (FavoriteEntry) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val accountsById = remember(accounts) { accounts.associateBy { it.id } }
  val categoriesById = remember(categories) { categories.associateBy { it.id } }

  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(R.string.settings_favorites_hint),
        style = MaterialTheme.typography.bodySmall,
        color = tokens.textTertiary,
        modifier = Modifier.weight(1f),
      )
      TextButton(
        onClick = onAdd,
        enabled = accounts.isNotEmpty(),
        modifier = Modifier.testTag("settings_add_favorite_button"),
      ) {
        Icon(Icons.Outlined.Add, contentDescription = null, tint = cs.primary, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(
          text = stringResource(R.string.settings_add_favorite),
          color = cs.primary,
          maxLines = 1,
          softWrap = false,
        )
      }
    }

    if (favorites.isEmpty()) {
      Surface(
        shape = tokens.smallShape,
        color = cs.surfaceContainer,
        border = tokens.chipBorder(selected = false),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = stringResource(R.string.settings_favorites_empty),
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textSecondary,
          modifier = Modifier.padding(14.dp),
        )
      }
    } else {
      val bothAccountsPresent = com.example.ui.theme.hasCoPresentAccountRoles(
        favorites.mapNotNull { accountsById[it.accountId]?.role },
      )
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        favorites.forEachIndexed { index, fav ->
          val account = accountsById[fav.accountId]
          val subtitle = FavoritesManager.subtitleForFavorite(fav, accountsById, categoriesById)
          SettingsFavoriteRow(
            favorite = fav,
            account = account,
            bothAccountsPresent = bothAccountsPresent,
            subtitle = subtitle,
            canMoveUp = index > 0,
            canMoveDown = index < favorites.lastIndex,
            onMoveUp = { onMoveUp(fav) },
            onMoveDown = { onMoveDown(fav) },
            onEdit = { onEdit(fav) },
            onDelete = { onDelete(fav) },
          )
        }
      }
    }
  }
}

@Composable
private fun SettingsFavoriteRow(
  favorite: FavoriteEntry,
  account: Account?,
  bothAccountsPresent: Boolean,
  subtitle: String,
  canMoveUp: Boolean,
  canMoveDown: Boolean,
  onMoveUp: () -> Unit,
  onMoveDown: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val accentColors = if (account?.role == AccountRole.OTHER) {
    com.example.ui.theme.AccountAccentColors(tokens.otherFg, tokens.otherBg, tokens.otherFg)
  } else {
    com.example.ui.theme.resolveAccountRoleColors(
      role = account?.role,
      bothAccountsPresent = bothAccountsPresent,
      isDark = tokens.isDark,
      neutralForeground = tokens.textSecondary,
      neutralBackground = cs.surfaceContainerHigh,
    )
  }
  val badgeBg = accentColors.background
  val badgeFg = accentColors.foreground
  val amountText = when (favorite.type) {
    TransactionType.INCOME -> "+${CurrencyFormatter.formatCad(favorite.amountCents)}"
    else -> CurrencyFormatter.formatCad(favorite.amountCents)
  }

  Surface(
    shape = tokens.smallShape,
    color = cs.surfaceContainer,
    border = tokens.chipBorder(selected = false),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("settings_favorite_row_${favorite.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 2.dp),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(
          modifier = Modifier
            .size(32.dp)
            .clip(tokens.smallShape)
            .background(cs.primaryContainer.copy(alpha = 0.7f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Outlined.Star,
            contentDescription = null,
            tint = cs.primary,
            modifier = Modifier.size(16.dp),
          )
        }

        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = favorite.label,
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
              color = cs.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            if (account != null) {
              Surface(
                shape = RoundedCornerShape(6.dp),
                color = badgeBg,
              ) {
                Text(
                  text = account.name,
                  style = MaterialTheme.typography.labelSmall.copy(
                    color = badgeFg,
                    fontWeight = FontWeight.SemiBold,
                  ),
                  maxLines = 1,
                  softWrap = false,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                )
              }
            }
          }
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Text(
          text = amountText,
          style = tokens.moneyBodyStyle.copy(
            color = if (favorite.type == TransactionType.INCOME) tokens.statusGreen else cs.onSurface,
            fontWeight = FontWeight.SemiBold,
          ),
          maxLines = 1,
          softWrap = false,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onMoveUp,
          enabled = canMoveUp,
          modifier = Modifier.testTag("settings_favorite_up_${favorite.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.KeyboardArrowUp,
            contentDescription = stringResource(R.string.cd_move_favorite_up),
            tint = if (canMoveUp) tokens.textSecondary else tokens.textTertiary.copy(alpha = 0.35f),
            modifier = Modifier.size(20.dp),
          )
        }
        IconButton(
          onClick = onMoveDown,
          enabled = canMoveDown,
          modifier = Modifier.testTag("settings_favorite_down_${favorite.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.KeyboardArrowDown,
            contentDescription = stringResource(R.string.cd_move_favorite_down),
            tint = if (canMoveDown) tokens.textSecondary else tokens.textTertiary.copy(alpha = 0.35f),
            modifier = Modifier.size(20.dp),
          )
        }
        IconButton(
          onClick = onEdit,
          modifier = Modifier.testTag("settings_favorite_edit_${favorite.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Edit,
            contentDescription = stringResource(R.string.cd_edit_item),
            tint = tokens.textSecondary,
            modifier = Modifier.size(18.dp),
          )
        }
        IconButton(
          onClick = onDelete,
          modifier = Modifier.testTag("settings_favorite_delete_${favorite.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.DeleteOutline,
            contentDescription = stringResource(R.string.cd_delete_item),
            tint = tokens.statusRed,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}

@Composable
fun DeleteFavoriteDialog(
  favorite: FavoriteEntry,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = cs.surface,
    title = { Text(stringResource(R.string.settings_delete_favorite_title)) },
    text = {
      Text(
        text = stringResource(R.string.settings_delete_favorite_body, favorite.label),
        style = MaterialTheme.typography.bodyMedium,
        color = tokens.textSecondary,
      )
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        colors = ButtonDefaults.buttonColors(
          containerColor = tokens.statusRed,
          contentColor = cs.onError,
        ),
        shape = tokens.buttonShape,
        modifier = Modifier.testTag("confirm_delete_favorite"),
      ) {
        Text(stringResource(R.string.edit_delete_confirm))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.dialog_cancel), color = tokens.textSecondary)
      }
    },
  )
}
