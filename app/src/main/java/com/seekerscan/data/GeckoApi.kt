package com.seekerscan.data

import com.seekerscan.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Keyless client for the public CoinGecko on-chain (GeckoTerminal) and CoinGecko APIs.
 * No API keys are bundled. Optionally, set PROXY_BASE_URL at build time to route through your own proxy.
 */
object GeckoApi {
    private val GT = BuildConfig.PROXY_BASE_URL.ifBlank { "https://api.geckoterminal.com" } + "/api/v2/networks/solana"
    private const val CG = "https://api.coingecko.com/api/v3"

    fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 12_000; c.readTimeout = 15_000
        c.setRequestProperty("Accept", "application/json")
        c.setRequestProperty("User-Agent", "SeekerScan-Android/1.0")
        try {
            val code = c.responseCode
            if (code == 429) throw RuntimeException("CoinGecko rate limit hit, try again in a minute")
            if (code !in 200..299) throw RuntimeException("HTTP $code from " + URL(url).host)
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    suspend fun tokenIntel(mint: String): TokenIntel = withContext(Dispatchers.IO) {
        coroutineScope {
            val poolsUrl = "$GT/tokens/$mint/pools?page=1"
            val infoUrl = "$GT/tokens/$mint/info"
            val cgUrl = "$CG/simple/token_price/solana?contract_addresses=$mint&vs_currencies=usd"
            val poolsJ = async { runCatching { get(poolsUrl) } }
            val infoJ = async { runCatching { get(infoUrl) } }
            val cgJ = async { runCatching { get(cgUrl) } }
            val pools = poolsJ.await().getOrThrow()
            val pool = GeckoParser.bestPool(pools) ?: throw RuntimeException("No Solana pools found for this mint")
            val info = infoJ.await().getOrNull()?.let { runCatching { GeckoParser.info(it) }.getOrNull() }
            val agg = cgJ.await().getOrNull()?.let { runCatching { GeckoParser.simplePrice(it, mint) }.getOrNull() }
            TokenIntel(
                mint = mint,
                name = info?.name ?: pool.name ?: "Unknown",
                symbol = info?.symbol ?: pool.name?.substringBefore(" /") ?: "?",
                priceUsd = pool.priceUsd,
                change24hPct = pool.change24h,
                liquidityUsd = pool.liquidity,
                volume24hUsd = pool.volume24h,
                poolAgeHours = GeckoParser.ageHours(pool.createdAt),
                buys24h = pool.buys,
                sells24h = pool.sells,
                poolName = pool.name,
                poolAddress = pool.address,
                dex = pool.dex,
                mintAuthorityActive = info?.mintAuthority,
                freezeAuthorityActive = info?.freezeAuthority,
                top10HolderPct = info?.top10,
                holderCount = info?.holders,
                gtScore = info?.gtScore,
                honeypot = info?.honeypot,
                aggregatePriceUsd = agg,
                sources = listOf(poolsUrl, infoUrl, cgUrl),
            )
        }
    }

    suspend fun trending(): List<TrendingPool> = withContext(Dispatchers.IO) {
        GeckoParser.trending(get("$GT/trending_pools?page=1"))
    }

    /** Lightweight price + liquidity lookup used by the alert worker. */
    suspend fun priceAndLiquidity(mint: String): Pair<Double?, Double?> = withContext(Dispatchers.IO) {
        val p = GeckoParser.bestPool(get("$GT/tokens/$mint/pools?page=1"))
        Pair(p?.priceUsd, p?.liquidity)
    }
}
