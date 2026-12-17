// SPDX-License-Identifier: AGPL-3.0-or-later
package com.github.muelli.synctang

import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.compose.ui.test.onRoot
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.github.muelli.synctang.ui.ContentMaxWidth
import com.github.muelli.synctang.ui.ListMaxWidth
import com.github.muelli.synctang.ui.LocalShortcuts
import com.github.muelli.synctang.ui.MachinesScreen
import com.github.muelli.synctang.ui.ReadyScreen
import com.github.muelli.synctang.ui.ScreenColumn
import com.github.muelli.synctang.ui.ShortcutRegistry
import com.github.muelli.synctang.ui.SynctangTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The layout in windows of the sizes the app is run in: a phone, a tablet or an unfolded foldable, and a desktop
 * window. The window is forced to a size, as a window of that size would be, so the test does not depend on the
 * screen the emulator happens to have. The right-click menu is tried with the mouse and the long press with a finger.
 */
class AdaptiveLayoutTest {

    @get:Rule
    val rule = createComposeRule()

    private val registry = ShortcutRegistry()
    private val one = Machine("MFZWI3D-BONSGYC-YLTMRWG-C43ENR5-QXGZDMM-FZWI3DP-BONSGYC-YLTMRWQ", "workstation")
    private val two = Machine("P56IOI7-MZJNU2Y-IQGDREY-DM2MGTI-MFZWI3D-BONSGYC-YLTMRWG-C43ENR5", "laptop")
    private val identity = Identity(one.deviceId, "04" + "ab".repeat(64), KeyHolderKey.Backing.TEE)
    private val calls = mutableListOf<String>()

    private fun show(window: DpSize, maxWidth: androidx.compose.ui.unit.Dp = ContentMaxWidth, content: @Composable () -> Unit) {
        rule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                CompositionLocalProvider(LocalShortcuts provides registry) {
                    SynctangTheme { ScreenColumn(maxWidth = maxWidth) { content() } }
                }
            }
        }
        rule.waitForIdle()
    }

    @Composable
    private fun machines() {
        MachinesScreen(
            UnlockUiState.Machines(listOf(one, two), identity),
            { calls += "unlock ${it.name}" }, { calls += "check ${it.name}" }, { calls += "forget ${it.name}" },
            { calls += "pair another" },
        )
    }

    private fun card(machine: Machine) = rule.onNodeWithTag("machine_row_${machine.deviceId}")

    @Test
    fun phoneListsMachinesOneUnderTheOther() {
        show(DpSize(400.dp, 800.dp), ListMaxWidth) { machines() }
        val first = card(one).getBoundsInRoot()
        val second = card(two).getBoundsInRoot()
        assertEquals("one column on a phone", first.left, second.left)
        assertTrue("the second card is under the first", second.top >= first.bottom)
    }

    @Test
    fun desktopWindowListsMachinesInTwoColumns() {
        show(DpSize(1200.dp, 800.dp), ListMaxWidth) { machines() }
        val first = card(one).getBoundsInRoot()
        val second = card(two).getBoundsInRoot()
        assertTrue("side by side: ${first.right} to ${second.left}", second.left >= first.right)
        assertEquals("on one row", first.top, second.top)
        // The list stops growing, and is centred.
        val width = second.right - first.left
        assertTrue("the list is ${width} wide, at most $ListMaxWidth", width <= ListMaxWidth)
    }

    @Test
    fun aSingleMachineScreenIsAReadableColumnInAWideWindow() {
        show(DpSize(1200.dp, 800.dp)) {
            ReadyScreen(UnlockUiState.Ready(one, identity), {}, {}, {}, {})
        }
        val unlock = rule.onNodeWithText("Unlock").getBoundsInRoot()
        assertTrue("the hero button is ${unlock.width} wide, at most $ContentMaxWidth", unlock.width <= ContentMaxWidth)
        // Centred: as far from the left edge as from the right.
        val root = rule.onRoot().getBoundsInRoot()
        assertEquals((unlock.left - root.left).value, (root.right - unlock.right).value, 1f)
    }

    @Test
    fun rightClickOnAMachineOffersItsActions() {
        show(DpSize(1200.dp, 800.dp), ListMaxWidth) { machines() }
        val forgets = rule.onAllNodesWithText("Forget this machine").fetchSemanticsNodes().size
        card(two).performMouseInput { rightClick() }
        // The menu is one more way to Forget, next to the button on each card.
        rule.onAllNodesWithText("Forget this machine").assertCountEquals(forgets + 1)
    }

    @Test
    fun longPressOnAMachineOffersTheSameActions() {
        show(DpSize(400.dp, 800.dp), ListMaxWidth) { machines() }
        val forgets = rule.onAllNodesWithText("Forget this machine").fetchSemanticsNodes().size
        // In the card's padding, where there is no button or chip to take the press.
        card(two).performTouchInput { longClick(Offset(8f, 8f)) }
        rule.onAllNodesWithText("Forget this machine").assertCountEquals(forgets + 1)
    }
}
