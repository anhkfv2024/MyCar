package io.github.sirionero.mycar.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LocationLinkExtractorTest {
    @Test fun shortLinkIsFound() {
        val loc = LocationLinkExtractor.extract("Mình ở đây nè https://maps.app.goo.gl/AbCd123 nhé")
        assertNotNull(loc)
        assertEquals(true, loc!!.isWebUrl)
    }

    @Test fun plainCoordinatesAreFound() {
        val loc = LocationLinkExtractor.extract("10.7769, 106.7009")
        assertNotNull(loc)
        assertEquals(10.7769, loc!!.latLng!!.first, 1e-6)
        assertEquals(106.7009, loc.latLng!!.second, 1e-6)
    }

    @Test fun ordinaryTextHasNoLocation() {
        assertNull(LocationLinkExtractor.extract("Tối nay đi ăn không?"))
    }
}
