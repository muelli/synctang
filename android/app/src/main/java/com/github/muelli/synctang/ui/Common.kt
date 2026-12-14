// SPDX-License-Identifier: AGPL-3.0-or-later
package com.github.muelli.synctang.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.github.muelli.synctang.Identity
import com.github.muelli.synctang.KeyHolderKey
import com.github.muelli.synctang.Machine
import com.github.muelli.synctang.R
import com.github.muelli.synctang.focusRing

/** Spacing shared by every screen, so that they line up with each other. */
internal object Spacing {
    val screen = 24.dp
    val between = 16.dp
    val small = 8.dp
    val heroHeight = 64.dp
    val statusIcon = 48.dp
}

internal fun Machine.label(): String = name.ifBlank { deviceId }

/**
 * The colours of the person's own phone (Material You: taken from the wallpaper), light or dark as the system is.
 * minSdk is 31, which is where dynamic colour starts, so there is no other scheme to fall back to.
 */
@Composable
internal fun SynctangTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    MaterialTheme(colorScheme = scheme) {
        Surface(modifier = Modifier.fillMaxSize(), content = content)
    }
}

/** The scrolling column every screen is laid out in. */
@Composable
internal fun ScreenColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxSize()
            // Edge to edge, the window does not shrink for the keyboard: the column does.
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(Spacing.screen),
        verticalArrangement = Arrangement.spacedBy(Spacing.between),
        content = content,
    )
}

/** The top of every screen: what it is, and in a sentence what to do. */
@Composable
internal fun ScreenHeader(title: String, explanation: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.small)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        explanation?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The top of a screen that reports an outcome: a glyph, a headline, then the detail. */
@Composable
internal fun StatusHeader(icon: ImageVector, tint: Color, headline: String, detail: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.small)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(Spacing.statusIcon))
        Text(headline, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        detail?.let {
            SelectionContainer {
                Text(it, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/**
 * The machine a screen is about, by name: the one it gave, which proves nothing. The short Device ID is
 * beside it, because that is what tells two machines of one name apart; a screen that shows the identity in
 * full anyway leaves it out.
 */
@Composable
internal fun MachineName(machine: Machine, withShortId: Boolean = true) {
    if (machine.label().isBlank()) return
    Column {
        // On the label's own line, so that a screen is no taller for it: the code to compare, on the pairing
        // screen, must not be pushed off a small screen by the id.
        val heading = stringResource(R.string.unlock_machine)
        Text(
            if (withShortId && machine.name.isNotBlank()) "$heading \u00B7 ${shortDeviceId(machine.deviceId)}" else heading,
            style = MaterialTheme.typography.labelMedium,
        )
        Text(machine.label(), style = MaterialTheme.typography.titleLarge)
    }
}

/**
 * Who is asking, in two parts: whether the identity the machine proved
 * during the handshake is the one this phone was paired with, and that
 * identity itself. The name alone proves nothing; the machine chose it.
 */
@Composable
internal fun MachineIdentity(machine: Machine, peerId: String) {
    MachineName(machine, withShortId = false)
    val matches = sameDeviceId(peerId, machine.deviceId)
    // One thing to a screen reader: the verdict, not an icon and a sentence.
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Icon(
            if (matches) Icons.Filled.CheckCircle else Icons.Filled.Warning,
            contentDescription = null,
            tint = if (matches) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(Spacing.small))
        Text(
            stringResource(if (matches) R.string.identity_matches else R.string.identity_mismatch),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    Identifier(
        stringResource(R.string.unlock_request_identity),
        peerId,
        shortDeviceId(peerId),
        AppAction.TOGGLE_DEVICE_ID,
    )
}

/**
 * A long identifier in its short form, with the full value one tap
 * away and selectable, for comparing against what a machine prints.
 */
@Composable
internal fun Identifier(label: String, full: String, short: String, toggle: AppAction) {
    var expanded by rememberSaveable(full) { mutableStateOf(false) }
    Column {
        // Read together: a value with no name is no use to listen to.
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            SelectionContainer {
                Text(
                    if (expanded) full else short,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
        if (short != full) {
            // Said with what it applies to: there are two of these on
            // the approval screen, and "Show all" twice says nothing.
            val describe = stringResource(
                if (expanded) R.string.identifier_show_less_of else R.string.identifier_show_all_of,
                label,
            )
            TextButton(
                onClick = { expanded = !expanded },
                modifier = Modifier
                    .semantics { contentDescription = describe }
                    .shortcut(toggle) { expanded = !expanded }
                    .focusRing(),
            ) {
                Text(stringResource(if (expanded) R.string.identifier_show_less else R.string.identifier_show_all))
            }
        }
    }
}

/** A value in full, for the About screen. */
@Composable
internal fun Labelled(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        SelectionContainer {
            Text(value, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
        }
    }
}

/** The one thing a screen exists for, taller than the rest so it reads as such. */
internal fun Modifier.heroAction(): Modifier = fillMaxWidth().heightIn(min = Spacing.heroHeight)

@Composable
internal fun Identity.backingDescription(): String = when (backing) {
    KeyHolderKey.Backing.STRONGBOX -> stringResource(R.string.identity_backing_strongbox)
    KeyHolderKey.Backing.TEE -> stringResource(R.string.identity_backing_tee)
    KeyHolderKey.Backing.SOFTWARE -> stringResource(R.string.identity_backing_software)
}

internal fun Context.copyToClipboard(text: String) {
    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text))
}
