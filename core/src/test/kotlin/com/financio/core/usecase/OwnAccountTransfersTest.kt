package com.financio.core.usecase

import com.financio.core.model.Account
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class OwnAccountTransfersTest {
    private val betaal = Account(1, "Betaalrekening", "NL91 ING* **** 0001", importIdentifier = "NL91INGB0001234567")
    private val spaar = Account(2, "Spaarrekening", "", importIdentifier = "NL12INGB0007654321")
    private val accounts = listOf(betaal, spaar)

    @Test
    fun `iban of another own account is recognized, formatting ignored`() {
        val toSavings = tx(1, accountId = 1, cents = -50000, iban = "NL12 INGB 0007 6543 21")
        assertEquals(listOf(1L), OwnAccountTransfers.findByIban(listOf(toSavings), accounts).map { it.id })
    }

    @Test
    fun `own iban on the same account and foreign ibans are not transfers`() {
        val same = tx(1, accountId = 1, cents = -100, iban = "NL91INGB0001234567")
        val foreign = tx(2, accountId = 1, cents = -100, iban = "NL00RABO0000000001")
        val none = tx(3, accountId = 1, cents = -100, iban = null)
        assertTrue(OwnAccountTransfers.findByIban(listOf(same, foreign, none), accounts).isEmpty())
    }

    @Test
    fun `masked iban is never used as identifier`() {
        val ids = OwnAccountTransfers.ownIdentifiers(listOf(Account(1, "A", "NL91 ING* **** 0001")))
        assertTrue(ids.isEmpty())
    }

    @Test
    fun `already marked transactions are skipped`() {
        val t = tx(1, accountId = 1, cents = -100, iban = "NL12INGB0007654321", isTransfer = true)
        assertTrue(OwnAccountTransfers.findByIban(listOf(t), accounts).isEmpty())
    }

    private val d = LocalDate.of(2026, 12, 10)

    @Test
    fun `marked transfers are paired by amount, accounts and date`() {
        val out = tx(1, accountId = 1, date = d, cents = -50000, isTransfer = true)
        val inn = tx(2, accountId = 2, date = d.plusDays(1), cents = 50000, isTransfer = true)
        val lonely = tx(3, accountId = 1, date = d, cents = -1234, isTransfer = true)
        val (pairs, unpaired) = OwnAccountTransfers.pairMarked(listOf(out, inn, lonely))
        assertEquals(1, pairs.size)
        assertEquals(1L, pairs.single().outgoing.id)
        assertEquals(2L, pairs.single().incoming.id)
        assertEquals(listOf(3L), unpaired.map { it.id })
    }

    @Test
    fun `pairing never links two transactions of the same account or too far apart`() {
        val out = tx(1, accountId = 1, date = d, cents = -500, isTransfer = true)
        val sameAccount = tx(2, accountId = 1, date = d, cents = 500, isTransfer = true)
        val tooLate = tx(3, accountId = 2, date = d.plusDays(9), cents = 500, isTransfer = true)
        val (pairs, unpaired) = OwnAccountTransfers.pairMarked(listOf(out, sameAccount, tooLate))
        assertTrue(pairs.isEmpty())
        assertEquals(3, unpaired.size)
    }

    @Test
    fun `suggestion needs a unique partner`() {
        val out = tx(1, accountId = 1, date = d, cents = -7000)
        val inn = tx(2, accountId = 2, date = d, cents = 7000)
        val suggestions = OwnAccountTransfers.suggestPairs(listOf(out, inn), accounts)
        assertEquals(1, suggestions.size)
        assertEquals(PairConfidence.MEDIUM, suggestions.single().confidence)

        val rival = tx(3, accountId = 2, date = d.plusDays(1), cents = 7000)
        assertTrue(OwnAccountTransfers.suggestPairs(listOf(out, inn, rival), accounts).isEmpty(), "ambiguous: two possible partners")
    }

    @Test
    fun `suggestion is high confidence when the bank names the other account`() {
        val out = tx(1, accountId = 1, date = d, cents = -7000, iban = "NL12INGB0007654321")
        val inn = tx(2, accountId = 2, date = d, cents = 7000)
        assertEquals(PairConfidence.HIGH, OwnAccountTransfers.suggestPairs(listOf(out, inn), accounts).single().confidence)
    }

    @Test
    fun `already marked transactions are not suggested again`() {
        val out = tx(1, accountId = 1, date = d, cents = -7000, isTransfer = true)
        val inn = tx(2, accountId = 2, date = d, cents = 7000)
        assertTrue(OwnAccountTransfers.suggestPairs(listOf(out, inn), accounts).isEmpty())
    }
}
