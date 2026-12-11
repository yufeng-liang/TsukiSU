// 真机基线 profile 的生成模块。
//
// 这是官方 miuix demo 用的同一套做法：`com.android.test` 模块 + androidx.baselineprofile 插件，
// 跑在真机/连接的设备上，把启动与常用操作（切 tab、进二级页、返回、滚动）真实跑一遍，
// 采集热点方法写成 baseline-prof.txt，再随 release 包一起下发、由 profileinstaller 装进 ART。
//
// 生成命令（**必须连着设备**，这是本机唯一需要跑构建的场景）：
//   ./gradlew :app:generateBaselineProfile -Pandroid.testInstrumentationRunnerArguments.useConnectedDevices=true
// 产物落在 app/src/release/generated/baselineProfiles/baseline-prof.txt，之后照常提交、走 CI 打包。
plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.androidx.baselineprofile)
}

val androidCompileSdkVersion = rootProject.extra["androidCompileSdkVersion"] as Int
val androidCompileSdkVersionMinor = rootProject.extra["androidCompileSdkVersionMinor"] as Int
val androidBuildToolsVersion = rootProject.extra["androidBuildToolsVersion"] as String
val androidMinSdkVersion = rootProject.extra["androidMinSdkVersion"] as Int
val androidTargetSdkVersion = rootProject.extra["androidTargetSdkVersion"] as Int

android {
    namespace = "com.sukisu.baselineprofile"
    compileSdk {
        version =
            release(androidCompileSdkVersion) {
                minorApiLevel = androidCompileSdkVersionMinor
            }
    }
    buildToolsVersion = androidBuildToolsVersion
    defaultConfig {
        minSdk = androidMinSdkVersion
        targetSdk = androidTargetSdkVersion
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    targetProjectPath = ":app"
}

baselineProfile {
    useConnectedDevices = true
}

dependencies {
    implementation(libs.junit)
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.espresso.core)
    implementation(libs.androidx.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}

androidComponents {
    onVariants { v ->
        val artifactsLoader = v.artifacts.getBuiltArtifactsLoader()
        v.instrumentationRunnerArguments.put(
            "targetAppId",
            v.testedApks.map { artifactsLoader.load(it)?.applicationId },
        )
    }
}
