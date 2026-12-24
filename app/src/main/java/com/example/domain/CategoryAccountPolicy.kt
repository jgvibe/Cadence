package com.example.domain

import com.example.model.AccountRole
import com.example.model.Category

/**
 * Sole legacy bridge between category parent ID and AccountRole.
 *
 * Isolated here so cross-account spending (such as Needs categories on Tangerine)
 * can be cleanly decoupled in a future pass. Must preserve exact legacy mapping and fallbacks.
 */
object CategoryAccountPolicy {

  fun roleForCategory(category: Category?): AccountRole? {
    return when {
      category?.id == SettingsManager.CATEGORY_PARENT_NEEDS_ID ||
        category?.parentId == SettingsManager.CATEGORY_PARENT_NEEDS_ID -> AccountRole.NEEDS
      category?.id == SettingsManager.CATEGORY_PARENT_WANTS_ID ||
        category?.parentId == SettingsManager.CATEGORY_PARENT_WANTS_ID -> AccountRole.WANTS
      else -> null
    }
  }

  fun roleForBucketParentId(bucketParentId: String?): AccountRole {
    return if (bucketParentId == SettingsManager.CATEGORY_PARENT_NEEDS_ID) {
      AccountRole.NEEDS
    } else {
      AccountRole.WANTS
    }
  }
}
