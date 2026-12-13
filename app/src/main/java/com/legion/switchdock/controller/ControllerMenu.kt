package com.legion.switchdock.controller

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.legion.switchdock.data.DockHealthMonitor
import com.legion.switchdock.data.HubTheme
import kotlinx.coroutines.delay

@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun ControllerMenu(
    state: HubControllerState,
    theme: HubTheme,
    onOpenBluetooth: () -> Unit,
    focusedIndex: Int? = null
) {
    val context = LocalContext.current
    var usbDevices by remember(context) { mutableStateOf(DockHealthMonitor.readUsbDevices(context)) }
    LaunchedEffect(context) {
        while (true) {
            if (context.isControllerMenuVisible()) usbDevices = DockHealthMonitor.readUsbDevices(context)
            delay(1000)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (focusedIndex != null) {
            Text(
                "↑ ↓ Choose · ← Player 1 · → Player 2 · A Enable/Disable · X Clear · Y Bluetooth",
                color = theme.textSecondary,
                fontSize = 13.sp
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(PlayerSlot.ONE to state.routing.playerOne, PlayerSlot.TWO to state.routing.playerTwo)
                .forEach { (slot, id) ->
                    val name = state.devices.firstOrNull { it.deviceId == id }?.name
                    Text(
                        "${slot.label} · ${name ?: "Unassigned"}",
                        modifier = Modifier.weight(1f),
                        color = if (name == null) theme.textSecondary else theme.accent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
        }
        Text(
            "Player 1 navigates the Hub. Games manage their own player order.",
            color = theme.textSecondary,
            fontSize = 13.sp
        )
        if (state.devices.isEmpty()) {
            Text("No gamepads detected", color = theme.textSecondary, fontSize = 14.sp)
        }
        state.devices.forEachIndexed { index, device ->
            val focus = remember(device.deviceId) { BringIntoViewRequester() }
            val selected = index == focusedIndex
            LaunchedEffect(selected) {
                if (selected) focus.bringIntoView()
            }
            val slot = state.routing.player(device.deviceId)
            val enabled = device.deviceId !in state.routing.disabled
            val usb = usbDevices.firstOrNull { it.matches(device) }
            Surface(
                modifier = Modifier.bringIntoViewRequester(focus),
                color = theme.surfaceElevated,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (selected) theme.accent else theme.borderSubtle)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(device.name, color = theme.textPrimary, fontWeight = FontWeight.SemiBold)
                    val detail = buildList {
                        slot?.let { add(it.label) }
                        usb?.let { add("USB match · ${it.hardwareId}") }
                        device.batteryPercent?.let { add("$it%") }
                        if (!enabled) add("Disabled in Hub")
                    }
                    if (detail.isNotEmpty()) {
                        Text(detail.joinToString(" · "), color = theme.textSecondary, fontSize = 12.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        PlayerSlot.entries.forEach { target ->
                            ControllerButton(target.label, theme) { HubControllers.assign(device.deviceId, target) }
                        }
                        if (slot != null) {
                            ControllerButton("Clear", theme) { HubControllers.clear(device.deviceId) }
                        }
                        ControllerButton(if (enabled) "Disable" else "Enable", theme) {
                            HubControllers.toggle(device.deviceId)
                        }
                    }
                }
            }
        }
        Text(
            "Plug a wired pad or wireless receiver into the tablet or dock. Unplug it to disconnect.",
            color = theme.textSecondary,
            fontSize = 13.sp
        )
        usbDevices.forEach { usb ->
            if (state.devices.none(usb::matches)) {
                Text(
                    "${usb.name} (${usb.hardwareId}) · No matching Android gamepad",
                    color = theme.textSecondary,
                    fontSize = 12.sp
                )
            }
        }
        ControllerButton("Bluetooth devices", theme, onOpenBluetooth)
    }
}

@Composable
private fun ControllerButton(label: String, theme: HubTheme, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 7.dp)) {
        Text(label, color = theme.accent, fontSize = 13.sp)
    }
}

private fun Context.isControllerMenuVisible(): Boolean =
    (this as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) ?: true
