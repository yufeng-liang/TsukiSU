#!/usr/bin/env python3
"""APK 增量更新（差分补丁）的构建端工具。

把 ApkDiffPatch（ziSong/ApkDiffPatch，MIT）的官方命令行工具封装成仓库内统一入口：

- ``normalize``：对未签名的 APK 做规范化（zlib 重压缩、去 data descriptor、
  统一 extra 字段、16 KB 页对齐未压缩 .so）。规范化之后必须用带
  ``--alignment-preserved`` 的 apksigner 签名，否则签完之后 zip 字节又会变，
  补丁就无法逐字节还原出已签名的发布包。
- ``diff`` / ``patch``：生成 / 应用补丁（本地校验用）。
- ``bundle``：给一个新的 APK 和若干旧版 APK 生成补丁 + 更新清单
  ``manager-update-manifest.json``，CI 发布 release / manager-ci 时直接调用。

工具二进制默认缓存在 ``~/.cache/apkdiffpatch/v<版本>/<平台>``，可用环境变量
``APKDIFFPATCH_HOME`` 覆盖；校验 sha256 后解压，避免用到被替换的工具。
"""

import argparse
import hashlib
import json
import os
import re
import shutil
import stat
import subprocess
import sys
import tempfile
import urllib.request
import zipfile
from pathlib import Path
from typing import Dict, List, Optional

APKDIFFPATCH_VERSION = "1.8.1"
MANIFEST_NAME = "manager-update-manifest.json"

# 固定版本的官方发布包 sha256（工具产物会进发布包，绝不能悄悄换版本）。
_TOOL_ZIP_SHA256 = {
    "linux64": "c0ba2d273a702f230ab73340356fdb0f726c07fabf971db2c83067a09dc0fe07",
    "windows64": "664f929800c98db9b84f1f85c7e73125df1cfce321e3771c606883461a4511cd",
}
_TOOL_URL = (
    "https://github.com/sisong/ApkDiffPatch/releases/download/"
    "v{version}/ApkDiffPatch_v{version}_bin_{platform}.zip"
)

# 日志/清单里只放能安全做 URL 路径段的文件名：字母、数字、点、下划线、连字符。
_SAFE_ASSET_RE = re.compile(r"^[A-Za-z0-9._-]+$")
_VERSION_CODE_RE = re.compile(r"_(\d+)(?:-[A-Za-z0-9_-]+)?-release(?:-spoofed)?\.apk$")


class ApkDeltaError(RuntimeError):
    pass


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def _platform_key() -> str:
    if sys.platform.startswith("linux"):
        machine = os.uname().machine.lower()
        if machine in ("x86_64", "amd64"):
            return "linux64"
    if sys.platform == "win32":
        return "windows64"
    raise ApkDeltaError(
        f"当前平台 {sys.platform} 暂未内置 ApkDiffPatch 工具下载地址，请设置 APKDIFFPATCH_HOME 手动放置工具"
    )


def _tool_binary_name(base: str) -> str:
    return f"{base}.exe" if os.name == "nt" else base


def tool_bin_dir() -> Path:
    """返回包含 ApkNormalized / ZipDiff / ZipPatch 的目录，缺失时自动下载。"""
    override = os.environ.get("APKDIFFPATCH_HOME", "").strip()
    if override:
        candidates = [Path(override), Path(override) / "bin", Path(override) / APKDIFFPATCH_VERSION]
        for candidate in candidates:
            if (candidate / _tool_binary_name("ZipDiff")).is_file():
                return candidate
        raise ApkDeltaError(f"APKDIFFPATCH_HOME={override} 下找不到 ZipDiff 可执行文件")

    platform = _platform_key()
    cache_dir = Path.home() / ".cache" / "apkdiffpatch" / f"v{APKDIFFPATCH_VERSION}" / platform
    if _tools_ready(cache_dir):
        return cache_dir

    url = _TOOL_URL.format(version=APKDIFFPATCH_VERSION, platform=platform)
    expected_sha = _TOOL_ZIP_SHA256[platform]
    cache_dir.mkdir(parents=True, exist_ok=True)
    archive = cache_dir / f"ApkDiffPatch_v{APKDIFFPATCH_VERSION}_{platform}.zip"

    print(f"[INFO] 下载 ApkDiffPatch v{APKDIFFPATCH_VERSION} ({platform}) ...", file=sys.stderr)
    request = urllib.request.Request(url, headers={"User-Agent": "TsukiSU-build/1.0"})
    with urllib.request.urlopen(request, timeout=120) as response, archive.open("wb") as out:
        shutil.copyfileobj(response, out)

    actual_sha = sha256_file(archive)
    if actual_sha != expected_sha:
        archive.unlink(missing_ok=True)
        raise ApkDeltaError(
            f"ApkDiffPatch 工具包 sha256 不匹配：期望 {expected_sha}，实际 {actual_sha}"
        )

    with zipfile.ZipFile(archive) as zf:
        for member in zf.infolist():
            name = Path(member.filename)
            if name.is_absolute() or ".." in name.parts:
                raise ApkDeltaError(f"工具包内出现非法路径：{member.filename}")
        zf.extractall(cache_dir)
    # 官方压缩包带一层平台目录（如 windows64/ZipDiff.exe），收拢到 cache_dir 根下。
    nested = cache_dir / platform
    if nested.is_dir() and not _tools_ready(cache_dir):
        for item in nested.iterdir():
            shutil.move(str(item), str(cache_dir / item.name))
        nested.rmdir()
    for base in ("ApkNormalized", "ZipDiff", "ZipPatch"):
        binary = cache_dir / _tool_binary_name(base)
        if not binary.is_file():
            raise ApkDeltaError(f"工具包解压后缺少 {binary.name}")
        if os.name != "nt":
            binary.chmod(binary.stat().st_mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)
    return cache_dir


def _tools_ready(directory: Path) -> bool:
    return all(
        (directory / _tool_binary_name(base)).is_file()
        for base in ("ApkNormalized", "ZipDiff", "ZipPatch")
    )


def _run_tool(base: str, args: List[str]) -> None:
    binary = tool_bin_dir() / _tool_binary_name(base)
    proc = subprocess.run([str(binary), *args], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if proc.returncode != 0:
        output = proc.stdout.strip()
        raise ApkDeltaError(f"{base} 执行失败（exit {proc.returncode}）\n命令: {base} {' '.join(args)}\n{output}")


def normalize_apk(src: Path, dst: Path) -> None:
    """把未签名 APK 规范化成可被增量补丁逐字节还原的输入（之后需 apksigner 签名）。"""
    src, dst = Path(src), Path(dst)
    if not src.is_file():
        raise ApkDeltaError(f"APK 不存在：{src}")
    dst.parent.mkdir(parents=True, exist_ok=True)
    if dst.exists():
        dst.unlink()
    _run_tool("ApkNormalized", [str(src), str(dst), "-ap-16k", "-cl-6", "-q"])
    if not dst.is_file() or dst.stat().st_size == 0:
        raise ApkDeltaError(f"ApkNormalized 没有生成输出：{dst}")


def diff_apk(old_apk: Path, new_apk: Path, out_patch: Path, verbose: bool = False) -> None:
    old_apk, new_apk, out_patch = Path(old_apk), Path(new_apk), Path(out_patch)
    for p in (old_apk, new_apk):
        if not p.is_file():
            raise ApkDeltaError(f"APK 不存在：{p}")
    out_patch.parent.mkdir(parents=True, exist_ok=True)
    if out_patch.exists():
        out_patch.unlink()
    args = [str(old_apk), str(new_apk), str(out_patch)]
    if verbose:
        args.append("-v")
    _run_tool("ZipDiff", args)
    if not out_patch.is_file() or out_patch.stat().st_size == 0:
        raise ApkDeltaError(f"ZipDiff 没有生成补丁：{out_patch}")


def patch_apk(old_apk: Path, patch_file: Path, out_apk: Path) -> None:
    old_apk, patch_file, out_apk = Path(old_apk), Path(patch_file), Path(out_apk)
    if not old_apk.is_file() or not patch_file.is_file():
        raise ApkDeltaError("旧 APK 或补丁文件不存在")
    out_apk.parent.mkdir(parents=True, exist_ok=True)
    if out_apk.exists():
        out_apk.unlink()
    _run_tool("ZipPatch", [str(old_apk), str(patch_file), str(out_apk)])


def parse_version_code(apk_name: str) -> int:
    match = _VERSION_CODE_RE.search(apk_name)
    return int(match.group(1)) if match else 0


def build_bundle(new_apk: Path, base_apks: List[Path], out_dir: Path, skip_failed: bool = False) -> Path:
    """为新 APK 对每个旧版 APK 生成补丁，并写出更新清单；返回清单路径。"""
    new_apk = Path(new_apk).resolve()
    out_dir = Path(out_dir).resolve()
    if not new_apk.is_file():
        raise ApkDeltaError(f"新 APK 不存在：{new_apk}")
    if not new_apk.name.endswith(".apk") or new_apk.name.endswith("-spoofed.apk"):
        raise ApkDeltaError(f"不是可发布的常规 APK 文件名：{new_apk.name}")

    out_dir.mkdir(parents=True, exist_ok=True)
    # 清掉上一次遗留的补丁与清单，避免重复发布时带上旧产物。
    for stale in out_dir.glob("*.apkpatch"):
        stale.unlink()
    manifest_path = out_dir / MANIFEST_NAME
    manifest_path.unlink(missing_ok=True)

    target_sha = sha256_file(new_apk)
    target_size = new_apk.stat().st_size
    entries: List[Dict[str, object]] = []
    seen_base_sha = set()

    for base in base_apks:
        base = Path(base).resolve()
        if not base.is_file():
            if skip_failed:
                print(f"[WARN] 跳过不存在的旧版 APK：{base}", file=sys.stderr)
                continue
            raise ApkDeltaError(f"旧版 APK 不存在：{base}")
        if base.name.endswith("-spoofed.apk"):
            continue
        base_sha = sha256_file(base)
        if base_sha == target_sha or base_sha in seen_base_sha:
            print(f"[INFO] 跳过重复/same APK：{base.name}", file=sys.stderr)
            continue
        seen_base_sha.add(base_sha)

        patch_name = f"manager-patch-{base_sha[:8]}-to-{target_sha[:8]}.apkpatch"
        if not _SAFE_ASSET_RE.match(patch_name):
            raise ApkDeltaError(f"补丁文件名不安全：{patch_name}")
        patch_path = out_dir / patch_name
        try:
            diff_apk(base, new_apk, patch_path)
        except Exception as exc:  # noqa: BLE001
            patch_path.unlink(missing_ok=True)
            if skip_failed:
                print(f"[WARN] 为旧版 {base.name} 生成补丁失败，已跳过：{exc}", file=sys.stderr)
                continue
            raise

        patch_size = patch_path.stat().st_size
        patch_sha = sha256_file(patch_path)
        entries.append({
            "baseSha256": base_sha,
            "baseVersionCode": parse_version_code(base.name),
            "patchAsset": patch_name,
            "patchSha256": patch_sha,
            "patchSize": patch_size,
        })
        print(
            f"[OK] {base.name} -> {new_apk.name}: {patch_size / 1048576:.2f} MB "
            f"({100 * patch_size / target_size:.1f}% of new APK)",
            file=sys.stderr,
        )

    manifest = {
        "schema": 1,
        "generator": f"apkdiffpatch-{APKDIFFPATCH_VERSION}",
        "targetVersionCode": parse_version_code(new_apk.name),
        "targetApkName": new_apk.name,
        "targetApkSize": target_size,
        "targetApkSha256": target_sha,
        "patches": entries,
    }
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"[OK] 清单：{manifest_path}（{len(entries)} 个基线补丁）", file=sys.stderr)
    return manifest_path


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="ApkDiffPatch 增量更新构建工具")
    sub = parser.add_subparsers(dest="command", required=True)

    p_norm = sub.add_parser("normalize", help="规范化未签名 APK（供 apksigner --alignment-preserved 签名）")
    p_norm.add_argument("src")
    p_norm.add_argument("dst")

    p_diff = sub.add_parser("diff", help="生成 old -> new 的补丁")
    p_diff.add_argument("old")
    p_diff.add_argument("new")
    p_diff.add_argument("out")

    p_patch = sub.add_parser("patch", help="应用补丁（本地校验）")
    p_patch.add_argument("old")
    p_patch.add_argument("patch")
    p_patch.add_argument("out")

    p_bundle = sub.add_parser("bundle", help="生成多个基线的补丁与 update-manifest")
    p_bundle.add_argument("--new-apk", required=True)
    p_bundle.add_argument("--base-apk", action="append", default=[], help="旧版 APK，可重复指定")
    p_bundle.add_argument("--out-dir", required=True)
    p_bundle.add_argument("--skip-failed", action="store_true", help="某个旧版生成补丁失败时跳过，不中断")

    return parser


def main() -> int:
    args = build_parser().parse_args()
    try:
        if args.command == "normalize":
            normalize_apk(Path(args.src), Path(args.dst))
        elif args.command == "diff":
            diff_apk(Path(args.old), Path(args.new), Path(args.out))
        elif args.command == "patch":
            patch_apk(Path(args.old), Path(args.patch), Path(args.out))
        elif args.command == "bundle":
            build_bundle(
                new_apk=Path(args.new_apk),
                base_apks=[Path(p) for p in args.base_apk],
                out_dir=Path(args.out_dir),
                skip_failed=args.skip_failed,
            )
        return 0
    except Exception as exc:  # noqa: BLE001
        print(f"[ERROR] {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
