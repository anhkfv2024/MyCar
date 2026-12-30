package io.github.sirionero.mycar.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveWebSearchTest {

    @Test
    fun buildTavilyRequestJsonContainsOnlyQueryAndSafeFlags() {
        val json = LiveWebSearch.buildTavilyRequestJson("  Giá vàng hôm nay 2026-12-30  ")
        assertTrue(json.contains("\"query\":\"Giá vàng hôm nay 2026-12-30\""))
        assertTrue(json.contains("\"include_answer\":true"))
        assertFalse(json.contains("api_key"))
        assertFalse(json.contains("gps"))
        assertFalse(json.contains("notification"))
    }

    @Test
    fun parseTavilyResponseExtractsAnswerAndSnippets() {
        val json = """
            {
              "answer": "Giá vàng SJC hôm nay 30/12/2026 mua vào 129,2 triệu, bán ra 133,2 triệu đồng/lượng.",
              "results": [
                {
                  "title": "Giá vàng SJC hôm nay 30/12/2026",
                  "url": "https://example.com/gold",
                  "content": "SJC niêm yết ở mức 129,2 - 133,2 triệu đồng/lượng."
                },
                {
                  "title": "Giá xăng dầu mới nhất",
                  "url": "https://example.com/fuel",
                  "content": "RON 95-III ở mức 20.150 đồng/lít."
                }
              ]
            }
        """.trimIndent()

        val parsed = LiveWebSearch.parseTavilyResponse(json)
        assertNotNull(parsed)
        assertTrue(parsed!!.answer.contains("129,2 triệu"))
        assertEquals(2, parsed.snippets.size)
        assertEquals("Giá vàng SJC hôm nay 30/12/2026", parsed.snippets[0].title)
        assertTrue(parsed.snippets[1].text.contains("20.150"))
    }

    @Test
    fun parseGoogleNewsRssDedupesSourceAndSortsNewestFirst() {
        val xml = """
            <rss version="2.0"><channel>
              <item>
                <title>Giá xăng dầu cũ hơn - Laodong.vn</title>
                <pubDate>Mon, 28 Dec 2026 03:13:39 GMT</pubDate>
                <source url="https://example.com">Laodong.vn</source>
              </item>
              <item>
                <title>Giá vàng hôm nay 30/12/2026: SJC 129,2 - 133,2 triệu - Báo Lâm Đồng</title>
                <pubDate>Wed, 30 Dec 2026 07:12:51 GMT</pubDate>
                <source url="https://example.com">Báo Lâm Đồng</source>
              </item>
              <item>
                <title><![CDATA[Giá xăng dầu hôm nay &amp; ngày mai]]></title>
                <pubDate>Tue, 29 Dec 2026 03:13:39 GMT</pubDate>
                <source url="https://example.com">VnExpress</source>
              </item>
            </channel></rss>
        """.trimIndent()

        val snippets = LiveWebSearch.parseGoogleNewsRss(xml)
        assertEquals(3, snippets.size)
        // Newest first, trailing " - Báo Lâm Đồng" stripped so source isn't repeated.
        assertEquals("Giá vàng hôm nay 30/12/2026: SJC 129,2 - 133,2 triệu", snippets[0].title)
        assertEquals("Báo Lâm Đồng · 30 Dec 2026 07:12", snippets[0].text)
        assertEquals("Giá xăng dầu hôm nay & ngày mai", snippets[1].title)
        assertEquals("Giá xăng dầu cũ hơn", snippets[2].title)
    }

    @Test
    fun formatForPromptAndDirectReply() {
        val list = listOf(
            LiveWebSearch.Snippet("Tin 1", "Báo A · 30 Dec 2026"),
            LiveWebSearch.Snippet("Tin 2", "Báo B · 29 Dec 2026"),
            LiveWebSearch.Snippet("Tin 3", "Báo C · 28 Dec 2026"),
        )
        assertEquals(
            "1. Tin 1: Báo A · 30 Dec 2026\n2. Tin 2: Báo B · 29 Dec 2026\n3. Tin 3: Báo C · 28 Dec 2026",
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

    @Test
    fun selectDirectTavilyReplyKeepsVietnameseAnswer() {
        val viAnswer = "Giá vàng SJC hôm nay 30/12/2026 mua vào 129,2 triệu đồng/lượng."
        val snippets = listOf(LiveWebSearch.Snippet("Tin vàng", "Cập nhật mới"))
        assertEquals(viAnswer, LiveWebSearch.selectDirectTavilyReply(viAnswer, snippets, isVi = true))
    }

    @Test
    fun selectDirectTavilyReplyPrefersVietnameseSnippetsOverEnglishAnswerWithProperNouns() {
        val enAnswer = "According to the sources, on December 31, 2026, the lunar calendar date is the 23rd of the 11th month, in the year Bính Ngọ."
        val snippets = listOf(
            LiveWebSearch.Snippet("English title about the year 2026", "Some English summary text for the sources."),
            LiveWebSearch.Snippet("Âm lịch hôm nay 31/12/2026", "Ngày 23 tháng 11 năm Bính Ngọ."),
        )
        val picked = LiveWebSearch.selectDirectTavilyReply(enAnswer, snippets, isVi = true)
        assertEquals("Âm lịch hôm nay 31/12/2026 (Ngày 23 tháng 11 năm Bính Ngọ.)", picked)
    }

    @Test
    fun selectDirectTavilyReplyFallsBackToEnglishWhenNoVietnameseExists() {
        val enAnswer = "Fuel prices are stable today according to the sources."
        val snippets = listOf(LiveWebSearch.Snippet("Fuel report", "No change this week."))
        assertEquals(enAnswer, LiveWebSearch.selectDirectTavilyReply(enAnswer, snippets, isVi = true))
    }
}
