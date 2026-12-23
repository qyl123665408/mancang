package com.mancang.shelf.util

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * 3.3 应用锁密码哈希（纯 JVM，可单测）：
 *  - 密码规则：4～8 位数字；
 *  - 加盐 PBKDF2-HMAC-SHA256（120000 次迭代，256 位），只保存盐与哈希，不保存明文；
 *  - 校验使用 MessageDigest.isEqual 常量时间比较。
 */
object AppLockHasher {
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 8
    const val ITERATIONS = 120_000
    const val KEY_BITS = 256
    const val SALT_BYTES = 16
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"

    fun isValidPassword(password: String): Boolean =
        password.length in MIN_LENGTH..MAX_LENGTH && password.all { it in '0'..'9' }

    fun newSalt(): ByteArray = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }

    fun hash(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    fun decode(text: String): ByteArray? = runCatching { Base64.getDecoder().decode(text) }.getOrNull()

    /** 生成一组可直接持久化的 (saltBase64, hashBase64)。 */
    fun createRecord(password: String): Pair<String, String> {
        val salt = newSalt()
        return encode(salt) to encode(hash(password, salt))
    }

    fun verify(password: String, saltB64: String, expectedHashB64: String): Boolean {
        if (!isValidPassword(password)) return false
        val salt = decode(saltB64) ?: return false
        val expected = decode(expectedHashB64) ?: return false
        val actual = hash(password, salt)
        return MessageDigest.isEqual(actual, expected)
    }
}