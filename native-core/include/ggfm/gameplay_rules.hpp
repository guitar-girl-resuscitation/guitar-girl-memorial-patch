#pragma once

#include <array>
#include <cstdint>

namespace ggfm {
constexpr int DailyPassSeason(std::int64_t unix_seconds, int offset_minutes,
                              std::int64_t anchor_day, int anchor_season) {
  const auto local = unix_seconds + offset_minutes * 60LL;
  const auto day = local / 86400 - (local % 86400 < 0);
  const auto index = (anchor_season - 1 + day % 13 - anchor_day % 13) % 13;
  return static_cast<int>((index + 13) % 13 + 1);
}

// Only the active, fully initialized table graph may bind a late snapshot.
// During cold-start the stock loader must keep deferring until tables exist.
constexpr bool RefreshLoadedContent(bool requested, bool tables_initialized,
                                    bool active_manager) {
  return requested || (tables_initialized && active_manager);
}

constexpr std::int64_t LocalDayEndTicks(std::int64_t unix_seconds,
                                       std::int32_t utc_offset_minutes) {
  const std::int64_t local_seconds = unix_seconds + utc_offset_minutes * 60LL;
  const std::int64_t day = local_seconds / 86400 -
      (local_seconds < 0 && local_seconds % 86400 != 0 ? 1 : 0);
  return ((day + 1) * 86400 - 1 + 62135596800LL) * 10000000LL;
}

// The stock RPC clock represents Unix time as UTC+9 DateTime ticks, independent
// of device timezone. Keep rotation at device midnight, but express BOTH bounds
// in the clock used by SubscribeList.IsActive and the countdown UI.
constexpr std::int64_t PassDayEndTicks(std::int64_t unix_seconds,
                                      std::int32_t utc_offset_minutes) {
  return LocalDayEndTicks(unix_seconds, utc_offset_minutes) +
      (540LL - utc_offset_minutes) * 60 * 10000000LL;
}

constexpr std::int64_t PassDayStartTicks(std::int64_t unix_seconds,
                                        std::int32_t utc_offset_minutes) {
  return PassDayEndTicks(unix_seconds, utc_offset_minutes) - 86399LL * 10000000LL;
}

struct QuestClaimProjection {
  std::array<bool, 3> received{};
  std::int64_t usn = 0;

  std::int64_t stage = 0;

  void Update(std::int64_t owner, std::int64_t current, const std::array<std::int16_t, 3>& flags) {
    usn = owner;
    stage = current;
    for (std::size_t i = 0; i < received.size(); ++i) received[i] = flags[i] == 1;
  }

  int State(std::int64_t owner, std::int64_t current, int index, int stock_state) const {
    return owner == usn && current > 0 && current == stage &&
        index >= 1 && index <= 3 && received[index - 1]
        ? 2 : stock_state;
  }
};
}  // namespace ggfm
