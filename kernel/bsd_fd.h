// SPDX-License-Identifier: GPL-3.0-or-later

// File-descriptor BSD calls (kernel/bsd_fd.cpp), kept apart from the arm64 trap layer
// so tests/host can run them.
#pragma once
#include <cstddef>
#include <cstdint>

namespace idroid::bsd_fd {

// Terminal queue controls (Darwin sys/ttycom.h). Flush takes a 32-bit mask;
// OutQ returns a 32-bit count. The caller handles guest memory transfers.
inline constexpr uint32_t kTtyFlush = 0x80047410u;
inline constexpr uint32_t kTtyOutQ = 0x40047473u;
// Returns a Darwin errno, 0 on success or -1 for an unrelated request.
int tty_queue_ioctl(int fd, uint32_t request, int32_t& value);

// getdirentries64(2): reads fd's directory entries into out (cap bytes), each packed as
// Darwin's struct dirent (64-bit inode). base, when given, is set to the directory
// offset the block starts at - XNU's basep, which libc's telldir cookies are fixed up
// from. Returns the byte count, or -1 with *err a Darwin errno.
int64_t getdirentries64(int fd, uint8_t* out, size_t cap, int64_t* base, int* err);

}  // namespace idroid::bsd_fd
