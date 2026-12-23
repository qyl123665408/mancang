package com.mancang.shelf.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockHasherTest {
    @Test
    fun passwordRulesOnlyAllowFourToEightDigits() {
        assertTrue(AppLockHasher.isValidPassword("1234"))
        assertTrue(AppLockHasher.isValidPassword("12345678"))
        assertFalse(AppLockHasher.isValidPassword("123"))
        assertFalse(AppLockHasher.isValidPassword("123456789"))
        assertFalse(AppLockHasher.isValidPassword("12a4"))
        assertFalse(AppLockHasher.isValidPassword("12 4"))
        assertFalse(AppLockHasher.isValidPassword(""))
    }

    @Test
    fun recordVerifiesCorrectPasswordAndRejectsWrongOne() {
        val (salt, hash) = AppLockHasher.createRecord("2580")
        assertTrue(AppLockHasher.verify("2580", salt, hash))
        assertFalse(AppLockHasher.verify("2581", salt, hash))
        assertFalse(AppLockHasher.verify("258", salt, hash))
        assertFalse(AppLockHasher.verify("2580", salt, "not-a-valid-hash"))
        assertFalse(AppLockHasher.verify("2580", "%%%", hash))
    }

    @Test
    fun samePasswordWithDifferentSaltProducesDifferentHash() {
        val a = AppLockHasher.createRecord("2580")
        val b = AppLockHasher.createRecord("2580")
        assertNotEquals(a.first, b.first)
        assertNotEquals(a.second, b.second)
        assertTrue(AppLockHasher.verify("2580", a.first, a.second))
        assertTrue(AppLockHasher.verify("2580", b.first, b.second))
        // 用 a 的盐与 b 的哈希不能通过
        assertFalse(AppLockHasher.verify("2580", a.first, b.second))
    }

    @Test
    fun storedRecordNeverContainsPlainPassword() {
        val (salt, hash) = AppLockHasher.createRecord("864209")
        assertFalse(salt.contains("864209"))
        assertFalse(hash.contains("864209"))
        assertTrue(AppLockHasher.decode(salt)?.size == AppLockHasher.SALT_BYTES)
        assertTrue((AppLockHasher.decode(hash)?.size ?: 0) == AppLockHasher.KEY_BITS / 8)
    }
}