package com.seekerscan

import com.seekerscan.data.GeckoParser
import com.seekerscan.data.PriceAlert
import com.seekerscan.data.RiskEngine
import com.seekerscan.data.RiskLevel
import com.seekerscan.data.TokenIntel
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class RiskEngineTest {
    private fun token(
        liq: Double? = 2_000_000.0, top10: Double? = 30.0, mint: Boolean? = false, freeze: Boolean? = false,
        age: Double? = 5000.0, buys: Int = 900, sells: Int = 800, gt: Double? = 70.0, honeypot: String? = "no",
        price: Double? = 1.0, agg: Double? = 1.0,
    ) = TokenIntel("Mint1111111111111111111111111111111111111", "Test", "TST", price, 2.0, liq, 500_000.0, age,
        buys, sells, "TST / SOL", "pool", "raydium", mint, freeze, top10, 10_000, gt, honeypot, agg)

    @Test fun healthyTokenIsLow() {
        val r = RiskEngine.assess(token())
        assertEquals(RiskLevel.LOW, r.level); assertEquals(0, r.score)
    }
    @Test fun honeypotIsHigh() = assertEquals(RiskLevel.HIGH, RiskEngine.assess(token(honeypot = "yes")).level)
    @Test fun activeAuthoritiesAreHigh() =
        assertEquals(RiskLevel.HIGH, RiskEngine.assess(token(mint = true, freeze = true)).level)
    @Test fun thinLiquidityIsMedium() = assertEquals(RiskLevel.MEDIUM, RiskEngine.assess(token(liq = 5_000.0)).level)
    @Test fun concentratedNewPoolIsHigh() =
        assertEquals(RiskLevel.HIGH, RiskEngine.assess(token(top10 = 90.0, age = 3.0, liq = 50_000.0)).level)
    @Test fun scoreIsCapped() {
        val r = RiskEngine.assess(token(honeypot = "yes", mint = true, freeze = true, liq = 100.0, top10 = 99.0, age = 1.0, gt = 5.0))
        assertEquals(100, r.score)
    }
    @Test fun sellPressureFlagged() =
        assertTrue(RiskEngine.assess(token(buys = 50, sells = 400)).reasons.any { it.contains("sell pressure") })
    @Test fun priceGapFlagged() {
        assertEquals(20.0, RiskEngine.priceGapPct(1.2, 1.0)!!, 1e-9)
        assertTrue(RiskEngine.assess(token(price = 1.5, agg = 1.0)).reasons.any { it.contains("aggregate") })
    }
    @Test fun buyPressure() = assertEquals(50.0, RiskEngine.buyPressurePct(token(buys = 10, sells = 10))!!, 1e-9)

    @Test fun alertAboveBelowLiquidity() {
        val a = PriceAlert("m", "TST", above = 2.0, below = 0.5, minLiquidity = 10_000.0)
        assertNotNull(RiskEngine.checkAlert(a, 2.5, 50_000.0))
        assertNotNull(RiskEngine.checkAlert(a, 0.4, 50_000.0))
        assertNotNull(RiskEngine.checkAlert(a, 1.0, 5_000.0))
        assertNull(RiskEngine.checkAlert(a, 1.0, 50_000.0))
    }

    @Test fun extractMintFromQrPayloads() {
        val m = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"
        assertEquals(m, RiskEngine.extractMint(m))
        assertEquals(m, RiskEngine.extractMint("solana:$m?amount=1"))
        assertEquals(m, RiskEngine.extractMint("https://www.geckoterminal.com/solana/tokens/$m"))
        assertNull(RiskEngine.extractMint("hello world"))
    }

    @Test fun formatting() {
        assertEquals("\$1,234.50", RiskEngine.fmtUsd(1234.5))
        assertEquals("\$1.50M", RiskEngine.fmtCompact(1_500_000.0))
        assertEquals("—", RiskEngine.fmtUsd(null))
    }
}

class GeckoParserTest {
    private val pools = """{"data":[
      {"attributes":{"name":"A / SOL","address":"p1","base_token_price_usd":"0.5","reserve_in_usd":"1000",
        "volume_usd":{"h24":"10"},"price_change_percentage":{"h24":"-3.5"},"pool_created_at":"2026-12-01T00:00:00Z",
        "transactions":{"h24":{"buys":3,"sells":4}}},"relationships":{"dex":{"data":{"id":"orca"}}}},
      {"attributes":{"name":"A / USDC","address":"p2","base_token_price_usd":"0.51","reserve_in_usd":"90000",
        "volume_usd":{"h24":"5000"},"price_change_percentage":{"h24":"1.2"},"pool_created_at":"2026-11-01T00:00:00Z",
        "transactions":{"h24":{"buys":30,"sells":20}}},"relationships":{"dex":{"data":{"id":"raydium"}}}}]}"""

    @Test fun picksHighestVolumePool() {
        val p = GeckoParser.bestPool(pools)!!
        assertEquals("p2", p.address); assertEquals("raydium", p.dex)
        assertEquals(0.51, p.priceUsd!!, 1e-9); assertEquals(30, p.buys)
    }

    @Test fun parsesInfo() {
        val info = GeckoParser.info("""{"data":{"attributes":{"name":"Bonk","symbol":"Bonk","gt_score":54.5,
          "holders":{"count":1015272,"distribution_percentage":{"top_10":"40.39"}},
          "mint_authority":"no","freeze_authority":"9xQe...","is_honeypot":"unknown"}}}""")
        assertEquals(false, info.mintAuthority); assertEquals(true, info.freezeAuthority)
        assertEquals(40.39, info.top10!!, 1e-9); assertEquals(1015272L, info.holders)
    }

    @Test fun parsesTrendingAndPrice() {
        val t = GeckoParser.trending("""{"data":[{"attributes":{"name":"X / SOL","address":"px","base_token_price_usd":"2"},
          "relationships":{"base_token":{"data":{"id":"solana_MintX"}}}}]}""")
        assertEquals("MintX", t.single().baseMint)
        assertEquals(1.5, GeckoParser.simplePrice("""{"mintx":{"usd":1.5}}""", "MintX")!!, 1e-9)
    }

    @Test fun ageHours() =
        assertEquals(24.0, GeckoParser.ageHours("2026-12-01T00:00:00Z", Instant.parse("2026-12-02T00:00:00Z"))!!, 1e-9)
}
