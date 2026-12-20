package com.financio.core.categorize

/**
 * Maakt van een ruwe bank-tegenpartij een leesbare naam - volledig lokaal, met vaste regels:
 * een bekende winkel krijgt zijn nette naam ([KnownMerchants]); anders worden betaalprefixen
 * ("CCV*"), filiaalnummers en alles erna, landcodes, rechtsvormen en een losse HOOFDLETTER-plaatsnaam
 * weggehaald. Een naam die er na het schoonmaken te kaal uitziet (korter dan 2 tekens) blijft zoals hij was.
 */
object CounterpartyCleaner {
    private val paymentPrefix = Regex("^(ccv\\*|sumup\\s*\\*|sq\\s*\\*|bck\\*|zettle_?\\*|paypal\\s*\\*|mollie\\*|adyen\\*|ideal\\s*\\*)\\s*", RegexOption.IGNORE_CASE)
    private val countryCodes = setOf("NLD", "NL", "DEU", "DE", "BEL", "BE", "GBR", "GB", "USA", "US", "IRL", "IE", "LUX", "LU", "FRA", "FR", "ESP", "ES")
    private val legalSuffixes = Regex("\\s+(b\\.?v\\.?|n\\.?v\\.?|v\\.?o\\.?f\\.?|s\\.a\\.r\\.l\\.?(\\s+et\\s+cie)?(\\s+s\\.c\\.a\\.?)?|ltd\\.?|gmbh|inc\\.?)$", RegexOption.IGNORE_CASE)

    /** Alleen een bekende naam of een weggehaald betaalprefix telt als "duidelijk een verbetering" - zie [isConfidentRename]. */
    fun clean(rawName: String): String {
        val trimmed = rawName.trim()
        KnownMerchants.match(trimmed)?.let { return it.displayName }

        var tokens = trimmed.replace(paymentPrefix, "").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val digitIndex = tokens.indexOfFirst { token -> token.any { it.isDigit() } }
        if (digitIndex > 0) tokens = tokens.subList(0, digitIndex)

        var text = tokens.joinToString(" ")
        text = text.replace(legalSuffixes, "")
        tokens = text.split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
        while (tokens.size > 1 && tokens.last().uppercase() in countryCodes && tokens.last() == tokens.last().uppercase()) {
            tokens = tokens.dropLast(1)
        }
        val hasMixedCase = tokens.any { token -> token.any { it.isLowerCase() } } && tokens.any { token -> token.any { it.isUpperCase() } }
        if (hasMixedCase) {
            while (tokens.size > 1 && tokens.last().length >= 4 && tokens.last() == tokens.last().uppercase() && tokens.last().all { it.isLetter() }) {
                tokens = tokens.dropLast(1)
            }
        }
        var result = tokens.joinToString(" ").trim()
        if (result.isNotEmpty() && (result == result.uppercase() || result == result.lowercase())) {
            result = result.split(" ").joinToString(" ") { word -> word.lowercase().replaceFirstChar { it.uppercase() } }
        }
        return if (result.length >= 2) result else trimmed
    }

    /** Of de schone naam een overtuigende hernoeming is (bekende winkel of weggehaald betaalprefix), niet alleen een kleine opmaakwijziging. */
    fun isConfidentRename(rawName: String): Boolean {
        val trimmed = rawName.trim()
        return clean(trimmed) != trimmed && (KnownMerchants.match(trimmed) != null || paymentPrefix.containsMatchIn(trimmed))
    }
}
