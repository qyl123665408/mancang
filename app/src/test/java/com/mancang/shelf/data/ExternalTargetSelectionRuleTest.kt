package com.mancang.shelf.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalTargetSelectionRuleTest {

    @Test
    fun selectBookTrueWithoutTitleEntersPickerOnly() {
        val d = ExternalTargetSelectionRule.resolve(
            selectBookPresent = true,
            selectBookValue = true,
            bookTitleValue = null,
        )
        assertNull(d.error)
        assertEquals(ExternalTargetSelectionMode.PICK_ONLY, d.mode)
        assertEquals("", d.bookTitle)

        val blank = ExternalTargetSelectionRule.resolve(true, true, "  \n\u0000 ")
        assertNull(blank.error)
        assertEquals(ExternalTargetSelectionMode.PICK_ONLY, blank.mode)
    }

    @Test
    fun selectBookTrueWithNonBlankTitleIsRejected() {
        val d = ExternalTargetSelectionRule.resolve(true, true, "星空之下")
        assertNull(d.mode)
        assertNotNull(d.error)
        assertTrue(d.error!!.contains("SELECT_BOOK=true"))
        assertTrue(d.error!!.contains("BOOK_TITLE"))
    }

    @Test
    fun selectBookFalseRequiresTitleAndKeepsLegacyTitleMode() {
        val empty = ExternalTargetSelectionRule.resolve(true, false, null)
        assertNull(empty.mode)
        assertNotNull(empty.error)
        assertTrue(empty.error!!.contains("SELECT_BOOK=false"))

        val blank = ExternalTargetSelectionRule.resolve(true, false, "   ")
        assertNotNull(blank.error)

        val ok = ExternalTargetSelectionRule.resolve(true, false, "  星空\u0000之下  ")
        assertNull(ok.error)
        assertEquals(ExternalTargetSelectionMode.BY_TITLE, ok.mode)
        assertEquals("星空之下", ok.bookTitle)
    }

    @Test
    fun missingSelectBookKeepsTitleModeOrRelaxesToPickerWhenNoTitle() {
        val withTitle = ExternalTargetSelectionRule.resolve(false, null, "星空之下")
        assertNull(withTitle.error)
        assertEquals(ExternalTargetSelectionMode.BY_TITLE, withTitle.mode)
        assertEquals("星空之下", withTitle.bookTitle)

        // 旧版无 SELECT_BOOK 且无 BOOK_TITLE 会 invalid_input；3.51 起放宽为选择页。
        val noTitle = ExternalTargetSelectionRule.resolve(false, null, null)
        assertNull(noTitle.error)
        assertEquals(ExternalTargetSelectionMode.PICK_ONLY, noTitle.mode)
        assertEquals("", noTitle.bookTitle)

        val blankTitle = ExternalTargetSelectionRule.resolve(false, null, "   ")
        assertNull(blankTitle.error)
        assertEquals(ExternalTargetSelectionMode.PICK_ONLY, blankTitle.mode)
    }

    @Test
    fun selectBookMustBeBooleanWhenPresent() {
        listOf("true", 1, 0L, listOf(true), null).forEach { bad ->
            val d = ExternalTargetSelectionRule.resolve(true, bad, null)
            assertNull(d.mode)
            assertNotNull(d.error)
            assertTrue(d.error!!.contains("Boolean"))
        }
    }

    @Test
    fun bookTitleMustBeStringWhenPresentAndIsCappedTo200Chars() {
        val bad = ExternalTargetSelectionRule.resolve(false, null, 123)
        assertNull(bad.mode)
        assertNotNull(bad.error)
        assertTrue(bad.error!!.contains("BOOK_TITLE"))

        val long = "书".repeat(240)
        val ok = ExternalTargetSelectionRule.resolve(false, null, long)
        assertNull(ok.error)
        assertEquals(ExternalTargetSelectionMode.BY_TITLE, ok.mode)
        assertEquals(200, ok.bookTitle.length)
    }
}