package com.mancang.shelf.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalOrderTest {

    private fun sorted(vararg names: String): List<String> = names.sortedWith(NaturalOrder)

    @Test
    fun numbersAreComparedByValueNotLexicographically() {
        assertEquals(
            listOf("1.jpg", "2.jpg", "3.jpg", "10.jpg", "11.jpg", "20.jpg"),
            sorted("10.jpg", "2.jpg", "1.jpg", "20.jpg", "11.jpg", "3.jpg"),
        )
    }

    @Test
    fun multiDigitNumbersWithPrefixAndExtension() {
        assertEquals(
            listOf("page1.png", "page2.png", "page9.png", "page10.png", "page100.png"),
            sorted("page100.png", "page10.png", "page2.png", "page1.png", "page9.png"),
        )
    }

    @Test
    fun longNumbersDoNotOverflow() {
        // 超出 Long 范围的超长数字串：按位数比较，短的小
        val small = "img" + "9".repeat(25) + ".jpg"
        val big = "img" + "1" + "0".repeat(30) + ".jpg"
        assertEquals(listOf(small, big), sorted(big, small))
    }

    @Test
    fun leadingZerosAreConsidered() {
        // 数值相等时前导零少的排在前面：7 < 07 < 008
        assertEquals(
            listOf("7.jpg", "07.jpg", "008.jpg"),
            sorted("008.jpg", "07.jpg", "7.jpg"),
        )
    }

    @Test
    fun chineseTitlesAreNaturalSorted() {
        assertEquals(
            listOf("第1话", "第2话", "第10话", "第11话"),
            sorted("第10话", "第2话", "第11话", "第1话"),
        )
    }

    @Test
    fun caseInsensitiveWithDeterministicTieBreak() {
        // 忽略大小写比较：a 与 A 视为相同字母，再按字符本身排序保证结果稳定
        val list = sorted("b.jpg", "A.jpg", "a.jpg", "B.jpg")
        assertEquals(setOf("A.jpg", "a.jpg"), list.take(2).toSet())
        assertEquals(setOf("B.jpg", "b.jpg"), list.takeLast(2).toSet())
        // 比较器满足自反与对称
        assertEquals(0, NaturalOrder.compare("a.jpg", "a.jpg"))
        assertTrue(NaturalOrder.compare("2.jpg", "10.jpg") < 0)
        assertTrue(NaturalOrder.compare("10.jpg", "2.jpg") > 0)
    }
}