# 管理器新 App 图标与启动画面设计（2026-12-16，定稿）

## 1. 目标

替换默认 App 图标的二次元风格（上游 `ic_launcher_foreground.xml`），改为「深蓝渐变夜空 + 月牙」的代码绘制纯矢量图标；
启动画面分两层：系统 Splash（深蓝纯色背景 + 居中静态月牙）→ App 全屏沉浸启动页（整屏渐变夜空 + 位置大小完全一致的静态月牙 + 缺口右侧一颗星）。

非目标：不动另外三套内置图标（KernelSU / Logo / zako），不改图标选择逻辑（默认 `default` 原地替换资源）。

## 2. 视觉规格

- **图形生成脚本**：`manager/tools/generate_app_icon.py`，改参数后 `python tools/generate_app_icon.py --write --render` 即可重出资源与 HTML 预览。
- **画布**：512×512（对应 108dp 自适应图标画布）。
- **配色**：夜空径向渐变 `#242C68`（中心 256,196）→ `#0C1026`（半径 352）；月牙 `#FFE8A3`；星星纯白 + 低透明度柔光外圈。
- **桌面图标（无盾牌、无星星）**：
  - 月牙：外圆 O=(278,256) R=138，内圆向右偏 56、r=112（最厚处 82，约占外圆半径 59%）；缺口水平朝右、不旋转。
  - 前景 `ic_launcher_foreground.xml` 只有月牙；单色 `ic_launcher_monochrome_moon.xml` 只有月牙剪影；背景 `ic_launcher_background.xml` 为渐变夜空。
  - `mipmap-anydpi-v26/ic_launcher.xml`、`ic_launcher_round.xml`、`ic_launcher_static.xml` 改用上述新资源；传统位图 `mipmap-*dpi/ic_launcher(_round).webp`、`ic_launcher-playstore.png` 由脚本导出。

## 3. 启动画面

### 3.1 系统 Splash（Android 12+ SplashScreen API）

- `windowSplashScreenBackground` = `@color/splash_window_background`（`#141A44`，明暗主题一致）。
- `windowSplashScreenAnimatedIcon` 直接引用静态矢量 `@drawable/ic_launcher_splash_foreground`（不再用 animated-vector，已删除 `ic_launcher_splash.xml`、`anim_splash_main.xml`、`interpolator_splash_main.xml` 与 `windowSplashScreenAnimationDuration`）。
- 由真机（1080×2400 @ 420dpi）冷启动录屏逐帧测算，系统图标框约 288dp（756px）居中在窗口正中，可见圆形遮罩半径约 170.5/512。
  2026-12-18 再次调整：月牙缩放由 `1.10` 改为 `SPLASH_MOON_SCALE = 0.88`（缩小 20%），并在画布内向上偏移 `SPLASH_MOON_SHIFT_UP = 42`（≈23.6dp）。此时月牙最远点距画布中心 167.7/512，距 170.5 的圆形遮罩约 1.6dp 余量；外圆半径 ≈ 68.3dp、圆心相对屏幕中心右偏 ≈ 10.9dp、上移 ≈ 23.6dp。系统 Splash 图标框本身固定居中，无法再大幅上移，否则会被圆形遮罩裁边。

### 3.2 App 全屏沉浸启动页（`ui/component/splash/SplashScreen.kt`）

- 月牙几何与系统 Splash 完全相同（288dp 图标框居中、0.88 倍缩放、画布内上移 42/512），**全程静止，不缩放不位移**。
- 背景：渐变夜空（中心 `#242C68` → 边缘 `#0C1026`）；第一帧先盖一层与系统 Splash 相同的纯色 `#141A44`，420ms 内淡出露出渐变，实现背景无闪变交接。
- 唯一一颗星：四角星芒，位于缺口弧线中点——把月牙补成完整外圆时要补的那段右半边弧的中点，即外圆圆心正右方 1.00R 的圆周上（垂直居中 dy=0），尺寸 0.155R、柔光外圈 1.55× / 14% 亮度；延迟 80ms 后由 16% 亮度经 520ms 缓出升到 100% 并永久停住（不旋转、不缩放、不循环）。
- 时间轴：0–420ms 背景纯色→渐变；80–600ms 星星点亮；200–620ms App 名淡入；260–620ms 底部 slogan 淡入（到 850ms 最短展示结束前可完整停留约 230ms）；月牙与星星 600ms 后不再变化，停止逐帧刷新（`ANIM_DRAW_END`）；最短展示 850ms 后仅淡出 360ms（去掉原来的放大退出）。

### 3.3 系统 Splash → 全屏启动页的衔接（2026-12-18 修订）

- 两层月牙使用同一套常量（`SYS_SPLASH_ICON_DP=288`、`SPLASH_MOON_SCALE=0.88`、`SPLASH_MOON_SHIFT_UP=42`、月牙比例 `138/112/56`），都在屏幕/window 正中基础上做相同的右偏与上移，因此交接时月牙「原地不动」，只有背景从纯色平滑过渡到渐变。
- 根节点 `enter = EnterTransition.None`（直接不透明呈现，系统退出淡出自带过渡），避免两层交叉淡入导致重影/变暗。
- 若后续实测该系统层的月牙与按 288dp 计算的数值存在偏差，只需调整 `SplashScreen.kt` 中 `drawNightSky` 里的几何或 `SYS_SPLASH_ICON_DP`（须与矢量一致）。

## 4. 验证

- `python tools/generate_app_icon.py --write --render` 产出 `tools/dist/icon-preview/preview.html` 与 `preview.png`（桌面图标多遮罩、小尺寸、单色版、系统 Splash 与全屏启动页实时循环模拟）。
- `./gradlew.bat :app:compileDebugKotlin :app:processDebugResources` 通过。
- 真机验证：GitHub Actions 出包后安装，重点检查系统 Splash 到全屏页月牙是否连贯、启动节奏是否符合预期。