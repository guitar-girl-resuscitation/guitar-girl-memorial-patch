#pragma once

#include <cerrno>
#include <cinttypes>
#include <cstdio>
#include <sys/mman.h>
#include <unistd.h>

namespace ggfm {

// Android 10 can map system text --xp on ARM64. Dobby reads the original
// instructions before its code writer changes permissions. Never probe by
// dereferencing the target. Only borrow read access for the affected page.
inline int CodePermissions(std::uintptr_t address) {
  FILE* maps = std::fopen("/proc/self/maps", "re");
  if (!maps) return -1;
  char line[512];
  int permissions = -1;
  while (std::fgets(line, sizeof(line), maps)) {
    std::uintptr_t low, high;
    char mode[5]{};
    if (std::sscanf(line, "%" SCNxPTR "-%" SCNxPTR " %4s", &low, &high, mode) == 3 &&
        low <= address && address < high) {
      permissions = (mode[0] == 'r' ? PROT_READ : 0) |
                    (mode[1] == 'w' ? PROT_WRITE : 0) |
                    (mode[2] == 'x' ? PROT_EXEC : 0);
      break;
    }
  }
  std::fclose(maps);
  return permissions;
}

template<class Operation, class Report>
bool WithSystemCodePage(void* target, Operation operation, Report report) {
  const long size = sysconf(_SC_PAGESIZE);
  if (!target || size < 16) return false;
  const auto address = reinterpret_cast<std::uintptr_t>(target) & ~std::uintptr_t{1};
  const auto offset = address % size;
  // The pinned Dobby writer only changes permissions on its first page.
  if (offset > static_cast<std::uintptr_t>(size - 16)) {
    report("entry crosses page boundary", 0);
    return false;
  }
  const int prot = CodePermissions(address);
  if (prot < 0 || !(prot & PROT_EXEC)) {
    report("cannot verify executable mapping", 0);
    return false;
  }
  if (prot & PROT_READ) {
    report("readable", 0);
    return operation();
  }
  void* page = reinterpret_cast<void*>(address - offset);
  report("execute-only", 0);
  if (mprotect(page, size, prot | PROT_READ) != 0) {
    report("temporary read denied", errno);
    return false;
  }
  // Restore on exception as well as on a normal Dobby failure.
  struct Restore {
    void* page;
    long size;
    int prot;
    ~Restore() { if (page) mprotect(page, size, prot); }
  } restore{page, size, prot};
  const bool ok = operation();
  if (mprotect(page, size, prot) != 0) {
    report("permission restore failed", errno);
    return false;
  }
  restore.page = nullptr;
  report("execute-only restored", 0);
  return ok;
}

}  // namespace ggfm
