package com.walletgen.app.crypto

import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import java.security.SecureRandom

object SolanaCrypto {

    // ── Base58 alphabet ────────────────────────────────────────
    private const val ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
    private val ALPHABET_MAP = ALPHABET.mapIndexed { i, c -> c to i }.toMap()

    // ── Generate keypair ───────────────────────────────────────
    fun generateKeypair(): Pair<String, String> {
        val privateKeyBytes = ByteArray(32)
        SecureRandom().nextBytes(privateKeyBytes)
        val privateKeyParams = Ed25519PrivateKeyParameters(privateKeyBytes, 0)
        val publicKeyParams = privateKeyParams.generatePublicKey() as Ed25519PublicKeyParameters
        val publicKeyBytes = publicKeyParams.encoded

        // Solana private key is 64 bytes (private + public)
        val fullPrivateKey = privateKeyBytes + publicKeyBytes
        return Pair(
            encodeBase58(fullPrivateKey),   // private key (64 bytes base58)
            encodeBase58(publicKeyBytes)     // public address (32 bytes base58)
        )
    }

    // ── Import from private key ────────────────────────────────
    fun importFromPrivateKey(base58Key: String): Pair<String, String>? {
        return try {
            val keyBytes = decodeBase58(base58Key)
            val privateBytes = when (keyBytes.size) {
                64 -> keyBytes.take(32).toByteArray()  // full keypair
                32 -> keyBytes                          // just private key
                else -> return null
            }
            val privateKeyParams = Ed25519PrivateKeyParameters(privateBytes, 0)
            val publicKeyParams = privateKeyParams.generatePublicKey() as Ed25519PublicKeyParameters
            val publicKeyBytes = publicKeyParams.encoded
            val fullPrivateKey = privateBytes + publicKeyBytes
            Pair(encodeBase58(fullPrivateKey), encodeBase58(publicKeyBytes))
        } catch (e: Exception) { null }
    }

    // ── Validate address ───────────────────────────────────────
    fun isValidAddress(address: String): Boolean {
        return try {
            val bytes = decodeBase58(address)
            bytes.size == 32
        } catch (e: Exception) { false }
    }

    // ── Base58 encode ──────────────────────────────────────────
    fun encodeBase58(input: ByteArray): String {
        if (input.isEmpty()) return ""
        var num = java.math.BigInteger(1, input)
        val sb = StringBuilder()
        val base = java.math.BigInteger.valueOf(58)
        while (num > java.math.BigInteger.ZERO) {
            val (quotient, remainder) = num.divideAndRemainder(base)
            sb.append(ALPHABET[remainder.toInt()])
            num = quotient
        }
        // Add leading '1's for leading zero bytes
        for (byte in input) {
            if (byte == 0.toByte()) sb.append('1') else break
        }
        return sb.reverse().toString()
    }

    // ── Base58 decode ──────────────────────────────────────────
    fun decodeBase58(input: String): ByteArray {
        var num = java.math.BigInteger.ZERO
        val base = java.math.BigInteger.valueOf(58)
        for (char in input) {
            val value = ALPHABET_MAP[char] ?: throw IllegalArgumentException("Invalid Base58 char: $char")
            num = num.multiply(base).add(java.math.BigInteger.valueOf(value.toLong()))
        }
        val bytes = num.toByteArray()
        // Remove sign byte if present
        val result = if (bytes[0] == 0.toByte()) bytes.drop(1).toByteArray() else bytes
        // Add leading zeros
        val leadingZeros = input.takeWhile { it == '1' }.length
        return ByteArray(leadingZeros) + result
    }
}
