package com.financio.core.usecase

import com.financio.core.model.Account
import com.financio.core.model.AccountGroup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AccountGroupFilterTest {
    private val prive = Account(id = 1, name = "Privé", ibanMasked = "a", group = AccountGroup.PRIVE)
    private val samen = Account(id = 2, name = "Samen", ibanMasked = "b", group = AccountGroup.GEZAMENLIJK)
    private val oud = Account(id = 3, name = "Oud", ibanMasked = "c", group = AccountGroup.ZAKELIJK, hidden = true)
    private val transactions = listOf(tx(1, accountId = 1, cents = -100), tx(2, accountId = 2, cents = -200), tx(3, accountId = 3, cents = -300))

    @Test
    fun `no group keeps everything`() {
        assertEquals(3, AccountGroupFilter.apply(transactions, listOf(prive, samen, oud), null).size)
    }

    @Test
    fun `a group keeps only its accounts`() {
        assertEquals(listOf(2L), AccountGroupFilter.apply(transactions, listOf(prive, samen, oud), AccountGroup.GEZAMENLIJK).map { it.id })
    }

    @Test
    fun `groups in use ignore hidden accounts`() {
        assertEquals(listOf(AccountGroup.PRIVE, AccountGroup.GEZAMENLIJK), AccountGroupFilter.groupsInUse(listOf(prive, samen, oud)))
    }
}
