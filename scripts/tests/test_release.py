"""Run ``release.sh --resume`` in a temporary repository, with a fake ``gh`` in place of GitHub."""

import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

RELEASE_SCRIPT = Path(__file__).resolve().parents[1] / "release.sh"
APK_LINK = "https://github.com/owner/yominyan/releases/download/v1.2.3/yominyan-1.2.3.apk"
IMAGE_LINK = "https://github.com/owner/yominyan/raw/v1.2.3/docs/download-apk.svg"
NOTES = "- Example change\n"

# stands in for upside_manifest.py, which needs a real APK and the Android SDK
FAKE_MANIFEST_SCRIPT = """import pathlib, sys
apk, _, notes, _, output = sys.argv[1:]
pathlib.Path(output).write_text(pathlib.Path(apk).name + " " + pathlib.Path(notes).read_text())
"""

# records its arguments and the notes it gets; $RELEASE_EXISTS and $UPLOADED_APK_URL set its answers
FAKE_GH = r"""#!/usr/bin/env bash
printf '%s\n' "$*" >>"$GH_LOG"
while [[ $# -gt 0 ]]; do
	case "$1" in
	token) echo secret ;;
	--notes-file) cp "$2" "$GH_NOTES" ;;
	--json) echo "$UPLOADED_APK_URL" ;;
	view) [[ "$*" == *--json* || "$RELEASE_EXISTS" == yes ]] || exit 1 ;;
	esac
	shift
done
"""

class ReleaseScriptTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name) / "yominyan"
        self.pushed = Path(directory.name) / "pushed.git"
        self.gh_log = Path(directory.name) / "gh.log"
        self.gh_notes = Path(directory.name) / "gh-notes.md"
        self.bin = Path(directory.name) / "bin"

        self.write("version.properties", "version=1.2.3\n")
        self.write("app/build/outputs/apk/release/app-release.apk", "signed apk")
        self.write("build/release-notes-1.2.3.md", NOTES)
        self.write("scripts/upside_manifest.py", FAKE_MANIFEST_SCRIPT)
        shutil.copy2(RELEASE_SCRIPT, self.root / "scripts/release.sh")
        self.bin.mkdir()
        (self.bin / "gh").write_text(FAKE_GH)
        (self.bin / "gh").chmod(0o755)

        subprocess.run(["git", "init", "-q", "--bare", self.pushed], check=True)
        self.git("init", "-q", "-b", "main")
        self.git("remote", "add", "origin", "https://github.com/owner/yominyan.git")
        self.git("remote", "set-url", "--push", "origin", str(self.pushed))
        self.git("add", "version.properties")
        self.git("commit", "-q", "-m", "Release 1.2.3")
        self.git("tag", "v1.2.3")

    def write(self, name, text):
        path = self.root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)

    def git(self, *args):
        identity = ["-c", "user.name=Test", "-c", "user.email=test@example.com", "-c", "commit.gpgsign=false"]
        subprocess.run(["git", *identity, *args], cwd=self.root, check=True)

    def resume(self, release_exists=False, uploaded_apk_url=APK_LINK):
        environment = os.environ | {
            "PATH": f"{self.bin}:{os.environ['PATH']}",
            "GH_LOG": str(self.gh_log),
            "GH_NOTES": str(self.gh_notes),
            "RELEASE_EXISTS": "yes" if release_exists else "no",
            "UPLOADED_APK_URL": uploaded_apk_url,
        }
        return subprocess.run(
            ["bash", "scripts/release.sh", "--resume"], cwd=self.root, env=environment, text=True, capture_output=True
        )

    def assert_notes_start_with_the_button(self):
        notes = self.gh_notes.read_text()
        self.assertTrue(notes.startswith(f'<a href="{APK_LINK}"><img src="{IMAGE_LINK}" alt="Download APK"'), notes)
        self.assertIn("\n\n> [!WARNING]\n", notes)
        self.assertTrue(notes.endswith("\n\n" + NOTES), notes)

    def test_a_new_release_gets_the_button_above_its_notes(self):
        result = self.resume()

        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("release create v1.2.3 build/yominyan-1.2.3.apk build/update.json", self.gh_log.read_text())
        self.assertEqual(f"yominyan-1.2.3.apk {NOTES}", (self.root / "build/update.json").read_text())
        self.assert_notes_start_with_the_button()

    def test_resuming_an_existing_release_sets_its_notes_again(self):
        result = self.resume(release_exists=True)

        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("release upload v1.2.3 build/yominyan-1.2.3.apk build/update.json", self.gh_log.read_text())
        self.assertNotIn("release create", self.gh_log.read_text())
        self.assert_notes_start_with_the_button()

    def test_fails_when_the_uploaded_apk_has_another_address(self):
        for address in (APK_LINK.replace("1.2.3.apk", "1.2.2.apk"), ""):
            with self.subTest(address=address):
                result = self.resume(uploaded_apk_url=address)

                self.assertNotEqual(0, result.returncode)
                self.assertIn("download button is wrong", result.stderr)
                self.assertNotIn("Published", result.stdout)


if __name__ == "__main__":
    unittest.main()
