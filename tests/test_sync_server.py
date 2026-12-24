import json
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
import sync_server as sync


def release(kind):
    return {"id": 42, "target_commitish": "a"*40, "body": sync.marker("a"*40, 42),
            "assets": [{"name": f"ggfm-{kind}-android-{arch}.zip", "state": "uploaded", "size": 10}
                       for arch in sync.ABIS]}


class ServerSyncTests(unittest.TestCase):
    def test_unchanged_replaced_and_incomplete_releases(self):
        server, runtime = release("server"), release("patch")
        self.assertFalse(sync.needs_build(server, runtime))
        self.assertTrue(sync.needs_build(dict(server, id=43), runtime))
        self.assertTrue(sync.needs_build(dict(server, target_commitish="b"*40), runtime))
        self.assertTrue(sync.needs_build(server, None))
        self.assertTrue(sync.needs_build(server, dict(runtime, assets=[])))
        self.assertFalse(sync.needs_build(None, runtime))
        self.assertFalse(sync.needs_build(dict(server, assets=server["assets"][:1]), runtime))

    def test_one_dispatch_only_when_idle(self):
        with patch.object(sync, "nightly", side_effect=lambda repo:
                release("server") if repo == sync.SERVER_REPO else None), \
                patch.object(sync, "api") as api, patch.object(sync.subprocess, "run") as run, \
                patch.object(sys, "argv", ["sync_server.py", "--dispatch"]):
            for state in ["queued", "in_progress", "completed"]:
                api.return_value = {"workflow_runs": [{"status": state}]}
                sync.main()
            run.assert_called_once_with(["gh", "workflow", "run", "release.yml", "--repo",
                                         sync.PATCH_REPO, "--ref", "main", "-f", "server_tag=nightly"], check=True)

    def test_different_server_releases_cannot_be_published_together(self):
        with tempfile.TemporaryDirectory() as tmp:
            files = {}
            for i, (arch, abi) in enumerate(sync.ABIS.items()):
                path = Path(tmp) / (arch + ".zip")
                files[f"patch-android-{arch}"] = path
                with zipfile.ZipFile(path, "w") as z:
                    z.writestr("dependencies.json", json.dumps({"androidAbi": abi, "server": {
                        "repository": sync.SERVER_REPO, "sourceCommit": "a"*40, "releaseId": 42+i,
                        "androidAbi": abi, "sha256": "B"*64}}))
                    z.writestr("release-manifest.json", json.dumps({
                        "files": {"libggfm_server.so": {"sha256": "B"*64}}}))
            with self.assertRaisesRegex(ValueError, "changed between ABI"):
                sync.verified_marker(files)
