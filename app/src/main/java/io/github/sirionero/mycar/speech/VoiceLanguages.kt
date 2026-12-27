package io.github.sirionero.mycar.speech

import android.content.Context
import java.util.Locale

object VoiceLanguages {

    /** The debug build's car preview: the language, whatever the phone and its models (none runs there). */
    @Volatile var override: VoiceLanguage? = null

    /** The phone's language, for the assistant, whether or not a model on the phone hears it yet. */
    fun phone(): VoiceLanguage = VoiceLanguage.of(Locale.getDefault())

    /** The active language for the assistant, respecting myCar's saved language choice even on ROMs stripping system locales. */
    fun current(context: Context?): VoiceLanguage {
        override?.let { return it }
        if (context != null) return VoiceLanguage.of(io.github.sirionero.mycar.AppLanguage.current(context).locale)
        return phone()
    }

    /**
     * The language the assistant listens and answers in: the phone's (or myCar's chosen one), once
     * a model on the phone hears it (or the phone's own recognizer listens instead, [systemRecognizer]).
     * English until then, as it always was: a phone in Italian without the model for it keeps English commands.
     */
    fun effective(context: Context, systemRecognizer: Boolean): VoiceLanguage {
        override?.let { return it }
        val phone = current(context)
        if (phone == VoiceLanguage.EN || systemRecognizer) return phone
        return if (SpeechModels.finalFor(context, phone) != null) phone else VoiceLanguage.EN
    }

    /**
     * The voice to answer in: the phone's own kind of [language] (Brazilian or European Portuguese).
     * With pirate speak myCar's language has the private-use region XP, no country: the phone's country
     * instead, or the recognizer and the voice got "pt-XP" and a Portuguese phone lost its voice.
     * Regionless Vietnamese and Chinese are normalized to vi-VN and zh-CN so local TTS engines match reliably.
     */
    fun speakingLocale(language: VoiceLanguage): Locale {
        val default = Locale.getDefault().takeIf { it.language == language.code }
        val resolved = when {
            default == null -> language.locale
            default.country != io.github.sirionero.mycar.AppLanguage.PIRATE -> default
            else -> Locale.Builder().setLanguage(default.language).setRegion(io.github.sirionero.mycar.AppLanguage.country()).build()
        }
        return if (resolved.country.isEmpty()) {
            when (resolved.language) {
                "vi" -> Locale.Builder().setLanguage("vi").setRegion("VN").build()
                "zh" -> Locale.Builder().setLanguage("zh").setRegion("CN").build()
                else -> resolved
            }
        } else {
            resolved
        }
    }
}
