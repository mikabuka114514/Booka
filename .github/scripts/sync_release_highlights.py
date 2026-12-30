#!/usr/bin/env python3
"""为当前发布版本自动写入 release_highlights.json 版本亮点。

优先保留 app/src/main/assets/release_highlights.json 中已有的人工条目；
当前版本不存在条目时，从 release_notes.md（由发布工作流按 Git 提交自动生成）提取条目自动补齐。

用法：
    python3 .github/scripts/sync_release_highlights.py <tag> [notes_file]
示例：
    python3 .github/scripts/sync_release_highlights.py v4.2.4 release_notes.md
"""

import json
import os
import re
import sys

HIGHLIGHTS_PATH = os.path.join("app", "src", "main", "assets", "release_highlights.json")
DEFAULT_NOTES_PATH = "release_notes.md"
MAX_ITEMS = 12
MAX_ITEM_CHARS = 160
NON_APP_SCOPE_RE = re.compile(
    r"^(?:readme|官网|website|license|发布|github|ci)(?:\s*/\s*(?:readme|官网|website|license|发布|github|ci))*\s*[:：]",
    re.I,
)


def normalize_version(tag: str) -> str:
    """v4.2.4 / 4.2.4 / 4.2.4-beta -> 4.2.4，与 App 内 normalizeVersion 保持一致。"""
    value = tag.strip().lstrip("vV")
    return value.split("-", 1)[0].strip()


def clean_bullet(line: str):
    """把 release_notes.md 中的一条 `- ...` 列表项转成应用内亮点文本；非列表项返回 None。"""
    raw = line.strip()
    if not raw.startswith(("- ", "* ", "+ ")):
        return None
    text = raw[2:].strip()
    # 去掉提交尾部的 (`sha`) 标记
    text = re.sub(r"\s*\(`[0-9a-fA-F]{4,40}`\)\s*$", "", text)
    # **scope**: 内容 -> scope：内容
    scoped = re.match(r"^\*\*([^*]+)\*\*\s*[:：]\s*(.+)$", text)
    if scoped:
        text = f"{scoped.group(1).strip()}：{scoped.group(2).strip()}"
    text = text.replace("**", "").replace("__", "").replace("`", "")
    text = re.sub(r"!\[[^\]]*\]\([^)]*\)", "", text)
    text = re.sub(r"\[([^\]]+)\]\([^)]*\)", r"\1", text)
    text = text.strip()
    if not text or text.startswith("完整对比") or text == "---":
        return None
    if NON_APP_SCOPE_RE.match(text):
        return None
    if len(text) > MAX_ITEM_CHARS:
        text = text[:MAX_ITEM_CHARS].rstrip() + "…"
    return text


def parse_items(notes: str):
    items = []
    seen = set()
    for line in notes.splitlines():
        item = clean_bullet(line)
        if not item or item in seen:
            continue
        seen.add(item)
        items.append(item)
        if len(items) >= MAX_ITEMS:
            break
    return items


def main() -> int:
    if len(sys.argv) < 2 or not sys.argv[1].strip():
        print("usage: sync_release_highlights.py <tag> [notes_file]", file=sys.stderr)
        return 2
    tag = sys.argv[1].strip()
    version = normalize_version(tag)
    if not version:
        print(f"invalid release tag: {tag}", file=sys.stderr)
        return 1
    notes_path = sys.argv[2] if len(sys.argv) > 2 else DEFAULT_NOTES_PATH

    notes = ""
    if os.path.exists(notes_path):
        with open(notes_path, "r", encoding="utf-8") as handle:
            notes = handle.read()

    if os.path.exists(HIGHLIGHTS_PATH):
        with open(HIGHLIGHTS_PATH, "r", encoding="utf-8") as handle:
            data = json.load(handle)
    else:
        data = {"releases": []}
    releases = data.setdefault("releases", [])

    for entry in releases:
        if normalize_version(str(entry.get("version", ""))) == version:
            print(f"release_highlights.json already has {version}, keep manual entry")
            return 0

    items = parse_items(notes)
    entry = {
        "version": version,
        "platform": "android",
        "title": f"{version} 版本亮点",
        "summary": "" if items else "本次版本暂无新增提交记录。",
        "items": items,
    }
    releases.insert(0, entry)
    with open(HIGHLIGHTS_PATH, "w", encoding="utf-8", newline="\n") as handle:
        json.dump(data, handle, ensure_ascii=False, indent=2)
        handle.write("\n")
    print(f"generated release_highlights.json entry for {version} with {len(items)} items")
    return 0


if __name__ == "__main__":
    sys.exit(main())