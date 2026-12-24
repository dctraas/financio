package com.financio.core.usecase

import com.financio.core.model.Account
import com.financio.core.model.AccountGroup
import com.financio.core.model.Transaction

/** "Rekeninggroep als filter": limits a list of transactions to the accounts of one group (Privé, Gezamenlijk, Zakelijk). */
object AccountGroupFilter {

    fun apply(transactions: List<Transaction>, accounts: List<Account>, group: AccountGroup?): List<Transaction> {
        if (group == null) return transactions
        val ids = accounts.filter { it.group == group }.map { it.id }.toSet()
        return transactions.filter { it.accountId in ids }
    }

    /** The groups that actually have a visible account - the filter is only worth showing when there are at least two. */
    fun groupsInUse(accounts: List<Account>): List<AccountGroup> {
        val used = accounts.filter { !it.hidden }.map { it.group }.toSet()
        return AccountGroup.entries.filter { it in used }
    }
}
