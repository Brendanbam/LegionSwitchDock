package com.legion.switchdock.data

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.input.InputManager
import android.hardware.usb.UsbManager
import android.os.BatteryManager
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import kotlin.math.abs
import kotlin.math.roundToInt

data class ControllerStatus(
    val deviceId: Int,
    val name: String,
    val vendorId: Int,
    val productId: Int,
    val batteryPercent: Int? // null if controller doesn't report battery over HID
)

data class UsbDeviceStatus(
    val name: String,
    val vendorId: Int,
    val productId: Int
) {
    val hardwareId: String
        get() = usbHardwareId(vendorId, productId)

    val isXboxWirelessAdapter: Boolean
        get() = vendorId == 0x045e && productId in xboxWirelessAdapterProducts

    val displayName: String
        get() = if (isXboxWirelessAdapter) "Xbox Wireless Adapter" else name

    fun matches(controller: ControllerStatus): Boolean =
        vendorId != 0 && productId != 0 &&
            vendorId == controller.vendorId && productId == controller.productId
}

private val xboxWirelessAdapterProducts = setOf(0x02e6, 0x02fe, 0x091e)

private fun usbHardwareId(vendorId: Int, productId: Int): String =
    "${vendorId.toString(16).padStart(4, '0')}:${productId.toString(16).padStart(4, '0')}"

data class DockHealthSnapshot(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val temperatureC: Float,
    val wattsEstimate: Float,
    val isThermalWarning: Boolean,
    val controllers: List<ControllerStatus>
)

object DockHealthMonitor {
    private const val THERMAL_WARN_THRESHOLD_C = 41.0f

    fun readSnapshot(context: Context): DockHealthSnapshot {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
        val isCharging = bm.isCharging

        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300) ?: 300
        val tempC = tempTenths / 10.0f

        val voltageMv = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 3850) ?: 3850
        val currentUa = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        // Some Android kernels report mA instead of uA; normalize heuristically
        val currentMa = if (abs(currentUa) > 20_000) abs(currentUa) / 1000f else abs(currentUa).toFloat()
        val watts = ((voltageMv / 1000f) * (currentMa / 1000f) * 10f).roundToInt() / 10f

        val controllers = readConnectedControllers(context)

        return DockHealthSnapshot(
            batteryPercent = pct,
            isCharging = isCharging,
            temperatureC = tempC,
            wattsEstimate = watts,
            isThermalWarning = tempC >= THERMAL_WARN_THRESHOLD_C,
            controllers = controllers
        )
    }

    fun readConnectedControllers(context: Context): List<ControllerStatus> {
        val im = context.getSystemService(Context.INPUT_SERVICE) as InputManager
        val list = mutableListOf<ControllerStatus>()
        for (id in im.inputDeviceIds) {
            val dev = im.getInputDevice(id) ?: continue
            if (!dev.isController()) continue

            val batteryState = runCatching { dev.batteryState }.getOrNull()
            val batteryPct = if (batteryState != null && batteryState.isPresent && batteryState.capacity >= 0f) {
                (batteryState.capacity * 100f).roundToInt().coerceIn(0, 100)
            } else {
                null
            }
            list.add(
                ControllerStatus(
                    deviceId = id,
                    name = dev.name.ifBlank { "Controller" },
                    vendorId = dev.vendorId,
                    productId = dev.productId,
                    batteryPercent = batteryPct
                )
            )
        }
        return list
    }

    fun readUsbDevices(context: Context): List<UsbDeviceStatus> =
        context.getSystemService(UsbManager::class.java)?.deviceList?.values.orEmpty()
            .map { device ->
                UsbDeviceStatus(
                    name = device.productName?.takeIf { it.isNotBlank() } ?: "USB device",
                    vendorId = device.vendorId,
                    productId = device.productId
                )
            }
            .sortedWith(compareBy({ it.name }, { it.vendorId }, { it.productId }))

    fun controllerDetectionReport(context: Context): String {
        val devices = readUsbDevices(context)
        val externalInputs = context.getSystemService(InputManager::class.java)
            ?.let { manager -> manager.inputDeviceIds.map(manager::getInputDevice).filterNotNull() }
            .orEmpty()
            .filter { it.isExternal && !it.isVirtual }
        return buildString {
            appendLine("USB devices visible to the app")
            if (devices.isEmpty()) appendLine("None")
            devices.forEach { appendLine("${it.displayName} [${it.hardwareId}]") }
            appendLine()
            appendLine("External Android input devices")
            if (externalInputs.isEmpty()) appendLine("None")
            externalInputs.forEach { device ->
                val id = usbHardwareId(device.vendorId, device.productId)
                val classification = if (device.isController()) "gamepad" else "other input"
                appendLine("${device.name} [$id] · $classification · sources 0x${device.sources.toString(16)}")
            }
        }.trimEnd()
    }

    /**
     * Tries to open Lenovo Game Assistant / Battery settings so the user can enable Bypass Charging
     * for docked apps on the Legion Y700.
     */
    fun openBypassChargingSettings(context: Context) {
        val candidatePackages = listOf(
            "com.lenovo.gameassistant",
            "com.zui.gameassistant",
            "com.lenovo.legionzone"
        )
        val pm = context.packageManager
        for (pkg in candidatePackages) {
            val launch = pm.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching {
                    context.startActivity(launch)
                    return
                }
            }
        }
        val batteryIntent = Intent(Intent.ACTION_POWER_USAGE_SUMMARY).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(batteryIntent) }
            .onFailure {
                context.startActivity(
                    Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
    }
}

internal fun InputDevice.isController(): Boolean {
    if (isVirtual) return false
    if (supportsSource(InputDevice.SOURCE_GAMEPAD) || supportsSource(InputDevice.SOURCE_JOYSTICK)) return true
    val dpad = supportsSource(InputDevice.SOURCE_DPAD)
    val externalKeyboard = isExternal && supportsSource(InputDevice.SOURCE_KEYBOARD)
    if (!dpad && !externalKeyboard) return false
    val buttons = hasKeys(
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_START,
        KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1
    )
    return (dpad && (buttons[0] || buttons[1])) ||
        (externalKeyboard && buttons[0] && buttons[1] && (buttons[2] || (buttons[3] && buttons[4])))
}
