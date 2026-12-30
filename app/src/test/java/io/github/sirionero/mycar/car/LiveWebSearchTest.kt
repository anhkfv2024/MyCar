package io.github.sirionero.mycar.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveWebSearchTest {

    @Test
    fun parseDuckDuckGoHtmlExtractsTitlesAndSnippets() {
        val html = """
            <div class="result">
              <a class="result__a" href="https://example.com/1">Giá xăng hôm nay <b>30/12/2026</b></a>
              <a class="result__snippet" href="https://example.com/1">RON 95-III &amp; E5 RON 92 cập nhật lúc 15h00: RON 95 khoảng 20.500 đồng/lít.</a>
            </div>
            <div class="result">
              <a class="result__a" href="https://example.com/2">Giá vàng SJC mới nhất</a>
              <div class="result__snippet">SJC mua vào 84 triệu &quot;đồng/lượng&quot;, bán ra 86 triệu.</div>
            </div>
        """.trimIndent()

        val snippets = LiveWebSearch.parseDuckDuckGoHtml(html)
        assertEquals(2, snippets.size)
        assertEquals("Giá xăng hôm nay 30/12/2026", snippets[0].title)
        assertTrue(snippets[0].text.contains("RON 95-III & E5 RON 92"))
        assertEquals("Giá vàng SJC mới nhất", snippets[1].title)
        assertTrue(snippets[1].text.contains("\"đồng/lượng\""))
    }

    @Test
    fun formatForPromptNumbersSnippetsCleanly() {
        val formatted = LiveWebSearch.formatForPrompt(
            listOf(
                LiveWebSearch.Snippet("Tiêu đề 1", "Nội dung 1"),
                LiveWebSearch.Snippet("Tiêu đề 2", "Nội dung 2"),
            ),
        )
        assertEquals("1. Tiêu đề 1: Nội dung 1\n2. Tiêu đề 2: Nội dung 2", formatted)
    }

    @Test
    fun parseDuckDuckGoHtmlReturnsEmptyOnNoResults() {
        assertTrue(LiveWebSearch.parseDuckDuckGoHtml("<html><body>no results</body></html>").isEmpty())
    }
}
