#!/usr/bin/env python3
"""把编译好的 APK 发到 GitHub Releases。

用法：
  python3 tools/publish_release.py \
      --repo shileyuan2/menghua --tag v1.2.0 \
      --apk ../梦话-1.2.0.apk \
      --name "梦话 1.2.0" \
      --notes-file ../release-notes-1.2.0.md

Token 读取顺序：--token > 环境变量 GH_TOKEN > ~/.config/menghua/github_token
Token 只需要对目标仓库有 Contents: Read and write 权限。
"""
import argparse
import json
import os
import sys
import time
from pathlib import Path

import requests

API = "https://api.github.com"


def load_token(explicit: str | None) -> str:
    if explicit:
        return explicit.strip()
    if os.environ.get("GH_TOKEN"):
        return os.environ["GH_TOKEN"].strip()
    p = Path.home() / ".config" / "menghua" / "github_token"
    if p.exists():
        return p.read_text().strip()
    sys.exit("缺少 token：设置 GH_TOKEN、传 --token，或写入 ~/.config/menghua/github_token")


def gh(session: requests.Session, method: str, url: str, **kw):
    r = session.request(method, url, timeout=60, **kw)
    if r.status_code >= 400:
        try:
            msg = r.json().get("message")
        except Exception:
            msg = r.text[:300]
        hint = ""
        if r.status_code == 401:
            hint = "（token 无效或已过期）"
        elif r.status_code == 403:
            hint = "（权限不足，或触发了限流）"
        elif r.status_code == 404:
            hint = "（仓库不存在，或 token 无权访问）"
        sys.exit(f"GitHub API {r.status_code} {method} {url}: {msg}{hint}")
    return r


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--repo", required=True, help="owner/repo")
    ap.add_argument("--tag", required=True, help="如 v1.2.0")
    ap.add_argument("--apk", required=True)
    ap.add_argument("--name", default=None)
    ap.add_argument("--notes-file", default=None)
    ap.add_argument("--token", default=None)
    ap.add_argument("--draft", action="store_true")
    args = ap.parse_args()

    apk = Path(args.apk)
    if not apk.is_file():
        sys.exit(f"APK 不存在：{apk}")
    notes = Path(args.notes_file).read_text() if args.notes_file else ""
    release_name = args.name or args.tag

    token = load_token(args.token)
    s = requests.Session()
    s.headers.update({
        "Authorization": f"Bearer {token}",
        "Accept": "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
        "User-Agent": "MenghuaReleaseBot",
    })

    # 1. 身份与仓库检查
    me = gh(s, "GET", f"{API}/user").json()
    print(f"已认证：{me.get('login')}")
    repo = gh(s, "GET", f"{API}/repos/{args.repo}").json()
    if repo.get("private"):
        print("警告：仓库是 private，App 端匿名拉取会 404，更新通道不可用。")

    # 2. 找已有 release
    existing = s.get(f"{API}/repos/{args.repo}/releases/tags/{args.tag}", timeout=60)
    if existing.status_code == 200:
        rel = existing.json()
        print(f"更新已有 Release id={rel['id']}")
        rel = gh(s, "PATCH", f"{API}/repos/{args.repo}/releases/{rel['id']}",
                 json={"name": release_name, "body": notes, "draft": args.draft}).json()
    else:
        rel = gh(s, "POST", f"{API}/repos/{args.repo}/releases", json={
            "tag_name": args.tag,
            "name": release_name,
            "body": notes,
            "draft": args.draft,
            "prerelease": False,
        }).json()
        print(f"创建 Release id={rel['id']}")

    # 3. 同名 asset 先删，避免 422
    for asset in rel.get("assets", []):
        if asset["name"] == apk.name:
            gh(s, "DELETE", f"{API}/repos/{args.repo}/releases/assets/{asset['id']}")
            print(f"删除旧 asset {asset['name']}")
            time.sleep(1)

    # 4. 上传
    upload_url = rel["upload_url"].split("{")[0]
    with apk.open("rb") as f:
        data = f.read()
    r = s.post(
        upload_url,
        params={"name": apk.name},
        headers={"Content-Type": "application/vnd.android.package-archive"},
        data=data,
        timeout=300,
    )
    if r.status_code >= 400:
        sys.exit(f"上传失败 {r.status_code}: {r.text[:300]}")
    asset = r.json()
    print(f"上传完成：{asset['name']} {asset['size']} bytes")
    print(f"下载地址：{asset['browser_download_url']}")

    # 5. 用 App 相同的接口回读验证
    time.sleep(2)
    latest = gh(s, "GET", f"{API}/repos/{args.repo}/releases/latest").json()
    print(f"latest = {latest.get('tag_name')}，assets = {[a['name'] for a in latest.get('assets', [])]}")
    if latest.get("tag_name") != args.tag:
        print("注意：latest 不是刚发的 tag（可能因为它是 draft 或时间戳未更新）。")


if __name__ == "__main__":
    main()
