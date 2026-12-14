// SPDX-License-Identifier: GPL-2.0-or-later
#include "bridge.h"
#include "controller/input.h"
#include <algorithm>
#include <array>
#include <mutex>

namespace {
std::array<bool, 16> slots{};
std::mutex slotLock;
constexpr uint8_t noSlot = 0xff;
constexpr uint16_t buttonCodes[] = {
    BTN_A, BTN_B, 0, BTN_X, BTN_Y, 0, BTN_TL, BTN_TR, 0, 0, 0, BTN_START, 0, BTN_THUMBL, BTN_THUMBR
};
}

InputDevice::InputDevice(FeedbackReceived) { reportBytes[0] = 1; reportBytes[4] = 8; }

InputDevice::~InputDevice() {
    if (slot == noSlot) return;
    std::lock_guard<std::mutex> lock(slotLock);
    sendFrame('D', slot);
    slots[slot] = false;
}

void InputDevice::addKey(uint16_t) {}
void InputDevice::addAxis(uint16_t, AxisConfig) {}
void InputDevice::addFeedback(uint16_t) {}

void InputDevice::create(std::string, DeviceConfig) {
    std::lock_guard<std::mutex> lock(slotLock);
    const auto free = std::find(slots.begin(), slots.end(), false);
    if (free == slots.end()) return;
    slot = static_cast<uint8_t>(free - slots.begin());
    *free = true;
    sendFrame('C', slot, reportBytes);
}

void InputDevice::emitCode(uint16_t type, uint16_t code, int32_t value) {
    if (slot == noSlot) return;
    if (type == EV_SYN) {
        const int hats[3][3] = {{7, 0, 1}, {6, 8, 2}, {5, 4, 3}};
        reportBytes[4] = (reportBytes[4] & 0xf0) | hats[hatY + 1][hatX + 1];
        if (reportBytes != previousReport) {
            sendFrame('I', slot, reportBytes);
            previousReport = reportBytes;
        }
        return;
    }
    if (type == EV_KEY) {
        if (code == BTN_MODE || code == BTN_SELECT) {
            const int mask = code == BTN_MODE ? 0x10 : 0x20;
            reportBytes[4] = value ? reportBytes[4] | mask : reportBytes[4] & ~mask;
            return;
        }
        for (size_t i = 0; i < sizeof(buttonCodes) / sizeof(buttonCodes[0]); ++i) {
            if (buttonCodes[i] == 0 || buttonCodes[i] != code) continue;
            const int mask = 1 << (i % 8);
            uint8_t &byte = reportBytes[1 + i / 8];
            byte = value ? byte | mask : byte & ~mask;
            return;
        }
    }
    if (type != EV_ABS) return;
    int offset = 0;
    switch (code) {
        case ABS_X: offset = 5; break;
        case ABS_Y: offset = 7; break;
        case ABS_RX: offset = 9; break;
        case ABS_RY: offset = 11; break;
        case ABS_Z: reportBytes[13] = std::clamp(value, 0, 1023) >> 2; return;
        case ABS_RZ: reportBytes[14] = std::clamp(value, 0, 1023) >> 2; return;
        case ABS_HAT0X: hatX = std::clamp(value, -1, 1); return;
        case ABS_HAT0Y: hatY = std::clamp(value, -1, 1); return;
        default: return;
    }
    const auto bits = static_cast<uint16_t>(std::clamp(value, -32767, 32767));
    reportBytes[offset] = bits & 0xff;
    reportBytes[offset + 1] = bits >> 8;
}
