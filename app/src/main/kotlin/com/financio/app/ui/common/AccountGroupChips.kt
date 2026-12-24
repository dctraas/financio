package com.financio.app.ui.common

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financio.app.data.local.AppPreferences
import com.financio.core.model.AccountGroup
import com.financio.core.repository.AccountRepository
import com.financio.core.usecase.AccountGroupFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class AccountGroupChipsState(val groups: List<AccountGroup> = emptyList(), val selected: AccountGroup? = null)

@HiltViewModel
class AccountGroupChipsViewModel @Inject constructor(
    accountRepository: AccountRepository,
    private val appPreferences: AppPreferences,
) : ViewModel() {
    val state: StateFlow<AccountGroupChipsState> = combine(accountRepository.observeAccounts(), appPreferences.accountGroupFilter) { accounts, selected ->
        val groups = AccountGroupFilter.groupsInUse(accounts)
        // A filter on a group that no longer has an account would show an empty app - treat it as "alles".
        AccountGroupChipsState(groups, selected?.takeIf { it in groups })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountGroupChipsState())

    fun select(group: AccountGroup?) = appPreferences.setAccountGroupFilter(group)
}

/** "Alles / Privé / Gezamenlijk / Zakelijk" - only shown once at least two groups are in use. The choice is shared by Vandaag and Transacties. */
@Composable
fun AccountGroupChips(modifier: Modifier = Modifier, viewModel: AccountGroupChipsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    if (state.groups.size < 2) return
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(selected = state.selected == null, onClick = { viewModel.select(null) }, label = { Text("Alles") })
        state.groups.forEach { group ->
            FilterChip(selected = state.selected == group, onClick = { viewModel.select(group) }, label = { Text(group.label) })
        }
    }
}
