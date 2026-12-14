package com.legion.switchdock.controller

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.core.content.ContextCompat
import com.legion.switchdock.data.UsbDeviceStatus
import com.legion.switchdock.shizuku.ShizukuHelper
import com.legion.switchdock.shizuku.ShizukuStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.DataInputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

/** Hosts the separate xow process using a user-authorized USB connection and the Hub's UHID bridge. */
internal object XboxWirelessDriver {
    private const val USB_PERMISSION = "com.legion.switchdock.XBOX_USB_PERMISSION"
    private const val FIRMWARE_HASH = "48084d9fa53b9bb04358f3bb127b7495dc8f7bb0b3ca1437bd24ef2b6eabdf66"
    private const val MAX_FIRMWARE_BYTES = 512 * 1024
    private val main = Handler(Looper.getMainLooper())
    private val mutableStatus = MutableStateFlow("Driver stopped")
    val status = mutableStatus.asStateFlow()
    private var registered = false
    private var pendingDevice: String? = null
    private var session: Session? = null

    private fun firmware(context: Context) = File(context.filesDir, "xow-firmware.bin")
    private fun binary(context: Context) = File(context.applicationInfo.nativeLibraryDir, "libxow_adapter.so")

    fun hasFirmware(context: Context) = firmware(context).isFile

    fun importFirmware(context: Context, uri: Uri) {
        val app = context.applicationContext
        Thread({
            val result = runCatching {
                val bytes = app.contentResolver.openInputStream(uri)?.use { it.readNBytes(MAX_FIRMWARE_BYTES + 1) }
                    ?: error("Could not open the firmware file")
                val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                require(bytes.size <= MAX_FIRMWARE_BYTES && sha == FIRMWARE_HASH) {
                    "Select the original FW_ACC_00U.bin (or xow_dongle.bin)"
                }
                val target = firmware(app)
                val temporary = File.createTempFile("xow-firmware", ".tmp", app.filesDir)
                try {
                    temporary.writeBytes(bytes)
                    Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } finally {
                    temporary.delete()
                }
            }
            main.post { mutableStatus.value = result.fold({ "Firmware imported" }, { it.message ?: "Firmware import failed" }) }
        }, "xow-firmware").start()
    }

    fun start(context: Context) {
        val app = context.applicationContext
        if (session != null || pendingDevice != null) return
        if (!binary(app).canExecute()) return report("This APK has no Xbox adapter driver for this tablet's processor")
        if (!hasFirmware(app)) return report("Import the Xbox adapter firmware first")
        if (ShizukuHelper.getStatus() == ShizukuStatus.NEEDS_PERMISSION) {
            ShizukuHelper.requestPermission()
            return report("Grant Shizuku access, then start the driver again")
        }
        if (ShizukuHelper.getStatus() != ShizukuStatus.READY) return report("Start Shizuku first")
        val usb = app.getSystemService(UsbManager::class.java) ?: return report("USB host is unavailable")
        val device = usb.deviceList.values.firstOrNull { UsbDeviceStatus("", it.vendorId, it.productId).isXboxWirelessAdapter }
            ?: return report("Plug in the Xbox Wireless Adapter first")
        if (!registered) {
            val filter = IntentFilter(USB_PERMISSION).apply { addAction(UsbManager.ACTION_USB_DEVICE_DETACHED) }
            ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            registered = true
        }
        if (!usb.hasPermission(device)) {
            pendingDevice = device.deviceName
            report("Allow access to the Xbox adapter in Android's USB prompt")
            val response = PendingIntent.getBroadcast(
                app, 0, Intent(USB_PERMISSION).setPackage(app.packageName),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            if (runCatching { usb.requestPermission(device, response) }.isFailure) {
                pendingDevice = null
                report("Could not request USB permission")
            }
            return
        }
        launch(app, device, usb)
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java) ?: return
            when (intent.action) {
                USB_PERMISSION -> {
                    if (device.deviceName != pendingDevice) return
                    pendingDevice = null
                    val usb = context.getSystemService(UsbManager::class.java)
                    if (usb != null && usb.hasPermission(device)) launch(context.applicationContext, device, usb)
                    else report("USB access was declined")
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    if (device.deviceName == pendingDevice || device.deviceName == session?.device?.deviceName) {
                        stop()
                        report("Xbox adapter unplugged")
                    }
                }
            }
        }
    }

    private fun launch(context: Context, device: UsbDevice, usb: UsbManager) {
        if (session != null) return
        val active = Session(context, device, usb)
        session = active
        report("Starting Xbox adapter…")
        Thread(active::run, "xow-adapter").apply { isDaemon = true; start() }
        main.postDelayed({
            if (session === active && !active.ready) {
                stop()
                report("Xbox adapter did not initialize. Unplug it and try again")
            }
        }, 45_000)
    }

    fun pair() {
        val active = session ?: return report("Start the Xbox adapter driver first")
        if (!active.ready) return
        Thread({
            val sent = runCatching { active.socket?.outputStream?.write('P'.code) ?: error("Adapter stopped") }
            main.post { if (session === active) report(if (sent.isSuccess) "Pairing enabled. Press Pair on the Xbox controller" else "Could not start pairing") }
        }, "xow-pair").start()
    }

    fun stop() {
        pendingDevice = null
        val active = session
        session = null
        active?.cancel()
        report("Driver stopped")
    }

    private fun report(message: String) { mutableStatus.value = message }

    private class Session(val context: Context, val device: UsbDevice, val usb: UsbManager) {
        @Volatile var socket: LocalSocket? = null
        @Volatile var ready = false
        @Volatile private var stopped = false
        @Volatile private var server: LocalServerSocket? = null
        @Volatile private var process: Process? = null

        fun cancel() {
            stopped = true
            runCatching { socket?.close() }
            runCatching { server?.close() }
            process?.destroy()
        }

        private fun update(message: String) = main.post { if (session === this) report(message) }

        fun run() {
            try {
                check(!stopped)
                val shell = ShizukuHelper.shellServiceOrNull(context) ?: error("Shizuku bridge isn't ready. Try Start again")
                val intf = (0 until device.interfaceCount).map(device::getInterface).firstOrNull { it.id == 0 }
                    ?: error("No Xbox adapter USB interface found")
                val connection = usb.openDevice(device) ?: error("Could not open the Xbox adapter")
                try {
                    check(connection.claimInterface(intf, true)) { "Could not claim the Xbox adapter USB interface" }
                    try {
                        val socketName = "legion-xow-${UUID.randomUUID()}"
                        LocalServerSocket(socketName).use { listener ->
                            server = listener
                            check(!stopped)
                            val child = ProcessBuilder(binary(context).absolutePath, socketName, firmware(context).absolutePath)
                                .redirectErrorStream(true).start()
                            process = child
                            Thread({
                                runCatching { child.inputStream.use { input -> input.copyTo(java.io.OutputStream.nullOutputStream()) } }
                                if (!ready) runCatching { listener.close() }
                            }, "xow-log").apply { isDaemon = true; start() }
                            check(!stopped)
                            listener.accept().use { peer ->
                                socket = peer
                                check(!stopped && peer.peerCredentials.uid == android.os.Process.myUid())
                                ParcelFileDescriptor.fromFd(connection.fileDescriptor).use { descriptor ->
                                    peer.setFileDescriptorsForSend(arrayOf(descriptor.fileDescriptor))
                                    peer.outputStream.write('U'.code)
                                }
                                val handles = IntArray(16)
                                try {
                                    val stream = DataInputStream(peer.inputStream)
                                    while (!stopped) {
                                        val kind = stream.readUnsignedByte().toChar()
                                        val slot = stream.readUnsignedByte()
                                        val packet = ByteArray(15).also(stream::readFully)
                                        if (slot !in handles.indices) error("Driver sent an invalid controller slot")
                                        when (kind) {
                                            'R' -> {
                                                ready = true
                                                update("Adapter ready. Turn on your controller or choose Pair")
                                            }
                                            'C' -> {
                                                if (handles[slot] == 0) {
                                                    val id = shell.uhidCreateOnBus(
                                                        "Xbox Wireless Controller", 0x05, 0x045e, 0x02fd,
                                                        SteamControllerDriver.GAMEPAD_DESCRIPTOR
                                                    )
                                                    check(id > 0) { "Shizuku could not create the virtual gamepad" }
                                                    handles[slot] = id
                                                }
                                                shell.uhidInput(handles[slot], packet)
                                                update("${handles.count { it > 0 }} Xbox gamepad(s) connected")
                                            }
                                            'I' -> if (handles[slot] > 0) shell.uhidInput(handles[slot], packet)
                                            'D' -> if (handles[slot] > 0) {
                                                shell.uhidDestroy(handles[slot])
                                                handles[slot] = 0
                                                update("${handles.count { it > 0 }} Xbox gamepad(s) connected")
                                            }
                                            'E' -> error("Xbox adapter initialization failed. Reconnect the receiver and try again")
                                            else -> error("Unknown Xbox driver message")
                                        }
                                    }
                                } finally {
                                    handles.filter { it > 0 }.forEach { runCatching { shell.uhidDestroy(it) } }
                                }
                            }
                        }
                    } finally {
                        runCatching { connection.releaseInterface(intf) }
                    }
                } finally {
                    connection.close()
                }
            } catch (error: Exception) {
                if (!stopped) update(if (error is java.io.EOFException) "Xbox adapter driver disconnected" else error.message ?: "Xbox adapter driver stopped")
            } finally {
                cancel()
                main.post { if (session === this) session = null }
            }
        }
    }
}
