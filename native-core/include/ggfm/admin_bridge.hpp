#pragma once

#include <jni.h>

#include <cstdint>
#include <array>
#include <string>
#include <string_view>
#include <vector>

namespace ggfm {

struct AdminResponse {
  int status = 599;
  std::string body;

  bool ok() const { return status >= 200 && status < 300; }
};

bool InitializeAdminBridge(JavaVM* vm, JNIEnv* env);
void ScheduleLilyMessage(std::int32_t id, std::int64_t delay_ms, std::u16string_view json);
void RecordGameplayEvent(const char* message);
void ExitToLauncher(const std::string& wallet, bool queued);
void ShowMemorialPage(std::string_view locale, std::uint32_t generation);
bool ExecutePanelAction(std::uint32_t generation, int action, bool ready);
void DismissMemorialPage();
// One of our own texts from localization/panel.json, in UTF-8.
std::string PanelText(const std::string& locale, const std::string& key);
bool ShowPlaylist(const std::string& locale, std::int32_t channel, const std::vector<std::int32_t>& ids,
                  const std::vector<std::u16string>& titles, const std::vector<std::int32_t>& playlist,
                  bool shuffle, bool guided);
std::string LocalMemberId(std::int64_t expected_usn);
AdminResponse AdminRequest(std::string_view method, std::string_view path,
                           std::string_view body = {});

}  // namespace ggfm
