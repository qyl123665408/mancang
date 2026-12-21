package com.mancang.shelf.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 备份清单的序列化 / 反序列化往返测试（不依赖 Android 运行时）。 */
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
                createdAt = 1_700_000_000_000L,
                chapters = listOf(
                    BackupChapter(
                        title = "第一话",
                        createdAt = 1_700_000_000_001L,
                        pages = listOf(
                            BackupPage("p1.png", "01.png", 1080, 1920),
                            BackupPage("p2.png", "02.png", 1080, 1920),
                        ),
                    ),
                    BackupChapter(title = "第二话"),
                ),
                progress = BackupProgress(chapterIndex = 0, pageIndex = 1, updatedAt = 1_700_000_000_002L),
            )
        ),
    )

    @Test
    fun roundTripKeepsAllFields() {
        val text = json.encodeToString(BackupManifest.serializer(), sample)
        val back = json.decodeFromString(BackupManifest.serializer(), text)
        assertEquals(sample, back)
        assertEquals("mancang", back.app)
        assertEquals(1, back.schema)
        assertEquals(2, back.comics[0].chapters[0].pages.size)
        assertTrue(back.comics[0].chapters[1].pages.isEmpty())
        assertEquals("02.png", back.comics[0].chapters[0].pages[1].originalName)
        assertEquals(1, back.comics[0].progress?.pageIndex)
    }

    @Test
    fun unknownFutureFieldsAreIgnored() {
        val text = """
            {
              "app": "mancang",
              "schema": 1,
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