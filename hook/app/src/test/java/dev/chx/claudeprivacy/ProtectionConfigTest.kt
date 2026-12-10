package dev.chx.claudeprivacy

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProtectionConfigTest {
    @Test fun publishedConfigurationIsPreservedWithAnObservingDefault() {
        assertEquals(ProtectionConfig.DEFAULT, ProtectionConfig.fromConfig(JSONObject("{\"timezone\":\"Asia/Tokyo\"}")))
        val defaults = ProtectionConfig.DEFAULT
        assertEquals(GuardMode.OBSERVE, defaults.mode)
        assertFalse(defaults.locationEnabled || defaults.nearby || defaults.sensors || defaults.vpn)
        assertEquals(defaults, ProtectionConfig.fromConfig(JSONObject().put("claudeProtection", defaults.toJson())))
    }

    @Test fun corruptProtectionNeverTurnsIntoDisabledProtectionOrEscapesCoordinateBounds() {
        for (invalid in listOf(JSONObject.NULL, false, "observe", JSONObject())) {
            assertThrows(RuntimeException::class.java) { ProtectionConfig.fromConfig(JSONObject().put("claudeProtection", invalid)) }
        }
        for (coordinate in listOf(91, -91, "37.7", JSONObject.NULL)) {
            val config = ProtectionConfig.DEFAULT.toJson()
            config.getJSONObject("location").put("latitude", coordinate)
            assertThrows(RuntimeException::class.java) { ProtectionConfig.fromConfig(JSONObject().put("claudeProtection", config)) }
        }
    }

    @Test fun markdownOmitsPrivateValuesAndNamesTheLimitsOfInstalledHooks() {
        val report = JSONObject("""{"schemaVersion":1,"token":"TOKEN_SECRET","sessions":[],"events":[],"fingerprint":"FINGERPRINT_SECRET"}""")
        val markdown = collectionMarkdown(report)
        assertFalse(markdown.contains("TOKEN_SECRET"))
        assertFalse(markdown.contains("FINGERPRINT_SECRET"))
        assertTrue(markdown.contains("尚无 Claude 运行记录"))
        assertTrue(markdown.contains("不代表真实设备上的全部采集路径已经验证"))
    }
}
