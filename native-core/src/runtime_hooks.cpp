#include "ggfm/runtime_hooks.hpp"

#include "ggfm/runtime.hpp"
#include "ggfm/local_transport.hpp"
#include <unistd.h>
#include <fcntl.h>
#include <vector>
#include <mutex>
#include <cerrno>
#include <charconv>
#include <cstdlib>
#include "ggfm/memorial_ui.hpp"
#include "ggfm/playlist.hpp"
#include "ggfm/gameplay_compat.hpp"
#include "ggfm/admin_bridge.hpp"
#include "ggfm/client_save.hpp"
#include "ggfm/offline_sdk.hpp"
#include "ggfm/popup_completion.hpp"
#include "ggfm/large_number_display.hpp"
#include "ggfm/plain_ellipsis.hpp"

#include <android/log.h>
#include <dlfcn.h>

#include <array>
#include <atomic>
#include <chrono>
#include <cstdint>
#include <cstring>
#include <string>
#include <string_view>

namespace ggfm {
namespace {
#include "ggfm/generated_hook_targets.inc"

constexpr std::uintptr_t RuntimeField(std::string_view name) {
  for (const auto& field : kGeneratedFieldOffsets) {
    if (field.name == name) return field.offset;
  }
  return 0;
}
static_assert(RuntimeField("sdk.firebase.initialized") != 0);
static_assert(RuntimeField("sdk.googleAds.initialized") != 0);
static_assert(RuntimeField("sdk.appsflyer.initialized") != 0);
static_assert(RuntimeField("notice.maintenance.code") != 0);
static_assert(RuntimeField("offline.minSeconds") != 0);
static_assert(RuntimeField("offline.maxSeconds") != 0);
static_assert(RuntimeField("offline.startTicks") != 0);
static_assert(RuntimeField("offline.elapsedTicks") != 0);
static_assert(RuntimeField("popup.openCallback") != 0);
static_assert(RuntimeField("popup.closing") != 0);
static_assert(RuntimeField("popup.waitState") != 0);
static_assert(RuntimeField("popup.waitOwner") != 0);
static_assert(RuntimeField("popup.managerState") != 0);
static_assert(RuntimeField("label.encoding") != 0);
static_assert(RuntimeField("label.processedText") != 0);

struct Il2CppString {
  void* klass;
  void* monitor;
  std::int32_t length;
  char16_t chars[1];
};

using StringNew = Il2CppString* (*)(const char*);
using StringNewUtf16 = Il2CppString* (*)(const char16_t*, std::int32_t);
StringNew string_new = nullptr;
StringNewUtf16 string_new_utf16 = nullptr;
struct BigIntegerValue { std::int32_t sign; void* bits; };
struct UInt32Array {
  void* klass; void* monitor; void* bounds; std::uintptr_t length;
  std::uint32_t limbs[1];
};
using FormatBigInteger = Il2CppString* (*)(BigIntegerValue, std::int32_t, std::int32_t, bool, const void*);
FormatBigInteger original_format_big_integer = nullptr;

Il2CppString* FormatLargeInteger(BigIntegerValue value, std::int32_t precision,
                                std::int32_t threshold, bool option, const void* method) {
  if (value.bits != nullptr) {
    const auto* array = static_cast<const UInt32Array*>(value.bits);
    const auto preview = LargeNumberPreview(array->limbs, array->length, value.sign < 0, precision);
    if (!preview.empty()) return string_new(preview.c_str());
  }
  return original_format_big_integer(value, precision, threshold, option, method);
}
std::uintptr_t get_url_address = 0;
std::uintptr_t do_server_purchase_address = 0;
std::uintptr_t request_update_time_address = 0;
std::uintptr_t popup_base_confirm_address = 0;

using UrlGetter = Il2CppString* (*)(void*, const void*);
using SendRequest = void* (*)(void*, const void*);
using GetUrl = Il2CppString* (*)(void*, const void*);
using SetInt = void (*)(Il2CppString*, std::int32_t, const void*);
using GetInt = std::int32_t (*)(Il2CppString*, std::int32_t, const void*);
using SetFloat = void (*)(Il2CppString*, float, const void*);
using GetFloat = float (*)(Il2CppString*, float, const void*);
using SetString = void (*)(Il2CppString*, Il2CppString*, const void*);
using GetString = Il2CppString* (*)(Il2CppString*, Il2CppString*, const void*);
using HasKey = bool (*)(Il2CppString*, const void*);
using DeleteKey = void (*)(Il2CppString*, const void*);
using ObjectGetClass = void* (*)(void*);
using ClassGetMethod = const void* (*)(void*, const char*, int);
using ClassGetField = void* (*)(void*, const char*);
using FieldSetValue = void (*)(void*, void*, void*);
using FieldGetValue = void (*)(void*, void*, void*);
using ObjectUnbox = void* (*)(void*);
using RuntimeInvoke = void* (*)(const void*, void*, void**, void**);
using MaintenanceHandler = bool (*)(void*, void*, void*, const void*);
using MaintenancePopup = void (*)(void*, void**, void*, void*, const void*);
using ManagedTransition = void (*)(void*, const void*);
using PopupWait = bool (*)(void*, const void*);
using WriteBarrier = void (*)(void*, void**, void*);
WeakHandleNew popup_retain = nullptr;  // Same ABI, loaded from the STRONG export.
HandleTarget popup_target = nullptr;
HandleFree popup_release = nullptr;
WriteBarrier popup_clear = nullptr;

using ProcessLabel = void (*)(void*, bool, bool, const void*);
using WrapLabel = bool (*)(Il2CppString*, Il2CppString**, bool, bool, bool, const void*);
ProcessLabel original_process_label = nullptr;
WrapLabel original_wrap_label = nullptr;
thread_local PlainLabelContext plain_label_context;

void ProcessLabelText(void* label, bool legacy, bool full, const void* method) {
  auto* bytes = static_cast<std::uint8_t*>(label);
  PlainLabelScope scope(plain_label_context,
      label ? PlainLabelContext{label, bytes + RuntimeField("label.processedText"),
                                bytes[RuntimeField("label.encoding")] != 0}
            : PlainLabelContext{});
  original_process_label(label, legacy, full, method);
  SamplePresenceOnUnityThread();
  SampleAudioOnUnityThread();
}

bool WrapLabelText(Il2CppString* input, Il2CppString** output, bool keep_count,
                   bool wrap_colors, bool ellipsis, const void* method) {
  const bool result = original_wrap_label(input, output, keep_count, wrap_colors,
                                          ellipsis, method);
  if (plain_label_context.owner && !plain_label_context.encoding && ellipsis &&
      plain_label_context.output == output && input && input->length >= 0 &&
      output && *output && (*output)->length >= 0) {
    const auto replacement = PlainEllipsis(plain_label_context, output, ellipsis,
        {input->chars, static_cast<std::size_t>(input->length)},
        {(*output)->chars, static_cast<std::size_t>((*output)->length)});
    if (!replacement.empty()) {
      auto* value = string_new_utf16(replacement.data(),
                                    static_cast<std::int32_t>(replacement.size()));
      if (value) popup_clear(plain_label_context.owner,
                            reinterpret_cast<void**>(output), value);
    }
  }
  // UILabel measures this result next; do not change its cached geometry later.
  return result;
}

UrlGetter unused_url_original = nullptr;
ManagedTransition original_popup_end_scale = nullptr;
PopupWait original_popup_wait = nullptr;
SendRequest original_send = nullptr;
SetInt original_set_int = nullptr;
GetInt original_get_int = nullptr;
SetFloat original_set_float = nullptr;
GetFloat original_get_float = nullptr;
SetString original_set_string = nullptr;
GetString original_get_string = nullptr;
HasKey original_has_key = nullptr;
DeleteKey original_delete_key = nullptr;
ObjectGetClass object_get_class = nullptr;
ClassGetMethod class_get_method = nullptr;
ClassGetField class_get_field = nullptr;
FieldSetValue field_set_value = nullptr;
FieldGetValue field_get_value = nullptr;
ObjectUnbox object_unbox = nullptr;
RuntimeInvoke runtime_invoke = nullptr;
MaintenanceHandler original_maintenance_handler_object = nullptr;
MaintenanceHandler original_maintenance_handler_shared = nullptr;
MaintenancePopup original_maintenance_popup = nullptr;
ManagedTransition original_go_to_ingame = nullptr;
ManagedTransition original_go_to_event_intro = nullptr;
ManagedTransition original_offline_calculate = nullptr;
ManagedTransition original_offline_elapsed = nullptr;
ManagedTransition original_offline_reward = nullptr;

void LogOfflineState(const char* phase, void* instance) {
  if (instance == nullptr) return;
  // Audited v8 HibernationManagerSGT fields; diagnostics do not change timing.
  std::int32_t minimum = 0, maximum = 0;
  std::int64_t start = 0, elapsed = 0;
  const auto* bytes = static_cast<const char*>(instance);
  std::memcpy(&minimum, bytes + RuntimeField("offline.minSeconds"), sizeof(minimum));
  std::memcpy(&maximum, bytes + RuntimeField("offline.maxSeconds"), sizeof(maximum));
  std::memcpy(&start, bytes + RuntimeField("offline.startTicks"), sizeof(start));
  std::memcpy(&elapsed, bytes + RuntimeField("offline.elapsedTicks"), sizeof(elapsed));
  __android_log_print(ANDROID_LOG_INFO, "GGFM",
      "offline: %s min_seconds=%d max_seconds=%d start_ticks=%lld elapsed_ticks=%lld",
      phase, minimum, maximum, static_cast<long long>(start), static_cast<long long>(elapsed));
}

void OfflineCalculate(void* instance, const void* method) {
  LogOfflineState("calculate", instance);
  original_offline_calculate(instance, method);
}
void OfflineElapsed(void* instance, const void* method) {
  original_offline_elapsed(instance, method);
  LogOfflineState("elapsed", instance);
}
void OfflineReward(void* instance, const void* method) {
  LogOfflineState("reward", instance);
  original_offline_reward(instance, method);
}
std::atomic<std::uint32_t> game_url_call_count{0};
std::atomic<std::uint32_t> cdn_url_call_count{0};
std::atomic_bool memorial_notice_seen_this_process{false};
std::atomic_bool memorial_notice_refresh_requested{false};

bool InvokeDelegate(void* delegate, void** arguments, const int argument_count) {
  if (delegate == nullptr || object_get_class == nullptr ||
      class_get_method == nullptr || runtime_invoke == nullptr) {
    return false;
  }
  auto* klass = object_get_class(delegate);
  const auto* invoke = class_get_method(klass, "Invoke", argument_count);
  if (invoke == nullptr) return false;
  void* exception = nullptr;
  runtime_invoke(invoke, delegate, arguments, &exception);
  return exception == nullptr;
}

Il2CppString* Managed(const std::string& value) {
  return string_new == nullptr ? nullptr : string_new(value.c_str());
}

std::string Utf8ForLog(const Il2CppString* value) {
  if (value == nullptr || value->length < 0) return "<null>";
  std::string result;
  const auto length = static_cast<std::size_t>(value->length);
  result.reserve(length > 512 ? 512 : length);
  for (std::size_t index = 0; index < length && index < 512; ++index) {
    const auto character = value->chars[index];
    result.push_back(character <= 0x7f ? static_cast<char>(character) : '?');
  }
  return result;
}

Il2CppString* Namespaced(Il2CppString* key) {
  if (key == nullptr || string_new_utf16 == nullptr || key->length < 0) return key;
  const std::u16string original(key->chars, key->chars + key->length);
  const auto changed = NamespacePlayerPrefsKey(std::u16string_view(original));
  if (changed == original) return key;
  return string_new_utf16(changed.data(), static_cast<std::int32_t>(changed.size()));
}

Il2CppString* ReturnGameUrl(void*, const void*) {
  const auto context = GetRequestContext();
  const auto call = game_url_call_count.fetch_add(1, std::memory_order_relaxed) + 1;
  if (call <= 32) {
    __android_log_print(ANDROID_LOG_INFO, "GGFM",
                        "runtime: game URL getter call #%u -> %s", call,
                        context.endpoint.c_str());
  }
  return Managed(context.endpoint);
}

Il2CppString* ReturnCdnUrl(void*, const void*) {
  // AssetBundles stay in the user-supplied package. No public CDN is needed.
  const auto context = GetRequestContext();
  const auto call = cdn_url_call_count.fetch_add(1, std::memory_order_relaxed) + 1;
  if (call <= 8) {
    __android_log_print(ANDROID_LOG_INFO, "GGFM",
                        "runtime: CDN URL getter call #%u -> %s/AssetBundles",
                        call, context.endpoint.c_str());
  }
  return Managed(context.endpoint + "/AssetBundles");
}

Il2CppString* ReturnCompatibleApplicationVersion(const void*) {
  // GlobalManagerSGT in 8.0.0 removes dots from Application.version and then
  // parses the whole result as Int32. The memorial Android versionName keeps
  // its human-readable suffix, so expose the pinned source version only to
  // this legacy managed compatibility surface.
  return Managed("8.0.0");
}

using AssetManagerGetter = void* (*)(const void*);
using AssetUrlGetter = Il2CppString* (*)(void*, Il2CppString*, int, int, const void*);
using AssetSizeGetter = std::int64_t (*)(void*, Il2CppString*, int, int, const void*);
AssetManagerGetter asset_manager = nullptr;
AssetUrlGetter asset_url = nullptr;
AssetSizeGetter asset_size = nullptr;

// GgUtil's verifier normally makes a separate System.Net HEAD request, outside
// UnityWebRequest. Preserve its size comparison using the packaged asset source.
int ValidateAsset(Il2CppString* name, int bundle, int type, const void*) {
  const auto context = GetRequestContext();
  void* manager = asset_manager(nullptr);
  if (!manager || !name) return 2;
  auto* raw = asset_url(manager, name, bundle, type, nullptr);
  const auto url = Utf8ForLog(raw);
  if (!raw || raw->length != static_cast<int>(url.size()) ||
      !url.starts_with(context.endpoint + "/AssetBundles/")) return 2;
  std::int64_t expected = -1;
  const int status = DispatchLocal(context, "HEAD", url.c_str() + context.endpoint.size(),
      0, nullptr, 0, [](void* output, const std::uint8_t* bytes, std::size_t size) {
        const auto* start = reinterpret_cast<const char*>(bytes);
        std::int64_t value = -1;
        auto parsed = std::from_chars(start, start + size, value);
        if (parsed.ec == std::errc{} && parsed.ptr == start + size)
          *static_cast<std::int64_t*>(output) = value;
      }, &expected);
  const auto actual = asset_size(manager, name, bundle, type, nullptr);
  const bool valid = status == 200 && expected >= 0 && actual == expected;
  __android_log_print(valid ? ANDROID_LOG_INFO : ANDROID_LOG_ERROR, "GGFM",
                      "local asset validation status=%d expected=%lld actual=%lld",
                      status, static_cast<long long>(expected), static_cast<long long>(actual));
  return valid ? 1 : 2;
}

// Unity owns the original operation, download handler, coroutine and completion
// callbacks. Only replace its transport. A private unlinked file lets Unity
// consume the returned bytes asynchronously without an HTTP client or listener.
struct PendingReply {
  Il2CppGcHandle operation;
  int fd;
};
std::vector<PendingReply> pending_replies;
std::mutex reply_mutex;

bool InvokeRequest(void* obj, const char* name, void** args, void** result = nullptr) {
  if (!obj) return false;
  const auto* fn = class_get_method(object_get_class(obj), name, args ? 1 : 0);
  if (!fn) return false;
  void* error = nullptr;
  void* value = runtime_invoke(fn, obj, args, &error);
  if (result) *result = value;
  return !error;
}

void ReapReplies() {
  std::erase_if(pending_replies, [](PendingReply entry) {
    void* done = nullptr;
    if (!InvokeRequest(popup_target(entry.operation), "get_isDone", nullptr, &done) ||
        !done || !*static_cast<bool*>(object_unbox(done))) return false;
    popup_release(entry.operation);
    close(entry.fd);
    return true;
  });
}

struct LocalOutput {
  int fd;
  bool ready = false;

  static void Write(void* opaque, const std::uint8_t* bytes, std::size_t size) {
    auto& out = *static_cast<LocalOutput*>(opaque);
    while (size) {
      auto n = write(out.fd, bytes, size);
      if (n < 0 && errno == EINTR) continue;
      if (n <= 0) return;
      size -= n;
      bytes += n;
    }
    out.ready = lseek(out.fd, 0, SEEK_SET) == 0;
  }
};

void* SendLocal(void* request, const void* method) {
  const auto context = GetRequestContext();
  const auto get_url = reinterpret_cast<GetUrl>(get_url_address);
  auto* raw = get_url(request, nullptr);
  const auto url = Utf8ForLog(raw);
  if (url.starts_with("file:///") || url.starts_with("jar:file:///")) {
    return original_send(request, method);
  }
  // Never retry a mutation on the network, including on local dispatch failure.
  auto fail = [&](const char* why) -> void* {
    __android_log_print(ANDROID_LOG_ERROR, "GGFM", "local request failed: %s", why);
    void* missing = Managed("file:///ggfm-unavailable");
    return InvokeRequest(request, "set_url", &missing) ? original_send(request, method) : nullptr;
  };
  if (!raw || raw->length != static_cast<int>(url.size()) || context.endpoint.empty() ||
      !url.starts_with(context.endpoint + "/")) return fail("non-local URL");
  const auto path = url.substr(context.endpoint.size());
  std::size_t pending;
  {
    std::scoped_lock lock(reply_mutex);
    ReapReplies();
    pending = pending_replies.size();
  }
  if (pending >= 64) return fail("local operation limit");

  void* upload = nullptr;
  if (!InvokeRequest(request, "get_uploadHandler", nullptr, &upload)) return fail("upload getter");
  // Both pinned Unity ABIs store UploadHandlerRaw's owned NativeArray<byte>
  // in m_Payload. Copy it via metadata while the upload handler is alive.
  struct Payload { const std::uint8_t* data; int length; int allocator; } payload{};
  if (upload) {
    auto* field = class_get_field(object_get_class(upload), "m_Payload");
    if (!field) return fail("unknown upload type");
    field_get_value(upload, field, &payload);
    if (!payload.data || payload.length <= 0 || payload.length > 2097152) return fail("upload length");
  }
  auto name = context.private_directory + "/ggfm-reply-XXXXXX";
  LocalOutput out{mkostemp(name.data(), O_CLOEXEC)};
  if (out.fd < 0) return fail("private reply");
  if (unlink(name.c_str()) != 0) {
    close(out.fd);
    return fail("unlink reply");
  }
  void* target = Managed("file:///proc/self/fd/" + std::to_string(out.fd));
  void* verb = Managed("GET");
  if (!InvokeRequest(request, "set_url", &target) || !InvokeRequest(request, "set_method", &verb)) {
    close(out.fd);
    return fail("request setup");
  }
  // The additional form field stays outside the original Thrift envelope
  // and its replay key. Avoid running production getters during login/saves.
  std::string augmented;
  if (upload && payload.length > 0) {
    const std::string_view body(reinterpret_cast<const char*>(payload.data), payload.length);
    for (const auto* rpc : {"providePost", "buyShop", "buyPackage", "setPassReward",
                            "setUserFollowerQuest", "setUserFollowerProfileReward",
                            "setEventReward", "setAdReward", "getChThirdStarReward"}) {
      if (path.find(rpc) == std::string::npos && body.find(rpc) == std::string_view::npos) continue;
      const auto rates = ReadProductionSnapshot();
      if (!rates.empty()) {
        augmented.assign(body);
        augmented.append("&ggfm_production=").append(rates);
        payload.data = reinterpret_cast<const std::uint8_t*>(augmented.data());
        payload.length = static_cast<int>(augmented.size());
      } else {
        __android_log_print(ANDROID_LOG_WARN, "GGFM", "reward: production unavailable rpc=%s", rpc);
      }
      break;
    }
  }
  auto seq = NextRequestSequence();
  const int status = DispatchLocal(context, upload ? "POST" : "GET", path.c_str(), seq,
                                   payload.data, payload.length, LocalOutput::Write, &out);
  __android_log_print(ANDROID_LOG_INFO, "GGFM", "local dispatch seq=%llu status=%d pending=%zu",
                      static_cast<unsigned long long>(seq), status, pending);
  if (status < 200 || status >= 300 || !out.ready) {
    close(out.fd);
    return fail("server response");
  }
  auto* operation = original_send(request, method);
  if (operation) {
    std::scoped_lock lock(reply_mutex);
    pending_replies.push_back({popup_retain(operation, false), out.fd});
  } else {
    close(out.fd);
  }
  return operation;
}

void SetIntHook(Il2CppString* key, std::int32_t value, const void* method) {
  original_set_int(Namespaced(key), value, method);
}
std::int32_t GetIntHook(Il2CppString* key, std::int32_t fallback, const void* method) {
  return original_get_int(Namespaced(key), fallback, method);
}
void SetFloatHook(Il2CppString* key, float value, const void* method) {
  original_set_float(Namespaced(key), value, method);
}
float GetFloatHook(Il2CppString* key, float fallback, const void* method) {
  return original_get_float(Namespaced(key), fallback, method);
}
void SetStringHook(Il2CppString* key, Il2CppString* value, const void* method) {
  original_set_string(Namespaced(key), value, method);
  const auto name = Utf8ForLog(key);
  if (name == "Key_HibernationStartTimeTicks" || name == "Key_HibernationTotalTimeTicks") {
    static std::atomic<unsigned> logged{0};
    if (logged.fetch_add(1) < 32)
      __android_log_print(ANDROID_LOG_INFO, "GGFM", "offline: prefs write %s=%s readback=%s", name.c_str(), Utf8ForLog(value).c_str(),
                          Utf8ForLog(original_get_string(Namespaced(key), Managed("<missing>"), nullptr)).c_str());
  }
}
Il2CppString* GetStringHook(Il2CppString* key, Il2CppString* fallback, const void* method) {
  auto* result = original_get_string(Namespaced(key), fallback, method);
  const auto name = Utf8ForLog(key);
  if (name == "Key_HibernationStartTimeTicks" || name == "Key_HibernationTotalTimeTicks")
    __android_log_print(ANDROID_LOG_INFO, "GGFM", "offline: prefs read %s=%s", name.c_str(), Utf8ForLog(result).c_str());
  return result;
}
bool HasKeyHook(Il2CppString* key, const void* method) {
  return original_has_key(Namespaced(key), method);
}
void DeleteKeyHook(Il2CppString* key, const void* method) {
  const auto name = Utf8ForLog(key);
  if (name == "Key_HibernationStartTimeTicks" || name == "Key_HibernationTotalTimeTicks")
    __android_log_print(ANDROID_LOG_INFO, "GGFM", "offline: prefs delete %s", name.c_str());
  original_delete_key(Namespaced(key), method);
}
void DeleteAllHook(const void*) {
  // A global delete would erase every slot. Slot deletion is implemented by
  // the memorial save manager, which enumerates only its USN prefix.
}
// PlayerPrefs.Save remains native: key isolation is performed by the read/write
// hooks. A forwarding-only hook adds no behavior and needlessly relocates the
// ARMv7 internal-call resolver's PC-relative loads.

using ManagerGetter = void* (*)(const void*);
using StockAdComplete = void (*)(void*, void*, const void*);
using ShopReceipt = void (*)(void*, void*, const void*);
using StaticFieldGet = void (*)(void*, void*);
ManagerGetter ad_global_manager = nullptr;
StockAdComplete stock_ad_complete = nullptr;
ShopReceipt stock_shop_receipt = nullptr;
StaticFieldGet read_static = nullptr;

template<class T> T AdField(const void* obj, unsigned offset) {
  T value{};
  if (obj) std::memcpy(&value, static_cast<const char*>(obj) + offset, sizeof(value));
  return value;
}

void CompleteLocalAd(void* manager, int type, void* success, const void* method) {
  if (!success) return;
  if (type >= 5 && type <= 7) {
    // Free likes/hearts/chocolate: the callback initiates buyShop. Its
    // committed reward receipt, below, owns the ad-view notification.
    InvokeDelegate(success, nullptr, 0);
    return;
  }
  // Stock premium path invokes the reward action, then broadcasts
  // GlobalManagerSGT.OnSuccessAdViewEvent to all subscribed game systems.
  stock_ad_complete(manager, success, method);
  if (type == 1 || type == 2) {
    const auto ack = AdminRequest("POST", "/memorial/v1/events/skill-reset-ad");
    const auto line = "skill.reset chapter=" + std::to_string(type) + " callback=completed http=" + std::to_string(ack.status);
    RecordGameplayEvent(line.c_str());
    if (!ack.ok()) __android_log_print(ANDROID_LOG_WARN, "GGFM", "skill-reset ad acknowledgement HTTP %d", ack.status);
  }
}

void PremiumAdComplete(void* instance, void* success, const void* method) {
  auto* manager = ad_global_manager(nullptr);
  // The stock coroutine can pass a null instance. ShowRewardedAd stores
  // the type on the singleton before branching on the Remove Ads buff.
  CompleteLocalAd(instance, AdField<int>(manager, sizeof(void*) == 8 ? 0xa0 : 0x74), success, method);
}

void RewardedAdHook(std::int32_t type, void* success, void*, const void*) {
  CompleteLocalAd(ad_global_manager(nullptr), type, success, nullptr);
}

void NoReadyAdHook(void* manager, std::int32_t type, void* success, void*, const void*) {
  CompleteLocalAd(manager, type, success, nullptr);
}

// Memorial packs use the ordinary confirmation or skip it entirely. Neither
// path opens ShopDetail. The stock quest handler checks the active condition
// and caps progress at its target, including when both callbacks run.
void NotifyMasterPack(void* purchase) {
  if (AdField<int>(purchase, 2 * sizeof(void*)) == 50006)
    NotifyShopDetail(purchase);
}

using OpenShop = void (*)(void*, void*, void*, const void*);
OpenShop stock_open_shop = nullptr;

// All three SetData row wrappers hold the purchase reference immediately
// after the IL2CPP header. A shop containing only other items must not count.
template<int Slot> OpenShop stock_bind_shop = nullptr;
template<int Slot>
void BindShopWithQuest(void* controller, void* row, void* click, const void* method) {
  stock_bind_shop<Slot>(controller, row, click, method);
  NotifyMasterPack(AdField<void*>(row, 2 * sizeof(void*)));
}

void OpenShopWithQuest(void* manager, void* purchase, void* confirm, const void* method) {
  stock_open_shop(manager, purchase, confirm, method);
  NotifyMasterPack(purchase);
}

void RewardedShopReceipt(void* closure, void* response, const void* method) {
  constexpr unsigned p = sizeof(void*);
  auto* purchase = AdField<void*>(closure, 3*p);
  auto* item = AdField<void*>(purchase, 3*p);
  const int id = AdField<int>(item, 2*p);
  auto* data = AdField<void*>(response, 6*p);
  auto* rewards = AdField<void*>(data, p == 8 ? 0x20 : 0x18);
  const bool has_rewards = AdField<int>(rewards, 3*p) > 0;
  const bool earned = (id == 2 || id == 3 || id == 18) && has_rewards;
  stock_shop_receipt(closure, response, method); // includes the stock per-item events
  if (has_rewards) NotifyMasterPack(purchase);
  if (!earned) return; // retries carry an empty Reward_data
  auto* manager = ad_global_manager(nullptr);
  if (!manager) return;
  // Verified compiler-generated backing field of OnSuccessAdViewEvent.
  auto* field = class_get_field(object_get_class(manager), "뀈뀋뀌뀏뀉뀊뀁뀏뀁뀄뀁");
  void* listeners = nullptr;
  if (field) read_static(field, &listeners);
  if (listeners) InvokeDelegate(listeners, nullptr, 0);
}

void RequestAndLoadRewardedAdHook(void*, const void*) {
  // PR #2: the stock failure callback immediately retries this entry. There is
  // no external ad lifecycle in the memorial build; existing local completion
  // hooks own rewards. Suppress creation, not the callback that grants rewards.
  static std::atomic_flag reported = ATOMIC_FLAG_INIT;
  if (!reported.test_and_set(std::memory_order_relaxed))
    __android_log_print(ANDROID_LOG_INFO, "GGFM", "ads: external rewarded-ad loading disabled; local rewards active");
}

bool InstallLocalMembership(void* manager) {
  const auto fail = [](const char* stage) {
    __android_log_print(ANDROID_LOG_ERROR, "GGFM", "identity: local membership failed stage=%s", stage);
    return false;
  };
  if (!manager) return fail("manager-null");
  const auto context = GetRequestContext();
  const auto member_id = LocalMemberId(context.usn);
  if (member_id.empty()) return fail("local-session-identity");
  auto* klass = object_get_class(manager);
  // Resolve all members before changing any state. The pinned stock commit
  // sets ApiServer's login type/member/token/guest/conflict and PPLogin=true.
  // Calling only success (rev75) leaves those fields unset and causes re-login.
  const auto* commit = class_get_method(klass, "뀅뀍뀏뀐뀍뀋뀁뀐뀃뀃뀐", 4);
  const auto* check = class_get_method(klass, "IsLoggedIn", 0);
  std::array<void*, 4> fields{
      class_get_field(klass, "ppMemberId"), class_get_field(klass, "ppAccessToken"),
      class_get_field(klass, "ppConflictMemberId"), class_get_field(klass, "ppIsGuestLogin")};
  if (!commit || !check) return fail("method-resolution");
  for (auto* field : fields) if (!field) return fail("field-resolution");
  auto* member = Managed(member_id);
  // This is a local compatibility marker, not a publisher credential or the
  // HTTP capability. It must never be usable outside the embedded endpoint.
  auto* token = Managed("ggfm-local-session");
  auto* conflict = Managed("");
  if (!member || !token || !conflict) return fail("managed-strings");
  bool guest = true;
  // In this pinned IL2CPP API, instance reference fields take the object
  // directly (SetValueRaw(..., deref=false)), unlike value-type fields.
  // Passing &member stores a stack address which later crashes GC traversal.
  field_set_value(manager, fields[0], member);
  field_set_value(manager, fields[1], token);
  field_set_value(manager, fields[2], conflict);
  field_set_value(manager, fields[3], &guest);
  void* arguments[]{&guest, member, token, conflict};
  void* exception = nullptr;
  runtime_invoke(commit, manager, arguments, &exception);
  if (exception) return fail("stock-commit-exception");
  // IsLoggedIn returns a boxed bool. Invoke through IL2CPP so a missing
  // dependency is handled as failure, not swallowed as a successful login.
  void* boxed = runtime_invoke(check, manager, nullptr, &exception);
  if (exception) return fail("logged-in-check-exception");
  if (!boxed) return fail("logged-in-check-null");
  auto* value = static_cast<bool*>(object_unbox(boxed));
  return value && *value ? true : fail("logged-in-check-false");
}

void RetiredFirebaseUserIdHook(Il2CppString*, const void*) {
  // Local identity still commits through the stock membership method. Only
  // the retired telemetry sink is suppressed; never log its identifier.
}
void RetiredFirebasePropertyHook(Il2CppString*, Il2CppString*, const void*) {}

void PmangMembershipLoginHook(void* manager, void* on_success, void* on_failure, const void*) {
  const bool ready = InstallLocalMembership(manager);
  __android_log_print(ready ? ANDROID_LOG_INFO : ANDROID_LOG_ERROR, "GGFM",
                      "identity: local membership state committed=%d", ready);
  InvokeDelegate(ready ? on_success : on_failure, nullptr, 0);
}

void PopupConfirmHook(void* popup, const void*) {
  auto* state = reinterpret_cast<std::int32_t*>(
      static_cast<std::uint8_t*>(popup) + RuntimeField("popup.managerState"));
  if (!BeginPopupConfirmation(*state)) return;
  // These four audited overrides contain ONLY the global one-second debounce
  // followed by Base.OnUIEventOK. A row click must not debounce its NEW dialog.
  // Keep the stock close callback / reward / request flow, guarded per popup.
  __android_log_print(ANDROID_LOG_INFO, "GGFM", "popup: confirm accepted popup=%p", popup);
  reinterpret_cast<ManagedTransition>(popup_base_confirm_address)(popup, nullptr);
}

void PopupEndScaleHook(void* animation, const void* method) {
  // First let the client clear its animation-busy flag and settle panel alpha.
  // Allowing input from Open itself would leave Close/ClosePopup unable to run.
  original_popup_end_scale(animation, method);
  auto* bytes = static_cast<std::uint8_t*>(animation);
  auto** callback = reinterpret_cast<void**>(bytes + RuntimeField("popup.openCallback"));
  __android_log_print(ANDROID_LOG_INFO, "GGFM", "popup: scale complete animator=%p callback=%d closing=%d",
                      animation, *callback != nullptr, bytes[RuntimeField("popup.closing")] != 0);
  const PopupCompletionApi api{popup_retain, popup_target, popup_release, popup_clear,
    +[](void* action) { return InvokeDelegate(action, nullptr, 0); }};
  if (!CompletePopupOnce(animation, callback, bytes[RuntimeField("popup.closing")] != 0, api)) {
    __android_log_print(ANDROID_LOG_ERROR, "GGFM", "popup: animation completion callback failed");
  }
}

bool PopupWaitHook(void* coroutine, const void* method) {
  auto* state = reinterpret_cast<std::int32_t*>(
      static_cast<std::uint8_t*>(coroutine) + RuntimeField("popup.waitState"));
  auto* owner = *reinterpret_cast<void**>(
      static_cast<std::uint8_t*>(coroutine) + RuntimeField("popup.waitOwner"));
  __android_log_print(ANDROID_LOG_INFO, "GGFM", "popup: wait animator=%p state=%d", owner, *state);
  if (FinishPopupDelayedCallback(*state)) return false;
  return original_popup_wait(coroutine, method);
}

void DoStorePurchaseHook(void* manager, void* purchase_data, const void*) {
  using DoServerPurchase = void (*)(void*, void*, const void*);
  reinterpret_cast<DoServerPurchase>(do_server_purchase_address)(
      manager, purchase_data, nullptr);
}

void RetryPendingPlatformOrdersHook(void*, void* handler, const void*) {
  // Complete the SDK query, leaving the game's own JSON parser, waiting-layer
  // cleanup and entry-state continuation intact. Local SQLite purchases are
  // separate atomic transactions and must not be replayed as platform orders.
  bool delivered = false;
  if (handler != nullptr) {
    auto* field = class_get_field(object_get_class(handler), "Success");
    void* listener = nullptr;
    if (field != nullptr) field_get_value(handler, field, &listener);
    auto* payload = Managed(kEmptyPendingPlatformOrders);
    void* arguments[] = {payload};
    if (payload != nullptr) delivered = InvokeDelegate(listener, arguments, 1);
  }
  __android_log_print(delivered ? ANDROID_LOG_INFO : ANDROID_LOG_ERROR, "GGFM",
                      "sdk: pending platform orders=0; continuation delivered=%d",
                      delivered);
}

void FirebaseManagerInitializeHook(void* manager, const void*) {
  // The original async initializer enters the retired Firebase Messaging
  // native SDK. Its Java peer is intentionally disabled in the memorial
  // package, so allowing that call hands Firebase a null Android object and
  // aborts the process. These services do not carry gameplay state.
  // The verified initialized flag is a byte at offset 0x24 in the pinned
  // 8.0.0 IL2CPP build. Start() waits on this bit before allowing
  // the opening scene to advance, so a plain no-op would leave a permanent
  // black screen. DependencyStatus defaults to Available (zero); only the
  // completion bit needs to be committed here.
  if (manager != nullptr) {
    *reinterpret_cast<std::uint8_t*>(
        reinterpret_cast<std::uintptr_t>(manager) + RuntimeField("sdk.firebase.initialized")) = 1;
  }
  __android_log_print(ANDROID_LOG_INFO, "GGFM",
                      "runtime: retired Firebase manager satisfied locally");
}

void FirebaseAnalyticsLogEventHook() {
  // Firebase Analytics is intentionally absent from the memorial build.  The
  // generated C# wrapper throws when LogEvent reaches the uninitialised native
  // SDK, and many UI callbacks record an event before performing their actual
  // action.  Intercept every public LogEvent overload at the managed IL2CPP
  // boundary so telemetry remains a deterministic no-op without aborting the
  // rest of the button callback.  A no-argument replacement is ABI-safe here:
  // all overloads return void and the unused AArch64 argument registers are
  // caller-owned.
}

void GoogleMobileAdsManagerInitializeHook(void* manager, const void*) {
  // MainManagerSGT.WaitingInitialize waits on
  // GoogleMobileAdsManagerSGT.get_Initialized, which is exactly the byte at
  // +0x69 in the pinned 8.0.0 build. The stock initializer cannot complete
  // after the retired Google Mobile Ads components are disabled, so satisfy
  // the client-side lifecycle without starting the remote SDK.
  if (manager != nullptr) {
    *reinterpret_cast<std::uint8_t*>(
        reinterpret_cast<std::uintptr_t>(manager) + RuntimeField("sdk.googleAds.initialized")) = 1;
  }
  __android_log_print(ANDROID_LOG_INFO, "GGFM",
                      "runtime: retired Google Mobile Ads manager satisfied locally");
}

void AppsFlyerManagerInitializeHook(void* manager, const void*) {
  // AppsFlyer is not a gameplay dependency. Preserve the manager's local
  // completion bit while keeping the retired attribution SDK offline.
  if (manager != nullptr) {
    *reinterpret_cast<std::uint8_t*>(
        reinterpret_cast<std::uintptr_t>(manager) + RuntimeField("sdk.appsflyer.initialized")) = 1;
  }
  __android_log_print(ANDROID_LOG_INFO, "GGFM",
                      "runtime: retired AppsFlyer manager satisfied locally");
}

Il2CppString* LoadNoticeDontShowDayHook(void*, const void*) {
  // The stock client suppresses the startup notice after persisting the local
  // calendar day. The memorial notice is intentionally a once-per-process
  // disclosure, so each cold start must observe an empty suppression value.
  return Managed("");
}

using GuestLinkStep = void (*)(void*, void*, const void*);
GuestLinkStep original_guest_link_step = nullptr;

void SkipGuestLinkPrompt(void* step, void* entry, const void* method) {
  // Entry state 16 only recommends linking Google Play Games (string 2006).
  // Its normal skip path and OK delegate both advance this same queue. Leave
  // PP guest identity and all common popups, including offline rewards, intact.
  void* machine = nullptr;
  if (!InvokeRequest(entry, "GetStateMachine", nullptr, &machine) || !machine ||
      !class_get_method(object_get_class(machine), "뀎뀂뀆뀐뀅뀏뀎뀊뀃뀊뀅", 0)) {
    original_guest_link_step(step, entry, method);
    return;
  }
  // Never fall back after dispatch: the queue may already have advanced.
  const bool advanced = InvokeRequest(machine, "뀎뀂뀆뀐뀅뀏뀎뀊뀃뀊뀅", nullptr);
  __android_log_print(advanced ? ANDROID_LOG_INFO : ANDROID_LOG_ERROR, "GGFM",
                      "entry: guest link prompt skipped, advanced=%d", advanced);
}

std::int16_t MaintenanceCode(const void* maintenance) {
  if (maintenance == nullptr) return 0;
  return *reinterpret_cast<const std::int16_t*>(
      reinterpret_cast<std::uintptr_t>(maintenance) + RuntimeField("notice.maintenance.code"));
}

bool ContinueAfterMemorialNoticeObject(void* instance, void* request,
                                       void* maintenance,
                                       const void* method) {
  const auto code = MaintenanceCode(maintenance);
  const bool handled = original_maintenance_handler_object != nullptr
                           ? original_maintenance_handler_object(
                                 instance, request, maintenance, method)
                           : false;
  if (code == 1) {
    __android_log_print(ANDROID_LOG_INFO, "GGFM",
                        "runtime: memorial notice RPC continues after popup");
    return false;
  }
  return handled;
}

bool ContinueAfterMemorialNoticeShared(void* instance, void* request,
                                       void* maintenance,
                                       const void* method) {
  const auto code = MaintenanceCode(maintenance);
  const bool handled = original_maintenance_handler_shared != nullptr
                           ? original_maintenance_handler_shared(
                                 instance, request, maintenance, method)
                           : false;
  if (code == 1) {
    __android_log_print(
        ANDROID_LOG_INFO, "GGFM",
        "runtime: shared memorial notice RPC continues after popup");
    return false;
  }
  return handled;
}

void OpenMemorialNoticeWithoutShutdown(void* instance, void** maintenance,
                                       void* on_ok, void* on_cancel,
                                       const void* method) {
  void* value = maintenance == nullptr ? nullptr : *maintenance;
  if (MaintenanceCode(value) == 1) {
    if (memorial_notice_seen_this_process.exchange(true,
                                                   std::memory_order_acq_rel)) {
      __android_log_print(ANDROID_LOG_INFO, "GGFM",
                          "runtime: duplicate memorial notice suppressed");
      return;
    }
    on_ok = nullptr;
    on_cancel = nullptr;
    __android_log_print(ANDROID_LOG_INFO, "GGFM",
                        "runtime: memorial notice shutdown callbacks suppressed");
  }
  if (original_maintenance_popup != nullptr) {
    original_maintenance_popup(instance, maintenance, on_ok, on_cancel, method);
  }
}

void RefreshMemorialNoticeIfNeeded(void* instance) {
  if (memorial_notice_seen_this_process.load(std::memory_order_relaxed) ||
      memorial_notice_refresh_requested.exchange(true,
                                                  std::memory_order_relaxed)) {
    return;
  }
  __android_log_print(ANDROID_LOG_INFO, "GGFM",
                      "runtime: refreshing cached memorial notice");
  reinterpret_cast<ManagedTransition>(request_update_time_address)(instance,
                                                                   nullptr);
}

void GoToInGameWithMemorialNotice(void* instance, const void* method) {
  RefreshMemorialNoticeIfNeeded(instance);
  if (original_go_to_ingame != nullptr) original_go_to_ingame(instance, method);
}

void GoToEventIntroWithMemorialNotice(void* instance, const void* method) {
  RefreshMemorialNoticeIfNeeded(instance);
  if (original_go_to_event_intro != nullptr) {
    original_go_to_event_intro(instance, method);
  }
}

void (*original_quit)(const void*) = nullptr;
void ConfirmExit(const void* method) {
  // The back dialog uses a managed delegate. Direct callers (download,
  // maintenance, account screens) pass null and retain their own exit path.
  __android_log_print(ANDROID_LOG_INFO, "GGFM", "diag quit delegate=%d", method != nullptr);
  if (!method) { original_quit(method); return; }
  auto before = AdminRequest("GET", "/memorial/v1/balances");
  ExitToLauncher(before.body, before.ok() && QueuePanelSave());
}

using SetSceneStep = void (*)(std::int32_t, Il2CppString*, const void*);
SetSceneStep original_scene_step = nullptr;

void RecordSceneStep(std::int32_t step, Il2CppString* detail, const void* method) {
  original_scene_step(step, detail, method);
  __android_log_print(ANDROID_LOG_INFO, "GGFM", "diag unity scene-step=%d", step);
}

// Preserve the game's per-event eligibility, local clock and localized message selection.
// DateTime is a single 64-bit value on both supported ABIs. Top two bits are Kind.
void RegisterLily(void*, std::int32_t id, std::uint64_t now, std::uint64_t when,
                  Il2CppString* json, bool, const void*) {
  constexpr std::uint64_t ticks = 0x3fffffffffffffffULL;
  if (!json || json->length <= 0 || json->length > 16384 || (when & ticks) <= (now & ticks)) return;
  ScheduleLilyMessage(id, static_cast<std::int64_t>(((when & ticks) - (now & ticks)) / 10000),
                      {json->chars, static_cast<std::size_t>(json->length)});
}
void CancelLily(void*, std::int32_t id, const void*) { ScheduleLilyMessage(id, 0, {}); }
void CancelAllLily(void*, const void*) { ScheduleLilyMessage(0, 0, {}); }

HookBinding Resolve(const std::string_view name) {
  if (name == "lily.RegisterLocalPush") return {reinterpret_cast<void*>(RegisterLily), nullptr};
  if (name == "lily.CancelLocalPush") return {reinterpret_cast<void*>(CancelLily), nullptr};
  if (name == "lily.CancelAll") return {reinterpret_cast<void*>(CancelAllLily), nullptr};
  if (name == "ui.exit.confirm")
    return {reinterpret_cast<void*>(ConfirmExit), reinterpret_cast<void**>(&original_quit)};
  if (name == "ui.sceneStep")
    return {reinterpret_cast<void*>(RecordSceneStep), reinterpret_cast<void**>(&original_scene_step)};
  if (name == "ui.label.processText")
    return {reinterpret_cast<void*>(ProcessLabelText), reinterpret_cast<void**>(&original_process_label)};
  if (name == "ui.label.wrapText")
    return {reinterpret_cast<void*>(WrapLabelText), reinterpret_cast<void**>(&original_wrap_label)};
  if (name == "ui.largeNumber.format")
    return {reinterpret_cast<void*>(FormatLargeInteger), reinterpret_cast<void**>(&original_format_big_integer)};
  if (name == "offline.calculate")
    return {reinterpret_cast<void*>(OfflineCalculate), reinterpret_cast<void**>(&original_offline_calculate)};
  if (name == "offline.elapsed")
    return {reinterpret_cast<void*>(OfflineElapsed), reinterpret_cast<void**>(&original_offline_elapsed)};
  if (name == "offline.reward")
    return {reinterpret_cast<void*>(OfflineReward), reinterpret_cast<void**>(&original_offline_reward)};
  if (name.starts_with("gameplay.")) return ResolveGameplayCompatibilityHook(name);
  if (name.starts_with("server.") && name != "server.cdn")
    return {reinterpret_cast<void*>(ReturnGameUrl),
            reinterpret_cast<void**>(&unused_url_original)};
  if (name == "asset.validate") return {reinterpret_cast<void*>(ValidateAsset), nullptr};
  if (name == "server.cdn")
    return {reinterpret_cast<void*>(ReturnCdnUrl),
            reinterpret_cast<void**>(&unused_url_original)};
  if (name == "request.send")
    return {reinterpret_cast<void*>(SendLocal),
            reinterpret_cast<void**>(&original_send)};
  if (name == "compat.applicationVersion")
    return {reinterpret_cast<void*>(ReturnCompatibleApplicationVersion), nullptr};
  if (name == "ads.requestAndShow")
    return {reinterpret_cast<void*>(RewardedAdHook), nullptr};
  if (name == "ads.stockComplete")
    return {reinterpret_cast<void*>(PremiumAdComplete), reinterpret_cast<void**>(&stock_ad_complete)};
  if (name == "ui.shop.open")
    return {reinterpret_cast<void*>(OpenShopWithQuest), reinterpret_cast<void**>(&stock_open_shop)};
  if (name == "ui.shop.bind")
    return {reinterpret_cast<void*>(BindShopWithQuest<0>), reinterpret_cast<void**>(&stock_bind_shop<0>)};
  if (name == "ui.shop.bind2")
    return {reinterpret_cast<void*>(BindShopWithQuest<1>), reinterpret_cast<void**>(&stock_bind_shop<1>)};
  if (name == "ui.shop.bindChoco")
    return {reinterpret_cast<void*>(BindShopWithQuest<2>), reinterpret_cast<void**>(&stock_bind_shop<2>)};
  if (name == "ads.shopReceipt")
    return {reinterpret_cast<void*>(RewardedShopReceipt), reinterpret_cast<void**>(&stock_shop_receipt)};
  if (name == "ads.questShow") return ResolveGameplayCompatibilityHook(name);
  if (name == "ads.noReady")
    return {reinterpret_cast<void*>(NoReadyAdHook), nullptr};
  if (name == "ads.requestAndLoad")
    return {reinterpret_cast<void*>(RequestAndLoadRewardedAdHook), nullptr};
  if (name == "billing.doStorePurchase")
    return {reinterpret_cast<void*>(DoStorePurchaseHook), nullptr};
  if (name == "ui.popupEndScale")
    return {reinterpret_cast<void*>(PopupEndScaleHook),
            reinterpret_cast<void**>(&original_popup_end_scale)};
  if (name == "ui.popupWaitOpen")
    return {reinterpret_cast<void*>(PopupWaitHook),
            reinterpret_cast<void**>(&original_popup_wait)};
  if (name == "ui.shop.confirm" || name == "ui.shopDetail.confirm" ||
      name == "ui.infoFanCostume.confirm" || name == "ui.unlockFanCostume.confirm")
    return {reinterpret_cast<void*>(PopupConfirmHook), nullptr};
  if (name == "billing.pendingPlatformOrders")
    return {reinterpret_cast<void*>(RetryPendingPlatformOrdersHook), nullptr};
  if (name == "firebase.managerInitialize")
    return {reinterpret_cast<void*>(FirebaseManagerInitializeHook), nullptr};
  if (name.starts_with("firebase.analytics.logEvent."))
    return {reinterpret_cast<void*>(FirebaseAnalyticsLogEventHook), nullptr};
  if (name == "firebase.analytics.setUserId" || name == "firebase.crashlytics.setUserId")
    return {reinterpret_cast<void*>(RetiredFirebaseUserIdHook), nullptr};
  if (name == "firebase.analytics.setUserProperty")
    return {reinterpret_cast<void*>(RetiredFirebasePropertyHook), nullptr};
  if (name == "ads.managerInitialize")
    return {reinterpret_cast<void*>(GoogleMobileAdsManagerInitializeHook), nullptr};
  if (name == "appsflyer.managerInitialize")
    return {reinterpret_cast<void*>(AppsFlyerManagerInitializeHook), nullptr};
  if (name == "pmang.membershipLogin")
    return {reinterpret_cast<void*>(PmangMembershipLoginHook), nullptr};
  if (name == "notice.guestLinkStep")
    return {reinterpret_cast<void*>(SkipGuestLinkPrompt),
            reinterpret_cast<void**>(&original_guest_link_step)};
  if (name == "notice.loadDontShowDay")
    return {reinterpret_cast<void*>(LoadNoticeDontShowDayHook), nullptr};
  if (name == "notice.maintenanceHandlerObject")
    return {reinterpret_cast<void*>(ContinueAfterMemorialNoticeObject),
            reinterpret_cast<void**>(&original_maintenance_handler_object)};
  if (name == "notice.maintenanceHandlerShared")
    return {reinterpret_cast<void*>(ContinueAfterMemorialNoticeShared),
            reinterpret_cast<void**>(&original_maintenance_handler_shared)};
  if (name == "notice.maintenancePopup")
    return {reinterpret_cast<void*>(OpenMemorialNoticeWithoutShutdown),
            reinterpret_cast<void**>(&original_maintenance_popup)};
  if (name == "notice.goToInGame")
    return {reinterpret_cast<void*>(GoToInGameWithMemorialNotice),
            reinterpret_cast<void**>(&original_go_to_ingame)};
  if (name == "notice.goToEventIntro")
    return {reinterpret_cast<void*>(GoToEventIntroWithMemorialNotice),
            reinterpret_cast<void**>(&original_go_to_event_intro)};
  if (name.starts_with("ui.setting.") || name.starts_with("ui.mailbox."))
    return ResolveMemorialUiHook(name);
  if (name.starts_with("ui.playlist.")) return ResolvePlaylistHook(name);
  if (name == "prefs.setInt") return {reinterpret_cast<void*>(SetIntHook), reinterpret_cast<void**>(&original_set_int)};
  if (name == "prefs.getInt") return {reinterpret_cast<void*>(GetIntHook), reinterpret_cast<void**>(&original_get_int)};
  if (name == "prefs.setFloat") return {reinterpret_cast<void*>(SetFloatHook), reinterpret_cast<void**>(&original_set_float)};
  if (name == "prefs.getFloat") return {reinterpret_cast<void*>(GetFloatHook), reinterpret_cast<void**>(&original_get_float)};
  if (name == "prefs.setString") return {reinterpret_cast<void*>(SetStringHook), reinterpret_cast<void**>(&original_set_string)};
  if (name == "prefs.getString") return {reinterpret_cast<void*>(GetStringHook), reinterpret_cast<void**>(&original_get_string)};
  if (name == "prefs.hasKey") return {reinterpret_cast<void*>(HasKeyHook), reinterpret_cast<void**>(&original_has_key)};
  if (name == "prefs.deleteKey") return {reinterpret_cast<void*>(DeleteKeyHook), reinterpret_cast<void**>(&original_delete_key)};
  if (name == "prefs.deleteAll") return {reinterpret_cast<void*>(DeleteAllHook), nullptr};
  return {nullptr, nullptr};
}


const FingerprintTarget* Dependency(const std::string_view name) {
  for (const auto& dependency : kGeneratedDependencies) {
    if (dependency.name == name) return &dependency;
  }
  return nullptr;
}
}  // namespace

bool InstallRuntimeHooks(HookBackend& backend, const std::uintptr_t il2cpp_base,
                         void* il2cpp_handle,
                         const bool firebase_only_diagnostic) {
  void* symbol_scope = il2cpp_handle == nullptr ? RTLD_DEFAULT : il2cpp_handle;
  if (!firebase_only_diagnostic && !InitializeMemorialUiApi(il2cpp_handle, il2cpp_base)) return false;
  string_new = reinterpret_cast<StringNew>(dlsym(symbol_scope, "il2cpp_string_new"));
  string_new_utf16 = reinterpret_cast<StringNewUtf16>(
      dlsym(symbol_scope, "il2cpp_string_new_utf16"));
  object_get_class = reinterpret_cast<ObjectGetClass>(
      dlsym(symbol_scope, "il2cpp_object_get_class"));
  class_get_method = reinterpret_cast<ClassGetMethod>(
      dlsym(symbol_scope, "il2cpp_class_get_method_from_name"));
  class_get_field = reinterpret_cast<ClassGetField>(
      dlsym(symbol_scope, "il2cpp_class_get_field_from_name"));
  field_set_value = reinterpret_cast<FieldSetValue>(
      dlsym(symbol_scope, "il2cpp_field_set_value"));
  field_get_value = reinterpret_cast<FieldGetValue>(
      dlsym(symbol_scope, "il2cpp_field_get_value"));
  object_unbox = reinterpret_cast<ObjectUnbox>(dlsym(symbol_scope, "il2cpp_object_unbox"));
  runtime_invoke = reinterpret_cast<RuntimeInvoke>(
      dlsym(symbol_scope, "il2cpp_runtime_invoke"));
  popup_retain = reinterpret_cast<WeakHandleNew>(dlsym(symbol_scope, "il2cpp_gchandle_new"));
  popup_target = reinterpret_cast<HandleTarget>(dlsym(symbol_scope, "il2cpp_gchandle_get_target"));
  popup_release = reinterpret_cast<HandleFree>(dlsym(symbol_scope, "il2cpp_gchandle_free"));
  popup_clear = reinterpret_cast<WriteBarrier>(dlsym(symbol_scope, "il2cpp_gc_wbarrier_set_field"));
  if (!popup_retain || !popup_target || !popup_release || !popup_clear) {
    __android_log_print(ANDROID_LOG_ERROR, "GGFM", "popup: required GC APIs unavailable");
    return false;
  }
  const auto* get_url = Dependency("request.getUrl");
  const auto* do_server_purchase = Dependency("billing.doServerPurchase");
  const auto* request_update_time = Dependency("notice.requestUpdateTime");
  const auto* popup_base_confirm = Dependency("ui.popupBase.confirm");
  if (string_new == nullptr || string_new_utf16 == nullptr ||
      object_get_class == nullptr || class_get_method == nullptr ||
      runtime_invoke == nullptr || class_get_field == nullptr || field_set_value == nullptr ||
      field_get_value == nullptr || object_unbox == nullptr) {
    __android_log_print(ANDROID_LOG_ERROR, "GGFM",
                        "runtime: required exported IL2CPP API is unavailable");
    return false;
  }
  if (!firebase_only_diagnostic &&
      (get_url == nullptr ||
       do_server_purchase == nullptr || request_update_time == nullptr || popup_base_confirm == nullptr)) {
    __android_log_print(ANDROID_LOG_ERROR, "GGFM",
                        "runtime: required dependency target is absent");
    return false;
  }
  if (!firebase_only_diagnostic &&
      !ValidateFingerprints(il2cpp_base, kGeneratedDependencies)) {
    __android_log_print(ANDROID_LOG_ERROR, "GGFM",
                        "runtime: dependency fingerprint mismatch");
    return false;
  }
  if (firebase_only_diagnostic) {
    bool installed = true;
    std::size_t installed_count = 0;
    for (const auto& target : kGeneratedHookTargets) {
      if (target.name != "firebase.managerInitialize" &&
          target.name != "ads.managerInitialize" &&
          target.name != "appsflyer.managerInitialize" &&
          target.name != "compat.applicationVersion")
        continue;
      installed = InstallHooks(backend, il2cpp_base,
                               std::span<const HookTarget>(&target, 1), Resolve) &&
                  installed;
      ++installed_count;
    }
    if (installed_count != 4) {
      __android_log_print(ANDROID_LOG_ERROR, "GGFM",
                          "runtime: startup SDK diagnostic targets are incomplete");
      return false;
    }
    __android_log_print(ANDROID_LOG_WARN, "GGFM",
                        "runtime: retired startup SDK Hook profile active");
    return installed;
  }
  const auto* manager = Dependency("asset.manager");
  const auto* url = Dependency("asset.url");
  const auto* size = Dependency("asset.size");
  if (!manager || !url || !size) return false;
  asset_manager = reinterpret_cast<AssetManagerGetter>(il2cpp_base + manager->rva);
  asset_url = reinterpret_cast<AssetUrlGetter>(il2cpp_base + url->rva);
  asset_size = reinterpret_cast<AssetSizeGetter>(il2cpp_base + size->rva);
  const auto* ad_global = Dependency("ads.globalManager");
  read_static = reinterpret_cast<StaticFieldGet>(dlsym(symbol_scope, "il2cpp_field_static_get_value"));
  if (!ad_global || !read_static) return false;
  ad_global_manager = reinterpret_cast<ManagerGetter>(il2cpp_base + ad_global->rva);
  get_url_address = il2cpp_base + get_url->rva;
  do_server_purchase_address = il2cpp_base + do_server_purchase->rva;
  request_update_time_address = il2cpp_base + request_update_time->rva;
  popup_base_confirm_address = il2cpp_base + popup_base_confirm->rva;
  if (!InitializeGameplayCompatibility(il2cpp_base)) return false;
  if (!InitializePlaylist(il2cpp_handle, il2cpp_base)) return false;
  return InstallHooks(backend, il2cpp_base, kGeneratedHookTargets, Resolve);
}

}  // namespace ggfm
