package com.legion.switchdock.controller

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputEvent
import com.legion.switchdock.data.ControllerStatus
import com.legion.switchdock.data.DockHealthMonitor
import com.legion.switchdock.data.isController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class HubControllerState(
    val devices: List<ControllerStatus> = emptyList(),
    val routing: ControllerRouting = ControllerRouting()
)

/** Session assignments shared between the tablet and TV; third-party apps own their player order. */
internal object HubControllers {
    private val mutableState = MutableStateFlow(HubControllerState())
    val state = mutableState.asStateFlow()
    private var initialized = false

    fun start(context: Context) {
        if (initialized) return
        val appContext = context.applicationContext
        val inputs = appContext.getSystemService(InputManager::class.java) ?: return
        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) = refresh(appContext)
            override fun onInputDeviceChanged(deviceId: Int) = refresh(appContext)
            override fun onInputDeviceRemoved(deviceId: Int) = refresh(appContext)
        }
        inputs.registerInputDeviceListener(listener, Handler(Looper.getMainLooper()))
        initialized = true
        refresh(appContext)
    }

    private fun refresh(context: Context) {
        val devices = DockHealthMonitor.readConnectedControllers(context)
        val connectedIds = devices.mapTo(mutableSetOf()) { it.deviceId }
        val routing = mutableState.value.routing.keepConnected(connectedIds)
        mutableState.value = HubControllerState(devices, routing)
    }

    fun toggle(deviceId: Int) = change(deviceId) { toggle(deviceId) }

    fun applyOrder(order: ControllerRouting) {
        val current = mutableState.value
        val valid = order.keepConnected(current.devices.mapTo(mutableSetOf()) { it.deviceId })
        val assigned = listOfNotNull(valid.playerOne, valid.playerTwo).toSet()
        mutableState.value = current.copy(
            routing = current.routing.copy(
                playerOne = valid.playerOne,
                playerTwo = valid.playerTwo,
                disabled = current.routing.disabled - assigned
            )
        )
    }

    fun hasNoEnabledControllers(): Boolean = state.value.let { snapshot ->
        snapshot.devices.none { it.deviceId !in snapshot.routing.disabled }
    }

    private fun change(deviceId: Int, update: ControllerRouting.() -> ControllerRouting) {
        val current = mutableState.value
        if (current.devices.any { it.deviceId == deviceId }) {
            mutableState.value = current.copy(routing = current.routing.update())
        }
    }

    fun blocks(event: InputEvent, inControllerMenu: Boolean): Boolean {
        val current = mutableState.value
        if (current.routing.playerOne == null && current.routing.disabled.isEmpty()) return false
        if (current.routing.accepts(event.deviceId, inControllerMenu)) return false
        return current.devices.any { it.deviceId == event.deviceId } || event.device?.isController() == true
    }
}
