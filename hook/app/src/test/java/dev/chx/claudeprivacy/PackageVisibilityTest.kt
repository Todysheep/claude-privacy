package dev.chx.claudeprivacy

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PackageVisibilityTest {
    @Test fun storeExceptionOnlyRemovesTheStoreFromDirectQueryFiltering() {
        val others = setOf("com.onepassword.android", "com.google.android.apps.healthdata", "com.google.android.apps.maps")
        val flags = JSONObject().put("packages", true)
        for (setting in listOf(null, false, "true", JSONObject.NULL, true)) {
            flags.put("allowPlayStore", setting)
            assertEquals(if (setting == true) others else others + "com.android.vending", hiddenPackages(flags))
            assertTrue(hiddenPackages(JSONObject(flags.toString()).put("packages", false)).isEmpty())
        }
    }

    @Test fun backupPreservesExplicitChoiceAndDoesNotGrantAnExceptionToLegacyConfigs() {
        val defaults = JSONObject(File("../../apps/web/src/default-config.json").readText())
        val config = JSONObject(defaults.toString())
        val flags = config.getJSONObject("spoof")
        fun restore() = parseConfigBackup(config.toString(), defaults).getJSONObject("spoof")
        flags.remove("allowPlayStore")
        assertEquals(false, restore().get("allowPlayStore"))
        for (choice in listOf(true, false)) {
            flags.put("allowPlayStore", choice)
            assertEquals(choice, restore().get("allowPlayStore"))
        }
        flags.put("allowPlayStore", "true")
        assertThrows(IllegalArgumentException::class.java) { restore() }
    }
}
