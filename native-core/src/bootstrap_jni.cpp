#include "ggfm/admin_bridge.hpp"
#include "ggfm/gameplay_compat.hpp"
#include "ggfm/local_transport.hpp"
#include "ggfm/memorial_ui.hpp"
#include "ggfm/playlist.hpp"
#include "ggfm/runtime.hpp"
#include "ggfm/startup_trace.hpp"

#include <android/asset_manager_jni.h>
#include <android/log.h>
#include <jni.h>

#include <charconv>
#include <cstdint>
#include <cstring>
#include <vector>
#include <string>
#include <utility>

extern "C" JNIEXPORT jint JNICALL
Java_org_guitargirlresuscitation_memorial_AudioDiagnostics_requestSample(JNIEnv*, jclass, jint sequence) {
  return ggfm::RequestAudioSample(sequence);
}

extern "C" JNIEXPORT jlong JNICALL
Java_org_guitargirlresuscitation_memorial_DiscordPresence_sample(JNIEnv*, jclass, jboolean active) {
  return static_cast<jlong>(ggfm::RequestPresenceSample(active == JNI_TRUE));
}

extern "C" {
std::uint32_t ggfm_server_abi_version();
const char* ggfm_server_policy_sha256();
std::int32_t ggfm_server_start_local(const char*, void*, std::int64_t, std::int32_t,
                               const char*);
const char* ggfm_server_endpoint();
std::int32_t ggfm_server_begin_login(std::int64_t, std::int32_t);
std::int64_t ggfm_server_active_usn();
std::size_t ggfm_server_drain_logs(char*, std::size_t);
std::size_t ggfm_server_startup_banner(std::uint32_t, char*, std::size_t);
std::int32_t ggfm_server_slots(const char*, std::int32_t, std::int64_t, const char*,
                               std::uint8_t*, std::size_t) __attribute__((weak));
std::int32_t ggfm_server_transfer_save(const char*, const char*, bool);
std::int32_t ggfm_server_prepare_shutdown();
std::int32_t ggfm_server_stop();
bool ggfm_loader_install_retired_native_sdks();
bool ggfm_loader_install_runtime(bool firebase_only_diagnostic);
}

namespace {
JavaVM* java_vm = nullptr;
std::string Utf8(JNIEnv* env, jstring value) {
  if (value == nullptr) return {};
  const char* raw = env->GetStringUTFChars(value, nullptr);
  std::string result(raw == nullptr ? "" : raw);
  if (raw != nullptr) env->ReleaseStringUTFChars(value, raw);
  return result;
}
}  // namespace

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) {
  java_vm = vm;
  return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_org_guitargirlresuscitation_memorial_MemorialNative_queueLegacySelection(
    JNIEnv*, jclass, jlong generation, jint index) {
  if (generation <= 0 || generation > UINT32_MAX) return JNI_FALSE;
  return ggfm::QueueLegacySelection(static_cast<std::uint32_t>(generation), index);
}

extern "C" JNIEXPORT void JNICALL
Java_org_guitargirlresuscitation_memorial_MemorialNative_queuePlaylist(
    JNIEnv* env, jclass, jint channel, jintArray songs, jboolean shuffle) {
  if (songs == nullptr) return;
  ggfm::SongList ids(static_cast<std::size_t>(env->GetArrayLength(songs)));
  env->GetIntArrayRegion(songs, 0, static_cast<jsize>(ids.size()), ids.data());
  ggfm::QueuePlaylist(channel, std::move(ids), shuffle == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_org_guitargirlresuscitation_memorial_MemorialNative_previewSong(JNIEnv*, jclass, jint channel, jint song) {
  ggfm::QueueSongPreview(channel, song);
}

extern "C" JNIEXPORT jint JNICALL
Java_org_guitargirlresuscitation_memorial_MemorialNative_startServer(
    JNIEnv* env, jclass, jstring data_dir, jobject assets,
    jlong unix_seconds, jint utc_offset_minutes, jstring capability, jstring startup_path) {
  ggfm::OpenStartupTrace(Utf8(env, startup_path).c_str());
  ggfm::StartupTrace("ABI and policy check");
  if (ggfm_server_abi_version() != 1) return -10;
  const auto* server_policy = ggfm_server_policy_sha256();
  if (server_policy == nullptr ||
      std::strcmp(server_policy, GGFM_POLICY_SHA256) != 0) {
    __android_log_print(ANDROID_LOG_ERROR, "GGFM",
                        "policy mismatch: patch=%s server=%s; rebuild matching artifacts",
                        GGFM_POLICY_SHA256, server_policy == nullptr ? "missing" : server_policy);
    return -13;
  }
  ggfm::StartupTrace("admin bridge init");
  if (java_vm == nullptr || !ggfm::InitializeAdminBridge(java_vm, env)) return -12;
#if defined(__aarch64__)
  ggfm::StartupTrace("native.start abi=arm64-v8a");
#elif defined(__arm__)
  ggfm::StartupTrace("native.start abi=armeabi-v7a");
#endif
  const auto directory = Utf8(env, data_dir);
  const auto session_capability = Utf8(env, capability);
  auto* manager = AAssetManager_fromJava(env, assets);
  ggfm::StartupTrace("server start");
  const auto started = ggfm_server_start_local(directory.c_str(), manager, unix_seconds,
                                         utc_offset_minutes,
                                         session_capability.c_str());
  if (started != 0 && started != 1) return started;
  ggfm::StartupTrace("server ready, login begin");
  const auto login = ggfm_server_begin_login(unix_seconds, utc_offset_minutes);
  if (login != 0) return login;
  ggfm::StartupTrace("native.login returned");
  const auto usn = ggfm_server_active_usn();
  if (usn <= 0) return -14;
  ggfm::SetRequestContext(
      {ggfm_server_endpoint(), session_capability, usn, utc_offset_minutes, 0, 0, directory});
  if (!ggfm::SetActiveUsnOnce(usn)) return -15;
  ggfm::StartupTrace("native.context ready");
  return 0;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_org_guitargirlresuscitation_memorial_MemorialNative_configureEvents(
    JNIEnv*, jclass, jboolean enabled, jint story) {

  const auto result = ggfm::AdminRequest("POST", enabled
      ? "/memorial/v1/calendar/start/1" : "/memorial/v1/calendar/start/0");
  unsigned groups = 0;
  const auto* end = result.body.data() + result.body.size();
  const auto parsed = std::from_chars(result.body.data(), end, groups);
  const bool ok = result.ok() && parsed.ec == std::errc{} && parsed.ptr == end;
  ggfm::SetEventIntro(ok && enabled ? (story >= 1 && story <= 3 ? story : 0) : -1, groups);
  return ok ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_org_guitargirlresuscitation_memorial_MemorialNative_setPassAnchor(
    JNIEnv*, jclass, jlong day, jint season) {
  ggfm::SetPassAnchor(day, season);
}

extern "C" JNIEXPORT jint JNICALL
Java_org_guitargirlresuscitation_memorial_MemorialNative_installRuntimeHooks(
    JNIEnv*, jclass, jboolean firebase_only_diagnostic) {
  return ggfm_loader_install_runtime(firebase_only_diagnostic == JNI_TRUE) ? 0 : -11;
}

extern "C" JNIEXPORT jint JNICALL
Java_org_guitargirlresuscitation_memorial_MemorialNative_installRetiredNativeSdkHooks(
    JNIEnv*, jclass) {
  return ggfm_loader_install_retired_native_sdks() ? 0 : -11;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_org_guitargirlresuscitation_memorial_MemorialAdminClient_dispatch(
    JNIEnv* env, jclass, jstring method, jstring route, jbyteArray payload, jlong sequence) {
  const auto path = Utf8(env, route);
  if (!path.starts_with("/memorial/v1/") || !payload || sequence < 0) return nullptr;
  const jsize size = env->GetArrayLength(payload);
  if (size > 2 * 1024 * 1024) return nullptr;
  std::vector<std::uint8_t> input(size);
  if (size) env->GetByteArrayRegion(payload, 0, size, reinterpret_cast<jbyte*>(input.data()));
  if (env->ExceptionCheck()) return nullptr;
  std::string output;
  int status = ggfm::DispatchLocal(ggfm::GetRequestContext(), Utf8(env, method).c_str(),
      path.c_str(), sequence, input.data(), size, [](void* out, const std::uint8_t* bytes, std::size_t length) {
        static_cast<std::string*>(out)->assign(reinterpret_cast<const char*>(bytes), length);
      }, &output);
  if (status < 100 || status > 599) return nullptr;
  output.insert(0, std::to_string(status) + "\n");
  auto result = env->NewByteArray(output.size());
  if (result) env->SetByteArrayRegion(result, 0, output.size(), reinterpret_cast<const jbyte*>(output.data()));
  return result;
}

extern "C" JNIEXPORT jstring JNICALL
Java_org_guitargirlresuscitation_memorial_MemorialNative_startupBanner(
    JNIEnv* env, jclass, jint columns) {
  char buffer[8 * 1024]{};
  const auto required = ggfm_server_startup_banner(
      columns > 0 ? static_cast<std::uint32_t>(columns) : 0, buffer, sizeof(buffer));
  if (required > sizeof(buffer)) return env->NewStringUTF("AIRISUTEK\n");
  return env->NewStringUTF(buffer);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_org_guitargirlresuscitation_memorial_MemorialNative_slots(
    JNIEnv* env, jclass, jstring directory, jint action, jlong id, jbyteArray name) {
  if (!ggfm_server_slots || !name) return nullptr;
  const auto dir = Utf8(env, directory);
  const auto size = env->GetArrayLength(name);
  if (size > 256) return nullptr;
  char alias[257]{};
  env->GetByteArrayRegion(name, 0, size, reinterpret_cast<jbyte*>(alias));
  if (env->ExceptionCheck() || std::memchr(alias, 0, size)) return nullptr;
  std::vector<std::uint8_t> bytes(action == 0 ? 1024 * 1024 : 0);
  const auto length = ggfm_server_slots(dir.c_str(), action, id, alias, bytes.data(), bytes.size());
  if (length < 0 || static_cast<std::size_t>(length) > bytes.size()) return nullptr;
  auto result = env->NewByteArray(length);
  if (result && length) env->SetByteArrayRegion(result, 0, length, reinterpret_cast<const jbyte*>(bytes.data()));
  return result;
}

extern "C" JNIEXPORT jint JNICALL
Java_org_guitargirlresuscitation_memorial_MemorialNative_transferSave(
    JNIEnv* env, jclass, jstring directory, jstring staging, jboolean importing) {
  const auto dir = Utf8(env, directory);
  const auto path = Utf8(env, staging);
  return ggfm_server_transfer_save(dir.c_str(), path.c_str(), importing == JNI_TRUE);
}

extern "C" JNIEXPORT jstring JNICALL
Java_org_guitargirlresuscitation_memorial_MemorialNative_drainServerLogs(
    JNIEnv* env, jclass) {
  char buffer[16 * 1024]{};
  const auto size = ggfm_server_drain_logs(buffer, sizeof(buffer));
  if (size == 0) return env->NewStringUTF("");
  return env->NewStringUTF(buffer);
}

extern "C" JNIEXPORT jint JNICALL
Java_org_guitargirlresuscitation_memorial_MemorialNative_prepareShutdown(
    JNIEnv*, jclass) {
  return ggfm_server_prepare_shutdown();
}

extern "C" JNIEXPORT jint JNICALL
Java_org_guitargirlresuscitation_memorial_MemorialNative_stop(
    JNIEnv*, jclass) {
  return ggfm_server_stop();
}
