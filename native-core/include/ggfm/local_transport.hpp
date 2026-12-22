#pragma once

#include "ggfm/runtime.hpp"
#include <ctime>

namespace ggfm {
using ReceiveLocal = void (*)(void*, const std::uint8_t*, std::size_t);
extern "C" std::int32_t ggfm_server_dispatch(
    const char*, const char*, const char*, std::uint64_t, std::int64_t,
    std::int32_t, const std::uint8_t*, std::size_t, ReceiveLocal, void*);

inline int DispatchLocal(const RequestContext& context, const char* method,
                         const char* path, std::uint64_t seq, const std::uint8_t* body,
                         std::size_t size, ReceiveLocal receive, void* output) {
  return ggfm_server_dispatch(method, path, context.capability.c_str(), seq, std::time(nullptr),
                              context.utc_offset_minutes, body, size, receive, output);
}
}  // namespace ggfm
