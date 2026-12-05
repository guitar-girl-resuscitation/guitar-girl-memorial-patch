import pathlib
import shutil
import subprocess
import sys
import tempfile
import unittest


class SystemCodePageTests(unittest.TestCase):
    @unittest.skipUnless(sys.platform.startswith("linux"), "requires Linux memory mappings")
    def test_permissions_before_and_after_hook(self):
        root = pathlib.Path(__file__).resolve().parents[1] / "native-core"
        with tempfile.TemporaryDirectory() as directory:
            exe = pathlib.Path(directory) / "page-test"
            subprocess.run([
                shutil.which("clang++") or "g++", "-std=c++20", "-Wall", "-Wextra", "-Werror",
                "-I", root / "include", root / "tests/system_code_page_test.cpp", "-o", exe,
            ], check=True)
            subprocess.run([exe], check=True)
