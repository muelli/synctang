// SPDX-License-Identifier: AGPL-3.0-or-later
package com.github.muelli.synctang.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.github.muelli.synctang.LocalNetwork

/**
 * Runs something that talks to a machine, after asking for the local network permission if it is not there.
 * It runs whatever the person answers: without the permission the relay still works. Android answers for them,
 * at once and with no dialog, after they have said no twice.
 */
@Composable
internal fun rememberLocalNetworkAsk(): (() -> Unit) -> Unit {
    val context = LocalContext.current
    var waiting by remember { mutableStateOf<(() -> Unit)?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        waiting?.invoke()
        waiting = null
    }
    return { then ->
        if (LocalNetwork.missing(context)) {
            waiting = then
            ask.launch(LocalNetwork.PERMISSION)
        } else {
            then()
        }
    }
}
