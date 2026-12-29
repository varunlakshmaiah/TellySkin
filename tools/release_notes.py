"""Prints the part of CHANGELOG.md that belongs to one version."""
import pathlib
import sys


def notes(changelog, version):
    lines = changelog.splitlines()
    if f"## {version}" not in lines:
        raise SystemExit(f"CHANGELOG.md has nothing about {version}")
    after = lines[lines.index(f"## {version}") + 1:]
    end = next((i for i, line in enumerate(after) if line.startswith("## ")), len(after))
    text = "\n".join(after[:end]).strip()
    if not text:
        raise SystemExit(f"CHANGELOG.md says nothing about {version}")
    return text


if __name__ == "__main__":
    print(notes((pathlib.Path(__file__).parent.parent / "CHANGELOG.md").read_text(), sys.argv[1]))
