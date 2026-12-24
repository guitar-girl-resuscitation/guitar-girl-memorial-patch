"""Compare public Nightly metadata without downloading either Android runtime."""
import argparse
import json
import re
import subprocess
import zipfile

SERVER_REPO = "guitar-girl-resuscitation/guitar-girl-memorial-server"
PATCH_REPO = "guitar-girl-resuscitation/guitar-girl-memorial-patch"
ABIS = {"arm64": "arm64-v8a", "armv7": "armeabi-v7a"}


def marker(commit, release_id):
    if not re.fullmatch(r"[0-9a-f]{40}", commit) or not isinstance(release_id, int):
        raise ValueError("invalid Server release identity")
    return f"Server source: {commit} (release {release_id})"


def verified_marker(archives):
    """Run after archive verification, before replacing the previous release."""
    identities = set()
    for arch, abi in ABIS.items():
        with zipfile.ZipFile(archives[f"patch-android-{arch}"]) as z:
            deps = json.loads(z.read("dependencies.json"))
            # publish() already verified every file against this manifest.
            digest = json.loads(z.read("release-manifest.json"))["files"]["libggfm_server.so"]["sha256"]
        server = deps["server"]
        if (deps["androidAbi"] != abi or server["androidAbi"] != abi
                or server["repository"] != SERVER_REPO
                or server["sha256"] != digest):
            raise ValueError(f"invalid embedded Server for {abi}")
        identities.add(marker(server["sourceCommit"], server["releaseId"]))
    if len(identities) != 1:
        raise ValueError("Server changed between ABI builds; keeping previous release")
    return identities.pop()


def complete(release, kind):
    uploaded = {a["name"] for a in release["assets"] if a["state"] == "uploaded" and a["size"] > 0}
    return all(f"ggfm-{kind}-android-{arch}.zip" in uploaded for arch in ABIS)


def needs_build(server, patch):
    if not server or not complete(server, "server"):
        print("Server Nightly is being replaced or missing an ABI. Check again later.")
        return False
    expected = marker(server["target_commitish"], server["id"])
    print(expected)
    return not (patch and complete(patch, "patch") and expected in (patch["body"] or "").splitlines())


def api(path):
    return json.loads(subprocess.check_output(["gh", "api", path]))


def nightly(repo):
    # A Nightly tag can be briefly absent while its release is being replaced.
    releases = api(f"repos/{repo}/releases?per_page=100")
    return next((r for r in releases if r["tag_name"] == "nightly" and not r["draft"]), None)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dispatch", action="store_true")
    args = parser.parse_args()
    if not needs_build(nightly(SERVER_REPO), nightly(PATCH_REPO)):
        print("No rebuild requested.")
        return
    runs = api(f"repos/{PATCH_REPO}/actions/workflows/release.yml/runs?branch=main&per_page=20")
    if any(r["status"] != "completed" for r in runs["workflow_runs"]):
        print("Patch release already pending. The next check will verify its result.")
        return
    if args.dispatch:
        subprocess.run(["gh", "workflow", "run", "release.yml", "--repo", PATCH_REPO,
                        "--ref", "main", "-f", "server_tag=nightly"], check=True)
    else:
        print("Dry run: Patch Nightly needs rebuilding.")


if __name__ == "__main__":
    main()
