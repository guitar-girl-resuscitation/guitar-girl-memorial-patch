#pragma once

#include "ggfm/hook_backend.hpp"
#include "ggfm/playlist_rules.hpp"

#include <cstdint>
#include <string_view>

namespace ggfm {
// Song playlist (docs/SONG_PLAYLIST.md). Holding the shuffle icon opens a screen where two or more
// unlocked songs become the channel's playlist. While one is set, the stock ALL mode plays it in
// order and the stock shuffle mode plays it at random; "1" still repeats one song.
// Returns false only when the manifest declares the hooks but a client function is missing.
bool InitializePlaylist(void* il2cpp_handle, std::uintptr_t il2cpp_base);

HookBinding ResolvePlaylistHook(std::string_view name);

// From the screen, on Android's UI thread: an empty list clears the playlist. Applied on the next frame.
void QueuePlaylist(std::int32_t channel, SongList songs, bool shuffle);
// Plays a few seconds of an unlocked song; 0 stops it.
void QueueSongPreview(std::int32_t channel, std::int32_t song);
}  // namespace ggfm
