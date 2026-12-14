// SPDX-License-Identifier: GPL-2.0-or-later
#pragma once
#include <array>
#include <cstdio>
#include <cstdint>
#include <ctime>

const char *xowFirmwarePath();
void sendFrame(uint8_t type, uint8_t slot, const std::array<uint8_t, 15> &report = {});
