package uk.mahiro.journal.core

/* Boxes the journal knows (lib/products.ts): a product with several
   ingredients whose label is on a public record, filled in from that
   record so it needn't be copied off the box by hand. Amounts are per one
   tablet (or one mL): the label's daily amount divided by the tablets (or
   mL) it is in, the salt as the label names it. */

data class KnownPart(val substance: String, val name: String, val label: String, val amount: Double, val unit: String)

data class KnownWhat(val en: String, val zh: String, val zhHans: String)

data class KnownProduct(
    val id: String,
    val name: String,
    val what: KnownWhat,
    val aliases: List<String>,
    val country: String,
    val per: String,
    /** The label's own reference amount: 12 tablets, an adult's day. */
    val labelPer: String,
    val parts: List<KnownPart>,
    val source: NamedLink,
)

private const val PMDA = "PMDA, package insert"

val KNOWN_PRODUCTS = listOf(
    KnownProduct(
        id = "ss-bron-tablets",
        name = "エスエスブロン錠",
        what = KnownWhat(en = "SS Bron tablets, a Japanese cough medicine", zh = "白兔 Bron 止咳錠（日本 SS 製藥）", zhHans = "白兔 Bron 止咳片（日本 SS 制药）"),
        aliases = listOf("白兔bron", "白兔ブロン", "白兔", "エスエスブロン錠", "エスエスブロン", "ブロン錠", "ブロン", "bron", "ss bron", "ssbron", "bron tablets", "白兔止咳"),
        country = "JP",
        per = "tablet",
        labelPer = "12",
        parts = listOf(
            KnownPart(substance = "dihydrocodeine", name = "Dihydrocodeine", label = "ジヒドロコデインリン酸塩", amount = 30.0 / 12, unit = "mg"),
            KnownPart(substance = "n-methylephedrin", name = "N-methylephedrin", label = "dl-メチルエフェドリン塩酸塩", amount = 50.0 / 12, unit = "mg"),
            KnownPart(substance = "chlorphenamine", name = "Chlorphenamine", label = "クロルフェニラミンマレイン酸塩", amount = 8.0 / 12, unit = "mg"),
            KnownPart(substance = "caffeine", name = "Caffeine", label = "無水カフェイン", amount = 90.0 / 12, unit = "mg"),
        ),
        source = NamedLink(name = PMDA, url = "https://www.pmda.go.jp/PmdaSearch/otcDetail/170039_J0601012135_08_01"),
    ),
    KnownProduct(
        id = "shin-bron-liquid-ace",
        name = "新ブロン液エース",
        what = KnownWhat(en = "Shin Bron Liquid Ace, a Japanese cough syrup", zh = "白兔新 Bron 止咳糖漿（日本 SS 製藥）", zhHans = "白兔新 Bron 止咳糖浆（日本 SS 制药）"),
        aliases = listOf("新ブロン液エース", "ブロン液", "新ブロン液", "ブロン", "bron", "bron liquid", "shin bron", "白兔bron", "白兔ブロン", "白兔", "白兔糖浆", "白兔糖漿", "白兔口服液", "白兔止咳"),
        country = "JP",
        per = "mL",
        labelPer = "60",
        parts = listOf(
            KnownPart(substance = "dihydrocodeine", name = "Dihydrocodeine", label = "ジヒドロコデインリン酸塩", amount = 30.0 / 60, unit = "mg"),
            KnownPart(substance = "guaifenesin", name = "Guaifenesin", label = "グアイフェネシン", amount = 170.0 / 60, unit = "mg"),
            KnownPart(substance = "chlorphenamine", name = "Chlorphenamine", label = "クロルフェニラミンマレイン酸塩", amount = 12.0 / 60, unit = "mg"),
            KnownPart(substance = "caffeine", name = "Caffeine", label = "無水カフェイン", amount = 62.0 / 60, unit = "mg"),
        ),
        source = NamedLink(name = PMDA, url = "https://www.pmda.go.jp/PmdaSearch/otcDetail/170039_J0601012517_12_01"),
    ),
)

fun knownProduct(id: String) = KNOWN_PRODUCTS.firstOrNull { it.id == id }

private val KANA_HAN = Regex("[぀-鿿]")

/** The known products a search finds, best first: a name said in full
 *  before one begun, and at least two letters typed (one kanji). */
fun searchKnownProducts(query: String): List<KnownProduct> {
    val q = squash(query)
    if (q.isEmpty() || (q.length < 2 && !KANA_HAN.containsMatchIn(q))) return emptyList()
    val scored = ArrayList<Pair<KnownProduct, Int>>()
    for (p in KNOWN_PRODUCTS) {
        var score = 0
        for (a in listOf(p.name) + p.aliases) {
            val s = squash(a)
            score = maxOf(score, when {
                s == q -> 3
                s.startsWith(q) -> 2
                q.length >= 2 && s.contains(q) -> 1
                else -> 0
            })
        }
        if (score > 0) scored += p to score
    }
    // Equal matches keep the list's order: the tablets first.
    return scored.sortedByDescending { it.second }.map { it.first }
}

/** What a known product is, in the reader's language. */
fun knownWhat(p: KnownProduct) = when (Words.lang) {
    Lang.En -> p.what.en
    Lang.Hans -> p.what.zhHans
    Lang.Hant -> p.what.zh
}
