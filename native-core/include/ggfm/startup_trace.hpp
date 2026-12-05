#pragma once

#include <atomic>
#include <cerrno>
#include <cstdio>
#include <fcntl.h>
#include <string_view>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>

namespace ggfm {
// One process owns one session. Append directly so a native crash cannot
// strand the last checkpoint in logcat, a Java callback or the UI queue.
inline std::atomic<int> startup_fd{-1};
inline void OpenStartupTrace(const char* path) {
  if (!path || !*path) return;
  int fd = open(path, O_WRONLY | O_APPEND | O_CLOEXEC | O_NOFOLLOW);
  int empty = -1;
  if (fd >= 0 && !startup_fd.compare_exchange_strong(empty, fd)) close(fd);
}
inline void StartupTrace(std::string_view step, std::string_view detail = {}) {
  const int fd = startup_fd.load();
  if (fd < 0) return;
  const int saved = errno;
  struct stat st{};
  if (fstat(fd, &st) == 0 && st.st_size < 64 * 1024 - 256) {
    timespec now{};
    clock_gettime(CLOCK_REALTIME, &now);
    char line[256];
    const int n = std::snprintf(line, sizeof(line), "%lld [native] %.*s %.*s\n",
        static_cast<long long>(now.tv_sec)*1000 + now.tv_nsec/1000000,
        static_cast<int>(step.size()), step.data(), static_cast<int>(detail.size()),
        detail.empty() ? "" : detail.data());
    if (n > 0 && n < static_cast<int>(sizeof(line))) {
      while (write(fd, line, n) < 0 && errno == EINTR) {}
    }
  }
  errno = saved;
}
} // namespace ggfm
