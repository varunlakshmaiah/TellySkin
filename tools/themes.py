#!/usr/bin/env python3
"""Checks and packs the theme library. Needs only Python 3.9 or newer.

  python3 tools/themes.py check     are all themes complete and ready to share?
  python3 tools/themes.py pack      write each theme to dist/<name>.tvtheme
  python3 tools/themes.py gallery   rewrite the list in themes/README.md

The app's own tests check the rest: every setting, picture sizes, and how each theme looks.
"""
import json, re, struct, sys, zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LICENSES = ("CC0-1.0", "CC-BY-4.0", "CC-BY-SA-4.0")
MAX_PACKED = 3 * 1024 * 1024  # The app takes 12 MB, but everyone who clones the repository gets every theme.
START, END = "<!-- gallery: made by tools/themes.py -->", "<!-- end of gallery -->"


def folders(library):
    return sorted(p for p in library.iterdir() if p.is_dir())


def webp_size(data):
    """Width and height of a WebP picture, or None."""
    if data[:4] != b"RIFF" or data[8:12] != b"WEBP" or len(data) < 30:
        return None
    kind = data[12:16]
    if kind == b"VP8 ":
        w, h = struct.unpack("<HH", data[26:30])
        return w & 0x3FFF, h & 0x3FFF
    if kind == b"VP8L":
        bits = int.from_bytes(data[21:25], "little")
        return (bits & 0x3FFF) + 1, (bits >> 14 & 0x3FFF) + 1
    if kind == b"VP8X":
        return int.from_bytes(data[24:27], "little") + 1, int.from_bytes(data[27:30], "little") + 1
    return None


def read(folder):
    return json.loads((folder / "theme.json").read_text("utf-8"))


def problems(folder):
    """What has to change before this theme can join the library."""
    if not re.fullmatch(r"[a-z0-9]+(-[a-z0-9]+)*", folder.name):
        return ["the folder name may only have small letters, digits and single dashes"]
    try:
        theme = read(folder)
    except FileNotFoundError:
        return ["theme.json is missing"]
    except ValueError as e:
        return [f"theme.json is not valid JSON: {e}"]
    if not isinstance(theme, dict):
        return ["theme.json must hold one object"]
    found = []
    if str(theme.get("id", "")).rsplit(".", 1)[-1] != folder.name:
        found.append(f'"id" must end in ".{folder.name}", like the folder')
    if not str(theme.get("license", "")).startswith(LICENSES):
        found.append(f'"license" must start with one of: {", ".join(LICENSES)}')
    if not isinstance(theme.get("name"), str) or re.search(r"[|<>\[\]\n]", theme["name"]):
        found.append('"name" is missing or has one of | < > [ ]')
    if not (folder / "README.md").is_file():
        found.append("README.md is missing. It says who made each picture and under which licence")
    preview = folder / "preview.webp"
    if not preview.is_file():
        found.append("preview.webp is missing")
    elif webp_size(preview.read_bytes()) != (960, 540):
        found.append("preview.webp must be a WebP picture of 960x540")
    layers = [x for x in theme.get("layers") or [] if isinstance(x, dict)]
    used = {str(x[k]) for x in layers for k in ("src", "plate") if k in x}
    used |= {str(x["src"]) for x in theme.get("wallpapers") or [] if isinstance(x, dict) and "src" in x}
    files = {p.relative_to(folder).as_posix() for p in folder.rglob("*") if not p.is_dir()}
    if any(p.is_symlink() for p in folder.rglob("*")):
        found.append("links to other files are not allowed")
    found += [f"{name} is missing" for name in sorted(used - files)]
    found += [f"{name} is not used by the theme" for name in sorted(files - used - {"theme.json", "preview.webp", "README.md"})]
    if sum((folder / name).stat().st_size for name in files) > MAX_PACKED:
        found.append("the theme is larger than 3 MB. Save its pictures as WebP")
    return found


def pack(folder, out):
    """The same files always give the same bytes."""
    out.mkdir(exist_ok=True)
    target = out / f"{folder.name}.tvtheme"
    with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as z:
        for path in [folder / "theme.json", folder / "preview.webp", *sorted((folder / "images").glob("*"))]:
            z.writestr(zipfile.ZipInfo(path.relative_to(folder).as_posix(), (2026, 1, 1, 0, 0, 0)), path.read_bytes(), zipfile.ZIP_DEFLATED)
    return target


def gallery(library):
    """Two themes to a line, as Markdown."""
    cells = [f"[![{t['name']}]({f.name}/preview.webp)]({f.name})<br>**[{t['name']}]({f.name})**<br>{str(t['license']).split('. ')[0]}"
             for f in folders(library) for t in [read(f)]]
    lines = ["| | |", "|---|---|"] + ["| " + " | ".join((cells[i:i + 2] + [""])[:2]) + " |" for i in range(0, len(cells), 2)]
    return "\n".join(lines)


def with_gallery(library):
    text = (library / "README.md").read_text("utf-8")
    before, rest = text.split(START)
    return before + START + "\n" + gallery(library) + "\n" + END + rest.split(END)[1]


def check(library):
    bad = [f"{folder.name}: {p}" for folder in folders(library) for p in problems(folder)]
    if not bad and with_gallery(library) != (library / "README.md").read_text("utf-8"):
        bad = ["themes/README.md is out of date. Run: python3 tools/themes.py gallery"]
    return bad


def main(command):
    library = ROOT / "themes"
    if command == "gallery":
        (library / "README.md").write_text(with_gallery(library), "utf-8")
        return 0
    if command not in ("check", "pack"):
        print(__doc__)
        return 2
    bad = check(library)
    print("\n".join(bad) or f"{len(folders(library))} themes are ready")
    if not bad and command == "pack":
        for folder in folders(library):
            print(pack(folder, ROOT / "dist").relative_to(ROOT))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) == 2 else ""))
