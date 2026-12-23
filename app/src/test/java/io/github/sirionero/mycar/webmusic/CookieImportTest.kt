package io.github.sirionero.mycar.webmusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CookieImportTest {
    private val ytDomains = listOf("youtube.com", "google.com")

    @Test
    fun parsesNetscapeFormatAndFiltersDomains() {
        val raw = """
            # Netscape HTTP Cookie File
            .youtube.com	TRUE	/	TRUE	1893456000	SID	abc123
            #HttpOnly_.google.com	TRUE	/	TRUE	1893456000	HSID	def456
            .facebook.com	TRUE	/	TRUE	1893456000	c_user	ignored
        """.trimIndent()
        val parsed = CookieImport.parse(raw, ytDomains, "music.youtube.com")
        assertEquals(2, parsed.size)
        assertEquals("https://youtube.com", parsed[0].url)
        assertTrue(parsed[0].header.startsWith("SID=abc123; Path=/; Domain=.youtube.com; Secure"))
        assertEquals("https://google.com", parsed[1].url)
        assertTrue(parsed[1].header.contains("HttpOnly"))
    }

    @Test
    fun parsesJsonArrayFormat() {
        val raw = """
            [
              {"name": "SAPISID", "value": "val\"1", "domain": ".youtube.com", "path": "/", "secure": true, "httpOnly": false, "expirationDate": 1893456000.5},
              {"name": "__Host-GAPS", "value": "gap1", "domain": "accounts.google.com", "path": "/", "secure": true, "httpOnly": true},
              {"name": "other", "value": "x", "domain": ".example.com", "path": "/"}
            ]
        """.trimIndent()
        val parsed = CookieImport.parse(raw, ytDomains, "music.youtube.com")
        assertEquals(2, parsed.size)
        assertEquals("SAPISID", parsed[0].name)
        assertTrue(parsed[0].header.startsWith("SAPISID=val\"1; Path=/; Domain=.youtube.com; Secure"))
        assertEquals("https://accounts.google.com", parsed[1].url)
        assertFalse(parsed[1].header.contains("Domain="))
        assertTrue(parsed[1].header.contains("Secure"))
        assertTrue(parsed[1].header.contains("HttpOnly"))
    }

    @Test
    fun parsesRawCookieHeaderForAllDomains() {
        val raw = "Cookie: SID=aaa; HSID=bbb; SSID=ccc"
        val parsed = CookieImport.parse(raw, ytDomains, "music.youtube.com")
        assertEquals(6, parsed.size)
        assertEquals(setOf("youtube.com", "google.com"), parsed.map { it.domain }.toSet())
        assertTrue(parsed.any { it.domain == "youtube.com" && it.name == "SID" && it.header.contains("SID=aaa") })
        assertTrue(parsed.any { it.domain == "google.com" && it.name == "SSID" && it.header.contains("SSID=ccc") })
    }

    @Test
    fun emptyOrInvalidReturnsEmpty() {
        assertTrue(CookieImport.parse("", ytDomains, "music.youtube.com").isEmpty())
        assertTrue(CookieImport.parse("   \n  ", ytDomains, "music.youtube.com").isEmpty())
        assertTrue(CookieImport.parse("not a cookie", ytDomains, "music.youtube.com").isEmpty())
    }
}
