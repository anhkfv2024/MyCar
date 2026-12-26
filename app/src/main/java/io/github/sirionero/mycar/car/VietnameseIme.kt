package io.github.sirionero.mycar.car

import android.content.Context
import io.github.sirionero.mycar.AppSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ViInputMode(val id: String, val badge: String) {
    OFF("off", "EN"),
    TELEX("telex", "TELEX"),
    VNI("vni", "VNI");

    fun next(): ViInputMode = when (this) {
        OFF -> TELEX
        TELEX -> VNI
        VNI -> OFF
    }

    companion object {
        fun fromId(id: String): ViInputMode = entries.firstOrNull { it.id == id } ?: OFF
    }
}

/**
 * Pure-JVM Vietnamese Telex and VNI input engine operating directly on the full text string so it
 * works identically across Compose fields, Android Auto templates, WebViews, and Shizuku apps.
 */
object VietnameseIme {

    // Base index 0..11: a, ă, â, e, ê, i, o, ô, ơ, u, ư, y
    // Tone index 0..5: ngang, sắc, huyền, hỏi, ngã, nặng
    private val LOWER_TABLE = arrayOf(
        charArrayOf('a', 'á', 'à', 'ả', 'ã', 'ạ'), // 0: a
        charArrayOf('ă', 'ắ', 'ằ', 'ẳ', 'ẵ', 'ặ'), // 1: ă
        charArrayOf('â', 'ấ', 'ầ', 'ẩ', 'ẫ', 'ậ'), // 2: â
        charArrayOf('e', 'é', 'è', 'ẻ', 'ẽ', 'ẹ'), // 3: e
        charArrayOf('ê', 'ế', 'ề', 'ể', 'ễ', 'ệ'), // 4: ê
        charArrayOf('i', 'í', 'ì', 'ỉ', 'ĩ', 'ị'), // 5: i
        charArrayOf('o', 'ó', 'ò', 'ỏ', 'õ', 'ọ'), // 6: o
        charArrayOf('ô', 'ố', 'ồ', 'ổ', 'ỗ', 'ộ'), // 7: ô
        charArrayOf('ơ', 'ớ', 'ờ', 'ở', 'ỡ', 'ợ'), // 8: ơ
        charArrayOf('u', 'ú', 'ù', 'ủ', 'ũ', 'ụ'), // 9: u
        charArrayOf('ư', 'ứ', 'ừ', 'ử', 'ữ', 'ự'), // 10: ư
        charArrayOf('y', 'ý', 'ỳ', 'ỷ', 'ỹ', 'ỵ'), // 11: y
    )

    private val UPPER_TABLE = LOWER_TABLE.map { row ->
        row.map { it.uppercaseChar() }.toCharArray()
    }.toTypedArray()

    private const val BASE_A = 0
    private const val BASE_AW = 1
    private const val BASE_AA = 2
    private const val BASE_E = 3
    private const val BASE_EE = 4
    private const val BASE_I = 5
    private const val BASE_O = 6
    private const val BASE_OO = 7
    private const val BASE_OW = 8
    private const val BASE_U = 9
    private const val BASE_UW = 10
    private const val BASE_Y = 11

    private val MODIFIED_BASES = setOf(BASE_AW, BASE_AA, BASE_EE, BASE_OO, BASE_OW, BASE_UW)

    private data class VowelInfo(val base: Int, val tone: Int, val upper: Boolean)

    private val VOWEL_LOOKUP: Map<Char, VowelInfo> = buildMap {
        for (b in LOWER_TABLE.indices) {
            for (t in 0..5) {
                put(LOWER_TABLE[b][t], VowelInfo(b, t, false))
                put(UPPER_TABLE[b][t], VowelInfo(b, t, true))
            }
        }
    }

    private fun vowelChar(base: Int, tone: Int, upper: Boolean): Char =
        if (upper) UPPER_TABLE[base][tone] else LOWER_TABLE[base][tone]

    private fun isVowel(c: Char): Boolean = c in VOWEL_LOOKUP

    fun append(text: String, key: String, mode: ViInputMode): String {
        if (mode == ViInputMode.OFF || key.length != 1) return text + key
        val ch = key[0]
        // Split off the trailing contiguous letter run (the active syllable/word).
        var start = text.length
        while (start > 0 && Character.isLetter(text[start - 1])) {
            start--
        }
        val prefix = text.substring(0, start)
        val word = text.substring(start)

        val updatedWord = when (mode) {
            ViInputMode.OFF -> word + ch
            ViInputMode.TELEX -> applyTelex(word, ch)
            ViInputMode.VNI -> applyVni(word, ch)
        }
        return prefix + updatedWord
    }

    private fun applyTelex(word: String, ch: Char): String {
        val lower = ch.lowercaseChar()
        val chars = word.toMutableList()

        // dd -> đ; đd -> dd (undo)
        if (lower == 'd' && chars.isNotEmpty()) {
            val last = chars.last()
            if (last == 'd' || last == 'D') {
                chars[chars.lastIndex] = if (last.isUpperCase()) 'Đ' else 'đ'
                return String(chars.toCharArray())
            }
            if (last == 'đ' || last == 'Đ') {
                chars[chars.lastIndex] = if (last.isUpperCase()) 'D' else 'd'
                chars.add(ch)
                return String(chars.toCharArray())
            }
        }

        // Circumflex: aa -> â, ee -> ê, oo -> ô (and undo)
        if (lower == 'a' || lower == 'e' || lower == 'o') {
            val (plainBase, circBase) = when (lower) {
                'a' -> BASE_A to BASE_AA
                'e' -> BASE_E to BASE_EE
                else -> BASE_O to BASE_OO
            }
            val result = applyCircumflex(chars, plainBase, circBase, ch)
            if (result != null) return result
        }

        // Horn / breve: w
        if (lower == 'w') {
            val result = applyHornOrBreve(chars, ch, standaloneAllowed = true)
            if (result != null) return result
        }

        // Tone keys: s, f, r, x, j, z
        val tone = when (lower) {
            's' -> 1
            'f' -> 2
            'r' -> 3
            'x' -> 4
            'j' -> 5
            'z' -> 0
            else -> -1
        }
        if (tone >= 0) {
            val result = applyToneKey(chars, tone, ch)
            if (result != null) return result
        }

        // Normal letter: append, handle automatic "ưo" -> "ươ" (e.g. "duwocj" -> "được"), and rebalance tone.
        chars.add(ch)
        upgradeUwO(chars)
        rebalanceTone(chars)
        return String(chars.toCharArray())
    }

    private fun applyVni(word: String, ch: Char): String {
        val chars = word.toMutableList()
        if (chars.isEmpty()) return word + ch

        when (ch) {
            '9' -> {
                val dIdx = findDIndex(chars)
                if (dIdx >= 0) {
                    val c = chars[dIdx]
                    if (c == 'd' || c == 'D') {
                        chars[dIdx] = if (c.isUpperCase()) 'Đ' else 'đ'
                        return String(chars.toCharArray())
                    } else {
                        chars[dIdx] = if (c.isUpperCase()) 'D' else 'd'
                        chars.add(ch)
                        return String(chars.toCharArray())
                    }
                }
            }
            '6' -> {
                val res = applyAnyCircumflexVni(chars, ch)
                if (res != null) return res
            }
            '7' -> {
                val res = applyHornOnly(chars, ch)
                if (res != null) return res
            }
            '8' -> {
                val res = applyBreveOnly(chars, ch)
                if (res != null) return res
            }
            '1', '2', '3', '4', '5', '0' -> {
                val tone = ch - '0'
                val res = applyToneKey(chars, tone, ch)
                if (res != null) return res
            }
        }

        if (Character.isLetter(ch)) {
            chars.add(ch)
            upgradeUwO(chars)
            rebalanceTone(chars)
            return String(chars.toCharArray())
        }
        return word + ch
    }

    private fun findDIndex(chars: List<Char>): Int {
        for (i in chars.indices.reversed()) {
            val c = chars[i]
            if (c == 'd' || c == 'D' || c == 'đ' || c == 'Đ') return i
        }
        return -1
    }

    private fun applyCircumflex(chars: MutableList<Char>, plainBase: Int, circBase: Int, keyChar: Char): String? {
        val vowels = effectiveVowelIndices(chars)
        val idx = vowels.lastOrNull { i ->
            val info = VOWEL_LOOKUP[chars[i]] ?: return@lastOrNull false
            info.base == plainBase || info.base == circBase
        } ?: return null

        val info = VOWEL_LOOKUP[chars[idx]]!!
        if (info.base == circBase) {
            // Undo circumflex and keep literal key.
            chars[idx] = vowelChar(plainBase, info.tone, info.upper)
            chars.add(keyChar)
            rebalanceTone(chars)
            return String(chars.toCharArray())
        }
        // Only apply circumflex if there are no intervening incompatible vowels in between
        // when typing adjacent aa/ee/oo or standard late modifiers like "tienes" -> "tiên".
        chars[idx] = vowelChar(circBase, info.tone, info.upper)
        rebalanceTone(chars)
        return String(chars.toCharArray())
    }

    private fun applyAnyCircumflexVni(chars: MutableList<Char>, keyChar: Char): String? {
        val vowels = effectiveVowelIndices(chars)
        val idx = vowels.lastOrNull { i ->
            val b = VOWEL_LOOKUP[chars[i]]?.base ?: return@lastOrNull false
            b == BASE_A || b == BASE_AA || b == BASE_E || b == BASE_EE || b == BASE_O || b == BASE_OO
        } ?: return null

        val info = VOWEL_LOOKUP[chars[idx]]!!
        val (plain, circ) = when (info.base) {
            BASE_A, BASE_AA -> BASE_A to BASE_AA
            BASE_E, BASE_EE -> BASE_E to BASE_EE
            else -> BASE_O to BASE_OO
        }
        return if (info.base == circ) {
            chars[idx] = vowelChar(plain, info.tone, info.upper)
            chars.add(keyChar)
            rebalanceTone(chars)
            String(chars.toCharArray())
        } else {
            chars[idx] = vowelChar(circ, info.tone, info.upper)
            rebalanceTone(chars)
            String(chars.toCharArray())
        }
    }

    private fun applyHornOrBreve(chars: MutableList<Char>, keyChar: Char, standaloneAllowed: Boolean): String? {
        val vowels = effectiveVowelIndices(chars)

        // Check compound uo / ưo / uơ -> ươ (and ươ -> uo undo)
        val uoPair = findUoPair(chars, vowels)
        if (uoPair != null) {
            val (uIdx, oIdx) = uoPair
            val uInfo = VOWEL_LOOKUP[chars[uIdx]]!!
            val oInfo = VOWEL_LOOKUP[chars[oIdx]]!!
            return if (uInfo.base == BASE_UW && oInfo.base == BASE_OW) {
                chars[uIdx] = vowelChar(BASE_U, uInfo.tone, uInfo.upper)
                chars[oIdx] = vowelChar(BASE_O, oInfo.tone, oInfo.upper)
                chars.add(keyChar)
                rebalanceTone(chars)
                String(chars.toCharArray())
            } else {
                chars[uIdx] = vowelChar(BASE_UW, uInfo.tone, uInfo.upper)
                chars[oIdx] = vowelChar(BASE_OW, oInfo.tone, oInfo.upper)
                rebalanceTone(chars)
                String(chars.toCharArray())
            }
        }

        // Single target: a/ă, o/ơ, u/ư
        val target = vowels.lastOrNull { i ->
            val b = VOWEL_LOOKUP[chars[i]]?.base ?: return@lastOrNull false
            b in setOf(BASE_A, BASE_AW, BASE_O, BASE_OW, BASE_U, BASE_UW)
        }
        if (target != null) {
            val info = VOWEL_LOOKUP[chars[target]]!!
            val (plain, mod) = when (info.base) {
                BASE_A, BASE_AW -> BASE_A to BASE_AW
                BASE_O, BASE_OW -> BASE_O to BASE_OW
                else -> BASE_U to BASE_UW
            }
            if (info.base == mod) {
                // Undo standalone w -> ư back to literal w, otherwise restore plain + w.
                if (standaloneAllowed && info.base == BASE_UW && chars.size == 1 && info.tone == 0) {
                    chars[target] = keyChar
                } else {
                    chars[target] = vowelChar(plain, info.tone, info.upper)
                    chars.add(keyChar)
                    rebalanceTone(chars)
                }
            } else {
                chars[target] = vowelChar(mod, info.tone, info.upper)
                rebalanceTone(chars)
            }
            return String(chars.toCharArray())
        }

        // Standalone w -> ư when typed with no modifiable vowel in the syllable.
        if (standaloneAllowed && vowels.isEmpty()) {
            chars.add(if (keyChar.isUpperCase()) 'Ư' else 'ư')
            return String(chars.toCharArray())
        }
        return null
    }

    private fun applyHornOnly(chars: MutableList<Char>, keyChar: Char): String? {
        val vowels = effectiveVowelIndices(chars)
        val uoPair = findUoPair(chars, vowels)
        if (uoPair != null) {
            val (uIdx, oIdx) = uoPair
            val uInfo = VOWEL_LOOKUP[chars[uIdx]]!!
            val oInfo = VOWEL_LOOKUP[chars[oIdx]]!!
            return if (uInfo.base == BASE_UW && oInfo.base == BASE_OW) {
                chars[uIdx] = vowelChar(BASE_U, uInfo.tone, uInfo.upper)
                chars[oIdx] = vowelChar(BASE_O, oInfo.tone, oInfo.upper)
                chars.add(keyChar)
                rebalanceTone(chars)
                String(chars.toCharArray())
            } else {
                chars[uIdx] = vowelChar(BASE_UW, uInfo.tone, uInfo.upper)
                chars[oIdx] = vowelChar(BASE_OW, oInfo.tone, oInfo.upper)
                rebalanceTone(chars)
                String(chars.toCharArray())
            }
        }
        val target = vowels.lastOrNull { i ->
            val b = VOWEL_LOOKUP[chars[i]]?.base ?: return@lastOrNull false
            b == BASE_O || b == BASE_OW || b == BASE_U || b == BASE_UW
        } ?: return null
        val info = VOWEL_LOOKUP[chars[target]]!!
        val (plain, mod) = if (info.base == BASE_O || info.base == BASE_OW) BASE_O to BASE_OW else BASE_U to BASE_UW
        if (info.base == mod) {
            chars[target] = vowelChar(plain, info.tone, info.upper)
            chars.add(keyChar)
        } else {
            chars[target] = vowelChar(mod, info.tone, info.upper)
        }
        rebalanceTone(chars)
        return String(chars.toCharArray())
    }

    private fun applyBreveOnly(chars: MutableList<Char>, keyChar: Char): String? {
        val vowels = effectiveVowelIndices(chars)
        val target = vowels.lastOrNull { i ->
            val b = VOWEL_LOOKUP[chars[i]]?.base ?: return@lastOrNull false
            b == BASE_A || b == BASE_AW
        } ?: return null
        val info = VOWEL_LOOKUP[chars[target]]!!
        if (info.base == BASE_AW) {
            chars[target] = vowelChar(BASE_A, info.tone, info.upper)
            chars.add(keyChar)
        } else {
            chars[target] = vowelChar(BASE_AW, info.tone, info.upper)
        }
        rebalanceTone(chars)
        return String(chars.toCharArray())
    }

    private fun findUoPair(chars: List<Char>, vowels: List<Int>): Pair<Int, Int>? {
        for (i in 0 until vowels.size - 1) {
            val a = vowels[i]
            val b = vowels[i + 1]
            if (b != a + 1) continue
            val aBase = VOWEL_LOOKUP[chars[a]]?.base ?: continue
            val bBase = VOWEL_LOOKUP[chars[b]]?.base ?: continue
            if ((aBase == BASE_U || aBase == BASE_UW) && (bBase == BASE_O || bBase == BASE_OW)) {
                return a to b
            }
        }
        return null
    }

    /** Turns "ưo" into "ươ" when typing in the order u + w + o (e.g. "duwocj" -> "được"). */
    private fun upgradeUwO(chars: MutableList<Char>) {
        val vowels = effectiveVowelIndices(chars)
        for (i in 0 until vowels.size - 1) {
            val a = vowels[i]
            val b = vowels[i + 1]
            if (b != a + 1) continue
            val aInfo = VOWEL_LOOKUP[chars[a]] ?: continue
            val bInfo = VOWEL_LOOKUP[chars[b]] ?: continue
            if (aInfo.base == BASE_UW && bInfo.base == BASE_O) {
                chars[b] = vowelChar(BASE_OW, bInfo.tone, bInfo.upper)
            }
        }
    }

    private fun applyToneKey(chars: MutableList<Char>, newTone: Int, keyChar: Char): String? {
        val vowels = effectiveVowelIndices(chars)
        if (vowels.isEmpty()) return null
        val currentTone = existingTone(chars, vowels)
        if (newTone == 0) {
            if (currentTone == 0) return null
            setToneOnSyllable(chars, vowels, 0)
            return String(chars.toCharArray())
        }
        if (currentTone == newTone) {
            // Repeating the same tone key removes the tone and appends the literal key (e.g. pass, off).
            setToneOnSyllable(chars, vowels, 0)
            chars.add(keyChar)
            return String(chars.toCharArray())
        }
        setToneOnSyllable(chars, vowels, newTone)
        return String(chars.toCharArray())
    }

    private fun rebalanceTone(chars: MutableList<Char>) {
        val vowels = effectiveVowelIndices(chars)
        if (vowels.isEmpty()) return
        val tone = existingTone(chars, vowels)
        if (tone == 0) return
        setToneOnSyllable(chars, vowels, tone)
    }

    private fun existingTone(chars: List<Char>, vowels: List<Int>): Int {
        for (i in vowels) {
            val t = VOWEL_LOOKUP[chars[i]]?.tone ?: 0
            if (t != 0) return t
        }
        return 0
    }

    private fun setToneOnSyllable(chars: MutableList<Char>, vowels: List<Int>, tone: Int) {
        for (i in vowels) {
            val info = VOWEL_LOOKUP[chars[i]] ?: continue
            if (info.tone != 0) chars[i] = vowelChar(info.base, 0, info.upper)
        }
        if (tone == 0) return
        val target = toneTargetIndex(chars, vowels)
        val info = VOWEL_LOOKUP[chars[target]] ?: return
        chars[target] = vowelChar(info.base, tone, info.upper)
    }

    /**
     * Picks the vowel index carrying the Vietnamese tone mark:
     * - `ươ` -> `ơ`
     * - single modified vowel (`ă, â, ê, ô, ơ, ư`) -> that vowel
     * - 3 vowels -> middle vowel (`ngoài`, `khuya`)
     * - 2 vowels -> 2nd if closed syllable (trailing consonant), else 1st (`hòa`, `thủy`, `hoàn`)
     * - 1 vowel -> that vowel
     */
    private fun toneTargetIndex(chars: List<Char>, vowels: List<Int>): Int {
        if (vowels.size == 1) return vowels[0]

        for (i in 0 until vowels.size - 1) {
            val a = vowels[i]
            val b = vowels[i + 1]
            if (VOWEL_LOOKUP[chars[a]]?.base == BASE_UW && VOWEL_LOOKUP[chars[b]]?.base == BASE_OW) {
                return b
            }
        }
        val mod = vowels.lastOrNull { VOWEL_LOOKUP[chars[it]]?.base in MODIFIED_BASES }
        if (mod != null) return mod

        if (vowels.size >= 3) return vowels[1]

        val hasTrailingConsonant = vowels.last() < chars.lastIndex
        return if (hasTrailingConsonant) vowels[1] else vowels[0]
    }

    /**
     * Returns vowel indices belonging to the syllable's nucleus, excluding `u` in `qu` and `i` in `gi`
     * whenever another vowel follows them.
     */
    private fun effectiveVowelIndices(chars: List<Char>): List<Int> {
        val raw = ArrayList<Int>()
        for (i in chars.indices) {
            if (isVowel(chars[i])) raw.add(i)
        }
        if (raw.size <= 1) return raw

        val first = raw[0]
        if (first > 0) {
            val prev = chars[first - 1].lowercaseChar()
            val curBase = VOWEL_LOOKUP[chars[first]]?.base
            val isQuOnset = prev == 'q' && (curBase == BASE_U || curBase == BASE_UW)
            val isGiOnset = prev == 'g' && curBase == BASE_I && raw.size >= 2 && raw[1] == first + 1
            if (isQuOnset || isGiOnset) {
                return raw.drop(1)
            }
        }
        return raw
    }
}

/**
 * Persisted setting controlling Vietnamese Telex / VNI composition in [CarKeyboard].
 */
object VietnameseInputSetting {
    const val AUTO = "auto"
    private const val KEY = "car_vi_input"

    private val choiceFlow = MutableStateFlow(AUTO)
    val choice: StateFlow<String> = choiceFlow.asStateFlow()

    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        choiceFlow.value = AppSettings.getString(context.applicationContext, KEY, AUTO)
        loaded = true
    }

    fun set(context: Context, id: String) {
        init(context)
        choiceFlow.value = id
        AppSettings.putString(context.applicationContext, KEY, id)
    }

    fun resolve(choice: String, languageTag: String): ViInputMode = when (choice) {
        ViInputMode.TELEX.id -> ViInputMode.TELEX
        ViInputMode.VNI.id -> ViInputMode.VNI
        ViInputMode.OFF.id -> ViInputMode.OFF
        else -> if (languageTag.startsWith("vi", ignoreCase = true)) ViInputMode.TELEX else ViInputMode.OFF
    }
}
