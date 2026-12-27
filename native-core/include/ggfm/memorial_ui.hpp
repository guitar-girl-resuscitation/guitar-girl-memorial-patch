#pragma once

#include <string_view>
#include <string>
#include <cstdint>

#include "ggfm/hook_backend.hpp"

namespace ggfm {

bool InitializeMemorialUiApi(void* il2cpp_handle, std::uintptr_t il2cpp_base);
HookBinding ResolveMemorialUiHook(std::string_view name);
void NotifyShopDetail(void* purchase);
void NotifyCommittedMasterPack();
std::string ReadProductionSnapshot();
std::uint64_t RequestPresenceSample(bool active);
void SamplePresenceOnUnityThread();
int RequestAudioSample(int sequence);
void SampleAudioOnUnityThread();
bool QueueLegacySelection(std::uint32_t generation, int index);

}  // namespace ggfm
