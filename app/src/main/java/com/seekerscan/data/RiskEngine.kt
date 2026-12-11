package com.seekerscan.data

/**
 * Pure, testable rules that turn a TokenIntel snapshot into a plain-English risk rating.
 * Score is 0..100 risk points: >= 50 HIGH, >= 25 MEDIUM, otherwise LOW.
 */
object RiskEngine {
    fun assess(t: TokenIntel): RiskReport {
        var score = 0
        val reasons = mutableListOf<String>()
        fun add(points: Int, why: String) { score += points; reasons += why }

        if (t.honeypot == "yes") add(60, "Flagged as a honeypot (you may not be able to sell)")
        if (t.mintAuthorityActive == true) add(30, "Mint authority is active: supply can be inflated")
        if (t.freezeAuthorityActive == true) add(25, "Freeze authority is active: your tokens can be frozen")

        val liq = t.liquidityUsd
        when {
            liq == null -> add(15, "No liquidity data found")
            liq < 10_000 -> add(25, "Very thin liquidity (under \$10k): big price impact")
            liq < 100_000 -> add(10, "Modest liquidity (under \$100k)")
        }
        val top10 = t.top10HolderPct
        when {
            top10 == null -> {}
            top10 >= 80 -> add(25, "Top 10 holders own %.0f%% of supply".format(top10))
            top10 >= 50 -> add(12, "Top 10 holders own %.0f%% of supply".format(top10))
        }
        val age = t.poolAgeHours
        if (age != null && age < 24) add(15, "Pool is less than 24 hours old")
        else if (age != null && age < 24 * 7) add(5, "Pool is less than a week old")

        val total = t.buys24h + t.sells24h
        if (total in 1..49) add(8, "Very few trades in 24h ($total)")
        if (total == 0) add(10, "No trades in the last 24h")
        if (total >= 50 && t.sells24h > t.buys24h * 3) add(10, "Heavy sell pressure (sells > 3x buys)")

        val gt = t.gtScore
        if (gt != null && gt < 30) add(10, "Low GeckoTerminal trust score (%.0f)".format(gt))

        val gap = priceGapPct(t.priceUsd, t.aggregatePriceUsd)
        if (gap != null && gap > 10) add(10, "Pool price differs %.0f%% from CoinGecko aggregate".format(gap))

        score = score.coerceIn(0, 100)
        val level = when {
            score >= 50 -> RiskLevel.HIGH
            score >= 25 -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }
        if (reasons.isEmpty()) reasons += "No red flags in the live CoinGecko data"
        return RiskReport(level, score, reasons)
    }

    fun buyPressurePct(t: TokenIntel): Double? {
        val total = t.buys24h + t.sells24h
        return if (total == 0) null else t.buys24h * 100.0 / total
    }

    fun priceGapPct(pool: Double?, aggregate: Double?): Double? {
        if (pool == null || aggregate == null || aggregate <= 0.0) return null
        return kotlin.math.abs(pool - aggregate) / aggregate * 100.0
    }

    /** Returns a human message if the alert should fire, else null. */
    fun checkAlert(alert: PriceAlert, price: Double?, liquidity: Double?): String? {
        if (price != null && alert.above != null && price >= alert.above)
            return "${alert.symbol} is ${fmtUsd(price)} (above ${fmtUsd(alert.above)})"
        if (price != null && alert.below != null && price <= alert.below)
            return "${alert.symbol} is ${fmtUsd(price)} (below ${fmtUsd(alert.below)})"
        if (liquidity != null && alert.minLiquidity != null && liquidity < alert.minLiquidity)
            return "${alert.symbol} liquidity dropped to ${fmtCompact(liquidity)} (under ${fmtCompact(alert.minLiquidity)})"
        return null
    }

    fun fmtUsd(v: Double?): String = when {
        v == null -> "—"
        v >= 1.0 -> "$%,.2f".format(v)
        v >= 0.01 -> "$%.4f".format(v)
        v == 0.0 -> "$0"
        else -> "$%.3g".format(v)
    }

    fun fmtCompact(v: Double?): String = when {
        v == null -> "—"
        v >= 1e9 -> "$%.2fB".format(v / 1e9)
        v >= 1e6 -> "$%.2fM".format(v / 1e6)
        v >= 1e3 -> "$%.1fK".format(v / 1e3)
        else -> "$%.0f".format(v)
    }

    /** Accepts a raw base58 mint or a solana: URI / URL containing one (QR payloads). */
    fun extractMint(raw: String): String? {
        val re = Regex("[1-9A-HJ-NP-Za-km-z]{32,44}")
        return re.findAll(raw.trim()).map { it.value }.firstOrNull()
    }
}
