package com.mancang.shelf.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** 备份清单的序列化 / 反序列化往返测试与 1.0 → 2.0 兼容性（不依赖 Android 运行时）。 */
class BackupManifestTest {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val sample = BackupManifest(
        exportedAt = 1_800_000_000_000L,
        comics = listOf(
            BackupComic(
                title = "测试漫画",
                description = "简介",
                coverFileName = "cover_abc.jpg",
                detailCoverFileName = "detail_xyz.jpg",
                createdAt = 1_700_000_000_000L,
                inShelf = true,
                shelfAddedAt = 1_700_000_000_500L,
                chapters = listOf(
                    BackupChapter(
                        title = "第一话",
                        createdAt = 1_700_000_000_001L,
                        readState = ReadState.READING,
                        coverMode = ChapterCoverMode.CUSTOM,
                        coverFileName = "chcover_abc.jpg",
                        pages = listOf(
                            BackupPage("p1.png", "01.png", 1080, 1920),
                            BackupPage("p2.png", "02.png", 1080, 1920),
                        ),
                    ),
                    BackupChapter(title = "第二话", readState = ReadState.READ),
                ),
                progress = BackupProgress(
                    chapterIndex = 0,
                    pageIndex = 1,
                    updatedAt = 1_700_000_000_002L,
                    pageOffsetRatio = 0.35f,
                    chapterPercent = 0.42f,
                ),
            )
        ),
    )

    @Test
    fun roundTripKeepsAllFields() {
        val text = json.encodeToString(BackupManifest.serializer(), sample)
        val back = json.decodeFromString(BackupManifest.serializer(), text)
        assertEquals(sample, back)
        assertEquals("mancang", back.app)
        assertEquals(3, back.schema)
        assertEquals(ChapterCoverMode.CUSTOM, back.comics[0].chapters[0].coverMode)
        assertEquals("chcover_abc.jpg", back.comics[0].chapters[0].coverFileName)
        assertEquals(ChapterCoverMode.AUTO_SECOND_LAST, back.comics[0].chapters[1].coverMode)
        assertNull(back.comics[0].chapters[1].coverFileName)
        assertEquals(0.42f, back.comics[0].progress?.chapterPercent)
        assertEquals("detail_xyz.jpg", back.comics[0].detailCoverFileName)
        assertEquals(true, back.comics[0].inShelf)
        assertEquals(1_700_000_000_500L, back.comics[0].shelfAddedAt)
        assertEquals(2, back.comics[0].chapters[0].pages.size)
        assertTrue(back.comics[0].chapters[1].pages.isEmpty())
        assertEquals(ReadState.READING, back.comics[0].chapters[0].readState)
        assertEquals(ReadState.READ, back.comics[0].chapters[1].readState)
        assertEquals("02.png", back.comics[0].chapters[0].pages[1].originalName)
        assertEquals(1, back.comics[0].progress?.pageIndex)
        assertEquals(0.35f, back.comics[0].progress?.pageOffsetRatio)
    }

    @Test
    fun v1ManifestWithoutNewFieldsParsesWithDefaults() {
        // 1.0 导出的 schema = 1 清单：没有详情大图、书架成员、阅读状态、图内位置字段
        val text = """
            {
              "app": "mancang",
              "schema": 1,
              "exportedAt": 1700000000000,
              "comics": [
                {
                  "title": "旧备份漫画",
                  "description": "1.0 简介",
                  "coverFileName": "cover_old.jpg",
                  "createdAt": 1690000000000,
                  "chapters": [
                    {
                      "title": "第 1 话",
                      "createdAt": 1690000000001,
                      "pages": [{"fileName": "a.jpg", "originalName": "a.jpg", "width": 800, "height": 1200}]
                    }
                  ],
                  "progress": {"chapterIndex": 0, "pageIndex": 0, "updatedAt": 1690000000002}
                }
              ]
            }
        """.trimIndent()
        val back = json.decodeFromString(BackupManifest.serializer(), text)
        assertEquals(1, back.schema)
        val comic = back.comics[0]
        assertEquals("旧备份漫画", comic.title)
        assertEquals("cover_old.jpg", comic.coverFileName)
        assertNull(comic.detailCoverFileName)
        assertNull(comic.inShelf) // null → 恢复时按升级规则视为已加入书架
        assertNull(comic.shelfAddedAt)
        assertEquals(ReadState.UNREAD, comic.chapters[0].readState)
        assertEquals(0f, comic.progress?.pageOffsetRatio)
        assertNull(comic.progress?.chapterPercent)
        assertEquals(ChapterCoverMode.AUTO_SECOND_LAST, comic.chapters[0].coverMode)
        assertNull(comic.chapters[0].coverFileName)
        assertEquals(0, comic.progress?.chapterIndex)
        assertEquals(0, comic.progress?.pageIndex)
    }

    @Test
    fun v2ManifestWithoutCoverOrPercentFieldsParsesWithDefaults() {
        // 2.0 导出的 schema = 2 清单：没有章节封面规则与文件、没有 chapterPercent
        val text = """
            {
              "app": "mancang",
              "schema": 2,
              "exportedAt": 1750000000000,
              "comics": [
                {
                  "title": "2.0 漫画",
                  "coverFileName": "cover_2.jpg",
                  "detailCoverFileName": "detail_2.jpg",
                  "inShelf": true,
                  "shelfAddedAt": 1740000000000,
                  "chapters": [
                    {
                      "title": "第 1 话",
                      "readState": 2,
                      "pages": [{"fileName": "a.jpg", "originalName": "a.jpg", "width": 800, "height": 1200}]
                    }
                  ],
                  "progress": {"chapterIndex": 0, "pageIndex": 0, "updatedAt": 1740000000002, "pageOffsetRatio": 0.5}
                }
              ]
            }
        """.trimIndent()
        val back = json.decodeFromString(BackupManifest.serializer(), text)
        assertEquals(2, back.schema)
        val comic = back.comics[0]
        assertEquals("detail_2.jpg", comic.detailCoverFileName)
        assertEquals(ReadState.READ, comic.chapters[0].readState)
        assertEquals(ChapterCoverMode.AUTO_SECOND_LAST, comic.chapters[0].coverMode)
        assertNull(comic.chapters[0].coverFileName)
        assertNull(comic.progress?.chapterPercent)
        assertEquals(0.5f, comic.progress?.pageOffsetRatio)
    }

    @Test
    fun findEntryReadsLegacyCoversDirectoryForOldBackups() {
        // 2.0 及更早备份：书架封面/详情大图在 covers/ 下，原图在 files/ 下；2.1 起统一在 files/ 下
        val tmp = File.createTempFile("mancang-backup", ".zip")
        try {
            ZipOutputStream(tmp.outputStream().buffered()).use { z ->
                fun put(name: String, body: String) {
                    z.putNextEntry(ZipEntry(name)); z.write(body.toByteArray()); z.closeEntry()
                }
                put("files/page.png", "P")
                put("covers/cover_old.jpg", "C")
                put("covers/detail_old.jpg", "D")
                put("files/cover_new.jpg", "N")
            }
            ZipFile(tmp).use { z ->
                // 旧格式：封面类回退到 covers/
                assertEquals("C", z.getInputStream(BackupManifest.findEntry(z, "cover_old.jpg", cover = true)!!).readBytes().decodeToString())
                assertEquals("D", z.getInputStream(BackupManifest.findEntry(z, "detail_old.jpg", cover = true)!!).readBytes().decodeToString())
                // 旧格式的 covers/ 只用于封面类，普通原图不会误回退
                assertNull(BackupManifest.findEntry(z, "cover_old.jpg", cover = false))
                // 新格式：files/ 优先
                assertNotNull(BackupManifest.findEntry(z, "page.png", cover = false))
                assertEquals("N", z.getInputStream(BackupManifest.findEntry(z, "cover_new.jpg", cover = true)!!).readBytes().decodeToString())
                // 不存在的文件仍返回 null（缺文件校验才会阻止恢复）
                assertNull(BackupManifest.findEntry(z, "missing.jpg", cover = true))
            }
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun unknownFutureFieldsAreIgnored() {
        val text = """
            {
              "app": "mancang",
              "schema": 2,
              "exportedAt": 123,
              "futureField": {"x": 1},
              "comics": [
                {"title": "A", "someNewArray": [1,2,3], "chapters": []}
              ]
            }
        """.trimIndent()
        val back = json.decodeFromString(BackupManifest.serializer(), text)
        assertEquals(1, back.comics.size)
        assertEquals("A", back.comics[0].title)
        assertTrue(back.comics[0].chapters.isEmpty())
    }
}