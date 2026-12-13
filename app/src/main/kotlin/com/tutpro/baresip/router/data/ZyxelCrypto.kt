package com.tutpro.baresip.router.data

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object ZyxelCrypto {
    // Publicly documented Zyxel PX5311 / AOT5221ZY / AOT5222ZY / PMG5617 config backup key
    const val DEFAULT_KEY = "EwhJaD44DfprDOs7OXx9jzAtLg5PKtD8"
    private val SALTED_HEADER = "Salted__".toByteArray(Charsets.US_ASCII)

    fun isEncryptedConfig(bytes: ByteArray): Boolean {
        if (bytes.size <= 16) return false
        for (i in SALTED_HEADER.indices) {
            if (bytes[i] != SALTED_HEADER[i]) return false
        }
        return true
    }

    /**
     * Replicates OpenSSL `aes-256-cbc -md MD5 -k <key> -d` using EVP_BytesToKey(MD5, count=1).
     */
    fun decryptConfig(encrypted: ByteArray, key: String = DEFAULT_KEY): String {
        require(isEncryptedConfig(encrypted)) { "Config bytes missing OpenSSL Salted__ header" }
        val salt = encrypted.copyOfRange(8, 16)
        val ciphertext = encrypted.copyOfRange(16, encrypted.size)
        val (aesKey, iv) = deriveKeyAndIvMd5(key.toByteArray(Charsets.UTF_8), salt)

        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKey, "AES"), IvParameterSpec(iv))
        val plain = cipher.doFinal(ciphertext)
        val xml = plain.toString(Charsets.UTF_8)
        if (!xml.trimStart().startsWith("<?xml")) {
            throw IllegalStateException("Decrypted router config does not start with <?xml")
        }
        return xml
    }

    /**
     * Replicates OpenSSL `aes-256-cbc -md MD5 -k <key> -e` with a random 8-byte salt.
     */
    fun encryptConfig(xml: String, key: String = DEFAULT_KEY, saltOverride: ByteArray? = null): ByteArray {
        val salt = saltOverride ?: ByteArray(8).also { SecureRandom().nextBytes(it) }
        require(salt.size == 8) { "Salt must be 8 bytes" }
        val (aesKey, iv) = deriveKeyAndIvMd5(key.toByteArray(Charsets.UTF_8), salt)

        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"), IvParameterSpec(iv))
        val ciphertext = cipher.doFinal(xml.toByteArray(Charsets.UTF_8))

        return ByteArray(SALTED_HEADER.size + salt.size + ciphertext.size).apply {
            System.arraycopy(SALTED_HEADER, 0, this, 0, SALTED_HEADER.size)
            System.arraycopy(salt, 0, this, SALTED_HEADER.size, salt.size)
            System.arraycopy(ciphertext, 0, this, SALTED_HEADER.size + salt.size, ciphertext.size)
        }
    }

    private fun deriveKeyAndIvMd5(password: ByteArray, salt: ByteArray): Pair<ByteArray, ByteArray> {
        val md5 = MessageDigest.getInstance("MD5")
        val derived = ByteArray(48) // 32-byte AES-256 key + 16-byte IV
        var offset = 0
        var prev: ByteArray? = null

        while (offset < derived.size) {
            md5.reset()
            if (prev != null) md5.update(prev)
            md5.update(password)
            md5.update(salt)
            val block = md5.digest()
            val copyLen = minOf(block.size, derived.size - offset)
            System.arraycopy(block, 0, derived, offset, copyLen)
            offset += copyLen
            prev = block
        }

        val aesKey = derived.copyOfRange(0, 32)
        val iv = derived.copyOfRange(32, 48)
        return aesKey to iv
    }
}
