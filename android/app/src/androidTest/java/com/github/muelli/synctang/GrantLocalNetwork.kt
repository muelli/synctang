// SPDX-License-Identifier: AGPL-3.0-or-later
package com.github.muelli.synctang

import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry

/**
 * Answers yes to the local network permission ahead of time, on an Android that has it: an unlock asked for
 * from outside the app waits behind the system's question otherwise, and no test is there to answer it.
 */
internal fun grantLocalNetwork() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) return
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    instrumentation.uiAutomation.grantRuntimePermission(instrumentation.targetContext.packageName, LocalNetwork.PERMISSION)
}
