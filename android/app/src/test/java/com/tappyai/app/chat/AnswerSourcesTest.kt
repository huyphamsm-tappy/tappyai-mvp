package com.tappyai.app.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Web `answerSources` (ArticleAnswer.tsx): one source per page, safe https links only, never another AI product. */
class AnswerSourcesTest {

    @Test
    fun `links in order, one per page`() {
        val s = answerSources("Xem [VnExpress](https://vnexpress.net/a-1) và [Tuổi Trẻ](https://www.tuoitre.vn/b) và lại [bài A](https://vnexpress.net/a-1/).")
        assertEquals(listOf("vnexpress.net", "tuoitre.vn"), s.map { it.host })
        assertEquals("VnExpress", s[0].label)
    }

    @Test
    fun `three articles of one site are three sources`() {
        val s = answerSources("[a](https://x.vn/1) [b](https://x.vn/2) [c](https://x.vn/3)")
        assertEquals(3, s.size)
    }

    @Test
    fun `http and non-link text give nothing`() {
        assertTrue(answerSources("[a](http://x.vn/1) và https://y.vn trần").isEmpty())
        assertTrue(answerSources("").isEmpty())
    }

    @Test
    fun `another AI product is never a source`() {
        val s = answerSources("[chat](https://chatgpt.com/c/1) [tin](https://vnexpress.net/z)")
        assertEquals(listOf("vnexpress.net"), s.map { it.host })
    }

    @Test
    fun `label markup is stripped and capped at twelve`() {
        assertEquals("Tin", answerSources("[**Tin**](https://x.vn/1)").single().label)
        val many = (1..20).joinToString(" ") { "[l$it](https://x.vn/$it)" }
        assertEquals(12, answerSources(many).size)
    }
}
