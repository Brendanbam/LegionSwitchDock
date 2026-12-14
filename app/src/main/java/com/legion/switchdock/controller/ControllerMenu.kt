package com.legion.switchdock.controller

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.legion.switchdock.data.ControllerStatus
import com.legion.switchdock.data.DockHealthMonitor
import com.legion.switchdock.data.DockHealthSnapshot
import com.legion.switchdock.data.HubTheme
import com.legion.switchdock.data.UsbDeviceStatus
import kotlinx.coroutines.delay

@Composable
internal fun ControllerMenu(
    setup: ControllerSetup,
    theme: HubTheme,
    health: DockHealthSnapshot,
    onOpenBluetooth: () -> Unit
) {
    val page = setup.page ?: return
    val state by HubControllers.state.collectAsState()
    val context = LocalContext.current
    val scroll = remember(page) { ScrollState(0) }
    val deviceIds = state.devices.mapTo(mutableSetOf()) { it.deviceId }
    LaunchedEffect(setup, deviceIds) { setup.keepConnected(deviceIds) }
    var usbDevices by remember(context) { mutableStateOf(DockHealthMonitor.readUsbDevices(context)) }
    LaunchedEffect(context) {
        val lifecycle = (context as? LifecycleOwner)?.lifecycle
        while (true) {
            if (lifecycle == null || lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                usbDevices = DockHealthMonitor.readUsbDevices(context)
            }
            delay(1000)
        }
    }

    Box(
        modifier = Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f))
            .clickable(onClickLabel = "Close controllers") { setup.close() }
            .padding(18.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 880.dp).fillMaxWidth().clickable { },
            color = theme.bgMid,
            shape = RoundedCornerShape(27.dp),
            border = BorderStroke(1.dp, theme.accent.copy(alpha = 0.46f))
        ) {
            Column(
                modifier = Modifier.verticalScroll(scroll).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(page.title, color = theme.textPrimary, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                    TextButton(onClick = setup::back) {
                        Text(if (page == ControllerPage.OVERVIEW) "Close" else "Back", color = theme.accent)
                    }
                }
                when (page) {
                    ControllerPage.OVERVIEW -> Overview(setup, state, theme, health, usbDevices, onOpenBluetooth)
                    ControllerPage.ORDER -> PlayerOrder(setup, state, theme)
                    ControllerPage.DEVICES -> Devices(setup, state, theme, usbDevices)
                    ControllerPage.HELP -> PairingHelp(theme, onOpenBluetooth)
                }
                Text(
                    when (page) {
                        ControllerPage.OVERVIEW -> "↑ ↓ Navigate   ·   A Open   ·   B Back"
                        ControllerPage.ORDER -> "← → Player slot   ·   Y Assign selected   ·   X Clear slot   ·   A Save   ·   B Cancel"
                        ControllerPage.DEVICES -> "↑ ↓ Choose device   ·   A Enable / disable   ·   Y Bluetooth   ·   B Back"
                        ControllerPage.HELP -> "A Bluetooth devices   ·   B Back"
                    },
                    color = theme.textSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun Overview(
    setup: ControllerSetup,
    state: HubControllerState,
    theme: HubTheme,
    health: DockHealthSnapshot,
    usbDevices: List<UsbDeviceStatus>,
    onOpenBluetooth: () -> Unit
) {
    val status: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(color = theme.surfaceElevated, shape = RoundedCornerShape(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(15.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.TabletAndroid, null, tint = theme.accent, modifier = Modifier.size(34.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Tablet", color = theme.textPrimary, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${health.batteryPercent}%${if (health.isCharging) " · Charging" else ""}" +
                                " · ${state.devices.size} gamepad${if (state.devices.size == 1) "" else "s"} detected",
                            color = theme.textSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            }
            PlayerCards(state, state.routing, theme)
            if (usbDevices.isNotEmpty()) {
                Text("${usbDevices.size} USB device${if (usbDevices.size == 1) "" else "s"} detected", color = theme.textSecondary, fontSize = 12.sp)
            }
        }
    }
    val actions: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            MenuAction("Change player order", "Assign Player 1 and Player 2", Icons.Rounded.SwapHoriz, 0, setup, theme, onOpenBluetooth)
            MenuAction("Connected devices", "Gamepads and USB receivers", Icons.Rounded.Usb, 1, setup, theme, onOpenBluetooth)
            MenuAction("Bluetooth devices", "Pair or manage wireless devices", Icons.Rounded.Bluetooth, 2, setup, theme, onOpenBluetooth)
            MenuAction("Pairing help", "Wired, USB receiver, and Bluetooth setup", Icons.Rounded.HelpOutline, 3, setup, theme, onOpenBluetooth)
        }
    }
    BoxWithConstraints {
        if (maxWidth >= 600.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                Box(Modifier.weight(1.25f)) { status() }
                Box(Modifier.weight(1f)) { actions() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                status()
                actions()
            }
        }
    }
}

@Composable
private fun MenuAction(
    title: String,
    description: String,
    icon: ImageVector,
    index: Int,
    setup: ControllerSetup,
    theme: HubTheme,
    onOpenBluetooth: () -> Unit
) {
    val focused = setup.focusedAction == index
    Surface(
        onClick = { setup.action(index, onOpenBluetooth) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (focused) theme.focusGlow else theme.surfaceElevated,
        border = BorderStroke(1.dp, if (focused) theme.accent else theme.borderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = if (focused) theme.accent else theme.textSecondary, modifier = Modifier.size(21.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = theme.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(description, color = theme.textSecondary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun PlayerCards(
    state: HubControllerState,
    routing: ControllerRouting,
    theme: HubTheme,
    setup: ControllerSetup? = null
) {
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        PlayerSlot.entries.forEach { player ->
            val device = state.devices.firstOrNull { it.deviceId == routing.deviceAt(player) }
            val selected = setup?.slot == player
            val cardModifier = Modifier.weight(1f)
            Surface(
                modifier = if (setup == null) cardModifier else cardModifier.clickable { setup.selectSlot(player) },
                shape = RoundedCornerShape(16.dp),
                color = if (selected) theme.focusGlow else theme.surfaceElevated,
                border = BorderStroke(1.dp, if (selected) theme.accent else theme.borderSubtle)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(player.label, color = if (selected) theme.accent else theme.textPrimary, fontWeight = FontWeight.SemiBold)
                    Icon(
                        Icons.Rounded.SportsEsports, null,
                        tint = if (device == null) theme.textMuted else theme.accent,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        device?.name ?: "Open slot",
                        color = theme.textSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    device?.batteryPercent?.let { Text("$it% battery", color = theme.textSecondary, fontSize = 11.sp) }
                }
            }
        }
    }
}

@Composable
private fun PlayerOrder(setup: ControllerSetup, state: HubControllerState, theme: HubTheme) {
    Text("Press L1 + R1 on a controller to claim the selected slot.", color = theme.textPrimary, fontSize = 16.sp)
    PlayerCards(state, setup.draft, theme, setup)
    if (state.devices.isEmpty()) {
        Text("Connect a controller to assign a player.", color = theme.textSecondary, fontSize = 13.sp)
    }
    state.devices.forEachIndexed { index, device ->
        DeviceRow(
            device = device,
            detail = "Assign to ${setup.slot.label}",
            focused = index == setup.focusedDevice.coerceAtMost(state.devices.lastIndex),
            theme = theme
        ) { setup.assign(device.deviceId) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = setup::clearSlot) { Text("Clear selected slot", color = theme.textSecondary) }
        TextButton(onClick = setup::save) { Text("Save order", color = theme.accent, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun Devices(
    setup: ControllerSetup,
    state: HubControllerState,
    theme: HubTheme,
    usbDevices: List<UsbDeviceStatus>
) {
    val context = LocalContext.current
    var reportCopied by remember { mutableStateOf(false) }
    Text("Android gamepads", color = theme.textPrimary, fontWeight = FontWeight.SemiBold)
    if (state.devices.isEmpty()) Text("No gamepads detected", color = theme.textSecondary)
    state.devices.forEachIndexed { index, device ->
        val enabled = device.deviceId !in state.routing.disabled
        val matchingUsb = usbDevices.firstOrNull { it.matches(device) }
        val detail = buildList {
            state.routing.player(device.deviceId)?.let { add(it.label) }
            matchingUsb?.let { add("USB match · ${it.hardwareId}") }
            device.batteryPercent?.let { add("$it% battery") }
            add(if (enabled) "Enabled in Hub" else "Disabled in Hub")
        }.joinToString(" · ")
        DeviceRow(device, detail, index == setup.focusedDevice.coerceAtMost(state.devices.lastIndex), theme) {
            HubControllers.toggle(device.deviceId)
        }
    }
    Text("USB detection", color = theme.textPrimary, fontWeight = FontWeight.SemiBold)
    if (usbDevices.isEmpty()) {
        Text(
            "No USB devices visible to the app. Try a different data port or plug the receiver directly into the tablet with a USB data adapter.",
            color = theme.textSecondary,
            fontSize = 13.sp
        )
    }
    usbDevices.forEach { usb ->
        val matched = state.devices.any(usb::matches)
        Text("${usb.displayName} (${usb.hardwareId})", color = theme.textPrimary, fontSize = 13.sp)
        val status = when {
            matched -> "Matching Android gamepad detected"
            usb.isXboxWirelessAdapter ->
                "USB adapter detected. Start the Xbox Wireless driver below to connect a gamepad."
            else -> "USB device detected. Android is not reporting a matching gamepad."
        }
        Text(status, color = theme.textSecondary, fontSize = 12.sp)
    }
    TextButton(onClick = {
        context.getSystemService(ClipboardManager::class.java)?.let { clipboard ->
            clipboard.setPrimaryClip(ClipData.newPlainText("Controller detection", DockHealthMonitor.controllerDetectionReport(context)))
            reportCopied = true
        }
    }) {
        Text(if (reportCopied) "Detection report copied" else "Copy detection report", color = theme.accent)
    }
    if (usbDevices.any { it.isXboxWirelessAdapter }) XboxWirelessControls(theme)
}

@Composable
private fun XboxWirelessControls(theme: HubTheme) {
    val context = LocalContext.current
    val status by XboxWirelessDriver.status.collectAsState()
    val importFirmware = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) XboxWirelessDriver.importFirmware(context, uri)
    }
    Text("Xbox Wireless driver (preview)", color = theme.textPrimary, fontWeight = FontWeight.SemiBold)
    Text(status, color = theme.textSecondary, fontSize = 13.sp)
    if (!XboxWirelessDriver.hasFirmware(context)) {
        Text("Start Shizuku and import FW_ACC_00U.bin or xow_dongle.bin.", color = theme.textSecondary, fontSize = 12.sp)
        TextButton(onClick = { importFirmware.launch(arrayOf("*/*")) }) {
            Text("Import firmware", color = theme.accent)
        }
    } else {
        Row {
            TextButton(onClick = { XboxWirelessDriver.start(context) }) { Text("Start", color = theme.accent) }
            TextButton(onClick = XboxWirelessDriver::pair) { Text("Pair", color = theme.accent) }
            TextButton(onClick = XboxWirelessDriver::stop) { Text("Stop", color = theme.accent) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DeviceRow(device: ControllerStatus, detail: String, focused: Boolean, theme: HubTheme, onClick: () -> Unit) {
    val focus = remember(device.deviceId) { BringIntoViewRequester() }
    LaunchedEffect(focused) { if (focused) focus.bringIntoView() }
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().bringIntoViewRequester(focus),
        color = if (focused) theme.focusGlow else theme.surfaceElevated,
        border = BorderStroke(1.dp, if (focused) theme.accent else theme.borderSubtle),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.SportsEsports, null, tint = theme.accent, modifier = Modifier.size(22.dp))
            Column {
                Text(device.name, color = theme.textPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detail, color = theme.textSecondary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun PairingHelp(theme: HubTheme, onOpenBluetooth: () -> Unit) {
    Text("USB receiver", color = theme.textPrimary, fontWeight = FontWeight.SemiBold)
    Text("Plug the receiver into your tablet or dock, then turn on the controller and pair it with its receiver.", color = theme.textSecondary)
    Text("Wired USB", color = theme.textPrimary, fontWeight = FontWeight.SemiBold)
    Text("Connect the controller with a USB data cable. Check Connected devices once Android detects it.", color = theme.textSecondary)
    Text("Bluetooth", color = theme.textPrimary, fontWeight = FontWeight.SemiBold)
    Text("Put the controller in pairing mode, then select it from Bluetooth devices.", color = theme.textSecondary)
    TextButton(onClick = onOpenBluetooth) { Text("Open Bluetooth devices", color = theme.accent) }
}
