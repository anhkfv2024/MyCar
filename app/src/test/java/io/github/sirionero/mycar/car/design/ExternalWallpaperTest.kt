package io.github.sirionero.mycar.car.design

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalWallpaperTest {

    @Test
    fun parseBingWallpaperUrlsHandlesRelativeAndEscapedLinks() {
        val sample = """
            {"images":[
              {"url":"/th?id=OHR.Test1_1920x1080.jpg\u0026rf=LaDigue_1920x1080.jpg"},
              {"url":"https:\/\/example.com\/wall.jpg"},
              {"url":"/th?id=OHR.Test1_1920x1080.jpg\u0026rf=LaDigue_1920x1080.jpg"}
            ]}
        """.trimIndent()
        val urls = parseBingWallpaperUrls(sample)
        assertEquals(
            listOf(
                "https://www.bing.com/th?id=OHR.Test1_1920x1080.jpg&rf=LaDigue_1920x1080.jpg",
                "https://example.com/wall.jpg",
            ),
            urls,
        )
        assertTrue(parseBingWallpaperUrls("{}").isEmpty())
    }

    @Test
    fun computeCenterCropMaintainsAspectRatio() {
        // 16:9 image (1920x1080) onto ultrawide 1920x720 crops top/bottom evenly.
        val ultrawide = computeCenterCrop(1920, 1080, 1920f, 720f)
        assertEquals(0, ultrawide.srcX)
        assertEquals(180, ultrawide.srcY)
        assertEquals(1920, ultrawide.srcW)
        assertEquals(720, ultrawide.srcH)

        // Portrait image (1080x1920) onto 800x480 crops top/bottom evenly.
        val portraitOnCar = computeCenterCrop(1080, 1920, 800f, 480f)
        assertEquals(0, portraitOnCar.srcX)
        assertEquals(1080, portraitOnCar.srcW)
        assertEquals(648, portraitOnCar.srcH)
        assertEquals(636, portraitOnCar.srcY)
    }

    @Test
    fun boxBlurSmoothsSharpEdgeAndRespectsZeroRadius() {
        val w = 8
        val h = 4
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()
        val src = IntArray(w * h) { idx -> if (idx % w < w / 2) black else white }

        assertArrayEquals(src, boxBlurPixels(src, w, h, radius = 0))

        val blurred = boxBlurPixels(src, w, h, radius = 2, passes = 3)
        val midLeft = blurred[w / 2 - 1]
        val midRight = blurred[w / 2]
        assertEquals(0xFF, (midLeft ushr 24) and 0xFF)
        assertEquals(0xFF, (midRight ushr 24) and 0xFF)
        val midLeftR = (midLeft shr 16) and 0xFF
        val midRightR = (midRight shr 16) and 0xFF
        assertTrue("Expected edge pixel to blend above 0, got $midLeftR", midLeftR in 1..254)
        assertTrue("Expected edge pixel to blend below 255, got $midRightR", midRightR in 1..254)
    }
}
