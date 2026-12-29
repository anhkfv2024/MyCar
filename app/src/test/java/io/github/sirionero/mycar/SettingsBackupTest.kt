package io.github.sirionero.mycar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsBackupTest {

    @Test
    fun roundTripsAllTypedPreferencesAndVehiclesJson() {
        val inputPrefs = mapOf<String, Any?>(
            "str_vi" to "Xin chào \"myCar\"\ndòng 2",
            "flag_on" to true,
            "flag_off" to false,
            "count" to 42,
            "big_num" to 9876543210L,
            "ratio" to 0.75f,
            "apps" to setOf("com.zing.zalo", "com.google.android.apps.maps"),
            "ignored_null" to null,
        )
        val vehicles = "{\"vehicles\":[{\"name\":\"My Car\",\"width\":1280}]}"

        val encoded = SettingsBackupCodec.encode(inputPrefs, vehicles)
        val decoded = SettingsBackupCodec.decode(encoded)!!

        assertEquals(SettingsBackupCodec.VERSION, decoded.version)
        assertEquals(vehicles, decoded.vehiclesJson)
        assertEquals(7, decoded.prefs.size)
        assertEquals(SettingsBackupCodec.PrefValue.Str("Xin chào \"myCar\"\ndòng 2"), decoded.prefs["str_vi"])
        assertEquals(SettingsBackupCodec.PrefValue.Bool(true), decoded.prefs["flag_on"])
        assertEquals(SettingsBackupCodec.PrefValue.Bool(false), decoded.prefs["flag_off"])
        assertEquals(SettingsBackupCodec.PrefValue.IntVal(42), decoded.prefs["count"])
        assertEquals(SettingsBackupCodec.PrefValue.LongVal(9876543210L), decoded.prefs["big_num"])
        assertEquals(SettingsBackupCodec.PrefValue.FloatVal(0.75f), decoded.prefs["ratio"])
        assertEquals(
            SettingsBackupCodec.PrefValue.StrSet(setOf("com.zing.zalo", "com.google.android.apps.maps")),
            decoded.prefs["apps"],
        )
    }

    @Test
    fun rejectsWrongFormatOrCorruptJson() {
        assertNull(SettingsBackupCodec.decode("not json"))
        assertNull(SettingsBackupCodec.decode("{\"format\":\"other\",\"prefs\":{}}"))
        assertNull(SettingsBackupCodec.decode("{\"format\":\"mycar-backup\"}"))
    }
}
