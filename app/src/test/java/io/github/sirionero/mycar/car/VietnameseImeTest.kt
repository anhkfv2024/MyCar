package io.github.sirionero.mycar.car

import org.junit.Assert.assertEquals
import org.junit.Test

class VietnameseImeTest {
    private fun telex(keys: String) = keys.fold("") { acc, c -> VietnameseIme.append(acc, c.toString(), ViInputMode.TELEX) }
    private fun vni(keys: String) = keys.fold("") { acc, c -> VietnameseIme.append(acc, c.toString(), ViInputMode.VNI) }

    @Test fun telexBasics() {
        assertEquals("đ", telex("dd"))
        assertEquals("tiếng", telex("tieesng"))
        assertEquals("Việt", telex("Vieejt"))
    }

    @Test fun vniBasics() {
        assertEquals("đ", vni("d9"))
        assertEquals("Việt", vni("Vie65t"))
    }

    @Test fun offModeIsPlain() {
        assertEquals("dd", "dd".fold("") { a, c -> VietnameseIme.append(a, c.toString(), ViInputMode.OFF) })
    }
}
