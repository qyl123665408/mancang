package com.mancang.shelf.data

import java.security.MessageDigest

/**
 * 章节内容摘要：把按最终页序排列的每张图片 SHA-256（十六进制）拼起来再做一次 SHA-256。
 * 用于「图片内容与顺序完全相同」的章节查重，批量导入与外部分享/插入共用同一算法。
 */
object ChapterContentDigest {
    fun combine(fileSha256Hex: List<String>): String {
        val md = MessageDigest.getInstance("SHA-256")
        for (h in fileSha256Hex) {
            md.update(h.toByteArray(Charsets.UTF_8))
            md.update('\n'.code.toByte())
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}