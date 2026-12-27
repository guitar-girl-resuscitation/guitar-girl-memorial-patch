#include "ggfm/memorial_ui.hpp"

#include "ggfm/admin_bridge.hpp"
#include "ggfm/client_save.hpp"
#include "ggfm/menu_selection.hpp"
#include "ggfm/il2cpp_gc_handle.hpp"

#include <dlfcn.h>
#include <android/log.h>

#include <algorithm>
#include <array>
#include <atomic>
#include <charconv>
#include <cinttypes>
#include <cstdint>
#include <cstdio>
#include <optional>
#include <string>
#include <string_view>
#include <vector>

namespace ggfm {
namespace {
struct Il2CppString {
  void* klass;
  void* monitor;
  std::int32_t length;
  char16_t chars[1];
};

struct LocaleText {
  std::string_view locale;
  std::string_view menu;
  std::string_view legacy;
  std::string_view currency;
  std::string_view pass;
  std::string_view saves;
  std::string_view close;
  std::string_view more;
  std::string_view back;
  std::string_view previous;
  std::string_view next;
  std::string_view send;
  std::string_view outfit;
  std::string_view guitar;
  std::string_view music;
  std::string_view ch1;
  std::string_view ch2;
  std::string_view about;
  std::string_view sent;
  std::string_view owned;
  std::string_view error;
  std::string_view restart;
  std::string_view create;
  std::string_view remove;
  std::string_view switch_save;
  std::string_view active;
  std::string_view pending;
  std::string_view about_description;
  std::string_view assist;
  std::string_view spend_candy;
  std::string_view spend_chocolate;
  std::string_view insufficient;
};

#include "ggfm/generated_localization.inc"
#include "ggfm/generated_hook_targets.inc"

using StringNew = Il2CppString* (*)(const char*);
using DomainGet = void* (*)();
using DomainAssemblies = const void** (*)(void*, std::size_t*);
using AssemblyImage = void* (*)(const void*);
using ClassFromName = void* (*)(void*, const char*, const char*);
using ClassGetMethod = const void* (*)(void*, const char*, int);
using ClassGetType = const void* (*)(void*);
using TypeGetObject = void* (*)(const void*);
using RuntimeInvoke = void* (*)(const void*, void*, void**, void**);
using VoidInstance = void (*)(void*, const void*);
using ObjectUnbox = void* (*)(void*);
using ClassGetField = void* (*)(void*, const char*);
using FieldSetValue = void (*)(void*, void*, void*);

StringNew string_new = nullptr;
DomainGet domain_get = nullptr;
DomainAssemblies domain_assemblies = nullptr;
AssemblyImage assembly_image = nullptr;
ClassFromName class_from_name = nullptr;
ClassGetMethod class_get_method = nullptr;
const void* (*next_method)(void*, void**) = nullptr;
const char* (*method_name)(const void*) = nullptr;
std::uint32_t (*param_count)(const void*) = nullptr;
const void* (*method_param)(const void*, std::uint32_t) = nullptr;
int (*type_kind)(const void*) = nullptr;
ClassGetType class_get_type = nullptr;
TypeGetObject type_get_object = nullptr;
RuntimeInvoke runtime_invoke = nullptr;
WeakHandleNew weak_handle_new = nullptr;
HandleTarget handle_target = nullptr;
HandleFree handle_free = nullptr;
ObjectUnbox object_unbox = nullptr;
ClassGetField class_get_field = nullptr;
FieldSetValue field_set_value = nullptr;
Il2CppGcHandle mailbox_handle = 0;
bool pending_mail_refresh = false;
VoidInstance request_post_time = nullptr;
void* label_type = nullptr;
void* game_object_class = nullptr;
void* main_manager_class = nullptr;
void* setting_class = nullptr;
void* application_class = nullptr;

VoidInstance original_show = nullptr;
VoidInstance original_refresh = nullptr;
VoidInstance original_enable = nullptr;
VoidInstance original_disable = nullptr;
VoidInstance original_mailbox_start = nullptr;
VoidInstance original_auth_visibility = nullptr;
VoidInstance original_login = nullptr;
VoidInstance original_logout = nullptr;
VoidInstance original_restore = nullptr;
VoidInstance original_help = nullptr;
VoidInstance original_privacy = nullptr;

void* settings_manager = nullptr;
MenuSelectionQueue panel_queue;
std::atomic<bool> presence_requested{false};
std::atomic<int> audio_request{0};
void* (*audio_parent)(void*) = nullptr;
void (*audio_static)(void*, void*) = nullptr;
int (*audio_field_flags)(void*) = nullptr;
std::atomic<std::uint64_t> presence_snapshot{0};
void* (*presence_class)(void*) = nullptr;
void (*presence_field)(void*, void*, void*) = nullptr;
// Matched by MemorialPanel. Only these actions need Unity side effects.
enum PanelAction : unsigned { Mail, Remove, SpendCandy, SpendChocolate, Manage, Save, MasterPack };

std::uintptr_t FieldOffset(const std::string_view name) {
  const auto found = std::find_if(
      kGeneratedFieldOffsets.begin(), kGeneratedFieldOffsets.end(),
      [name](const auto& field) { return field.name == name; });
  return found == kGeneratedFieldOffsets.end() ? 0 : found->offset;
}

const std::array<std::size_t, 4>& AuthObjects() {
  static const std::array<std::size_t, 4> offsets = {
      FieldOffset("setting.row.auth.online"),
      FieldOffset("setting.row.auth.logoutOnline"),
      FieldOffset("setting.row.auth.offline"),
      FieldOffset("setting.row.auth.logoutOffline")};
  return offsets;
}
const std::array<std::size_t, 2>& RestoreObjects() {
  static const std::array<std::size_t, 2> offsets = {
      FieldOffset("setting.row.restore.online"),
      FieldOffset("setting.row.restore.offline")};
  return offsets;
}

template <typename T>
T Symbol(void* scope, const char* name) {
  return reinterpret_cast<T>(dlsym(scope, name));
}

bool ApiReady() {
  return string_new != nullptr && domain_get != nullptr && domain_assemblies != nullptr &&
         assembly_image != nullptr && class_from_name != nullptr &&
         class_get_method != nullptr && class_get_type != nullptr &&
         type_get_object != nullptr && runtime_invoke != nullptr &&
         weak_handle_new != nullptr && handle_target != nullptr && handle_free != nullptr &&
         request_post_time != nullptr && object_unbox != nullptr &&
         class_get_field != nullptr && field_set_value != nullptr;
}

void* FindClass(const char* namespc, const char* name) {
  auto* domain = domain_get();
  std::size_t count = 0;
  const void** assemblies = domain_assemblies(domain, &count);
  for (std::size_t index = 0; index < count; ++index) {
    auto* image = assembly_image(assemblies[index]);
    if (auto* klass = class_from_name(image, namespc, name); klass != nullptr) return klass;
  }
  return nullptr;
}

bool ResolveTypes() {
  if (!ApiReady()) return false;
  if (label_type != nullptr) return true;
  auto* label_class = FindClass("", "UILabel");
  game_object_class = FindClass("UnityEngine", "GameObject");
  application_class = FindClass("UnityEngine", "Application");
  main_manager_class = FindClass("", "GgUIInGameMainManagerSGT");
  setting_class = FindClass("", "GgUIInGameSettingManager");
  if (label_class == nullptr || game_object_class == nullptr || application_class == nullptr ||
      main_manager_class == nullptr || setting_class == nullptr) {
    __android_log_print(ANDROID_LOG_ERROR, "GGFM",
                        "ui: missing managed types label=%p gameObject=%p application=%p main=%p settings=%p",
                        label_class, game_object_class, application_class,
                        main_manager_class, setting_class);
    return false;
  }
  label_type = type_get_object(class_get_type(label_class));
  __android_log_print(ANDROID_LOG_INFO, "GGFM", "ui: managed types ready=%d",
                      label_type != nullptr);
  return label_type != nullptr;
}

void* Invoke(const void* method, void* instance, void** arguments) {
  if (method == nullptr) {
    __android_log_print(ANDROID_LOG_ERROR, "GGFM", "ui: managed method was not resolved");
    return nullptr;
  }
  void* exception = nullptr;
  void* result = runtime_invoke(method, instance, arguments, &exception);
  if (exception != nullptr)
    __android_log_print(ANDROID_LOG_ERROR, "GGFM", "ui: managed invocation failed method=%p exception=%p", method, exception);
  return exception == nullptr ? result : nullptr;
}

Il2CppString* Managed(const std::string_view value) {
  return string_new == nullptr ? nullptr : string_new(std::string(value).c_str());
}

void SetObjectLabel(void* game_object, const std::string_view value) {
  if (game_object == nullptr || !ResolveTypes()) return;
  const auto* get_label = class_get_method(
      game_object_class, "GetComponentInChildren", 2);
  bool include_inactive = true;
  void* get_arguments[] = {label_type, &include_inactive};
  auto* label = Invoke(get_label, game_object, get_arguments);
  if (label == nullptr) {
    __android_log_print(ANDROID_LOG_WARN, "GGFM", "ui: row has no UILabel object=%p getter=%p",
                        game_object, get_label);
    return;
  }
  // Only these replacement labels belong to us. blueasa's global Refresh()
  // visits disabled localizers too, so disabling the component alone does not
  // prevent its delayed Start/Refresh from restoring the original Login text.
  // Its enum value 0 explicitly skips translation (verified in 8.0.0).
  for (const auto* namespc : {"blueasa", ""}) {
    auto* localize_class = FindClass(namespc, "UILocalize");
    if (!localize_class) continue;
    auto* localize_type = type_get_object(class_get_type(localize_class));
    void* arguments[] = {localize_type, &include_inactive};
    auto* localizer = Invoke(get_label, game_object, arguments);
    if (!localizer) continue;
    if (auto* field = class_get_field(localize_class, "m_eString")) {
      std::int32_t no_translation = 0;
      field_set_value(localizer, field, &no_translation);
    }
    auto* behaviour = FindClass("UnityEngine", "Behaviour");
    bool enabled = false;
    void* enabled_arguments[] = {&enabled};
    if (behaviour) Invoke(class_get_method(behaviour, "set_enabled", 1),
                          localizer, enabled_arguments);
  }
  auto* label_class = *reinterpret_cast<void**>(label);
  const auto* set_text = class_get_method(label_class, "set_text", 1);
  auto* text = Managed(value);
  void* set_arguments[] = {text};
  Invoke(set_text, label, set_arguments);
  __android_log_print(ANDROID_LOG_INFO, "GGFM", "ui: row label object=%p label=%p setter=%p text=%s",
                      game_object, label, set_text, std::string(value).c_str());
}

void* ObjectAt(void* manager, const std::size_t offset) {
  if (manager == nullptr || offset == 0) return nullptr;
  return *reinterpret_cast<void**>(
      reinterpret_cast<std::uintptr_t>(manager) + offset);
}

void SetObjectActive(void* game_object, const bool active) {
  if (game_object == nullptr || !ResolveTypes()) return;
  const auto* set_active = class_get_method(game_object_class, "SetActive", 1);
  void* arguments[] = {const_cast<bool*>(&active)};
  Invoke(set_active, game_object, arguments);
}

// Bounded diagnostic: an enabled button can still be hidden by a parent or
// covered by another platform's row. Inspect actual hierarchy, not just labels.
void TraceRow(void* object, const char* row) {
  if (object == nullptr || !ResolveTypes()) return;
  auto* transform_class = FindClass("UnityEngine", "Transform");
  auto* component_class = FindClass("UnityEngine", "Component");
  auto* object_class = FindClass("UnityEngine", "Object");
  if (!transform_class || !component_class || !object_class) return;
  const auto* get_transform = class_get_method(game_object_class, "get_transform", 0);
  const auto* get_object = class_get_method(component_class, "get_gameObject", 0);
  const auto* get_parent = class_get_method(transform_class, "get_parent", 0);
  const auto* get_position = class_get_method(transform_class, "get_localPosition", 0);
  const auto* get_name = class_get_method(object_class, "get_name", 0);
  const auto* get_active = class_get_method(game_object_class, "get_activeSelf", 0);
  for (int depth = 0; object != nullptr && depth < 5; ++depth) {
    auto* name = static_cast<Il2CppString*>(Invoke(get_name, object, nullptr));
    std::string printable;
    if (name) for (int i = 0; i < name->length && i < 80; ++i)
      printable.push_back(name->chars[i] < 128 ? static_cast<char>(name->chars[i]) : '?');
    auto* active = Invoke(get_active, object, nullptr);
    auto* transform = Invoke(get_transform, object, nullptr);
    auto* position = transform ? Invoke(get_position, transform, nullptr) : nullptr;
    const auto* xyz = position ? static_cast<float*>(object_unbox(position)) : nullptr;
    __android_log_print(ANDROID_LOG_INFO, "GGFM",
                        "ui: hierarchy row=%s depth=%d name=%s active=%d local=(%.1f,%.1f) object=%p",
                        row, depth, printable.c_str(), active && *static_cast<bool*>(object_unbox(active)),
                        xyz ? xyz[0] : 0.0f, xyz ? xyz[1] : 0.0f, object);
    auto* parent = transform ? Invoke(get_parent, transform, nullptr) : nullptr;
    object = parent ? Invoke(get_object, parent, nullptr) : nullptr;
  }
}

void PrepareMemorialRows(void* manager) {
  if (manager == nullptr) return;

  // Offline variants are non-interactive placeholders with a crossed-network
  // mask. Reuse the interactive variants with our local callbacks instead.
  SetObjectActive(ObjectAt(manager, FieldOffset("setting.row.auth.onlineParent")), true);
  SetObjectActive(ObjectAt(manager, FieldOffset("setting.row.auth.offlineParent")), false);
  SetObjectActive(ObjectAt(manager, FieldOffset("setting.row.auth.online")), true);
  SetObjectActive(ObjectAt(manager, FieldOffset("setting.row.auth.logoutOnline")), false);
  SetObjectActive(ObjectAt(manager, FieldOffset("setting.row.auth.offline")), false);
  SetObjectActive(ObjectAt(manager, FieldOffset("setting.row.auth.logoutOffline")), false);
  SetObjectActive(ObjectAt(manager, FieldOffset("setting.row.restore.online")), false);
  SetObjectActive(ObjectAt(manager, FieldOffset("setting.row.restore.offline")), false);

  // The stock Android login and iOS restore containers occupy the SAME slot.
  // Enabling both covers the memorial entry with Restore Purchases. Keep the
  // iOS container hidden. Menu pages use an independent Android panel and
  // never change the other Settings rows or relocate their transforms.
  if (!ResolveTypes()) return;
  auto* transform_class = FindClass("UnityEngine", "Transform");
  auto* component_class = FindClass("UnityEngine", "Component");
  if (!transform_class || !component_class) return;
  const auto* get_transform = class_get_method(game_object_class, "get_transform", 0);
  const auto* get_parent = class_get_method(transform_class, "get_parent", 0);
  const auto* get_object = class_get_method(component_class, "get_gameObject", 0);
  auto* restore = ObjectAt(manager, FieldOffset("setting.row.restore.online"));
  auto* restore_transform = restore ? Invoke(get_transform, restore, nullptr) : nullptr;
  auto* parent = restore_transform ? Invoke(get_parent, restore_transform, nullptr) : nullptr;
  if (!parent) return;
  auto* parent_object = Invoke(get_object, parent, nullptr);
  SetObjectActive(parent_object, false);
}

template <std::size_t Size>
void SetRow(void* manager, const std::array<std::size_t, Size>& offsets,
            const std::string_view value) {
  if (manager == nullptr) return;
  for (const auto offset : offsets) {
    SetObjectLabel(ObjectAt(manager, offset), value);
  }
}

const LocaleText& Text(void* manager) {
  struct Choice {
    std::size_t offset;
    std::string_view locale;
  };
  const std::array<Choice, 12> choices = {{
      {FieldOffset("setting.language.ko"), "ko"},
      {FieldOffset("setting.language.en"), "en"},
      {FieldOffset("setting.language.ja"), "ja"},
      {FieldOffset("setting.language.zh-Hans"), "zh-Hans"},
      {FieldOffset("setting.language.zh-Hant"), "zh-Hant"},
      {FieldOffset("setting.language.vi"), "vi"},
      {FieldOffset("setting.language.es"), "es"},
      {FieldOffset("setting.language.it"), "it"},
      {FieldOffset("setting.language.id"), "id"},
      {FieldOffset("setting.language.th"), "th"},
      {FieldOffset("setting.language.pt"), "pt"},
      {FieldOffset("setting.language.hi"), "hi"},
  }};
  std::string_view selected = "en";
  if (manager != nullptr) {
    for (const auto& choice : choices) {
      auto* toggle = *reinterpret_cast<void**>(
          reinterpret_cast<std::uintptr_t>(manager) + choice.offset);
      // UIToggle.value reads startsActive before Start(), mIsActive afterwards.
      // Reading mIsActive directly misidentifies the first-open language as KO.
      auto* value = toggle ? Invoke(class_get_method(
          *reinterpret_cast<void**>(toggle), "get_value", 0), toggle, nullptr) : nullptr;
      if (value != nullptr && *static_cast<bool*>(object_unbox(value))) {
        selected = choice.locale;
        break;
      }
    }
  }
  const auto found = std::find_if(kGeneratedLocales.begin(), kGeneratedLocales.end(),
                                  [selected](const auto& row) {
                                    return row.locale == selected;
                                  });
  return found == kGeneratedLocales.end() ? kGeneratedLocales[0] : *found;
}

void OpenPanel(void* manager) {
  ShowMemorialPage(Text(manager).locale, panel_queue.Publish());
}

struct BalanceRefresh {
  void* data;
  const void* download;
  void Apply() const {
    int partition = 2; // user_info, via the stock response handler
    void* args[] = {&partition, nullptr, nullptr};
    Invoke(download, data, args);
  }
};

BalanceRefresh ResolveBalanceRefresh(void* sgt) {
  void* klass = FindClass("", "DataManagerSGT");
  void* data = sgt ? Invoke(class_get_method(sgt, "get_Data", 0), nullptr, nullptr) : nullptr;
  const void* download = nullptr;
  if (klass && next_method && method_name && param_count && method_param && type_kind) {
    void* it = nullptr;
    while (const void* method = next_method(klass, &it)) {
      // DownloadSaveData has two three-argument overloads; only the enum
      // overload accepts a partition number (IL2CPP_TYPE_VALUETYPE = 0x11).
      if (std::string_view(method_name(method)) == "DownloadSaveData" && param_count(method) == 3
          && type_kind(method_param(method, 0)) == 0x11) { download = method; break; }
    }
  }
  return {data, download};
}

void RunPanelAction(const MenuSelectionQueue::Selection& command) {
  const auto action = command.index;
  auto run = [&](bool ready) { return ExecutePanelAction(command.generation, action, ready); };
  if (action == Mail) {
    if (run(true)) pending_mail_refresh = true;
    return;
  }
  if (action == Manage) { run(true); return; }
  if (action == MasterPack) {
    if (run(true)) NotifyCommittedMasterPack();
    return;
  }
  if (action == Save) { run(QueuePanelSave()); return; }
  void* sgt = FindClass("", "SGT");
  const auto refresh = ResolveBalanceRefresh(sgt);
  if (action == Remove) {
    if (run(refresh.data && refresh.download)) refresh.Apply();
    return;
  }
  if (action != SpendCandy && action != SpendChocolate) return;
  const bool spend_candy = action == SpendCandy;
  void* quest_class = FindClass("", "GgFollowerQuestManagerSGT");
  void* quest = sgt ? Invoke(class_get_method(sgt, "get_FollowerQuestManager", 0), nullptr, nullptr) : nullptr;
  // Stock SpendCandyCount takes a double; SpendChochoCount takes an int.
  // Both handlers filter by the active condition before raising its progress event.
  const auto* spent = quest_class ? class_get_method(quest_class, spend_candy ?
      "뀆뀌뀏뀆뀂뀆뀋뀎뀇뀇뀇" : "뀌뀌뀆뀆뀌뀊뀉뀋뀉뀐뀌", 1) : nullptr;
  if (!run(refresh.data && refresh.download && quest && spent)) return;
  double candy_spent = 50.0;
  int chocolate_spent = 50;
  void* event_args[] = {spend_candy ? static_cast<void*>(&candy_spent) : static_cast<void*>(&chocolate_spent)};
  Invoke(spent, quest, event_args);
  refresh.Apply();
}

void ShowHook(void* manager, const void* method) {
  __android_log_print(ANDROID_LOG_INFO, "GGFM", "ui: settings Show manager=%p api=%d", manager, ApiReady());
  original_show(manager, method);
  panel_queue.Publish();
  settings_manager = manager;
  PrepareMemorialRows(manager);
  SetRow(manager, AuthObjects(), Text(manager).menu);
  TraceRow(ObjectAt(manager, AuthObjects()[0]), "auth");
  TraceRow(ObjectAt(manager, RestoreObjects()[0]), "restore");
}

void EnableHook(void* manager, const void* method) {
  original_enable(manager, method);
  __android_log_print(ANDROID_LOG_INFO, "GGFM", "ui: settings enabled manager=%p", manager);
  PrepareMemorialRows(manager);
  SetRow(manager, AuthObjects(), Text(manager).menu);
}

void RefreshHook(void* manager, const void* method) {
  original_refresh(manager, method);
  // The final stock refresh also toggles the platform containers. Apply the
  // fixed entry AFTER all stock visibility/localization work, not only Show.
  PrepareMemorialRows(manager);
  SetRow(manager, AuthObjects(), Text(manager).menu);
}

void MailboxStartHook(void* manager, const void* method) {
  if (mailbox_handle != 0) {
    __android_log_print(ANDROID_LOG_INFO, "GGFM",
                        "ui: mailbox releasing previous weak handle=0x%" PRIxPTR,
                        mailbox_handle);
    handle_free(mailbox_handle);
    mailbox_handle = 0;
  }
  mailbox_handle = weak_handle_new(manager, false);
  __android_log_print(ANDROID_LOG_INFO, "GGFM",
                      "ui: mailbox Start manager=%p weak handle=0x%" PRIxPTR,
                      manager, mailbox_handle);
  original_mailbox_start(manager, method);
}

void DisableHook(void* manager, const void* method) {
  panel_queue.Publish();
  settings_manager = nullptr;
  original_disable(manager, method);
  DismissMemorialPage();
  // Match the tested loader: the mailbox caches its list, so an admin mail
  // must trigger the stock getPostTime chain when Settings closes. This runs
  // on Unity's thread. A weak handle avoids retaining a destroyed scene.
  if (!pending_mail_refresh || mailbox_handle == 0) return;
  void* mailbox = handle_target(mailbox_handle);
  auto* unity_object = FindClass("UnityEngine", "Object");
  if (mailbox == nullptr || unity_object == nullptr) return;
  const auto* alive = class_get_method(unity_object, "op_Implicit", 1);
  void* arguments[] = {mailbox};
  auto* boxed_alive = Invoke(alive, nullptr, arguments);
  if (boxed_alive == nullptr) return;
  const auto* is_alive = static_cast<bool*>(object_unbox(boxed_alive));
  if (is_alive == nullptr || !*is_alive) return;
  pending_mail_refresh = false;
  __android_log_print(ANDROID_LOG_INFO, "GGFM", "ui: refreshing stock mailbox after memorial delivery");
  request_post_time(mailbox, nullptr);
}

void AuthVisibilityHook(void* manager, const void* method) {
  original_auth_visibility(manager, method);
  // The stock refresh first hides all four Android login/logout objects and
  // then selects one from retired publisher state. Keep the memorial entry
  // stable even when that refresh runs after Show() or after account checks.
  PrepareMemorialRows(manager);
  if (settings_manager == manager) {
    SetRow(manager, AuthObjects(), Text(manager).menu);
  }
}

void LoginHook(void* manager, const void* method) {
  if (settings_manager == manager) OpenPanel(manager);
  else original_login(manager, method);
}
void LogoutHook(void* manager, const void* method) {
  if (settings_manager == manager) OpenPanel(manager);
  else original_logout(manager, method);
}
void RestoreHook(void* manager, const void* method) { original_restore(manager, method); }
void HelpHook(void* manager, const void* method) {
  if (auto command = panel_queue.Consume()) {
    if (settings_manager == manager && panel_queue.Current(*command)) RunPanelAction(*command);
    return;
  }
  original_help(manager, method);
}
void PrivacyHook(void* manager, const void* method) { original_privacy(manager, method); }
}  // namespace

// Android requests at most one read at a time. Only scalar ids cross threads.
// Bits 48..55 are the scene, 32..47 Lily's level, 0..31 the song or stage.
std::uint64_t RequestPresenceSample(bool active) {
  presence_requested.store(active);
  if (!active) presence_snapshot.store(0);
  return presence_snapshot.load();
}

void SamplePresenceOnUnityThread() {
  if (!presence_requested.load(std::memory_order_relaxed) ||
      !presence_requested.exchange(false) || !ApiReady() || !presence_class) return;
  auto* sgt = FindClass("", "SGT");
  if (!sgt) return;
  auto manager = [sgt](const char* name) -> void* {
    auto* method = class_get_method(sgt, name, 0);
    return method ? Invoke(method, nullptr, nullptr) : nullptr;
  };
  auto read = [](void* object, const char* name, int* arg = nullptr) -> void* {
    if (!object) return nullptr;
    void* args[] = {arg};
    auto* method = class_get_method(presence_class(object), name, arg ? 1 : 0);
    return method ? Invoke(method, object, arg ? args : nullptr) : nullptr;
  };
  auto number = [](void* boxed) -> int {
    return boxed ? *static_cast<int*>(object_unbox(boxed)) : 0;
  };
  auto field = [](void* object, const char* name, void* output) {
    if (object && presence_field) {
      if (auto* f = class_get_field(presence_class(object), name)) presence_field(object, f, output);
    }
  };
  const int scene = number(read(manager("get_Scene"), "get_LoadedCurrentScene"));
  int level = 0, item = 0;
  if (scene == 10 || scene == 11) {
    int area = scene - 9;
    auto* table = manager("get_Table");
    // v8 UserCharacter level and UserInfoArea selected music getters.
    level = number(read(read(table, "get_UserCharacter"), "뀂뀊뀂뀆뀍뀈뀇뀊뀐뀃뀉", &area));
    item = number(read(read(table, "get_UserInfoArea"), "뀊뀋뀃뀍뀊뀇뀎뀇뀄뀇뀇", &area));
    if (level < 0 || level > 20000) level = 0;
  } else if (scene == 13 || scene == 15) {
    // Active stage request, never the previous broadcast's result.
    void *game = nullptr, *request = nullptr;
    field(manager("get_ChThirdManager"), "뀌뀃뀄뀍뀌뀃뀊뀊뀎뀍뀇", &game);
    field(game, "뀉뀈뀄뀂뀐뀊뀏뀃뀍뀌뀃", &request);
    field(request, "뀆뀉뀏뀎뀎뀊뀆뀁뀐뀃뀋", &item);
  }
  presence_snapshot.store((static_cast<std::uint64_t>(scene & 255) << 48) |
                          (static_cast<std::uint64_t>(level) << 32) |
                          static_cast<std::uint32_t>(std::max(item, 0)));
}

int RequestAudioSample(int sequence) {
  return audio_request.exchange(sequence);
}

namespace {
// Only read the existing MonoSingleton<T> instance. Calling
// SGT.Sound during startup could create a manager before the game is ready.
void* ExistingManager(const char* name) {
  auto* klass = FindClass("", name);
  if (!klass || !audio_parent || !audio_static || !audio_field_flags) return nullptr;
  auto* base = audio_parent(klass);
  auto* field = base ? class_get_field(base, "뀂뀏뀂뀇뀈뀃뀆뀁뀃뀉뀂") : nullptr;
  void* value = nullptr;
  if (field && (audio_field_flags(field) & 0x10)) audio_static(field, &value);
  return value && presence_class(value) == klass ? value : nullptr;
}

void* AudioCall(void* klass, void* object, const char* name, int* key = nullptr) {
  const auto* method = klass ? class_get_method(klass, name, key ? 1 : 0) : nullptr;
  if (!method) return nullptr;
  void* args[] = {key};
  void* exception = nullptr;
  auto* value = runtime_invoke(method, object, key ? args : nullptr, &exception);
  return exception ? nullptr : value;
}

template <class T>
double AudioNumber(void* boxed) {
  auto* value = boxed ? static_cast<T*>(object_unbox(boxed)) : nullptr;
  return value ? static_cast<double>(*value) : -1.0;
}

void* AudioReference(void* object, const char* name) {
  void* value = nullptr;
  if (object) {
    if (auto* field = class_get_field(presence_class(object), name)) presence_field(object, field, &value);
  }
  return value;
}

void LogSource(int id, void* source, const char* channel, int sequence = 0, int slot = 0) {
  char line[192];
  if (!source) {
    std::snprintf(line, sizeof(line), "audio #%d %s source=unavailable", id, channel);
  } else {
    auto get = [source](const char* name) {
      return AudioCall(presence_class(source), source, name);
    };
    auto* clip = get("get_clip");
    if (slot && !clip && sequence != slot) return;
    std::snprintf(line, sizeof(line),
                  "audio #%d %s seq=%d slot=%d playing=%.0f volume=%.4f time=%.3f clip=%d length=%.3f",
                  id, channel, sequence, slot, AudioNumber<bool>(get("get_isPlaying")),
                  AudioNumber<float>(get("get_volume")), clip ? AudioNumber<float>(get("get_time")) : -1.,
                  clip != nullptr, clip ? AudioNumber<float>(AudioCall(presence_class(clip), clip, "get_length")) : -1.);
  }
  RecordGameplayEvent(line);
}

void AudioSourceState(int id, void* manager, const char* channel,
                      const char* list_field, const char* sequence_field) {
  auto* klass = presence_class(manager);
  auto* current = class_get_field(klass, sequence_field);
  auto* sources = AudioReference(manager, list_field);
  int sequence = -1;
  if (current) presence_field(manager, current, &sequence);
  // Both dictionaries use the Int32 ePlaySequence enum. A crossfade can
  // leave the other source audible, so inspect both slots.
  for (int slot : {1, 2}) {
    void* source = nullptr;
    if (sources) {
      auto* dict = presence_class(sources);
      if (AudioNumber<bool>(AudioCall(dict, sources, "ContainsKey", &slot)) == 1)
        source = AudioCall(dict, sources, "get_Item", &slot);
    }
    if (source || sequence == slot) LogSource(id, source, channel, sequence, slot);
  }
}
}  // namespace

void SampleAudioOnUnityThread() {
  if (!audio_request.load(std::memory_order_relaxed)) return;
  const int id = audio_request.exchange(0);
  if (!id) return;
  if (!ApiReady() || !presence_class || !presence_field) {
    RecordGameplayEvent("audio Unity API unavailable");
    return;
  }
  // 8.0.0 strips AudioListener.volume. The actual AudioSource gains above
  // remain available. A missing scalar is logged as -1, never as muted.
  auto* listener = FindClass("UnityEngine", "AudioListener");
  auto* settings = FindClass("UnityEngine", "AudioSettings");
  char line[200];
  std::snprintf(line, sizeof(line), "audio #%d Unity listenerPaused=%.0f dspTime=%.5f",
                id, AudioNumber<bool>(AudioCall(listener, nullptr, "get_pause")),
                AudioNumber<double>(AudioCall(settings, nullptr, "get_dspTime")));
  RecordGameplayEvent(line);
  // The room song has its own AudioSource, separate from menu BGM.
  for (const auto* name : {"GgInGameManagerSGT", "GgInGame2ManagerSGT"}) {
    if (auto* room = ExistingManager(name)) {
      auto* character = AudioReference(room, "m_cInGameCharacterManager");
      auto* controller = AudioReference(character, "m_cInGameMusicController");
      LogSource(id, AudioReference(controller, "m_asMusic"),
                std::string_view(name) == "GgInGameManagerSGT" ? "ch1" : "ch2");
    }
  }
  if (auto* stage = ExistingManager("GgChThirdManagerInGameSGT"))
    LogSource(id, AudioReference(stage, "m_asMusic"), "ch3");
  if (auto* title = ExistingManager("GgUIPatchManagerSGT"))
    LogSource(id, AudioReference(title, "m_asSound_Title"), "title");
  auto* sound = ExistingManager("SoundManagerSGT");
  if (!sound) {
    std::snprintf(line, sizeof(line), "audio #%d SoundManager unavailable", id);
    RecordGameplayEvent(line);
    return;
  }
  auto flag = [sound](const char* name) -> int {
    auto* field = class_get_field(presence_class(sound), name);
    if (!field) return -1;
    bool value = false;
    presence_field(sound, field, &value);
    return value;
  };
  const int ready = flag("m_bSoundManagerInitialized");
  std::snprintf(line, sizeof(line),
                "audio #%d SoundManager init=%d stop=%d main=%d sub=%d music=%d sfx=%d key=%d miss=%d ui=%d",
                id, ready, flag("m_bIsStop"), flag("m_bPlayableSoundMainBGM"),
                flag("m_bPlayableSoundSubBGM"), flag("m_bPlayableSoundGameMusic"),
                flag("m_bPlayableSoundEffect"), flag("m_bPlayableSoundEffect_Key"),
                flag("m_bPlayableSoundEffect_Miss"), flag("m_bPlayableSoundUI"));
  RecordGameplayEvent(line);
  if (ready != 1) return;
  AudioSourceState(id, sound, "main", "m_dicMainBGMAudioSourceList", "m_ePlayingMainBGMSequence");
  AudioSourceState(id, sound, "sub", "m_dicSubBGMAudioSourceList", "m_ePlayingSubBGMSequence");
}

// Called synchronously on Unity's request thread. Keep boxed values local and
// never retain a manager across save changes. The getter results are BigInteger,
// so use the managed decimal representation rather than a display suffix.
std::string ReadProductionSnapshot() {
  if (!ApiReady()) return {};
  auto* sgt = FindClass("", "SGT");
  auto* core = FindClass("", "GgGameCoreMainManagerSGT");
  auto* integer = FindClass("System.Numerics", "BigInteger");
  if (!sgt || !core || !integer) return {};
  const auto* decimal = class_get_method(integer, "ToString", 0);
  auto* manager = Invoke(class_get_method(sgt, "get_GameCoreMain", 0), nullptr, nullptr);
  if (!manager || !decimal) return {};
  std::string result;
  for (const auto* name : {"GetLikePerTapWithBuff", "GetLikePerSecWithBuff",
                           "GetHeartPerSecWithBuff", "GetNotePerTapWithBuff"}) {
    auto* boxed = Invoke(class_get_method(core, name, 0), manager, nullptr);
    if (!boxed) return {};
    auto* text = static_cast<Il2CppString*>(Invoke(decimal, object_unbox(boxed), nullptr));
    if (!text || text->length < 1 || text->length > 4096) return {};
    if (!result.empty()) result.push_back(',');
    for (int i = 0; i < text->length; ++i) {
      if (text->chars[i] < '0' || text->chars[i] > '9') return {};
      result.push_back(static_cast<char>(text->chars[i]));
    }
  }
  return result;
}

void NotifyShopDetail(void* purchase) {
  if (!purchase || !ApiReady()) return;
  auto* sgt = FindClass("", "SGT");
  auto* klass = FindClass("", "GgFollowerQuestManagerSGT");
  if (!sgt || !klass) return;
  auto* quest = Invoke(class_get_method(sgt, "get_FollowerQuestManager", 0), nullptr, nullptr);
  if (!quest) return;
  void* args[] = {purchase};
  Invoke(class_get_method(klass, "OnOpenShopDetail", 1), quest, args);
}

void NotifyCommittedMasterPack() {
  if (!ApiReady() || !next_method || !method_name || !param_count || !method_param || !type_kind) return;
  auto* sgt = FindClass("", "SGT");
  auto* klass = FindClass("", "GgPurchaseManagerSGT");
  if (!sgt || !klass) return;
  auto* manager = Invoke(class_get_method(sgt, "get_PurchaseManager", 0), nullptr, nullptr);
  if (!manager) return;
  // Resolve GetData(int), not the store product string overload. Only replay
  // the stock detail event, never create an order or grant pack contents.
  void* it = nullptr;
  while (const auto* method = next_method(klass, &it)) {
    if (std::string_view(method_name(method)) != "GetData" || param_count(method) != 1 ||
        type_kind(method_param(method, 0)) != 0x08) continue;
    int id = 50006;
    void* args[] = {&id};
    NotifyShopDetail(Invoke(method, manager, args));
    return;
  }
}

bool QueueLegacySelection(std::uint32_t generation, int index) {
  return index >= 0 && index <= static_cast<int>(MasterPack) && panel_queue.Queue(generation, index);
}

bool InitializeMemorialUiApi(void* il2cpp_handle, const std::uintptr_t il2cpp_base) {
  // Unity loads IL2CPP locally. RTLD_DEFAULT cannot resolve its exports on the
  // standalone loader; use the same verified library handle as runtime Hooks.
  void* scope = il2cpp_handle == nullptr ? RTLD_DEFAULT : il2cpp_handle;
  presence_class = Symbol<decltype(presence_class)>(scope, "il2cpp_object_get_class");
  audio_parent = Symbol<decltype(audio_parent)>(scope, "il2cpp_class_get_parent");
  audio_static = Symbol<decltype(audio_static)>(scope, "il2cpp_field_static_get_value");
  audio_field_flags = Symbol<decltype(audio_field_flags)>(scope, "il2cpp_field_get_flags");
  presence_field = Symbol<decltype(presence_field)>(scope, "il2cpp_field_get_value");
  string_new = Symbol<StringNew>(scope, "il2cpp_string_new");
  domain_get = Symbol<DomainGet>(scope, "il2cpp_domain_get");
  domain_assemblies = Symbol<DomainAssemblies>(scope, "il2cpp_domain_get_assemblies");
  assembly_image = Symbol<AssemblyImage>(scope, "il2cpp_assembly_get_image");
  class_from_name = Symbol<ClassFromName>(scope, "il2cpp_class_from_name");
  class_get_method = Symbol<ClassGetMethod>(scope, "il2cpp_class_get_method_from_name");
  next_method = Symbol<decltype(next_method)>(scope, "il2cpp_class_get_methods");
  method_name = Symbol<decltype(method_name)>(scope, "il2cpp_method_get_name");
  param_count = Symbol<decltype(param_count)>(scope, "il2cpp_method_get_param_count");
  method_param = Symbol<decltype(method_param)>(scope, "il2cpp_method_get_param");
  type_kind = Symbol<decltype(type_kind)>(scope, "il2cpp_type_get_type");
  class_get_type = Symbol<ClassGetType>(scope, "il2cpp_class_get_type");
  type_get_object = Symbol<TypeGetObject>(scope, "il2cpp_type_get_object");
  runtime_invoke = Symbol<RuntimeInvoke>(scope, "il2cpp_runtime_invoke");
  weak_handle_new = Symbol<WeakHandleNew>(scope, "il2cpp_gchandle_new_weakref");
  handle_target = Symbol<HandleTarget>(scope, "il2cpp_gchandle_get_target");
  handle_free = Symbol<HandleFree>(scope, "il2cpp_gchandle_free");
  object_unbox = Symbol<ObjectUnbox>(scope, "il2cpp_object_unbox");
  class_get_field = Symbol<ClassGetField>(scope, "il2cpp_class_get_field_from_name");
  field_set_value = Symbol<FieldSetValue>(scope, "il2cpp_field_set_value");
  for (const auto& dependency : kGeneratedDependencies) {
    if (dependency.name == "ui.mailbox.requestPostTime")
      request_post_time = reinterpret_cast<VoidInstance>(il2cpp_base + dependency.rva);
  }
  __android_log_print(ApiReady() ? ANDROID_LOG_INFO : ANDROID_LOG_ERROR, "GGFM",
                      "ui: IL2CPP API ready=%d", ApiReady());
  return ApiReady();
}

HookBinding ResolveMemorialUiHook(const std::string_view name) {
  if (name == "ui.setting.refresh")
    return {reinterpret_cast<void*>(RefreshHook), reinterpret_cast<void**>(&original_refresh)};
  if (name == "ui.setting.enable")
    return {reinterpret_cast<void*>(EnableHook), reinterpret_cast<void**>(&original_enable)};
  if (name == "ui.setting.disable")
    return {reinterpret_cast<void*>(DisableHook), reinterpret_cast<void**>(&original_disable)};
  if (name == "ui.mailbox.start")
    return {reinterpret_cast<void*>(MailboxStartHook), reinterpret_cast<void**>(&original_mailbox_start)};
  if (name == "ui.setting.show")
    return {reinterpret_cast<void*>(ShowHook), reinterpret_cast<void**>(&original_show)};
  if (name == "ui.setting.authVisibility")
    return {reinterpret_cast<void*>(AuthVisibilityHook),
            reinterpret_cast<void**>(&original_auth_visibility)};
  if (name == "ui.setting.login")
    return {reinterpret_cast<void*>(LoginHook), reinterpret_cast<void**>(&original_login)};
  if (name == "ui.setting.logout")
    return {reinterpret_cast<void*>(LogoutHook), reinterpret_cast<void**>(&original_logout)};
  if (name == "ui.setting.restore")
    return {reinterpret_cast<void*>(RestoreHook), reinterpret_cast<void**>(&original_restore)};
  if (name == "ui.setting.help")
    return {reinterpret_cast<void*>(HelpHook), reinterpret_cast<void**>(&original_help)};
  if (name == "ui.setting.privacy")
    return {reinterpret_cast<void*>(PrivacyHook), reinterpret_cast<void**>(&original_privacy)};
  return {nullptr, nullptr};
}

}  // namespace ggfm
