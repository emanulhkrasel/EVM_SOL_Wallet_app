package com.walletgen.app

import androidx.compose.ui.graphics.Color

// ── Chain type ─────────────────────────────────────────────────
enum class ChainType { EVM, SOLANA }

// ── Wallet ─────────────────────────────────────────────────────
data class Wallet(
    val id: String,
    val number: Int,
    val name: String,
    val address: String,
    val privateKey: String,
    val publicKey: String,
    val isImported: Boolean = false,
    val colorTag: String = "GREEN",
    val createdAt: Long = System.currentTimeMillis(),
    val chainType: ChainType = ChainType.EVM,
    val groupId: String = "default",
    val isFavorite: Boolean = false
) {
    val numberFormatted: String get() = "Wallet #${number.toString().padStart(4, '0')}"
    val shortAddress: String get() = if (address.length > 12)
        "${address.take(6)}...${address.takeLast(4)}" else address
}

// ── Token ──────────────────────────────────────────────────────
data class Token(
    val contractAddress: String,
    val name: String,
    val symbol: String,
    val balance: String,
    val decimals: Int,
    val logoUrl: String = "",
    val priceUsd: Double = 0.0
) {
    val balanceFormatted: String get() = try {
        val bal = balance.toDouble()
        if (bal == 0.0) "0" else String.format("%.4f", bal)
    } catch (e: Exception) { balance }
    val valueUsd: String get() = if (priceUsd > 0) {
        try { "$${String.format("%.2f", balance.toDouble() * priceUsd)}" }
        catch (e: Exception) { "" }
    } else ""
}

// ── Price chart point ──────────────────────────────────────────
data class PricePoint(val timestamp: Long, val price: Double)

// ── Transaction ────────────────────────────────────────────────
data class Transaction(
    val hash: String,
    val from: String,
    val to: String,
    val valueEth: String,
    val timestamp: Long,
    val status: TxStatus,
    val isOutgoing: Boolean,
    val networkName: String = "",
    val gasUsed: String = "",
    val gasFee: String = "",
    val blockNumber: String = "",
    val tokenSymbol: String = ""
)

enum class TxStatus { PENDING, CONFIRMED, FAILED }

// ── Wallet group ───────────────────────────────────────────────
data class WalletGroup(
    val id: String,
    val name: String,
    val colorTag: String = "GREEN"
)

// ── Network config ─────────────────────────────────────────────
data class NetworkConfig(
    val name: String,
    val rpcUrl: String,
    val chainId: Long,
    val symbol: String,
    val explorerUrl: String,
    val coingeckoId: String = "ethereum",
    val colorHex: String = "#627EEA",
    val chainType: ChainType = ChainType.EVM
)

// ── Networks ───────────────────────────────────────────────────
object Networks {
    val ETHEREUM = NetworkConfig("Ethereum", "https://eth.llamarpc.com", 1L, "ETH", "https://etherscan.io", "ethereum", "#627EEA")
    val POLYGON = NetworkConfig("Polygon", "https://polygon-rpc.com", 137L, "MATIC", "https://polygonscan.com", "matic-network", "#8247E5")
    val BSC = NetworkConfig("BNB Smart Chain", "https://bsc-dataseed.binance.org", 56L, "BNB", "https://bscscan.com", "binancecoin", "#F3BA2F")
    val ARBITRUM = NetworkConfig("Arbitrum One", "https://arb1.arbitrum.io/rpc", 42161L, "ETH", "https://arbiscan.io", "ethereum", "#28A0F0")
    val OPTIMISM = NetworkConfig("Optimism", "https://mainnet.optimism.io", 10L, "ETH", "https://optimistic.etherscan.io", "ethereum", "#FF0420")
    val AVALANCHE = NetworkConfig("Avalanche", "https://api.avax.network/ext/bc/C/rpc", 43114L, "AVAX", "https://snowtrace.io", "avalanche-2", "#E84142")
    val BASE = NetworkConfig("Base", "https://mainnet.base.org", 8453L, "ETH", "https://basescan.org", "ethereum", "#0052FF")
    val SEPOLIA = NetworkConfig("Sepolia Testnet", "https://rpc.sepolia.org", 11155111L, "ETH", "https://sepolia.etherscan.io", "ethereum", "#627EEA")
    val SOLANA = NetworkConfig("Solana", "https://api.mainnet-beta.solana.com", 0L, "SOL", "https://solscan.io", "solana", "#9945FF", ChainType.SOLANA)
    val SOLANA_DEV = NetworkConfig("Solana Devnet", "https://api.devnet.solana.com", 0L, "SOL", "https://solscan.io", "solana", "#9945FF", ChainType.SOLANA)

    val evmNetworks = listOf(ETHEREUM, POLYGON, BSC, ARBITRUM, OPTIMISM, AVALANCHE, BASE, SEPOLIA)
    val solanaNetworks = listOf(SOLANA, SOLANA_DEV)
    val all = evmNetworks + solanaNetworks
}

// ── Wallet colors ──────────────────────────────────────────────
object WalletColors {
    val options = listOf(
        "GREEN" to Color(0xFF00E676),
        "BLUE" to Color(0xFF448AFF),
        "PURPLE" to Color(0xFFAA00FF),
        "ORANGE" to Color(0xFFFF6D00),
        "RED" to Color(0xFFFF1744),
        "YELLOW" to Color(0xFFFFD600),
        "CYAN" to Color(0xFF00E5FF),
        "PINK" to Color(0xFFFF4081)
    )
    fun getColor(tag: String?): Color = options.find { it.first == (tag ?: "GREEN") }?.second ?: Color(0xFF00E676)
}

// ── App themes ─────────────────────────────────────────────────
object AppThemes {
    val options = listOf(
        "GREEN" to Color(0xFF00E676),
        "BLUE" to Color(0xFF448AFF),
        "PURPLE" to Color(0xFFBB86FC),
        "ORANGE" to Color(0xFFFF6D00),
        "CYAN" to Color(0xFF00E5FF),
        "PINK" to Color(0xFFFF4081),
        "GOLD" to Color(0xFFFFD700)
    )
    fun getColor(tag: String?): Color = options.find { it.first == (tag ?: "GREEN") }?.second ?: Color(0xFF00E676)
}

// ── Time ago helper ────────────────────────────────────────────
fun timeAgo(timestamp: Long): String {
    val diff = System.currentTimeMillis() - timestamp
    val seconds = diff / 1000
    val minutes = seconds / 60
    val hours = minutes / 60
    val days = hours / 24
    return when {
        seconds < 60 -> "just now"
        minutes < 60 -> "${minutes}m ago"
        hours < 24 -> "${hours}h ago"
        days < 7 -> "${days}d ago"
        else -> java.text.SimpleDateFormat("MMM dd", java.util.Locale.getDefault()).format(java.util.Date(timestamp))
    }
}
