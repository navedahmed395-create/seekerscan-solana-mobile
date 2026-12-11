package com.seekerscan.data

/** Market + safety snapshot for one Solana token, assembled from CoinGecko / GeckoTerminal. */
data class TokenIntel(
    val mint: String,
    val name: String,
    val symbol: String,
    val priceUsd: Double?,
    val change24hPct: Double?,
    val liquidityUsd: Double?,
    val volume24hUsd: Double?,
    val poolAgeHours: Double?,
    val buys24h: Int,
    val sells24h: Int,
    val poolName: String?,
    val poolAddress: String?,
    val dex: String?,
    val mintAuthorityActive: Boolean?,
    val freezeAuthorityActive: Boolean?,
    val top10HolderPct: Double?,
    val holderCount: Long?,
    val gtScore: Double?,
    val honeypot: String?,
    val aggregatePriceUsd: Double? = null,
    val sources: List<String> = emptyList(),
)

data class TrendingPool(
    val name: String,
    val address: String,
    val baseMint: String,
    val priceUsd: Double?,
    val change24hPct: Double?,
    val liquidityUsd: Double?,
    val volume24hUsd: Double?,
)

enum class RiskLevel { LOW, MEDIUM, HIGH }

data class RiskReport(val level: RiskLevel, val score: Int, val reasons: List<String>)

data class PriceAlert(
    val mint: String,
    val symbol: String,
    val above: Double?,
    val below: Double?,
    val minLiquidity: Double?,
)
