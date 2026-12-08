package com.web1n.mijiaprinterpro.protocol

import java.math.BigInteger
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

class DhAesSession private constructor(private var key: ByteArray) {
    fun encrypt(data: ByteArray): ByteArray {
        return crypt(data, Cipher.ENCRYPT_MODE)
    }

    fun decrypt(data: ByteArray): ByteArray {
        return crypt(data, Cipher.DECRYPT_MODE)
    }

    fun clear() {
        key.fill(0)
        key = ByteArray(0)
    }

    private fun crypt(data: ByteArray, mode: Int): ByteArray {
        check(key.size == 16) { "Printer session is closed" }
        val paddedSize = ((data.size + 15) / 16) * 16
        val padded = data.copyOf(paddedSize)
        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(mode, SecretKeySpec(key, "AES"))
        return cipher.doFinal(padded)
    }

    companion object {
        fun fromServerHello(body: ByteArray): Pair<DhAesSession, ByteArray> {
            require(body.size == 36) { "Unexpected printer DH hello size: ${body.size}" }
            val g = parseAsciiHex(trimZeroTail(body.copyOfRange(0, 4)))
            val pBytes = body.copyOfRange(4, 20)
            val p = parseAsciiHex(pBytes)
            val ra = parseAsciiHex(body.copyOfRange(20, 36))
            require(p > BigInteger.valueOf(3) && g > BigInteger.ZERO && ra > BigInteger.ZERO) {
                "Invalid printer DH parameters"
            }

            val random = SecureRandom()
            val exponent = BigInteger(p.bitLength(), random)
                .mod(p.subtract(BigInteger.valueOf(3)))
                .add(BigInteger.TWO)
            val rb = g.modPow(exponent, p).toString(16).uppercase()
            val rbAscii = rb.padStart(16, '0').take(16).toByteArray(Charsets.US_ASCII)
            val shared = ra.modPow(exponent, p).toString(16).uppercase()
            val key = shared.toByteArray(Charsets.US_ASCII).copyOf(16)

            val session = DhAesSession(key)
            val encryptedP = session.encrypt(pBytes).copyOf(16)
            return session to (rbAscii + encryptedP)
        }

        private fun parseAsciiHex(bytes: ByteArray): BigInteger {
            return BigInteger(String(bytes, Charsets.US_ASCII).trim(), 16)
        }

        private fun trimZeroTail(bytes: ByteArray): ByteArray {
            val terminator = bytes.indexOf(0)
            val end = if (terminator < 0) {
                bytes.size
            } else {
                terminator
            }
            return bytes.copyOf(end)
        }
    }
}
