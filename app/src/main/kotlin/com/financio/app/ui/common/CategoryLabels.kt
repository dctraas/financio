package com.financio.app.ui.common

import com.financio.core.model.Category
import com.financio.core.usecase.CategoryTree

/** Pickers list top-level categories A-Z, each directly followed by its subcategories. */
fun List<Category>.pickerOrder(): List<Category> = CategoryTree.ordered(this).map { it.first }

/** "Boodschappen › Drogisterij" for a subcategory, the plain name otherwise. [all] is the list the picker shows. */
fun Category.label(all: List<Category>): String = CategoryTree.path(this, all)
