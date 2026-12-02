package com.lanphotonas.app.network

import org.junit.Assert.assertEquals
import org.junit.Test

class ServerLicenseStatusTest {
    @Test
    fun remainingSlotsUsesTrialLimitMinusCompletedMedia() {
        val status = ServerLicenseStatus(
            trialLimit = 100,
            currentCount = 15,
        )

        assertEquals(85, status.remainingTrialSlots)
    }

    @Test
    fun remainingSlotsNeverBecomesNegative() {
        val status = ServerLicenseStatus(
            trialLimit = 100,
            currentCount = 951,
        )

        assertEquals(0, status.remainingTrialSlots)
    }

    @Test
    fun proIgnoresTrialLimit() {
        val status = ServerLicenseStatus(
            isPro = true,
            trialLimit = 100,
            currentCount = 951,
        )

        assertEquals(Int.MAX_VALUE, status.remainingTrialSlots)
    }
}
