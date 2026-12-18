# -*- coding: utf-8 -*-
"""TsukiSU 管理器 App 图标生成器（月牙）。

单一真值源：所有形状都由下面的几何参数算出路径，再输出：
  - res/drawable/ic_launcher_foreground.xml       （自适应图标前景：只有月牙）
  - res/drawable/ic_launcher_monochrome_moon.xml  （系统主题单色剪影：只有月牙）
  - res/drawable/ic_launcher_background.xml       （夜空径向渐变，无星星）
  - res/drawable/ic_launcher_splash_foreground.xml（系统启动页静态图标：只有缩小到 0.88 倍并上移的月牙，无星星无动画）
  - 预览页 tools/dist/icon-preview/preview.html / preview.png（含系统 Splash 与全屏启动页的单星动画模拟）
  - 仅当显式传 --bitmaps 时：旧版 launcher 兜底位图 mipmap-*/ic_launcher*.webp、ic_launcher-playstore.png（用 Chrome + ffmpeg 导出）

Compose 全屏启动页（SplashScreen.kt）使用与脚本相同的几何与时间常量，改动时两边需同步。

用法：
  python tools/generate_app_icon.py            # 只在 tools/dist/icon-preview 生成预览 HTML/SVG，不动 res
  python tools/generate_app_icon.py --render   # 额外调用本机 Chrome/Edge 把预览页截成 PNG
  python tools/generate_app_icon.py --write    # 写入 res 矢量资源（不碰桌面图标位图）
  python tools/generate_app_icon.py --write --bitmaps  # 同时重导出传统位图（有损 webp 重编码，非必要不用）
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

# 系统启动页（Android 12+ SplashScreen）的图标框按 288dp 居中显示（实测真机 420dpi：756px），
# 可见范围是半径 170.5/512 的圆形遮罩，图标框本身被系统固定在屏幕正中，图案只能靠画布内偏移上移。
# 月牙在 1.10 倍的基础上缩小 20% → 0.88 倍；再在画布内上移 42/512（≈23.6dp），
# 此时月牙最远点距画布中心 167.7/512，距 170.5 的圆形遮罩仍留约 1.6dp 余量，不会被裁边。
SPLASH_MOON_SCALE = 0.88
SPLASH_MOON_SHIFT_UP = 42.0  # 512 画布坐标，向上偏移；系统 Splash 与全屏启动页共用同一偏移
SYS_SPLASH_ICON_DP = 288.0
SYS_SPLASH_VISIBLE_R = 170.5

# 动画时间常量统一放这里，Compose 全屏启动页（SplashScreen.kt）使用同一套参数。
# 系统 Splash 的月牙是静止的，App 全屏启动页的月牙位置/大小与它完全一致，全程不移动不缩放；
# 只有月牙缺口右侧的一颗四角星由暗到亮淡入后停住（不循环），随后 App 名与标语淡入。
ANIM_STAR_DELAY = 80
ANIM_STAR_RISE = 520
ANIM_STAR_LOW_ALPHA = 0.16
ANIM_DRAW_END = ANIM_STAR_DELAY + ANIM_STAR_RISE
ANIM_TITLE_DELAY = 200
ANIM_TITLE_DURATION = 420
ANIM_FOOTER_DELAY = 260
ANIM_FOOTER_DURATION = 360
MIN_DURATION_MS = 850
ANIM_BG_FADE = 420  # 系统 Splash 的纯色背景 → 渐变夜空 的交叉淡入时长（第一帧仍是纯色，衔接不闪变）

# ---- 全屏沉浸启动页（Compose）坐标系：以 390×844 的手机屏幕为基准 ----
# 月牙几何直接复刻系统 Splash：288dp 图标框居中（屏幕正中），月牙按 SPLASH_MOON_SCALE 缩放后整体上移 SPLASH_MOON_SHIFT_UP
FS_W, FS_H = 390.0, 844.0
FS_CUT_DX = 56.0 / 138.0
FS_CUT_R = 112.0 / 138.0


def fs_moon_geom(w=FS_W, h=FS_H):
    """月牙（外圆）圆心与半径，屏幕坐标（单位与 w/h 相同）。"""
    r = SPLASH_MOON_SCALE * MOON_R / VIEW * SYS_SPLASH_ICON_DP
    cx = w / 2.0 + (MOON_CX - 256.0) * SPLASH_MOON_SCALE / VIEW * SYS_SPLASH_ICON_DP
    cy = h / 2.0 - SPLASH_MOON_SHIFT_UP / VIEW * SYS_SPLASH_ICON_DP
    return (cx, cy), r


# 唯一一颗星：位于月牙缺口的正中央——把月牙补画成一个完整外圆时要补的那段右半边弧线的中点，
# 即外圆圆心正右方 1.0R 圆周上（与外圆圆心垂直居中，dy = 0）。
# (相对月牙半径 R 的 x 偏移, y 偏移, 种类, 相对 R 的尺寸, 终态透明度)
FS_STAR = (1.00, 0.0, "sparkle", 0.155, 1.00)


def fs_star_abs(w=FS_W, h=FS_H):
    (mx, my), r = fs_moon_geom(w, h)
    dx, dy, kind, sz, a = FS_STAR
    return (mx + dx * r, my + dy * r, kind, sz * r, a)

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
    """启动页里缩小后的月牙几何（围绕画布中心 (256,256) 缩放，再整体上移 SPLASH_MOON_SHIFT_UP）。"""
    s = SPLASH_MOON_SCALE
    dy = -SPLASH_MOON_SHIFT_UP
    o = (256 + s * (MOON_CX - 256), 256 + s * (MOON_CY - 256) + dy)
    c = (256 + s * (CUT_CX - 256), 256 + s * (CUT_CY - 256) + dy)
    return o, MOON_R * s, c, CUT_R * s


def splash_moon_path() -> str:
    o, R, c, r = splash_moon_geom()
    return crescent_path(o, R, c, r)


def star_halo_radius(kind: str, size: float) -> float:
    return size * (1.55 if kind == "sparkle" else 2.35)


def star_core_path(x: float, y: float, kind: str, size: float) -> str:
    return sparkle_path(x, y, size) if kind == "sparkle" else circle_path(x, y, size)


def star_alpha_at(elapsed_ms: float) -> float:
    """单颗星亮度曲线：延迟 ANIM_STAR_DELAY 后由低到高（缓出），到达 ANIM_STAR_RISE 后保持 1.0 不再变化。"""
    f = max(0.0, min(1.0, (elapsed_ms - ANIM_STAR_DELAY) / ANIM_STAR_RISE))
    progressed = 1.0 - (1.0 - f) ** 2
    return ANIM_STAR_LOW_ALPHA + (1.0 - ANIM_STAR_LOW_ALPHA) * progressed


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
    """系统启动页专用图标：静态月牙（不做任何动画，避免系统层到 App 启动页时位置/大小跳变）。
    只放月牙、不放星星；月牙按 SPLASH_MOON_SCALE = 0.88 缩放并上移 SPLASH_MOON_SHIFT_UP，仍在圆形可见区内。
    Compose 全屏启动页（SplashScreen.kt）按同一套几何绘制月牙，保证两层完全重合。"""
    return f"""{HEADER}<vector {ANDROID_NS}
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="{VIEW}"
    android:viewportHeight="{VIEW}">

    <path
        android:fillColor="{MOON_COLOR}"
        android:pathData="{splash_moon_path()}" />
</vector>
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
    """系统启动页（Android 12+ SplashScreen）的近似效果：纯色背景 + 居中静态月牙，可见区是圆形（半径 170.5）。"""
    pid = f"sys{size}"
    clip = f'<clipPath id="{pid}c"><circle cx="256" cy="256" r="{SYS_SPLASH_VISIBLE_R}"/></clipPath>'
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="0 0 {VIEW} {VIEW}">'
        f'{clip}'
        f'<rect width="{VIEW}" height="{VIEW}" fill="{SYS_SPLASH_BG}"/>'
        f'<g clip-path="url(#{pid}c)"><path d="{splash_moon_path()}" fill="{MOON_COLOR}"/></g>'
        f'</svg>'
    )


def fs_title_top(w=FS_W, h=FS_H):
    """App 名所在高度：在月牙下沿往下 18px（屏幕比例不足 55.6% 时取 55.6%），与 Compose 端一致。"""
    (_, my), r = fs_moon_geom(w, h)
    return max(h * 0.556, my + r + 18.0)


def svg_fullscreen_live(w: float = FS_W, h: float = FS_H) -> str:
    """全屏启动页（Compose）的 1:1 几何模拟：渐变夜空 + 位置大小固定不变的月牙 + 缺口右侧一颗四角星。"""
    (mx, my), r = fs_moon_geom(w, h)
    sx, sy, kind, sz, a = fs_star_abs(w, h)
    # 月牙路径直接复用 512 坐标下的月牙，套一个固定 transform 摆到屏幕坐标（全程不动）
    sf = r / 138.0
    tx, ty = mx - 278.0 * sf, my - 256.0 * sf
    halo_r = star_halo_radius(kind, sz)
    core = star_core_path(sx, sy, kind, sz)
    return f"""<svg class="fs-svg" xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 {w} {h}">
  <defs>
    <radialGradient id="fsbg" gradientUnits="userSpaceOnUse" cx="{w * 0.5:.1f}" cy="{h * 0.34:.1f}" r="{max(w, h) * 0.95:.1f}">
      <stop offset="0" stop-color="{BG_CENTER}"/><stop offset="1" stop-color="{BG_EDGE}"/>
    </radialGradient>
  </defs>
  <rect width="{w}" height="{h}" fill="url(#fsbg)"/>
  <rect class="fs-bg" width="{w}" height="{h}" fill="{SYS_SPLASH_BG}" opacity="0"/>
  <path transform="translate({tx:.2f} {ty:.2f}) scale({sf:.4f})" d="{moon_path()}" fill="{MOON_COLOR}"/>
  <g class="fs-star">
    <path class="fs-halo" d="{circle_path(sx, sy, halo_r)}" fill="#FFFFFF" opacity="0.14"/>
    <path class="fs-core" d="{core}" fill="#FFFFFF" opacity="1"/>
  </g>
</svg>"""


def fullscreen_css() -> str:
    """演示页用（每 2.6 秒循环重播方便观察）：星星亮度由低到高后停住，文字淡入。"""
    cycle = 2600.0

    def p(ms: float) -> str:
        return f"{ms / cycle * 100:.2f}%"

    low = ANIM_STAR_LOW_ALPHA
    star_end = ANIM_STAR_DELAY + ANIM_STAR_RISE
    title_end = ANIM_TITLE_DELAY + ANIM_TITLE_DURATION
    footer_end = ANIM_FOOTER_DELAY + ANIM_FOOTER_DURATION
    return f"""
  @keyframes fsBgFade {{ 0% {{ opacity: 1; }} {p(ANIM_BG_FADE)}, 100% {{ opacity: 0; }} }}
  @keyframes fsStarCore {{ 0%, {p(ANIM_STAR_DELAY)} {{ opacity: {low}; }} {p(star_end)}, 100% {{ opacity: 1; }} }}
  @keyframes fsStarHalo {{ 0%, {p(ANIM_STAR_DELAY)} {{ opacity: {low * 0.14:.4f}; }} {p(star_end)}, 100% {{ opacity: 0.14; }} }}
  @keyframes fsText {{ 0%, {p(ANIM_TITLE_DELAY)} {{ opacity: 0; transform: translateY(10px); }} {p(title_end)}, 100% {{ opacity: 1; transform: translateY(0); }} }}
  @keyframes fsFooter {{ 0%, {p(ANIM_FOOTER_DELAY)} {{ opacity: 0; }} {p(footer_end)}, 100% {{ opacity: .55; }} }}
  .fs-svg {{ display: block; }}
  .fs-svg .fs-bg {{ animation: fsBgFade {cycle / 1000:.1f}s cubic-bezier(0.22,0.61,0.36,1) infinite both; }}
  .fs-svg .fs-core {{ animation: fsStarCore {cycle / 1000:.1f}s cubic-bezier(0.22,0.61,0.36,1) infinite both; }}
  .fs-svg .fs-halo {{ animation: fsStarHalo {cycle / 1000:.1f}s cubic-bezier(0.22,0.61,0.36,1) infinite both; }}
  .fs-title {{ animation: fsText {cycle / 1000:.1f}s cubic-bezier(0.16,1,0.3,1) infinite both; }}
  .fs-footer {{ animation: fsFooter {cycle / 1000:.1f}s linear infinite both; }}
"""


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
  .fs-text {{ position: absolute; left: 0; right: 0; top: {fs_title_top():.1f}px; text-align: center; color: #FFF; line-height: 1.2; }}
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
    <h2>启动画面（实时循环播放 · 每轮 2.6 秒，方便反复观察）</h2>
    <div class="live-wrap">
      <div>
        <div class="fs-phone" style="border-radius:28px;padding:8px;width:236px">
          <div style="width:220px;height:220px;border-radius:20px;overflow:hidden;line-height:0">{svg_sys_splash(220)}</div>
        </div>
        <div class="cap" style="width:236px">① 系统 Splash（静态，含圆形可见区裁切）</div>
      </div>
      <div>
        {fullscreen_mock(300, 649, static=static)}
        <div class="cap" style="width:320px">② App 全屏沉浸启动页（Compose · 真机效果模拟）</div>
      </div>
      <div class="live-note">
        <b>① 系统 Splash</b>：深蓝背景 + 静态月牙（外圆半径 68.3dp = 288dp 图标框的 0.88 倍，相对屏幕中心上移约 23.6dp；仍在圆形可见区内不裁切）。这一层不做任何缩放/位移动画。<br><br>
        <b>② App 全屏启动页</b>：月牙位置、大小与①完全相同（同一圆心、同一半径），交接时月牙“原地不动”，只有背景从系统同款纯色 #141A44 平滑过渡为同色系的渐变夜空（约 0.42 秒）；随后月牙缺口弧线的中点（把月牙补成完整外圆，要补的那段右半边弧的中点，即外圆圆心正右方圆周处）那一颗星星，从较暗（16% 亮度）平滑变亮到满亮后停住，不旋转、不循环；同时 App 名与 slogan 依次淡入，最后整屏淡入淡出进入主界面。演示页每 2.6 秒循环重播一次，便于反复观察节奏。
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
    ap.add_argument("--bitmaps", action="store_true", help="配合 --write：额外重导出桌面图标位图（webp/playstore png）")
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
        print("已写入 res 矢量资源（系统启动页图标为静态月牙）")
        if args.bitmaps:
            export_legacy_icons(res, manager / "app" / "src" / "main", out_dir / "_bitmap_tmp")


if __name__ == "__main__":
    main()






