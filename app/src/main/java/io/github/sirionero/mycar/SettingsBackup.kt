package io.github.sirionero.mycar

import android.content.Context

/**
 * Pure-JVM JSON codec for full myCar settings backups (`mycar_settings` SharedPreferences plus
 * `vehicles.json`). Avoids `org.json` and `android.*` so JVM unit tests run cleanly with
 * `isReturnDefaultValues = true`.
 */
object SettingsBackupCodec {

    const val FORMAT = "mycar-backup"
    const val VERSION = 1

    sealed interface PrefValue {
        data class Str(val value: String) : PrefValue
        data class Bool(val value: Boolean) : PrefValue
        data class IntVal(val value: Int) : PrefValue
        data class LongVal(val value: Long) : PrefValue
        data class FloatVal(val value: Float) : PrefValue
        data class StrSet(val value: Set<String>) : PrefValue
    }

    data class BackupData(
        val version: Int,
        val prefs: Map<String, PrefValue>,
        val vehiclesJson: String?,
    )

    fun encode(prefs: Map<String, Any?>, vehiclesJson: String?): String = buildString {
        append("{\n")
        append("  \"format\": ").append(jsonQuote(FORMAT)).append(",\n")
        append("  \"version\": ").append(VERSION).append(",\n")
        append("  \"prefs\": {")
        val sorted = prefs.entries
            .filter { (_, v) -> v != null && toPrefValue(v) != null }
            .sortedBy { it.key }
        if (sorted.isNotEmpty()) append('\n')
        sorted.forEachIndexed { idx, (key, raw) ->
            val v = toPrefValue(raw) ?: return@forEachIndexed
            append("    ").append(jsonQuote(key)).append(": ")
            append(encodePrefValue(v))
            if (idx < sorted.lastIndex) append(',')
            append('\n')
        }
        if (sorted.isNotEmpty()) append("  ")
        append('}')
        if (vehiclesJson != null) {
            append(",\n  \"vehiclesJson\": ").append(jsonQuote(vehiclesJson))
        }
        append("\n}\n")
    }

    fun decode(raw: String): BackupData? {
        val parser = JsonReader(raw)
        val root = parser.readValue() as? Map<*, *> ?: return null
        if (root["format"] != FORMAT) return null
        val version = (root["version"] as? Number)?.toInt() ?: VERSION
        val rawPrefs = root["prefs"] as? Map<*, *> ?: return null
        val decodedPrefs = LinkedHashMap<String, PrefValue>()
        for ((k, v) in rawPrefs) {
            val key = k as? String ?: continue
            val obj = v as? Map<*, *> ?: continue
            val prefVal = decodePrefValue(obj) ?: continue
            decodedPrefs[key] = prefVal
        }
        val vehiclesJson = root["vehiclesJson"] as? String
        return BackupData(version = version, prefs = decodedPrefs, vehiclesJson = vehiclesJson)
    }

    private fun toPrefValue(raw: Any?): PrefValue? = when (raw) {
        is String -> PrefValue.Str(raw)
        is Boolean -> PrefValue.Bool(raw)
        is Int -> PrefValue.IntVal(raw)
        is Long -> PrefValue.LongVal(raw)
        is Float -> PrefValue.FloatVal(raw)
        is Set<*> -> PrefValue.StrSet(raw.filterIsInstance<String>().toSet())
        else -> null
    }

    private fun encodePrefValue(v: PrefValue): String = when (v) {
        is PrefValue.Str -> "{\"t\":\"s\",\"v\":${jsonQuote(v.value)}}"
        is PrefValue.Bool -> "{\"t\":\"b\",\"v\":${v.value}}"
        is PrefValue.IntVal -> "{\"t\":\"i\",\"v\":${v.value}}"
        is PrefValue.LongVal -> "{\"t\":\"l\",\"v\":${v.value}}"
        is PrefValue.FloatVal -> "{\"t\":\"f\",\"v\":${v.value}}"
        is PrefValue.StrSet -> buildString {
            append("{\"t\":\"ss\",\"v\":[")
            v.value.sorted().forEachIndexed { idx, item ->
                if (idx > 0) append(',')
                append(jsonQuote(item))
            }
            append("]}")
        }
    }

    private fun decodePrefValue(obj: Map<*, *>): PrefValue? {
        val type = obj["t"] as? String ?: return null
        val value = obj["v"] ?: return null
        return when (type) {
            "s" -> (value as? String)?.let(PrefValue::Str)
            "b" -> (value as? Boolean)?.let(PrefValue::Bool)
            "i" -> (value as? Number)?.toInt()?.let(PrefValue::IntVal)
            "l" -> (value as? Number)?.toLong()?.let(PrefValue::LongVal)
            "f" -> (value as? Number)?.toFloat()?.let(PrefValue::FloatVal)
            "ss" -> (value as? List<*>)?.filterIsInstance<String>()?.toSet()?.let(PrefValue::StrSet)
            else -> null
        }
    }

    internal fun jsonQuote(value: String): String = buildString(value.length + 2) {
        append('"')
        for (c in value) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.code < 0x20) {
                    append("\\u")
                    append(c.code.toString(16).padStart(4, '0'))
                } else {
                    append(c)
                }
            }
        }
        append('"')
    }

    private class JsonReader(private val s: String) {
        private var pos = 0

        fun readValue(): Any? {
            skipWs()
            if (pos >= s.length) return null
            return when (s[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> if (s.startsWith("true", pos)) { pos += 4; true } else null
                'f' -> if (s.startsWith("false", pos)) { pos += 5; false } else null
                'n' -> if (s.startsWith("null", pos)) { pos += 4; null } else null
                else -> readNumber()
            }
        }

        private fun readObject(): Map<String, Any?>? {
            if (pos >= s.length || s[pos] != '{') return null
            pos++
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < s.length && s[pos] == '}') { pos++; return map }
            while (pos < s.length) {
                skipWs()
                if (pos >= s.length || s[pos] != '"') return null
                val key = readString() ?: return null
                skipWs()
                if (pos >= s.length || s[pos] != ':') return null
                pos++
                val value = readValue()
                map[key] = value
                skipWs()
                if (pos >= s.length) return null
                when (s[pos]) {
                    ',' -> pos++
                    '}' -> { pos++; return map }
                    else -> return null
                }
            }
            return null
        }

        private fun readArray(): List<Any?>? {
            if (pos >= s.length || s[pos] != '[') return null
            pos++
            val list = ArrayList<Any?>()
            skipWs()
            if (pos < s.length && s[pos] == ']') { pos++; return list }
            while (pos < s.length) {
                list.add(readValue())
                skipWs()
                if (pos >= s.length) return null
                when (s[pos]) {
                    ',' -> pos++
                    ']' -> { pos++; return list }
                    else -> return null
                }
            }
            return null
        }

        private fun readString(): String? {
            if (pos >= s.length || s[pos] != '"') return null
            pos++
            val out = StringBuilder()
            while (pos < s.length) {
                val c = s[pos++]
                if (c == '"') return out.toString()
                if (c == '\\') {
                    if (pos >= s.length) return null
                    when (val esc = s[pos++]) {
                        '"', '\\', '/' -> out.append(esc)
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            if (pos + 4 > s.length) return null
                            val hex = s.substring(pos, pos + 4)
                            out.append(hex.toInt(16).toChar())
                            pos += 4
                        }
                        else -> out.append(esc)
                    }
                } else {
                    out.append(c)
                }
            }
            return null
        }

        private fun readNumber(): Number? {
            val start = pos
            if (pos < s.length && s[pos] == '-') pos++
            while (pos < s.length && s[pos].isDigit()) pos++
            var isFloat = false
            if (pos < s.length && s[pos] == '.') {
                isFloat = true
                pos++
                while (pos < s.length && s[pos].isDigit()) pos++
            }
            if (pos < s.length && (s[pos] == 'e' || s[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < s.length && (s[pos] == '+' || s[pos] == '-')) pos++
                while (pos < s.length && s[pos].isDigit()) pos++
            }
            if (pos == start) return null
            val token = s.substring(start, pos)
            return if (isFloat) {
                token.toDoubleOrNull()
            } else {
                token.toLongOrNull() ?: token.toDoubleOrNull()
            }
        }

        private fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }
    }
}

/** Exports and imports all myCar settings (`mycar_settings` SharedPreferences + `vehicles.json`). */
object SettingsBackup {

    data class ImportResult(
        val restoredPrefs: Int,
        val restoredVehicles: Boolean,
    )

    fun exportJson(context: Context): String {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences("mycar_settings", Context.MODE_PRIVATE).all
        val vehicles = runCatching { VehicleProfiles.readRaw(app) }.getOrNull()
        return SettingsBackupCodec.encode(prefs, vehicles)
    }

    fun importJson(context: Context, raw: String): ImportResult? {
        val decoded = SettingsBackupCodec.decode(raw) ?: return null
        val app = context.applicationContext
        val editor = app.getSharedPreferences("mycar_settings", Context.MODE_PRIVATE).edit()
        for ((key, value) in decoded.prefs) {
            when (value) {
                is SettingsBackupCodec.PrefValue.Str -> editor.putString(key, value.value)
                is SettingsBackupCodec.PrefValue.Bool -> editor.putBoolean(key, value.value)
                is SettingsBackupCodec.PrefValue.IntVal -> editor.putInt(key, value.value)
                is SettingsBackupCodec.PrefValue.LongVal -> editor.putLong(key, value.value)
                is SettingsBackupCodec.PrefValue.FloatVal -> editor.putFloat(key, value.value)
                is SettingsBackupCodec.PrefValue.StrSet -> editor.putStringSet(key, value.value)
            }
        }
        editor.apply()
        AppSettings.applyMyCarEnabled(app)
        val restoredVehicles = decoded.vehiclesJson?.let { VehicleProfiles.writeRaw(app, it) } ?: false
        return ImportResult(restoredPrefs = decoded.prefs.size, restoredVehicles = restoredVehicles)
    }
}
