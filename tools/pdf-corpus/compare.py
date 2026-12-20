#!/usr/bin/env python3
"""Compare a Tally PDF corpus probe report with the pinned bean-sieve truth."""

from __future__ import annotations

import argparse
import json
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent
CURRENCY_SYMBOL = {"CNY": "¥", "HKD": "HK$", "USD": "$", "EUR": "€", "JPY": "¥"}


def normalize_probe(entry: dict) -> list[dict]:
    rows = []
    for tx in entry.get("transactions", []):
        rows.append({
            "date": tx["date"][:10],
            "time": tx["date"][11:19] or None,
            "amount": round(float(tx["amount"]), 2),
            "direction": "income" if int(tx["type"]) == 1 else "expense",
            "currency_symbol": tx.get("currency", ""),
            "note": tx.get("note", ""),
        })
    return rows


def key(tx: dict, with_direction: bool = True) -> tuple:
    base = (tx["date"], tx["amount"])
    return base + (tx["direction"],) if with_direction else base


def compare(cases: list[dict], probe_by_local: dict[str, dict]) -> dict:
    case_rows = []
    totals = {
        "fixtures": 0,
        "predicted": 0,
        "expected": 0,
        "count_exact_fixtures": 0,
        "date_amount_pairs": 0,
        "exact_core_pairs": 0,
        "direction_errors_on_date_amount_pair": 0,
        "time_matched": 0,
        "time_expected": 0,
    }
    direction_errors = []
    for case in cases:
        local = case["file"]
        entry = probe_by_local.get(local)
        if entry is None:
            continue
        totals["fixtures"] += 1
        expected = case["transactions"]
        predicted = normalize_probe(entry)
        totals["predicted"] += len(predicted)
        totals["expected"] += len(expected)
        count_exact = len(predicted) == len(expected)
        totals["count_exact_fixtures"] += int(count_exact)

        expected_by_date_amount = defaultdict(Counter)
        predicted_by_date_amount = defaultdict(Counter)
        for tx in expected:
            expected_by_date_amount[key(tx, False)][tx["direction"]] += 1
        for tx in predicted:
            predicted_by_date_amount[key(tx, False)][tx["direction"]] += 1

        date_amount_pairs = 0
        exact_core_pairs = 0
        direction_errors_here = 0
        for k, exp_dirs in expected_by_date_amount.items():
            pred_dirs = predicted_by_date_amount.get(k, Counter())
            directional_pairs = sum(min(exp_dirs[d], pred_dirs[d]) for d in ("income", "expense"))
            pairs = min(sum(exp_dirs.values()), sum(pred_dirs.values()))
            date_amount_pairs += pairs
            exact_core_pairs += directional_pairs
            if pairs > directional_pairs:
                direction_errors_here += pairs - directional_pairs
                direction_errors.append({
                    "file": local, "date": k[0], "amount": k[1],
                    "expected": dict(exp_dirs), "predicted": dict(pred_dirs),
                })

        # Time accuracy only for rows with a known reference time and a core match.
        expected_times = {(t["date"], t["amount"], t["direction"]): t["time"]
                          for t in expected if t.get("time")}
        predicted_rows = Counter(key(t) for t in predicted)
        time_matched = time_expected = 0
        for k, expected_time in expected_times.items():
            if predicted_rows[k] > 0:
                time_expected += 1
                # Find the predicted row with the same core key and compare local HH:mm:ss.
                for p in predicted:
                    if key(p) == k and p["time"] == expected_time:
                        time_matched += 1
                        break
        totals["date_amount_pairs"] += date_amount_pairs
        totals["exact_core_pairs"] += exact_core_pairs
        totals["direction_errors_on_date_amount_pair"] += direction_errors_here
        totals["time_matched"] += time_matched
        totals["time_expected"] += time_expected
        expected_currency_symbols = {CURRENCY_SYMBOL.get(t["currency"], "?") for t in expected}
        case_rows.append({
            "file": local,
            "provider": case.get("provider"),
            "status": entry.get("status"),
            "predicted": len(predicted),
            "expected": len(expected),
            "count_exact": count_exact,
            "date_amount_pairs": date_amount_pairs,
            "exact_core_pairs": exact_core_pairs,
            "direction_errors": direction_errors_here,
            "time_matched": time_matched,
            "time_expected": time_expected,
            "bank_name": entry.get("bankName"),
            "account_hint": entry.get("accountHint"),
            "currency_symbol": entry.get("currencySymbol"),
            "expected_currency_symbol": next(iter(expected_currency_symbols))
            if len(expected_currency_symbols) == 1 else "mixed",
            "warnings": entry.get("warnings", []),
        })
    totals["exact_core_precision"] = (
        round(totals["exact_core_pairs"] / totals["predicted"], 4) if totals["predicted"] else 0
    )
    totals["exact_core_recall"] = (
        round(totals["exact_core_pairs"] / totals["expected"], 4) if totals["expected"] else 0
    )
    return {"metrics": totals, "cases": case_rows, "direction_errors": direction_errors}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--probe", type=Path, required=True)
    parser.add_argument("--expected", type=Path, default=ROOT / "expected.json")
    parser.add_argument("--json-out", type=Path)
    parser.add_argument("--md-out", type=Path)
    args = parser.parse_args()

    cases = json.loads(args.expected.read_text(encoding="utf-8"))["cases"]
    probe = json.loads(args.probe.read_text(encoding="utf-8"))
    probe_by_local = {entry["file"].replace("\\", "/"): entry for entry in probe}
    result = compare(cases, probe_by_local)
    text = json.dumps(result, ensure_ascii=False, indent=2)
    print(text)
    if args.json_out:
        args.json_out.parent.mkdir(parents=True, exist_ok=True)
        args.json_out.write_text(text + "\n", encoding="utf-8")
    if args.md_out:
        lines = [
            "| 样本 | 预测笔数 | 真值笔数 | 笔数正确 | 日期+金额配对 | 核心字段完全一致 | 方向错误 | 时间一致 |",
            "| --- | ---: | ---: | :---: | ---: | ---: | ---: | ---: |",
        ]
        for row in result["cases"]:
            lines.append(
                f"| {row['file'].split('/')[-1]} | {row['predicted']} | {row['expected']} | "
                f"{'是' if row['count_exact'] else '否'} | {row['date_amount_pairs']} | "
                f"{row['exact_core_pairs']} | {row['direction_errors']} | "
                f"{row['time_matched']}/{row['time_expected']} |"
            )
        args.md_out.parent.mkdir(parents=True, exist_ok=True)
        args.md_out.write_text("\n".join(lines) + "\n", encoding="utf-8")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
