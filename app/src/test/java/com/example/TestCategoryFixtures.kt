package com.example

import com.example.model.Category
import com.example.model.CategoryKind

object TestCategoryFixtures {
  fun defaults(): List<Category> = listOf(
    Category(id = "cat_needs", name = "Needs", kind = CategoryKind.EXPENSE, parentId = null),
    Category(id = "cat_needs_bills", name = "Bills", kind = CategoryKind.EXPENSE, parentId = "cat_needs"),
    Category(id = "cat_needs_car", name = "Car", kind = CategoryKind.EXPENSE, parentId = "cat_needs"),
    Category(id = "cat_needs_food", name = "Food", kind = CategoryKind.EXPENSE, parentId = "cat_needs"),
    Category(id = "cat_needs_groceries", name = "Groceries", kind = CategoryKind.EXPENSE, parentId = "cat_needs"),
    Category(id = "cat_needs_house", name = "House", kind = CategoryKind.EXPENSE, parentId = "cat_needs"),
    Category(id = "cat_needs_other", name = "Other", kind = CategoryKind.EXPENSE, parentId = "cat_needs"),
    Category(id = "cat_wants", name = "Wants", kind = CategoryKind.EXPENSE, parentId = null),
    Category(id = "cat_wants_online_shopping", name = "Online Shopping", kind = CategoryKind.EXPENSE, parentId = "cat_wants"),
    Category(id = "cat_income", name = "Income", kind = CategoryKind.INCOME, parentId = null),
    Category(id = "cat_income_benefits", name = "Benefits", kind = CategoryKind.INCOME, parentId = "cat_income"),
    Category(id = "cat_income_misc", name = "Misc", kind = CategoryKind.INCOME, parentId = "cat_income"),
    Category(id = "cat_income_paypal", name = "PayPal", kind = CategoryKind.INCOME, parentId = "cat_income"),
  )
}
