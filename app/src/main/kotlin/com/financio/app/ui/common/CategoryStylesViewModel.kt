package com.financio.app.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financio.core.model.Category
import com.financio.core.repository.CategoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Keeps [CategoryStyles] (the colors and icons users picked) in step with the database for every screen. */
@HiltViewModel
class CategoryStylesViewModel @Inject constructor(categoryRepository: CategoryRepository) : ViewModel() {
    val categories: StateFlow<List<Category>> = categoryRepository.observeCategories()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
}
