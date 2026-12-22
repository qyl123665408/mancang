package com.mancang.shelf.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2.1 批量导入纯规则单测：文件分类、章节编号排序、压缩包路径安全与层级判断。 */
class ImportRulesTest {

    @Test
    fun rootFileClassification() {
        assertEquals(ImportRules.FileRole.COVER_CANDIDATE, ImportRules.classifyRootFile("封面.jpg"))
        assertEquals(ImportRules.FileRole.COVER_CANDIDATE, ImportRules.classifyRootFile("cover.PNG"))
        assertEquals(ImportRules.FileRole.DETAIL_CANDIDATE, ImportRules.classifyRootFile("详情图.webp"))
        assertEquals(ImportRules.FileRole.DETAIL_CANDIDATE, ImportRules.classifyRootFile("detail.jpeg"))
        assertEquals(ImportRules.FileRole.DESCRIPTION, ImportRules.classifyRootFile("简介.txt"))
        assertEquals(ImportRules.FileRole.DESCRIPTION, ImportRules.classifyRootFile("description.txt"))
        assertEquals(ImportRules.FileRole.IMAGE, ImportRules.classifyRootFile("page1.png"))
        assertEquals(ImportRules.FileRole.UNSUPPORTED_IMAGE, ImportRules.classifyRootFile("anim.gif"))
        assertEquals(ImportRules.FileRole.ARCHIVE, ImportRules.classifyRootFile("pack.zip"))
        assertEquals(ImportRules.FileRole.HIDDEN, ImportRules.classifyRootFile(".nomedia"))
        assertEquals(ImportRules.FileRole.IGNORE, ImportRules.classifyRootFile("Thumbs.db"))
        assertEquals(ImportRules.FileRole.IGNORE, ImportRules.classifyRootFile("readme.txt"))
    }

    @Test
    fun chapterFileClassification() {
        assertEquals(ImportRules.FileRole.IMAGE, ImportRules.classifyChapterFile("01.jpg"))
        assertEquals(ImportRules.FileRole.UNSUPPORTED_IMAGE, ImportRules.classifyChapterFile("x.bmp"))
        assertEquals(ImportRules.FileRole.ARCHIVE, ImportRules.classifyChapterFile("extra.zip"))
        assertEquals(ImportRules.FileRole.HIDDEN, ImportRules.classifyChapterFile(".DS_Store"))
        assertEquals(ImportRules.FileRole.HIDDEN, ImportRules.classifyChapterFile("__MACOSX"))
        assertEquals(ImportRules.FileRole.IGNORE, ImportRules.classifyChapterFile("说明.txt"))
    }

    @Test
    fun chapterNumberParsing() {
        assertEquals(12, ImportRules.chapterNumber("第12话"))
        assertEquals(12, ImportRules.chapterNumber("第十二话"))
        assertEquals(1, ImportRules.chapterNumber("第一话 上"))
        assertEquals(3, ImportRules.chapterNumber("第3章 重逢"))
        assertEquals(1, ImportRules.chapterNumber("01 起始"))
        assertEquals(12, ImportRules.chapterNumber("Ch.12"))
        assertEquals(101, ImportRules.parseChineseNumber("一百零一"))
        assertEquals(20, ImportRules.parseChineseNumber("二十"))
        assertNull(ImportRules.chapterNumber("序章"))
        assertNull(ImportRules.chapterNumber("番外1"))
        assertNull(ImportRules.chapterNumber("后记"))
    }

    @Test
    fun chapterSortingPutsNumberedFirstThenUnnumbered() {
        val sorted = listOf("番外", "第3话", "序章", "第1话", "第10话", "第2话", "第2话 特别篇")
            .sortedWith { a, b -> ImportRules.compareChapterNames(a, b) }
        assertEquals(listOf("第1话", "第2话", "第2话 特别篇", "第3话", "第10话", "序章", "番外"), sorted)
    }

    @Test
    fun duplicateChapterNamesDetectsSameNumberAndSameName() {
        val dup = ImportRules.duplicateChapterNames(listOf("第二话", "第2话", "第一话", "番外", "番外"))
        assertTrue(dup.contains("第二话"))
        assertTrue(dup.contains("第2话"))
        assertTrue(dup.contains("番外"))
        assertFalse(dup.contains("第一话"))
    }

    @Test
    fun zipPathNormalizationRejectsUnsafePaths() {
        assertNull(ImportRules.normalizeZipPath("../evil.jpg"))
        assertNull(ImportRules.normalizeZipPath("a/../../evil.jpg"))
        assertNull(ImportRules.normalizeZipPath("/etc/passwd"))
        assertNull(ImportRules.normalizeZipPath("C:/Windows/a.jpg"))
        assertNull(ImportRules.normalizeZipPath("   "))
        assertNull(ImportRules.normalizeZipPath("a/\u0000b.jpg"))
        assertEquals("a/b/c.jpg", ImportRules.normalizeZipPath("a\\b\\c.jpg"))
        assertEquals("a/b.jpg", ImportRules.normalizeZipPath("a//b.jpg"))
        assertEquals("ch1/01.jpg", ImportRules.normalizeZipPath("ch1/01.jpg"))
    }

    @Test
    fun nestedArchiveAndDepthDetection() {
        assertTrue(ImportRules.isNestedArchive("inner.zip"))
        assertTrue(ImportRules.isNestedArchive("VOL.CBZ"))
        assertTrue(ImportRules.isNestedArchive("part1.part1.rar"))
        assertTrue(ImportRules.isNestedArchive("scan.z01"))
        assertFalse(ImportRules.isNestedArchive("page01.jpg"))
        assertEquals(1, ImportRules.depthOf("cover.jpg"))
        assertEquals(2, ImportRules.depthOf("第1话/01.jpg"))
        assertEquals(3, ImportRules.depthOf("outer/第1话/01.jpg"))
    }

    @Test
    fun chapterZipTopLevelFoldersDetectMultiChapterCollections() {
        assertEquals(emptyList<String>(), ImportRules.topLevelImageFolders(listOf("01.jpg", "02.png")))
        assertEquals(listOf("第1话"), ImportRules.topLevelImageFolders(listOf("封面.jpg", "第1话/01.jpg", "第1话/02.jpg")))
        assertEquals(listOf("第1话"), ImportRules.topLevelImageFolders(listOf("第1话/上/01.jpg")))
        assertEquals(listOf("第1话", "第2话"), ImportRules.topLevelImageFolders(listOf("第1话/01.jpg", "第2话/01.jpg")))
        assertEquals(listOf("第1话"), ImportRules.topLevelImageFolders(listOf("第1话/01.jpg", ".hidden/02.jpg", "__MACOSX/._03.jpg")))
    }
}