/*
 * 自然排序算法移植自 PComics（ComicReader）：
 *   https://github.com/jnesew/ComicReader
 *   app/src/main/java/io/github/jnesew/comicviewer/util/NaturalOrder.java
 * 原算法：自然、忽略大小写的文件名比较；对长数字串按位数比较，不会发生整数溢出，
 * 从而保证 "2.jpg" 排在 "10.jpg" 前面。
 *
 * MIT License
 *
 * Copyright (c) 2026 ComicViewer contributors
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package com.mancang.shelf.util

object NaturalOrder : Comparator<String> {
    override fun compare(left: String, right: String): Int {
        var li = 0
        var ri = 0
        while (li < left.length && ri < right.length) {
            val lc = left[li]
            val rc = right[ri]
            if (lc.isDigit() && rc.isDigit()) {
                var lEnd = li
                var rEnd = ri
                while (lEnd < left.length && left[lEnd].isDigit()) lEnd++
                while (rEnd < right.length && right[rEnd].isDigit()) rEnd++

                var lSig = li
                var rSig = ri
                while (lSig < lEnd - 1 && left[lSig] == '0') lSig++
                while (rSig < rEnd - 1 && right[rSig] == '0') rSig++

                val lDigits = lEnd - lSig
                val rDigits = rEnd - rSig
                if (lDigits != rDigits) return lDigits.compareTo(rDigits)
                for (i in 0 until lDigits) {
                    val difference = left[lSig + i] - right[rSig + i]
                    if (difference != 0) return difference
                }
                val leadingZeroDifference = (lSig - li) - (rSig - ri)
                if (leadingZeroDifference != 0) return leadingZeroDifference
                li = lEnd
                ri = rEnd
                continue
            }

            val lFolded = lc.lowercaseChar()
            val rFolded = rc.lowercaseChar()
            if (lFolded != rFolded) return lFolded.compareTo(rFolded)
            li++
            ri++
        }
        val lengthResult = (left.length - li).compareTo(right.length - ri)
        return if (lengthResult != 0) lengthResult else left.compareTo(right)
    }
}