package com.seekerscan.data

import org.json.JSONObject
import java.time.Duration
import java.time.Instant

/** Parses GeckoTerminal / CoinGecko JSON (org.json) into app models. */
object GeckoParser {
    private fun JSONObject.dbl(key: String): Double? =
        if (!has(key) || isNull(key)) null else optString(key).toDoubleOrNull()

    private fun authorityActive(v: String?): Boolean? = when (v?.lowercase()) {
        null, "", "null", "unknown" -> null
        "no" -> false
        else -> true // "yes" or an actual authority address
    }

    data class PoolPick(
        val name: String?, val address: String?, val dex: String?, val priceUsd: Double?,
        val change24h: Double?, val liquidity: Double?, val volume24h: Double?,
        val createdAt: String?, val buys: Int, val sells: Int,
    )

    /** Picks the pool with the highest 24h volume from tokens/{mint}/pools. */
    fun bestPool(json: String): PoolPick? {
        val data = JSONObject(json).optJSONArray("data") ?: return null
        var best: PoolPick? = null
        for (i in 0 until data.length()) {
            val p = data.getJSONObject(i)
            val a = p.getJSONObject("attributes")
            val tx = a.optJSONObject("transactions")?.optJSONObject("h24")
            val pick = PoolPick(
                name = a.optString("name", null),
                address = a.optString("address", null),
                dex = p.optJSONObject("relationships")?.optJSONObject("dex")?.optJSONObject("data")?.optString("id"),
                priceUsd = a.dbl("base_token_price_usd"),
                change24h = a.optJSONObject("price_change_percentage")?.dbl("h24"),
                liquidity = a.dbl("reserve_in_usd"),
                volume24h = a.optJSONObject("volume_usd")?.dbl("h24"),
                createdAt = a.optString("pool_created_at", null),
                buys = tx?.optInt("buys") ?: 0,
                sells = tx?.optInt("sells") ?: 0,
            )
            if (best == null || (pick.volume24h ?: 0.0) > (best.volume24h ?: 0.0)) best = pick
        }
        return best
    }

    data class InfoPick(
        val name: String?, val symbol: String?, val mintAuthority: Boolean?, val freezeAuthority: Boolean?,
        val top10: Double?, val holders: Long?, val gtScore: Double?, val honeypot: String?,
    )

    fun info(json: String): InfoPick {
        val a = JSONObject(json).getJSONObject("data").getJSONObject("attributes")
        val holders = a.optJSONObject("holders")
        return InfoPick(
            name = a.optString("name", null),
            symbol = a.optString("symbol", null),
            mintAuthority = authorityActive(if (a.isNull("mint_authority")) null else a.optString("mint_authority")),
            freezeAuthority = authorityActive(if (a.isNull("freeze_authority")) null else a.optString("freeze_authority")),
            top10 = holders?.optJSONObject("distribution_percentage")?.dbl("top_10"),
            holders = holders?.let { if (it.isNull("count")) null else it.optLong("count") },
            gtScore = a.dbl("gt_score"),
            honeypot = if (a.isNull("is_honeypot")) null else a.optString("is_honeypot"),
        )
    }

    fun trending(json: String): List<TrendingPool> {
        val data = JSONObject(json).optJSONArray("data") ?: return emptyList()
        return (0 until data.length()).map { i ->
            val p = data.getJSONObject(i)
            val a = p.getJSONObject("attributes")
            val baseId = p.optJSONObject("relationships")?.optJSONObject("base_token")
                ?.optJSONObject("data")?.optString("id").orEmpty()
            TrendingPool(
                name = a.optString("name"),
                address = a.optString("address"),
                baseMint = baseId.removePrefix("solana_"),
                priceUsd = a.dbl("base_token_price_usd"),
                change24hPct = a.optJSONObject("price_change_percentage")?.dbl("h24"),
                liquidityUsd = a.dbl("reserve_in_usd"),
                volume24hUsd = a.optJSONObject("volume_usd")?.dbl("h24"),
            )
        }
    }

    /** simple/token_price/solana response -> usd price for mint. */
    fun simplePrice(json: String, mint: String): Double? {
        val o = JSONObject(json)
        val key = o.keys().asSequence().firstOrNull { it.equals(mint, ignoreCase = true) } ?: return null
        return o.getJSONObject(key).dbl("usd")
    }

    fun ageHours(createdAt: String?, now: Instant = Instant.now()): Double? = try {
        createdAt?.let { Duration.between(Instant.parse(it), now).toMinutes() / 60.0 }
    } catch (e: Exception) { null }
}
