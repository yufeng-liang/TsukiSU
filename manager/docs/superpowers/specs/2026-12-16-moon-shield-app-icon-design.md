# 管理器新 App 图标与启动画面设计（2026-12-16，定稿）

## 1. 目标

替换默认 App 图标的二次元风格（上游 `ic_launcher_foreground.xml`），改为「深蓝渐变夜空 + 月牙」的代码绘制纯矢量图标；
启动画面分两层：系统 Splash（深蓝纯色背景 + 居中月牙）→ App 全屏沉浸启动页（整屏夜空 + 月牙 + 7 颗星）。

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
- `ic_launcher_splash.xml`（animated-vector）引用 `ic_launcher_splash_foreground.xml`，只含 0.80 倍缩放的月牙（`splash_main_body`），动画 `anim_splash_main.xml`：420ms 内缩放 0.84→1、上浮 16→0。
- 系统可见区域是半径约 171（512 画布单位）的圆，所以系统层不放星星；旧 `anim_splash_accent.xml` 已删除。

### 3.2 App 全屏沉浸启动页（`ui/component/splash/SplashScreen.kt`）

- 以 390×844 手机屏为基准：月牙外圆半径 R = min(宽,高)×0.22，外圆圆心在屏幕高度 40% 处、水平中心右偏 0.1594R。
- 整屏径向渐变夜空；月牙；7 颗星（3 颗四角星芒 + 4 颗圆点，各带柔光外圈）：6 颗撒在屏幕四角与边缘，1 颗大星芒在月牙缺口里当焦点。
- 时间轴：0ms 起月牙从系统落点过渡到终态（420ms，先快后慢）；70ms 起每 70ms 一颗星依次弹出/回缩/再闪/定住（单颗 260ms，末颗 760ms 落定），之后轻柔呼吸闪烁；App 名、副标题、底部标语随后淡入；最短展示 850ms，退出淡出 + 放大 360ms。

### 3.3 系统 Splash → 全屏启动页的衔接

- 系统层图标框 240dp 居中 → 月牙外圆半径 51.75dp、圆心相对屏幕中心右偏 8.25dp。
- 全屏启动页第一帧严格复刻该落点（同一套公式常量，位于 `SplashScreen.kt` 顶部），之后 420ms 连续插值到全屏终态；根节点 `enter = EnterTransition.None`（直接不透明呈现，系统退出淡出自带过渡），避免两层交叉淡入导致重影/变暗。
- 若特定 ROM 的系统 Splash 图标框有垂直偏移，只需调整 `cyStart`。

## 4. 验证

- `python tools/generate_app_icon.py --write --render` 产出 `tools/dist/icon-preview/preview.html` 与 `preview.png`（桌面图标多遮罩、小尺寸、单色版、系统 Splash 与全屏启动页实时循环模拟）。
- `./gradlew.bat :app:compileDebugKotlin :app:processDebugResources` 通过。
- 真机验证：GitHub Actions 出包后安装，重点检查系统 Splash 到全屏页月牙是否连贯、启动节奏是否符合预期。