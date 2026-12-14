// SPDX-License-Identifier: GPL-2.0-or-later
#include "bridge.h"
#include "dongle/dongle.h"
#include <algorithm>
#include <atomic>
#include <cerrno>
#include <cstddef>
#include <cstdio>
#include <cstring>
#include <mutex>
#include <poll.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <unistd.h>

namespace {
int channel = -1;
const char *firmware = nullptr;
std::atomic<bool> failed{false};
std::mutex writeMutex;

int connectChannel(const char *name) {
    sockaddr_un address{};
    address.sun_family = AF_UNIX;
    const size_t length = std::strlen(name);
    if (length >= sizeof(address.sun_path) - 1) return -1;
    std::memcpy(address.sun_path + 1, name, length);
    const int fd = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (fd < 0) return -1;
    if (connect(fd, reinterpret_cast<sockaddr *>(&address),
                offsetof(sockaddr_un, sun_path) + 1 + length) == 0) return fd;
    close(fd);
    return -1;
}

int receiveUsbFd() {
    char marker = 0;
    iovec data{&marker, 1};
    alignas(cmsghdr) char control[CMSG_SPACE(sizeof(int))]{};
    msghdr message{};
    message.msg_iov = &data;
    message.msg_iovlen = 1;
    message.msg_control = control;
    message.msg_controllen = sizeof(control);
    if (recvmsg(channel, &message, MSG_CMSG_CLOEXEC) != 1 || marker != 'U' ||
        (message.msg_flags & MSG_CTRUNC)) return -1;
    cmsghdr *entry = CMSG_FIRSTHDR(&message);
    if (!entry || entry->cmsg_level != SOL_SOCKET || entry->cmsg_type != SCM_RIGHTS ||
        entry->cmsg_len != CMSG_LEN(sizeof(int))) return -1;
    int fd = -1;
    std::memcpy(&fd, CMSG_DATA(entry), sizeof(fd));
    return fd;
}
}

const char *xowFirmwarePath() { return firmware; }

void sendFrame(uint8_t type, uint8_t slot, const std::array<uint8_t, 15> &report) {
    std::array<uint8_t, 17> frame{};
    frame[0] = type;
    frame[1] = slot;
    std::copy(report.begin(), report.end(), frame.begin() + 2);
    std::lock_guard<std::mutex> lock(writeMutex);
    size_t written = 0;
    while (written < frame.size()) {
        const auto result = send(channel, frame.data() + written, frame.size() - written, MSG_NOSIGNAL);
        if (result < 0 && errno == EINTR) continue;
        if (result <= 0) { failed = true; return; }
        written += static_cast<size_t>(result);
    }
}

int main(int argc, char **argv) {
    if (argc != 3) return 2;
    firmware = argv[2];
    channel = connectChannel(argv[1]);
    if (channel < 0) return 3;
    const int usb = receiveUsbFd();
    if (usb < 0) return 4;
    timeval timeout{2, 0};
    setsockopt(channel, SOL_SOCKET, SO_SNDTIMEO, &timeout, sizeof(timeout));
    try {
        Dongle dongle(std::make_unique<UsbDevice>(usb, [] { failed = true; }));
        if (failed) return 5;
        sendFrame('R', 0);
        while (!failed) {
            pollfd request{channel, POLLIN, 0};
            const int ready = poll(&request, 1, 250);
            if (ready < 0 && errno == EINTR) continue;
            if (ready < 0 || (request.revents & (POLLHUP | POLLERR | POLLNVAL))) break;
            if (!(request.revents & POLLIN)) continue;
            char command = 0;
            if (read(channel, &command, 1) != 1 || command == 'Q') break;
            if (command == 'P') dongle.setPairingStatus(true);
        }
    } catch (const std::exception &error) {
        std::fprintf(stderr, "xow: %s\n", error.what());
        sendFrame('E', 0);
        return 5;
    }
    close(channel);
    return failed ? 5 : 0;
}
