#include "ggfm/song_preview.hpp"

#include "ggfm/client_object.hpp"

#include <android/log.h>

#include <algorithm>
#include <chrono>
#include <string>

namespace ggfm {
namespace {
#include "ggfm/generated_hook_targets.inc"

// GgInGameMusicController and GgInGame2MusicController share these: the AudioSource at +0x20 and
// "a song is being loaded" at +0x31, which also stops the player from seeing the song as finished.
constexpr std::uintptr_t kMusicSource = 0x20;
constexpr std::uintptr_t kLoading = 0x31;
constexpr std::uintptr_t kSongFile = 0xF8;       // the master row's s_MusicFileName
constexpr std::uintptr_t kMusicVolume = 0xD8;    // GlobalManagerSGT: the music setting, 0 is off
constexpr std::uintptr_t kStringLength = 0x10;
constexpr std::uintptr_t kStringText = 0x14;

constexpr double kPreviewSeconds = 7.0;
constexpr float kFadeSeconds = 0.6f;
constexpr float kStopSeconds = 0.2f;  // the preview's fade when the player stops it
constexpr double kLoadLongest = 10.0;
constexpr float kDriftLongest = 1.0f;  // how far the silent song may run on before it is put back

using Getter = void* (*)(const void*);
using InstanceGetter = void* (*)(void*, const void*);
using LoadSong = void (*)(void*, void*, const void*);
using SetObject = void (*)(void*, void*, const void*);
using VoidInstance = void (*)(void*, const void*);
using SetBool = void (*)(void*, bool, const void*);
using SetFloat = void (*)(void*, float, const void*);
using GetFloat = float (*)(void*, const void*);
using AddComponent = void* (*)(void*, void*, const void*);
using ClassType = const void* (*)(void*);
using TypeObject = void* (*)(const void*);

LoadSong load_song[3] = {};
SetObject original_loaded[3] = {};
Getter global_manager = nullptr;
InstanceGetter get_game_object = nullptr;
InstanceGetter object_name = nullptr;
AddComponent add_component = nullptr;
InstanceGetter get_clip = nullptr;
SetObject set_clip = nullptr;
VoidInstance play = nullptr;
VoidInstance stop = nullptr;
SetBool set_mute = nullptr;
SetFloat set_volume = nullptr;
GetFloat get_volume = nullptr;
SetFloat set_time = nullptr;
GetFloat get_time = nullptr;
ClassType class_type = nullptr;
TypeObject type_object = nullptr;

// Main thread only.
bool loading = false;
bool cancelled = false;  // stopped while its clip was still on its way
bool playing = false;
bool stopping = false;
std::int32_t preview_channel = 0;
std::u16string preview_file;
double since = 0.0;  // the load or the preview began
double last_tick = 0.0;
HeldObject controllers[3];  // by channel, known once the first song of the channel was loaded
HeldObject sources[3];      // ours
HeldObject music_clip;      // the song that waits, and where it was
float music_time = 0.0f;
float music_volume = 1.0f;
float music_level = 1.0f;    // both fade between 0 and 1; the music is ours to change below 1
float preview_level = 0.0f;

double Now() {
  return std::chrono::duration<double>(std::chrono::steady_clock::now().time_since_epoch()).count();
}

std::u16string Managed(void* value) {
  if (value == nullptr) return {};
  return {reinterpret_cast<const char16_t*>(reinterpret_cast<std::uintptr_t>(value) + kStringText),
          static_cast<std::size_t>(Read<std::int32_t>(value, kStringLength))};
}

void* MusicSource() {
  auto* source = At(controllers[preview_channel].Get(), kMusicSource);
  return Alive(source) ? source : nullptr;
}

// The waiting song, unless the player has moved on to another one.
bool MusicIsWaiting(void* source) {
  auto* clip = music_clip.Get();
  return clip != nullptr && get_clip(source, nullptr) == clip;
}

// While it is silent the music stays muted: the player sets its volume again with every song.
void SetMusicLevel(void* source, const float level) {
  music_level = level;
  auto* global = global_manager(nullptr);
  const bool off = global != nullptr && Read<float>(global, kMusicVolume) <= 0.0f;
  set_mute(source, off || level <= 0.0f, nullptr);
  set_volume(source, music_volume * level, nullptr);
}

void Play(void* clip) {
  auto* music = MusicSource();
  if (music == nullptr) return;
  auto* ours = sources[preview_channel].Get();
  if (ours == nullptr) {
    auto* type = type_object(class_type(Read<void*>(music, 0)));
    ours = type == nullptr ? nullptr : add_component(get_game_object(music, nullptr), type, nullptr);
    if (ours == nullptr) return;
    sources[preview_channel].Set(ours);
  }
  if (!playing) {  // otherwise one preview follows another and the song is already waiting
    music_clip.Set(get_clip(music, nullptr));
    music_time = get_time(music, nullptr);
    if (music_level >= 1.0f) music_volume = get_volume(music, nullptr);
  }
  preview_level = 0.0f;
  set_volume(ours, 0.0f, nullptr);
  set_clip(ours, clip, nullptr);
  play(ours, nullptr);
  playing = true;
  stopping = false;
  since = Now();
}

// The preview is silent: the song goes on from where it was.
void Finish() {
  playing = stopping = false;
  if (auto* ours = sources[preview_channel].Get()) {
    stop(ours, nullptr);
    set_clip(ours, nullptr, nullptr);
  }
  auto* music = MusicSource();
  if (music != nullptr && MusicIsWaiting(music)) set_time(music, music_time, nullptr);
  music_clip.Set(nullptr);
}

template <std::int32_t Channel>
void LoadedHook(void* controller, void* clip, const void* method) {
  if (controllers[Channel].Get() != controller) controllers[Channel].Set(controller);
  const bool ours = loading && preview_channel == Channel && Alive(clip) &&
                    Managed(object_name(clip, nullptr)) == preview_file;
  if (!ours) {
    original_loaded[Channel](controller, clip, method);
    return;
  }
  Store(controller, kLoading, false);
  loading = false;
  if (!cancelled) Play(clip);
  __android_log_print(ANDROID_LOG_INFO, "GGFM", "preview: loaded, playing=%d", playing && !cancelled);
}
}  // namespace

bool SongPreviewIsLoading() {
  return loading;
}

bool StartSongPreview(const std::int32_t channel, void* row) {
  auto* controller = controllers[channel].Get();
  if (controller == nullptr || loading || Read<bool>(controller, kLoading)) return false;
  if (channel != preview_channel && (playing || music_level < 1.0f)) return false;
  preview_channel = channel;
  preview_file = Managed(At(row, kSongFile));
  cancelled = false;
  loading = true;
  since = Now();
  load_song[channel](controller, row, nullptr);
  return true;
}

void StopSongPreview() {
  cancelled = true;
  stopping = playing;
}

void TickSongPreview() {
  const auto now = Now();
  const auto step = static_cast<float>(std::min(now - last_tick, 0.1));
  last_tick = now;
  if (loading && now - since >= kLoadLongest) {
    loading = false;
    if (auto* controller = controllers[preview_channel].Get()) Store(controller, kLoading, false);
    __android_log_print(ANDROID_LOG_WARN, "GGFM", "preview: the song did not load");
  }
  if (!playing && music_level >= 1.0f) return;
  auto* ours = sources[preview_channel].Get();
  auto* music = MusicSource();
  if (ours == nullptr || music == nullptr) {  // the channel was left
    playing = stopping = false;
    music_level = 1.0f;
    return;
  }
  SetMusicLevel(music, std::clamp(music_level + (playing ? -step : step) / kFadeSeconds, 0.0f, 1.0f));
  if (!playing) return;
  if (music_level <= 0.0f && MusicIsWaiting(music) && get_time(music, nullptr) - music_time > kDriftLongest)
    set_time(music, music_time, nullptr);
  const bool ending = stopping || (!loading && now - since >= kPreviewSeconds - static_cast<double>(kFadeSeconds));
  preview_level = std::clamp(
      preview_level + (ending ? -step / (stopping ? kStopSeconds : kFadeSeconds) : step / kFadeSeconds), 0.0f, 1.0f);
  set_volume(ours, preview_level, nullptr);
  if (ending && preview_level <= 0.0f) Finish();
}

bool InitializeSongPreview(void* il2cpp_handle, const std::uintptr_t il2cpp_base) {
  const ClientFunction functions[] = {
      Function("ads.globalManager", global_manager),
      Function("ui.playlist.previewLoad1", load_song[1]),
      Function("ui.playlist.previewLoad2", load_song[2]),
      Function("ui.playlist.getGameObject", get_game_object),
      Function("ui.playlist.objectName", object_name),
      Function("ui.playlist.addComponent", add_component),
      Function("ui.playlist.getClip", get_clip),
      Function("ui.playlist.setClip", set_clip),
      Function("ui.playlist.play", play),
      Function("ui.playlist.stop", stop),
      Function("ui.playlist.setMute", set_mute),
      Function("ui.playlist.setVolume", set_volume),
      Function("ui.playlist.getVolume", get_volume),
      Function("ui.playlist.setTime", set_time),
      Function("ui.playlist.getTime", get_time),
  };
  const ClientFunction exports[] = {
      Function("il2cpp_class_get_type", class_type),
      Function("il2cpp_type_get_object", type_object),
  };
  const bool declared = BindFunctions(il2cpp_base, functions, kGeneratedDependencies);
  return BindExports(il2cpp_handle, exports) && declared;
}

HookBinding ResolveSongPreviewHook(const std::string_view name) {
  if (name == "ui.playlist.previewLoaded1")
    return {reinterpret_cast<void*>(LoadedHook<1>), reinterpret_cast<void**>(&original_loaded[1])};
  if (name == "ui.playlist.previewLoaded2")
    return {reinterpret_cast<void*>(LoadedHook<2>), reinterpret_cast<void**>(&original_loaded[2])};
  return {nullptr, nullptr};
}
}  // namespace ggfm
