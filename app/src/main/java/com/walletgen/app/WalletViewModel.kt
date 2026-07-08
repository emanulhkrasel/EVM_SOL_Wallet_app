package com.walletgen.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.walletgen.app.crypto.SolanaCrypto
import com.walletgen.app.crypto.WalletCrypto
import com.walletgen.app.data.WalletStorage
import com.walletgen.app.network.EthRpcManager
import com.walletgen.app.network.SolanaRpcManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigInteger
import java.util.UUID

data class AppState(
    val isLocked: Boolean = true,
    val hasPin: Boolean = false,
    val pinError: String? = null,
    // Chain mode
    val chainMode: ChainType = ChainType.EVM,
    // Wallets
    val wallets: List<Wallet> = emptyList(),
    val activeWallet: Wallet? = null,
    val activeWalletBalance: String = "Loading...",
    val activeWalletBalanceUsd: String = "",
    val tokenPrice: Double = 0.0,
    val priceChange24h: Double = 0.0,
    val priceChart: List<PricePoint> = emptyList(),
    val tokens: List<Token> = emptyList(),
    val portfolioTotalUsd: Double = 0.0,
    // Groups
    val groups: List<WalletGroup> = emptyList(),
    // Generation
    val isGenerating: Boolean = false,
    val generationProgress: Float = 0f,
    val generationText: String = "",
    // Send
    val isSending: Boolean = false,
    val estimatedGas: String = "",
    val gasPrice: String = "",
    // Network
    val selectedNetwork: NetworkConfig = Networks.ETHEREUM,
    val rpcUrl: String = Networks.ETHEREUM.rpcUrl,
    // Address book
    val addressBook: Map<String, String> = emptyMap(),
    // Transactions
    val transactions: List<Transaction> = emptyList(),
    // Search
    val searchQuery: String = "",
    // Settings
    val autoLockMinutes: Int = 5,
    val isOledMode: Boolean = false,
    val themeColor: String = "GREEN",
    val etherscanApiKey: String = "",
    val heliusRpcUrl: String = "",
    // UI
    val error: String? = null,
    val successMessage: String? = null
)

class WalletViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state

    private val context get() = getApplication<Application>()
    val storage = WalletStorage(context)
    private var ethRpc = EthRpcManager(storage.getRpcUrl())
    private var solRpc = SolanaRpcManager(storage.getHeliusRpcUrl().ifBlank { Networks.SOLANA.rpcUrl })
    private var balanceRefreshJob: Job? = null
    private var autoLockJob: Job? = null
    private var incomingTxJob: Job? = null

    init {
        createNotificationChannel()
        val wallets = storage.loadWallets()
        val activeId = storage.getActiveWalletId()
        val active = wallets.find { it.id == activeId } ?: wallets.firstOrNull()
        val networkName = storage.getSelectedNetworkName()
        val network = Networks.all.find { it.name == networkName } ?: Networks.ETHEREUM
        val chainMode = if (storage.getChainMode() == "SOLANA") ChainType.SOLANA else ChainType.EVM

        _state.value = _state.value.copy(
            hasPin = storage.hasPin(),
            wallets = wallets,
            activeWallet = active,
            selectedNetwork = network,
            rpcUrl = storage.getRpcUrl(),
            addressBook = storage.loadAddressBook(),
            isLocked = storage.hasPin(),
            autoLockMinutes = storage.getAutoLockMinutes(),
            isOledMode = storage.isOledMode(),
            themeColor = storage.getThemeColor(),
            etherscanApiKey = storage.getEtherscanApiKey(),
            heliusRpcUrl = storage.getHeliusRpcUrl(),
            groups = storage.loadGroups(),
            chainMode = chainMode
        )

        if (!storage.hasPin()) _state.value = _state.value.copy(isLocked = false)
        startBalanceRefresh()
        startIncomingTxMonitor()
    }

    // ── Chain mode ─────────────────────────────────────────────
    fun setChainMode(mode: ChainType) {
        storage.saveChainMode(mode.name)
        val network = if (mode == ChainType.SOLANA) {
            val helius = storage.getHeliusRpcUrl()
            if (helius.isNotBlank()) Networks.SOLANA.copy(rpcUrl = helius) else Networks.SOLANA
        } else Networks.ETHEREUM
        _state.value = _state.value.copy(
            chainMode = mode,
            selectedNetwork = network,
            activeWallet = _state.value.wallets.firstOrNull { it.chainType == mode },
            activeWalletBalance = "Loading...",
            activeWalletBalanceUsd = ""
        )
        refreshBalance()
    }

    // ── PIN ────────────────────────────────────────────────────
    fun setupPin(pin: String) {
        storage.savePin(pin)
        _state.value = _state.value.copy(hasPin = true, isLocked = false, pinError = null)
        resetAutoLock()
    }

    fun unlockWithPin(pin: String): Boolean {
        return if (pin == storage.getPin()) {
            _state.value = _state.value.copy(isLocked = false, pinError = null)
            resetAutoLock(); startBalanceRefresh(); true
        } else {
            _state.value = _state.value.copy(pinError = "Incorrect PIN"); false
        }
    }

    fun lock() { _state.value = _state.value.copy(isLocked = true); balanceRefreshJob?.cancel() }

    fun resetAutoLock() {
        autoLockJob?.cancel()
        autoLockJob = viewModelScope.launch {
            delay(storage.getAutoLockMinutes() * 60 * 1000L); lock()
        }
    }

    fun clearPinError() { _state.value = _state.value.copy(pinError = null) }
    fun changePin(oldPin: String, newPin: String): Boolean {
        val ok = storage.changePin(oldPin, newPin)
        if (!ok) _state.value = _state.value.copy(error = "Incorrect current PIN")
        else _state.value = _state.value.copy(successMessage = "PIN changed!")
        return ok
    }

    // ── Wallet generation ──────────────────────────────────────
    fun generateWallets(count: Int) {
        if (count <= 0 || _state.value.isGenerating) return
        val mode = _state.value.chainMode
        viewModelScope.launch {
            _state.value = _state.value.copy(isGenerating = true, generationProgress = 0f)
            val existing = _state.value.wallets.count { it.chainType == mode }
            val colorOptions = WalletColors.options.map { it.first }
            val newWallets = mutableListOf<Wallet>()

            withContext(Dispatchers.Default) {
                for (i in 1..count) {
                    val number = existing + i
                    val wallet = if (mode == ChainType.SOLANA) {
                        val (privKey, address) = SolanaCrypto.generateKeypair()
                        Wallet(id = UUID.randomUUID().toString(), number = number,
                            name = "SOL #${number.toString().padStart(4,'0')}",
                            address = address, privateKey = privKey, publicKey = address,
                            chainType = ChainType.SOLANA, colorTag = colorOptions[(number-1) % colorOptions.size])
                    } else {
                        val privKey = WalletCrypto.generateSecurePrivateKey()
                        val address = WalletCrypto.privateKeyToAddress(privKey)
                        val pubKey = WalletCrypto.privateKeyToPublicKey(privKey)
                        Wallet(id = UUID.randomUUID().toString(), number = number,
                            name = "Wallet #${number.toString().padStart(4,'0')}",
                            address = address, privateKey = privKey, publicKey = pubKey,
                            chainType = ChainType.EVM, colorTag = colorOptions[(number-1) % colorOptions.size])
                    }
                    newWallets.add(wallet)
                    _state.value = _state.value.copy(
                        generationProgress = i.toFloat() / count,
                        generationText = "Generating $i / $count..."
                    )
                }
            }

            val allWallets = _state.value.wallets + newWallets
            storage.saveWallets(allWallets)
            val active = _state.value.activeWallet ?: newWallets.firstOrNull()
            if (_state.value.activeWallet == null) newWallets.firstOrNull()?.let { storage.setActiveWalletId(it.id) }
            _state.value = _state.value.copy(
                wallets = allWallets, activeWallet = active,
                isGenerating = false, generationProgress = 1f,
                successMessage = "${newWallets.size} wallets generated!"
            )
            refreshBalance()
        }
    }

    fun importWallet(privateKey: String): Boolean {
        val mode = _state.value.chainMode
        return if (mode == ChainType.SOLANA) {
            val result = SolanaCrypto.importFromPrivateKey(privateKey.trim())
            if (result == null) { _state.value = _state.value.copy(error = "Invalid Solana private key"); false }
            else {
                val (privKey, address) = result
                val number = _state.value.wallets.size + 1
                val wallet = Wallet(id = UUID.randomUUID().toString(), number = number,
                    name = "SOL Imported #$number", address = address,
                    privateKey = privKey, publicKey = address,
                    isImported = true, chainType = ChainType.SOLANA, colorTag = "CYAN")
                val all = _state.value.wallets + wallet
                storage.saveWallets(all)
                _state.value = _state.value.copy(wallets = all, activeWallet = wallet, successMessage = "Solana wallet imported!")
                true
            }
        } else {
            val (valid, msg) = WalletCrypto.validatePrivateKey(privateKey)
            if (!valid) { _state.value = _state.value.copy(error = msg); false }
            else {
                val address = WalletCrypto.privateKeyToAddress(privateKey)
                val pubKey = WalletCrypto.privateKeyToPublicKey(privateKey)
                val number = _state.value.wallets.size + 1
                val wallet = Wallet(id = UUID.randomUUID().toString(), number = number,
                    name = "Imported #$number", address = address,
                    privateKey = privateKey, publicKey = pubKey,
                    isImported = true, chainType = ChainType.EVM, colorTag = "CYAN")
                val all = _state.value.wallets + wallet
                storage.saveWallets(all)
                _state.value = _state.value.copy(wallets = all,
                    activeWallet = _state.value.activeWallet ?: wallet,
                    successMessage = "Wallet imported!")
                true
            }
        }
    }

    fun setActiveWallet(wallet: Wallet) {
        storage.setActiveWalletId(wallet.id)
        _state.value = _state.value.copy(
            activeWallet = wallet, activeWalletBalance = "Loading...",
            activeWalletBalanceUsd = "", tokens = emptyList(),
            transactions = storage.loadTransactions(wallet.id)
        )
        refreshBalance()
        loadTokens()
        resetAutoLock()
    }

    fun toggleFavorite(walletId: String) {
        val updated = storage.loadWallets().map {
            if (it.id == walletId) it.copy(isFavorite = !it.isFavorite) else it
        }
        storage.saveWallets(updated)
        _state.value = _state.value.copy(wallets = updated,
            activeWallet = updated.find { it.id == _state.value.activeWallet?.id })
    }

    fun renameWallet(walletId: String, newName: String) {
        val updated = storage.loadWallets().map { if (it.id == walletId) it.copy(name = newName) else it }
        storage.saveWallets(updated)
        _state.value = _state.value.copy(wallets = updated,
            activeWallet = updated.find { it.id == _state.value.activeWallet?.id })
    }

    fun setWalletColor(walletId: String, colorTag: String) {
        val updated = storage.loadWallets().map { if (it.id == walletId) it.copy(colorTag = colorTag) else it }
        storage.saveWallets(updated)
        _state.value = _state.value.copy(wallets = updated,
            activeWallet = updated.find { it.id == _state.value.activeWallet?.id })
    }

    fun moveWalletToGroup(walletId: String, groupId: String) {
        val updated = storage.loadWallets().map { if (it.id == walletId) it.copy(groupId = groupId) else it }
        storage.saveWallets(updated)
        _state.value = _state.value.copy(wallets = updated)
    }

    fun addGroup(name: String) {
        val groups = storage.loadGroups().toMutableList()
        groups.add(WalletGroup(UUID.randomUUID().toString(), name))
        storage.saveGroups(groups)
        _state.value = _state.value.copy(groups = groups)
    }

    fun deleteWallet(walletId: String) {
        storage.removeWallet(walletId)
        val updated = storage.loadWallets()
        val active = if (_state.value.activeWallet?.id == walletId) updated.firstOrNull() else _state.value.activeWallet
        active?.let { storage.setActiveWalletId(it.id) }
        _state.value = _state.value.copy(wallets = updated, activeWallet = active)
    }

    fun deleteLastNWallets(count: Int) {
        val wallets = _state.value.wallets.toMutableList()
        if (count <= 0 || count > wallets.size) return
        val toDelete = wallets.takeLast(count).map { it.id }.toSet()
        val remaining = wallets.filter { it.id !in toDelete }
        storage.saveWallets(remaining)
        val active = if (_state.value.activeWallet?.id in toDelete) remaining.firstOrNull() else _state.value.activeWallet
        active?.let { storage.setActiveWalletId(it.id) }
        _state.value = _state.value.copy(wallets = remaining, activeWallet = active, successMessage = "$count wallet(s) deleted!")
    }

    fun setSearchQuery(q: String) { _state.value = _state.value.copy(searchQuery = q) }

    val filteredWallets: List<Wallet> get() {
        val q = _state.value.searchQuery.lowercase()
        val mode = _state.value.chainMode
        val wallets = _state.value.wallets.filter { it.chainType == mode }
        if (q.isBlank()) return wallets
        return wallets.filter { it.name.lowercase().contains(q) || it.address.lowercase().contains(q) }
    }

    // ── Balance & price ────────────────────────────────────────
    fun refreshBalance() {
        val wallet = _state.value.activeWallet ?: return
        viewModelScope.launch {
            try {
                val balance: String
                val price: Double
                val chart: List<PricePoint>

                if (wallet.chainType == ChainType.SOLANA) {
                    val helius = storage.getHeliusRpcUrl()
                    if (helius.isNotBlank()) solRpc.updateRpcUrl(helius)
                    balance = solRpc.getBalance(wallet.address)
                    price = ethRpc.getTokenPrice("solana")
                    chart = ethRpc.getPriceChart24h("solana")
                } else {
                    balance = ethRpc.getBalance(wallet.address)
                    price = ethRpc.getTokenPrice(_state.value.selectedNetwork.coingeckoId)
                    chart = ethRpc.getPriceChart24h(_state.value.selectedNetwork.coingeckoId)
                }

                val balanceNum = balance.toDoubleOrNull() ?: 0.0
                val usdValue = if (price > 0) "$${String.format("%.2f", balanceNum * price)}" else ""
                val change = if (chart.size >= 2) ((chart.last().price - chart.first().price) / chart.first().price) * 100 else 0.0

                // Portfolio total (EVM only for now)
                val evmWallets = _state.value.wallets.filter { it.chainType == ChainType.EVM }.map { it.address }
                val portfolioTotal = if (price > 0 && wallet.chainType == ChainType.EVM)
                    ethRpc.getTotalPortfolioUsd(evmWallets.take(5), price) else 0.0

                _state.value = _state.value.copy(
                    activeWalletBalance = balance,
                    activeWalletBalanceUsd = usdValue,
                    tokenPrice = price,
                    priceChange24h = change,
                    priceChart = chart,
                    portfolioTotalUsd = portfolioTotal
                )
            } catch (e: Exception) {
                _state.value = _state.value.copy(activeWalletBalance = "0.000000")
            }
        }
    }

    fun loadTokens() {
        val wallet = _state.value.activeWallet ?: return
        if (wallet.chainType != ChainType.EVM) return
        val apiKey = storage.getEtherscanApiKey()
        if (apiKey.isBlank()) return
        viewModelScope.launch {
            val tokens = ethRpc.getErc20Tokens(wallet.address, apiKey)
            _state.value = _state.value.copy(tokens = tokens)
        }
    }

    private fun startBalanceRefresh() {
        balanceRefreshJob?.cancel()
        balanceRefreshJob = viewModelScope.launch {
            while (true) { refreshBalance(); delay(30_000L) }
        }
    }

    private fun startIncomingTxMonitor() {
        incomingTxJob?.cancel()
        incomingTxJob = viewModelScope.launch {
            while (true) {
                delay(60_000L)
                val wallet = _state.value.activeWallet ?: continue
                if (wallet.chainType != ChainType.EVM) continue
                try {
                    val currentBalance = ethRpc.getBalance(wallet.address).toDoubleOrNull() ?: continue
                    val prevBalance = _state.value.activeWalletBalance.toDoubleOrNull() ?: continue
                    if (currentBalance > prevBalance + 0.000001) {
                        val diff = String.format("%.6f", currentBalance - prevBalance)
                        sendIncomingNotification(diff, _state.value.selectedNetwork.symbol)
                        refreshBalance()
                    }
                } catch (e: Exception) {}
            }
        }
    }

    // ── Send transaction ───────────────────────────────────────
    fun estimateGasAndPrice(fromAddress: String, toAddress: String, ethAmount: String) {
        viewModelScope.launch {
            try {
                val gasPrice = ethRpc.getGasPrice()
                val value = ethRpc.ethToWei(ethAmount.ifBlank { "0" })
                val gasLimit = ethRpc.estimateGas(fromAddress, toAddress, value)
                val gasFeeWei = gasPrice * gasLimit
                _state.value = _state.value.copy(
                    gasPrice = "${ethRpc.gasPriceToGwei(gasPrice)} Gwei",
                    estimatedGas = "~${ethRpc.weiToEth(gasFeeWei)} ${_state.value.selectedNetwork.symbol}"
                )
            } catch (e: Exception) { _state.value = _state.value.copy(gasPrice = "N/A", estimatedGas = "N/A") }
        }
    }

    fun sendTransaction(fromWallet: Wallet, toAddress: String, ethAmount: String, onResult: (Boolean, String) -> Unit) {
        if (_state.value.isSending) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isSending = true)
            try {
                val nonce = ethRpc.getNonce(fromWallet.address)
                val gasPrice = ethRpc.getGasPrice()
                val value = ethRpc.ethToWei(ethAmount)
                val chainId = _state.value.selectedNetwork.chainId
                val signedTx = withContext(Dispatchers.Default) {
                    WalletCrypto.signTransaction(fromWallet.privateKey, nonce, gasPrice, BigInteger("21000"), toAddress, value, chainId)
                }
                val result = ethRpc.sendRawTransaction(signedTx)
                if (result.isSuccess) {
                    val hash = result.getOrNull()!!
                    val tx = Transaction(hash = hash, from = fromWallet.address, to = toAddress,
                        valueEth = ethAmount, timestamp = System.currentTimeMillis(),
                        status = TxStatus.PENDING, isOutgoing = true,
                        networkName = _state.value.selectedNetwork.name)
                    val txList = (storage.loadTransactions(fromWallet.id) + tx).take(50)
                    storage.saveTransactions(fromWallet.id, txList)
                    _state.value = _state.value.copy(isSending = false, transactions = txList)
                    sendTxNotification(hash, ethAmount, _state.value.selectedNetwork.symbol)
                    onResult(true, hash)
                    refreshBalance()
                } else {
                    _state.value = _state.value.copy(isSending = false)
                    onResult(false, result.exceptionOrNull()?.message ?: "Failed")
                }
            } catch (e: Exception) {
                _state.value = _state.value.copy(isSending = false)
                onResult(false, e.message ?: "Unknown error")
            }
        }
    }

    fun loadTransactions(walletId: String) {
        _state.value = _state.value.copy(transactions = storage.loadTransactions(walletId))
    }

    // ── Network ────────────────────────────────────────────────
    fun setNetwork(network: NetworkConfig) {
        storage.saveSelectedNetwork(network.name)
        storage.saveRpcUrl(network.rpcUrl)
        if (network.chainType == ChainType.SOLANA) {
            val helius = storage.getHeliusRpcUrl()
            solRpc.updateRpcUrl(if (helius.isNotBlank()) helius else network.rpcUrl)
        } else {
            ethRpc.updateRpcUrl(network.rpcUrl)
        }
        _state.value = _state.value.copy(selectedNetwork = network, rpcUrl = network.rpcUrl,
            activeWalletBalance = "Loading...", activeWalletBalanceUsd = "", priceChart = emptyList())
        refreshBalance()
    }

    fun setCustomRpcUrl(url: String, chainId: Long, symbol: String, name: String) {
        val custom = NetworkConfig(name = name.ifBlank { "Custom" }, rpcUrl = url,
            chainId = chainId, symbol = symbol.ifBlank { "ETH" }, explorerUrl = "", colorHex = "#FFFFFF")
        storage.saveRpcUrl(url); storage.saveSelectedNetwork(custom.name)
        ethRpc.updateRpcUrl(url)
        _state.value = _state.value.copy(selectedNetwork = custom, rpcUrl = url)
        refreshBalance()
    }

    // ── API keys ───────────────────────────────────────────────
    fun saveEtherscanKey(key: String) {
        storage.saveEtherscanApiKey(key)
        _state.value = _state.value.copy(etherscanApiKey = key, successMessage = "Etherscan API key saved!")
        loadTokens()
    }

    fun saveHeliusRpc(url: String) {
        storage.saveHeliusRpcUrl(url)
        solRpc.updateRpcUrl(url)
        _state.value = _state.value.copy(heliusRpcUrl = url, successMessage = "Helius RPC saved!")
        if (_state.value.chainMode == ChainType.SOLANA) refreshBalance()
    }

    // ── Address book ───────────────────────────────────────────
    fun addAddressBookEntry(name: String, address: String) {
        val book = _state.value.addressBook.toMutableMap().also { it[address] = name }
        storage.saveAddressBook(book); _state.value = _state.value.copy(addressBook = book)
    }
    fun removeAddressBookEntry(address: String) {
        val book = _state.value.addressBook.toMutableMap().also { it.remove(address) }
        storage.saveAddressBook(book); _state.value = _state.value.copy(addressBook = book)
    }

    // ── Settings ───────────────────────────────────────────────
    fun setAutoLockMinutes(minutes: Int) {
        storage.setAutoLockMinutes(minutes)
        _state.value = _state.value.copy(autoLockMinutes = minutes); resetAutoLock()
    }
    fun setOledMode(enabled: Boolean) {
        storage.setOledMode(enabled); _state.value = _state.value.copy(isOledMode = enabled)
    }
    fun setThemeColor(tag: String) {
        storage.saveThemeColor(tag); _state.value = _state.value.copy(themeColor = tag)
    }

    // ── Export ─────────────────────────────────────────────────
    fun exportWalletsToFile(): String {
        val wallets = _state.value.wallets
        val sb = StringBuilder()
        sb.appendLine("EVM Wallet Export - ${java.util.Date()}")
        sb.appendLine("Total: ${wallets.size} wallets")
        sb.appendLine("=".repeat(60))
        wallets.forEach { w ->
            sb.appendLine("${w.numberFormatted} [${w.chainType}] | ${w.name}")
            sb.appendLine("Address: ${w.address}")
            sb.appendLine("Private Key: ${w.privateKey}")
            sb.appendLine("-".repeat(60))
        }
        val file = java.io.File(context.getExternalFilesDir(null), "wallets_export_${System.currentTimeMillis()}.txt")
        file.writeText(sb.toString())
        return file.absolutePath
    }

    // ── Notifications ──────────────────────────────────────────
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel("wallet_tx", "Transactions", NotificationManager.IMPORTANCE_DEFAULT))
        }
    }
    private fun sendTxNotification(hash: String, amount: String, symbol: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(System.currentTimeMillis().toInt(), NotificationCompat.Builder(context, "wallet_tx")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Transaction Sent ✅")
            .setContentText("$amount $symbol | ${hash.take(12)}...")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT).build())
    }
    private fun sendIncomingNotification(amount: String, symbol: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(System.currentTimeMillis().toInt(), NotificationCompat.Builder(context, "wallet_tx")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("💰 Incoming Transaction!")
            .setContentText("+$amount $symbol received")
            .setPriority(NotificationCompat.PRIORITY_HIGH).build())
    }

    fun clearError() = run { _state.value = _state.value.copy(error = null) }
    fun clearSuccess() = run { _state.value = _state.value.copy(successMessage = null) }
}
