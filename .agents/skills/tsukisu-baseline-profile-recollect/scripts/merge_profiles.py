#!/usr/bin/env python3
"""合并多份 Android Baseline Profile（不同主题各采一轮）。

用法：
  python merge_profiles.py --out-dir <app/src/release/generated/baselineProfiles> \
      --baseline <miuix-baseline-prof.txt> <material-baseline-prof.txt> \
      --startup <miuix-startup-prof.txt> <material-startup-prof.txt>

规则：
- 每行格式为 `<flags><rule>`，flags 是 H/S/P 子集，rule 以 L 开头（类描述符或方法规则）。
- 同一 rule 出现在多份文件时 flags 取并集，按 H、S、P 顺序输出。
- baseline-prof.txt 保留全部规则。
- startup-prof.txt 只保留 flags 含 S 的规则，以及纯类规则（形如 L...;，没有 -> 方法部分）。
- 输出按整行字典序（UTF-8/ASCII 码点序）排序，并校验无重复规则。
"""

import argparse
import os
import re
import sys

LINE_RE = re.compile(r"^([A-Z]*)(L.*)$")
CLASS_RULE_RE = re.compile(r"^L[^;]+;$")
FLAG_ORDER = "HSP"


def read_lines(path: str) -> list[str]:
    with open(path, "r", encoding="utf-8") as f:
        return [line.rstrip("\r\n") for line in f if line.strip()]


def merge_rule_files(paths: list[str]) -> list[str]:
    merged: dict[str, set[str]] = {}
    for path in paths:
        for line in read_lines(path):
            m = LINE_RE.match(line)
            if not m:
                raise ValueError(f"无法识别的规则行（{path}）：{line[:120]}")
            flags, rule = m.group(1), m.group(2)
            unknown = set(flags) - set(FLAG_ORDER)
            if unknown:
                raise ValueError(f"未知 flags {flags!r}（{path}）：{line[:120]}")
            merged.setdefault(rule, set()).update(flags)
    out = []
    for rule, flags in merged.items():
        prefix = "".join(c for c in FLAG_ORDER if c in flags)
        out.append(prefix + rule)
    out.sort()
    return out


def filter_startup(lines: list[str]) -> list[str]:
    out = []
    for line in lines:
        m = LINE_RE.match(line)
        assert m
        flags, rule = m.group(1), m.group(2)
        if "S" in flags or CLASS_RULE_RE.fullmatch(rule):
            out.append(line)
    return out


def validate(lines: list[str], name: str) -> None:
    rules = []
    for line in lines:
        m = LINE_RE.match(line)
        if not m:
            raise ValueError(f"{name}: 非法规则行 {line[:120]}")
        rules.append(m.group(2))
    if len(rules) != len(set(rules)):
        raise ValueError(f"{name}: 存在重复规则")
    if lines != sorted(lines):
        raise ValueError(f"{name}: 未按字典序排序")


def write_lines(path: str, lines: list[str]) -> None:
    os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines) + "\n")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out-dir", required=True, help="输出目录（管理器 app/src/release/generated/baselineProfiles）")
    parser.add_argument("--baseline", nargs="+", required=True, help="各主题的 baseline-prof.txt 文件")
    parser.add_argument("--startup", nargs="+", required=True, help="各主题的 startup-prof.txt 文件")
    args = parser.parse_args()

    baseline = merge_rule_files(args.baseline)
    startup = filter_startup(merge_rule_files(args.startup))
    validate(baseline, "baseline")
    validate(startup, "startup")

    write_lines(os.path.join(args.out_dir, "baseline-prof.txt"), baseline)
    write_lines(os.path.join(args.out_dir, "startup-prof.txt"), startup)
    print(f"baseline-prof.txt: {len(baseline)} 条规则")
    print(f"startup-prof.txt: {len(startup)} 条规则")
    print(f"已写入: {os.path.abspath(args.out_dir)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())