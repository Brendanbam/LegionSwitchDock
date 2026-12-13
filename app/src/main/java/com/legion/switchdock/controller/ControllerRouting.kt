package com.legion.switchdock.controller

internal enum class PlayerSlot(val label: String) {
    ONE("Player 1"),
    TWO("Player 2")
}

internal data class ControllerRouting(
    val playerOne: Int? = null,
    val playerTwo: Int? = null,
    val disabled: Set<Int> = emptySet()
) {
    fun player(deviceId: Int): PlayerSlot? = when (deviceId) {
        playerOne -> PlayerSlot.ONE
        playerTwo -> PlayerSlot.TWO
        else -> null
    }

    fun deviceAt(slot: PlayerSlot): Int? = when (slot) {
        PlayerSlot.ONE -> playerOne
        PlayerSlot.TWO -> playerTwo
    }

    fun assign(deviceId: Int, slot: PlayerSlot): ControllerRouting {
        val current = player(deviceId)
        return when (slot) {
            PlayerSlot.ONE -> copy(
                playerOne = deviceId,
                playerTwo = if (current == PlayerSlot.TWO) playerOne else playerTwo,
                disabled = disabled - deviceId
            )
            PlayerSlot.TWO -> copy(
                playerOne = if (current == PlayerSlot.ONE) playerTwo else playerOne,
                playerTwo = deviceId,
                disabled = disabled - deviceId
            )
        }
    }

    fun clear(deviceId: Int): ControllerRouting = copy(
        playerOne = playerOne?.takeUnless { it == deviceId },
        playerTwo = playerTwo?.takeUnless { it == deviceId }
    )

    fun toggle(deviceId: Int): ControllerRouting =
        if (deviceId in disabled) copy(disabled = disabled - deviceId)
        else clear(deviceId).copy(disabled = disabled + deviceId)

    fun keepConnected(deviceIds: Set<Int>): ControllerRouting = copy(
        playerOne = playerOne?.takeIf(deviceIds::contains),
        playerTwo = playerTwo?.takeIf(deviceIds::contains),
        disabled = disabled.intersect(deviceIds)
    )

    fun accepts(deviceId: Int, inControllerMenu: Boolean): Boolean =
        inControllerMenu || (deviceId !in disabled && (playerOne == null || playerOne == deviceId))
}
