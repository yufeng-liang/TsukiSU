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
-keepclassmembers class com.sukisu.nova.ui.component.background.DynamicWallpaperBridge {
    @android.webkit.JavascriptInterface <methods>;
}

# AI assistant（已从 :ai 合并进 app）：保留持久化状态用到的序列化器。
-keepclassmembers class **$* implements kotlinx.serialization.KSerializer { *; }

# AiFeatureBridge 仍按类名创建实现；保留无参构造，避免 R8 改名后查不到。
-keep class com.sukisu.ultra.ai.AiFeatureProviderImpl { *; }
