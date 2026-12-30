package com.zenkit.comics.domain

/**
 * 自然排序：连续数字按数值比较（page2 在 page10 前），其余按忽略大小写的字符比较，
 * 完全等价时用原字符串兜底保证比较器一致。
 */
object NaturalOrder : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                val endA = digitEnd(a, i)
                val endB = digitEnd(b, j)
                val numA = a.substring(i, endA).trimStart('0')
                val numB = b.substring(j, endB).trimStart('0')
                if (numA.length != numB.length) return numA.length - numB.length
                val cmp = numA.compareTo(numB)
                if (cmp != 0) return cmp
                i = endA
                j = endB
            } else {
                val lowA = ca.lowercaseChar()
                val lowB = cb.lowercaseChar()
                if (lowA != lowB) return lowA.compareTo(lowB)
                i++
                j++
            }
        }
        val restA = a.length - i
        val restB = b.length - j
        if (restA != restB) return restA - restB
        return a.compareTo(b)
    }

    private fun digitEnd(text: String, start: Int): Int {
        var index = start
        while (index < text.length && text[index].isDigit()) index++
        return index
    }
}
