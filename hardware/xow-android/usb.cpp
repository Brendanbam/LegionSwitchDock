// SPDX-License-Identifier: GPL-2.0-or-later
#include "dongle/usb.h"
#include <cerrno>
#include <linux/usbdevice_fs.h>
#include <sys/ioctl.h>
#include <unistd.h>

namespace {
constexpr unsigned timeoutMs = 1000;
}

UsbDevice::UsbDevice(int fd, Terminate stop) : handle(fd), terminate(std::move(stop)) {}
UsbDevice::~UsbDevice() { close(handle); }

void UsbDevice::controlTransfer(ControlPacket packet, bool write) {
    usbdevfs_ctrltransfer request{};
    request.bRequestType = write ? 0x40 : 0xc0;
    request.bRequest = packet.request;
    request.wValue = packet.value;
    request.wIndex = packet.index;
    request.wLength = packet.length;
    request.timeout = timeoutMs;
    request.data = packet.data;
    if (ioctl(handle, USBDEVFS_CONTROL, &request) != packet.length) terminate();
}

int UsbDevice::bulkRead(uint8_t endpoint, FixedBytes<USB_MAX_BULK_TRANSFER_SIZE> &buffer) {
    usbdevfs_bulktransfer request{};
    request.ep = endpoint | 0x80;
    request.len = buffer.size();
    request.timeout = timeoutMs;
    request.data = buffer.raw();
    const int result = ioctl(handle, USBDEVFS_BULK, &request);
    if (result >= 0) return result;
    if (errno == ETIMEDOUT || errno == EINTR) return 0;
    terminate();
    return -1;
}

bool UsbDevice::bulkWrite(uint8_t endpoint, Bytes &data) {
    usbdevfs_bulktransfer request{};
    request.ep = endpoint;
    request.len = data.size();
    request.timeout = timeoutMs;
    request.data = data.raw();
    if (ioctl(handle, USBDEVFS_BULK, &request) == static_cast<int>(data.size())) return true;
    terminate();
    return false;
}
