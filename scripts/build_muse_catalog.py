#!/usr/bin/env python3
"""Build the bundled MuSe catalog asset from the official catalog snapshot.

Input:  JSON product files ({"data": {...}}), one per product.
Output: android/app/src/main/assets/muse_catalog.json

Usage:
    python3 scripts/build_muse_catalog.py /tmp/opencode/muse/repo/base
"""
import json
import os
import re
import sys

DEFAULT_PREFIX = "77624d5345"
HEX2 = re.compile(r"^[0-9a-fA-F]{2}$")


def norm_prefix(raw):
    if not raw:
        return DEFAULT_PREFIX
    p = re.sub(r"[^0-9a-fA-F]", "", raw).lower()
    return p if p else DEFAULT_PREFIX


def clean_buttons(group):
    out = []
    for b in group.get("Buttons") or []:
        cmd = (b.get("NewCommand") or "").strip()
        if not HEX2.match(cmd):
            continue
        stop = (b.get("StopCommand") or "").strip()
        out.append({
            "name": b.get("Name") or "",
            "cmd": cmd.lower(),
            "stop": stop,
        })
    return out


def clean_groups(groups):
    out = []
    for g in groups or []:
        buttons = clean_buttons(g)
        if not buttons:
            continue
        out.append({
            "name": g.get("Name") or "",
            "special": g.get("Special") or 0,
            "buttons": buttons,
        })
    return out


def main(src_dir):
    templates = {}
    conflicts = []
    products = []
    missing_classic = 0
    bad_command_products = 0

    for fname in sorted(os.listdir(src_dir)):
        if not fname.endswith(".json"):
            continue
        with open(os.path.join(src_dir, fname), encoding="utf-8") as f:
            data = json.load(f).get("data") or {}

        barcode = str(data.get("BarCode") or "").strip()
        if not barcode:
            continue

        title = (data.get("Title") or "").strip()
        name = (data.get("Name") or "").strip()
        model = (data.get("DeviceTitle") or "").strip()
        display = title or name or model or barcode

        classic = data.get("ClassicId") or []
        template_id = 0
        template_name = ""
        groups = []
        if classic:
            first = classic[0]
            template_id = first.get("Id") or 0
            template_name = first.get("Name") or ""
            groups = clean_groups(first.get("Groups"))
            if template_id and not groups:
                groups = []
        else:
            missing_classic += 1

        if not groups:
            # count products whose template has no usable buttons; they fall
            # back to the generic single-channel layout at runtime
            pass

        if template_id:
            fingerprint = json.dumps({
                "name": template_name,
                "groups": groups,
            }, sort_keys=True, ensure_ascii=False)
            prev = templates.get(template_id)
            if prev is None:
                templates[template_id] = {"name": template_name, "groups": groups}
            elif prev["groups"] != groups or prev["name"] != template_name:
                conflicts.append((template_id, barcode))

        funcs = sorted(k for k, v in (data.get("FuncObj") or {}).items() if v)

        products.append({
            "barcode": barcode,
            "title": display,
            "model": model,
            "image": data.get("Pics") or "",
            "prefix": norm_prefix(data.get("BroadcastPrefix")),
            "template": template_id,
            "wireless": data.get("Wireless") or "",
            "bleName": data.get("BleName") or "",
            "funcs": funcs,
        })

    catalog = {"version": 1, "templates": templates, "products": products}

    out_path = os.path.join(
        os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
        "app", "src", "main", "assets", "muse_catalog.json",
    )
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(catalog, f, ensure_ascii=False, separators=(",", ":"))

    print(f"products: {len(products)}")
    print(f"templates: {len(templates)}")
    print(f"products without ClassicId: {missing_classic}")
    print(f"template conflicts (same id, different content): {len(conflicts)}")
    for c in conflicts[:10]:
        print("  conflict:", c)
    print(f"asset: {out_path} ({os.path.getsize(out_path)} bytes)")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "/tmp/opencode/muse/repo/base")