#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
base="$(cd "$(dirname "$0")" && pwd)"
source_commit=d335d6024f8380f52767a7de67727d9b2f867871
output="$(realpath -m "${1:?output executable required}")"
compiler="${XOW_CXX:-g++}"
scratch="$(mktemp -d)"
trap 'rm -rf "$scratch"' EXIT
if [[ -n "${XOW_SOURCE:-}" ]]; then
    git -C "$XOW_SOURCE" archive "$source_commit" | tar -x -C "$scratch"
else
    git -C "$scratch" init -q
    git -C "$scratch" fetch -q --depth 1 https://github.com/medusalix/xow.git "$source_commit"
    git -C "$scratch" checkout -q FETCH_HEAD
fi
python3 - "$scratch" <<'PY'
from pathlib import Path
import sys
root = Path(sys.argv[1])
usb = root / "dongle/usb.h"
source = usb.read_text()
source = source.replace("#include <libusb-1.0/libusb.h>", "")
source = source.replace("libusb_device *device", "int fd").replace("libusb_device_handle *handle", "int handle")
source = source[:source.index("/*\n * Provides access to USB devices")]
usb.write_text(source)
device = root / "controller/input.h"
source = device.read_text().replace("#include <linux/uinput.h>", "#include <linux/input.h>\n#include <array>")
start = source.index("    void readEvents();")
end = source.index("\n};", start)
source = source[:start] + """    void emitCode(uint16_t type, uint16_t code, int32_t value);
    uint8_t slot = 0xff;
    int hatX = 0, hatY = 0;
    std::array<uint8_t, 15> reportBytes{}, previousReport{};
""" + source[end:]
device.write_text(source)
PY
mkdir -p "$(dirname "$output")"
"$compiler" -std=c++17 -O2 -pthread -fPIE -pie ${XOW_CXXFLAGS:-} -I"$scratch" -I"$base" \
    -include "$base/bridge.h" '-DFIRMWARE=xowFirmwarePath()' \
    "$base/main.cpp" "$base/usb.cpp" "$base/input.cpp" \
    "$scratch"/dongle/{dongle,mt76}.cpp "$scratch"/controller/{controller,gip}.cpp \
    "$scratch"/utils/log.cpp -o "$output"
