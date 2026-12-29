"""python3 -m unittest discover tools"""
import json, shutil, tempfile, unittest, zipfile
from pathlib import Path
import themes


class ThemesTest(unittest.TestCase):
    def setUp(self):
        self.temp = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.temp)
        self.theme = self.temp / "peacock"
        shutil.copytree(themes.ROOT / "themes/peacock", self.theme)

    def change(self, **new):
        (self.theme / "theme.json").write_text(json.dumps({**themes.read(self.theme), **new}))

    def says(self, text):
        found = themes.problems(self.theme)
        self.assertTrue(any(text in p for p in found), found)

    def test_a_theme_of_the_library_is_good(self):
        self.assertEqual([], themes.problems(self.theme))

    def test_needs_a_known_licence(self):
        self.change(license="All rights reserved")
        self.says("license")

    def test_id_must_match_the_folder(self):
        self.change(id="io.github.asha.other")
        self.says('".peacock"')

    def test_missing_and_unused_pictures(self):
        (self.theme / "images/peacock_fan.webp").rename(self.theme / "images/other.webp")
        self.says("images/peacock_fan.webp is missing")
        self.says("images/other.webp is not used")

    def test_wallpapers_count_as_used(self):
        shutil.copy(self.theme / "images/peacock_fan.webp", self.theme / "images/day.webp")
        self.change(wallpapers=[{"name": "Day", "src": "images/day.webp"}, {"name": "Night", "src": "images/night.webp"}])
        self.assertEqual(["images/night.webp is missing"], themes.problems(self.theme))

    def test_no_other_files(self):
        (self.theme / "run.sh").write_text("x")
        self.says("run.sh is not used")

    def test_no_links_out_of_the_folder(self):
        (self.theme / "images/secret.webp").symlink_to("/etc/hosts")
        self.says("links")

    def test_preview_size(self):
        shutil.copy(self.theme / "images/peacock_fan.webp", self.theme / "preview.webp")
        self.says("960x540")

    def test_broken_json(self):
        (self.theme / "theme.json").write_text("{")
        self.says("not valid JSON")

    def test_a_forgotten_gallery_is_noticed(self):
        (self.temp / "README.md").write_text(themes.START + themes.END)
        self.assertIn("out of date", themes.check(self.temp)[0])

    def test_packing_twice_gives_the_same_file_without_the_readme(self):
        first = themes.pack(self.theme, self.temp / "1").read_bytes()
        second = themes.pack(self.theme, self.temp / "2")
        self.assertEqual(first, second.read_bytes())
        self.assertEqual(["theme.json", "preview.webp", "images/peacock_fan.webp"], zipfile.ZipFile(second).namelist())


if __name__ == "__main__":
    unittest.main()
