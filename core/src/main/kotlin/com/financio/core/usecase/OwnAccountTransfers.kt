package com.financio.core.usecase

import com.financio.core.model.Account
import com.financio.core.model.Transaction
import kotlin.math.abs

/** Why two transactions were paired: the bank itself named the other account, or only amount and date line up. */
enum class PairConfidence { HIGH, MEDIUM }

data class TransferPair(val outgoing: Transaction, val incoming: Transaction, val confidence: PairConfidence)

object OwnAccountTransfers {

    private val IBAN_SHAPE = Regex("^[A-Z]{2}\\d{2}[A-Z0-9]{10,30}$")

    fun normalize(raw: String?): String? = raw?.filter { it.isLetterOrDigit() }?.uppercase()?.takeIf { it.isNotBlank() }

    /** Full-IBAN identifiers of the user's own accounts (the learned import identifier, or a typed IBAN), mapped to the account id. A masked or partial IBAN is never used for matching. */
    fun ownIdentifiers(accounts: List<Account>): Map<String, Long> {
        val result = mutableMapOf<String, Long>()
        for (account in accounts) {
            listOfNotNull(normalize(account.importIdentifier), normalize(account.ibanMasked.takeIf { '*' !in it && '•' !in it }))
                .filter { IBAN_SHAPE.matches(it) }
                .forEach { result[it] = account.id }
        }
        return result
    }

    /** True when the counterparty IBAN is one of the user's own *other* accounts - the bank's own statement says "this went to my own account". */
    fun isTransferToOwnAccount(transaction: Transaction, ownIdentifiers: Map<String, Long>): Boolean {
        val other = ownIdentifiers[normalize(transaction.counterpartyIban) ?: return false] ?: return false
        return other != transaction.accountId
    }

    /** Transactions not yet marked as transfer whose counterparty IBAN is one of the user's own other accounts. */
    fun findByIban(transactions: List<Transaction>, accounts: List<Account>): List<Transaction> {
        val own = ownIdentifiers(accounts)
        if (own.isEmpty()) return emptyList()
        return transactions.filter { !it.isTransfer && isTransferToOwnAccount(it, own) }
    }

    /**
     * Pairs the "af" and "bij" sides of transfers that are already marked as such: opposite amounts,
     * different accounts, at most [maxDayGap] days apart. Closest date wins; each transaction is used once.
     * Returns the pairs and the marked transfers left without a counterpart.
     */
    fun pairMarked(transfers: List<Transaction>, maxDayGap: Int = 4): Pair<List<TransferPair>, List<Transaction>> {
        val pairs = mutableListOf<TransferPair>()
        val used = mutableSetOf<Long>()
        val credits = transfers.filter { it.amount.cents > 0 }
        for (debit in transfers.filter { it.amount.cents < 0 }.sortedBy { it.date }) {
            val partner = credits
                .filter { it.id !in used && it.accountId != debit.accountId && it.amount.cents == -debit.amount.cents }
                .filter { abs(dayDistance(it, debit)) <= maxDayGap }
                .minByOrNull { abs(dayDistance(it, debit)) } ?: continue
            used += partner.id
            used += debit.id
            pairs += TransferPair(debit, partner, PairConfidence.HIGH)
        }
        return pairs to transfers.filter { it.id !in used }
    }

    /**
     * Suggestions among transactions *not* yet marked: an outgoing and an incoming one with the same
     * amount on two different accounts within [maxDayGap] days, where each has no other possible
     * partner. [PairConfidence.HIGH] when one of them names the other's account by IBAN.
     */
    fun suggestPairs(transactions: List<Transaction>, accounts: List<Account>, maxDayGap: Int = 3): List<TransferPair> {
        val own = ownIdentifiers(accounts)
        val open = transactions.filter { !it.isTransfer && it.amount.cents != 0L }
        val debits = open.filter { it.amount.cents < 0 }
        val credits = open.filter { it.amount.cents > 0 }
        val creditsByAmount = credits.groupBy { it.amount.cents }
        val debitsByAmount = debits.groupBy { -it.amount.cents }

        fun partnersOfDebit(debit: Transaction) = creditsByAmount[-debit.amount.cents].orEmpty()
            .filter { it.accountId != debit.accountId && abs(dayDistance(it, debit)) <= maxDayGap }
        fun partnersOfCredit(credit: Transaction) = debitsByAmount[credit.amount.cents].orEmpty()
            .filter { it.accountId != credit.accountId && abs(dayDistance(it, credit)) <= maxDayGap }

        val result = mutableListOf<TransferPair>()
        for (debit in debits.sortedBy { it.date }) {
            val options = partnersOfDebit(debit)
            if (options.size != 1) continue
            val credit = options.single()
            if (partnersOfCredit(credit).size != 1) continue
            val named = own[normalize(debit.counterpartyIban)] == credit.accountId || own[normalize(credit.counterpartyIban)] == debit.accountId
            result += TransferPair(debit, credit, if (named) PairConfidence.HIGH else PairConfidence.MEDIUM)
        }
        return result
    }

    private fun dayDistance(a: Transaction, b: Transaction): Int =
        java.time.temporal.ChronoUnit.DAYS.between(b.date, a.date).toInt()
}
