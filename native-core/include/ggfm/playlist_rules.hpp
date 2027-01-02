#pragma once

#include <algorithm>
#include <cstddef>
#include <cstdint>
#include <random>
#include <string>
#include <string_view>
#include <vector>

namespace ggfm {
using SongList = std::vector<std::int32_t>;

constexpr std::size_t kFewestSongs = 2;    // a playlist of one song is the stock "repeat one" mode
constexpr std::size_t kTutorialSongs = 5;  // unlocked songs before the tutorial is worth showing

// "12,7,30" as stored in PlayerPrefs. Anything that is not a positive id is skipped.
inline SongList ParseSongs(const std::u16string_view text) {
  constexpr std::int64_t kTooLarge = std::int64_t{1} << 31;
  SongList songs;
  std::int64_t id = 0;
  for (std::size_t i = 0; i <= text.size(); ++i) {
    if (i < text.size() && text[i] >= u'0' && text[i] <= u'9') {
      id = std::min(id * 10 + (text[i] - u'0'), kTooLarge);
      continue;
    }
    if (id > 0 && id < kTooLarge && std::find(songs.begin(), songs.end(), id) == songs.end())
      songs.push_back(static_cast<std::int32_t>(id));
    id = 0;
  }
  return songs;
}

inline std::string FormatSongs(const SongList& songs) {
  std::string text;
  for (const auto id : songs) text += (text.empty() ? "" : ",") + std::to_string(id);
  return text;
}

// The song after or before the current one; `songs` is not empty.
inline std::int32_t StepSong(const SongList& songs, const std::int32_t current, const bool forward) {
  const auto found = std::find(songs.begin(), songs.end(), current);
  if (found == songs.end()) return forward ? songs.front() : songs.back();
  const auto index = static_cast<std::size_t>(found - songs.begin());
  return songs[(index + (forward ? 1 : songs.size() - 1)) % songs.size()];
}

// Plays every song once before any repeats, and never the same one twice in a row.
class SongShuffle {
 public:
  void Restart() { left_.clear(); }

  // `songs` holds at least two different songs.
  template <typename Engine>
  std::int32_t Next(const SongList& songs, const std::int32_t current, Engine& engine) {
    if (from_ != songs) {
      from_ = songs;
      left_.clear();
    }
    std::erase(left_, current);
    if (left_.empty()) {
      left_ = songs;
      std::erase(left_, current);
      std::shuffle(left_.begin(), left_.end(), engine);
    }
    const auto id = left_.back();
    left_.pop_back();
    return id;
  }

 private:
  SongList from_;
  SongList left_;
};
}  // namespace ggfm
