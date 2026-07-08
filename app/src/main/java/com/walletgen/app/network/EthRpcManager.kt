package com.walletgen.app.network

import com.walletgen.app.PricePoint
import com.walletgen.app.Token
import com.walletgen.app.TxStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.BigInteger
import java.util.concurrent.TimeUnit

class EthRpcManager(private var rpcUrl: String) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    private val JSON = "application/json".toMediaType()
    private var requestId = 1

    fun updateRpcUrl(url: String) { rpcUrl = url }

    private suspend fun rpcCall(method: String, params: JSONArray): JSONObject? = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("method", method)
                put("params", params)
                put("id", requestId++)
            }
            val request = Request.Builder().url(rpcUrl)
                .post(body.toString().toRequestBody(JSON)).build()
            val response = client.newCall(request).execute()
            val responseBody = response.body?.string() ?: return@withContext null
            JSONObject(responseBody)
        } catch (e: Exception) { null }
    }

    suspend fun getBalance(address: String): String {
        val params = JSONArray().apply { put(address); put("latest") }
        val result = rpcCall("eth_getBalance", params) ?: return "0.000000"
        return try {
            val weiBalance = BigInteger(result.getString("result").removePrefix("0x"), 16)
            val ethBalance = BigDecimal(weiBalance).divide(BigDecimal("1000000000000000000"))
            String.format("%.6f", ethBalance)
        } catch (e: Exception) { "0.000000" }
    }

    suspend fun getNonce(address: String): Long {
        val params = JSONArray().apply { put(address); put("latest") }
        val result = rpcCall("eth_getTransactionCount", params) ?: return 0L
        return try { java.lang.Long.parseLong(result.getString("result").removePrefix("0x"), 16) }
        catch (e: Exception) { 0L }
    }

    suspend fun getGasPrice(): BigInteger {
        val result = rpcCall("eth_gasPrice", JSONArray()) ?: return BigInteger("20000000000")
        return try { BigInteger(result.getString("result").removePrefix("0x"), 16) }
        catch (e: Exception) { BigInteger("20000000000") }
    }

    suspend fun estimateGas(from: String, to: String, value: BigInteger): BigInteger {
        val params = JSONArray().apply {
            put(JSONObject().apply {
                put("from", from); put("to", to)
                put("value", "0x${value.toString(16)}")
            })
        }
        val result = rpcCall("eth_estimateGas", params) ?: return BigInteger("21000")
        return try { BigInteger(result.getString("result").removePrefix("0x"), 16) }
        catch (e: Exception) { BigInteger("21000") }
    }

    suspend fun sendRawTransaction(signedTx: String): Result<String> {
        val params = JSONArray().apply { put(signedTx) }
        val result = rpcCall("eth_sendRawTransaction", params)
            ?: return Result.failure(Exception("Network error"))
        return try {
            if (result.has("error")) Result.failure(Exception(result.getJSONObject("error").getString("message")))
            else Result.success(result.getString("result"))
        } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun getTransactionReceipt(txHash: String): TxStatus {
        val params = JSONArray().apply { put(txHash) }
        val result = rpcCall("eth_getTransactionReceipt", params) ?: return TxStatus.PENDING
        return try {
            if (result.isNull("result")) return TxStatus.PENDING
            val receipt = result.getJSONObject("result")
            if (receipt.getString("status") == "0x1") TxStatus.CONFIRMED else TxStatus.FAILED
        } catch (e: Exception) { TxStatus.PENDING }
    }

    // ── Token price ────────────────────────────────────────────
    suspend fun getTokenPrice(coingeckoId: String): Double = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("https://api.coingecko.com/api/v3/simple/price?ids=$coingeckoId&vs_currencies=usd")
                .build()
            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: return@withContext 0.0
            JSONObject(body).getJSONObject(coingeckoId).getDouble("usd")
        } catch (e: Exception) { 0.0 }
    }

    // ── 24h price chart ────────────────────────────────────────
    suspend fun getPriceChart24h(coingeckoId: String): List<PricePoint> = withContext(Dispatchers.IO) {
        try {
            val url = "https://api.coingecko.com/api/v3/coins/$coingeckoId/market_chart?vs_currency=usd&days=1&interval=hourly"
            val request = Request.Builder().url(url).build()
            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: return@withContext emptyList()
            val prices = JSONObject(body).getJSONArray("prices")
            (0 until prices.length()).map { i ->
                val point = prices.getJSONArray(i)
                PricePoint(point.getLong(0), point.getDouble(1))
            }
        } catch (e: Exception) { emptyList() }
    }

    // ── ERC-20 token list via Etherscan ────────────────────────
    suspend fun getErc20Tokens(address: String, apiKey: String): List<Token> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext emptyList()
        try {
            val url = "https://api.etherscan.io/api?module=account&action=tokentx&address=$address&sort=desc&apikey=$apiKey"
            val request = Request.Builder().url(url).build()
            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: return@withContext emptyList()
            val json = JSONObject(body)
            if (json.getString("status") != "1") return@withContext emptyList()
            val result = json.getJSONArray("result")

            // Group by contract address, take latest balance
            val tokenMap = mutableMapOf<String, Token>()
            for (i in 0 until minOf(result.length(), 100)) {
                val tx = result.getJSONObject(i)
                val contract = tx.getString("contractAddress")
                if (!tokenMap.containsKey(contract)) {
                    tokenMap[contract] = Token(
                        contractAddress = contract,
                        name = tx.getString("tokenName"),
                        symbol = tx.getString("tokenSymbol"),
                        balance = "0",
                        decimals = tx.getString("tokenDecimal").toIntOrNull() ?: 18
                    )
                }
            }

            // Get actual balance for each token
            val tokens = mutableListOf<Token>()
            tokenMap.forEach { (contract, token) ->
                val balance = getErc20Balance(address, contract, token.decimals)
                if (balance > 0.0) {
                    tokens.add(token.copy(balance = String.format("%.4f", balance)))
                }
            }
            tokens
        } catch (e: Exception) { emptyList() }
    }

    private suspend fun getErc20Balance(walletAddress: String, contractAddress: String, decimals: Int): Double {
        // Call balanceOf(address) - ERC20 function selector 0x70a08231
        val paddedAddress = walletAddress.removePrefix("0x").padStart(64, '0')
        val data = "0x70a08231$paddedAddress"
        val params = JSONArray().apply {
            put(JSONObject().apply { put("to", contractAddress); put("data", data) })
            put("latest")
        }
        val result = rpcCall("eth_call", params) ?: return 0.0
        return try {
            val hex = result.getString("result").removePrefix("0x")
            if (hex.isBlank() || hex == "0".repeat(64)) return 0.0
            val raw = BigInteger(hex, 16)
            BigDecimal(raw).divide(BigDecimal.TEN.pow(decimals)).toDouble()
        } catch (e: Exception) { 0.0 }
    }

    // ── Portfolio total across wallets ─────────────────────────
    suspend fun getTotalPortfolioUsd(addresses: List<String>, priceUsd: Double): Double {
        var total = 0.0
        addresses.forEach { addr ->
            try {
                val balance = getBalance(addr).toDoubleOrNull() ?: 0.0
                total += balance * priceUsd
            } catch (e: Exception) {}
        }
        return total
    }

    // ── Utils ──────────────────────────────────────────────────
    fun ethToWei(ethAmount: String): BigInteger = try {
        BigDecimal(ethAmount).multiply(BigDecimal("1000000000000000000")).toBigInteger()
    } catch (e: Exception) { BigInteger.ZERO }

    fun weiToEth(wei: BigInteger): String {
        val eth = BigDecimal(wei).divide(BigDecimal("1000000000000000000"))
        return String.format("%.6f", eth)
    }

    fun gasPriceToGwei(gasPrice: BigInteger): String {
        val gwei = BigDecimal(gasPrice).divide(BigDecimal("1000000000"))
        return String.format("%.2f", gwei)
    }
}
