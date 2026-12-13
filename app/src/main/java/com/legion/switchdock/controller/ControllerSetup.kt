package com.legion.switchdock.controller

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.legion.switchdock.ControllerCommand

internal enum class ControllerPage(val title: String) {
    OVERVIEW("Controllers"), ORDER("Player order"), DEVICES("Connected devices"), HELP("Pairing help")
}

internal class ControllerSetup {
    var page by mutableStateOf<ControllerPage?>(null)
        private set
    var focusedAction by mutableIntStateOf(0)
        private set
    var focusedDevice by mutableIntStateOf(0)
        private set
    var slot by mutableStateOf(PlayerSlot.ONE)
        private set
    var draft by mutableStateOf(ControllerRouting())
        private set
    private val shoulders = ShoulderChord()

    fun open() {
        focusedAction = 0
        page = ControllerPage.OVERVIEW
    }

    fun close() {
        shoulders.reset()
        page = null
    }

    fun back() {
        shoulders.reset()
        if (page == ControllerPage.OVERVIEW) close() else page = ControllerPage.OVERVIEW
    }

    fun action(index: Int, onBluetooth: () -> Unit) {
        focusedAction = index
        when (index) {
            0 -> {
                draft = HubControllers.state.value.routing
                slot = PlayerSlot.ONE
                focusedDevice = 0
                shoulders.reset()
                page = ControllerPage.ORDER
            }
            1 -> {
                focusedDevice = 0
                page = ControllerPage.DEVICES
            }
            2 -> onBluetooth()
            3 -> page = ControllerPage.HELP
        }
    }

    fun selectSlot(target: PlayerSlot) {
        slot = target
    }

    fun assign(deviceId: Int) {
        if (HubControllers.state.value.devices.none { it.deviceId == deviceId }) return
        draft = liveDraft().assign(deviceId, slot)
        slot = if (slot == PlayerSlot.ONE) PlayerSlot.TWO else PlayerSlot.ONE
    }

    fun clearSlot() {
        val current = liveDraft()
        current.deviceAt(slot)?.let { draft = current.clear(it) }
    }

    fun save() {
        HubControllers.applyOrder(liveDraft())
        back()
    }

    private fun liveDraft(): ControllerRouting =
        draft.keepConnected(HubControllers.state.value.devices.mapTo(mutableSetOf()) { it.deviceId })

    fun handleShoulder(event: KeyEvent): Boolean {
        if (page != ControllerPage.ORDER) return false
        val side = when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_L1 -> 1
            KeyEvent.KEYCODE_BUTTON_R1 -> 2
            else -> return false
        }
        if (event.action == KeyEvent.ACTION_UP) shoulders.release(event.deviceId, side)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && !event.isCanceled &&
            HubControllers.state.value.devices.any { it.deviceId == event.deviceId } &&
            shoulders.press(event.deviceId, side)
        ) {
            assign(event.deviceId)
        }
        return true
    }

    fun resetShoulders() = shoulders.reset()

    fun keepConnected(deviceIds: Set<Int>) {
        shoulders.keepConnected(deviceIds)
        if (page == ControllerPage.ORDER) draft = draft.keepConnected(deviceIds)
    }

    fun handle(command: ControllerCommand, onBluetooth: () -> Unit) {
        if (command == ControllerCommand.B_BACK || command == ControllerCommand.START_MENU) {
            back()
            return
        }
        val devices = HubControllers.state.value.devices
        val count = devices.size.coerceAtLeast(1)
        val index = focusedDevice.coerceIn(0, count - 1)
        when (page) {
            ControllerPage.OVERVIEW -> when (command) {
                ControllerCommand.UP, ControllerCommand.L1_PREV -> focusedAction = (focusedAction + 3) % 4
                ControllerCommand.DOWN, ControllerCommand.R1_NEXT -> focusedAction = (focusedAction + 1) % 4
                ControllerCommand.A_CONFIRM -> action(focusedAction, onBluetooth)
                else -> Unit
            }
            ControllerPage.ORDER -> when (command) {
                ControllerCommand.LEFT -> selectSlot(PlayerSlot.ONE)
                ControllerCommand.RIGHT -> selectSlot(PlayerSlot.TWO)
                ControllerCommand.UP -> focusedDevice = (index - 1 + count) % count
                ControllerCommand.DOWN -> focusedDevice = (index + 1) % count
                ControllerCommand.Y_DRAWER -> devices.getOrNull(index)?.let { assign(it.deviceId) }
                ControllerCommand.X_ACTION -> clearSlot()
                ControllerCommand.A_CONFIRM -> save()
                else -> Unit
            }
            ControllerPage.DEVICES -> when (command) {
                ControllerCommand.UP, ControllerCommand.L1_PREV -> focusedDevice = (index - 1 + count) % count
                ControllerCommand.DOWN, ControllerCommand.R1_NEXT -> focusedDevice = (index + 1) % count
                ControllerCommand.A_CONFIRM -> devices.getOrNull(index)?.let { HubControllers.toggle(it.deviceId) }
                ControllerCommand.Y_DRAWER -> onBluetooth()
                else -> Unit
            }
            ControllerPage.HELP -> if (command == ControllerCommand.A_CONFIRM) onBluetooth()
            null -> Unit
        }
    }
}

/** Requires a new chord on one device, even when Android dispatches the same key twice. */
internal class ShoulderChord {
    private val held = mutableMapOf<Int, Int>()

    fun press(deviceId: Int, side: Int): Boolean {
        val before = held[deviceId] ?: 0
        val after = before or side
        held[deviceId] = after
        return before != 3 && after == 3
    }

    fun release(deviceId: Int, side: Int) {
        val after = (held[deviceId] ?: 0) and side.inv()
        if (after == 0) held.remove(deviceId) else held[deviceId] = after
    }

    fun reset() = held.clear()

    fun keepConnected(deviceIds: Set<Int>) {
        held.keys.retainAll(deviceIds)
    }
}
