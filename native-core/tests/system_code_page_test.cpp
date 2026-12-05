#include "ggfm/system_code_page.hpp"
#include "ggfm/startup_trace.hpp"
#include <cassert>
#include <cstdlib>
#include <cstring>
#include <sys/wait.h>

int main() {
  const auto size = sysconf(_SC_PAGESIZE);
  auto* page = static_cast<unsigned char*>(mmap(nullptr, 2*size, PROT_READ | PROT_WRITE,
                                               MAP_ANONYMOUS | MAP_PRIVATE, -1, 0));
  assert(page != MAP_FAILED);
  page[0] = 42;
  const auto address = reinterpret_cast<std::uintptr_t>(page);
  auto report = [](const char*, int) {};
  auto read = [&] {
    assert(ggfm::CodePermissions(address) == (PROT_READ | PROT_EXEC));
    assert(ggfm::CodePermissions(address + size) == PROT_EXEC);
    return page[0] == 42;
  };
  assert(mprotect(page, 2*size, PROT_EXEC) == 0);
  assert(ggfm::WithSystemCodePage(page, read, report));
  assert(ggfm::CodePermissions(address) == PROT_EXEC);
  assert(!ggfm::WithSystemCodePage(page, [] { return false; }, report));
  assert(ggfm::CodePermissions(address) == PROT_EXEC);
  try {
    ggfm::WithSystemCodePage(page, []() -> bool { throw 1; }, report);
    assert(false);
  } catch (int) {}
  assert(ggfm::CodePermissions(address) == PROT_EXEC);
  assert(mprotect(page, size, PROT_READ | PROT_EXEC) == 0);
  assert(ggfm::WithSystemCodePage(page, read, report));
  assert(ggfm::CodePermissions(address) == (PROT_READ | PROT_EXEC));
  assert(!ggfm::WithSystemCodePage(page + size - 4, read, report));
  assert(mprotect(page, size, PROT_READ) == 0);
  assert(!ggfm::WithSystemCodePage(page, read, report));
  assert(munmap(page, 2*size) == 0);

  char name[] = "/tmp/ggfm-trace-XXXXXX";
  const int fd = mkstemp(name);
  assert(fd >= 0);
  const auto child = fork();
  assert(child >= 0);
  if (!child) {
    ggfm::OpenStartupTrace(name);
    ggfm::StartupTrace("install", "test-hook");
    kill(getpid(), SIGKILL);
    _exit(1);
  }
  int status;
  assert(waitpid(child, &status, 0) == child && WIFSIGNALED(status));
  char line[256]{};
  const auto count = ::read(fd, line, sizeof(line)-1);
  assert(count > 0);
  line[count] = 0;
  assert(std::strstr(line, "[native] install test-hook"));
  close(fd);
  unlink(name);
}
