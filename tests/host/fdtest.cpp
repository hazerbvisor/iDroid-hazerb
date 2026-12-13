// SPDX-License-Identifier: GPL-3.0-or-later

// Host tests of terminal queues and getdirentries64 (kernel/bsd_fd.cpp): the entries come back as Darwin's
// struct dirent (64-bit inode), and basep is the offset the block starts at. XNU's
// getdirentries_common returns loff, the offset before the read
// (getdirentries(2): "the position of the block read"), and libc fixes its telldir
// cookies up from it (_fixtelldir); returning the offset after the read instead made a
// seek back to basep skip the block just read.
//   scripts/test-host.sh
#include <dirent.h>
#include <fcntl.h>
#include <poll.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <termios.h>
#include <unistd.h>

#include <cstdarg>
#include <cstdio>
#include <cstdlib>
#include <cstring>

#include "../../kernel/bsd_fd.h"
#include "../../kernel/darwin.h"

namespace idroid {
uint32_t g_log_mask = 0;
void logf(const char* fmt, ...) {
  va_list ap;
  va_start(ap, fmt);
  vfprintf(stderr, fmt, ap);
  va_end(ap);
  fputc(10, stderr);
}
[[noreturn]] void fatal(const char* fmt, ...) {
  va_list ap;
  va_start(ap, fmt);
  vfprintf(stderr, fmt, ap);
  va_end(ap);
  fputc(10, stderr);
  abort();
}
}  // namespace idroid

using namespace idroid;

static int failures;

static void check(bool ok, const char* what) {
  if (!ok) {
    fprintf(stderr, "FAIL %s\n", what);
    ++failures;
  } else {
    printf("ok %s\n", what);
  }
}

// One Darwin struct dirent (64-bit inode) in a returned block.
struct Entry {
  uint64_t ino, seekoff;
  uint16_t reclen, namlen;
  uint8_t type;
  const char* name;
};

static Entry entry(const uint8_t* p) {
  Entry e{};
  memcpy(&e.ino, p, 8);
  memcpy(&e.seekoff, p + 8, 8);
  memcpy(&e.reclen, p + 16, 2);
  memcpy(&e.namlen, p + 18, 2);
  e.type = p[20];
  e.name = reinterpret_cast<const char*>(p + 21);
  return e;
}

// Calls getdirentries64 on fd; returns the byte count (-1 on error).
static int64_t getdents(int fd, uint8_t* buf, size_t cap, int64_t* base, int* err) {
  *base = -1;
  *err = 0;
  return bsd_fd::getdirentries64(fd, buf, cap, base, err);
}

// Run the Darwin requests used by Terminal clients against a real host PTY.
// Both ends are nonblocking so a broken flush or flow-control mapping cannot hang a read.
static void terminal_queues() {
  int master = posix_openpt(O_RDWR | O_NOCTTY | O_NONBLOCK);
  char slave_name[128];
  if (master < 0 || grantpt(master) || unlockpt(master) ||
      ptsname_r(master, slave_name, sizeof slave_name)) {
    check(false, "open test PTY");
    if (master >= 0) close(master);
    return;
  }
  int slave = open(slave_name, O_RDWR | O_NOCTTY | O_NONBLOCK);
  auto set_raw = [](int fd) {
    termios t{};
    if (tcgetattr(fd, &t)) return false;
    cfmakeraw(&t);
    return tcsetattr(fd, TCSANOW, &t) == 0;
  };
  if (slave < 0 || !set_raw(slave)) {
    check(false, "set raw PTY");
    if (slave >= 0) close(slave);
    close(master);
    return;
  }
  using bsd_fd::tty_queue_ioctl;
  auto input = [&] {
    pollfd p{slave, POLLIN, 0};
    return write(master, "x", 1) == 1 && poll(&p, 1, 1000) == 1 && (p.revents & POLLIN);
  };
  char byte;
  int32_t value = 2;
  check(input() && tty_queue_ioctl(slave, 0x80047410, value) == 0 &&
        read(slave, &byte, 1) == 1 && byte == 'x', "TCOFLUSH preserves pending input");
  auto input_flushed = [&](int32_t mask) {
    return input() && tty_queue_ioctl(slave, 0x80047410, mask) == 0 &&
           read(slave, &byte, 1) == -1 && errno == EAGAIN;
  };
  check(input_flushed(1), "TCIFLUSH drops pending input");
  check(input_flushed(3), "TCIOFLUSH drops pending input");
  check(input_flushed(0), "TIOCFLUSH zero selects both queues");
  check(tty_queue_ioctl(slave, 0x2000745e, value) == 0, "tcdrain on PTY");
  value = -1;
  check(tty_queue_ioctl(slave, 0x40047473, value) == 0 && value == 0, "TIOCOUTQ after drain");
  check(tty_queue_ioctl(slave, 0x2000746f, value) == 0 &&
        write(slave, "y", 1) == -1 && errno == EAGAIN, "TIOCSTOP suspends output");
  check(tty_queue_ioctl(slave, 0x2000746e, value) == 0 &&
        write(slave, "y", 1) == 1, "TIOCSTART resumes output");
  check(tty_queue_ioctl(slave, 0x20007411, value) == -1, "unhandled tty request falls through");
  check(tty_queue_ioctl(-1, 0x2000745e, value) == darwin::EBADF_, "tcdrain bad descriptor");
  close(slave);
  close(master);

  int pair[2];
  if (socketpair(AF_UNIX, SOCK_STREAM, 0, pair)) {
    check(false, "open test socketpair");
    return;
  }
  value = -1;
  check(tty_queue_ioctl(pair[0], 0x40047473, value) == darwin::ENOTTY_ && value == -1,
        "TIOCOUTQ rejects non-tty even when Linux supports it on sockets");
  close(pair[0]);
  close(pair[1]);
}

int main() {
  terminal_queues();
  const char* tmp = getenv("TMPDIR");
  if (!tmp || !*tmp) tmp = access("/data/local/tmp", W_OK) == 0 ? "/data/local/tmp" : "/tmp";
  char root[512];
  snprintf(root, sizeof root, "%s/fdtest.XXXXXX", tmp);
  if (!mkdtemp(root)) {
    perror("mkdtemp");
    return 2;
  }
  const char* names[] = {"a", "bb", "ccc"};
  for (const char* name : names) {
    char p[600];
    snprintf(p, sizeof p, "%s/%s", root, name);
    int f = open(p, O_CREAT | O_WRONLY, 0644);
    if (f < 0) {
      perror("open");
      return 2;
    }
    close(f);
  }
  int fd = open(root, O_RDONLY | O_DIRECTORY);
  if (fd < 0) {
    perror("open dir");
    return 2;
  }

  // The first block starts at 0: that is basep, not where the read ended.
  uint8_t buf[4096] = {}, buf2[4096] = {};
  int64_t base = -1;
  int e = 0;
  int64_t n = getdents(fd, buf, sizeof buf, &base, &e);
  check(n > 0, "the first block is not empty");
  check(e == 0, "the first block has no error");
  check(base == 0, "basep of the first block is 0");

  // Every record is Darwin's dirent: 8-aligned, long enough for its name, the name
  // terminated, and for the files the inode the file system has.
  bool names_seen[3] = {};
  bool records_ok = true;
  for (int64_t i = 0; i < n;) {
    Entry en = entry(buf + i);
    if (en.reclen == 0 || en.reclen % 8 || en.reclen < 22 + en.namlen ||
        en.namlen != strlen(en.name) || i + en.reclen > n) {
      records_ok = false;
      break;
    }
    for (int k = 0; k < 3; ++k) {
      if (!strcmp(en.name, names[k])) {
        char p[600];
        snprintf(p, sizeof p, "%s/%s", root, names[k]);
        struct stat st;
        if (stat(p, &st) != 0 || st.st_ino != en.ino) records_ok = false;
        names_seen[k] = true;
      }
    }
    i += en.reclen;
  }
  check(records_ok, "the records are Darwin's dirent");
  check(names_seen[0] && names_seen[1] && names_seen[2], "the files are in the block");

  // Seeking back to basep re-reads the same block - what libc's telldir does. With
  // the offset after the read, the second read started past the block and was empty.
  check(lseek(fd, base, SEEK_SET) == base, "seek to basep");
  int64_t base2 = -1;
  int64_t n2 = getdents(fd, buf2, sizeof buf2, &base2, &e);
  check(n2 == n, "the block from basep has the same size");
  check(n2 == n && memcmp(buf, buf2, static_cast<size_t>(n)) == 0,
        "the block from basep is the same");
  check(base2 == base, "the block from basep starts at basep");

  // A block cut short by the buffer: basep still marks its start, and the next block
  // starts where this one stopped.
  check(lseek(fd, 0, SEEK_SET) == 0, "rewind");
  uint8_t small[64] = {};
  int64_t sbase = -1;
  int64_t sn = getdents(fd, small, sizeof small, &sbase, &e);
  check(sn > 0 && sn <= static_cast<int64_t>(sizeof small), "a short block fits the buffer");
  check(sbase == 0, "basep of the short block is 0");
  off_t after = lseek(fd, 0, SEEK_CUR);
  check(after > 0, "the short block moved the offset");
  int64_t nbase = -1;
  int64_t nn = getdents(fd, buf, sizeof buf, &nbase, &e);
  check(nn > 0, "the next block is not empty");
  check(nbase == after, "the next block starts where the short one ended");
  check(lseek(fd, nbase, SEEK_SET) == nbase, "seek to the next block");
  int64_t rbase = -1;
  int64_t rn = getdents(fd, buf2, sizeof buf2, &rbase, &e);
  check(rn == nn && rn > 0 && memcmp(buf, buf2, static_cast<size_t>(rn)) == 0,
        "the next block is at its basep");

  // A closed descriptor is EBADF, and basep is not written.
  int64_t badbase = -1;
  int64_t bad = getdents(-1, buf, sizeof buf, &badbase, &e);
  check(bad == -1 && e == darwin::EBADF_, "a bad descriptor is EBADF");
  check(badbase == -1, "basep is not written on error");

  // Clean up.
  close(fd);
  for (const char* name : names) {
    char p[600];
    snprintf(p, sizeof p, "%s/%s", root, name);
    unlink(p);
  }
  rmdir(root);

  if (failures) {
    fprintf(stderr, "fdtest: %d failed\n", failures);
    return 1;
  }
  printf("fdtest: all ok\n");
  return 0;
}
