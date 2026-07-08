package com.walletgen.app.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class SolanaRpcManager(private var rpcUrl: String) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    private val JSON = "application/json".toMediaType()
    private var id = 1

    fun updateRpcUrl(url: String) { rpcUrl = url }

    private suspend fun rpcCall(method: String, params: JSONArray): JSONObject? = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", id++)
                put("method", method)
                put("params", params)
            }
            val request = Request.Builder().url(rpcUrl)
                .post(body.toString().toRequestBody(JSON)).build()
            val response = client.newCall(request).execute()
            JSONObject(response.body?.string() ?: return@withContext null)
        } catch (e: Exception) { null }
    }

    // ── Get SOL balance ────────────────────────────────────────
    suspend fun getBalance(address: String): String {
        val params = JSONArray().apply {
            put(address)
            put(JSONObject().apply { put("commitment", "confirmed") })
        }
        val result = rpcCall("getBalance", params) ?: return "0.000000"
        return try {
            val lamports = result.getJSONObject("result").getLong("value")
            String.format("%.6f", lamports.toDouble() / 1_000_000_000.0)
        } catch (e: Exception) { "0.000000" }
    }

    // ── Get recent transactions ────────────────────────────────
    suspend fun getRecentTransactions(address: String, limit: Int = 20): List<String> {
        val params = JSONArray().apply {
            put(address)
            put(JSONObject().apply { put("limit", limit) })
        }
        val result = rpcCall("getSignaturesForAddress", params) ?: return emptyList()
        return try {
            val arr = result.getJSONArray("result")
            (0 until arr.length()).map { arr.getJSONObject(it).getString("signature") }
        } catch (e: Exception) { emptyList() }
    }

    // ── Get SPL tokens ─────────────────────────────────────────
    suspend fun getTokenAccounts(address: String): List<com.walletgen.app.Token> {
        val params = JSONArray().apply {
            put(address)
            put(JSONObject().apply { put("programId", "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA") })
            put(JSONObject().apply { put("encoding", "jsonParsed") })
        }
        val result = rpcCall("getTokenAccountsByOwner", params) ?: return emptyList()
        return try {
            val arr = result.getJSONObject("result").getJSONArray("value")
            val tokens = mutableListOf<com.walletgen.app.Token>()
            for (i in 0 until arr.length()) {
                val info = arr.getJSONObject(i)
                    .getJSONObject("account")
                    .getJSONObject("data")
                    .getJSONObject("parsed")
                    .getJSONObject("info")
                val mint = info.getString("mint")
                val tokenAmount = info.getJSONObject("tokenAmount")
                val uiAmount = tokenAmount.optDouble("uiAmount", 0.0)
                val decimals = tokenAmount.optInt("decimals", 0)
                if (uiAmount > 0) {
                    tokens.add(com.walletgen.app.Token(
                        contractAddress = mint,
                        name = mint.take(8) + "...",
                        symbol = "SPL",
                        balance = String.format("%.${decimals}f", uiAmount),
                        decimals = decimals
                    ))
                }
            }
            tokens
        } catch (e: Exception) { emptyList() }
    }

    // ── Get network info ───────────────────────────────────────
    suspend fun getSlot(): Long {
        val result = rpcCall("getSlot", JSONArray()) ?: return 0L
        return try { result.getLong("result") } catch (e: Exception) { 0L }
    }
}
