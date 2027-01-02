#pragma once

#include "ggfm/il2cpp_gc_handle.hpp"

#include <android/log.h>
#include <dlfcn.h>

#include <cstdint>
#include <span>
#include <string_view>

namespace ggfm {
template <typename T>
T Read(void* object, const std::uintptr_t offset) {
  return *reinterpret_cast<T*>(reinterpret_cast<std::uintptr_t>(object) + offset);
}

template <typename T>
void Store(void* object, const std::uintptr_t offset, const T value) {  // plain values only
  *reinterpret_cast<T*>(reinterpret_cast<std::uintptr_t>(object) + offset) = value;
}

inline void* At(void* object, const std::uintptr_t offset) {
  return object == nullptr ? nullptr : Read<void*>(object, offset);
}

// UnityEngine.Object.m_CachedPtr on ARM64: null once Unity has destroyed the object.
inline bool Alive(void* object) {
  return At(object, 0x10) != nullptr;
}

inline WeakHandleNew weak_handle_new = nullptr;
inline HandleTarget weak_handle_target = nullptr;
inline HandleFree weak_handle_free = nullptr;

// A Unity object kept between frames. The collector does not see native variables, so it is held by a
// weak handle: Get() is null once the object was collected or Unity has destroyed it.
class HeldObject {
 public:
  void Set(void* object) {
    if (handle_ != 0) weak_handle_free(handle_);
    handle_ = object == nullptr ? 0 : weak_handle_new(object, false);
  }
  void* Get() const {
    auto* object = handle_ == 0 ? nullptr : weak_handle_target(handle_);
    return Alive(object) ? object : nullptr;
  }

 private:
  Il2CppGcHandle handle_ = 0;
};

struct ClientFunction {
  const char* name;
  void** slot;
};
template <typename T>
ClientFunction Function(const char* name, T& slot) {
  return {name, reinterpret_cast<void**>(&slot)};
}

// Fills each slot from the generated tables; logs and returns false when one is not declared.
template <typename... Tables>
bool BindFunctions(const std::uintptr_t il2cpp_base, const std::span<const ClientFunction> functions,
                   const Tables&... tables) {
  bool ready = true;
  for (const auto& function : functions) {
    const auto find = [&](const auto& targets) {
      for (const auto& target : targets)
        if (target.name == std::string_view(function.name))
          *function.slot = reinterpret_cast<void*>(il2cpp_base + target.rva);
    };
    (find(tables), ...);
    if (*function.slot != nullptr) continue;
    __android_log_print(ANDROID_LOG_ERROR, "GGFM", "client: %s is not declared", function.name);
    ready = false;
  }
  return ready;
}

inline bool BindExports(void* il2cpp_handle, const std::span<const ClientFunction> functions) {
  bool ready = true;
  for (const auto& function : functions) {
    *function.slot = dlsym(il2cpp_handle == nullptr ? RTLD_DEFAULT : il2cpp_handle, function.name);
    if (*function.slot != nullptr) continue;
    __android_log_print(ANDROID_LOG_ERROR, "GGFM", "client: %s is not exported", function.name);
    ready = false;
  }
  return ready;
}
}  // namespace ggfm
