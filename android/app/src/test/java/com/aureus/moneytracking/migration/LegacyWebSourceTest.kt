package com.aureus.moneytracking.migration

import java.io.IOException
import org.junit.Assert.assertThrows
import org.junit.Test

class LegacyWebSourceTest {
    @Test fun verifiedEmptyAndPreferenceOnlyStoresAreValidUnlessTheyConflict() {
        for (values in listOf(emptyMap(), mapOf("theme" to "dark"))) {
            verifyLegacySource(values, null)
            verifyLegacySource(values, values)
            assertThrows(IOException::class.java) { verifyLegacySource(values, mapOf("transactions" to "[]")) }
        }
    }

    @Test fun aPresentEmptyOrUnknownLedgerIsForTheDecoderToReject() {
        for (key in listOf("aureusLedgerV6", "aureusLedgerV7", "transactions", "subscriptions")) {
            verifyLegacySource(mapOf(key to ""), null)
        }
    }

    @Test fun compareRawStringsAndPresenceNotKeyOrder() {
        val archived = mapOf("aureusLedgerV6" to "original", "unknown" to "")
        verifyLegacySource(archived.toList().reversed().toMap(), archived)
        for (changed in listOf(archived + ("aureusLedgerV6" to "changed"), archived - "unknown", emptyMap())) {
            assertThrows(IOException::class.java) { verifyLegacySource(changed, archived) }
        }
    }
}
