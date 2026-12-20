#!/usr/bin/env python3
"""Download the pinned, synthetic bank-statement PDF corpus for Tally.

Only the Python standard library is required. Every downloaded file is checked
for the PDF magic bytes and its SHA-256 from sources.json before it is kept.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import shutil
import subprocess
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent
UA = "Tally-PDF-Corpus/1.0"


def sha256_of(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def fetch(url: str, dest: Path) -> None:
    """Fetch one URL; fall back to curl when the host Python lacks CA certs."""
    dest.parent.mkdir(parents=True, exist_ok=True)
    part = dest.with_name(dest.name + ".part")
    try:
        request = urllib.request.Request(url, headers={"User-Agent": UA})
        with urllib.request.urlopen(request, timeout=60) as response, part.open("wb") as handle:
            shutil.copyfileobj(response, handle)
    except Exception as first_error:  # pragma: no cover - depends on host SSL setup
        curl = shutil.which("curl") or shutil.which("curl.exe")
        if not curl:
            raise first_error
        subprocess.run(
            [curl, "-fsSL", "--max-time", "60", "-A", UA, "-o", str(part), url],
            check=True,
        )
    if not part.exists() or part.read_bytes()[:5] != b"%PDF-":
        part.unlink(missing_ok=True)
        raise ValueError(f"response is not a PDF: {url}")
    part.replace(dest)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=ROOT / "samples", help="样本输出目录")
    parser.add_argument("--force", action="store_true", help="即使本地文件校验通过也重新下载")
    args = parser.parse_args()

    sources = json.loads((ROOT / "sources.json").read_text(encoding="utf-8"))
    out: Path = args.out.resolve()
    manifest_files = []
    downloaded = skipped = 0
    failures = []
    for corpus in sources["corpora"]:
        for entry in corpus["files"]:
            dest = out / entry["local"]
            expected_hash = entry["sha256"]
            local_ok = (
                dest.exists()
                and dest.read_bytes()[:5] == b"%PDF-"
                and sha256_of(dest) == expected_hash
            )
            if local_ok and not args.force:
                skipped += 1
            else:
                urls = [entry["url"]]
                if entry.get("fallback_url"):
                    urls.append(entry["fallback_url"])
                last_error = None
                for url in urls:
                    try:
                        fetch(url, dest)
                        if sha256_of(dest) != expected_hash:
                            raise ValueError(f"SHA-256 mismatch for {entry['local']}")
                        last_error = None
                        break
                    except Exception as error:  # try fallback URL, then report
                        last_error = error
                if last_error is not None:
                    failures.append({"local": entry["local"], "error": str(last_error)})
                    continue
                downloaded += 1
            manifest_files.append({
                "local": entry["local"],
                "corpus": corpus["id"],
                "repo": corpus["repo"],
                "commit": corpus["commit"],
                "path": entry["path"],
                "url": entry["url"],
                "bytes": dest.stat().st_size,
                "sha256": expected_hash,
                "verified": True,
            })
            print(f"[OK] {entry['local']} ({dest.stat().st_size} bytes)")

    manifest = {
        "description": "由 collect.py 校验的本地样本清单；原始 PDF 位于 samples/，不入库。",
        "corpora": [
            {
                "id": corpus["id"],
                "repo": corpus["repo"],
                "commit": corpus["commit"],
                "license": corpus["license"],
                "provenance": corpus["provenance"],
            }
            for corpus in sources["corpora"]
        ],
        "files": manifest_files,
    }
    out.mkdir(parents=True, exist_ok=True)
    (out / "manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(f"downloaded={downloaded} skipped={skipped} verified={len(manifest_files)} failures={len(failures)}")
    if failures:
        print(json.dumps(failures, ensure_ascii=False, indent=2), file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
