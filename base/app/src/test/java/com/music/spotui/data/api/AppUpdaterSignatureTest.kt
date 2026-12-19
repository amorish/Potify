/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.data.api

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterSignatureTest {
    @Test
    fun matchingSingleSignerSucceeds() {
        val res = AppUpdater.verifySignatures(
            archMulti = false,
            archCurrent = setOf("sigA"),
            archHistory = emptyList(),
            instMulti = false,
            instCurrent = setOf("sigA"),
        )
        assertTrue(res)
    }

    @Test
    fun unrotatedToRotatedUpgradeSucceeds() {
        val res = AppUpdater.verifySignatures(
            archMulti = false,
            archCurrent = setOf("sigB"),
            archHistory = listOf("sigA", "sigB"),
            instMulti = false,
            instCurrent = setOf("sigA"),
        )
        assertTrue(res)
    }

    @Test
    fun rotatedToRotatedReinstallSucceeds() {
        val res = AppUpdater.verifySignatures(
            archMulti = false,
            archCurrent = setOf("sigB"),
            archHistory = listOf("sigA", "sigB"),
            instMulti = false,
            instCurrent = setOf("sigB"),
        )
        assertTrue(res)
    }

    @Test
    fun rotatedToRetiredOnlyRejectionFails() {
        val res = AppUpdater.verifySignatures(
            archMulti = false,
            archCurrent = setOf("sigA"),
            archHistory = listOf("sigA"),
            instMulti = false,
            instCurrent = setOf("sigB"),
        )
        assertFalse(res)
    }

    @Test
    fun multiSignerMatchVsMismatch() {
        val match = AppUpdater.verifySignatures(
            archMulti = true,
            archCurrent = setOf("sig1", "sig2"),
            archHistory = emptyList(),
            instMulti = true,
            instCurrent = setOf("sig1", "sig2"),
        )
        assertTrue(match)

        val mismatch = AppUpdater.verifySignatures(
            archMulti = true,
            archCurrent = setOf("sig1", "sig3"),
            archHistory = emptyList(),
            instMulti = true,
            instCurrent = setOf("sig1", "sig2"),
        )
        assertFalse(mismatch)
    }

    @Test
    fun singleVsMultiRejection() {
        val res = AppUpdater.verifySignatures(
            archMulti = false,
            archCurrent = setOf("sig1"),
            archHistory = emptyList(),
            instMulti = true,
            instCurrent = setOf("sig1"),
        )
        assertFalse(res)
    }
}
