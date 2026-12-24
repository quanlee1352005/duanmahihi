"""List icon ids the database uses that have no image in server/game.

    python tools/check_assets.py [--mysql "mysql -uroot"] [--db channro] [--out docs/debug/missing-icons.md]

Reads item_template.icon_id and every icon id in part.DATA, then checks
server/game/resources/normal/image/<zoom>/icon/<id>.png for zoom 1-4.
Exit code 1 when something is missing (so CI can report it).
"""
import argparse
import json
import pathlib
import shlex
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
ICON_DIR = ROOT / "server/game/resources/normal/image"


def query(mysql, db, sql):
    out = subprocess.run(shlex.split(mysql) + ["-N", "--raw", db, "-e", sql],
                         capture_output=True, text=True, encoding="utf-8", check=True).stdout
    return [line for line in out.splitlines() if line.strip()]


def part_icons(rows):
    ids = set()
    for row in rows:
        try:
            data = json.loads(row)
        except ValueError:
            continue
        for entry in data if isinstance(data, list) else []:
            if isinstance(entry, list) and entry:
                ids.add(int(entry[0]))
    return ids


def main():
    sys.stdout.reconfigure(encoding="utf-8")  # Windows console defaults to cp1252
    ap = argparse.ArgumentParser()
    ap.add_argument("--mysql", default="mysql -uroot")
    ap.add_argument("--db", default="channro")
    ap.add_argument("--out", default=str(ROOT / "docs/debug/missing-icons.md"))
    a = ap.parse_args()

    item = {int(x) for x in query(a.mysql, a.db, "SELECT DISTINCT icon_id FROM item_template")}
    part = part_icons(query(a.mysql, a.db, "SELECT DATA FROM part"))
    lines = ["# Icon DB dùng nhưng không có ảnh", "",
             "Sinh bởi `tools/check_assets.py`. Đường dẫn: `server/game/resources/normal/image/<zoom>/icon/<id>.png`.", "",
             "| Zoom | Icon item thiếu | Icon part thiếu |", "|---|---|---|"]
    detail = []
    total = 0
    for zoom in "1234":
        have = {int(p.stem) for p in (ICON_DIR / zoom / "icon").glob("*.png") if p.stem.isdigit()}
        mi, mp = sorted(item - have), sorted(part - have)
        total += len(mi) + len(mp)
        lines.append(f"| x{zoom} | {len(mi)} | {len(mp)} |")
        detail += [f"", f"## x{zoom}", f"", f"Item: {', '.join(map(str, mi)) or '—'}", f"",
                   f"Part: {', '.join(map(str, mp)) or '—'}"]
    pathlib.Path(a.out).write_text("\n".join(lines + detail) + "\n", encoding="utf-8", newline="\n")
    print("\n".join(lines))
    print(f"-> {a.out}")
    return 1 if total else 0


if __name__ == "__main__":
    sys.exit(main())
