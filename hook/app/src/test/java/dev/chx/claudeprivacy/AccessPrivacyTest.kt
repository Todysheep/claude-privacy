package dev.chx.claudeprivacy

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer

class AccessPrivacyTest {
    @Test fun oldBackupsGainIndependentProtectionsAndOnlyExactPrivateExceptionsAreAccepted() {
        val old = JSONObject("""{"mode":"off","trustedSignals":[],"location":{"enabled":false,"latitude":5,"longitude":6},"nearby":false,"sensors":true,"vpn":false,"deviceTools":false}""")
        fun parse() = ProtectionConfig.fromConfig(JSONObject().put("claudeProtection", old))
        val upgraded = parse()
        assertEquals(GuardMode.OFF, upgraded.mode)
        assertTrue(upgraded.sensors && !upgraded.deviceTools)
        assertTrue(upgraded.isolateLan && upgraded.backgroundCalendar && upgraded.backgroundClipboard &&
            upgraded.backgroundLocation && upgraded.lockedAudio)
        assertEquals("deny", upgraded.lanPolicy())
        val hosts = listOf("10.1.2.3","172.16.0.1","172.31.255.254","192.168.2.1")
        old.put("lanExceptions", JSONArray(hosts + hosts))
        assertEquals("deny," + hosts.joinToString(","), parse().lanPolicy())
        old.put("isolateLan", false)
        assertEquals("open", parse().lanPolicy())
        assertEquals(parse(), ProtectionConfig.fromConfig(JSONObject().put("claudeProtection", parse().toJson())))
        for (invalid in listOf("172.32.1.1","127.0.0.1","10.0.0.0/8","10.0.01.1","10.0.0.256","8.8.8.8","10.1.2.3\n", "10.1.2.3;id")) {
            old.put("lanExceptions", JSONArray(listOf(invalid)))
            assertThrows(RuntimeException::class.java) { parse() }
        }
        old.put("lanExceptions", JSONArray(List(17) { "10.0.0.$it" }))
        assertThrows(RuntimeException::class.java) { parse() }
        old.remove("lanExceptions")
        for (key in listOf("isolateLan","backgroundCalendar","backgroundClipboard","backgroundLocation","lockedAudio")) {
            old.put(key, JSONObject.NULL)
            assertThrows(RuntimeException::class.java) { parse() }
            old.put(key, false)
            assertFalse(parse().toJson().getBoolean(key))
        }
    }

    @Test fun calendarMatchesOnlyTheSystemProviderIncludingAndroidUserPrefixes() {
        for (authority in listOf("com.android.calendar","10@com.android.calendar"))
            assertTrue(isCalendarProvider("content", authority))
        for (other in listOf(null,"com.android.calendar.files","com.android.providers.media.documents","calendar.example"))
            assertFalse(isCalendarProvider("content", other))
        assertFalse(isCalendarProvider("https", "com.android.calendar"))
    }

    @Test fun protectedReadsAreIndependentOfLoggingAndVoiceIsAvailableWhenUnlocked() {
        for (mode in GuardMode.entries) for (foreground in listOf(false,true)) for (locked in listOf(false,true))
            for (enabled in listOf(false,true)) for (kind in SensitiveRead.entries) {
                val config = ProtectionConfig.DEFAULT.copy(mode = mode, backgroundCalendar = enabled,
                    backgroundLocation = enabled, backgroundClipboard = enabled, lockedAudio = enabled)
                val affected = locked || (!foreground && kind != SensitiveRead.AUDIO)
                val decision = kind.decide(config, foreground, locked)
                assertEquals(affected && enabled, decision.restrict)
                assertEquals(when {
                    !affected || mode == GuardMode.OFF -> CollectionAction.IGNORED
                    enabled -> CollectionAction.PROTECTED
                    else -> CollectionAction.OBSERVED
                }, decision.action)
            }
    }

    @Test fun mutedPcmRespectsReadOffsetsAndDirectBufferPosition() {
        val shorts = shortArrayOf(7,8,9,10)
        silencePcm(shorts,1,2)
        assertArrayEquals(shortArrayOf(7,0,0,10),shorts)
        val bytes = byteArrayOf(6,7,8)
        silencePcm(bytes,1,1)
        assertArrayEquals(byteArrayOf(6,0,8),bytes)
        val floats = floatArrayOf(1f,2f)
        silencePcm(floats,0,1)
        assertArrayEquals(floatArrayOf(0f,2f),floats,0f)
        val block = ByteBuffer.allocateDirect(18)
        repeat(18) { block.put(4.toByte()) }
        silencePcm(block, 0, 17)
        assertTrue((0..16).all { block.get(it).toInt() == 0 })
        assertEquals(4, block.get(17).toInt())
        val direct = ByteBuffer.allocateDirect(4).put(byteArrayOf(1,2,3,4))
        direct.position(1).limit(2)
        silencePcm(direct,0,3)
        assertEquals(1,direct.position())
        assertEquals(2,direct.limit())
        direct.clear()
        assertEquals(listOf(0,0,0,4),List(4){direct.get().toInt()})
    }
}
