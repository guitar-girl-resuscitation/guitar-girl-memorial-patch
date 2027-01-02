#include "ggfm/playlist.hpp"

#include "ggfm/admin_bridge.hpp"
#include "ggfm/client_object.hpp"
#include "ggfm/song_preview.hpp"

#include <android/log.h>

#include <algorithm>
#include <array>
#include <chrono>
#include <cmath>
#include <map>
#include <mutex>
#include <numbers>
#include <optional>
#include <random>
#include <string>
#include <utility>

namespace ggfm {
namespace {
#include "ggfm/generated_hook_targets.inc"

// Field offsets below are for the 8.0.0 ARM64 client; the ARMv7 manifest does not declare the hooks.

// UICamera's statics (class +0xB8) keep the touches in play in a List at +0x198. A touch has the
// object it went down on at +0x50, what lifting it means at +0x70 (0: not a tap; the game sets that
// itself after about a second) and "still down" at +0x75.
constexpr std::uintptr_t kClassStatics = 0xB8;
constexpr std::uintptr_t kActiveTouches = 0x198;
constexpr std::uintptr_t kTouchPressed = 0x50;
constexpr std::uintptr_t kTouchTap = 0x70;
constexpr std::uintptr_t kTouchDown = 0x75;
// List: array +0x10, count +0x18. Array: elements from +0x20.
constexpr std::uintptr_t kListItems = 0x10;
constexpr std::uintptr_t kListCount = 0x18;
constexpr std::uintptr_t kArrayFirst = 0x20;
// The player's songs: a Dictionary<int, song> at +0x28. Dictionary: entries +0x18, used count +0x20;
// an entry is 24 bytes with the key at +8 and the value at +16.
constexpr std::uintptr_t kSongs = 0x28;
constexpr std::uintptr_t kDictionaryEntries = 0x18;
constexpr std::uintptr_t kDictionaryCount = 0x20;
constexpr std::uintptr_t kEntrySize = 24;
constexpr std::uintptr_t kEntryKey = 8;
constexpr std::uintptr_t kEntryValue = 16;
// A song's master row at +0x90: i_Area +0x20, i_SortOrder +0x17C, b_IsActive +0x1A0 (all obscured).
constexpr std::uintptr_t kSongRow = 0x90;
constexpr std::uintptr_t kRowArea = 0x20;
constexpr std::uintptr_t kRowOrder = 0x17C;
constexpr std::uintptr_t kRowActive = 0x1A0;
constexpr std::uintptr_t kPlayMode = 0x5C;     // GlobalManagerSGT.MusicPlayType
constexpr std::int32_t kModeAll = 0;
constexpr std::int32_t kModeOne = 1;
constexpr std::int32_t kModeShuffle = 2;
constexpr std::uintptr_t kLanguage = 0x28;
// The game's language numbers, in order; the names are those of localization/panel.json.
constexpr std::array<const char*, 12> kLocales = {"ko", "en", "zh-Hans", "zh-Hant", "ja", "vi",
                                                  "es", "it", "id", "th", "pt", "hi"};
constexpr std::size_t kEnglish = 1;
constexpr std::uintptr_t kStringLength = 0x10;
constexpr std::uintptr_t kStringText = 0x14;

// Where each channel's menu keeps its ALL and shuffle icons and the song title, by channel number.
struct MenuLayout {
  std::uintptr_t all, shuffle, goods, title;
};
constexpr MenuLayout kLayout[3] = {{}, {0xB0, 0xC0, 0x68, 0x68}, {0x98, 0xA8, 0x50, 0x80}};

constexpr double kHoldSeconds = 0.5;
constexpr double kTagEvery = 0.5;
// The tag sits at the right end of the title's box, in the title's own units.
constexpr float kTagX = 575.0f;
constexpr float kTagY = 6.0f;  // clear of the progress line below
constexpr std::int32_t kTagFontSize = 30;
constexpr std::int32_t kPivotRight = 5;
// The note on the lit icon, from the icon's middle.
constexpr float kNoteX = 37.0f;
constexpr float kNoteY = 19.0f;
constexpr std::int32_t kNoteFontSize = 34;
constexpr std::int32_t kPivotCentre = 4;
constexpr std::int32_t kTagDepth = 60;
constexpr std::int32_t kPlain = 0;    // UILabel.Effect
constexpr std::int32_t kOutline = 2;  // white, so that the small note stands out from the icon
constexpr float kTagWaiting = 0.4f;  // "1" repeats one song, so the playlist is not playing
constexpr double kReadyAfter = 1.0;  // since the channel's menu was built
constexpr double kHintSoonest = 60.0;
constexpr double kHintLatest = 120.0;
constexpr double kHintSeconds = 3.0;
constexpr double kHintFade = 0.35;
constexpr double kHintBeats = 1.2;    // two beats in this long
constexpr double kHintGrowth = 0.3;  // how much larger the icon gets

// The one-time tutorial borrows the game's own parts: the character pop-up, then the message bar, the
// arrow and the SKIP button of GgUITutorialPanel. It is our own instance of the panel and never a row
// of the Tutorial table: that system lays a copy of the button over the real one, so it can only
// teach a tap. The portrait key is a token for the game, not text.
constexpr const char* kTutorialKey = "ggfm_playlist_lesson";
constexpr const char* kTutorialPanel = "Prefab/UI/Tutorial/GgUITutorialPanel";
constexpr const char* kTutorialPortrait = "[#img]Joy\n\n";
constexpr std::int32_t kTutorialChannel = 1;
constexpr std::int32_t kTutorialPopup = 12;  // the screen's number for PushUI
constexpr std::uintptr_t kMainLayer = 0x20;  // GgUIInGameMainManagerSGT: where the game hangs the panel
constexpr std::uintptr_t kPanelIndicator = 0x60;
constexpr std::uintptr_t kPanelTarget = 0xE8;  // the widget the arrow follows every frame
constexpr std::uintptr_t kToggleSprite = 0x28;  // UIToggle.activeSprite: the icon that lights up
constexpr double kTutorialClear = 3.0;     // the home screen has been clear for this long
constexpr double kPopupLeast = 1.0;      // before looking whether the pop-up has closed
constexpr double kTutorialLongest = 45.0;  // then the arrow leaves by itself
constexpr double kTutorialRetry = 60.0;    // after something else took the screen

struct Vector3 {
  float x, y, z;
};
struct Rgba {
  float r, g, b, a;
};
constexpr Rgba kPink{1.0f, 0.29f, 0.44f, 1.0f};
constexpr Rgba kDeepPink{0.78f, 0.08f, 0.26f, 1.0f};  // readable on the grey title box without an outline
struct Obscured {  // ObscuredInt and ObscuredBool both travel in two registers
  std::uint64_t low, high;
};
struct Song {
  std::int32_t id, order;
  void* row;
};
struct Choice {
  std::int32_t channel;
  SongList songs;
  bool shuffle;
};

struct Preview {
  std::int32_t channel, song;  // song 0 stops it
};
using StackCount = std::int32_t (*)(void*, bool, const void*);
using AnyPopupOpen = bool (*)(void*, const void*);
using VoidInstance = void (*)(void*, const void*);
using Getter = void* (*)(const void*);
using InstanceGetter = void* (*)(void*, const void*);
using PickSong = std::int32_t (*)(void*, std::int32_t, std::int32_t, const void*);
using HasSong = bool (*)(void*, std::int32_t, const void*);
using RevealInt = std::int32_t (*)(Obscured, const void*);
using RevealBool = bool (*)(Obscured, const void*);
using SelectSong = bool (*)(void*, std::int32_t, std::int32_t, const void*);
using SetInt = void (*)(void*, std::int32_t, const void*);
using ChangeMode = void (*)(std::int32_t, const void*);
using SetString = void (*)(void*, void*, const void*);
using GetString = void* (*)(void*, void*, const void*);
using Instantiate = void* (*)(void*, void*, bool, const void*);
using ComponentByName = void* (*)(void*, void*, const void*);
using SetVector3 = void (*)(void*, Vector3, const void*);
using GetVector3 = Vector3 (*)(void*, const void*);
using AreaGetter = std::int32_t (*)(void*, const void*);
using SetColour = void (*)(void*, Rgba, const void*);
using StringNew = void* (*)(const char*);
using Flag = bool (*)(const void*);
using PushScreen = void* (*)(void*, std::int32_t, bool, const void*);
using ShowPopup = void (*)(void*, void*, void*, const void*);
using LoadResource = void* (*)(void*, const void*);
using ShowToast = void (*)(void*, void*, std::int32_t, const void*);
using PlaceArrow = void (*)(void*, void*, void*, const void*);
using SetActive = void (*)(void*, bool, const void*);
using Destroy = void (*)(void*, const void*);
using WriteBarrier = void (*)(void*, void**, void*);

VoidInstance original_tick = nullptr;
VoidInstance original_menu1 = nullptr;
VoidInstance original_menu2 = nullptr;
VoidInstance original_popup_enable = nullptr;
VoidInstance original_popup_disable = nullptr;
VoidInstance original_tutorial_skip = nullptr;
PickSong original_next = nullptr;
PickSong original_previous = nullptr;
PickSong original_random = nullptr;

Getter table_instance = nullptr;
Getter global_manager = nullptr;
Getter ui_main = nullptr;
Getter game_core = nullptr;
AreaGetter current_area = nullptr;
StackCount stack_count = nullptr;
AnyPopupOpen any_popup_open = nullptr;
InstanceGetter user_music = nullptr;
InstanceGetter user_info = nullptr;
InstanceGetter song_title = nullptr;
InstanceGetter get_game_object = nullptr;
InstanceGetter get_transform = nullptr;
InstanceGetter object_transform = nullptr;
HasSong has_song = nullptr;
RevealInt reveal_int = nullptr;
RevealBool reveal_bool = nullptr;
SelectSong select_song = nullptr;
SetInt announce_song = nullptr;
ChangeMode change_mode = nullptr;
SetString prefs_set = nullptr;
GetString prefs_get = nullptr;
Instantiate instantiate = nullptr;
ComponentByName component_by_name = nullptr;
SetVector3 set_local_position = nullptr;
SetVector3 set_local_scale = nullptr;
GetVector3 get_local_scale = nullptr;
SetColour set_colour = nullptr;
SetInt set_depth = nullptr;
SetInt set_pivot = nullptr;
SetInt font_size = nullptr;
SetInt effect_style = nullptr;
SetColour effect_colour = nullptr;
SetString label_set_text = nullptr;
Flag tutorial_running = nullptr;  // one of the game's own
PushScreen push_screen = nullptr;
ShowPopup tutorial_popup_show = nullptr;
LoadResource resources_load = nullptr;
VoidInstance tutorial_init = nullptr;
ShowToast tutorial_toast = nullptr;
VoidInstance tutorial_skip_button = nullptr;
VoidInstance tutorial_unblock = nullptr;
PlaceArrow tutorial_place_arrow = nullptr;
SetActive set_active = nullptr;
Destroy destroy_object = nullptr;

StringNew string_new = nullptr;
WriteBarrier write_barrier = nullptr;

// Main thread only.
HeldObject menus[3];  // by channel
double menu_since[3] = {};
HeldObject popup_manager;
std::int32_t held_channel = 0;  // the channel whose shuffle icon is under a finger
double held_since = 0.0;
bool hold_done = false;
double next_tag_check = 0.0;
struct Label {  // one of ours, a copy of the song title's
  HeldObject menu;
  HeldObject label;
  std::string text;
};
Label tag;           // at the end of the title box
Label all_note;      // on the icon that is lit while the playlist plays, so it does not look
Label shuffle_note;  // like the stock ALL or shuffle
std::int32_t hint_channel = 0;  // 0: no hint running
double hint_started = 0.0;
double next_hint = 0.0;
Vector3 hint_scale{1.0f, 1.0f, 1.0f};  // the icon's own size
enum class Tutorial { kNone, kPopup, kArrow };
Tutorial tutorial = Tutorial::kNone;
double tutorial_since = 0.0;
double clear_since = 0.0;  // 0: the home screen is not clear
double next_tutorial = 0.0;
HeldObject tutorial_object;  // our instance of the tutorial panel
HeldObject tutorial_panel;
SongShuffle shuffles[3];

std::mutex choice_mutex;
std::optional<Choice> queued_choice;
std::optional<Preview> queued_preview;

double Now() {
  return std::chrono::duration<double>(std::chrono::steady_clock::now().time_since_epoch()).count();
}

bool KnownChannel(const std::int32_t channel) {
  return channel == 1 || channel == 2;
}

std::mt19937& Random() {
  static std::mt19937 engine{std::random_device{}()};
  return engine;
}

void* Songs() {
  auto* tables = table_instance(nullptr);
  return tables == nullptr ? nullptr : user_music(tables, nullptr);
}

// Only unlocked songs are in the player's table; the stock pickers also skip inactive rows.
std::vector<Song> UnlockedSongs(void* table, const std::int32_t channel) {
  std::vector<Song> songs;
  auto* dictionary = At(table, kSongs);
  auto* entries = At(dictionary, kDictionaryEntries);
  if (entries == nullptr) return songs;
  const auto count = Read<std::int32_t>(dictionary, kDictionaryCount);
  for (std::int32_t index = 0; index < count; ++index) {
    const auto entry = kArrayFirst + static_cast<std::uintptr_t>(index) * kEntrySize;
    const auto id = Read<std::int32_t>(entries, entry + kEntryKey);
    auto* row = At(Read<void*>(entries, entry + kEntryValue), kSongRow);
    if (row == nullptr || !has_song(table, id, nullptr)) continue;
    if (reveal_int(Read<Obscured>(row, kRowArea), nullptr) != channel) continue;
    if (!reveal_bool(Read<Obscured>(row, kRowActive), nullptr)) continue;
    songs.push_back({id, reveal_int(Read<Obscured>(row, kRowOrder), nullptr), row});
  }
  std::sort(songs.begin(), songs.end(), [](const Song& left, const Song& right) {
    return left.order != right.order ? left.order < right.order : left.id < right.id;
  });
  return songs;
}

std::u16string Managed(void* value) {
  if (value == nullptr) return {};
  const auto length = Read<std::int32_t>(value, kStringLength);
  return {reinterpret_cast<const char16_t*>(reinterpret_cast<std::uintptr_t>(value) + kStringText),
          static_cast<std::size_t>(length)};
}

const char* Locale() {
  auto* global = global_manager(nullptr);
  const auto language = global == nullptr ? kEnglish : Read<std::uint32_t>(global, kLanguage);
  return kLocales[language < kLocales.size() ? language : kEnglish];
}

// Our words in the player's language, asked for once per language.
const std::string& Text(const char* key) {
  static std::string locale;
  static std::map<std::string, std::string, std::less<>> words;
  if (locale != Locale()) {
    locale = Locale();
    words.clear();
  }
  const auto found = words.find(key);
  return found != words.end() ? found->second : words.emplace(key, PanelText(locale, key)).first->second;
}

void* PrefsKey(const std::int32_t channel) {  // the prefs hooks add the account
  return string_new(channel == 1 ? "ggfm_playlist_1" : "ggfm_playlist_2");
}

// The saved playlist, minus songs the player does not have. Empty when fewer than two are left, so
// the game goes back to all songs.
SongList Playlist(void* table, const std::int32_t channel) {
  if (table == nullptr || !KnownChannel(channel)) return {};
  auto songs = ParseSongs(Managed(prefs_get(PrefsKey(channel), string_new(""), nullptr)));
  std::erase_if(songs, [table](const std::int32_t id) { return !has_song(table, id, nullptr); });
  if (songs.size() < kFewestSongs) songs.clear();
  return songs;
}

std::int32_t NextHook(void* table, const std::int32_t channel, const std::int32_t current, const void* method) {
  const auto songs = Playlist(table, channel);
  return songs.empty() ? original_next(table, channel, current, method) : StepSong(songs, current, true);
}

std::int32_t PreviousHook(void* table, const std::int32_t channel, const std::int32_t current, const void* method) {
  const auto songs = Playlist(table, channel);
  return songs.empty() ? original_previous(table, channel, current, method) : StepSong(songs, current, false);
}

std::int32_t RandomHook(void* table, const std::int32_t channel, const std::int32_t current, const void* method) {
  const auto songs = Playlist(table, channel);
  return songs.empty() ? original_random(table, channel, current, method)
                       : shuffles[channel].Next(songs, current, Random());
}

void RememberMenu(const std::int32_t channel, void* menu) {
  if (menus[channel].Get() == menu) return;  // the stock initialiser also runs on a finished menu
  menus[channel].Set(menu);
  menu_since[channel] = Now();
}

void Menu1Hook(void* menu, const void* method) {
  original_menu1(menu, method);
  RememberMenu(1, menu);
}

void Menu2Hook(void* menu, const void* method) {
  original_menu2(menu, method);
  RememberMenu(2, menu);
}

void PopupEnableHook(void* manager, const void* method) {
  original_popup_enable(manager, method);
  popup_manager.Set(manager);
}

void PopupDisableHook(void* manager, const void* method) {
  if (popup_manager.Get() == manager) popup_manager.Set(nullptr);
  original_popup_disable(manager, method);
}

// No stacked screen and no pop-up, which would cover the music bar.
bool HomeScreenIsClear() {
  auto* main = ui_main(nullptr);
  auto* popups = popup_manager.Get();
  return main != nullptr && stack_count(main, false, nullptr) <= 0 &&
         (popups == nullptr || !any_popup_open(popups, nullptr));
}

void* Toggle(const std::int32_t channel, const std::uintptr_t offset) {
  auto* toggle = At(menus[channel].Get(), offset);
  return Alive(toggle) ? toggle : nullptr;
}

void* Title(const std::int32_t channel) {
  auto* title = At(At(menus[channel].Get(), kLayout[channel].goods), kLayout[channel].title);
  return Alive(title) ? title : nullptr;
}

// The channel whose shuffle icon is held down, and the touch holding it.
std::int32_t ShuffleUnderFinger(void* ui_camera, void*& holding) {
  auto* statics = At(At(ui_camera, 0), kClassStatics);
  auto* touches = At(statics, kActiveTouches);
  auto* items = At(touches, kListItems);
  if (items == nullptr) return 0;
  const auto count = Read<std::int32_t>(touches, kListCount);
  for (std::int32_t index = 0; index < count; ++index) {
    auto* touch = Read<void*>(items, kArrayFirst + static_cast<std::uintptr_t>(index) * sizeof(void*));
    if (touch == nullptr || !Read<bool>(touch, kTouchDown)) continue;
    auto* pressed = At(touch, kTouchPressed);
    if (pressed == nullptr) continue;
    for (const std::int32_t channel : {1, 2}) {
      auto* toggle = Toggle(channel, kLayout[channel].shuffle);
      if (toggle == nullptr || get_game_object(toggle, nullptr) != pressed) continue;
      holding = touch;
      return channel;
    }
  }
  return 0;
}

bool ModeIs(const std::int32_t mode) {
  auto* global = global_manager(nullptr);
  return global != nullptr && Read<std::int32_t>(global, kPlayMode) == mode;
}

bool TutorialDone() {
  return !Managed(prefs_get(string_new(kTutorialKey), string_new(""), nullptr)).empty();
}

void EndTutorial(const char* how, const bool done) {
  if (tutorial != Tutorial::kNone) __android_log_print(ANDROID_LOG_INFO, "GGFM", "playlist: tutorial %s", how);
  if (auto* object = tutorial_object.Get()) destroy_object(object, nullptr);
  tutorial_object.Set(nullptr);
  tutorial_panel.Set(nullptr);
  tutorial = Tutorial::kNone;
  clear_since = 0.0;
  next_tutorial = Now() + kTutorialRetry;
  if (done && !TutorialDone()) prefs_set(string_new(kTutorialKey), string_new("1"), nullptr);
}

double NextHintDelay() {
  return std::uniform_real_distribution<double>(kHintSoonest, kHintLatest)(Random());
}

void OpenScreen(const std::int32_t channel) {
  auto* table = Songs();
  if (table == nullptr) return;
  SongList ids;
  std::vector<std::u16string> titles;
  for (const auto& song : UnlockedSongs(table, channel)) {
    ids.push_back(song.id);
    titles.push_back(Managed(song_title(song.row, nullptr)));
  }
  const bool guided = tutorial == Tutorial::kArrow;
  const bool shown = ShowPlaylist(Locale(), channel, ids, titles, Playlist(table, channel),
                                  ModeIs(kModeShuffle), guided);
  if (shown) {  // whoever has held the icon needs no tutorial, and no hint for now
    EndTutorial("finished", true);
    next_hint = Now() + NextHintDelay();
  }
  __android_log_print(ANDROID_LOG_INFO, "GGFM", "playlist: screen for channel %d, %zu unlocked songs, shown=%d",
                      channel, ids.size(), shown);
}

void TickHold(void* ui_camera, const double now) {
  void* touch = nullptr;
  const auto channel = ShuffleUnderFinger(ui_camera, touch);
  if (channel == 0 || channel != held_channel) {
    held_channel = channel;
    held_since = now;
    hold_done = false;
    return;
  }
  if (hold_done || now - held_since < kHoldSeconds) return;
  hold_done = true;
  // Lifting the finger must not also count as a tap on the icon.
  Store<std::int32_t>(touch, kTouchTap, 0);
  OpenScreen(channel);
}

void Apply(const Choice& choice) {
  auto* table = Songs();
  if (table == nullptr || !KnownChannel(choice.channel)) return;
  prefs_set(PrefsKey(choice.channel), string_new(FormatSongs(choice.songs).c_str()), nullptr);
  next_tag_check = 0.0;
  const auto songs = Playlist(table, choice.channel);
  __android_log_print(ANDROID_LOG_INFO, "GGFM", "playlist: channel %d set to %zu songs, shuffle=%d",
                      choice.channel, songs.size(), choice.shuffle);
  if (songs.empty()) return;
  // What the icons call when tapped: it sets and saves the mode, and lights the icon.
  change_mode(choice.shuffle ? kModeShuffle : kModeAll, nullptr);
  auto* info = user_info(table_instance(nullptr), nullptr);
  if (info == nullptr) return;
  // Play starts the list over, also when its first song is already on: the game loads it again.
  shuffles[choice.channel].Restart();
  const auto first = choice.shuffle ? shuffles[choice.channel].Next(songs, 0, Random()) : songs.front();
  // As the game does when a song ends: store the choice, then announce it.
  if (!select_song(info, choice.channel, first, nullptr)) return;
  if (auto* main = ui_main(nullptr)) announce_song(main, first, nullptr);
}

// Writes one of our labels, making it first when its menu is new. `parent` is the component it hangs on.
void Write(Label& ours, const std::int32_t channel, void* parent, const Vector3 place, const std::int32_t pivot,
           const std::int32_t size, const std::int32_t effect, Rgba colour, const std::string& text,
           const float alpha) {
  auto* menu = menus[channel].Get();
  auto* label = ours.menu.Get() == menu ? ours.label.Get() : nullptr;
  if (label == nullptr) {
    auto* title = Title(channel);
    if (text.empty() || title == nullptr || !Alive(parent)) return;
    auto* copy = instantiate(get_game_object(title, nullptr), get_transform(parent, nullptr), false, nullptr);
    label = copy == nullptr ? nullptr : component_by_name(copy, string_new("UILabel"), nullptr);
    if (label == nullptr) return;
    if (auto* old = ours.label.Get()) destroy_object(get_game_object(old, nullptr), nullptr);
    ours.menu.Set(menu);
    ours.label.Set(label);
    ours.text.clear();
    set_pivot(label, pivot, nullptr);
    set_local_position(object_transform(copy, nullptr), place, nullptr);
    set_depth(label, kTagDepth, nullptr);
    font_size(label, size, nullptr);
    effect_style(label, effect, nullptr);
    effect_colour(label, {1.0f, 1.0f, 1.0f, 1.0f}, nullptr);
    label_set_text(label, string_new(""), nullptr);
  }
  if (ours.text != text) {
    ours.text = text;
    label_set_text(label, string_new(text.c_str()), nullptr);
  }
  colour.a = alpha;
  set_colour(label, colour, nullptr);
}

void WriteTag(const std::int32_t channel, const std::string& text, const float alpha) {
  Write(tag, channel, Title(channel), {kTagX, kTagY, 0.0f}, kPivotRight, kTagFontSize, kPlain, kDeepPink, text, alpha);
}

void WriteNotes(const std::int32_t channel, const bool playing) {
  const auto note = [&](Label& ours, const std::uintptr_t icon, const std::int32_t mode) {
    Write(ours, channel, Toggle(channel, icon), {kNoteX, kNoteY, 0.0f}, kPivotCentre, kNoteFontSize, kOutline, kPink,
          playing && ModeIs(mode) ? "♪" : "", 1.0f);
  };
  note(all_note, kLayout[channel].all, kModeAll);
  note(shuffle_note, kLayout[channel].shuffle, kModeShuffle);
}

void StopHint() {
  if (hint_channel == 0) return;
  if (auto* toggle = Toggle(hint_channel, kLayout[hint_channel].shuffle))
    set_local_scale(get_transform(toggle, nullptr), hint_scale, nullptr);
  if (menus[hint_channel].Get() != nullptr) WriteTag(hint_channel, "", 0.0f);
  hint_channel = 0;
}

// Every minute or two the shuffle icon beats twice beside a short label, so that the player learns it
// can be held. Never while a playlist is on, and only on a clear home screen.
void DrawHint(const double now) {
  const auto time = now - hint_started;
  auto* toggle = Toggle(hint_channel, kLayout[hint_channel].shuffle);
  if (toggle == nullptr || time >= kHintSeconds || held_channel != 0) {
    StopHint();
    return;
  }
  const auto beat = time < kHintBeats ? std::abs(std::sin(time * 2.0 * std::numbers::pi / kHintBeats)) : 0.0;
  const auto scale = static_cast<float>(1.0 + kHintGrowth * beat);
  set_local_scale(get_transform(toggle, nullptr), {hint_scale.x * scale, hint_scale.y * scale, hint_scale.z}, nullptr);
  const auto alpha = std::clamp(std::min(time, kHintSeconds - time) / kHintFade, 0.0, 1.0);
  WriteTag(hint_channel, "♪ " + Text("playlistHint"), static_cast<float>(alpha));
}

// The panel comes first: its camera is the one that draws the tutorial layer, the pop-up included.
bool MakeTutorialPanel() {
  auto* layer = At(ui_main(nullptr), kMainLayer);
  auto* prefab = resources_load(string_new(kTutorialPanel), nullptr);
  auto* object = layer == nullptr || prefab == nullptr
                     ? nullptr : instantiate(prefab, object_transform(layer, nullptr), false, nullptr);
  if (object == nullptr) return false;
  tutorial_object.Set(object);
  set_active(object, true, nullptr);
  auto* panel = component_by_name(object, string_new("GgUITutorialPanel"), nullptr);
  if (panel == nullptr) return false;
  tutorial_panel.Set(panel);
  tutorial_init(panel, nullptr);
  return true;
}

void StartTutorial(void* table, const double now) {
  if (!HomeScreenIsClear() || tutorial_running(nullptr) || held_channel != 0) {
    clear_since = 0.0;
    return;
  }
  if (clear_since == 0.0) clear_since = now;
  if (now - clear_since < kTutorialClear || now < next_tutorial || TutorialDone()) return;
  if (UnlockedSongs(table, kTutorialChannel).size() < kTutorialSongs) return;
  tutorial = Tutorial::kPopup;
  tutorial_since = now;
  auto* popup = MakeTutorialPanel() ? push_screen(ui_main(nullptr), kTutorialPopup, true, nullptr) : nullptr;
  if (popup == nullptr) {
    EndTutorial("could not start", false);
    return;
  }
  const auto words = kTutorialPortrait + Text("playlistWelcome");
  tutorial_popup_show(popup, string_new(words.c_str()), nullptr, nullptr);
  __android_log_print(ANDROID_LOG_INFO, "GGFM", "playlist: tutorial started");
}

// What the stock DoCurrentStep does for a message with an arrow, minus the button it lays over the
// target: the real icon has to feel the finger.
bool ShowArrow() {
  auto* target = At(Toggle(kTutorialChannel, kLayout[kTutorialChannel].shuffle), kToggleSprite);
  auto* panel = tutorial_panel.Get();
  if (!Alive(target) || panel == nullptr) return false;
  tutorial_toast(panel, string_new(Text("playlistHold").c_str()), 0, nullptr);
  tutorial_skip_button(panel, nullptr);
  tutorial_unblock(panel, nullptr);
  set_active(At(panel, kPanelIndicator), true, nullptr);
  write_barrier(panel, reinterpret_cast<void**>(reinterpret_cast<std::uintptr_t>(panel) + kPanelTarget), target);
  tutorial_place_arrow(panel, target, string_new("Top"), nullptr);
  return true;
}

void TickTutorial(const std::int32_t channel, const double now) {
  const bool clear = HomeScreenIsClear();
  if (tutorial == Tutorial::kPopup) {
    if (now - tutorial_since < kPopupLeast || !clear) return;
    if (channel != kTutorialChannel || !ShowArrow()) {
      EndTutorial("could not show its arrow", false);
      return;
    }
    tutorial = Tutorial::kArrow;
    tutorial_since = now;
    return;
  }
  if (channel != kTutorialChannel || !clear || tutorial_object.Get() == nullptr) EndTutorial("interrupted", false);
  else if (now - tutorial_since > kTutorialLongest) EndTutorial("timed out", true);
}

// The SKIP button of our panel; the stock one goes on to skip the game's own tutorial.
void TutorialSkipHook(void* panel, const void* method) {
  if (panel != nullptr && panel == tutorial_panel.Get()) EndTutorial("skipped", true);
  else original_tutorial_skip(panel, method);
}

std::string CountText(const std::size_t count) {
  auto text = Text("playlistCount");
  const auto place = text.find("%d");
  return "♪ " + (place == std::string::npos ? std::to_string(count)
                                           : text.replace(place, 2, std::to_string(count)));
}

// The number of songs stays up while a playlist is on; otherwise the hint shows now and then.
void TickTag(const double now) {
  if (hint_channel != 0) DrawHint(now);
  if (now < next_tag_check) return;
  next_tag_check = now + kTagEvery;
  auto* core = game_core(nullptr);
  const auto channel = core == nullptr ? 0 : current_area(core, nullptr);
  if (tutorial != Tutorial::kNone) {
    TickTutorial(channel, now);
    return;
  }
  if (!KnownChannel(channel) || menus[channel].Get() == nullptr || now - menu_since[channel] < kReadyAfter) return;
  auto* table = Songs();
  if (table == nullptr) return;
  const auto count = Playlist(table, channel).size();
  WriteNotes(channel, count != 0);
  if (count != 0) {
    StopHint();
    next_hint = now + NextHintDelay();
    WriteTag(channel, CountText(count), ModeIs(kModeOne) ? kTagWaiting : 1.0f);
    return;
  }
  if (hint_channel != 0) return;
  WriteTag(channel, "", 0.0f);
  if (channel == kTutorialChannel) StartTutorial(table, now);
  if (tutorial != Tutorial::kNone) return;
  if (next_hint == 0.0) next_hint = now + NextHintDelay();
  if (now < next_hint || !HomeScreenIsClear() || tutorial_running(nullptr)) return;
  next_hint = now + NextHintDelay();
  auto* toggle = Toggle(channel, kLayout[channel].shuffle);
  if (toggle == nullptr || UnlockedSongs(table, channel).size() < kFewestSongs) return;
  hint_scale = get_local_scale(get_transform(toggle, nullptr), nullptr);
  hint_started = now;
  hint_channel = channel;
  __android_log_print(ANDROID_LOG_INFO, "GGFM", "playlist: hint shown");
}

// What the screen asked for. A song that is still loading for a preview comes first, so that the
// game's player never waits for two at once.
void TakeRequests() {
  std::optional<Choice> choice;
  std::optional<Preview> preview;
  {
    std::lock_guard lock(choice_mutex);
    if (queued_choice) queued_preview = Preview{0, 0};
    if (queued_preview && queued_preview->song == 0) StopSongPreview();
    if (SongPreviewIsLoading()) return;
    choice.swap(queued_choice);
    preview.swap(queued_preview);
  }
  if (choice) Apply(*choice);
  if (!preview || preview->song == 0 || !KnownChannel(preview->channel)) return;
  const auto songs = UnlockedSongs(Songs(), preview->channel);
  const auto song = std::find_if(songs.begin(), songs.end(),
                                 [&preview](const Song& entry) { return entry.id == preview->song; });
  if (song == songs.end() || StartSongPreview(preview->channel, song->row)) return;
  std::lock_guard lock(choice_mutex);  // the player is busy: again on the next frame
  if (!queued_preview) queued_preview = preview;
}

void TickHook(void* ui_camera, const void* method) {
  original_tick(ui_camera, method);
  if (menus[1].Get() == nullptr && menus[2].Get() == nullptr) return;  // not in the game yet
  const auto now = Now();
  TickHold(ui_camera, now);
  TakeRequests();
  TickSongPreview();
  TickTag(now);
}
}  // namespace

void QueuePlaylist(const std::int32_t channel, SongList songs, const bool shuffle) {
  std::lock_guard lock(choice_mutex);
  queued_choice = Choice{channel, std::move(songs), shuffle};
}

void QueueSongPreview(const std::int32_t channel, const std::int32_t song) {
  std::lock_guard lock(choice_mutex);
  queued_preview = Preview{channel, song};
}

bool InitializePlaylist(void* il2cpp_handle, const std::uintptr_t il2cpp_base) {
  const auto declared = std::any_of(kGeneratedHookTargets.begin(), kGeneratedHookTargets.end(),
                                    [](const auto& target) { return target.name.starts_with("ui.playlist."); });
  if (!declared) return true;
  // Called through the hooked entries on purpose: the prefs hooks put the key under the account.
  const ClientFunction functions[] = {
      Function("prefs.setString", prefs_set),
      Function("prefs.getString", prefs_get),
      Function("gameplay.table.instance", table_instance),
      Function("gameplay.music.contains", has_song),
      Function("ads.globalManager", global_manager),
      Function("ui.playlist.uiMain", ui_main),
      Function("ui.playlist.gameCore", game_core),
      Function("ui.playlist.currentArea", current_area),
      Function("ui.playlist.stackCount", stack_count),
      Function("ui.playlist.anyPopupOpen", any_popup_open),
      Function("ui.playlist.userMusic", user_music),
      Function("ui.playlist.userInfo", user_info),
      Function("ui.playlist.songTitle", song_title),
      Function("ui.playlist.revealInt", reveal_int),
      Function("ui.playlist.revealBool", reveal_bool),
      Function("ui.playlist.selectSong", select_song),
      Function("ui.playlist.announceSong", announce_song),
      Function("ui.playlist.changeMode", change_mode),
      Function("ui.playlist.getGameObject", get_game_object),
      Function("ui.playlist.getTransform", get_transform),
      Function("ui.playlist.objectTransform", object_transform),
      Function("ui.playlist.instantiate", instantiate),
      Function("ui.playlist.componentByName", component_by_name),
      Function("ui.playlist.setLocalPosition", set_local_position),
      Function("ui.playlist.setLocalScale", set_local_scale),
      Function("ui.playlist.getLocalScale", get_local_scale),
      Function("ui.playlist.setColour", set_colour),
      Function("ui.playlist.setDepth", set_depth),
      Function("ui.playlist.setPivot", set_pivot),
      Function("ui.playlist.fontSize", font_size),
      Function("ui.playlist.effectStyle", effect_style),
      Function("ui.playlist.effectColour", effect_colour),
      Function("ui.playlist.labelSetText", label_set_text),
      Function("ui.playlist.tutorialRunning", tutorial_running),
      Function("ui.playlist.pushScreen", push_screen),
      Function("ui.playlist.tutorialPopupShow", tutorial_popup_show),
      Function("ui.playlist.tutorialInit", tutorial_init),
      Function("ui.playlist.tutorialToast", tutorial_toast),
      Function("ui.playlist.tutorialSkipButton", tutorial_skip_button),
      Function("ui.playlist.tutorialUnblock", tutorial_unblock),
      Function("ui.playlist.tutorialPlaceArrow", tutorial_place_arrow),
      Function("ui.playlist.resourcesLoad", resources_load),
      Function("ui.playlist.setActive", set_active),
      Function("ui.playlist.destroy", destroy_object),
  };
  const ClientFunction exports[] = {
      Function("il2cpp_string_new", string_new),
      Function("il2cpp_gc_wbarrier_set_field", write_barrier),
      Function("il2cpp_gchandle_new_weakref", weak_handle_new),
      Function("il2cpp_gchandle_get_target", weak_handle_target),
      Function("il2cpp_gchandle_free", weak_handle_free),
  };
  const bool declared_all = BindFunctions(il2cpp_base, functions, kGeneratedHookTargets, kGeneratedDependencies);
  const bool exported_all = BindExports(il2cpp_handle, exports);
  return InitializeSongPreview(il2cpp_handle, il2cpp_base) && declared_all && exported_all;
}

HookBinding ResolvePlaylistHook(const std::string_view name) {
  const auto bind = [](auto* hook, auto*& original) {
    return HookBinding{reinterpret_cast<void*>(hook), reinterpret_cast<void**>(&original)};
  };
  if (name == "ui.playlist.tick") return bind(TickHook, original_tick);
  if (name == "ui.playlist.menu1") return bind(Menu1Hook, original_menu1);
  if (name == "ui.playlist.menu2") return bind(Menu2Hook, original_menu2);
  if (name == "ui.playlist.popupEnable") return bind(PopupEnableHook, original_popup_enable);
  if (name == "ui.playlist.popupDisable") return bind(PopupDisableHook, original_popup_disable);
  if (name == "ui.playlist.next") return bind(NextHook, original_next);
  if (name == "ui.playlist.previous") return bind(PreviousHook, original_previous);
  if (name == "ui.playlist.random") return bind(RandomHook, original_random);
  if (name == "ui.playlist.tutorialSkip") return bind(TutorialSkipHook, original_tutorial_skip);
  return ResolveSongPreviewHook(name);
}
}  // namespace ggfm
