#!/usr/bin/env bash
# 管理器 APP 的三条静态护栏。
#
# 只读源码、不编译、不跑 Gradle —— 本机资源留给真机构建，这里守的是「改坏了但能编译」的那类问题。
#
#   1. 代码里引用的每个 R.string.X 都必须在 values 与 values-zh-rCN 里存在
#      （漏一条就是一处永远显示成 "@1234567" 或英文原文的文案）。
#   2. *Miuix.kt 不得 import androidx.compose.material3 —— Miuix 侧必须自成一套。
#   3. *Material.kt 不得 import top.yukonga.miuix —— 只有下面 ALLOW_MATERIAL_MIUIX
#      里列出的接缝文件例外（模糊图元与导航手势桥，刻意的跨层复用）。
#
# 失败退出码 1，全部通过退出 0。

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
SRC="$ROOT/manager/app/src/main/java"
RES="$ROOT/manager/app/src/main/res"

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

fail=0
report() { printf '%s\n' "$*"; }

# ---------------------------------------------------------------------------
# 1. 字符串键：代码引用 ⊆ values ∪ values-zh-rCN
#
# 两个合法例外，两条都核过：
#   app_name                       由 manager/app/build.gradle.kts 的 resValue 生成，不在 XML 里
#   module_update_progress_percent 是 translatable="false" 的格式串，只在 values 里出现
# ---------------------------------------------------------------------------
EXEMPT=(app_name module_update_progress_percent)

collect_keys() { # $1 = res 语言目录
    # 不用 find|xargs：Git-bash 的 xargs 在超长参数表上会直接 abort，而 CI 是 Linux、
    # 本地是 Windows，两边都要能跑。grep -r 两个平台都稳。
    grep -rhoE 'name="[A-Za-z0-9_]+"' --include='*.xml' "$1" \
        | sed -E 's/name="([^"]+)"/\1/' \
        | sort -u
}

collect_refs() {
    # 先把 `android.R.string.x` 与 `R.string.x` 一起抓出来，再把系统键剔掉：
    # 系统键（android.R.string.ok / dialog_alert_title 等）不在本工程的 res 里，
    # 却大量用在对话框按钮上，不排除就会误报。
    grep -rhoE '(android\.)?R\.string\.[A-Za-z0-9_]+' "$SRC" \
        | grep -v '^android\.R\.string\.' \
        | sed -E 's/.*R\.string\.//' \
        | sort -u
}

collect_keys "$RES/values" > "$TMP/keys.en"
collect_keys "$RES/values-zh-rCN" > "$TMP/keys.zh"
collect_refs > "$TMP/refs"

printf '%s\n' "${EXEMPT[@]}" | sort -u > "$TMP/exempt"

for lang in en zh; do
    comm -23 "$TMP/refs" "$TMP/keys.$lang" | comm -23 - "$TMP/exempt" > "$TMP/missing.$lang"
    if [ -s "$TMP/missing.$lang" ]; then
        report "✗ 以下字符串键在 values-$lang 里缺失（代码已引用，运行时会显示成裸数字或回退英文）："
        sed 's/^/    /' "$TMP/missing.$lang"
        fail=1
    fi
done

# ---------------------------------------------------------------------------
# 2. Miuix 分支零 material3 组件
# ---------------------------------------------------------------------------
if grep -rn --include='*Miuix.kt' -E '^import androidx\.compose\.material3' "$SRC" > "$TMP/m3" 2>/dev/null; then
    report "✗ *Miuix.kt 里出现了 material3 组件（Miuix 侧必须用 miuix 控件，图标请用 MiuixIcons.Symbol）："
    sed 's/^/    /' "$TMP/m3"
    fail=1
fi

# ---------------------------------------------------------------------------
# 3. Material 分支零 miuix，例外文件在这里登记
#
#   AiChatMaterial.kt          复用 miuix blur 图元做毛玻璃（真做纯 M3 实现要自绘 shader）
#   BottomBarMaterial.kt       复用 blur + 一处 isRuntimeShaderSupported 能力判断
#   DynamicManagersMaterial.kt 复用 miuix 的窗口导航手势桥
#   ModuleMaterial.kt          同上，模块页的手势返回
#
# 新增例外必须有上面这种量级的理由，加进这份清单时顺带把原因写在此处。
ALLOW_MATERIAL_MIUIX="AiChatMaterial.kt BottomBarMaterial.kt DynamicManagersMaterial.kt ModuleMaterial.kt"

grep -rn --include='*Material.kt' -E '^import top\.yukonga\.miuix' "$SRC" > "$TMP/miuix_in_material" 2>/dev/null || true
while IFS= read -r hit; do
    [ -n "$hit" ] || continue
    file="$(basename "${hit%%:*}")"
    case " $ALLOW_MATERIAL_MIUIX " in
        *" $file "*)
            ;;
        *)
            report "✗ Material 分支引用了 miuix（未在例外清单里）：$hit"
            fail=1
            ;;
    esac
done < "$TMP/miuix_in_material"

# ---------------------------------------------------------------------------
if [ "$fail" -ne 0 ]; then
    report ""
    report "护栏未通过。上面对应文件/行号；字符串键缺失请补进 values 与 values-zh-rCN 两套 XML。"
    exit 1
fi

report "✓ 三条护栏全部通过：字符串键可解析、Miuix 无 material3、Material 无未登记的 miuix 依赖。"
