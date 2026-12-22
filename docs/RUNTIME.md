# Runtime patch contract

The production loader is injected into the user-supplied APK and uses the
pinned Dobby artifact for the selected ARM ABI. The LSPosed loader is development-only and calls
the same native hook core.

Before Unity starts, the high-priority provider establishes the bootstrap
boundary and the memorial launcher shows a localized startup log. The launcher
generates a 256-bit process capability, starts `libggfm_server.so` with the
application-private directory and Android `AssetManager`, begins the cold-login
session, then freezes the active USN for the process. Unity's own NativeLoader loads Unity and
IL2CPP on the UI thread. The bootstrap then acquires the existing handle,
validates both method profiles for the selected ABI and installs game hooks
before opening the Unity activity. No system connect or dlopen hook is used.

The Android bootstrap requires ggfm_server_start_local and ggfm_server_dispatch.
The legacy server entry point remains available to older clients. The local
router has no TCP listener. The loopback URL with port zero is an internal
routing marker. The bridge passes the session capability, request sequence,
device time and offset directly to the same Rust routes used by desktop HTTP.
Unity reads each response via an unlinked private descriptor. Its async
operation owns the normal completion path. Completed descriptors are reaped
on subsequent requests and process exit. Asset validation compares APK and
cache lengths locally. The launcher allows its configured HTTPS update origin
through the Java proxy selector. This policy only covers clients that consult
the selector, not arbitrary native sockets.

The settings entry opens an Android dialog with four tabs. Browsing stays in
the dialog. A generation-checked queue sends mutations to Unity so mailbox
refreshes and quest events run on its thread. The Patcher invokes
`tools/panel_icons.py` on the verified decoded asset split. Only the generated
APK contains the menu thumbnails.

Before switching, the panel requests a full save and waits for the database
revision to advance. Save & restart checkpoints the old profile. A private
handoff Activity in the :restart process waits for the Unity process's Binder
to die before starting the non-exported quick return Activity. It does not
open SQLite. The optional launcher log window belongs to the game Activity,
is not focusable or touchable and never requests a system overlay permission.

The bootstrap checks Server ABI 1 and compares Server's exported policy
SHA-256 with the Patch policy compiled into the loader. Startup fails closed on
either mismatch. SDK components for retired ads, billing, Play Games,
analytics and push are disabled by manifest transformation, while client call
sites that require callbacks are replaced by deterministic local flows.

For 8.0.0, `blueasa.FirebaseManagerSGT.Initialize` is also replaced by a
deterministic no-op. The original async path enters Firebase Messaging after
its Java component has been retired and aborts on a null JNI object. The hook
is guarded by the reviewed RVA and 16-byte prologue, so an unknown build fails
closed instead of receiving a speculative patch.

Firebase C++ also registers a Messaging initializer outside that managed path.
After local transport startup, the bootstrap preloads the pinned
original native library and replaces the shared implementation behind both
`firebase::messaging::Initialize` overloads with a successful local result
before Unity starts. This preserves the client's startup lifecycle without
restoring push, Analytics, Crashlytics, or any Firebase network service.

All six managed `FirebaseAnalyticsInternal.LogEvent` overloads are replaced by
local no-ops. The stock UI records telemetry before executing several button
actions; leaving those calls active after retiring Analytics raises
`internal::IsInitialized()` and interrupts the gameplay callback.
Before `FirebaseApp.Create`, it also invokes Firebase's exported
`SetEnabledAllAppCallbacks(false)` switch and suppresses the optional native
Crashlytics instance. Firebase Core remains available as the client expects,
but no retired App module is allowed to initialize.

Compatibility-manifest addresses are runtime ELF virtual addresses, never raw
file offsets. Patcher maps each RVA through the executable `PT_LOAD` segment
before checking bytes. This distinction matters for 8.0.0 because the ARM64
code segment has a `0x4000` virtual-to-file delta.
