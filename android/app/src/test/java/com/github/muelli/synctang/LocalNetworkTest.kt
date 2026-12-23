// SPDX-License-Identifier: AGPL-3.0-or-later
package com.github.muelli.synctang

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalNetworkTest {
    @Test
    fun `an Android before 17 has nothing to ask for`() {
        assertFalse(LocalNetwork.missing(36) { false })
    }

    @Test
    fun `Android 17 asks until it has been granted`() {
        assertTrue(LocalNetwork.missing(37) { false })
        assertFalse(LocalNetwork.missing(37) { true })
    }
}
