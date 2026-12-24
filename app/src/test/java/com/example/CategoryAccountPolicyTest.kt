package com.example

import com.example.domain.CategoryAccountPolicy
import com.example.domain.SettingsManager
import com.example.model.AccountRole
import com.example.model.Category
import com.example.model.CategoryKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CategoryAccountPolicyTest {

  @Test
  fun testRoleForCategory() {
    val needsParent = Category(SettingsManager.CATEGORY_PARENT_NEEDS_ID, "Needs", CategoryKind.EXPENSE, null)
    val wantsParent = Category(SettingsManager.CATEGORY_PARENT_WANTS_ID, "Wants", CategoryKind.EXPENSE, null)
    val needsChild = Category("c1", "Groceries", CategoryKind.EXPENSE, SettingsManager.CATEGORY_PARENT_NEEDS_ID)
    val wantsChild = Category("c2", "Games", CategoryKind.EXPENSE, SettingsManager.CATEGORY_PARENT_WANTS_ID)
    val unknown = Category("c3", "Other", CategoryKind.EXPENSE, "some_id")

    assertEquals(AccountRole.NEEDS, CategoryAccountPolicy.roleForCategory(needsParent))
    assertEquals(AccountRole.WANTS, CategoryAccountPolicy.roleForCategory(wantsParent))
    assertEquals(AccountRole.NEEDS, CategoryAccountPolicy.roleForCategory(needsChild))
    assertEquals(AccountRole.WANTS, CategoryAccountPolicy.roleForCategory(wantsChild))
    assertNull(CategoryAccountPolicy.roleForCategory(unknown))
    assertNull(CategoryAccountPolicy.roleForCategory(null))
  }

  @Test
  fun testRoleForBucketParentId() {
    assertEquals(AccountRole.NEEDS, CategoryAccountPolicy.roleForBucketParentId(SettingsManager.CATEGORY_PARENT_NEEDS_ID))
    assertEquals(AccountRole.WANTS, CategoryAccountPolicy.roleForBucketParentId(SettingsManager.CATEGORY_PARENT_WANTS_ID))
    assertEquals(AccountRole.WANTS, CategoryAccountPolicy.roleForBucketParentId("unknown"))
    assertEquals(AccountRole.WANTS, CategoryAccountPolicy.roleForBucketParentId(null))
  }
}
