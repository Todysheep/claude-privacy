package dev.chx.claudeprivacy

import org.junit.Assert.*
import org.junit.Test

class ProtectionPolicyTest {
    @Test fun blockRevokesBeforeWritingAndAlwaysExitsWhenAnExternalOperationFails() {
        // The pure coordinator is tested without Android root, storage, or process termination.
        for (failure in listOf("", "revoke", "record")) {
            val calls = mutableListOf<String>()
            enforceCollectionBlock(
                revoke = { calls.add("revoke"); if (failure == "revoke") error("root unavailable") },
                record = { calls.add("record"); if (failure == "record") error("storage unavailable") },
                exit = { calls.add("exit") },
                onFailure = { calls.add("failure") },
            )
            assertEquals(when (failure) {
                "revoke" -> listOf("revoke", "failure", "exit")
                "record" -> listOf("revoke", "record", "failure", "exit")
                else -> listOf("revoke", "record", "exit")
            }, calls)
        }
    }
    @Test fun unknownCollectionOnlyKillsInBlockModeAndTrustIsReversible() {
        val signal = collectionSignal("setting", "unreviewed_setting", emptySet())
        assertFalse(signal.known)
        assertFalse(signal.id.contains("unreviewed_setting"))
        assertEquals(CollectionAction.OBSERVED, collectionAction(GuardMode.OBSERVE, signal, emptySet()))
        assertEquals(CollectionAction.BLOCKED, collectionAction(GuardMode.BLOCK, signal, emptySet()))
        assertEquals(CollectionAction.TRUSTED, collectionAction(GuardMode.BLOCK, signal, setOf(signal.id)))
        assertEquals(CollectionAction.BLOCKED, collectionAction(GuardMode.BLOCK, signal, emptySet()))
        assertEquals(CollectionAction.IGNORED, collectionAction(GuardMode.OFF, signal, emptySet()))
        val known = collectionSignal("setting", "android_id", setOf("android_id"))
        assertEquals(CollectionAction.OBSERVED, collectionAction(GuardMode.BLOCK, known, emptySet()))
    }

    @Test fun coarseLocationsCannotDiscloseFineCoordinatesAndStayWithinGeographicBounds() {
        for ((latitude, longitude) in listOf(37.7749 to -122.4194, 89.999 to 179.999, -89.999 to -179.999, 0.0 to 0.0)) {
            val fine = locationFix(latitude, longitude, true)
            assertEquals(latitude, fine.latitude, 0.0)
            assertEquals(longitude, fine.longitude, 0.0)
            val coarse = locationFix(latitude, longitude, false)
            assertTrue(coarse.latitude in -90.0..90.0)
            assertTrue(coarse.longitude in -180.0..180.0)
            assertTrue(coarse.accuracy >= 3000f)
            assertEquals(coarse, locationFix(latitude, longitude, false))
        }
    }

    @Test fun wifiIdentityIsStableAndLocallyAdministeredWithoutUsingRealHardware() {
        val first = wifiIdentity("0123456789abcdef")
        assertEquals(first, wifiIdentity("0123456789abcdef"))
        assertNotEquals(first, wifiIdentity("fedcba9876543210"))
        assertTrue(first.matches(Regex("02(:[0-9a-f]{2}){5}")))
    }
}
