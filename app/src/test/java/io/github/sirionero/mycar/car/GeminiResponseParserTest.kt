package io.github.sirionero.mycar.car

import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GeminiResponseParserTest {

    @Test
    fun parseModelsListFiltersNonChatModelsAndRanksLatestStableFlashFirst() {
        val json = """
            {
              "models": [
                {"name": "models/gemini-2.5-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.7-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.8-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-flash-latest", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.5-flash-lite", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-flash-lite-latest", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.1-pro-preview", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-2.5-flash-preview-tts", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.1-flash-image", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-4-live", "supportedGenerationMethods": ["bidiGenerateContent"]},
                {"name": "models/text-embedding-004", "supportedGenerationMethods": ["embedContent"]},
                {"name": "models/imagen-4.0-generate-001", "supportedGenerationMethods": ["generateContent"]}
              ]
            }
        """.trimIndent()

        val parsed = GeminiResponseParser.parseModelsList(json)
        assertEquals(
            listOf(
                "gemini-3.8-flash",
                "gemini-3.7-flash",
                "gemini-2.5-flash",
                "gemini-flash-latest",
                "gemini-3.5-flash-lite",
                "gemini-flash-lite-latest",
                "gemini-3.1-pro-preview",
            ),
            parsed,
        )
    }

    @Test
    fun parseTtsModelsListKeepsAndRanksTtsModels() {
        val json = """
            {
              "models": [
                {"name": "models/gemini-2.5-flash-preview-tts", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.8-flash-tts", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.8-flash-lite-tts", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.8-flash", "supportedGenerationMethods": ["generateContent"]}
              ]
            }
        """.trimIndent()

        val tts = GeminiResponseParser.parseTtsModelsList(json)
        assertEquals(
            listOf("gemini-3.8-flash-lite-tts", "gemini-3.8-flash-tts", "gemini-2.5-flash-preview-tts"),
            tts,
        )
    }

    @Test
    fun parseAudioInlineDataDecodesBase64AndSampleRate() {
        val sample = byteArrayOf(1, 2, 3, 4, 5, 6)
        val encoded = Base64.getEncoder().encodeToString(sample)
        val json = """
            {
              "candidates": [{
                "content": {
                  "parts": [{
                    "inlineData": {
                      "mimeType": "audio/L16;codec=pcm;rate=24000",
                      "data": "$encoded"
                    }
                  }]
                }
              }]
            }
        """.trimIndent()

        val audio = GeminiResponseParser.parseAudioInlineData(json)
        assertNotNull(audio)
        assertEquals(24_000, audio!!.sampleRate)
        assertArrayEquals(sample, audio.pcmBytes)
    }

    @Test
    fun parseAudioInlineDataReturnsNullWhenMissing() {
        assertNull(GeminiResponseParser.parseAudioInlineData("""{"candidates":[]}"""))
    }

    @Test
    fun parseApiEnvelopeAndModelTextExtractSpeechAndAction() {
        val body = """
            {
              "candidates": [{
                "content": {
                  "parts": [{
                    "text": "{\"speech\":\"Đang chỉ đường tới **Hồ Hoàn Kiếm**.\",\"action\":\"navigate\",\"target\":\"Hồ Hoàn Kiếm\"}"
                  }]
                }
              }]
            }
        """.trimIndent()

        val reply = GeminiResponseParser.parseApiEnvelope(body)
        assertNotNull(reply)
        assertEquals("Đang chỉ đường tới Hồ Hoàn Kiếm.", reply!!.speech)
        assertEquals(GeminiResponseParser.ActionType.NAVIGATE, reply.action)
        assertEquals("Hồ Hoàn Kiếm", reply.target)
    }

    @Test
    fun parseApiEnvelopeSkipsThoughtPartsInMultiPartResponse() {
        val body = """
            {
              "candidates": [{
                "content": {
                  "parts": [
                    {
                      "thought": true,
                      "text": "The driver wants to watch karaoke on YouTube."
                    },
                    {
                      "text": "{\"speech\":\"Đang tìm video karaoke trên YouTube.\",\"action\":\"search_video\",\"target\":\"karaoke bolero\"}"
                    }
                  ]
                }
              }]
            }
        """.trimIndent()

        val reply = GeminiResponseParser.parseApiEnvelope(body)
        assertNotNull(reply)
        assertEquals("Đang tìm video karaoke trên YouTube.", reply!!.speech)
        assertEquals(GeminiResponseParser.ActionType.SEARCH_VIDEO, reply.action)
        assertEquals("karaoke bolero", reply.target)
    }

    @Test
    fun parseModelTextExtractsEmbeddedJsonFromProseAndFences() {
        val raw = """
            I looked up the current weather for Da Nang.
            ```json
            {"speech":"Đà Nẵng hôm nay nắng nhẹ 28 độ.","action":"search_web","target":"https://www.google.com/search?q=thoi+tiet+da+nang"}
            ```
        """.trimIndent()

        val reply = GeminiResponseParser.parseModelText(raw)
        assertNotNull(reply)
        assertEquals("Đà Nẵng hôm nay nắng nhẹ 28 độ.", reply!!.speech)
        assertEquals(GeminiResponseParser.ActionType.SEARCH_WEB, reply.action)
        assertEquals("https://www.google.com/search?q=thoi+tiet+da+nang", reply.target)
    }

    @Test
    fun actionTypeFromWireSupportsNewActions() {
        assertEquals(GeminiResponseParser.ActionType.SEARCH_VIDEO, GeminiResponseParser.ActionType.fromWire("search_youtube"))
        assertEquals(GeminiResponseParser.ActionType.SEARCH_WEB, GeminiResponseParser.ActionType.fromWire("google_search"))
        assertEquals(GeminiResponseParser.ActionType.CALL, GeminiResponseParser.ActionType.fromWire("phone_call"))
        assertEquals(GeminiResponseParser.ActionType.STOP_NAVIGATION, GeminiResponseParser.ActionType.fromWire("cancel_route"))
    }

    @Test
    fun shouldOfferSummaryChecksLengthAndBurstLines() {
        org.junit.Assert.assertFalse(GeminiResponseParser.shouldOfferSummary("Ok bạn ơi", 1))
        org.junit.Assert.assertTrue(GeminiResponseParser.shouldOfferSummary("Tin 1\nTin 2", 2))
        org.junit.Assert.assertTrue(GeminiResponseParser.shouldOfferSummary("a".repeat(160), 1))
        org.junit.Assert.assertFalse(GeminiResponseParser.shouldOfferSummary("a".repeat(159), 1))
    }

    @Test
    fun extractApiErrorMessageReadsStatusAndMessage() {
        val body = """
            {
              "error": {
                "code": 400,
                "message": "API key not valid. Please pass a valid API key.",
                "status": "INVALID_ARGUMENT"
              }
            }
        """.trimIndent()
        assertEquals(
            "INVALID_ARGUMENT: API key not valid. Please pass a valid API key.",
            GeminiResponseParser.extractApiErrorMessage(body),
        )
        assertNull(GeminiResponseParser.extractApiErrorMessage("""{"candidates":[]}"""))
    }

    @Test
    fun hasGroundingMetadataDetectsSearchGroundingAndParsesCandidateParts() {
        val body = """
            {
              "modelVersion": "gemini-2.5-flash",
              "candidates": [{
                "content": {
                  "parts": [
                    { "thought": true, "text": "Need to search fuel price." },
                    { "text": "{\"speech\":\"Xăng RON 95 hôm nay khoảng 21.000 đồng một lít.\",\"action\":\"none\",\"target\":\"\"}" }
                  ]
                },
                "groundingMetadata": {
                  "webSearchQueries": ["gia xang hom nay"]
                }
              }]
            }
        """.trimIndent()
        org.junit.Assert.assertTrue(GeminiResponseParser.hasGroundingMetadata(body))
        val reply = GeminiResponseParser.parseApiEnvelope(body)
        assertNotNull(reply)
        assertEquals("Xăng RON 95 hôm nay khoảng 21.000 đồng một lít.", reply!!.speech)
        assertEquals(GeminiResponseParser.ActionType.NONE, reply.action)
    }

    @Test
    fun sanitizeModelIdsFiltersRemovedBogusModels() {
        val input = listOf("gemini-3.8-flash", "gemini-2.5-flash", "gemini-3.7-flash", "gemini-3.5-flash-lite", "gemini-2.0-flash", "")
        assertEquals(listOf("gemini-2.5-flash", "gemini-2.0-flash"), GeminiResponseParser.sanitizeModelIds(input))
    }
}
