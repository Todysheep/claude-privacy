package dev.chx.claudeprivacy

import java.nio.ByteBuffer

internal data class ReadDecision(val restrict: Boolean, val action: CollectionAction)

internal enum class SensitiveRead(val check: String, id: String, val enabled: (ProtectionConfig) -> Boolean) {
    CALENDAR("background_calendar", "calendar", ProtectionConfig::backgroundCalendar),
    CLIPBOARD("background_clipboard", "clipboard", ProtectionConfig::backgroundClipboard),
    LOCATION("background_location", "coordinates", ProtectionConfig::backgroundLocation),
    AUDIO("locked_audio", "locked_audio", ProtectionConfig::lockedAudio);

    val signal = CollectionSignal("sensitive.$id", true)

    fun decide(config: ProtectionConfig, foreground: Boolean, locked: Boolean): ReadDecision {
        val affected = locked || (!foreground && this != AUDIO)
        val restrict = affected && enabled(config)
        return ReadDecision(restrict, when {
            !affected || config.mode == GuardMode.OFF -> CollectionAction.IGNORED
            restrict -> CollectionAction.PROTECTED
            else -> CollectionAction.OBSERVED
        })
    }
}

internal fun isCalendarProvider(scheme: String?, authority: String?) =
    scheme == "content" && authority?.substringAfterLast('@') == "com.android.calendar"

internal fun silencePcm(buffer: Any, offset: Int, count: Int) {
    when (buffer) {
        is ShortArray -> buffer.fill(0, offset, offset + count)
        is ByteArray -> buffer.fill(0, offset, offset + count)
        is FloatArray -> buffer.fill(0f, offset, offset + count)
        is ByteBuffer -> {
            // AudioRecord writes from byte zero regardless of the caller's position or limit.
            val copy = buffer.duplicate()
            copy.clear()
            repeat(count / 8) { copy.putLong(0L) }
            repeat(count % 8) { copy.put(0.toByte()) }
        }
        else -> error("Unsupported audio buffer")
    }
}
