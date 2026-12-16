# -*- coding: utf-8 -*-
"""TsukiSU 管理器 App 图标生成器（月牙）。

单一真值源：所有形状都由下面的几何参数算出路径，再输出：
  - res/drawable/ic_launcher_foreground.xml       （自适应图标前景：只有月牙）
  - res/drawable/ic_launcher_monochrome.xml       （系统主题单色剪影：只有月牙）
  - res/drawable/ic_launcher_background.xml       （夜空径向渐变，无星星）
  - res/drawable/ic_launcher_splash_foreground.xml（启动页专用前景：月牙 + 四周星点）
  - res/animator/anim_splash_main.xml / anim_splash_star_*.xml
  - 旧版 launcher 兜底位图 mipmap-*/ic_launcher*.webp、ic_launcher-playstore.png（需要 Pillow）

用法：
  python tools/generate_app_icon.py            # 只在 tools/dist/icon-preview 生成预览 HTML/SVG，不动 res
  python tools/generate_app_icon.py --render   # 额外调用本机 Chrome/Edge 把预览页截成 PNG
  python tools/generate_app_icon.py --write    # 写入 res 资源（矢量 + 动画 XML）
"""
from __future__ import annotations

import argparse
import math
import subprocess
from pathlib import Path

# --------------------------------------------------------------------------
# 可调参数（改这里，然后重跑脚本）
# --------------------------------------------------------------------------
VIEW = 512  # 画布 512×512，对应 108dp 自适应图标画布

# 配色
BG_CENTER = "#242C68"
BG_EDGE = "#0C1026"
MOON_COLOR = "#FFE8A3"
STAR_COLOR = "#FFFFFF"
SYS_SPLASH_BG = "#141A44"  # 系统 Splash 的纯色背景（与全屏启动页的夜空渐变相近）

# 月牙：外圆减内圆；内圆只向右平移（缺口水平朝右，不旋转）
MOON_CX, MOON_CY, MOON_R = 278.0, 256.0, 138.0   # 外圆
CUT_DX = 56.0                                    # 内圆向右偏移
CUT_R = 112.0                                    # 内圆半径（厚度 = R + dx - r）
CUT_CX, CUT_CY = MOON_CX + CUT_DX, MOON_CY

# 桌面图标里的月牙整体缩放（围绕画布中心 256,256）：0.86 让月牙离图标边框留出约 10% 的呼吸空间
ICON_MOON_SCALE = 0.86

# 系统启动页（Android 12+ SplashScreen）只能用「居中图标 + 纯色背景」，
# 可见区域是半径 ≈171 的圆（512 画布），所以系统层只放缩小的月牙，不放星星。
SPLASH_MOON_SCALE = 0.80

# 动画时间常量统一放这里，Compose 全屏启动页（SplashScreen.kt）使用同一套参数
ANIM_MOON_HOLD = 100         # 全屏页起始月牙在系统落点停留的时长（避免切层瞬间立刻动起来）
ANIM_MAIN_DURATION = 420
ANIM_STAR_FIRST_DELAY = ANIM_MOON_HOLD + 70   # 第一颗星的起始延迟（与月牙起飞同步，晚 70ms）
ANIM_STAR_STAGGER = 65       # 相邻星的延迟间隔
ANIM_STAR_DURATION = 250     # 单颗星「弹出 → 回缩 → 再闪 → 定住」的时长

# 星点闪烁关键帧（fraction, 缩放）；四角星芒另有 rotation 关键帧
SPARKLE_SCALE_KEYS = [(0.0, 0.0), (0.38, 1.22), (0.58, 0.84), (0.76, 1.12), (0.90, 0.96), (1.0, 1.0)]
SPARKLE_ROT_KEYS = [(0.0, -40.0), (0.38, -12.0), (0.58, 4.0), (0.76, -2.0), (0.90, 1.0), (1.0, 0.0)]
DOT_SCALE_KEYS = [(0.0, 0.0), (0.32, 1.25), (0.55, 0.55), (0.74, 1.12), (0.88, 0.90), (1.0, 1.0)]

# ---- 全屏沉浸启动页（Compose）坐标系：以 390×844 的手机屏幕为基准 ----
# 月牙外圆半径 = min(W,H) * MOON_R_FRAC；外圆圆心在屏幕水平中心右偏 0.1594R（与图标同比例）
FS_W, FS_H = 390.0, 844.0
FS_MOON_R_FRAC = 0.22          # 月牙外圆半径占屏幕短边的比例
FS_MOON_CY_FRAC = 0.40         # 外圆圆心在屏幕高度的位置
FS_MOON_DX_FRAC = 0.1594       # 外圆圆心相对屏幕水平中心右偏（单位 R）
FS_CUT_DX = 56.0 / 138.0       # 内圆右偏 / 外圆半径
FS_CUT_R = 112.0 / 138.0       # 内圆半径 / 外圆半径


def fs_moon_geom(w=FS_W, h=FS_H):
    r = min(w, h) * FS_MOON_R_FRAC
    return (w / 2 + FS_MOON_DX_FRAC * r, h * FS_MOON_CY_FRAC), r


# 全屏星点：(x 比例, y 比例, 种类, 相对月牙半径 R 的尺寸, 透明度)
# 前 6 颗撒在整个屏幕（含四角），第 7 颗（大星芒）贴着月牙缺口放，位置由月牙几何推出
FS_STARS = [
    (0.14, 0.17, "sparkle", 0.120, 0.95),   # 左上角
    (0.86, 0.125, "dot", 0.074, 0.92),      # 右上角
    (0.15, 0.76, "sparkle", 0.090, 0.85),   # 左下角
    (0.095, 0.685, "dot", 0.050, 0.80),     # 左下角偏内（与左下星芒成对）
    (0.865, 0.80, "dot", 0.056, 0.80),      # 右下角
    (0.70, 0.86, "dot", 0.045, 0.70),       # 底部偏右
]
FS_BIG_SPARKLE = (0.855, -0.054, "sparkle", 0.155, 1.00)  # 相对月牙外圆圆心 (dx*R, dy*R)


def fs_stars_abs(w=FS_W, h=FS_H):
    """把 FS_STARS 换算成屏幕像素坐标：(x, y, kind, size, alpha)，共 7 颗（最后是缺口里的大星芒）。"""
    (mx, my), r = fs_moon_geom(w, h)
    out = [(fx * w, fy * h, kind, sz * r, a) for fx, fy, kind, sz, a in FS_STARS]
    bx, by, bkind, bsz, ba = FS_BIG_SPARKLE
    out.append((mx + bx * r, my + by * r, bkind, bsz * r, ba))
    return out

# --------------------------------------------------------------------------
# 几何计算
# --------------------------------------------------------------------------


def _norm_deg(a: float) -> float:
    return a % 360.0


def _ang(center, pt) -> float:
    """点相对圆心的角度（度；屏幕坐标 y 向下，角度增大=顺时针）。"""
    return math.degrees(math.atan2(pt[1] - center[1], pt[0] - center[0]))


def _pt(center, r, deg):
    rad = math.radians(deg)
    return (center[0] + r * math.cos(rad), center[1] + r * math.sin(rad))


def _dist(a, b) -> float:
    return math.hypot(a[0] - b[0], a[1] - b[1])


def crescent_path(o, R, c, r):
    """两圆相减得到月牙：外圆在外侧的那段弧 + 内圆在外圆内的那段弧。"""
    d = _dist(o, c)
    if not (abs(R - r) < d < R + r):
        raise ValueError("两圆不相交，无法构出月牙")
    a = (d * d + R * R - r * r) / (2 * d)
    h = math.sqrt(max(R * R - a * a, 0.0))
    ux, uy = (c[0] - o[0]) / d, (c[1] - o[1]) / d
    px, py = o[0] + a * ux, o[1] + a * uy
    p1 = (px + h * (-uy), py + h * ux)   # 下方交点（先画）
    p2 = (px - h * (-uy), py - h * ux)   # 上方交点

    # 外圆弧：P1 → P2，挑中点落在内圆外的那一侧
    t1, t2 = _ang(o, p1), _ang(o, p2)
    s = 1
    span = _norm_deg(t2 - t1)
    if _dist(_pt(o, R, t1 + span / 2), c) < r:
        s = -1
        span = _norm_deg(t1 - t2)
    outer = f"A {R:.2f} {R:.2f} 0 {1 if span > 180 else 0} {1 if s > 0 else 0} {p2[0]:.2f} {p2[1]:.2f}"

    # 内圆弧：P2 → P1，挑中点落在外圆内的那一侧
    t2c, t1c = _ang(c, p2), _ang(c, p1)
    s2 = 1
    span2 = _norm_deg(t1c - t2c)
    if _dist(_pt(c, r, t2c + span2 / 2), o) > R:
        s2 = -1
        span2 = _norm_deg(t2c - t1c)
    inner = f"A {r:.2f} {r:.2f} 0 {1 if span2 > 180 else 0} {1 if s2 > 0 else 0} {p1[0]:.2f} {p1[1]:.2f}"

    return f"M {p1[0]:.2f} {p1[1]:.2f} {outer} {inner} Z"


def circle_path(x, y, r):
    return f"M {x - r:.2f} {y:.2f} a {r:.2f} {r:.2f} 0 1 0 {2 * r:.2f} 0 a {r:.2f} {r:.2f} 0 1 0 {-2 * r:.2f} 0 Z"


def sparkle_path(cx, cy, R):
    """四角星芒：四个尖端 + 向中心收弧的凹边。"""
    return (
        f"M {cx:.2f} {cy - R:.2f} "
        f"Q {cx:.2f} {cy:.2f} {cx + R:.2f} {cy:.2f} "
        f"Q {cx:.2f} {cy:.2f} {cx:.2f} {cy + R:.2f} "
        f"Q {cx:.2f} {cy:.2f} {cx - R:.2f} {cy:.2f} "
        f"Q {cx:.2f} {cy:.2f} {cx:.2f} {cy - R:.2f} Z"
    )


def moon_path() -> str:
    return crescent_path((MOON_CX, MOON_CY), MOON_R, (CUT_CX, CUT_CY), CUT_R)


def icon_moon_geom():
    """桌面图标里的月牙几何：基础月牙围绕画布中心 (256,256) 整体缩放 ICON_MOON_SCALE。"""
    s = ICON_MOON_SCALE
    o = (256 + s * (MOON_CX - 256), 256 + s * (MOON_CY - 256))
    c = (256 + s * (CUT_CX - 256), 256 + s * (CUT_CY - 256))
    return o, MOON_R * s, c, CUT_R * s


def icon_moon_path() -> str:
    o, R, c, r = icon_moon_geom()
    return crescent_path(o, R, c, r)


def splash_moon_geom():
    """启动页里缩小后的月牙几何（围绕画布中心 (256,256) 缩放）。"""
    s = SPLASH_MOON_SCALE
    o = (256 + s * (MOON_CX - 256), 256 + s * (MOON_CY - 256))
    c = (256 + s * (CUT_CX - 256), 256 + s * (CUT_CY - 256))
    return o, MOON_R * s, c, CUT_R * s


def splash_moon_path() -> str:
    o, R, c, r = splash_moon_geom()
    return crescent_path(o, R, c, r)


def star_halo_radius(kind: str, size: float) -> float:
    return size * (1.55 if kind == "sparkle" else 2.35)


def star_core_path(x: float, y: float, kind: str, size: float) -> str:
    return sparkle_path(x, y, size) if kind == "sparkle" else circle_path(x, y, size)


def star_halo_path(x: float, y: float, kind: str, size: float) -> str:
    return circle_path(x, y, star_halo_radius(kind, size))


def star_delay(index: int) -> int:
    """index 从 1 开始。"""
    return ANIM_STAR_FIRST_DELAY + (index - 1) * ANIM_STAR_STAGGER


def _interp(keys, frac: float) -> float:
    frac = max(0.0, min(1.0, frac))
    for (f0, v0), (f1, v1) in zip(keys, keys[1:]):
        if frac <= f1:
            t = (frac - f0) / (f1 - f0) if f1 > f0 else 1.0
            return v0 + (v1 - v0) * max(0.0, min(1.0, t))
    return keys[-1][1]


def star_scale_at(kind: str, frac: float) -> float:
    return _interp(SPARKLE_SCALE_KEYS if kind == "sparkle" else DOT_SCALE_KEYS, frac)


def star_rot_at(frac: float) -> float:
    return _interp(SPARKLE_ROT_KEYS, frac)


# --------------------------------------------------------------------------
# Android 资源输出
# --------------------------------------------------------------------------
ANDROID_NS = 'xmlns:android="http://schemas.android.com/apk/res/android"'
AAPT_NS = 'xmlns:aapt="http://schemas.android.com/aapt"'
HEADER = '<?xml version="1.0" encoding="utf-8"?>\n'


def foreground_xml() -> str:
    return f"""{HEADER}<vector {ANDROID_NS}
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="{VIEW}"
    android:viewportHeight="{VIEW}">

    <path
        android:fillColor="{MOON_COLOR}"
        android:pathData="{icon_moon_path()}" />
</vector>
"""


def monochrome_xml() -> str:
    return f"""{HEADER}<vector {ANDROID_NS}
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="{VIEW}"
    android:viewportHeight="{VIEW}">

    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="{icon_moon_path()}" />
</vector>
"""


def background_xml() -> str:
    return f"""{HEADER}<vector {ANDROID_NS}
    {AAPT_NS}
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="{VIEW}"
    android:viewportHeight="{VIEW}">

    <path android:pathData="M 0 0 H {VIEW} V {VIEW} H 0 Z">
        <aapt:attr name="android:fillColor">
            <gradient
                android:type="radial"
                android:centerX="256"
                android:centerY="196"
                android:gradientRadius="352">
                <item android:color="{BG_CENTER}" android:offset="0.0" />
                <item android:color="{BG_EDGE}" android:offset="1.0" />
            </gradient>
        </aapt:attr>
    </path>
</vector>
"""


def splash_foreground_xml() -> str:
    """系统启动页专用前景：只有缩小的一圈月牙（splash_main_body）。
    星星留给全屏沉浸启动页（Compose SplashScreen.kt）去画，避免被系统圆形遮罩裁掉。"""
    o, _, _, _ = splash_moon_geom()
    mx, my = o
    return f"""{HEADER}<vector {ANDROID_NS}
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="{VIEW}"
    android:viewportHeight="{VIEW}">

    <group
        android:name="splash_main_body"
        android:pivotX="{mx:.2f}"
        android:pivotY="{my:.2f}">
        <path
            android:fillColor="{MOON_COLOR}"
            android:pathData="{splash_moon_path()}" />
    </group>
</vector>
"""


def anim_main_xml() -> str:
    return f"""{HEADER}<set xmlns:android="http://schemas.android.com/apk/res/android"
    android:ordering="together">

    <objectAnimator
        android:duration="{ANIM_MAIN_DURATION}"
        android:interpolator="@interpolator/interpolator_splash_main"
        android:propertyName="scaleX"
        android:valueFrom="0.84"
        android:valueTo="1.0"
        android:valueType="floatType" />

    <objectAnimator
        android:duration="{ANIM_MAIN_DURATION}"
        android:interpolator="@interpolator/interpolator_splash_main"
        android:propertyName="scaleY"
        android:valueFrom="0.84"
        android:valueTo="1.0"
        android:valueType="floatType" />

    <objectAnimator
        android:duration="{ANIM_MAIN_DURATION}"
        android:interpolator="@interpolator/interpolator_splash_main"
        android:propertyName="translateY"
        android:valueFrom="16.0"
        android:valueTo="0.0"
        android:valueType="floatType" />
</set>
"""


def _holder(prop: str, keys) -> str:
    lines = [
        f"""    <propertyValuesHolder
        android:propertyName="{prop}"
        android:valueType="floatType">"""
    ]
    for frac, val in keys:
        lines.append(f'        <keyframe android:fraction="{frac:.2f}" android:value="{val:.2f}" />')
    lines.append("    </propertyValuesHolder>")
    return "\n".join(lines)


def splash_animated_xml() -> str:
    return f"""{HEADER}<animated-vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:drawable="@drawable/ic_launcher_splash_foreground">
    <target
        android:name="splash_main_body"
        android:animation="@animator/anim_splash_main" />
</animated-vector>
"""


# --------------------------------------------------------------------------
# SVG 预览
# --------------------------------------------------------------------------
def svg_defs(pid: str) -> str:
    return f"""<defs>
  <radialGradient id="{pid}bg" gradientUnits="userSpaceOnUse" cx="256" cy="196" r="352">
    <stop offset="0" stop-color="{BG_CENTER}"/>
    <stop offset="1" stop-color="{BG_EDGE}"/>
  </radialGradient>
</defs>"""


def svg_moon(color: str = MOON_COLOR, transform: str = "") -> str:
    return f'<path d="{icon_moon_path()}" fill="{color}" {transform}/>'


def svg_star_shape(x, y, kind, size, a, scale=1.0, rot=0.0) -> str:
    halo_a = a * (0.14 if kind == "sparkle" else 0.13)
    core = star_core_path(x, y, kind, size)
    halo = star_halo_path(x, y, kind, size)
    tf = f'translate({x} {y}) rotate({rot:.2f}) scale({scale:.3f}) translate({-x} {-y})'
    return (
        f'<g transform="{tf}">'
        f'<path d="{halo}" fill="{STAR_COLOR}" opacity="{halo_a:.3f}"/>'
        f'<path d="{core}" fill="{STAR_COLOR}" opacity="{a:.2f}"/>'
        f'</g>'
    )


def svg_icon(size: int, mask: str = "squircle", mono: bool = False, mono_tint: str = "#1F2A55", mono_bg: str = "#DDE7F5") -> str:
    """整枚图标（背景 + 月牙）的独立 SVG。mask: squircle | circle | full | none"""
    pid = f"p{size}{mask}{int(mono)}"
    clip = ""
    if mask == "squircle":
        radii = VIEW * 0.225
        clip = f'<rect x="0" y="0" width="{VIEW}" height="{VIEW}" rx="{radii:.1f}" ry="{radii:.1f}"/>'
    elif mask == "circle":
        clip = f'<circle cx="{VIEW / 2}" cy="{VIEW / 2}" r="{VIEW / 2}"/>'
    elif mask == "full":
        clip = f'<rect x="0" y="0" width="{VIEW}" height="{VIEW}" rx="{VIEW * 0.12:.1f}"/>'

    if mono:
        bg = f'<rect x="0" y="0" width="{VIEW}" height="{VIEW}" fill="{mono_bg}"/>'
        defs = ""
        content = svg_moon(mono_tint)
    else:
        bg = f'<rect x="0" y="0" width="{VIEW}" height="{VIEW}" fill="url(#{pid}bg)"/>'
        defs = svg_defs(pid)
        content = svg_moon()

    clip_def = ""
    clip_attr = ""
    if clip:
        clip_def = f'<clipPath id="{pid}c">{clip}</clipPath>'
        clip_attr = f' clip-path="url(#{pid}c)"'
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="0 0 {VIEW} {VIEW}">'
        f'{defs}{clip_def}'
        f'<g{clip_attr}>{bg}{content}</g>'
        f'</svg>'
    )


def svg_sys_splash(size: int = 220) -> str:
    """系统启动页（Android 12+ SplashScreen）的近似效果：纯色背景 + 居中月牙，可见区是圆形（半径 ≈171）。"""
    pid = f"sys{size}"
    clip = f'<clipPath id="{pid}c"><circle cx="256" cy="256" r="170.5"/></clipPath>'
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="0 0 {VIEW} {VIEW}">'
        f'{clip}'
        f'<rect width="{VIEW}" height="{VIEW}" fill="{SYS_SPLASH_BG}"/>'
        f'<g clip-path="url(#{pid}c)"><path d="{splash_moon_path()}" fill="{MOON_COLOR}"/></g>'
        f'</svg>'
    )


def fs_moon_transforms(w=FS_W, h=FS_H):
    """返回 (起始, 终态) 两个 (tx, ty, scale)：用于把 512 坐标下的月牙路径摆到屏幕坐标。
    起始态严格对齐系统 Splash：240dp 图标框居中、月牙按 0.80 倍缩放（外圆半径 51.75dp，中心右偏 8.25dp）；
    终态为全屏布局（外圆半径 min(w,h)*0.22，中心在屏幕 40% 高度处）。"""
    (mx, my), r = fs_moon_geom(w, h)
    sf = r / 138.0
    tf = (mx - 278.0 * sf, my - 256.0 * sf, sf)
    sr = SPLASH_MOON_SCALE * 138.0 / 512.0 * 240.0
    ss = sr / 138.0
    sx = w / 2.0 + (278.0 - 256.0) * SPLASH_MOON_SCALE * 240.0 / 512.0
    sy = h / 2.0
    ts = (sx - 278.0 * ss, sy - 256.0 * ss, ss)
    return ts, tf


def svg_fullscreen_live(w: float = FS_W, h: float = FS_H) -> str:
    """全屏沉浸启动页（Compose）的 1:1 几何模拟：整屏渐变夜空 + 月牙 + 7 颗星（4 角星芒/圆点），带 CSS 动画。"""
    ts, tf = fs_moon_transforms(w, h)
    stars = fs_stars_abs(w, h)
    stars_xml = []
    for i, (x, y, kind, sz, a) in enumerate(stars, 1):
        halo_r = star_halo_radius(kind, sz)
        halo_a = a * (0.14 if kind == "sparkle" else 0.13)
        core = sparkle_path(x, y, sz) if kind == "sparkle" else circle_path(x, y, sz)
        stars_xml.append(
            f'<g class="fs-star fs-{kind} fs-s{i}" style="transform-origin:{x:.2f}px {y:.2f}px">'
            f'<path d="{circle_path(x, y, halo_r)}" fill="#FFFFFF" opacity="{halo_a:.3f}"/>'
            f'<path d="{core}" fill="#FFFFFF" opacity="{a:.2f}"/></g>'
        )
    # 月牙：直接复用 512 坐标下的月牙路径，transform 属性是静态终态（截图用），CSS 动画会覆盖它
    moon_d = moon_path()
    return f"""<svg class="fs-svg" xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 {w} {h}">
  <defs>
    <radialGradient id="fsbg" gradientUnits="userSpaceOnUse" cx="{w * 0.5:.1f}" cy="{h * 0.34:.1f}" r="{max(w, h) * 0.95:.1f}">
      <stop offset="0" stop-color="{BG_CENTER}"/><stop offset="1" stop-color="{BG_EDGE}"/>
    </radialGradient>
  </defs>
  <rect width="{w}" height="{h}" fill="url(#fsbg)"/>
  <g class="fs-moon">
    <path transform="translate({tf[0]:.2f} {tf[1]:.2f}) scale({tf[2]:.4f})" d="{moon_d}" fill="{MOON_COLOR}"/>
  </g>
  {''.join(stars_xml)}
</svg>"""


def fullscreen_css() -> str:
    k = ANIM_STAR_DURATION / 2600.0

    def pct(f):
        return f"{f * k * 100:.2f}%"

    sp = " ".join(
        f"{pct(fs)} {{ transform: rotate({vr:.1f}deg) scale({vs}); }}"
        for (fs, vs), (_, vr) in zip(SPARKLE_SCALE_KEYS, SPARKLE_ROT_KEYS)
    )
    dot = " ".join(f"{pct(f)} {{ transform: scale({v}); }}" for f, v in DOT_SCALE_KEYS)
    ts, tf = fs_moon_transforms()
    t_start = f"translate({ts[0]:.2f}px, {ts[1]:.2f}px) scale({ts[2]:.5f})"
    t_end = f"translate({tf[0]:.2f}px, {tf[1]:.2f}px) scale({tf[2]:.5f})"
    hold_pct = ANIM_MOON_HOLD / 2600.0 * 100
    settle_pct = (ANIM_MOON_HOLD + ANIM_MAIN_DURATION) / 2600.0 * 100
    rules = [f"""
  @keyframes fsMoonIn {{ 0%, {hold_pct:.2f}% {{ transform: {t_start}; }} {settle_pct:.2f}%, 100% {{ transform: {t_end}; }} }}
  @keyframes fsSparkle {{ {sp}
    55% {{ transform: rotate(0deg) scale(1); }} 58% {{ transform: rotate(-9deg) scale(1.14); }} 61% {{ transform: rotate(5deg) scale(0.90); }} 67% {{ transform: rotate(0deg) scale(1); }} 100% {{ transform: rotate(0deg) scale(1); }} }}
  @keyframes fsDot {{ {dot}
    55% {{ transform: scale(1); }} 58% {{ transform: scale(1.28); }} 61% {{ transform: scale(0.80); }} 67% {{ transform: scale(1); }} 100% {{ transform: scale(1); }} }}
  @keyframes fsText {{ 0%, 28% {{ opacity: 0; transform: translateY(10px); }} 46%, 100% {{ opacity: 1; transform: translateY(0); }} }}
  @keyframes fsFooter {{ 0%, 46% {{ opacity: 0; }} 64%, 100% {{ opacity: .55; }} }}
  .fs-svg {{ display:block; }}
  .fs-svg .fs-moon {{ transform-box: view-box; transform-origin: 0 0; animation: fsMoonIn 2.6s cubic-bezier(0.16,1,0.3,1) infinite both; }}
  .fs-svg .fs-star {{ transform-box: view-box; animation-duration: 2.6s; animation-timing-function: linear; animation-iteration-count: infinite; animation-fill-mode: both; }}
  .fs-svg .fs-sparkle {{ animation-name: fsSparkle; }}
  .fs-svg .fs-dot {{ animation-name: fsDot; }}
"""]
    for i in range(1, len(FS_STARS) + 2):
        rules.append(f"  .fs-svg .fs-s{i} {{ animation-delay: {star_delay(i)}ms; }}")
    rules.append("""
  .fs-title { animation: fsText 2.6s cubic-bezier(0.16,1,0.3,1) infinite both; }
  .fs-footer { animation: fsFooter 2.6s linear infinite both; }
""")
    return "\n".join(rules)


def fullscreen_mock(w: int = 330, h: int = 714, static: bool = False) -> str:
    """手机外框 + 全屏启动页内容（SVG 用 CSS 缩放适配）。"""
    style_tag = "<style>.fs-phone *{animation:none !important}</style>" if static else ""
    txt_style = "animation:none !important" if static else ""
    title_style = "animation:none !important;opacity:1" if static else ""
    foot_style = "animation:none !important;opacity:.55" if static else ""
    return (
        f'{style_tag}<div class="fs-phone" style="width:{w}px;height:{h}px">'
        f'<div class="fs-screen" style="width:{FS_W}px;height:{FS_H}px;transform:scale({w / FS_W:.4f});transform-origin:0 0">'
        f'{svg_fullscreen_live()}'
        f'<div class="fs-text" style="{txt_style}"><div class="fs-title" style="{title_style}">TsukiSU</div><div class="fs-sub">Kernel-based Root Solution</div></div>'
        f'<div class="fs-footer" style="{foot_style}">What you like, you permit; what you permit, you govern.</div>'
        f'</div></div>'
    )



def preview_html(static: bool = False) -> str:
    big = svg_icon(310, "squircle")
    circle = svg_icon(208, "circle")
    full = svg_icon(208, "full")
    small_192 = svg_icon(176, "squircle")
    small_96 = svg_icon(96, "squircle")
    small_48 = svg_icon(48, "squircle")
    small_24 = svg_icon(24, "none")
    mono_light = svg_icon(170, "squircle", mono=True, mono_tint="#1F2A55", mono_bg="#DDE7F5")
    mono_dark = svg_icon(170, "squircle", mono=True, mono_tint="#C9D4FF", mono_bg="#1C1F2A")

    sparkle_count = sum(1 for s in FS_STARS if s[2] == "sparkle") + 1
    dot_count = len(FS_STARS) + 1 - sparkle_count

    return f"""<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8"><title>TsukiSU 新图标预览 · 月牙</title>
<style>
  * {{ box-sizing: border-box; }}
  body {{ margin: 0; padding: 34px 40px 40px; background: #EEF0F5; color: #1B1D24;
         font-family: "Segoe UI", "Microsoft YaHei UI", "PingFang SC", sans-serif; }}
  h1 {{ font-size: 22px; margin: 0 0 4px; letter-spacing: 0.5px; }}
  .sub {{ font-size: 13px; color: #6B7280; margin-bottom: 24px; }}
  .row {{ display: flex; gap: 24px; align-items: flex-start; margin-bottom: 24px; }}
  .card {{ background: #FFFFFF; border-radius: 22px; padding: 18px 20px 16px;
          box-shadow: 0 1px 2px rgba(16,24,40,.05), 0 8px 24px rgba(16,24,40,.06); }}
  .card h2 {{ font-size: 13px; font-weight: 600; color: #4B5563; margin: 0 0 14px; letter-spacing: 0.4px; }}
  .icons {{ display: flex; align-items: flex-end; gap: 18px; }}
  .cap {{ text-align: center; font-size: 11px; color: #8A909C; margin-top: 8px; }}
  .phone {{ background: linear-gradient(160deg, #BFD3F2 0%, #E8D9EE 55%, #F7E7DA 100%);
           border-radius: 22px; padding: 20px 24px; display: flex; gap: 20px; align-items: flex-end; }}
  .phone .cap {{ color: #3F4A63; font-weight: 600; font-size: 12px; }}
  .mono-pair {{ display: flex; gap: 22px; }}
  .live-note {{ font-size: 12px; color: #6B7280; margin-top: 10px; line-height: 1.9; max-width: 420px; }}
  .live-wrap {{ display: flex; gap: 30px; align-items: center; }}
  .fs-phone {{ position: relative; border-radius: 40px; padding: 10px; background: #0A0C18; flex: none;
              box-shadow: 0 2px 4px rgba(16,24,40,.16), 0 18px 38px rgba(16,24,40,.28); }}
  .fs-screen {{ position: relative; overflow: hidden; border-radius: 30px; line-height: 0; }}
  .fs-text {{ position: absolute; left: 0; right: 0; top: 470px; text-align: center; color: #FFF; line-height: 1.2; }}
  .fs-title {{ font-size: 23px; font-weight: 700; letter-spacing: -0.3px; }}
  .fs-sub {{ margin-top: 4px; font-size: 12px; font-weight: 500; opacity: .55; }}
  .fs-footer {{ position: absolute; left: 0; right: 0; bottom: 34px; text-align: center; font-size: 11px;
               font-weight: 500; color: #FFF; opacity: .55; }}
{fullscreen_css()}
</style></head>
<body>
  <h1>TsukiSU 新图标与启动画面</h1>
  <div class="sub">代码绘制矢量：渐变夜空 + 标准月牙（缺口水平朝右，不偏转）· 桌面图标无盾牌、无星星</div>

  <div class="row">
    <div class="card">
      <h2>桌面图标（不同桌面遮罩）</h2>
      <div class="icons">
        <div><div style="line-height:0; filter: drop-shadow(0 10px 18px rgba(20,30,80,.22));">{big}</div><div class="cap">圆角方形（MIUI/HyperOS 风格近似）</div></div>
        <div><div style="line-height:0; filter: drop-shadow(0 8px 14px rgba(20,30,80,.20));">{circle}</div><div class="cap">圆形</div></div>
        <div><div style="line-height:0; filter: drop-shadow(0 8px 14px rgba(20,30,80,.20));">{full}</div><div class="cap">商店 / 圆角方</div></div>
      </div>
    </div>
    <div class="card">
      <h2>小尺寸辨识度</h2>
      <div class="phone">
        <div><div style="line-height:0">{small_96}</div><div class="cap">96px</div></div>
        <div><div style="line-height:0">{small_48}</div><div class="cap">48px</div></div>
        <div><div style="line-height:0">{small_24}</div><div class="cap">24px</div></div>
      </div>
      <div style="height:10px"></div>
      <div style="line-height:0">{small_192}</div>
      <div class="cap">192px（xxxhdpi）</div>
    </div>
    <div class="card">
      <h2>系统「主题图标」单色版</h2>
      <div class="mono-pair">
        <div><div style="line-height:0">{mono_light}</div><div class="cap">浅色壁纸取色</div></div>
        <div><div style="line-height:0">{mono_dark}</div><div class="cap">深色壁纸取色</div></div>
      </div>
    </div>
  </div>

  <div class="card" style="margin-bottom:24px;">
    <h2>启动画面（实时循环播放 · 每轮 2.6 秒）</h2>
    <div class="live-wrap">
      <div>
        <div class="fs-phone" style="border-radius:28px;padding:8px;width:236px">
          <div style="width:220px;height:220px;border-radius:20px;overflow:hidden;line-height:0">{svg_sys_splash(220)}</div>
        </div>
        <div class="cap" style="width:236px">① 系统 Splash（第一帧）</div>
      </div>
      <div>
        {fullscreen_mock(300, 649, static=static)}
        <div class="cap" style="width:320px">② App 全屏沉浸启动页（Compose · 真机效果模拟）</div>
      </div>
      <div class="live-note">
        <b>① 系统 Splash</b>：深蓝纯色背景 + 居中的月牙（轻微放大上浮）。系统规定这里只能放居中图标，可见范围是一个圆，所以这一层不放星星。<br><br>
        <b>② App 全屏启动页</b>：第一帧的月牙落点与系统 Splash 终态完全一致（屏幕正中、外圆半径 51.75dp、圆心右偏 8.25dp），先停留 0.1 秒（让系统层切层更稳），随后 0.42 秒平滑放大上移到屏幕中上部；同时 {len(FS_STARS) + 1} 颗星（{sparkle_count} 颗四角星芒 + {dot_count} 颗圆点，各带一层柔光外圈）从屏幕四角到月牙缺口依次弹出、回缩、再闪一下、定住；App 名与标语随后淡入，最后整屏淡出进入主界面。<br><br>
        前 0.85 秒为真机最短展示时长，随后循环闪烁直到主界面就绪；桌面图标全程不受影响。演示页每 2.6 秒循环重播时会回到系统落点重新开始。
      </div>
    </div>
  </div>
</body></html>
"""


def write_preview(out_dir: Path) -> Path:
    out_dir.mkdir(parents=True, exist_ok=True)
    html = out_dir / "preview.html"
    html.write_text(preview_html(), encoding="utf-8")
    (out_dir / "icon-1024.svg").write_text(svg_icon(1024, "full"), encoding="utf-8")
    return html


BROWSERS = [
    Path(r"C:\Program Files\Google\Chrome\Application\chrome.exe"),
    Path(r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"),
    Path(r"C:\Program Files\Microsoft\Edge\Application\msedge.exe"),
]


def _browser():
    return next((c for c in BROWSERS if c.exists()), None)


def render_with_browser(html: Path, png: Path, width: int = 2120, height: int = 1400, transparent: bool = False, budget: int = 2000):
    exe = _browser()
    if exe is None:
        print("未找到 Chrome/Edge，跳过 PNG 截图")
        return False
    cmd = [
        str(exe),
        "--headless=new",
        "--disable-gpu",
        "--hide-scrollbars",
        "--force-device-scale-factor=1",
        f"--window-size={width},{height}",
        f"--virtual-time-budget={budget}",
    ]
    if transparent:
        cmd.append("--default-background-color=00000000")
    cmd += [f"--screenshot={png}", html.resolve().as_uri()]
    subprocess.run(cmd, check=False, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=90)
    return png.exists()


def export_legacy_icons(res: Path, app_main: Path, tmp: Path):
    """把桌面图标（圆角方 / 圆形）导出为各密度 PNG → webp，并更新商店用 512 PNG。"""
    import shutil

    tmp.mkdir(parents=True, exist_ok=True)
    exe = _browser()
    ffmpeg = shutil.which("ffmpeg")
    if exe is None or ffmpeg is None:
        print("缺少 Chrome/Edge 或 ffmpeg，跳过传统位图导出")
        return

    dens = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
    jobs = []
    for d, px in dens.items():
        jobs.append(("squircle", px, res / f"mipmap-{d}" / "ic_launcher.webp"))
        jobs.append(("circle", px, res / f"mipmap-{d}" / "ic_launcher_round.webp"))
    jobs.append(("full", 512, app_main / "ic_launcher-playstore.png"))

    for i, (mask, px, dest) in enumerate(jobs):
        html = tmp / f"icon_{i}.html"
        html.write_text(
            f"<!doctype html><meta charset=utf-8><style>html,body{{margin:0;background:transparent;overflow:hidden}}"
            f"line-height:0</style>{svg_icon(px, mask)}",
            encoding="utf-8",
        )
        png = tmp / f"icon_{i}.png"
        render_with_browser(html, png, px, px, transparent=True)
        if not png.exists():
            print("位图渲染失败:", dest)
            continue
        if dest.suffix == ".webp":
            subprocess.run(
                [ffmpeg, "-y", "-loglevel", "error", "-i", str(png), "-c:v", "libwebp", "-lossless", "0", "-q:v", "92", str(dest)],
                check=False,
            )
        else:
            shutil.copyfile(png, dest)
    print("已导出传统位图（mipmap-*dpi webp + playstore png）")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--write", action="store_true", help="写入 res 资源")
    ap.add_argument("--render", action="store_true", help="用 Chrome/Edge 把 preview.html 截成 PNG")
    ap.add_argument("--out", default=str(Path(__file__).resolve().parent / "dist" / "icon-preview"))
    args = ap.parse_args()

    manager = Path(__file__).resolve().parent.parent
    res = manager / "app" / "src" / "main" / "res"
    out_dir = Path(args.out)

    html = write_preview(out_dir)
    print("预览页:", html)

    if args.render:
        static_html = out_dir / "_preview_static.html"
        static_html.write_text(preview_html(static=True), encoding="utf-8")
        png = out_dir / "preview.png"
        ok = render_with_browser(static_html, png, 2120, 1400, budget=600)
        print("预览图:", png, "OK" if ok else "FAILED")

    if args.write:
        (res / "drawable" / "ic_launcher_foreground.xml").write_text(foreground_xml(), encoding="utf-8")
        (res / "drawable" / "ic_launcher_monochrome_moon.xml").write_text(monochrome_xml(), encoding="utf-8")
        (res / "drawable" / "ic_launcher_background.xml").write_text(background_xml(), encoding="utf-8")
        (res / "drawable" / "ic_launcher_splash_foreground.xml").write_text(splash_foreground_xml(), encoding="utf-8")
        (res / "drawable" / "ic_launcher_splash.xml").write_text(splash_animated_xml(), encoding="utf-8")
        (res / "animator" / "anim_splash_main.xml").write_text(anim_main_xml(), encoding="utf-8")
        print("已写入 res 矢量/动画资源")
        export_legacy_icons(res, manager / "app" / "src" / "main", out_dir / "_bitmap_tmp")


if __name__ == "__main__":
    main()






