#pragma once

#include "ggfm/hook_backend.hpp"

#include <cstdint>
#include <string_view>

namespace ggfm {
// Seven seconds of a song for the playlist screen, while the current song is silent and keeps its
// place. The client's own music player loads the clip; it is played on an AudioSource of ours.
bool InitializeSongPreview(void* il2cpp_handle, std::uintptr_t il2cpp_base);
HookBinding ResolveSongPreviewHook(std::string_view name);

// Main thread. `row` is the song's master row. False while the player is loading a song: ask again.
bool StartSongPreview(std::int32_t channel, void* row);
void StopSongPreview();
bool SongPreviewIsLoading();
void TickSongPreview();
}  // namespace ggfm
