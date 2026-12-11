package com.seekerscan.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Minimal JSON-RPC client for public Solana RPC (read-only). */
object SolanaRpc {
    const val DEVNET = "https://api.devnet.solana.com"
    const val MAINNET = "https://api.mainnet-beta.solana.com"

    private fun call(rpc: String, method: String, params: JSONArray): JSONObject {
        val c = URL(rpc).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.connectTimeout = 12_000; c.readTimeout = 15_000
        c.setRequestProperty("Content-Type", "application/json")
        val body = JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", method).put("params", params)
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        try {
            val txt = c.inputStream.bufferedReader().use { it.readText() }
            val o = JSONObject(txt)
            if (o.has("error")) throw RuntimeException(o.getJSONObject("error").optString("message"))
            return o
        } finally { c.disconnect() }
    }

    suspend fun balanceSol(address: String, rpc: String = DEVNET): Double = withContext(Dispatchers.IO) {
        val o = call(rpc, "getBalance", JSONArray().put(address))
        o.getJSONObject("result").getLong("value") / 1_000_000_000.0
    }

    data class Holding(val mint: String, val uiAmount: Double)

    /** SPL token balances (classic Token program) with a non-zero amount. */
    suspend fun tokenHoldings(address: String, rpc: String = MAINNET): List<Holding> = withContext(Dispatchers.IO) {
        val params = JSONArray().put(address)
            .put(JSONObject().put("programId", "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"))
            .put(JSONObject().put("encoding", "jsonParsed"))
        val arr = call(rpc, "getTokenAccountsByOwner", params).getJSONObject("result").getJSONArray("value")
        (0 until arr.length()).mapNotNull { i ->
            val info = arr.getJSONObject(i).getJSONObject("account").getJSONObject("data")
                .getJSONObject("parsed").getJSONObject("info")
            val amt = info.getJSONObject("tokenAmount").optDouble("uiAmount", 0.0)
            if (amt > 0) Holding(info.getString("mint"), amt) else null
        }
    }
}
