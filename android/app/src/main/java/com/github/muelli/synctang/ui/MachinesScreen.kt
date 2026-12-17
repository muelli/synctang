// SPDX-License-Identifier: AGPL-3.0-or-later
package com.github.muelli.synctang.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import com.github.muelli.synctang.Machine
import com.github.muelli.synctang.R
import com.github.muelli.synctang.Readiness
import com.github.muelli.synctang.UnlockUiState
import com.github.muelli.synctang.focusRing
import com.github.muelli.synctang.rememberAutoFocusRequester

/**
 * Two machines or more: one row for each, the one unlocked last first. A row is what the Ready screen is
 * for one machine: its name, what discovery last said of it, and its own Unlock. The first row's Unlock has
 * the key and the focus; every row up to the ninth also has Ctrl and its number, and the others are reached by
 * touch or by moving focus. Forgetting asks first.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MachinesScreen(
    state: UnlockUiState.Machines,
    onUnlock: (Machine) -> Unit,
    onCheckAgain: (Machine) -> Unit,
    onForget: (Machine) -> Unit,
    onPairAnother: () -> Unit,
) {
    ScreenHeader(stringResource(R.string.machines_title), stringResource(R.string.machines_hint))
    // Cards side by side where the window is wide enough for two, one under the other where it is not.
    // The order is the same either way, left to right and then down, so that the first card, which has
    // the focus and the Unlock key, is the first on the screen.
    val columns = if (windowWidth() >= TwoColumnsFrom) 2 else 1
    FlowRow(
        maxItemsInEachRow = columns,
        horizontalArrangement = Arrangement.spacedBy(Spacing.between),
        verticalArrangement = Arrangement.spacedBy(Spacing.between),
        modifier = Modifier.fillMaxWidth(),
    ) {
        state.machines.forEachIndexed { index, machine ->
            MachineRow(
                machine = machine,
                readiness = state.readiness[machine.deviceId] ?: Readiness(),
                first = index == 0,
                place = index + 1,
                onUnlock = { onUnlock(machine) },
                onPairAgain = onPairAnother,
                onCheckAgain = { onCheckAgain(machine) },
                onForget = { onForget(machine) },
                modifier = Modifier.weight(1f),
            )
        }
    }
    TextButton(
        onClick = onPairAnother,
        modifier = Modifier.shortcut(AppAction.PAIR_AGAIN, onInvoke = onPairAnother).focusRing(),
    ) {
        Text(stringResource(R.string.pair_again))
    }
}

@Composable
private fun MachineRow(
    machine: Machine,
    readiness: Readiness,
    first: Boolean,
    place: Int,
    onUnlock: () -> Unit,
    onPairAgain: () -> Unit,
    onCheckAgain: () -> Unit,
    onForget: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmForget by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    if (confirmForget) {
        ForgetDialog(machine, onConfirm = { confirmForget = false; onForget() }, onDismiss = { confirmForget = false })
    }
    val unlockFor = stringResource(
        if (machine.needsPairing) R.string.pair_machine_again_named else R.string.unlock_machine_named,
        machine.label(),
    )
    // A card for each machine, filled so that it reads as one thing against the surface: what is in it
    // belongs to this machine and to none of the others.
    ElevatedCard(
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = modifier.testTag("machine_row_${machine.deviceId}").contextMenu { menuOpen = true },
    ) {
    MachineMenu(
        open = menuOpen,
        machine = machine,
        onDismiss = { menuOpen = false },
        onPress = if (machine.needsPairing) onPairAgain else onUnlock,
        onCheckAgain = onCheckAgain,
        onForget = { confirmForget = true },
    )
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.small),
        modifier = Modifier.padding(Spacing.between),
    ) {
        Text(
            machine.label(),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        // Always shown: the name is the machine's own word and two machines can share one.
        Text(
            shortDeviceId(machine.deviceId),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (machine.needsPairing) {
            Text(stringResource(R.string.machine_needs_pairing), style = MaterialTheme.typography.bodyMedium)
        } else {
            ReadinessChip(readiness, onCheckNow = onCheckAgain)
        }
        Row {
            // Pairing again takes the place of Unlock for a machine that has this phone's old key.
            val action = when {
                machine.needsPairing && first -> AppAction.PAIR_THIS_AGAIN
                first -> AppAction.UNLOCK
                else -> AppAction.UNLOCK_THIS
            }
            val press = if (machine.needsPairing) onPairAgain else onUnlock
            // Ctrl+1 to Ctrl+9 press the button of the machine in that place, whatever it is for it.
            AppAction.unlockMachine(place)?.let { RegisterShortcut(it, onInvoke = press) }
            val buttonModifier = if (first) {
                Modifier.focusRequester(rememberAutoFocusRequester()).shortcut(action, onInvoke = press)
            } else {
                Modifier.shortcut(action, onInvoke = press)
            }
            Button(
                onClick = press,
                modifier = buttonModifier.semantics { contentDescription = unlockFor }.focusRing(),
            ) {
                if (!machine.needsPairing) {
                    Icon(Icons.Filled.Lock, contentDescription = null)
                    Spacer(Modifier.width(Spacing.small))
                }
                Text(stringResource(if (machine.needsPairing) R.string.pair_this_again else R.string.unlock_action))
            }
            Spacer(Modifier.width(Spacing.small))
            TextButton(
                onClick = { confirmForget = true },
                modifier = Modifier.shortcut(AppAction.FORGET) { confirmForget = true }.focusRing(),
            ) {
                Text(stringResource(R.string.forget_action))
            }
        }
    }
    }
}

/**
 * What a right click on a machine's card offers: the card's own actions, which are all on the card as well.
 * The shortcuts stay with the buttons on the card; a menu entry is only another way to press one.
 */
@Composable
private fun MachineMenu(
    open: Boolean,
    machine: Machine,
    onDismiss: () -> Unit,
    onPress: () -> Unit,
    onCheckAgain: () -> Unit,
    onForget: () -> Unit,
) {
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(stringResource(if (machine.needsPairing) R.string.pair_this_again else R.string.unlock_action)) },
            onClick = { onDismiss(); onPress() },
        )
        if (!machine.needsPairing) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.readiness_check_again)) },
                onClick = { onDismiss(); onCheckAgain() },
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.forget_action)) },
            onClick = { onDismiss(); onForget() },
        )
    }
}

/** Asks before a machine is taken off the phone, and says what that does and what it does not. */
@Composable
internal fun ForgetDialog(machine: Machine, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.forget_title, machine.label())) },
        text = { Text(stringResource(R.string.forget_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.shortcut(AppAction.FORGET_CONFIRM, onInvoke = onConfirm).focusRing()) {
                Text(stringResource(R.string.forget_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.shortcut(AppAction.FORGET_KEEP, onInvoke = onDismiss).focusRing()) {
                Text(stringResource(R.string.forget_cancel))
            }
        },
    )
}
