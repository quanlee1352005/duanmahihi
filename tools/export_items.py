"""Export item data from the game DB to one Excel file, for reviewing and fixing item stats.

    python tools/export_items.py [--mysql "mysql -uroot"] [--db channro] [--out target/item-export/items.xlsx]

Sheets (each with header filter and frozen first row):
  Items    every item_template row, plus: has icon (x1-x4), shops that sell it
  Types    item TYPE values with count and sample names (the DB has no type names)
  Options  item_option_template (# in NAME is replaced by the param)
  Shop     every shop item: NPC, tab, price, exchange item, options as text
Read-only: only SELECT queries. Nothing leaves this machine.
"""
import argparse
import json
import pathlib
import shlex
import subprocess
import sys

from openpyxl import Workbook

ROOT = pathlib.Path(__file__).resolve().parents[1]
ICON_DIR = ROOT / "server/game/resources/normal/image"
GENDER = {0: "Trái Đất", 1: "Namek", 2: "Xayda", 3: "Chung"}  # 3 = any race (Player.java)


def rows(mysql, db, cols, table, extra=""):
    """Rows as lists, via JSON so tabs/newlines in text cannot break parsing."""
    sql = f"SELECT JSON_ARRAYAGG(JSON_ARRAY({cols})) FROM {table} {extra}"
    out = subprocess.run(shlex.split(mysql) + ["-N", "--raw", db, "-e", sql],
                         capture_output=True, text=True, encoding="utf-8", check=True).stdout.strip()
    return json.loads(out) if out and out != "NULL" else []


def option_text(name, param):
    return name.replace("#", str(param)) if "#" in name else f"{name} {param}"


def sheet(wb, title, header, data):
    ws = wb.create_sheet(title)
    ws.append(header)
    for r in data:
        ws.append(r)
    ws.freeze_panes = "A2"
    ws.auto_filter.ref = ws.dimensions
    for i, h in enumerate(header):
        width = max([len(str(h))] + [len(str(r[i])) for r in data[:500] if r[i] is not None])
        ws.column_dimensions[ws.cell(1, i + 1).column_letter].width = min(max(width + 2, 6), 60)


def main():
    sys.stdout.reconfigure(encoding="utf-8")  # Windows console defaults to cp1252
    ap = argparse.ArgumentParser()
    ap.add_argument("--mysql", default="mysql -uroot")
    ap.add_argument("--db", default="channro")
    ap.add_argument("--out", default=str(ROOT / "target/item-export/items.xlsx"))
    a = ap.parse_args()
    q = lambda *x: rows(a.mysql, a.db, *x)

    items = q("id, TYPE, gender, NAME, description, icon_id, part, is_up_to_up, power_require", "item_template")
    items.sort(key=lambda r: r[0])
    name_of = {r[0]: r[3] for r in items}
    opts = {r[0]: r for r in q("id, NAME, TYPE", "item_option_template")}
    shops = {r[0]: r[1] for r in q("id, npc_id", "shop")}
    tabs = {r[0]: r for r in q("id, shop_id, NAME", "tab_shop")}
    shop_opts = {}
    for sid, oid, param in q("item_shop_id, option_id, param", "item_shop_option"):
        name = opts[oid][1] if oid in opts else f"option {oid}?"
        shop_opts.setdefault(sid, []).append(option_text(name, param))
    shop_rows, sold_in = [], {}
    for sid, tab_id, temp_id, gold, gem, is_new, is_sell, ex_id, ex_qty in q(
            "id, tab_id, temp_id, gold, gem, is_new, is_sell, item_exchange, quantity_exchange", "item_shop"):
        tab = tabs.get(tab_id)
        shop_id = tab[1] if tab else None
        tab_name = str(tab[2]).replace("<>", " ") if tab else f"tab {tab_id} KHÔNG CÓ trong tab_shop"
        shop_rows.append([sid, shop_id, shops.get(shop_id), tab_name, temp_id, name_of.get(temp_id, "?"),
                          gold, gem, is_sell, is_new, name_of.get(ex_id) if ex_id >= 0 else None,
                          ex_qty or None, "; ".join(shop_opts.get(sid, []))])
        sold_in.setdefault(temp_id, set()).add(f"NPC {shops.get(shop_id)} / {tab_name}" if tab else tab_name)

    have = {z: {int(p.stem) for p in (ICON_DIR / z / "icon").glob("*.png") if p.stem.isdigit()} for z in "1234"}
    item_rows = [[i, t, GENDER.get(g, g), n, d, icon, part, up, pw,
                  "chưa gán (-1)" if icon < 0 else "".join(z for z in "1234" if icon in have[z]) or "THIẾU ảnh",
                  "; ".join(sorted(sold_in.get(i, [])))]
                 for i, t, g, n, d, icon, part, up, pw in items]

    types = {}
    for r in items:
        types.setdefault(r[1], []).append(r[3])
    type_rows = [[t, len(ns), ", ".join(ns[:5])] for t, ns in sorted(types.items())]

    wb = Workbook()
    wb.remove(wb.active)
    sheet(wb, "Items", ["id", "type", "hành tinh", "tên", "mô tả", "icon_id", "part", "is_up_to_up",
                        "sức mạnh yêu cầu", "có icon ở zoom", "bán ở"], item_rows)
    sheet(wb, "Types", ["type", "số item", "ví dụ"], type_rows)
    sheet(wb, "Options", ["id", "tên", "type"], sorted(opts.values()))
    sheet(wb, "Shop", ["item_shop id", "shop id", "npc_id", "tab", "item id", "tên item", "vàng", "ngọc",
                       "is_sell", "is_new", "đổi bằng item", "số lượng đổi", "chỉ số"], shop_rows)
    out = pathlib.Path(a.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    wb.save(out)
    print(f"{out}: {len(item_rows)} items, {len(type_rows)} types, {len(opts)} options, {len(shop_rows)} shop rows")


if __name__ == "__main__":
    main()
