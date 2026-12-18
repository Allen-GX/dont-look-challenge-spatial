"""Build dontlook.json from a UTF-8 gallery CSV. No third-party modules required."""
import argparse
import csv
import hashlib
import json
import math
from pathlib import Path
import re
import struct


def dimensions(path):
    with path.open("rb") as f:
        header = f.read(24)
        if path.suffix.lower() == ".png":
            assert_format(header[:8] == b"\x89PNG\r\n\x1a\n" and header[12:16] == b"IHDR")
            return struct.unpack(">II", header[16:24])
        assert_format(header[:2] == b"\xff\xd8")
        f.seek(2)
        while f.tell() < path.stat().st_size:
            assert_format(f.read(1) == b"\xff")
            marker = f.read(1)
            while marker == b"\xff":
                marker = f.read(1)
            size = int.from_bytes(f.read(2), "big")
            assert_format(size >= 2)
            if marker in (b"\xc0", b"\xc1", b"\xc2"):
                f.read(1)
                height, width = struct.unpack(">HH", f.read(4))
                return width, height
            f.seek(size - 2, 1)
    raise ValueError("无法读取图片尺寸")


def assert_format(ok):
    if not ok:
        raise ValueError("图片格式或尺寸不符合规范")


def safe_title(value):
    if not (1 <= len(value.encode("utf-16-le")) // 2 <= 24 and value.strip() == value
            and not re.search(r"[\x00-\x1f\x7f-\x9f\u202a-\u202e\u2066-\u2069]", value)):
        raise ValueError("请使用 1 至 24 字的可读标题")
    return value


def build(rows, root, name, titles):
    levels = {}
    weights = {}
    for line, row in enumerate(rows, 1):
        if not row or row[0].startswith("#"):
            continue
        try:
            ident, path, ratio, *coords = row
            if not re.fullmatch("[A-Za-z0-9][A-Za-z0-9_-]{0,39}", ident):
                raise ValueError("关卡 ID 无效")
            ratio = ratio.replace("x", ":")
            if ratio not in ("16:9", "9:16", "3:4"):
                raise ValueError("比例无效")
            if (not 5 <= len(path) <= 200 or
                    any(not re.fullmatch("[A-Za-z0-9_-][A-Za-z0-9_.-]{0,99}", part) for part in path.split("/")) or
                    Path(path).suffix.lower() not in (".jpg", ".jpeg", ".png")):
                raise ValueError("请使用相对图片路径")
            file = (root / path).resolve()
            if root not in file.parents or not file.is_file() or file.stat().st_size > 5 * 1024**2:
                raise ValueError("图片不可用或超过 5 MiB")
            w, h = dimensions(file)
            a, b = map(int, ratio.split(":"))
            assert_format(360 <= min(w, h) and max(w, h) <= 4608 and w * h <= 12000000 and
                          abs(w / h / (a / b) - 1) < .006)
            if len(coords) % 4 or not 4 <= len(coords) <= 32:
                raise ValueError("每张图应有 1 到 8 个区域，每个区域 4 个数字")
            zones = []
            for i in range(0, len(coords), 4):
                x, y, width, height = map(float, coords[i:i + 4])
                if not (all(map(math.isfinite, (x, y, width, height))) and
                        0 < width <= 1 and 0 < height <= 1 and
                        width/2-.0001 <= x <= 1-width/2+.0001 and height/2-.0001 <= y <= 1-height/2+.0001):
                    raise ValueError("区域超出画面")
                zones.append([x, y, width, height])
            digest = hashlib.sha256(file.read_bytes()).hexdigest()
            photos = levels.setdefault(ident, {
                "id": ident, "name": safe_title(titles.get(ident, "第 " + ident + " 关")), "photos": []
            })["photos"]
            if any(p["sha256"] == digest for p in photos):
                raise ValueError("同一关内不可重复使用同一张图片")
            if photos and (photos[0]["ratio"] == "3:4") != (ratio == "3:4"):
                raise ValueError("3:4 与其他比例需分开成关")
            photos.append({"path": path, "ratio": ratio, "sha256": digest, "zones": zones})
            weights[ident] = weights.get(ident, 0) + file.stat().st_size
        except (OSError, ValueError, struct.error) as exc:
            raise ValueError(f"第 {line} 行 {exc}") from exc
    if not 1 <= len(levels) <= 12:
        raise ValueError("清单应包含 1 到 12 关")
    for ident, level in levels.items():
        if not 20 <= len(level["photos"]) <= 60 or weights[ident] > 120 * 1024**2:
            raise ValueError(f"关卡 {ident} 需包含 20 到 60 张图片且总计不超过 120 MiB")
    return {"version": 1, "name": safe_title(name), "levels": list(levels.values())}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="制作不要看挑战在线关卡清单")
    parser.add_argument("csv", type=Path)
    parser.add_argument("--name", required=True)
    parser.add_argument("--title", action="append", default=[], metavar="ID=关名")
    parser.add_argument("--out", type=Path, default=Path("dontlook.json"))
    args = parser.parse_args()
    try:
        with args.csv.open(encoding="utf-8-sig", newline="") as source:
            data = build(csv.reader(source), args.out.resolve().parent, args.name,
                         dict(pair.split("=", 1) for pair in args.title))
        raw = (json.dumps(data, ensure_ascii=False, separators=(",", ":")) + "\n").encode()
        if len(raw) > 512 * 1024:
            raise ValueError("清单超过 512 KiB")
        args.out.write_bytes(raw)
        print(f"{args.out}  {len(data['levels'])} 关，{sum(len(r['photos']) for r in data['levels'])} 张")
    except (OSError, ValueError) as error:
        parser.error(str(error))
