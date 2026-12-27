#!/usr/bin/env python3
"""Build only authored Patch runtime and pinned Dobby; never reads a game APK."""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import zipfile
from release_artifacts import digest, verify_archive

ROOT = Path(__file__).resolve().parents[1]
SERVER_REPO = "guitar-girl-resuscitation/guitar-girl-memorial-server"

def run(*args):
    subprocess.run(list(map(str, args)), cwd=ROOT, check=True)

def check_android_library(reader, path):
    """Check the actual linked result, including the downloaded Server."""
    report = subprocess.check_output([reader, "-lW", "-n", path], text=True)
    loads = [line.split() for line in report.splitlines() if line.strip().startswith("LOAD ")]
    if not loads or any(int(row[-1], 0) < 16384 or
                        (int(row[2], 0) - int(row[1], 0)) % 16384 for row in loads):
        raise ValueError(f"{path.name}: expected 16 KB ELF load alignment")
    # NDK r27's llvm-readelf prints the Android API as the first little-endian word.
    note = report.partition("NT_ANDROID_TYPE_IDENT")[2].partition("description data:")[2]
    word = bytes.fromhex(" ".join(note.split()[:4]))
    if len(word) != 4 or not 1 <= int.from_bytes(word, "little") <= 24:
        raise ValueError(f"{path.name}: missing Android API note or requires newer than API 24")

def fetch_server(tag, directory, abi="arm64-v8a"):
    if not tag or any(c not in "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.-" for c in tag):
        raise SystemExit("invalid Server release tag")
    release = json.loads(subprocess.check_output(
        ["gh", "api", f"repos/{SERVER_REPO}/releases/tags/{tag}"], text=True))
    architecture = {"arm64-v8a": "arm64", "armeabi-v7a": "armv7"}[abi]
    kind = f"server-android-{architecture}"
    asset = next((a for a in release["assets"] if a["name"] == f"ggfm-{kind}.zip"), None)
    if asset is None:
        raise SystemExit(f"Server release has no verified {abi} artifact")
    archive = directory / asset["name"]
    # Download by immutable asset ID, not a moving tag URL.
    with archive.open("xb") as out:
        subprocess.run(["gh", "api", f"repos/{SERVER_REPO}/releases/assets/{asset['id']}",
                        "-H", "Accept: application/octet-stream"], stdout=out, check=True)
    github_digest = asset.get("digest", "")
    if github_digest != "sha256:" + digest(archive).lower():
        raise SystemExit("GitHub release asset digest missing/mismatched")
    metadata = verify_archive(archive)
    if metadata["kind"] != kind or metadata["serverAbi"] != 1:
        raise SystemExit("unsupported Server artifact")
    if release["target_commitish"] != metadata["sourceCommit"]:
        raise SystemExit("release target differs from compiled source")
    with zipfile.ZipFile(archive) as z:
        for name in ("libggfm_server.so", "memorial-policy.json", "THIRD_PARTY_TERMINAL_FONT.md"):
            with (directory / name).open("xb") as stream:
                stream.write(z.read(name))
    return {
        "repository": SERVER_REPO, "releaseId": release["id"], "tag": tag,
        "sourceCommit": metadata["sourceCommit"], "serverAbi": 1,
        "androidAbi": abi,
        "archiveSha256": digest(archive), "sha256": digest(directory / "libggfm_server.so"),
        "policySha256": digest(directory / "memorial-policy.json"),
    }

def main():
    p = argparse.ArgumentParser()
    p.add_argument("--sdk", type=Path, required=True)
    p.add_argument("--java-home", type=Path, required=True)
    p.add_argument("--server-tag", default="nightly")
    p.add_argument("--abi", choices=["arm64-v8a", "armeabi-v7a"], default="arm64-v8a")
    p.add_argument("--compatibility-manifest", type=Path)
    p.add_argument("--output", type=Path, default=ROOT / "build/release-runtime")
    args = p.parse_args()
    compatibility = args.compatibility_manifest or ROOT / "compatibility" / (
        "8.0.0.json" if args.abi == "arm64-v8a" else "8.0.0-armv7.json")
    if not compatibility.is_file():
        raise SystemExit(f"No compatibility profile for {args.abi}: {compatibility}")
    profile = json.loads(compatibility.read_text(encoding="utf-8"))
    if profile.get("source", {}).get("abi", "arm64-v8a") != args.abi:
        raise SystemExit("Compatibility profile ABI does not match requested ABI")
    work = args.output.resolve()
    if work.exists():
        raise SystemExit("refusing to overwrite runtime build directory")
    work.mkdir(parents=True)
    deps = json.loads((ROOT / "config/native-dependencies.json").read_text(encoding="utf-8"))
    ndk = args.sdk.resolve() / "ndk" / deps["androidNdk"]
    cmake_bin = args.sdk.resolve() / "cmake/3.22.1/bin"
    suffix = ".exe" if os.name == "nt" else ""
    cmake = cmake_bin / ("cmake" + suffix)
    ninja = cmake_bin / ("ninja" + suffix)
    toolchain = ndk / "build/cmake/android.toolchain.cmake"
    if not all(p.is_file() for p in (toolchain, cmake, ninja)):
        raise SystemExit("required NDK or SDK CMake 3.22.1 is missing")
    server = fetch_server(args.server_tag, work, args.abi)
    if server["policySha256"] != digest(ROOT / "policy/memorial-policy.v1.json"):
        raise SystemExit("Server/Patch policy mismatch; update both deliberately")
    source = work / "dobby-source"
    run("git", "init", source)
    run("git", "-C", source, "remote", "add", "origin", deps["dobby"]["repository"])
    run("git", "-C", source, "fetch", "--depth", "1", "origin", deps["dobby"]["commit"])
    run("git", "-C", source, "checkout", "--detach", "FETCH_HEAD")
    actual = subprocess.check_output(["git", "-C", str(source), "rev-parse", "HEAD"], text=True).strip()
    if actual != deps["dobby"]["commit"]:
        raise SystemExit("Dobby commit mismatch")
    run(sys.executable, ROOT / "tools/harden_dobby.py", source, "--apply")
    if args.abi == "armeabi-v7a":
        run(sys.executable, ROOT / "tools/fix_dobby_arm.py", source, "--apply")
    common = ["-G", "Ninja", f"-DCMAKE_TOOLCHAIN_FILE={toolchain}",
              f"-DCMAKE_MAKE_PROGRAM={ninja}",
              "-DCMAKE_SYSTEM_NAME=Android",
              "-DCMAKE_SYSTEM_PROCESSOR=" + ("aarch64" if args.abi == "arm64-v8a" else "arm"),
              f"-DANDROID_ABI={args.abi}", "-DANDROID_PLATFORM=android-24",
              "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384,-z,common-page-size=16384",
              "-DCMAKE_BUILD_TYPE=Release"]
    dobby_build = work / "dobby-build"
    run(cmake, "-S", source, "-B", dobby_build, *common,
        "-DDOBBY_GENERATE_SHARED=ON", "-DDOBBY_DEBUG=OFF",
        "-DDOBBY_BUILD_EXAMPLE=OFF", "-DDOBBY_BUILD_TEST=OFF")
    run(cmake, "--build", dobby_build, "--parallel", "1")
    dobby = dobby_build / "libdobby.so"
    native = work / "native"
    run(cmake, "-S", ROOT, "-B", native, *common,
        f"-DGGFM_COMPATIBILITY_MANIFEST={compatibility.resolve()}",
        f"-DGGFM_DOBBY_LIBRARY={dobby}", f"-DGGFM_DOBBY_SHA256={digest(dobby)}",
        f"-DGGFM_SERVER_LIBRARY={work / 'libggfm_server.so'}",
        f"-DGGFM_SERVER_SHA256={server['sha256']}")
    run(cmake, "--build", native, "--target", "ggfm_bootstrap", "--parallel", "1")
    run(sys.executable, ROOT / "tools/build_bootstrap_dex.py",
        "--sdk", args.sdk.resolve(), "--java-home", args.java_home.resolve(),
        "--output", work / "dex")
    # All destinations are new members of the newly created runtime directory.
    shutil.copyfile(dobby, work / "libdobby.so")
    shutil.copyfile(native / "libggfm_bootstrap.so", work / "libggfm_bootstrap.so")
    shutil.copyfile(work / "dex/classes.dex", work / "classes.dex")
    host = "windows-x86_64" if os.name == "nt" else "linux-x86_64"
    reader = ndk / "toolchains/llvm/prebuilt" / host / "bin" / ("llvm-readelf" + suffix)
    for name in ("libggfm_bootstrap.so", "libdobby.so", "libggfm_server.so"):
        check_android_library(reader, work / name)
    license_file = next((source / n for n in ("LICENSE", "LICENSE.txt") if (source / n).is_file()), None)
    if license_file is None:
        raise SystemExit("Dobby license missing")
    shutil.copyfile(license_file, work / "DOBBY-LICENSE")
    with (work / "dependencies.json").open("x", encoding="utf-8") as stream:
        json.dump({"schema": 1, "androidAbi": args.abi, "server": server,
                   "dobby": {**deps["dobby"], "sha256": digest(dobby)},
                   "policySha256": server["policySha256"]}, stream, indent=2)
    print(f"Runtime built. Server source: {server['sourceCommit']}")

if __name__ == "__main__":
    main()
