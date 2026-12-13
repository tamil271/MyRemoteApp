package com.universalremote.core.model

import kotlinx.serialization.Serializable

/**
 * Standardized universal remote command types.
 * UI layers dispatch these commands without knowing device-specific protocols.
 */
@Serializable
enum class RemoteCommandType {
    POWER,
    POWER_ON,
    POWER_OFF,
    UP,
    DOWN,
    LEFT,
    RIGHT,
    OK,
    BACK,
    HOME,
    MENU,
    VOLUME_UP,
    VOLUME_DOWN,
    MUTE,
    CHANNEL_UP,
    CHANNEL_DOWN,
    PLAY,
    PAUSE,
    STOP,
    REWIND,
    FAST_FORWARD,
    NUMBER_0,
    NUMBER_1,
    NUMBER_2,
    NUMBER_3,
    NUMBER_4,
    NUMBER_5,
    NUMBER_6,
    NUMBER_7,
    NUMBER_8,
    NUMBER_9,
    TEXT_INPUT,
    VOICE_SEARCH,
    INPUT_SOURCE,
    GUIDE,
    SETTINGS,
    INFO,
    EXIT;

    companion object {
        fun fromDigit(digit: Int): RemoteCommandType = when (digit) {
            0 -> NUMBER_0
            1 -> NUMBER_1
            2 -> NUMBER_2
            3 -> NUMBER_3
            4 -> NUMBER_4
            5 -> NUMBER_5
            6 -> NUMBER_6
            7 -> NUMBER_7
            8 -> NUMBER_8
            9 -> NUMBER_9
            else -> throw IllegalArgumentException("Invalid digit: $digit")
        }
    }
}

/**
 * Universal command dispatched through the CommandRouter.
 */
@Serializable
data class RemoteCommand(
    val type: RemoteCommandType,
    val payload: String? = null,
    val repeatCount: Int = 1
)
