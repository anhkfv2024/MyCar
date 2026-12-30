package io.github.sirionero.mycar.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveWebSearchTest {

    @Test
    fun parseGoogleNewsRssExtractsTitlesDatesAndSources() {
        val xml = """
            <rss version="2.0"><channel>
              <item>
                <title>Giá vàng hôm nay 30/12/2026: SJC giảm còn 129,2 - 133,2 triệu đồng/lượng - Báo Lâm Đồng</title>
                <pubDate>Wed, 30 Dec 2026 07:12:51 GMT</pubDate>
                <source url="https://example.com">Báo Lâm Đồng</source>
              </item>
              <item>
                <title><![CDATA[Giá xăng dầu hôm nay &amp; ngày mai]]></title>
                <pubDate>Mon, 28 Dec 2026 03:13:39 GMT</pubDate>
                <source url="https://example.com">Laodong.vn</source>
              </item>
            </channel></rss>
        """.trimIndent()

        val snippets = LiveWebSearch.parseGoogleNewsRss(xml)
        assertEquals(2, snippets.size)
        assertTrue(snippets[0].title.contains("129,2 - 133,2"))
        assertEquals("Báo Lâm Đồng · 30 Dec 2026 07:12", snippets[0].text)
        assertEquals("Giá xăng dầu hôm nay & ngày mai", snippets[1].title)
    }

    @Test
    fun formatForPromptAndDirectReply() {
        val list = listOf(
            LiveWebSearch.Snippet("Tin 1", "Báo A · 30 Dec 2026"),
            LiveWebSearch.Snippet("Tin 2", "Báo B · 29 Dec 2026"),
            LiveWebSearch.Snippet("Tin 3", "Báo C · 28 Dec 2026"),
        )
        assertEquals(
            "1. Tin 1 (Báo A · 30 Dec 2026)\n2. Tin 2 (Báo B · 29 Dec 2026)\n3. Tin 3 (Báo C · 28 Dec 2026)",
            LiveWebSearch.formatForPrompt(list),
        )
        assertEquals(
            "Tin 1 (Báo A · 30 Dec 2026). Tin 2 (Báo B · 29 Dec 2026)",
            LiveWebSearch.formatDirectReply(list),
        )
    }

    @Test
    fun parseGoogleNewsRssReturnsEmptyOnNoItems() {
        assertTrue(LiveWebSearch.parseGoogleNewsRss("<rss><channel></channel></rss>").isEmpty())
    }
}
