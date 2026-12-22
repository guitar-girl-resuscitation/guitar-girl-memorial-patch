"""Render only menu thumbnails in the verified APK's private build directory."""
from collections import defaultdict
import json
from pathlib import Path
import struct

import UnityPy

ATLAS = "Icon_Consume_Atlas_1"
CURRENCY = {
    "icon_chocolate_large": "chocolate", "icon_candy_large": "candy",
    "icon_heart": "ch1_like", "icon_heart_green_large": "ch2_like",
    "icon_note_large": "ch2_note", "icon_Fan_large": "fans",
}


def image_file(image, dest):
    image.thumbnail((144, 144))
    with dest.open("xb") as stream:
        image.save(stream, "PNG")


def atlas_icons(data, out):
    # Pinned Unity 8.0.0 NGUI atlas: top-left rect + border/padding fields.
    texture = UnityPy.load((data / "4eefd3f051835214da5056d5f30d8c03").read_bytes())
    atlas = next(o.read().image for o in texture.objects
                 if o.type.name == "Texture2D" and o.peek_name() == ATLAS)
    metadata = UnityPy.load((data / "49a665cae34c5e344b47643f5f20a96a").read_bytes())
    raw = next(o.get_raw_data() for o in metadata.objects
               if o.type.name == "MonoBehaviour" and o.get_raw_data()[32:52] == ATLAS.encode())
    count, = struct.unpack_from("<I", raw, 64)
    if count != 28:
        raise ValueError("unexpected currency atlas")
    offset = 68
    for _ in range(count):
        length, = struct.unpack_from("<I", raw, offset)
        offset += 4
        name = raw[offset:offset + length].decode()
        offset += (length + 3) & ~3
        x, y, w, h = struct.unpack_from("<4i", raw, offset)
        offset += 48
        if name in CURRENCY:
            if min(x, y) < 0 or min(w, h) <= 0 or x + w > atlas.width or y + h > atlas.height:
                raise ValueError("invalid atlas rectangle")
            image_file(atlas.crop((x, y, x + w, y + h)), out / (CURRENCY[name] + ".png"))


def generate(assets: Path, out: Path):
    source = assets / "AssetBundles/Android/icon"
    out.mkdir(parents=True, exist_ok=False)
    policy = Path(__file__).resolve().parents[1] / "policy/memorial-policy.v1.json"
    groups = defaultdict(dict)
    for item in json.loads(policy.read_text(encoding="utf8"))["legacyItems"]:
        kind, area, num = item["kind"], item["area"], item["id"]
        if kind not in {"music", "costume", "guitar"} or area not in (1, 2):
            raise ValueError("unsupported panel category")
        groups[kind, area][f"icon_{kind}_{num:02d}"] = f"{kind}_{area}_{num}.png"
    for (kind, area), wanted in groups.items():
        bundle = UnityPy.load((source / f"icon_{kind}_area{area}.ab").read_bytes())
        for obj in bundle.objects:
            if obj.type.name != "Texture2D":
                continue
            filename = wanted.get(obj.peek_name().lower())
            if filename:
                image_file(obj.read().image, out / filename)
    atlas_icons(assets / "bin/Data", out)
    expected = set(k + ".png" for k in CURRENCY.values())
    expected.update(name for group in groups.values() for name in group.values())
    missing = expected - {p.name for p in out.iterdir()}
    if missing:
        raise ValueError(f"missing panel icons: {sorted(missing)}")
    print(f"Prepared {len(expected)} local menu thumbnails")


if __name__ == "__main__":
    import argparse
    parser = argparse.ArgumentParser()
    parser.add_argument("assets", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    generate(args.assets, args.output)
