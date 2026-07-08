package com.walletgen.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.walletgen.app.*

class WalletStorage(context: Context) {

    private val gson = Gson()
    private val prefs: SharedPreferences

    init {
        val masterKey = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        prefs = try {
            EncryptedSharedPreferences.create(
                context, "wallet_secure_prefs_v2", masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            context.getSharedPreferences("wallet_prefs_fallback", Context.MODE_PRIVATE)
        }
    }

    // ── Wallets ────────────────────────────────────────────────
    fun saveWallets(wallets: List<Wallet>) = prefs.edit().putString("wallets", gson.toJson(wallets)).apply()
    fun loadWallets(): List<Wallet> {
        val json = prefs.getString("wallets", null) ?: return emptyList()
        return try { gson.fromJson(json, object : TypeToken<List<Wallet>>() {}.type) ?: emptyList() }
        catch (e: Exception) { emptyList() }
    }
    fun removeWallet(walletId: String) = saveWallets(loadWallets().filter { it.id != walletId })
    fun setActiveWalletId(id: String) = prefs.edit().putString("active_wallet_id", id).apply()
    fun getActiveWalletId(): String? = prefs.getString("active_wallet_id", null)

    // ── PIN ────────────────────────────────────────────────────
    fun savePin(pin: String) = prefs.edit().putString("user_pin", pin).apply()
    fun getPin(): String? = prefs.getString("user_pin", null)
    fun hasPin(): Boolean = !getPin().isNullOrBlank()
    fun changePin(oldPin: String, newPin: String): Boolean {
        if (oldPin != getPin()) return false
        savePin(newPin); return true
    }

    // ── Network ────────────────────────────────────────────────
    fun saveRpcUrl(url: String) = prefs.edit().putString("rpc_url", url).apply()
    fun getRpcUrl(): String = prefs.getString("rpc_url", Networks.ETHEREUM.rpcUrl) ?: Networks.ETHEREUM.rpcUrl
    fun saveSelectedNetwork(name: String) = prefs.edit().putString("selected_network", name).apply()
    fun getSelectedNetworkName(): String = prefs.getString("selected_network", Networks.ETHEREUM.name) ?: Networks.ETHEREUM.name
    fun saveChainMode(mode: String) = prefs.edit().putString("chain_mode", mode).apply()
    fun getChainMode(): String = prefs.getString("chain_mode", "EVM") ?: "EVM"

    // ── API Keys ───────────────────────────────────────────────
    fun saveEtherscanApiKey(key: String) = prefs.edit().putString("etherscan_api_key", key).apply()
    fun getEtherscanApiKey(): String = prefs.getString("etherscan_api_key", "") ?: ""
    fun saveHeliusRpcUrl(url: String) = prefs.edit().putString("helius_rpc_url", url).apply()
    fun getHeliusRpcUrl(): String = prefs.getString("helius_rpc_url", "") ?: ""

    // ── Address book ───────────────────────────────────────────
    fun saveAddressBook(entries: Map<String, String>) = prefs.edit().putString("address_book", gson.toJson(entries)).apply()
    fun loadAddressBook(): Map<String, String> {
        val json = prefs.getString("address_book", null) ?: return emptyMap()
        return try { gson.fromJson(json, object : TypeToken<Map<String, String>>() {}.type) ?: emptyMap() }
        catch (e: Exception) { emptyMap() }
    }

    // ── Transactions ───────────────────────────────────────────
    fun saveTransactions(walletId: String, txList: List<Transaction>) =
        prefs.edit().putString("tx_$walletId", gson.toJson(txList)).apply()
    fun loadTransactions(walletId: String): List<Transaction> {
        val json = prefs.getString("tx_$walletId", null) ?: return emptyList()
        return try { gson.fromJson(json, object : TypeToken<List<Transaction>>() {}.type) ?: emptyList() }
        catch (e: Exception) { emptyList() }
    }

    // ── Wallet groups ──────────────────────────────────────────
    fun saveGroups(groups: List<WalletGroup>) = prefs.edit().putString("wallet_groups", gson.toJson(groups)).apply()
    fun loadGroups(): List<WalletGroup> {
        val json = prefs.getString("wallet_groups", null) ?: return listOf(WalletGroup("default", "My Wallets"))
        return try { gson.fromJson(json, object : TypeToken<List<WalletGroup>>() {}.type) ?: listOf(WalletGroup("default", "My Wallets")) }
        catch (e: Exception) { listOf(WalletGroup("default", "My Wallets")) }
    }

    // ── Settings ───────────────────────────────────────────────
    fun setBiometricEnabled(enabled: Boolean) = prefs.edit().putBoolean("biometric_enabled", enabled).apply()
    fun isBiometricEnabled(): Boolean = prefs.getBoolean("biometric_enabled", false)
    fun setAutoLockMinutes(minutes: Int) = prefs.edit().putInt("auto_lock_minutes", minutes).apply()
    fun getAutoLockMinutes(): Int = prefs.getInt("auto_lock_minutes", 5)
    fun setOledMode(enabled: Boolean) = prefs.edit().putBoolean("oled_mode", enabled).apply()
    fun isOledMode(): Boolean = prefs.getBoolean("oled_mode", false)
    fun saveThemeColor(tag: String) = prefs.edit().putString("theme_color", tag).apply()
    fun getThemeColor(): String = prefs.getString("theme_color", "GREEN") ?: "GREEN"
}
