package io.github.sirionero.mycar.shizuku

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.UndeclaredThrowableException

/**
 * Pure-Kotlin helper computing `DisplayManager.VIRTUAL_DISPLAY_FLAG_*` tiers for creating a
 * privileged Shizuku virtual display that hosts third-party apps in car landscape mode.
 *
 * `ROTATES_WITH_CONTENT` (1 shl 7) is intentionally omitted so landscape apps fill the car frame,
 * portrait-only apps are letterboxed upright by WindowManager instead of turning sideways, and touch
 * coordinates remain 1:1 with the TextureView surface.
 *
 * `DESTROY_CONTENT_ON_REMOVAL` (1 shl 8) is intentionally omitted so navigation apps (e.g. Google
 * Maps, Vietmap Live) keep their active route when the virtual display is closed.
 */
internal object ShizukuDisplayFlags {
    const val PUBLIC = 1 shl 0
    const val PRESENTATION = 1 shl 1
    const val OWN_CONTENT_ONLY = 1 shl 3
    const val SUPPORTS_TOUCH = 1 shl 6
    const val ROTATES_WITH_CONTENT = 1 shl 7
    const val DESTROY_CONTENT_ON_REMOVAL = 1 shl 8
    const val TRUSTED = 1 shl 10
    const val OWN_DISPLAY_GROUP = 1 shl 11
    const val ALWAYS_UNLOCKED = 1 shl 12
    const val TOUCH_FEEDBACK_DISABLED = 1 shl 13
    const val OWN_FOCUS = 1 shl 14
    const val STEAL_TOP_FOCUS_DISABLED = 1 shl 16

    const val BASE = PUBLIC or OWN_CONTENT_ONLY or SUPPORTS_TOUCH

    /**
     * Flag sets ordered most-capable first. Untrusted tiers are always appended at the end as
     * fallback for Android 12 or OEM ROMs where `shell` lacks `ADD_TRUSTED_DISPLAY`.
     */
    fun tiers(sdkInt: Int, skipTrusted: Boolean = false): List<Int> {
        val untrusted = listOf(
            BASE,
            PUBLIC or OWN_CONTENT_ONLY,
            PRESENTATION or OWN_CONTENT_ONLY,
        )
        if (skipTrusted) return untrusted
        val trusted = buildList {
            if (sdkInt >= 34) {
                add(
                    BASE or TRUSTED or OWN_DISPLAY_GROUP or ALWAYS_UNLOCKED or
                        TOUCH_FEEDBACK_DISABLED or OWN_FOCUS or STEAL_TOP_FOCUS_DISABLED,
                )
            }
            if (sdkInt >= 33) {
                add(BASE or TRUSTED or OWN_DISPLAY_GROUP or ALWAYS_UNLOCKED or TOUCH_FEEDBACK_DISABLED)
            }
            add(BASE or TRUSTED)
        }
        return trusted + untrusted
    }

    /** Unwraps reflection wrappers to expose the underlying exception thrown by system_server. */
    fun unwrapCause(error: Throwable): Throwable {
        var current = error
        while (
            (current is InvocationTargetException || current is UndeclaredThrowableException) &&
            current.cause != null
        ) {
            current = current.cause!!
        }
        return current
    }

    /** True when [flags] requested a trusted display and the ROM refused `ADD_TRUSTED_DISPLAY`. */
    fun isTrustedDenied(flags: Int, error: Throwable): Boolean {
        if ((flags and TRUSTED) == 0) return false
        val cause = unwrapCause(error)
        return cause is SecurityException && cause.message.orEmpty().contains("ADD_TRUSTED_DISPLAY")
    }
}
