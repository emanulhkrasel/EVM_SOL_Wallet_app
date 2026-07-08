package com.walletgen.app.crypto

import org.bouncycastle.crypto.digests.KeccakDigest
import java.math.BigInteger
import java.security.SecureRandom

object WalletCrypto {

    private val P = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEFFFFFC2F", 16)
    private val N = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141", 16)
    private val Gx = BigInteger("79BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798", 16)
    private val Gy = BigInteger("483ADA7726A3C4655DA4FBFC0E1108A8FD17B448A68554199C47D08FFB10D4B8", 16)
    private val rng = SecureRandom()

    fun generateSecurePrivateKey(): String {
        while (true) {
            val bytes = ByteArray(32)
            rng.nextBytes(bytes)
            val k = BigInteger(1, bytes)
            if (k > BigInteger.ZERO && k < N) return "0x" + bytes.toHex()
        }
    }

    fun privateKeyToAddress(privateKeyHex: String): String {
        val hex = privateKeyHex.removePrefix("0x").padStart(64, '0')
        val k = BigInteger(hex, 16)
        val (px, py) = pointMultiply(k, Gx, Gy)
        val pubKeyBytes = px!!.toBytes32() + py!!.toBytes32()
        val hash = keccak256(pubKeyBytes)
        val addressBytes = hash.drop(12).toByteArray()
        return eip55Checksum("0x" + addressBytes.toHex())
    }

    fun privateKeyToPublicKey(privateKeyHex: String): String {
        val hex = privateKeyHex.removePrefix("0x").padStart(64, '0')
        val k = BigInteger(hex, 16)
        val (px, py) = pointMultiply(k, Gx, Gy)
        return "0x04" + px!!.toBytes32().toHex() + py!!.toBytes32().toHex()
    }

    fun validatePrivateKey(privateKeyHex: String): Pair<Boolean, String> {
        val hex = privateKeyHex.removePrefix("0x")
        if (hex.length != 64) return false to "Must be 64 hex characters"
        return try {
            val k = BigInteger(hex, 16)
            if (k <= BigInteger.ZERO || k >= N) false to "Out of valid range"
            else true to "Valid"
        } catch (e: Exception) {
            false to "Invalid hex format"
        }
    }

    fun eip55Checksum(address: String): String {
        val addr = address.lowercase().removePrefix("0x")
        val hashHex = keccak256(addr.toByteArray()).toHex()
        val result = StringBuilder("0x")
        addr.forEachIndexed { i, c ->
            result.append(
                if (c in '0'..'9') c
                else if (hashHex[i].digitToInt(16) >= 8) c.uppercaseChar()
                else c.lowercaseChar()
            )
        }
        return result.toString()
    }

    fun keccak256(input: ByteArray): ByteArray {
        val digest = KeccakDigest(256)
        digest.update(input, 0, input.size)
        val out = ByteArray(32)
        digest.doFinal(out, 0)
        return out
    }

    // ── RLP encoding for transaction signing ──────────────────────

    fun signTransaction(
        privateKeyHex: String,
        nonce: Long,
        gasPrice: BigInteger,
        gasLimit: BigInteger,
        to: String,
        value: BigInteger,
        data: ByteArray = ByteArray(0),
        chainId: Long
    ): String {
        val privKeyHex = privateKeyHex.removePrefix("0x")
        val privateKeyInt = BigInteger(privKeyHex, 16)

        // RLP encode for signing (EIP-155)
        val rlpList = listOf(
            rlpEncode(BigInteger.valueOf(nonce)),
            rlpEncode(gasPrice),
            rlpEncode(gasLimit),
            rlpEncodeAddress(to),
            rlpEncode(value),
            rlpEncodeBytes(data),
            rlpEncode(BigInteger.valueOf(chainId)),
            rlpEncodeBytes(ByteArray(0)),
            rlpEncodeBytes(ByteArray(0))
        )
        val encoded = rlpEncodeList(rlpList)
        val hash = keccak256(encoded)

        // Sign
        val (r, s, v) = ecdsaSign(hash, privateKeyInt, chainId)

        // RLP encode signed transaction
        val signedRlp = listOf(
            rlpEncode(BigInteger.valueOf(nonce)),
            rlpEncode(gasPrice),
            rlpEncode(gasLimit),
            rlpEncodeAddress(to),
            rlpEncode(value),
            rlpEncodeBytes(data),
            rlpEncode(v),
            rlpEncodeBytes(r),
            rlpEncodeBytes(s)
        )
        return "0x" + rlpEncodeList(signedRlp).toHex()
    }

    private fun ecdsaSign(hash: ByteArray, privateKey: BigInteger, chainId: Long): Triple<ByteArray, ByteArray, BigInteger> {
        val hashInt = BigInteger(1, hash)
        var recId = -1
        var r: BigInteger
        var s: BigInteger

        while (true) {
            val k = generateK(hash, privateKey)
            val (kx, _) = pointMultiply(k, Gx, Gy)
            r = kx!!.mod(N)
            if (r == BigInteger.ZERO) continue
            val kInv = k.modInverse(N)
            s = (kInv * (hashInt + r * privateKey)).mod(N)
            if (s == BigInteger.ZERO) continue
            // Normalize s
            val sNorm = if (s > N.shiftRight(1)) N - s else s

            // Find recovery id
            val (rx, ry) = pointMultiply(k, Gx, Gy)
            recId = if (rx!!.mod(N) == r) {
                if (ry!!.testBit(0)) 1 else 0
            } else {
                if (ry!!.testBit(0)) 3 else 2
            }
            s = sNorm
            break
        }

        val v = BigInteger.valueOf(recId + 35L + chainId * 2)
        return Triple(
            r.toBytes32(),
            s.toBytes32(),
            v
        )
    }

    private fun generateK(hash: ByteArray, privateKey: BigInteger): BigInteger {
        // RFC 6979 simplified - use random k for now
        while (true) {
            val bytes = ByteArray(32)
            rng.nextBytes(bytes)
            val k = BigInteger(1, bytes)
            if (k > BigInteger.ONE && k < N) return k
        }
    }

    // ── Elliptic curve math ────────────────────────────────────────

    private fun pointAdd(
        px: BigInteger?, py: BigInteger?,
        qx: BigInteger?, qy: BigInteger?
    ): Pair<BigInteger?, BigInteger?> {
        if (px == null) return qx to qy
        if (qx == null) return px to py
        val s: BigInteger = if (px == qx) {
            if (py == qy) (BigInteger.valueOf(3) * px * px * (BigInteger.TWO * py!!).modInverse(P)).mod(P)
            else return null to null
        } else {
            ((qy!! - py!!) * (qx - px).modInverse(P)).mod(P)
        }
        val rx = (s * s - px - qx).mod(P)
        val ry = (s * (px - rx) - py!!).mod(P)
        return rx to ry
    }

    private fun pointMultiply(k: BigInteger, px: BigInteger, py: BigInteger): Pair<BigInteger?, BigInteger?> {
        if (k == BigInteger.ZERO) return null to null
        if (k == BigInteger.ONE) return px to py
        return if (k.testBit(0)) {
            val (rx, ry) = pointMultiply(k.shiftRight(1), px, py)
            val (dx, dy) = pointAdd(rx, ry, rx, ry)
            pointAdd(dx, dy, px, py)
        } else {
            val (rx, ry) = pointMultiply(k.shiftRight(1), px, py)
            pointAdd(rx, ry, rx, ry)
        }
    }

    // ── RLP helpers ────────────────────────────────────────────────

    private fun rlpEncode(value: BigInteger): ByteArray {
        if (value == BigInteger.ZERO) return byteArrayOf(0x80.toByte())
        val bytes = value.toByteArray().let {
            if (it[0] == 0.toByte() && it.size > 1) it.drop(1).toByteArray() else it
        }
        return rlpEncodeBytes(bytes)
    }

    private fun rlpEncodeBytes(bytes: ByteArray): ByteArray {
        return when {
            bytes.isEmpty() -> byteArrayOf(0x80.toByte())
            bytes.size == 1 && bytes[0].toInt() and 0xFF < 0x80 -> bytes
            bytes.size <= 55 -> byteArrayOf((0x80 + bytes.size).toByte()) + bytes
            else -> {
                val lenBytes = bytes.size.toByteArray()
                byteArrayOf((0xB7 + lenBytes.size).toByte()) + lenBytes + bytes
            }
        }
    }

    private fun rlpEncodeAddress(address: String): ByteArray {
        val bytes = address.removePrefix("0x").hexToBytes()
        return byteArrayOf((0x80 + bytes.size).toByte()) + bytes
    }

    private fun rlpEncodeList(items: List<ByteArray>): ByteArray {
        val combined = items.fold(ByteArray(0)) { acc, b -> acc + b }
        return when {
            combined.size <= 55 -> byteArrayOf((0xC0 + combined.size).toByte()) + combined
            else -> {
                val lenBytes = combined.size.toByteArray()
                byteArrayOf((0xF7 + lenBytes.size).toByte()) + lenBytes + combined
            }
        }
    }

    private fun Int.toByteArray(): ByteArray {
        var n = this
        val bytes = mutableListOf<Byte>()
        while (n > 0) { bytes.add(0, (n and 0xFF).toByte()); n = n shr 8 }
        return bytes.toByteArray()
    }

    // ── Utility extensions ─────────────────────────────────────────

    fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
    private fun List<Byte>.toByteArray() = ByteArray(size) { this[it] }
    private fun BigInteger.toBytes32(): ByteArray {
        val raw = toByteArray()
        return when {
            raw.size == 32 -> raw
            raw.size > 32 -> raw.takeLast(32).toByteArray()
            else -> ByteArray(32 - raw.size) + raw
        }
    }
    private fun String.hexToBytes(): ByteArray {
        val s = if (length % 2 != 0) "0$this" else this
        return ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }
}
