package com.financio.core.categorize

/**
 * Een korte, ingebouwde lijst met veelvoorkomende Nederlandse winkels, abonnementen en
 * bedrijven: een nette weergavenaam plus de categorie waar ze vrijwel altijd onder vallen.
 * Puur lokaal - geen netwerk, geen model. [categoryName] is een gangbare categorienaam; de app
 * zoekt zelf de bijpassende categorie van de gebruiker erbij (zie [CategorySuggester.rank]).
 *
 * Een sleutelwoord telt alleen als het als losse woorden in de naam voorkomt, niet als losse letters
 * midden in een ander woord - dat geeft te makkelijk een vals alarm.
 */
object KnownMerchants {
    data class Entry(val keywords: List<String>, val displayName: String, val categoryName: String)

    private val entries = listOf(
        // Boodschappen
        Entry(listOf("albert heijn", "ah to go"), "Albert Heijn", "Boodschappen"),
        Entry(listOf("jumbo"), "Jumbo", "Boodschappen"),
        Entry(listOf("lidl"), "Lidl", "Boodschappen"),
        Entry(listOf("aldi"), "Aldi", "Boodschappen"),
        Entry(listOf("plus supermarkt", "plus retail"), "Plus", "Boodschappen"),
        Entry(listOf("dirk van den broek", "dirk vdbroek"), "Dirk", "Boodschappen"),
        Entry(listOf("coop supermarkt"), "Coop", "Boodschappen"),
        Entry(listOf("picnic"), "Picnic", "Boodschappen"),
        Entry(listOf("ekoplaza"), "Ekoplaza", "Boodschappen"),
        Entry(listOf("spar express", "spar city"), "Spar", "Boodschappen"),
        Entry(listOf("vomar"), "Vomar", "Boodschappen"),
        Entry(listOf("hoogvliet"), "Hoogvliet", "Boodschappen"),
        // Uit eten
        Entry(listOf("thuisbezorgd", "just eat"), "Thuisbezorgd", "Uit eten"),
        Entry(listOf("uber eats"), "Uber Eats", "Uit eten"),
        Entry(listOf("deliveroo"), "Deliveroo", "Uit eten"),
        Entry(listOf("mcdonald"), "McDonald's", "Uit eten"),
        Entry(listOf("burger king"), "Burger King", "Uit eten"),
        Entry(listOf("kfc"), "KFC", "Uit eten"),
        Entry(listOf("starbucks"), "Starbucks", "Uit eten"),
        Entry(listOf("subway"), "Subway", "Uit eten"),
        Entry(listOf("dominos", "domino"), "Domino's", "Uit eten"),
        // Vervoer
        Entry(listOf("ns reizigers", "ns groep", "nsgroep"), "NS", "Vervoer"),
        Entry(listOf("ov chipkaart", "ov-chipkaart", "translink"), "OV-chipkaart", "Vervoer"),
        Entry(listOf("shell"), "Shell", "Vervoer"),
        Entry(listOf("bp tankstation", "bp "), "BP", "Vervoer"),
        Entry(listOf("esso"), "Esso", "Vervoer"),
        Entry(listOf("tinq"), "Tinq", "Vervoer"),
        Entry(listOf("total energies", "totalenergies"), "TotalEnergies", "Vervoer"),
        Entry(listOf("q-park", "qpark"), "Q-Park", "Vervoer"),
        Entry(listOf("parkmobile"), "Parkmobile", "Vervoer"),
        Entry(listOf("uber"), "Uber", "Vervoer"),
        Entry(listOf("flixbus"), "FlixBus", "Vervoer"),
        Entry(listOf("anwb"), "ANWB", "Vervoer"),
        // Abonnementen
        Entry(listOf("spotify"), "Spotify", "Abonnementen"),
        Entry(listOf("netflix"), "Netflix", "Abonnementen"),
        Entry(listOf("hbomax", "hbo max"), "HBO Max", "Abonnementen"),
        Entry(listOf("disney plus", "disneyplus"), "Disney+", "Abonnementen"),
        Entry(listOf("videoland"), "Videoland", "Abonnementen"),
        Entry(listOf("youtube"), "YouTube", "Abonnementen"),
        Entry(listOf("apple.com/bill", "itunes", "apple services"), "Apple", "Abonnementen"),
        Entry(listOf("google storage", "google one", "google play"), "Google", "Abonnementen"),
        Entry(listOf("amazon prime"), "Amazon Prime", "Abonnementen"),
        Entry(listOf("microsoft", "msft"), "Microsoft", "Abonnementen"),
        Entry(listOf("openai", "chatgpt"), "OpenAI", "Abonnementen"),
        Entry(listOf("kpn"), "KPN", "Abonnementen"),
        Entry(listOf("odido", "t-mobile"), "Odido", "Abonnementen"),
        Entry(listOf("vodafone"), "Vodafone", "Abonnementen"),
        Entry(listOf("ziggo"), "Ziggo", "Abonnementen"),
        Entry(listOf("basic-fit", "basic fit"), "Basic-Fit", "Abonnementen"),
        // Kleding & verzorging
        Entry(listOf("zara"), "Zara", "Kleding & verzorging"),
        Entry(listOf("h&m", "hennes"), "H&M", "Kleding & verzorging"),
        Entry(listOf("primark"), "Primark", "Kleding & verzorging"),
        Entry(listOf("zalando"), "Zalando", "Kleding & verzorging"),
        Entry(listOf("kruidvat"), "Kruidvat", "Kleding & verzorging"),
        Entry(listOf("etos"), "Etos", "Kleding & verzorging"),
        Entry(listOf("action"), "Action", "Overig"),
        // Wonen & vaste lasten
        Entry(listOf("vattenfall"), "Vattenfall", "Wonen & vaste lasten"),
        Entry(listOf("eneco"), "Eneco", "Wonen & vaste lasten"),
        Entry(listOf("essent"), "Essent", "Wonen & vaste lasten"),
        Entry(listOf("greenchoice"), "Greenchoice", "Wonen & vaste lasten"),
        Entry(listOf("ikea"), "IKEA", "Wonen & vaste lasten"),
        Entry(listOf("gamma"), "Gamma", "Wonen & vaste lasten"),
        Entry(listOf("praxis"), "Praxis", "Wonen & vaste lasten"),
        Entry(listOf("hornbach"), "Hornbach", "Wonen & vaste lasten"),
        Entry(listOf("waterbedrijf", "vitens", "pwn "), "Waterbedrijf", "Wonen & vaste lasten"),
        Entry(listOf("belastingdienst"), "Belastingdienst", "Wonen & vaste lasten"),
        // Gezondheid
        Entry(listOf("zorgverzekering", "zilveren kruis", "cz groep", "menzis", "vgz"), "Zorgverzekering", "Gezondheid"),
        Entry(listOf("apotheek"), "Apotheek", "Gezondheid"),
        // Online winkelen / vrije tijd
        Entry(listOf("bol.com", "bolcom"), "Bol.com", "Overig"),
        Entry(listOf("coolblue"), "Coolblue", "Overig"),
        Entry(listOf("amazon"), "Amazon", "Overig"),
        Entry(listOf("mediamarkt"), "MediaMarkt", "Overig"),
        Entry(listOf("pathe"), "Pathé", "Vrije tijd"),
        Entry(listOf("steam"), "Steam", "Vrije tijd"),
        Entry(listOf("playstation"), "PlayStation", "Vrije tijd"),
        // Vakantie
        Entry(listOf("booking.com", "bookingcom"), "Booking.com", "Vakantie"),
        Entry(listOf("airbnb"), "Airbnb", "Vakantie"),
        Entry(listOf("transavia"), "Transavia", "Vakantie"),
        Entry(listOf("klm"), "KLM", "Vakantie"),
        Entry(listOf("ryanair"), "Ryanair", "Vakantie"),
    )

    private val indexed = entries.map { entry -> entry to entry.keywords.map(::tokens).filter { it.isNotEmpty() } }

    /** De bekende winkel waar [rawName] bij hoort, of null. Een sleutelwoord moet als aaneengesloten woorden in de naam staan ("uber" matcht dus niet "Huber"); de langste match wint, zodat "uber eats" niet als "uber" telt. */
    fun match(rawName: String): Entry? {
        val nameTokens = tokens(rawName)
        if (nameTokens.isEmpty()) return null
        return indexed
            .mapNotNull { (entry, keys) ->
                val best = keys.filter { key -> containsRun(nameTokens, key) }.maxOfOrNull { key -> key.sumOf { it.length } }
                best?.let { entry to it }
            }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun containsRun(haystack: List<String>, needle: List<String>): Boolean {
        if (needle.size > haystack.size) return false
        return (0..haystack.size - needle.size).any { start -> needle.indices.all { haystack[start + it] == needle[it] } }
    }

    private fun tokens(value: String): List<String> = value.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
}
