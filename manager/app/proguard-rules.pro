# Protobuf
-shrinkunusedprotofields

# Commons-compress
-dontwarn com.github.luben.zstd.**

# material-kolor 5.0.1 的字节码引用的是 material-color-utilities 5.0.1 的旧包名：
#   com.materialkolor.palettes.CorePalette / com.materialkolor.scheme.DynamicScheme(Variant)
# 但 build.gradle.kts 为对齐 miuix 0.9.5-rc0x 显式把 MCU 钉到 6.1.0，这些类已迁到
#   com.materialkolor.dynamiccolor.DynamicScheme / com.materialkolor.palettes.CorePalettes，
# 于是 R8 在 release minify 阶段报 Missing class 并中断构建。
# 本项目只用 material-kolor 的 PaletteStyle / ColorSpec 两个枚举，不调用它的
# MaterialKolors.scheme / CorePaletteKt.contentOf 转换入口，这些引用不可达，放行即可。
-dontwarn com.materialkolor.**

# WebView reflects into @JavascriptInterface methods.
# 动态壁纸桥接类是 DynamicWallpaperBackground.kt 中的顶层类（源码包名 com.sukisu.ultra，
# 不是旧版遗留的 com.sukisu.nova），R8 看不到 JS 反射调用点，必须显式保留。
-keepclassmembers class com.sukisu.ultra.ui.component.background.DynamicWallpaperBridge {
    @android.webkit.JavascriptInterface <methods>;
}
# 通用兜底：以后新增任何 WebView 桥接方法，按注解即可保留，避免再因类名/包名漂移漏掉。
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# AI assistant（已合并进 app 模块）：保留持久化 / 会话 / 配置等 kotlinx.serialization 数据类，
# 避免 R8 收缩或混淆后旧会话、备份在 release 包反序列化失败。规则只覆盖 com.sukisu.ultra.ai 包，不放开整个 app。
-keepattributes *Annotation*, InnerClasses
-keep @kotlinx.serialization.Serializable class com.sukisu.ultra.ai.** { *; }
-keepclassmembers class com.sukisu.ultra.ai.** { *** Companion; }
-keepclasseswithmembers class com.sukisu.ultra.ai.** { kotlinx.serialization.KSerializer serializer(...); }
# 生成的序列化器类成员（跨包通用，沿用原有规则）。
-keepclassmembers class **$* implements kotlinx.serialization.KSerializer { *; }

# AiFeatureBridge 仍按类名创建实现；保留无参构造，避免 R8 改名后查不到。
-keep class com.sukisu.ultra.ai.AiFeatureProviderImpl { *; }

# ApkDiffPatch JNI：native 符号按 Java_com_github_sisong_ApkPatch_patch 绑定，类和方法名不能混淆。
-keep class com.github.sisong.ApkPatch { *; }
