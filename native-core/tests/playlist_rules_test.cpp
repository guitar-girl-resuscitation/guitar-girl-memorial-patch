#include "ggfm/playlist_rules.hpp"
#include "ggfm/sha256.hpp"

#include <cassert>
#include <cstdio>
#include <set>

int main() {
  using ggfm::SongList;
  assert(ggfm::ParseSongs(u"") == SongList{});
  assert(ggfm::ParseSongs(u"12,7,30") == (SongList{12, 7, 30}));
  assert(ggfm::ParseSongs(u",12,,12,x,0,99999999999999999999,5,") == (SongList{12, 5}));
  assert(ggfm::ParseSongs(u"2147483647") == SongList{2147483647});
  assert(ggfm::FormatSongs({12, 7, 30}) == "12,7,30");
  assert(ggfm::FormatSongs({}).empty());

  const SongList songs{4, 9, 2, 7};
  assert(ggfm::StepSong(songs, 4, true) == 9 && ggfm::StepSong(songs, 7, true) == 4);
  assert(ggfm::StepSong(songs, 4, false) == 7 && ggfm::StepSong(songs, 2, false) == 9);
  assert(ggfm::StepSong(songs, 100, true) == 4 && ggfm::StepSong(songs, 100, false) == 7);

  std::mt19937 engine{1};
  ggfm::SongShuffle shuffle;
  std::int32_t current = 0;
  for (int round = 0; round < 50; ++round) {
    std::set<std::int32_t> heard;
    for (std::size_t i = 0; i < (round == 0 ? 4U : 3U); ++i) {
      const auto next = shuffle.Next(songs, current, engine);
      assert(next != current && heard.insert(next).second);
      current = next;
    }
  }
  // An edited list starts a new round and never plays a removed song.
  for (int i = 0; i < 20; ++i) {
    const auto next = shuffle.Next({9, 2}, current, engine);
    assert((next == 9 || next == 2) && next != current);
    current = next;
  }

  // FIPS 180-4 example: "abc".
  constexpr auto digest = ggfm::Sha256(std::array<std::uint8_t, 3>{'a', 'b', 'c'});
  static_assert(digest[0] == 0xba && digest[1] == 0x78 && digest[2] == 0x16 && digest[3] == 0xbf);
  static_assert(digest[28] == 0xf2 && digest[29] == 0x00 && digest[30] == 0x15 && digest[31] == 0xad);
  std::puts("playlist rules: PASS");
}
