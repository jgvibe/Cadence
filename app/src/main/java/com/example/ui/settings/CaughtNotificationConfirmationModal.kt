package com.example.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.Account
import com.example.model.Category
import com.example.model.CaughtNotification
import com.example.ui.theme.CadenceTheme
import java.util.Locale

@Composable
fun CaughtNotificationConfirmationModal(
  caught: CaughtNotification,
  accounts: List<Account>,
  categories: List<Category>,
  onConfirm: (accountId: String, categoryId: String?) -> Unit,
  onOpenInKeypad: (() -> Unit)? = null,
  onDismiss: () -> Unit,
) {
  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme
  var selectedAccountId by remember(caught.id, accounts) {
    mutableStateOf(caught.defaultAccountId ?: accounts.firstOrNull()?.id ?: "")
  }
  val selectedCategoryId by remember(caught.id) { mutableStateOf(caught.defaultCategoryId) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = tokens.cardColor,
    titleContentColor = tokens.textPrimary,
    textContentColor = tokens.textSecondary,
    title = {
      Text(
        text = "Confirm Watchtower Alert",
        fontWeight = FontWeight.Bold,
        color = tokens.textPrimary,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = caught.appLabel.ifBlank { caught.packageName },
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
          color = colorScheme.primary,
        )
        if (caught.rawTitle.isNotBlank()) {
          Text(
            text = caught.rawTitle,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = tokens.textPrimary,
          )
        }
        if (caught.rawBody.isNotBlank()) {
          Text(
            text = caught.rawBody,
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textSecondary,
          )
        }
        if (caught.parsedAmount != null && caught.parsedAmount > 0.0) {
          Text(
            text = String.format(Locale.US, "Detected amount: $%.2f", caught.parsedAmount),
            style = tokens.moneyBodyStyle,
            color = tokens.statusGreen,
          )
        }

        if (accounts.isNotEmpty()) {
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = "Account",
            style = MaterialTheme.typography.labelMedium,
            color = tokens.textSecondary,
          )
          var accountExpanded by remember { mutableStateOf(false) }
          val selectedAccountName = accounts.firstOrNull { it.id == selectedAccountId }?.name ?: "Select account"
          Box {
            OutlinedButton(
              onClick = { accountExpanded = true },
              shape = tokens.chipShape,
              border = tokens.chipBorder(selected = false),
            ) {
              Text(selectedAccountName, color = tokens.textPrimary)
            }
            DropdownMenu(
              expanded = accountExpanded,
              onDismissRequest = { accountExpanded = false },
            ) {
              accounts.forEach { acc ->
                DropdownMenuItem(
                  text = { Text(acc.name, color = tokens.textPrimary) },
                  onClick = {
                    selectedAccountId = acc.id
                    accountExpanded = false
                  },
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      val hasPositiveAmount = (caught.parsedAmount ?: 0.0) > 0.0
      Button(
        onClick = {
          if (!hasPositiveAmount && onOpenInKeypad != null) {
            onOpenInKeypad()
          } else {
            onConfirm(selectedAccountId, selectedCategoryId)
          }
        },
        shape = tokens.buttonShape,
        colors = ButtonDefaults.buttonColors(
          containerColor = colorScheme.primary,
          contentColor = colorScheme.onPrimary,
        ),
      ) {
        Text(
          text = if (hasPositiveAmount) "Confirm & Log" else "Open Keypad",
          fontWeight = FontWeight.Bold,
        )
      }
    },
    dismissButton = {
      Row(
        modifier = Modifier.fillMaxWidth(0.65f),
        horizontalArrangement = Arrangement.End,
      ) {
        if (onOpenInKeypad != null && (caught.parsedAmount ?: 0.0) > 0.0) {
          TextButton(onClick = onOpenInKeypad) {
            Text("Keypad", color = colorScheme.primary, fontWeight = FontWeight.SemiBold)
          }
        }
        TextButton(onClick = onDismiss) {
          Text("Dismiss", color = tokens.textSecondary)
        }
      }
    },
  )
}
