#include "ggfm/admin_bridge.hpp"

#include "ggfm/runtime.hpp"

#include <charconv>
#include <mutex>

namespace ggfm {
namespace {
JavaVM* java_vm = nullptr;
jclass client_class = nullptr;
jmethodID request_method = nullptr;
jmethodID lily_method = nullptr;
jmethodID journal_method = nullptr;
jmethodID exit_method = nullptr;
jmethodID page_method = nullptr;
jmethodID action_method = nullptr;
jmethodID dismiss_method = nullptr;
jmethodID identity_method = nullptr;
std::mutex bridge_mutex;

std::string Utf8(JNIEnv* env, jstring value) {
  if (value == nullptr) return {};
  const char* raw = env->GetStringUTFChars(value, nullptr);
  std::string result(raw == nullptr ? "" : raw);
  if (raw != nullptr) env->ReleaseStringUTFChars(value, raw);
  return result;
}
}  // namespace

bool InitializeAdminBridge(JavaVM* vm, JNIEnv* env) {
  std::scoped_lock lock(bridge_mutex);
  if (client_class != nullptr && request_method != nullptr) return true;
  auto* local = env->FindClass(
      "org/guitargirlresuscitation/memorial/MemorialAdminClient");
  if (local == nullptr) {
    env->ExceptionClear();
    return false;
  }
  client_class = static_cast<jclass>(env->NewGlobalRef(local));
  env->DeleteLocalRef(local);
  request_method = env->GetStaticMethodID(
      client_class, "request",
      "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;J)Ljava/lang/String;");
  journal_method = env->GetStaticMethodID(client_class, "recordGameplayEvent", "(Ljava/lang/String;)V");
  if (!journal_method) env->ExceptionClear();
  lily_method = env->GetStaticMethodID(client_class, "lilyMessage", "(IJLjava/lang/String;)V");
  if (!lily_method) env->ExceptionClear();
  exit_method = env->GetStaticMethodID(client_class, "exitToLauncher", "(Ljava/lang/String;Z)V");
  page_method = env->GetStaticMethodID(client_class, "showPage", "(Ljava/lang/String;J)V");
  action_method = env->GetStaticMethodID(client_class, "execute", "(JIJ)Z");
  dismiss_method = env->GetStaticMethodID(client_class, "dismissPage", "()V");
  identity_method = env->GetStaticMethodID(client_class, "localMemberId", "(J)Ljava/lang/String;");
  if (!exit_method || !request_method || !page_method || !action_method || !dismiss_method || !identity_method) {
    env->ExceptionClear();
    env->DeleteGlobalRef(client_class);
    client_class = nullptr;
    return false;
  }
  java_vm = vm;
  return true;
}

// Only marshals UI work. Java posts it to the Activity thread; game callbacks
// return through UnitySendMessage so domain state stays on Unity's thread.
template<class Operation>
void WithPanelEnvironment(Operation operation) {
  std::scoped_lock lock(bridge_mutex);
  if (!java_vm || !client_class) return;
  JNIEnv* env = nullptr;
  bool attached = false;
  if (java_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) == JNI_EDETACHED) {
    if (java_vm->AttachCurrentThread(&env, nullptr) != JNI_OK) return;
    attached = true;
  }
  if (env && env->PushLocalFrame(16) == JNI_OK) {
    operation(env);
    if (env->ExceptionCheck()) env->ExceptionClear();
    env->PopLocalFrame(nullptr);
  }
  if (attached) java_vm->DetachCurrentThread();
}

void ScheduleLilyMessage(std::int32_t id, std::int64_t delay_ms, std::u16string_view json) {
  WithPanelEnvironment([&](JNIEnv* env) {
    if (!lily_method) return;
    const auto message = json.empty() ? nullptr : env->NewString(
        reinterpret_cast<const jchar*>(json.data()), static_cast<jsize>(json.size()));
    if (!env->ExceptionCheck())
      env->CallStaticVoidMethod(client_class, lily_method, id, static_cast<jlong>(delay_ms), message);
  });
}

void RecordGameplayEvent(const char* message) {
  WithPanelEnvironment([&](JNIEnv* env) {
    if (journal_method)
      env->CallStaticVoidMethod(client_class, journal_method, env->NewStringUTF(message));
  });
}

void ExitToLauncher(const std::string& wallet, bool queued) {
  WithPanelEnvironment([&](JNIEnv* env) {
    env->CallStaticVoidMethod(client_class, exit_method, env->NewStringUTF(wallet.c_str()),
                              queued ? JNI_TRUE : JNI_FALSE);
  });
}

void ShowMemorialPage(std::string_view locale, std::uint32_t generation) {
  WithPanelEnvironment([&](JNIEnv* env) {
    env->CallStaticVoidMethod(client_class, page_method,
        env->NewStringUTF(std::string(locale).c_str()), static_cast<jlong>(generation));
  });
}

bool ExecutePanelAction(std::uint32_t generation, int action, bool ready) {
  bool success = false;
  WithPanelEnvironment([&](JNIEnv* env) {
    success = env->CallStaticBooleanMethod(client_class, action_method,
        static_cast<jlong>(generation), static_cast<jint>(action),
        ready ? static_cast<jlong>(NextRequestSequence()) : jlong{0}) == JNI_TRUE;
  });
  return success;
}

void DismissMemorialPage() {
  WithPanelEnvironment([](JNIEnv* env) {
    env->CallStaticVoidMethod(client_class, dismiss_method);
  });
}

std::string LocalMemberId(std::int64_t expected_usn) {
  std::string result;
  WithPanelEnvironment([&](JNIEnv* env) {
    auto* value = static_cast<jstring>(env->CallStaticObjectMethod(
        client_class, identity_method, static_cast<jlong>(expected_usn)));
    if (!env->ExceptionCheck()) result = Utf8(env, value);
  });
  return result;
}

AdminResponse AdminRequest(const std::string_view method,
                           const std::string_view path,
                           const std::string_view body) {
  std::scoped_lock lock(bridge_mutex);
  if (java_vm == nullptr || client_class == nullptr || request_method == nullptr)
    return {};
  JNIEnv* env = nullptr;
  bool attached = false;
  if (java_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) ==
      JNI_EDETACHED) {
    if (java_vm->AttachCurrentThread(&env, nullptr) != JNI_OK) return {};
    attached = true;
  }
  const auto to_java = [env](const std::string_view value) {
    return env->NewStringUTF(std::string(value).c_str());
  };
  auto* java_method = to_java(method);
  auto* java_path = to_java(path);
  auto* java_body = to_java(body);
  auto* raw = static_cast<jstring>(env->CallStaticObjectMethod(
      client_class, request_method, java_method, java_path, java_body,
      static_cast<jlong>(NextRequestSequence())));
  env->DeleteLocalRef(java_method);
  env->DeleteLocalRef(java_path);
  env->DeleteLocalRef(java_body);
  AdminResponse result;
  if (env->ExceptionCheck()) {
    env->ExceptionClear();
  } else {
    const auto response = Utf8(env, raw);
    const auto newline = response.find('\n');
    if (newline != std::string::npos) {
      const auto first = response.data();
      const auto last = first + newline;
      std::from_chars(first, last, result.status);
      result.body = response.substr(newline + 1);
    }
  }
  if (raw != nullptr) env->DeleteLocalRef(raw);
  if (attached) java_vm->DetachCurrentThread();
  return result;
}

}  // namespace ggfm
