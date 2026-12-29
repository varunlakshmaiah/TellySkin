import pathlib
import re
import unittest

from release_notes import notes

ROOT = pathlib.Path(__file__).parent.parent


class ReleaseNotesTest(unittest.TestCase):
    def test_takes_only_the_asked_version(self):
        text = "# Changelog\n\n## 0.10.0\n\n- new\n\n## 0.1.0\n\n- old\n"
        self.assertEqual("- new", notes(text, "0.10.0"))
        self.assertEqual("- old", notes(text, "0.1.0"))

    def test_refuses_a_version_without_notes(self):
        for text in ("# Changelog\n", "## 0.2.0\n\n## 0.1.0\n- old\n"):
            with self.assertRaises(SystemExit):
                notes(text, "0.2.0")

    def test_the_current_version_has_notes(self):
        version = re.search(r'versionName = "([\d.]+)"', (ROOT / "app/build.gradle.kts").read_text())[1]
        self.assertTrue(notes((ROOT / "CHANGELOG.md").read_text(), version))


if __name__ == "__main__":
    unittest.main()
