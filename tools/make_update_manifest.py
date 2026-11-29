#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""根据 APK 生成 update.json（自动计算 sha256 与文件大小）。

用法：
  python3 tools/make_update_manifest.py \
      --apk build/app-debug.apk \
      --apk-url https://your-host.com/menghua/menghua-1.1.0.apk \
      --version-code 2 --version-name 1.1.0 \
      --notes "修复若干问题" \
      --out update.json
"""
import argparse
import hashlib
import json
import os


def sha256(path: str) -> str:
    digest = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--apk", required=True, help="APK 文件路径")
    parser.add_argument("--apk-url", required=True, help="APK 的可下载地址")
    parser.add_argument("--version-code", type=int, required=True)
    parser.add_argument("--version-name", required=True)
    parser.add_argument("--notes", default="包含体验优化与问题修复。")
    parser.add_argument("--mandatory", action="store_true")
    parser.add_argument("--out", default="update.json")
    args = parser.parse_args()

    data = {
        "versionCode": args.version_code,
        "versionName": args.version_name,
        "apkUrl": args.apk_url,
        "sha256": sha256(args.apk),
        "size": os.path.getsize(args.apk),
        "notes": args.notes,
        "mandatory": bool(args.mandatory),
    }
    with open(args.out, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
    print(json.dumps(data, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
