// SPDX-License-Identifier: GPL-3.0-or-later

// Host test of the POSIX semaphore counter (kernel/sem.cpp): a post adds exactly one
// token, a wait takes one and sleeps at zero, and the value is shared across fork, as a
// named semaphore's is. XNU's sem_post signals the semaphore once, so a post that added
// two would let a second wait through with no post.
//   scripts/test-host.sh
#include <linux/futex.h>
#include <sys/syscall.h>
#include <sys/wait.h>
#include <unistd.h>

#include <atomic>
#include <cerrno>
#include <cstdarg>
#include <cstdio>
#include <cstdlib>

#include "../../kernel/darwin.h"
#include "../../kernel/sem.h"
#include "../../kernel/shm.h"

namespace idroid {
void logf(const char* fmt, ...) {
  va_list ap;
  va_start(ap, fmt);
  vfprintf(stderr, fmt, ap);
  va_end(ap);
  fputc('\n', stderr);
}
[[noreturn]] void fatal(const char* fmt, ...) {
  va_list ap;
  va_start(ap, fmt);
  vfprintf(stderr, fmt, ap);
  va_end(ap);
  fputc('\n', stderr);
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

int main() {
  shm::init();
  std::atomic<uint32_t>* v = shm::make<std::atomic<uint32_t>>();

  // One post is one token.
  sem::post(v);
  check(v->load() == 1, "a post adds one");
  check(sem::trywait(v) == 0, "a trywait takes it");
  check(v->load() == 0, "it is gone");
  check(sem::trywait(v) == darwin::EAGAIN_, "an empty semaphore is EAGAIN");

  // A waiter in another process sleeps until the post, and takes exactly one token.
  v->store(0);
  auto* other = shm::make<std::atomic<uint32_t>>();
  pid_t child = fork();
  if (child < 0) {
    perror("fork");
    return 2;
  }
  if (child == 0) {
    alarm(5);  // Bound a broken wake instead of hanging the test runner.
    sem::wait(v);
    _exit(v->load() == 0 ? 0 : 1);  // the wait took the only token
  }

  // A pipe write before wait() would let the parent post before the child slept.
  // Move the sleeper out and back without waking it, proving it is queued on v.
  long queued = 0;
  for (int i = 0; i < 2000 && !queued; ++i) {
    queued = syscall(SYS_futex, v, FUTEX_REQUEUE, 0, 1, other, 0);
    if (!queued) usleep(1000);
  }
  check(queued == 1 && syscall(SYS_futex, other, FUTEX_REQUEUE, 0, 1, v, 0) == 1,
        "the child is sleeping on the semaphore");
  sem::post(v);
  int st = -1;
  pid_t result;
  do {
    result = waitpid(child, &st, 0);
  } while (result < 0 && errno == EINTR);
  check(result == child && WIFEXITED(st) && WEXITSTATUS(st) == 0,
        "a post wakes a waiter in another process");
  check(sem::trywait(v) == darwin::EAGAIN_, "the waiter took exactly one token");

  printf(failures ? "FAILED\n" : "done\n");
  return failures != 0;
}
